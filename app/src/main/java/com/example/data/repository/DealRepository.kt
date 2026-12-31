package com.example.data.repository

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import android.util.Log
import com.example.BuildConfig
import com.example.domain.calculator.FinancialLimits
import com.example.R
import com.example.data.model.AmortizationScheme
import com.example.data.model.SavedDeal
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.ListenerRegistration
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.tasks.await
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

enum class FirestoreOperationType(val value: String) {
    CREATE("create"),
    UPDATE("update"),
    DELETE("delete"),
    LIST("list"),
    GET("get"),
    WRITE("write")
}

open class DealRepository(
    private var firestore: FirebaseFirestore? = null,
    private val auth: FirebaseAuth? = null,
    private val databaseId: String? = null,
    private val archive: SharedPreferences? = null
) {
    constructor(context: Context) : this(
        firestore = FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        ),
        auth = FirebaseAuth.getInstance(),
        databaseId = context.applicationContext.getString(R.string.firestore_database_id),
        archive = localArchive(context, "")
    )

    companion object {
        private fun localArchive(context: Context, owner: String): SharedPreferences =
            context.applicationContext.getSharedPreferences(
                "notabigdeal_vault_v1_" + android.net.Uri.encode(owner), Context.MODE_PRIVATE
            )

        fun offline(context: Context, owner: String) = DealRepository(archive = localArchive(context, owner))
    }

    val usesCloud: Boolean get() = firestore != null && !auth?.currentUser?.uid.isNullOrBlank()
    private val localWrites = Mutex()

    private fun readLocal(): List<SavedDeal> = archive?.all.orEmpty().mapNotNull { (id, value) ->
        runCatching {
            val obj = JSONObject(value as String)
            check(obj.getString("id") == id)
            decodeDeal(obj.keys().asSequence().associateWith { obj.get(it) }, "local_user", id)
        }.getOrNull()
    }.sortedByDescending { it.updatedAt }

    private suspend fun writeLocal(id: String, deal: SavedDeal?) = localWrites.withLock {
        val prefs = requireNotNull(archive)
        val rows = withContext(Dispatchers.IO) {
            val editor = prefs.edit()
            if (deal == null) editor.remove(id)
            else editor.putString(id, JSONObject(encodeDeal(deal)).toString())
            check(editor.commit()) { "Could not persist the local deal" }
            readLocal()
        }
        if (!usesCloud) _deals.value = rows
    }

    private val _deals = MutableStateFlow<List<SavedDeal>>(emptyList())
    val deals: StateFlow<List<SavedDeal>> = _deals.asStateFlow()

    private val _isSyncing = MutableStateFlow(false)
    val isSyncing: StateFlow<Boolean> = _isSyncing.asStateFlow()

    private var dealsListener: ListenerRegistration? = null

    private val idRegex = Regex("^[a-zA-Z0-9_\\-]{1,128}$")

    init {
        if (!usesCloud) _deals.value = readLocal()
    }

    @Suppress("UNUSED_PARAMETER")
    fun startFirestoreSync(scope: CoroutineScope) {
        val db = firestore ?: return
        val uid = auth?.currentUser?.uid?.takeIf { it.isNotBlank() } ?: return
        dealsListener?.remove()

        _deals.value = emptyList()
        val path = "users/$uid/deals"
        dealsListener = db.collection("users").document(uid).collection("deals")
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    if (auth?.currentUser?.uid == uid) {
                        handleFirestoreError(error, FirestoreOperationType.LIST, path)
                    }
                    return@addSnapshotListener
                }

                if (snapshot != null && auth.currentUser?.uid == uid) {
                    val remoteDeals = snapshot.documents.mapNotNull { doc ->
                        try {
                            decodeDeal(doc.data ?: return@mapNotNull null, uid, doc.id)
                        } catch (_: Exception) {
                            null
                        }
                    }
                    // Always reconcile remote deals (including empty list when last cloud deal is deleted)
                    _deals.value = remoteDeals.distinctBy { it.id }.sortedByDescending { it.updatedAt }
                }
            }
    }

    fun stopFirestoreSync() {
        dealsListener?.remove()
        dealsListener = null
        if (!usesCloud && archive != null) _deals.value = readLocal()
    }

    suspend fun resetForSignOut() {
        stopFirestoreSync()
        _deals.value = emptyList()
        _isSyncing.value = false
        val db = firestore ?: return
        try {
            db.terminate().await()
            db.clearPersistence().await()
            databaseId?.takeIf { it.isNotBlank() }?.let { dbId ->
                firestore = FirebaseFirestore.getInstance(dbId)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("DealRepo", "Could not clear Firestore offline cache on sign-out: ${e.message}")
        }
    }

    open suspend fun saveDeal(deal: SavedDeal): Result<Unit> {
        val uid = auth?.currentUser?.uid?.takeIf { it.isNotBlank() }
        val db = firestore
        val safeDeal = try {
            sanitizeForRules(deal, uid ?: deal.createdBy)
        } catch (e: IllegalArgumentException) {
            return Result.failure(e)
        }
        val docPath = if (uid != null) "users/$uid/deals/${safeDeal.id}" else "local/deals/${safeDeal.id}"

        return try {
            _isSyncing.value = true
            if (uid == null && archive != null) {
                writeLocal(safeDeal.id, safeDeal)
                _isSyncing.value = false
                return Result.success(Unit)
            }
            // Sync to Firestore if authenticated before updating local registry
            if (uid != null && db != null) {
                val data = encodeDeal(safeDeal)
                db.collection("users").document(uid).collection("deals")
                    .document(safeDeal.id)
                    .set(data)
                    .await()
                if (auth?.currentUser?.uid != uid) {
                    _isSyncing.value = false
                    return Result.failure(IllegalStateException("Profile changed"))
                }
            }
            val current = _deals.value.toMutableList()
            val existingIndex = current.indexOfFirst { it.id == safeDeal.id }
            if (existingIndex >= 0) {
                current[existingIndex] = safeDeal
            } else {
                current.add(0, safeDeal)
            }
            _deals.value = current.sortedByDescending { it.updatedAt }
            _isSyncing.value = false
            Result.success(Unit)
        } catch (e: CancellationException) {
            _isSyncing.value = false
            throw e
        } catch (e: Exception) {
            _isSyncing.value = false
            handleFirestoreError(e, FirestoreOperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    open suspend fun deleteDeal(dealId: String): Result<Unit> {
        val uid = auth?.currentUser?.uid?.takeIf { it.isNotBlank() }
        val db = firestore
        val docPath = if (uid != null) "users/$uid/deals/$dealId" else "local/deals/$dealId"

        return try {
            if (uid == null && archive != null) {
                writeLocal(dealId, null)
                return Result.success(Unit)
            }

            if (uid != null && db != null && idRegex.matches(dealId)) {
                db.collection("users").document(uid).collection("deals")
                    .document(dealId)
                    .delete()
                    .await()
            }
            if (auth?.currentUser?.uid == uid) _deals.value = _deals.value.filterNot { it.id == dealId }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, FirestoreOperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    private fun sanitizeForRules(deal: SavedDeal, ownerId: String): SavedDeal {
        fun safeDouble(value: Double, min: Double, max: Double): Double {
            require(value in min..max) { "Value outside supported range" }
            return value
        }
        require(deal.moduleInputs.length <= 131072)
        require(deal.tenureMonths in (if (deal.hasFinancingSnapshot) 1 else 0)..FinancialLimits.MONTHS)
        require(deal.financingGraceTenureMonths in 0..FinancialLimits.MONTHS)
        require(!deal.financingIsGraceEnabled || deal.financingGraceTenureMonths in 1..deal.tenureMonths)
        require(deal.planFactActualVolume >= 0 && deal.planFactPlanVolume >= 0 && deal.dealVolumeUnits >= 0)
        require(listOf(deal.planFactActualDays, deal.planFactPlanDays, deal.dealPaymentTermsDays)
            .all { it in 0..FinancialLimits.DAYS })
        val safeId = if (idRegex.matches(deal.id)) deal.id else UUID.randomUUID().toString()
        return deal.copy(
            id = safeId,
            title = deal.title.trim().ifBlank { "Untitled Deal" }.take(150),
            clientName = deal.clientName.trim().ifBlank { "Client" }.take(150),
            currencyCode = deal.currencyCode.trim().uppercase().ifBlank { "USD" }.take(10),
            dealValue = safeDouble(deal.dealValue, 0.0, FinancialLimits.MONEY),
            interestRatePct = safeDouble(deal.interestRatePct, 0.0, FinancialLimits.RATE),
            tenureMonths = deal.tenureMonths,
            periodicPayment = safeDouble(deal.periodicPayment, 0.0, FinancialLimits.MONEY),
            ltv = safeDouble(deal.ltv, 0.0, FinancialLimits.MONEY),
            ltvCacRatio = safeDouble(deal.ltvCacRatio, 0.0, 100_000.0),
            marginPct = safeDouble(deal.marginPct, -1000.0, 100.0),
            markupPct = safeDouble(deal.markupPct, -Double.MAX_VALUE, Double.MAX_VALUE),
            roiPct = safeDouble(deal.roiPct, -1000.0, 1_000_000.0),
            paybackMonths = safeDouble(deal.paybackMonths, 0.0, 100_000.0),
            updatedAt = deal.updatedAt.coerceAtLeast(0L),
            createdBy = ownerId,
            planFactPlanPrice = safeDouble(deal.planFactPlanPrice, -FinancialLimits.MONEY, FinancialLimits.MONEY),
            planFactPlanVolume = deal.planFactPlanVolume.coerceAtLeast(0),
            planFactPlanCost = safeDouble(deal.planFactPlanCost, 0.0, FinancialLimits.MONEY),
            planFactPlanDays = deal.planFactPlanDays,
            planFactActualPrice = safeDouble(deal.planFactActualPrice, -FinancialLimits.MONEY, FinancialLimits.MONEY),
            planFactActualVolume = deal.planFactActualVolume.coerceAtLeast(0),
            planFactActualCost = safeDouble(deal.planFactActualCost, 0.0, FinancialLimits.MONEY),
            planFactActualDays = deal.planFactActualDays,
            planFactActualPenalties = safeDouble(deal.planFactActualPenalties, 0.0, FinancialLimits.MONEY),
            planFactCapitalRate = safeDouble(deal.planFactCapitalRate, 0.0, FinancialLimits.RATE),
            planFactActualFields = deal.planFactActualFields.coerceIn(0, 31),
            hasDealTermsSnapshot = deal.hasDealTermsSnapshot,
            approvalStatus = deal.approvalStatus.takeIf {
                it in listOf("DRAFT", "PENDING_APPROVAL", "APPROVED", "REJECTED")
            } ?: "DRAFT",
            dealSellingPrice = safeDouble(deal.dealSellingPrice, 0.0, FinancialLimits.MONEY),
            dealNominalSellingPriceBeforeNpv = safeDouble(deal.dealNominalSellingPriceBeforeNpv, 0.0, FinancialLimits.MONEY),
            dealIsNpvAdjusted = deal.dealIsNpvAdjusted,
            dealCostPrice = safeDouble(deal.dealCostPrice, 0.0, FinancialLimits.MONEY),
            dealVolumeUnits = deal.dealVolumeUnits.coerceAtLeast(0),
            dealOnInvoiceDiscountPct = safeDouble(deal.dealOnInvoiceDiscountPct, 0.0, 100.0),
            dealOffInvoiceBonusPct = safeDouble(deal.dealOffInvoiceBonusPct, 0.0, 100.0),
            dealLogisticsCostPerUnit = safeDouble(deal.dealLogisticsCostPerUnit, 0.0, FinancialLimits.MONEY),
            dealPaymentTermsDays = deal.dealPaymentTermsDays,
            dealFinancingAnnualRatePct = safeDouble(deal.dealFinancingAnnualRatePct, 0.0, FinancialLimits.RATE),
            hasFinancingSnapshot = deal.hasFinancingSnapshot,
            financingPrincipal = safeDouble(deal.financingPrincipal, 0.0, FinancialLimits.MONEY),
            financingDownPayment = safeDouble(deal.financingDownPayment, 0.0, FinancialLimits.MONEY),
            financingScheme = deal.financingScheme.takeIf {
                it in listOf(AmortizationScheme.ANNUITY.name, AmortizationScheme.DIFFERENTIATED.name)
            } ?: AmortizationScheme.ANNUITY.name,
            financingIsGraceEnabled = deal.financingIsGraceEnabled,
            financingGraceTenureMonths = deal.financingGraceTenureMonths,
            financingGraceInterestRatePct = safeDouble(deal.financingGraceInterestRatePct, 0.0, FinancialLimits.RATE),
            financingPostGraceInterestRatePct = safeDouble(deal.financingPostGraceInterestRatePct, 0.0, FinancialLimits.RATE),
            financingCustomPayment = safeDouble(deal.financingCustomPayment, 0.0, FinancialLimits.MONEY),
            financingCustomGracePayment = deal.financingCustomGracePayment?.let { safeDouble(it, 0.0, FinancialLimits.MONEY) },
            hasPnlSnapshot = deal.hasPnlSnapshot,
            pnlRevenue = safeDouble(deal.pnlRevenue, -FinancialLimits.MONEY, FinancialLimits.MONEY),
            pnlCogs = safeDouble(deal.pnlCogs, 0.0, FinancialLimits.MONEY),
            pnlOpex = safeDouble(deal.pnlOpex, 0.0, FinancialLimits.MONEY),
            pnlInvestment = safeDouble(deal.pnlInvestment, 0.0, FinancialLimits.MONEY),
            pnlDurationMonths = safeDouble(deal.pnlDurationMonths, 0.0, FinancialLimits.MONTHS.toDouble()),
            pnlFixedCosts = safeDouble(deal.pnlFixedCosts, 0.0, FinancialLimits.MONEY),
            pnlUnitPrice = safeDouble(deal.pnlUnitPrice, -FinancialLimits.MONEY, FinancialLimits.MONEY),
            pnlUnitCost = safeDouble(deal.pnlUnitCost, 0.0, FinancialLimits.MONEY)
        )
    }

    private fun handleFirestoreError(
        exception: Throwable,
        operationType: FirestoreOperationType,
        path: String?
    ): String {
        val causes = generateSequence(exception) { it.cause }
        val rootError = causes.firstOrNull { it is FirebaseFirestoreException }
            ?: causes.firstOrNull { it !is CancellationException }
            ?: exception

        val currentUser = auth?.currentUser
        val providerInfoList = currentUser?.providerData?.map { provider ->
            JSONObject().apply {
                put("providerId", provider.providerId)
                put("email", if (BuildConfig.DEBUG) provider.email else "[REDACTED]")
            }
        } ?: emptyList()

        val authInfoJson = JSONObject().apply {
            put("userId", currentUser?.uid)
            put("email", if (BuildConfig.DEBUG) currentUser?.email else "[REDACTED]")
            put("emailVerified", currentUser?.isEmailVerified)
            put("tenantId", currentUser?.tenantId)
            put("providerInfo", JSONArray(providerInfoList))
        }

        val errorInfoJson = JSONObject().apply {
            put("error", rootError.message ?: rootError.toString())
            put("operationType", operationType.value)
            put("path", path)
            put("authInfo", authInfoJson)
        }

        val jsonString = errorInfoJson.toString()
        if (BuildConfig.DEBUG) {
            Log.e("FirestoreError", "Firestore Error: $jsonString")
        } else {
            Log.e("FirestoreError", "Firestore Error [${operationType.value}] at $path: ${rootError.javaClass.simpleName}")
        }
        return jsonString
    }
}
