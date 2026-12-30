// SPDX-License-Identifier: AGPL-3.0-or-later
// Copyright (C) 2026 NotaBigDeal (www.linkedin.com/in/snitkor) — Dual-Licensed: AGPLv3 or Commercial
package com.example.ui.viewmodel

import com.example.service.DealReport
import com.example.service.ReportFile
import com.example.service.ExportFormat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import android.content.Context
import android.graphics.Bitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.ai.AiDealRiskAuditor
import com.example.data.ai.CommercialOcrScanner
import com.example.data.ai.OcrExtractedDealData
import com.example.data.model.AmortizationScheme
import com.example.data.model.AmortizationSummary
import com.example.data.model.CargoCategory
import com.example.data.model.ClientNegotiationProfile
import com.example.data.model.CountryTradeProfile
import com.example.data.model.CurrencyRate
import com.example.data.model.DealApprovalStatus
import com.example.data.model.DealScoringResult
import com.example.data.model.FunnelSummary
import com.example.data.model.LandedCostResult
import com.example.data.model.LtvMetrics
import com.example.data.model.MarginMarkupState
import com.example.data.model.PaymentFrequency
import com.example.data.model.PnlModel
import com.example.data.model.SavedDeal
import com.example.data.repository.AuthRepository
import com.example.data.repository.ClientNegotiationRepository
import com.example.data.repository.DealRepository
import com.example.data.repository.FxCountryRegion
import com.example.data.repository.FxRateMode
import com.example.data.repository.FxRateSourcePoint
import com.example.data.repository.LiveFxRatesService
import com.example.data.repository.WorkspaceDraftStorage
import com.example.domain.calculator.BasketSkuItem
import com.example.domain.calculator.BlendedBasketResult
import com.example.domain.calculator.CashGapResult
import com.example.domain.calculator.CurrencyEngine
import com.example.domain.calculator.FxStressTestResult
import com.example.domain.calculator.GiveConcessionType
import com.example.domain.calculator.GiveGetResult
import com.example.domain.calculator.HurdleRoicResult
import com.example.domain.calculator.KamCorridorResult
import com.example.domain.calculator.KamOnePagerSummary
import com.example.domain.calculator.KamScenarioType
import com.example.domain.calculator.PaymentTermsResult
import com.example.domain.calculator.PlanFactResult
import com.example.domain.calculator.PriceWaterfallResult
import com.example.domain.calculator.PromoBreakEvenResult
import com.example.domain.calculator.RebateTierSimulationResult
import com.example.domain.calculator.RetailSlaPenaltyResult
import com.example.domain.calculator.RoiPnlForecast
import com.example.domain.calculator.TornadoAnalysisResult
import com.example.domain.calculator.TradeOffArbitrageResult
import com.example.ui.components.AiAuditUiState
import com.example.ui.i18n.AppLanguage
import com.example.util.toCleanDouble
import com.example.util.toCleanInt
import com.google.firebase.auth.FirebaseUser
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

/**
 * Thin ViewModel facade composing feature-level StateHolder controllers
 * so all screens and cards keep a single stable entry point without business-logic bloat.
 */
@OptIn(FlowPreview::class)
class BigDealViewModel(
    private val dealRepository: DealRepository,
    private val authRepository: AuthRepository,
    private val clientRepository: ClientNegotiationRepository = ClientNegotiationRepository(),
    aiRiskAuditor: AiDealRiskAuditor = AiDealRiskAuditor(),
    commercialOcrScanner: CommercialOcrScanner = CommercialOcrScanner(),
    private val fxRatesService: LiveFxRatesService = LiveFxRatesService(),
    private val draftStorage: WorkspaceDraftStorage = WorkspaceDraftStorage()
) : ViewModel() {

    val session = DealSessionState(viewModelScope)
    val financing = FinancingController(session)
    val pricing = PricingMarginController(session)
    val workingCapital = WorkingCapitalController(
        session = session,
        dealDiscountPctProvider = { kamVault.dealApprovalDiscountPct.value.toCleanDouble() ?: 0.0 }
    )
    val kamVault: KamAndVaultController = KamAndVaultController(
        scope = viewModelScope,
        session = session,
        dealRepository = dealRepository,
        clientRepository = clientRepository,
        fxStressProvider = { workingCapital.fxStressResult.value },
        cashGapProvider = { workingCapital.cashGapResult.value },
        hurdleRateProvider = { workingCapital.hurdleCorporateRate.value.toCleanDouble() ?: 0.0 },
        pnlProvider = { workingCapital.pnlModel.value },
        financingSnapshotProvider = ::currentFinancingSnapshot,
        pnlSnapshotProvider = ::currentPnlSnapshot,
        modulesProvider = ::moduleInputs,
        ltvProvider = { workingCapital.ltvMetrics.value }
    )
    val aiExport = AiAndExportDelegate(
        scope = viewModelScope,
        session = session,
        aiRiskAuditor = aiRiskAuditor,
        commercialOcrScanner = commercialOcrScanner
    )

    // --- Auth & Cloud Sync ---
    val currentUser: StateFlow<FirebaseUser?> = authRepository.currentUserFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), authRepository.currentUser)
    val savedDeals: StateFlow<List<SavedDeal>> get() = kamVault.savedDeals
    val isSyncing: StateFlow<Boolean> get() = kamVault.isSyncing
    val userMessage: SharedFlow<String> get() = session.userMessage

    // --- Session Metadata, Theme, Language & Currencies ---
    val dealTitle: MutableStateFlow<String> get() = session.dealTitle
    val clientName: MutableStateFlow<String> get() = session.clientName
    val selectedCurrency: MutableStateFlow<String> get() = session.selectedCurrency
    val appLanguage: MutableStateFlow<AppLanguage> get() = session.appLanguage
    val isDarkTheme: MutableStateFlow<Boolean> get() = session.isDarkTheme
    val isPrivacyModeEnabled: MutableStateFlow<Boolean> get() = session.isPrivacyModeEnabled
    val selectedTabIndex: MutableStateFlow<Int> get() = session.selectedTabIndex
    val vaultSubTabIndex: MutableStateFlow<Int> get() = session.vaultSubTabIndex
    val isRememberDraftEnabled: MutableStateFlow<Boolean> get() = session.isRememberDraftEnabled
    val activeCurrency: MutableStateFlow<CurrencyRate> get() = session.activeCurrency
    val customCurrencies: MutableStateFlow<List<CurrencyRate>> get() = session.customCurrencies
    val currencyRates: MutableStateFlow<List<CurrencyRate>> get() = session.currencyRates
    val targetCurrency: MutableStateFlow<String> get() = session.targetCurrency
    val convertedDealValue: MutableStateFlow<Double> get() = session.convertedDealValue
    val currentCrossRate: MutableStateFlow<Double> get() = session.currentCrossRate
    val fxCountryRegion: MutableStateFlow<FxCountryRegion> get() = session.fxCountryRegion
    val isClientCountryEnabled: MutableStateFlow<Boolean> get() = session.isClientCountryEnabled
    val fxRateMode: MutableStateFlow<FxRateMode> get() = session.fxRateMode
    val fxAvailablePoints: MutableStateFlow<List<FxRateSourcePoint>> get() = session.fxAvailablePoints
    val fxSelectedPointId: MutableStateFlow<String?> get() = session.fxSelectedPointId
    val isFxAutoBestEnabled: MutableStateFlow<Boolean> get() = session.isFxAutoBestEnabled
    val isFxRatesRefreshing: MutableStateFlow<Boolean> get() = session.isFxRatesRefreshing
    val fxLastUpdatedAt: MutableStateFlow<Long?> get() = session.fxLastUpdatedAt
    val fxLastError: MutableStateFlow<String?> get() = session.fxLastError

    // --- Financing & Multi-Currency Credit ---
    val principalAmount get() = financing.principalAmount
    val downPayment get() = financing.downPayment
    val annualInterestRate get() = financing.annualInterestRate
    val tenureMonths get() = financing.tenureMonths
    val paymentFrequency get() = financing.paymentFrequency
    val isGracePeriodEnabled get() = financing.isGracePeriodEnabled
    val graceTenureMonths get() = financing.graceTenureMonths
    val graceInterestRate get() = financing.graceInterestRate
    val postGraceInterestRate get() = financing.postGraceInterestRate
    val customMonthlyPayment get() = financing.customMonthlyPayment
    val customGraceMonthlyPayment get() = financing.customGraceMonthlyPayment
    val amortizationScheme get() = financing.amortizationScheme
    val amortization: StateFlow<AmortizationSummary> get() = financing.amortization

    val creditPrincipal get() = financing.creditPrincipal
    val creditTenureMonths get() = financing.creditTenureMonths
    val creditSelectedCurrencies get() = financing.creditSelectedCurrencies
    val creditHedgeEnabled get() = financing.creditHedgeEnabled
    val creditHedgeCostPct get() = financing.creditHedgeCostPct
    val creditExpectedFxShiftPct get() = financing.creditExpectedFxShiftPct
    val creditCurrencyRates get() = financing.creditCurrencyRates
    val creditAllocations get() = financing.creditAllocations
    val multiCreditResult get() = financing.multiCreditResult

    // --- Landed Cost, Margin, Waterfall & Promo ---
    val selectedCategory get() = pricing.selectedCategory
    val selectedCountry get() = pricing.selectedCountry
    val fobPriceInput get() = pricing.fobPriceInput
    val targetLandedCostInput get() = pricing.targetLandedCostInput
    val expressCoeffInput get() = pricing.expressCoeffInput
    val isLandedReverseMode get() = pricing.isLandedReverseMode
    val customLogisticsPct get() = pricing.customLogisticsPct
    val customDutyPct get() = pricing.customDutyPct
    val customVatPct get() = pricing.customVatPct
    val recoverableVatPct get() = pricing.recoverableVatPct
    val customBrokerPct get() = pricing.customBrokerPct
    val landedCostResult: StateFlow<LandedCostResult> get() = pricing.landedCostResult

    val marginCostInput get() = pricing.marginCostInput
    val marginPriceInput get() = pricing.marginPriceInput
    val marginState: StateFlow<MarginMarkupState> get() = pricing.marginState

    val waterfallRsp get() = pricing.waterfallRsp
    val waterfallVat get() = pricing.waterfallVat
    val waterfallRetailerMargin get() = pricing.waterfallRetailerMargin
    val waterfallFrontDiscount get() = pricing.waterfallFrontDiscount
    val waterfallBackBonus get() = pricing.waterfallBackBonus
    val waterfallLogistics get() = pricing.waterfallLogistics
    val waterfallCogs get() = pricing.waterfallCogs
    val waterfallResult: StateFlow<PriceWaterfallResult> get() = pricing.waterfallResult

    val promoBasePrice get() = pricing.promoBasePrice
    val promoUnitCost get() = pricing.promoUnitCost
    val promoDiscountPct get() = pricing.promoDiscountPct
    val promoBaseVolume get() = pricing.promoBaseVolume
    val promoSimulatedLift get() = pricing.promoSimulatedLift
    val promoResult: StateFlow<PromoBreakEvenResult> get() = pricing.promoResult

    // --- SaaS Funnel, P&L, Tornado, Terms, Cash Gap, FX Stress & Hurdle ROIC ---
    val arpu get() = workingCapital.arpu
    val grossMarginPct get() = workingCapital.grossMarginPct
    val churnRatePct get() = workingCapital.churnRatePct
    val cac get() = workingCapital.cac
    val ltvMetrics: StateFlow<LtvMetrics> get() = workingCapital.ltvMetrics

    val funnelLeads get() = workingCapital.funnelLeads
    val funnelMqls get() = workingCapital.funnelMqls
    val funnelSqls get() = workingCapital.funnelSqls
    val funnelOpps get() = workingCapital.funnelOpps
    val funnelClosedWon get() = workingCapital.funnelClosedWon
    val avgDealValue get() = workingCapital.avgDealValue
    val funnelSummary: StateFlow<FunnelSummary> get() = workingCapital.funnelSummary

    val pnlRevenue get() = workingCapital.pnlRevenue
    val pnlCogs get() = workingCapital.pnlCogs
    val pnlOpex get() = workingCapital.pnlOpex
    val pnlInvestment get() = workingCapital.pnlInvestment
    val pnlDurationMonths get() = workingCapital.pnlDurationMonths
    val fixedCosts get() = workingCapital.fixedCosts
    val unitPrice get() = workingCapital.unitPrice
    val unitCost get() = workingCapital.unitCost
    val pnlModel: StateFlow<PnlModel> get() = workingCapital.pnlModel

    val tornadoDeltaPct get() = workingCapital.tornadoDeltaPct
    val tornadoResult: StateFlow<TornadoAnalysisResult> get() = workingCapital.tornadoResult

    val termsDealAmount get() = workingCapital.termsDealAmount
    val termsDays get() = workingCapital.termsDays
    val termsAnnualRate get() = workingCapital.termsAnnualRate
    val termsCashDiscount get() = workingCapital.termsCashDiscount
    val paymentTermsResult: StateFlow<PaymentTermsResult> get() = workingCapital.paymentTermsResult

    val cashGapRevenue get() = workingCapital.cashGapRevenue
    val cashGapCogs get() = workingCapital.cashGapCogs
    val cashGapPrepaidPct get() = workingCapital.cashGapPrepaidPct
    val cashGapSupplierDays get() = workingCapital.cashGapSupplierDays
    val cashGapCustomerDays get() = workingCapital.cashGapCustomerDays
    val cashGapInventoryDays get() = workingCapital.cashGapInventoryDays
    val cashGapOverdraftRate get() = workingCapital.cashGapOverdraftRate
    val cashGapFactoringAdvancePct get() = workingCapital.cashGapFactoringAdvancePct
    val cashGapFactoringFeePct get() = workingCapital.cashGapFactoringFeePct
    val cashGapFactoringRatePct get() = workingCapital.cashGapFactoringRatePct
    val cashGapResult: StateFlow<CashGapResult> get() = workingCapital.cashGapResult

    val fxContractPrice get() = workingCapital.fxContractPrice
    val fxCogsForeign get() = workingCapital.fxCogsForeign
    val fxForeignCurrency get() = workingCapital.fxForeignCurrency
    val fxSpotRate get() = workingCapital.fxSpotRate
    val fxHedgedPct get() = workingCapital.fxHedgedPct
    val fxHedgeRate get() = workingCapital.fxHedgeRate
    val fxDomesticCost get() = workingCapital.fxDomesticCost
    val fxStressResult: StateFlow<FxStressTestResult> get() = workingCapital.fxStressResult

    val hurdleDealRevenue get() = workingCapital.hurdleDealRevenue
    val hurdleNetProfit get() = workingCapital.hurdleNetProfit
    val hurdleTiedUpCapital get() = workingCapital.hurdleTiedUpCapital
    val hurdleCycleDays get() = workingCapital.hurdleCycleDays
    val hurdleCorporateRate get() = workingCapital.hurdleCorporateRate
    val hurdleRoicResult: StateFlow<HurdleRoicResult> get() = workingCapital.hurdleRoicResult

    // --- Plan-Fact, KAM Corridor, Give-Get, Commercial Analyst, Deal Scoring & Clients ---
    val planFactPlanPrice get() = kamVault.planFactPlanPrice
    val planFactPlanVolume get() = kamVault.planFactPlanVolume
    val planFactPlanCost get() = kamVault.planFactPlanCost
    val planFactPlanDays get() = kamVault.planFactPlanDays
    val planFactActualPrice get() = kamVault.planFactActualPrice
    val planFactActualVolume get() = kamVault.planFactActualVolume
    val planFactActualCost get() = kamVault.planFactActualCost
    val planFactActualDays get() = kamVault.planFactActualDays
    val planFactActualPenalties get() = kamVault.planFactActualPenalties
    val planFactCapitalRate get() = kamVault.planFactCapitalRate
    val planFactPlanIsNpvAdjusted get() = kamVault.planFactPlanIsNpvAdjusted
    val planFactResult: StateFlow<PlanFactResult> get() = kamVault.planFactResult

    val kamBaseShelfPrice get() = kamVault.kamBaseShelfPrice
    val kamBaseCogs get() = kamVault.kamBaseCogs
    val kamActiveScenarioType get() = kamVault.kamActiveScenarioType
    val kamCorridorResult: StateFlow<KamCorridorResult> get() = kamVault.kamCorridorResult

    val kamDealAmount get() = kamVault.kamDealAmount
    val kamFillRatePct get() = kamVault.kamFillRatePct
    val kamPenaltyRatePct get() = kamVault.kamPenaltyRatePct
    val kamTimeSlotPenalty get() = kamVault.kamTimeSlotPenalty
    val kamSlaResult: StateFlow<RetailSlaPenaltyResult> get() = kamVault.kamSlaResult

    val kamOnePagerSummary: StateFlow<KamOnePagerSummary> get() = kamVault.kamOnePagerSummary
    val showKamOnePagerDialog get() = kamVault.showKamOnePagerDialog

    val giveConcessionType get() = kamVault.giveConcessionType
    val giveConcessionValue get() = kamVault.giveConcessionValue
    val giveGetResult: StateFlow<GiveGetResult> get() = kamVault.giveGetResult

    val tradeOffDealAmount get() = kamVault.tradeOffDealAmount
    val tradeOffDiscountPct get() = kamVault.tradeOffDiscountPct
    val tradeOffDeferralDays get() = kamVault.tradeOffDeferralDays
    val tradeOffAnnualRate get() = kamVault.tradeOffAnnualRate
    val tradeOffResult: StateFlow<TradeOffArbitrageResult> get() = kamVault.tradeOffResult

    val basketItems: StateFlow<List<BasketSkuItem>> get() = kamVault.basketItems
    val blendedBasketResult: StateFlow<BlendedBasketResult> get() = kamVault.blendedBasketResult
    val rebateActualVolume get() = kamVault.rebateActualVolume
    val rebateBaseMarginPct get() = kamVault.rebateBaseMarginPct
    val rebateSimulationResult: StateFlow<RebateTierSimulationResult> get() = kamVault.rebateSimulationResult

    val clientsList: StateFlow<List<ClientNegotiationProfile>> get() = kamVault.clientsList
    val selectedClientId get() = kamVault.selectedClientId
    val selectedClient: StateFlow<ClientNegotiationProfile?> get() = kamVault.selectedClient

    val dealApprovalSellingPrice get() = kamVault.dealApprovalSellingPrice
    val dealApprovalCostPrice get() = kamVault.dealApprovalCostPrice
    val dealApprovalVolumeUnits get() = kamVault.dealApprovalVolumeUnits
    val dealApprovalDiscountPct get() = kamVault.dealApprovalDiscountPct
    val dealApprovalBonusPct get() = kamVault.dealApprovalBonusPct
    val dealApprovalLogisticsCost get() = kamVault.dealApprovalLogisticsCost
    val dealApprovalPaymentDays get() = kamVault.dealApprovalPaymentDays
    val dealApprovalFinancingRate get() = kamVault.dealApprovalFinancingRate
    val dealApprovalStatus get() = kamVault.dealApprovalStatus
    val dealScoringResult: StateFlow<DealScoringResult> get() = kamVault.dealScoringResult
    val loadedLegacyDealSummary: StateFlow<SavedDeal?> get() = kamVault.loadedLegacyDealSummary

    // --- AI Audit & Commercial OCR ---
    val aiAuditState: StateFlow<AiAuditUiState> get() = aiExport.aiAuditState
    val isOcrScanning: MutableStateFlow<Boolean> get() = aiExport.isOcrScanning
    val ocrScanResult: MutableStateFlow<OcrExtractedDealData?> get() = aiExport.ocrScanResult
    val ocrError: MutableStateFlow<String?> get() = aiExport.ocrError
    val isOcrDialogOpen: MutableStateFlow<Boolean> get() = aiExport.isOcrDialogOpen

    // Keep v1's Properties envelope. Older readers ignore workspace metadata.
    internal fun form(): Map<String, String> {
        val p = draftStorage.fields(session, financing, pricing, workingCapital, kamVault)
        return p.stringPropertyNames().filter {
            (!it.startsWith("session.") || it in setOf("session.dealTitle", "session.clientName",
                "session.selectedCurrency","session.targetCurrency")) && !it.startsWith("workspace.link.")
        }.associateWith { p.getProperty(it) }
    }
    private fun moduleInputs(): String {
        val base = draftStorage.encodeModules(financing, pricing, workingCapital, kamVault)
        val more = java.util.Properties()
        session.contextFields.value.forEach { (k, v) -> more["workspace.$k"] = v }
        selectedClientId.value?.takeIf { it.isNotBlank() }?.let { more["workspace.profile"] = it }
        more["workspace.target"] = targetCurrency.value
        // Explicit zero and blank have different meanings in a form.
        exactInputs().forEach { (k,v) -> more["input.$k"] = v.value }
        return base + java.io.StringWriter().also { more.store(it, null) }.toString()
    }

    private fun exactInputs() = mapOf(
        "principal" to principalAmount, "down" to downPayment, "rate" to annualInterestRate,
        "graceRate" to graceInterestRate, "postRate" to postGraceInterestRate,
        "revenue" to pnlRevenue, "cogs" to pnlCogs, "opex" to pnlOpex,
        "investment" to pnlInvestment, "duration" to pnlDurationMonths,
        "fixed" to fixedCosts, "price" to unitPrice, "cost" to unitCost,
        "ap" to planFactActualPrice, "av" to planFactActualVolume, "ac" to planFactActualCost,
        "pp" to planFactPlanPrice, "pv" to planFactPlanVolume, "pc" to planFactPlanCost
    )

    private fun restoreContext(raw: String) {
        val p = java.util.Properties()
        if (raw.startsWith("v1\n") && raw.length <= 131072) {
            runCatching { p.load(raw.substring(3).reader()) }.onFailure { p.clear() }
        }
        session.contextFields.value = p.stringPropertyNames()
            .filter { it.startsWith("workspace.") && it !in setOf("workspace.profile","workspace.target","workspace.id") }
            .associate { it.removePrefix("workspace.") to p.getProperty(it) }
        selectedClientId.value = p.getProperty("workspace.profile")
        targetCurrency.value = p.getProperty("workspace.target") ?: if (selectedCurrency.value=="USD") "EUR" else "USD"
        exactInputs().forEach { (k,v) -> p.getProperty("input.$k")?.let { v.value = it } }
    }

    internal val previous = MutableStateFlow<Map<String,String>>(emptyMap())
    internal val liveForm = MutableStateFlow<Map<String,String>>(emptyMap())
    internal val writing = MutableStateFlow(false)
    internal var originalDeal: SavedDeal? = null
        private set
    private var generation = 0L
    internal fun refreshForm() { liveForm.value = form() }

    internal fun newWorkspace() {
        loadDeal(SavedDeal(title = "", currencyCode = selectedCurrency.value, moduleInputs = emptyModules))
        session.openId.value = null
        originalDeal = null
        refreshForm()
        previous.value = liveForm.value
        session.savedForm = previous.value
        saveDraftNow()
    }

    internal fun storeWorkspace(copy: Boolean = false, done: () -> Unit = {}) {
        if (writing.value || !validForSave()) return
        val title = dealTitle.value.trim()
        if (title.isBlank() || title.length > 120 || clientName.value.length > 120) {
            session.emitLocalized("Check the deal name and client (120 characters).", "Проверьте название и клиента (до 120 знаков).")
            return
        }
        val ticket = generation
        val id = if (copy) null else session.openId.value
        if (id != null && !dealRepository.usesCloud && savedDeals.value.none { it.id==id }) {
            session.emitLocalized("Deal missing. Save a copy.", "Сделка удалена. Сохраните копию.")
            return
        }
        val snapshot = kamVault.attachPlanFact(buildActiveSavedDeal())
        val frozen = snapshot.copy(id = id ?: snapshot.id, title = title)
        val inputs = form()
        writing.value = true
        viewModelScope.launch {
            try {
                val result = dealRepository.saveDeal(frozen)
                if (ticket != generation) return@launch
                if (result.isSuccess) {
                    originalDeal = frozen
                    session.openId.value = frozen.id
                    session.savedForm = inputs
                    previous.value = inputs
                    refreshForm()
                    saveDraftNow()
                    session.emitLocalized("Deal saved", "Сделка сохранена")
                    if (inputs == liveForm.value) done()
                } else session.emitLocalized("Save failed. Your edits are still open.", "Сбой сохранения. Правки остались на экране.")
            } finally { writing.value = false }
        }
    }

    // Capture a clean baseline before the session draft is read. Missing fields in
    // older deals must never fall back to another customer's live inputs.
    private val emptyModules = moduleInputs()

    init {
        val cleanForm = form()
        val resumed = draftStorage.restoreInto(
            session = session,
            financing = financing,
            pricing = pricing,
            workingCapital = workingCapital,
            kamVault = kamVault,
            recalculateAll = ::recalculateAll
        )
        refreshForm()
        originalDeal = savedDeals.value.firstOrNull { it.id == session.openId.value }
        previous.value = if (resumed) session.savedForm ?: cleanForm else liveForm.value
        viewModelScope.launch {
            observeWorkspaceChanges()
                .debounce(70L)
                .collect { refreshForm() }
        }
        viewModelScope.launch {
            observeWorkspaceChanges()
                .debounce(400L)
                .collect {
                    saveDraftNow()
                }
        }
        viewModelScope.launch {
            authRepository.currentUserFlow.collect { user ->
                if (user != null) {
                    dealRepository.startFirestoreSync(viewModelScope)
                    clientRepository.startFirestoreSync(viewModelScope)
                } else {
                    dealRepository.stopFirestoreSync()
                    clientRepository.stopFirestoreSync()
                }
            }
        }
    }

    override fun onCleared() {
        saveDraftNow()
        super.onCleared()
        dealRepository.stopFirestoreSync()
        clientRepository.stopFirestoreSync()
    }

    private fun observeWorkspaceChanges() = merge(
        *listOf(
            session.contextFields, session.negotiation.values, selectedTabIndex, dealTitle, clientName, selectedCurrency, targetCurrency,
            appLanguage, isDarkTheme, isPrivacyModeEnabled, customCurrencies,
            fxCountryRegion, isClientCountryEnabled, fxRateMode, fxSelectedPointId,
            isFxAutoBestEnabled, fxLastUpdatedAt, fxAvailablePoints,
            principalAmount, downPayment, annualInterestRate, tenureMonths, paymentFrequency,
            isGracePeriodEnabled, graceTenureMonths, graceInterestRate, postGraceInterestRate,
            customMonthlyPayment, customGraceMonthlyPayment, amortizationScheme,
            creditPrincipal, creditTenureMonths, creditSelectedCurrencies, creditHedgeEnabled,
            creditHedgeCostPct, creditExpectedFxShiftPct, creditCurrencyRates, creditAllocations,
            selectedCategory, selectedCountry, fobPriceInput, targetLandedCostInput,
            expressCoeffInput, isLandedReverseMode, customLogisticsPct, customDutyPct,
            recoverableVatPct, customVatPct, customBrokerPct, marginCostInput, marginPriceInput,
            waterfallRsp, waterfallVat, waterfallRetailerMargin, waterfallFrontDiscount,
            waterfallBackBonus, waterfallLogistics, waterfallCogs,
            promoBasePrice, promoUnitCost, promoDiscountPct, promoBaseVolume, promoSimulatedLift,
            arpu, grossMarginPct, churnRatePct, cac,
            funnelLeads, funnelMqls, funnelSqls, funnelOpps, funnelClosedWon, avgDealValue,
            pnlRevenue, pnlCogs, pnlOpex, pnlInvestment, pnlDurationMonths, fixedCosts,
            unitPrice, unitCost, tornadoDeltaPct,
            termsDealAmount, termsDays, termsAnnualRate, termsCashDiscount,
            cashGapRevenue, cashGapCogs, cashGapPrepaidPct, cashGapSupplierDays,
            cashGapCustomerDays, cashGapInventoryDays, cashGapOverdraftRate,
            cashGapFactoringAdvancePct, cashGapFactoringFeePct, cashGapFactoringRatePct,
            fxContractPrice, fxCogsForeign, fxForeignCurrency, fxSpotRate,
            fxHedgedPct, fxHedgeRate, fxDomesticCost,
            hurdleDealRevenue, hurdleNetProfit, hurdleTiedUpCapital, hurdleCycleDays, hurdleCorporateRate,
            planFactPlanPrice, planFactPlanVolume, planFactPlanCost, planFactPlanDays,
            planFactActualPrice, planFactActualVolume, planFactActualCost, planFactActualDays,
            planFactActualPenalties, planFactCapitalRate, planFactPlanIsNpvAdjusted,
            kamBaseShelfPrice, kamBaseCogs, kamActiveScenarioType,
            kamDealAmount, kamFillRatePct, kamPenaltyRatePct, kamTimeSlotPenalty,
            giveConcessionType, giveConcessionValue,
            tradeOffDealAmount, tradeOffDiscountPct, tradeOffDeferralDays, tradeOffAnnualRate,
            basketItems, rebateActualVolume, rebateBaseMarginPct, selectedClientId,
            dealApprovalSellingPrice, dealApprovalCostPrice, dealApprovalVolumeUnits,
            dealApprovalDiscountPct, dealApprovalBonusPct, dealApprovalLogisticsCost,
            dealApprovalPaymentDays, dealApprovalFinancingRate, dealApprovalStatus
        ).map { it.drop(1) }.toTypedArray()
    )

    fun saveDraftNow() {
        draftStorage.saveSnapshot(
            session = session,
            financing = financing,
            pricing = pricing,
            workingCapital = workingCapital,
            kamVault = kamVault
        )
    }

    fun selectTab(index: Int) {
        session.selectedTabIndex.value = index.coerceIn(0, 3)
    }

    fun selectVaultSubTab(index: Int) {
        session.vaultSubTabIndex.value = index.coerceIn(0, 2)
    }

    fun navigateToDealScoring() {
        session.vaultSubTabIndex.value = 0
        selectTab(3)
    }

    fun updateBatchVolume(rawUnits: String) {
        if (rawUnits.isBlank()) {
            dealApprovalVolumeUnits.value = ""
            recalculateDealScoring()
            updateKamCorridor()
            return
        }
        val vol = rawUnits.toCleanInt()?.coerceAtLeast(0) ?: return
        dealApprovalVolumeUnits.value = vol.toString()
        recalculateDealScoring()
        updateKamCorridor()
        if (vol > 0) {
            session.emitLocalized(
                "Batch volume updated: $vol pcs",
                "Объем партии обновлен: $vol шт"
            )
        }
    }

    fun setRememberDraftEnabled(enabled: Boolean) {
        session.isRememberDraftEnabled.value = enabled
        draftStorage.setRememberEnabled(enabled)
        if (enabled) {
            saveDraftNow()
            session.emitLocalized(
                "Auto-save enabled for next meeting",
                "Автосохранение данных к встрече включено"
            )
        } else {
            session.emitLocalized(
                "Auto-save disabled and draft cleared",
                "Автосохранение выключено, черновик очищен"
            )
        }
    }

    fun recalculateAll() {
        val principal = principalAmount.value.toCleanDouble() ?: 0.0
        session.updateCurrencyConversion(principal)
        financing.updateFinancing()
        financing.updateMultiCreditCalculations()
        pricing.updateLandedCostCalculations()
        pricing.onMarginCostOrPriceChanged()
        pricing.updateWaterfallCalculations()
        pricing.updatePromoCalculations()
        workingCapital.updateLtvCalculations()
        workingCapital.updateFunnelCalculations()
        workingCapital.updatePnlCalculations()
        workingCapital.updatePaymentTermsCalculations()
        workingCapital.updateCashGapCalculations()
        workingCapital.updateFxStressCalculations()
        workingCapital.updateHurdleRoicCalculations()
        kamVault.updatePlanFactCalculations()
        kamVault.updateKamCorridor()
        kamVault.updateKamSla()
        kamVault.updateTradeOff()
        kamVault.updateRebateSimulation()
        kamVault.recalculateDealScoring()
    }

    // --- Session & Currency Actions ---
    fun toggleLanguage() {
        session.appLanguage.value = session.appLanguage.value.toggle()
        recalculateDealScoring()
    }

    fun setLanguage(lang: AppLanguage) {
        session.appLanguage.value = lang
        recalculateDealScoring()
    }

    fun toggleTheme() = session.toggleTheme()
    fun setPrivacyMode(enabled: Boolean) = session.setPrivacyMode(enabled)

    fun setTargetCurrency(code: String) {
        session.setTargetCurrency(code, principalAmount.value.toCleanDouble() ?: 0.0)
        updateMultiCreditCalculations()
    }

    fun updateCurrencyConversion() =
        session.updateCurrencyConversion(principalAmount.value.toCleanDouble() ?: 0.0)

    fun selectActiveCurrency(code: String) {
        session.selectActiveCurrency(code, principalAmount.value.toCleanDouble() ?: 0.0)
        updateMultiCreditCalculations()
    }

    fun addCustomCurrency(code: String, name: String, symbol: String, rateToBaseUsd: Double) {
        session.addCustomCurrency(code, name, symbol, rateToBaseUsd, principalAmount.value.toCleanDouble() ?: 0.0)
        updateMultiCreditCalculations()
    }

    fun setClientCountryEnabled(enabled: Boolean) {
        session.isClientCountryEnabled.value = enabled
        if (!enabled) {
            session.fxRateMode.value = FxRateMode.MARKET_BANK
        }
        refreshLiveFxRates()
    }

    fun setFxCountryRegion(region: FxCountryRegion) {
        session.fxCountryRegion.value = region
        refreshLiveFxRates()
    }

    fun setFxRateMode(mode: FxRateMode) {
        session.fxRateMode.value = mode
        if (session.fxAvailablePoints.value.isNotEmpty()) {
            val chosen = session.applyBestOrSelectedFxPoint(principalAmount.value.toCleanDouble() ?: 0.0)
            updateMultiCreditCalculations()
            if (chosen != null) {
                session.emitLocalized(
                    "FX mode: ${chosen.providerNameEn}",
                    "Режим курса: ${chosen.providerNameRu}"
                )
            }
        } else {
            refreshLiveFxRates()
        }
    }

    fun setFxAutoBestEnabled(enabled: Boolean) {
        val chosen = session.setFxAutoBestEnabled(enabled, principalAmount.value.toCleanDouble() ?: 0.0)
        if (chosen != null) {
            updateMultiCreditCalculations()
            session.emitLocalized(
                "Auto-selected best point: ${chosen.providerNameEn}",
                "Автовыбор лучшей точки: ${chosen.providerNameRu}"
            )
        }
    }

    fun selectManualFxPoint(pointId: String) {
        val chosen = session.selectManualFxPoint(pointId, principalAmount.value.toCleanDouble() ?: 0.0)
        if (chosen != null) {
            updateMultiCreditCalculations()
            session.emitLocalized(
                "Selected rate point: ${chosen.providerNameEn}",
                "Выбрана точка курса: ${chosen.providerNameRu}"
            )
        }
    }

    fun refreshLiveFxRates() {
        if (com.example.util.OfflineMode.strict) {
            session.emitLocalized("Strict offline · use a manual rate", "Строгий офлайн · введите курс вручную")
            return
        }
        if (session.isFxRatesRefreshing.value) return
        viewModelScope.launch {
            session.isFxRatesRefreshing.value = true
            session.fxLastError.value = null
            try {
                val region = session.fxCountryRegion.value
                val useCountry = session.isClientCountryEnabled.value
                val outcome = fxRatesService.fetchRatesForCountry(region, useCountry)
                if (outcome.points.isNotEmpty()) {
                    session.fxAvailablePoints.value = outcome.points
                    session.fxLastUpdatedAt.value = outcome.fetchedAtMillis
                    val chosen = session.applyBestOrSelectedFxPoint(principalAmount.value.toCleanDouble() ?: 0.0)
                    updateMultiCreditCalculations()
                    if (chosen != null) {
                        session.emitLocalized(
                            "Updated (${outcome.points.size} points): ${chosen.providerNameEn}",
                            "Курсы обновлены (${outcome.points.size} точек): ${chosen.providerNameRu}"
                        )
                    }
                } else {
                    val errRu = "Не удалось загрузить онлайн-курсы (проверьте интернет)"
                    val errEn = "Unable to fetch live FX rates (check connection)"
                    session.fxLastError.value = if (session.appLanguage.value == AppLanguage.RU) errRu else errEn
                    session.emitLocalized(errEn, errRu)
                }
            } finally {
                session.isFxRatesRefreshing.value = false
            }
        }
    }

    fun formatCurrency(amount: Double): String = session.formatCurrency(amount)

    // --- Financing & Multi-Currency Actions ---
    fun updateFinancing() = financing.updateFinancing()
    fun applyPolicyRate(field: LoanRateField, rate: Double) = financing.applyPolicyRate(field, rate)
    fun setAmortizationScheme(scheme: AmortizationScheme) = financing.setAmortizationScheme(scheme)
    fun setCustomMonthlyPayment(value: String) = financing.setCustomMonthlyPayment(value)
    fun clearCustomMonthlyPayment() = financing.clearCustomMonthlyPayment()
    fun setCustomGraceMonthlyPayment(value: String) = financing.setCustomGraceMonthlyPayment(value)
    fun toggleGracePeriod(enabled: Boolean) = financing.toggleGracePeriod(enabled)
    fun setPaymentFrequency(freq: PaymentFrequency) = financing.setPaymentFrequency(freq)

    fun toggleCreditCurrency(code: String) = financing.toggleCreditCurrency(code)
    fun setCreditCurrenciesCount(count: Int) = financing.setCreditCurrenciesCount(count)
    fun updateCreditCurrencyRate(code: String, rate: Double) = financing.updateCreditCurrencyRate(code, rate)
    fun updateCreditAllocation(code: String, alloc: Double) = financing.updateCreditAllocation(code, alloc)
    fun setCreditHedgeEnabled(enabled: Boolean) = financing.setCreditHedgeEnabled(enabled)
    fun updateMultiCreditCalculations() = financing.updateMultiCreditCalculations()

    fun importDealToMultiCredit() {
        val scoring = dealScoringResult.value
        val p = if (scoring.totalRevenue > 0.0) {
            scoring.totalRevenue
        } else {
            val vol = dealApprovalVolumeUnits.value.toCleanInt() ?: 0
            val sp = dealApprovalSellingPrice.value.toCleanDouble() ?: 0.0
            if (sp > 0.0 && vol > 0) sp * vol else (principalAmount.value.toCleanDouble() ?: 0.0)
        }
        val t = tenureMonths.value.toCleanInt() ?: 0
        creditPrincipal.value = if (p > 0.0) session.formatCleanNum(p) else ""
        creditTenureMonths.value = if (t > 0) t.toString() else ""
        updateMultiCreditCalculations()
        session.emitLocalized(
            "Deal data imported to multi-currency credit calculator: ${formatCurrency(p)}",
            "Данные сделки импортированы в мультивалютный кредитный калькулятор: ${formatCurrency(p)}"
        )
    }

    fun applyCreditHedgedRateToFinancing() {
        val result = multiCreditResult.value
        if (result.hasMissingFxRates) {
            val missingCodes = result.missingFxCurrencyCodes.joinToString(", ")
            session.emitLocalized(
                "Missing FX rate for $missingCodes; cannot apply financing rate",
                "Нет курса для $missingCodes; невозможно применить ставку"
            )
            return
        }
        val hedgedRate = result.weightedEffectiveRateWithHedgePct
        val rateFormatted = session.formatCleanNum(hedgedRate)
        annualInterestRate.value = rateFormatted
        updateFinancing()
        dealApprovalFinancingRate.value = rateFormatted
        recalculateDealScoring()
        session.emitLocalized(
            "Deal financing rate updated: ${annualInterestRate.value}% (basket & hedge adjusted)",
            "Ставка финансирования сделки обновлена: ${annualInterestRate.value}% (с учетом корзины и хеджа)"
        )
    }

    // --- Landed Cost, Margin, Waterfall & Promo Actions ---
    fun updateLandedCostCalculations() = pricing.updateLandedCostCalculations()
    fun setLandedReverseMode(reverse: Boolean) = pricing.setLandedReverseMode(reverse)
    fun applyCargoCategory(category: CargoCategory) = pricing.applyCargoCategory(category)
    fun applyCountryTradeProfile(country: CountryTradeProfile) = pricing.applyCountryTradeProfile(country)
    fun recalculateCustomCoefficient() = pricing.recalculateCustomCoefficient()
    fun calibrateCoefficientFromPrices() = pricing.calibrateCoefficientFromPrices()
    fun transferLandedCostToMarginSolver() = pricing.transferLandedCostToMarginSolver()
    fun applyFobLandedCostToMargin(landedCost: Double) = pricing.applyFobLandedCostToMargin(landedCost)

    fun transferLandedCostToDeal() {
        val landed = landedCostResult.value.inventoryCost
        val costStr = if (landed > 0.0) session.formatCleanNum(landed) else ""
        dealApprovalCostPrice.value = costStr

        val currentPrice = dealApprovalSellingPrice.value.toCleanDouble() ?: 0.0
        if (landed > 0.0 && currentPrice <= landed) {
            val suggestedPrice = landed / (1.0 - 0.35)
            dealApprovalSellingPrice.value = session.formatCleanNum(suggestedPrice)
        }
        clearNominalNpvTracking()
        recalculateDealScoring()

        val vol = dealApprovalVolumeUnits.value.toCleanInt() ?: 0
        val sp = dealApprovalSellingPrice.value.toCleanDouble() ?: 0.0
        val totalDealValue = sp * vol
        if (totalDealValue > 0.0) {
            principalAmount.value = session.formatCleanNum(totalDealValue)
            updateFinancing()
            pnlCogs.value = session.formatCleanNum(landed * vol)
            pnlRevenue.value = session.formatCleanNum(totalDealValue)
        }
        unitCost.value = costStr
        unitPrice.value = dealApprovalSellingPrice.value
        updatePnlCalculations()

        marginCostInput.value = costStr
        marginPriceInput.value = dealApprovalSellingPrice.value
        onMarginCostOrPriceChanged()

        session.emitLocalized(
            "Deal COGS updated from Landed Cost (${formatCurrency(landed)} × $vol pcs)",
            "Себестоимость сделки обновлена из FOB (${formatCurrency(landed)} × $vol шт)"
        )
    }

    fun onMarginCostOrPriceChanged(newCost: String? = null, newPrice: String? = null) =
        pricing.onMarginCostOrPriceChanged(newCost, newPrice)
    internal fun previewPricingTarget(target: Double, isMarkup: Boolean) {
        // Typing a target without a cost must not write a fictitious zero selling price.
        if (marginCostInput.value.toCleanDouble() == null) return
        if (isMarkup) pricing.applyMarkupPercentPreset(target, notify = false)
        else pricing.applyMarginPercentPreset(target, notify = false)
    }

    fun applyMarginPercentPreset(marginPct: Double) = pricing.applyMarginPercentPreset(marginPct)
    fun applyMarkupPercentPreset(markupPct: Double) = pricing.applyMarkupPercentPreset(markupPct)

    fun updateWaterfallCalculations() = pricing.updateWaterfallCalculations()
    fun importCogsFromLandedCost() = pricing.importCogsFromLandedCost()

    fun applyWaterfallToMarginSolver() {
        val wf = waterfallResult.value
        val net = wf.netNetPrice
        val cogs = wf.supplierCogs
        val costStr = if (cogs > 0.0) session.formatCleanNum(cogs) else ""
        val netStr = session.formatCleanNum(net)
        onMarginCostOrPriceChanged(newCost = costStr, newPrice = netStr)
        dealApprovalCostPrice.value = costStr
        dealApprovalSellingPrice.value = if (wf.retailerPurchasePrice > 0.0) {
            session.formatCleanNum(wf.retailerPurchasePrice)
        } else {
            netStr
        }
        dealApprovalDiscountPct.value = waterfallFrontDiscount.value
        dealApprovalBonusPct.value = waterfallBackBonus.value
        dealApprovalLogisticsCost.value = if (wf.logisticsCostPerUnit > 0.0) {
            session.formatCleanNum(wf.logisticsCostPerUnit)
        } else {
            waterfallLogistics.value
        }
        clearNominalNpvTracking()
        recalculateDealScoring()
        session.emitLocalized(
            "Net-Net price (${formatCurrency(net)}) transferred to margin solver and deal desk",
            "Чистая цена (${formatCurrency(net)}) передана в расчет маржи и сделку"
        )
    }

    fun applyWaterfallToPnl() {
        // Keep sales and delivery expense separate even when freight exceeds sales.
        val waterfall = waterfallResult.value
        val net = waterfall.invoicePrice.toBigDecimal().subtract(waterfall.backBonusAmount.toBigDecimal()).toDouble()
        val cogs = (waterfall.supplierCogs.toBigDecimal() + waterfall.logisticsCostPerUnit.toBigDecimal()).toDouble()
        unitPrice.value = if (net > 0.0) session.formatCleanNum(net) else ""
        unitCost.value = if (cogs > 0.0) session.formatCleanNum(cogs) else ""
        val vol = dealApprovalVolumeUnits.value.toCleanInt() ?: 0
        if (vol > 0) {
            pnlRevenue.value = session.formatCleanNum(net * vol)
            pnlCogs.value = session.formatCleanNum(cogs * vol)
        }
        updatePnlCalculations()
        session.emitLocalized(
            "Net-Net price and cost transferred to P&L (× $vol pcs)",
            "Net-Net цена и себестоимость переданы в P&L (× $vol шт)"
        )
    }

    fun updatePromoCalculations() = pricing.updatePromoCalculations()
    fun importPromoFromWaterfall() = pricing.importPromoFromWaterfall()

    // --- SaaS Funnel, P&L, Terms, Cash Gap, FX Stress & Hurdle ROIC Actions ---
    fun updateLtvCalculations() = workingCapital.updateLtvCalculations()
    fun updateFunnelCalculations() = workingCapital.updateFunnelCalculations()
    fun updatePnlCalculations() = workingCapital.updatePnlCalculations()
    fun setTornadoDeltaPct(pct: Double) = workingCapital.setTornadoDeltaPct(pct)
    fun updateTornadoCalculations() = workingCapital.updateTornadoCalculations()
    fun applyRoiPnlForecast(forecast: RoiPnlForecast) = workingCapital.applyRoiPnlForecast(forecast)

    fun updatePaymentTermsCalculations() = workingCapital.updatePaymentTermsCalculations()

    private fun clearNominalNpvTracking() = session.clearNominalNpvTracking()

    private fun resolveNominalSellingPriceBeforeNpv(): Double =
        session.resolveNominalSellingPriceBeforeNpv(dealApprovalSellingPrice.value.toCleanDouble() ?: 0.0)

    fun importTermsFromDeal() {
        val vol = dealApprovalVolumeUnits.value.toCleanInt() ?: 0
        val nominalSp = resolveNominalSellingPriceBeforeNpv()
        val d = (dealApprovalDiscountPct.value.toCleanDouble() ?: 0.0).coerceIn(0.0, 100.0) / 100.0
        val b = (dealApprovalBonusPct.value.toCleanDouble() ?: 0.0).coerceIn(0.0, 100.0) / 100.0
        val logistics = (dealApprovalLogisticsCost.value.toCleanDouble() ?: 0.0).coerceAtLeast(0.0)
        val nominalUnitNetNet = kotlin.math.max(0.0, nominalSp * (1.0 - d) * (1.0 - b) - logistics)
        val dealTotal = if (nominalSp > 0.0 && vol > 0) {
            nominalUnitNetNet * vol
        } else {
            principalAmount.value.toCleanDouble() ?: 0.0
        }
        termsDealAmount.value = if (dealTotal > 0.0) session.formatCleanNum(dealTotal) else ""
        termsDays.value = dealApprovalPaymentDays.value
        termsAnnualRate.value = dealApprovalFinancingRate.value
        updatePaymentTermsCalculations()
        session.emitLocalized(
            "Deal terms imported (Nominal: ${formatCurrency(dealTotal)} × $vol pcs, Days: ${termsDays.value})",
            "Условия сделки импортированы (База: ${formatCurrency(dealTotal)} × $vol шт, Отсрочка: ${termsDays.value} дн.)"
        )
    }

    fun applyEffectiveNetToDeal() {
        val nominalSp = resolveNominalSellingPriceBeforeNpv()
        val npv = paymentTermsResult.value.netPresentValue
        val vol = dealApprovalVolumeUnits.value.toCleanInt() ?: 0
        if (vol > 0 && npv > 0.0) {
            val d = (dealApprovalDiscountPct.value.toCleanDouble() ?: 0.0).coerceIn(0.0, 100.0) / 100.0
            val b = (dealApprovalBonusPct.value.toCleanDouble() ?: 0.0).coerceIn(0.0, 100.0) / 100.0
            val logistics = dealApprovalLogisticsCost.value.toCleanDouble() ?: 0.0
            val factor = (1 - d) * (1 - b)
            if (factor <= 0.0) {
                session.emitLocalized("NPV requires positive invoice proceeds", "Для NPV нужен положительный счёт")
                return
            }
            val amount = termsDealAmount.value.toCleanDouble() ?: return
            val imported = session.formatCleanNum((nominalSp * factor - logistics) * vol)
            val nominal = if (imported.toCleanDouble() == amount) nominalSp else (amount / vol + logistics) / factor
            dealApprovalFinancingRate.value = termsAnnualRate.value
            dealApprovalPaymentDays.value = termsDays.value
            session.nominalBaseUnitPriceBeforeNpv = nominal
            session.lastAppliedNpvUnitPrice = dealApprovalSellingPrice.value.toCleanDouble() ?: 0.0
            session.lastNpvVolumeUnits = vol
            session.isDealPriceNpvAdjusted = true
            recalculateDealScoring()
        }
        val npvStr = if (npv > 0.0) session.formatCleanNum(npv) else ""
        principalAmount.value = npvStr
        updateFinancing()
        pnlRevenue.value = npvStr
        updatePnlCalculations()
        session.emitLocalized(
            "Deal amount adjusted for terms cost (NPV): ${formatCurrency(npv)}",
            "Сумма сделки скорректирована на стоимость отсрочки (NPV): ${formatCurrency(npv)}"
        )
    }

    fun updateCashGapCalculations() = workingCapital.updateCashGapCalculations()

    fun importDealToCashGap() {
        val scoring = dealScoringResult.value
        val rev = if (scoring.totalRevenue > 0.0) {
            scoring.totalRevenue
        } else {
            principalAmount.value.toCleanDouble() ?: 0.0
        }
        val realCogs = if (scoring.costPrice > 0.0 && scoring.volumeUnits > 0) {
            scoring.costPrice * scoring.volumeUnits
        } else if (rev > 0.0 && marginState.value.calculationMarginPct > 0.0) {
            rev * (1.0 - (marginState.value.calculationMarginPct / 100.0))
        } else {
            0.0
        }

        cashGapRevenue.value = if (rev > 0.0) session.formatCleanNum(rev) else ""
        cashGapCogs.value = if (realCogs > 0.0) session.formatCleanNum(realCogs) else ""
        cashGapCustomerDays.value = dealApprovalPaymentDays.value
        cashGapOverdraftRate.value = dealApprovalFinancingRate.value
        updateCashGapCalculations()
        session.emitLocalized(
            "Deal imported to Cash Gap (Revenue: ${formatCurrency(rev)}, COGS: ${formatCurrency(realCogs)}, DSO: ${cashGapCustomerDays.value}d)",
            "Сделка импортирована в кассовый разрыв (Выручка: ${formatCurrency(rev)}, Себестоимость: ${formatCurrency(realCogs)}, Отсрочка: ${cashGapCustomerDays.value} дн.)"
        )
    }

    fun updateFxStressCalculations() = workingCapital.updateFxStressCalculations()
    fun setFxStressForeignCurrency(curr: String) = workingCapital.setFxStressForeignCurrency(curr)
    fun updateHurdleRoicCalculations() = workingCapital.updateHurdleRoicCalculations()

    fun importDealToHurdleRoic() {
        val scoring = dealScoringResult.value
        val rev = if (scoring.totalRevenue > 0.0) {
            scoring.totalRevenue
        } else {
            principalAmount.value.toCleanDouble() ?: 0.0
        }
        val tiedUp = if (scoring.costPrice > 0.0 && scoring.volumeUnits > 0) {
            scoring.costPrice * scoring.volumeUnits
        } else if (rev > 0.0 && marginState.value.calculationMarginPct > 0.0) {
            rev * (1.0 - (marginState.value.calculationMarginPct / 100.0))
        } else {
            0.0
        }
        val netProfit = if (scoring.totalRevenue > 0.0) {
            scoring.profitAfterCostOfCapital
        } else if (rev > 0.0 && marginState.value.calculationMarginPct > 0.0) {
            rev * (marginState.value.calculationMarginPct / 100.0)
        } else {
            0.0
        }

        hurdleDealRevenue.value = if (rev > 0.0) session.formatCleanNum(rev) else ""
        hurdleNetProfit.value = if (netProfit != 0.0) session.formatCleanNum(netProfit) else ""
        hurdleTiedUpCapital.value = if (tiedUp > 0.0) session.formatCleanNum(tiedUp) else ""
        hurdleCycleDays.value = dealApprovalPaymentDays.value
        updateHurdleRoicCalculations()
        session.emitLocalized(
            "Deal synced to ROIC Hurdle Guardrail (Capital: ${formatCurrency(tiedUp)}, Profit: ${formatCurrency(netProfit)}, Cycle: ${hurdleCycleDays.value}d)",
            "Сделка синхронизирована с ROIC (Капитал: ${formatCurrency(tiedUp)}, Прибыль: ${formatCurrency(netProfit)}, Цикл: ${hurdleCycleDays.value} дн.)"
        )
    }

    // --- Plan-Fact, KAM Corridor, Give-Get, Commercial Analyst, Clients & Vault Actions ---
    fun updatePlanFactCalculations() = kamVault.updatePlanFactCalculations()

    fun importPlanFromCurrentDeal() {
        val scoring = dealScoringResult.value
        val sp = if (scoring.volumeUnits > 0 && scoring.sellingPrice > 0.0) {
            scoring.netNetPrice
        } else {
            dealApprovalSellingPrice.value.toCleanDouble() ?: 0.0
        }
        val vol = dealApprovalVolumeUnits.value.toCleanInt() ?: 0
        val cp = dealApprovalCostPrice.value.toCleanDouble() ?: 0.0
        val days = dealApprovalPaymentDays.value.toCleanInt() ?: 0
        val rate = dealApprovalFinancingRate.value.toCleanDouble() ?: 0.0

        planFactPlanIsNpvAdjusted.value = scoring.isNpvAdjusted
        planFactPlanPrice.value = if (sp != 0.0) session.formatCleanNum(sp) else ""
        planFactPlanVolume.value = if (vol > 0) vol.toString() else ""
        planFactPlanCost.value = if (cp > 0.0) session.formatCleanNum(cp) else ""
        planFactPlanDays.value = if (days > 0) days.toString() else ""
        planFactCapitalRate.value = if (rate > 0.0) session.formatCleanNum(rate) else ""

        updatePlanFactCalculations()
        session.emitLocalized(
            "Plan imported from Deal Desk (Price: ${formatCurrency(sp)}, Volume: $vol pcs, Cost: ${formatCurrency(cp)})",
            "План импортирован из сделки (Цена: ${formatCurrency(sp)}, Объем: $vol шт, Себестоимость: ${formatCurrency(cp)})"
        )
    }

    fun applyFactToPnl() {
        updatePlanFactCalculations()
        val actual = planFactResult.value
        if (!actual.hasActualData) return

        val ap = planFactActualPrice.value.toCleanDouble() ?: 0.0
        val av = actual.actualVolume
        val ac = planFactActualCost.value.toCleanDouble() ?: 0.0
        val totalRev = ap * av
        val totalCogs = ac * av

        pnlRevenue.value = if (totalRev != 0.0) session.formatCleanNum(totalRev) else ""
        pnlCogs.value = if (totalCogs > 0.0) session.formatCleanNum(totalCogs) else ""
        unitPrice.value = if (ap != 0.0) session.formatCleanNum(ap) else ""
        unitCost.value = if (ac > 0.0) session.formatCleanNum(ac) else ""
        updatePnlCalculations()
        session.emitLocalized(
            "Actual performance (${formatCurrency(totalRev)}) transferred to main P&L model",
            "Фактические результаты (${formatCurrency(totalRev)}) перенесены в P&L"
        )
    }

    fun updateKamCorridor() = kamVault.updateKamCorridor()
    fun selectKamScenario(type: KamScenarioType) = kamVault.selectKamScenario(type)
    fun updateKamSla() = kamVault.updateKamSla()
    fun updateKamOnePager() = kamVault.updateKamOnePager()
    fun toggleKamOnePager(show: Boolean) = kamVault.toggleKamOnePager(show)

    fun applyKamScenarioToDeal() {
        val scenario = kamCorridorResult.value.activeScenario
        val costStr = if (scenario.cogs > 0.0) session.formatCleanNum(scenario.cogs) else ""
        val netStr = if (scenario.netNetPrice > 0.0) session.formatCleanNum(scenario.netNetPrice) else ""
        val shelfStr = if (scenario.shelfPrice > 0.0) session.formatCleanNum(scenario.shelfPrice) else ""
        onMarginCostOrPriceChanged(newCost = costStr, newPrice = netStr)

        dealApprovalCostPrice.value = costStr
        dealApprovalSellingPrice.value = shelfStr
        dealApprovalDiscountPct.value = session.formatCleanNum(scenario.frontDiscountPct)
        dealApprovalBonusPct.value = session.formatCleanNum(scenario.backBonusPct)
        dealApprovalLogisticsCost.value = session.formatCleanNum(scenario.logisticsCost)
        dealApprovalPaymentDays.value = scenario.paymentDays.toString()
        clearNominalNpvTracking()
        recalculateDealScoring()

        val vol = dealApprovalVolumeUnits.value.toCleanInt() ?: 0
        if (vol > 0 && scenario.netNetPrice > 0.0) {
            principalAmount.value = session.formatCleanNum(scenario.netNetPrice * vol)
            updateFinancing()
        }

        session.emitLocalized(
            "Applied '${scenario.nameEn}' scenario to deal pricing & desk",
            "Применен сценарий '${scenario.nameRu}' к сделке и согласованию"
        )
    }

    fun setGiveConcessionType(type: GiveConcessionType) = kamVault.setGiveConcessionType(type)
    fun setGiveConcessionValue(value: String) = kamVault.setGiveConcessionValue(value)
    fun updateGiveGetCalculation() = kamVault.updateGiveGetCalculation()

    fun updateTradeOff() = kamVault.updateTradeOff()
    fun updateBasketItem(id: String, newVolume: Double, newPrice: Double, newCogs: Double) =
        kamVault.updateBasketItem(id, newVolume, newPrice, newCogs)
    fun addBasketItem(name: String, volume: Double, unitPrice: Double, unitCogs: Double, isKvi: Boolean) =
        kamVault.addBasketItem(name, volume, unitPrice, unitCogs, isKvi)
    fun removeBasketItem(id: String) = kamVault.removeBasketItem(id)
    fun resetBasketToDefaults() = kamVault.resetBasketToDefaults()
    fun updateRebateSimulation() = kamVault.updateRebateSimulation()

    fun applyTradeOffToTerms() {
        val days = tradeOffDeferralDays.value.toCleanInt() ?: 0
        val deal = tradeOffDealAmount.value.toCleanDouble() ?: 0.0
        val rate = tradeOffAnnualRate.value.toCleanDouble() ?: 0.0
        termsDays.value = if (days > 0) days.toString() else ""
        termsDealAmount.value = if (deal > 0.0) session.formatCleanNum(deal) else ""
        termsAnnualRate.value = if (rate > 0.0) session.formatCleanNum(rate) else ""
        updatePaymentTermsCalculations()

        dealApprovalPaymentDays.value = termsDays.value
        dealApprovalFinancingRate.value = termsAnnualRate.value
        recalculateDealScoring()
        session.emitLocalized(
            "Trade-off terms transferred to Payment Terms and Deal (Days: $days, Rate: $rate%)",
            "Условия отсрочки перенесены в условия платежа и сделку (Дней: $days, Ставка: $rate%)"
        )
    }

    fun applyBasketMarginToDeal() {
        val blendedMargin = blendedBasketResult.value.blendedMarginPct
        applyMarginPercentPreset(blendedMargin)

        val cp = dealApprovalCostPrice.value.toCleanDouble() ?: 0.0
        if (cp > 0.0 && blendedMargin in 0.01..99.99) {
            val targetNetNet = cp / (1.0 - blendedMargin / 100.0)
            val d = (dealApprovalDiscountPct.value.toCleanDouble() ?: 0.0).coerceIn(0.0, 100.0) / 100.0
            val b = (dealApprovalBonusPct.value.toCleanDouble() ?: 0.0).coerceIn(0.0, 100.0) / 100.0
            val logistics = (dealApprovalLogisticsCost.value.toCleanDouble() ?: 0.0).coerceAtLeast(0.0)
            val effFactor = (1.0 - d) * (1.0 - b)
            val newPrice = if (effFactor > 0.0) {
                (targetNetNet + logistics) / effFactor
            } else {
                targetNetNet
            }
            dealApprovalSellingPrice.value = session.formatCleanNum(newPrice)
            clearNominalNpvTracking()
            recalculateDealScoring()
        }
        val pctLabel = String.format(Locale.US, "%.1f", blendedMargin)
        session.emitLocalized(
            "Blended basket margin ($pctLabel%) applied to Margin Solver and Deal",
            "Средневзвешенная маржа корзины ($pctLabel%) применена к расчету маржи и сделке"
        )
    }

    fun recalculateDealScoring() {
        val prior = dealScoringResult.value
        kamVault.recalculateDealScoring()
        val updated = dealScoringResult.value
        // Refresh only transferred values that the user has left untouched.
        if (prior.isNpvAdjusted && updated.isNpvAdjusted && prior.totalRevenue != updated.totalRevenue) {
            val next = session.formatCleanNum(updated.totalRevenue)
            if (principalAmount.value.toCleanDouble() == prior.totalRevenue) {
                principalAmount.value = next
                updateFinancing()
            }
            if (pnlRevenue.value.toCleanDouble() == prior.totalRevenue) {
                pnlRevenue.value = next
                updatePnlCalculations()
            }
        }
    }
    private fun validForSave(): Boolean {
        val shares = listOf(churnRatePct, grossMarginPct, waterfallVat, waterfallRetailerMargin, waterfallFrontDiscount,
            waterfallBackBonus, cashGapPrepaidPct, cashGapFactoringAdvancePct, fxHedgedPct, promoDiscountPct,
            termsCashDiscount, tradeOffAnnualRate, rebateBaseMarginPct, dealApprovalDiscountPct, dealApprovalBonusPct)
        if (tradeOffDiscountPct.value.isNotBlank() && tradeOffDiscountPct.value.toCleanDouble()?.let { it in 0.0..50.0 } != true) {
            session.emitLocalized("Trade-off discount must be 0–50%.", "Скидка при сравнении с отсрочкой должна быть от 0 до 50%.")
            return false
        }
        if (shares.any { it.value.isNotBlank() && it.value.toCleanDouble()?.let { n -> n in 0.0..100.0 } != true }) {
            session.emitLocalized("Check percentages. Shares must be 0–100%.",
                "Проверьте процентные поля. Доли должны быть от 0 до 100%.")
            return false
        }
        updateFinancing()
        recalculateDealScoring()
        val validPnl = with(com.example.domain.calculator.FinancialLimits) {
            validNumber(pnlDurationMonths.value, MONTHS.toDouble()) &&
                listOf(pnlCogs, pnlOpex, pnlInvestment, fixedCosts, unitCost).all { validNumber(it.value, MONEY) } &&
                listOf(pnlRevenue, unitPrice).all { validNumber(it.value.removePrefix("-"), MONEY) }
        }
        if (amortization.value.inputError != null || !kamVault.termsValid() || !kamVault.planFactValid() ||
            !validPnl || (currentFinancingSnapshot().hasData && tenureMonths.value.isBlank()) ||
            (isGracePeriodEnabled.value && (graceTenureMonths.value.toCleanInt() ?: 0) == 0)) {
            session.emitLocalized("Check the loan and deal fields before saving.",
                "Проверьте поля кредита и сделки перед сохранением.")
            return false
        }
        return true
    }

    fun submitDealForApproval() { if (validForSave()) kamVault.submitDealForApproval() }
    fun approveDeal() { if (validForSave()) kamVault.approveDeal() }
    fun rejectDeal(reason: String = "") = kamVault.rejectDeal(reason)
    fun selectClient(clientId: String) = kamVault.selectClient(clientId)
    fun saveClientProfile(profile: ClientNegotiationProfile, isNew: Boolean) =
        kamVault.saveClientProfile(profile, isNew)
    fun deleteClientProfile(clientId: String) = kamVault.deleteClientProfile(clientId)
    fun addNegotiationRound(
        clientId: String,
        buyerDemands: String,
        kamCounter: String,
        discountPct: Double,
        bonusPct: Double,
        termsDays: Int,
        outcome: String
    ) = kamVault.addNegotiationRound(clientId, buyerDemands, kamCounter, discountPct, bonusPct, termsDays, outcome)

    fun dismissLegacyDealNotice() = kamVault.dismissLegacyDealNotice()

    private fun currentFinancingSnapshot(): FinancingSnapshot {
        val finPrincipal = principalAmount.value.toCleanDouble() ?: 0.0
        val finRate = annualInterestRate.value.toCleanDouble() ?: 0.0
        val finTenure = tenureMonths.value.toCleanInt() ?: 0
        // A price transfer alone is not a bank loan and must not invent a one-month term.
        if (finTenure == 0 && annualInterestRate.value.isBlank() && !isGracePeriodEnabled.value &&
            downPayment.value.isBlank() && customMonthlyPayment.value.isBlank()) return FinancingSnapshot()
        return FinancingSnapshot(
            principal = finPrincipal,
            annualRatePct = finRate,
            tenureMonths = finTenure,
            frequency = paymentFrequency.value,
            periodicPayment = amortization.value.periodicPayment,
            downPayment = downPayment.value.toCleanDouble() ?: 0.0,
            scheme = amortizationScheme.value,
            isGraceEnabled = isGracePeriodEnabled.value,
            graceTenureMonths = graceTenureMonths.value.toCleanInt() ?: 0,
            graceInterestRatePct = graceInterestRate.value.toCleanDouble() ?: 0.0,
            postGraceInterestRatePct = postGraceInterestRate.value.toCleanDouble() ?: 0.0,
            customPayment = customMonthlyPayment.value.toCleanDouble() ?: 0.0,
            customGracePayment = customGraceMonthlyPayment.value.toCleanDouble() ?: 0.0,
            hasPostGraceRate = postGraceInterestRate.value.toCleanDouble() != null
        )
    }

    private fun currentPnlSnapshot(): PnlSnapshot = PnlSnapshot(
        revenue = pnlRevenue.value.toCleanDouble() ?: 0.0,
        cogs = pnlCogs.value.toCleanDouble() ?: 0.0,
        opex = pnlOpex.value.toCleanDouble() ?: 0.0,
        investment = pnlInvestment.value.toCleanDouble() ?: 0.0,
        durationMonths = pnlDurationMonths.value.toCleanDouble() ?: 0.0,
        fixedCosts = fixedCosts.value.toCleanDouble() ?: 0.0,
        unitPrice = unitPrice.value.toCleanDouble() ?: 0.0,
        unitCost = unitCost.value.toCleanDouble() ?: 0.0
    )

    fun saveCurrentDeal() {
        if (!validForSave()) return
        val currentScoring = dealScoringResult.value
        val fin = currentFinancingSnapshot()
        val pnlSnap = currentPnlSnapshot()
        val activeDealValue = if (currentScoring.totalRevenue > 0.0) {
            currentScoring.totalRevenue
        } else {
            fin.principal
        }
        kamVault.saveDealScenario(
            principal = activeDealValue,
            interestRatePct = fin.annualRatePct,
            tenureMonths = fin.tenureMonths,
            frequency = fin.frequency,
            periodicPayment = fin.periodicPayment,
            ltv = ltvMetrics.value.ltv ?: 0.0,
            ltvCacRatio = ltvMetrics.value.ltvCacRatio ?: 0.0,
            marginPct = if (currentScoring.totalRevenue > 0.0) currentScoring.netNetMarginPct else marginState.value.marginPct,
            markupPct = marginState.value.markupPct,
            roiPct = pnlModel.value.roiPct,
            paybackMonths = if (pnlModel.value.initialInvestment > 0.0 && pnlModel.value.isPaybackAchievable) pnlModel.value.paybackMonths else 0.0,
            hasFinancingSnapshot = fin.hasData,
            financingPrincipal = fin.principal,
            fullFinancingSnapshot = fin,
            pnlSnapshot = pnlSnap
        )
    }

    fun loadDeal(deal: SavedDeal) {
        generation++
        session.openId.value = deal.id
        originalDeal = deal
        val legacy = deal.moduleInputs.isEmpty()
        session.negotiation.clear()
        aiExport.resetSessionState()
        selectedClientId.value = null
        draftStorage.loadModules(emptyModules, financing, pricing, workingCapital, kamVault)
        dealTitle.value = deal.title
        clientName.value = deal.clientName
        selectedCurrency.value = deal.currencyCode
        activeCurrency.value = CurrencyEngine.findByCode(deal.currencyCode, customCurrencies.value)

        if (deal.hasFinancingSnapshot) {
            principalAmount.value = if (deal.financingPrincipal > 0.0) session.formatCleanNum(deal.financingPrincipal) else ""
            annualInterestRate.value = if (deal.interestRatePct > 0.0) session.formatCleanNum(deal.interestRatePct) else ""
            tenureMonths.value = if (deal.tenureMonths > 0) deal.tenureMonths.toString() else ""
            paymentFrequency.value = deal.frequency
            downPayment.value = if (deal.financingDownPayment > 0.0) session.formatCleanNum(deal.financingDownPayment) else ""
            amortizationScheme.value = enumValues<AmortizationScheme>().firstOrNull { it.name == deal.financingScheme }
                ?: AmortizationScheme.ANNUITY
            isGracePeriodEnabled.value = deal.financingIsGraceEnabled
            graceTenureMonths.value = if (deal.financingIsGraceEnabled && deal.financingGraceTenureMonths > 0) {
                deal.financingGraceTenureMonths.toString()
            } else ""
            graceInterestRate.value = if (deal.financingIsGraceEnabled && deal.financingGraceInterestRatePct > 0.0) {
                session.formatCleanNum(deal.financingGraceInterestRatePct)
            } else ""
            postGraceInterestRate.value = if (deal.financingIsGraceEnabled &&
                (deal.financingHasPostGraceRate || deal.financingPostGraceInterestRatePct > 0.0)
            ) {
                session.formatCleanNum(deal.financingPostGraceInterestRatePct)
            } else ""
            customMonthlyPayment.value = if (deal.financingCustomPayment > 0.0) {
                session.formatCleanNum(deal.financingCustomPayment)
            } else ""
            val gracePayment = deal.financingCustomGracePayment ?: deal.financingCustomPayment
            customGraceMonthlyPayment.value = if (gracePayment > 0.0) session.formatCleanNum(gracePayment) else ""
        } else if (legacy && !deal.hasDealTermsSnapshot && !deal.hasPnlSnapshot && (deal.dealValue > 0.0 || deal.interestRatePct > 0.0 || deal.tenureMonths > 0)) {
            principalAmount.value = if (deal.dealValue > 0.0) session.formatCleanNum(deal.dealValue) else ""
            annualInterestRate.value = if (deal.interestRatePct > 0.0) session.formatCleanNum(deal.interestRatePct) else ""
            tenureMonths.value = if (deal.tenureMonths > 0) deal.tenureMonths.toString() else ""
            paymentFrequency.value = deal.frequency
            downPayment.value = ""
            amortizationScheme.value = AmortizationScheme.ANNUITY
            isGracePeriodEnabled.value = false
            graceTenureMonths.value = ""
            graceInterestRate.value = ""
            postGraceInterestRate.value = ""
            customMonthlyPayment.value = ""
            customGraceMonthlyPayment.value = ""
        } else {
            principalAmount.value = ""
            annualInterestRate.value = ""
            tenureMonths.value = ""
            paymentFrequency.value = PaymentFrequency.MONTHLY
            downPayment.value = ""
            amortizationScheme.value = AmortizationScheme.ANNUITY
            isGracePeriodEnabled.value = false
            graceTenureMonths.value = ""
            graceInterestRate.value = ""
            postGraceInterestRate.value = ""
            customMonthlyPayment.value = ""
            customGraceMonthlyPayment.value = ""
        }

        updateFinancing()
        updateMultiCreditCalculations()

        val restoredStatus = enumValues<DealApprovalStatus>().firstOrNull { it.name == deal.approvalStatus }
            ?: DealApprovalStatus.DRAFT

        if (deal.hasDealTermsSnapshot) {
            dealApprovalSellingPrice.value = if (deal.dealSellingPrice > 0.0) session.formatCleanNum(deal.dealSellingPrice) else ""
            dealApprovalCostPrice.value = if (deal.dealCostPrice > 0.0) session.formatCleanNum(deal.dealCostPrice) else ""
            dealApprovalVolumeUnits.value = if (deal.dealVolumeUnits > 0) deal.dealVolumeUnits.toString() else ""
            dealApprovalDiscountPct.value = if (deal.dealOnInvoiceDiscountPct > 0.0) session.formatCleanNum(deal.dealOnInvoiceDiscountPct) else ""
            dealApprovalBonusPct.value = if (deal.dealOffInvoiceBonusPct > 0.0) session.formatCleanNum(deal.dealOffInvoiceBonusPct) else ""
            dealApprovalLogisticsCost.value = if (deal.dealLogisticsCostPerUnit > 0.0) session.formatCleanNum(deal.dealLogisticsCostPerUnit) else ""
            dealApprovalPaymentDays.value = if (deal.dealPaymentTermsDays > 0) deal.dealPaymentTermsDays.toString() else ""
            dealApprovalFinancingRate.value = if (deal.dealFinancingAnnualRatePct > 0.0) session.formatCleanNum(deal.dealFinancingAnnualRatePct) else ""

            if (deal.dealIsNpvAdjusted && deal.dealSellingPrice > 0.0) {
                session.nominalBaseUnitPriceBeforeNpv = deal.dealNominalSellingPriceBeforeNpv.takeIf { it > 0.0 } ?: deal.dealSellingPrice
                session.lastAppliedNpvUnitPrice = dealApprovalSellingPrice.value.toCleanDouble()
                session.lastNpvVolumeUnits = deal.dealVolumeUnits
                session.isDealPriceNpvAdjusted = true
            } else {
                clearNominalNpvTracking()
            }

            kamVault.recalculateDealScoring()
            kamVault.dealApprovalStatus.value = restoredStatus
            kamVault.loadedLegacyDealSummary.value = null

            val scoring = dealScoringResult.value
            val restoredNetUnit = if (scoring.volumeUnits > 0 && scoring.sellingPrice > 0.0) {
                scoring.netNetPrice
            } else {
                deal.dealSellingPrice
            }
            val restoredCogsUnit = if (deal.dealCostPrice > 0.0) deal.dealCostPrice else 0.0
            onMarginCostOrPriceChanged(
                newCost = if (restoredCogsUnit > 0.0) session.formatCleanNum(restoredCogsUnit) else "",
                newPrice = if (restoredNetUnit != 0.0) session.formatCleanNum(restoredNetUnit) else ""
            )

            if (legacy && !deal.hasPnlSnapshot) {
                pnlOpex.value = ""
                pnlInvestment.value = ""
                pnlDurationMonths.value = ""
                fixedCosts.value = ""
                val restoredRevenue = if (scoring.volumeUnits > 0 && scoring.sellingPrice > 0.0) {
                    java.math.BigDecimal.valueOf(scoring.netNetPrice)
                        .multiply(java.math.BigDecimal.valueOf(scoring.volumeUnits.toLong()))
                        .toDouble()
                } else if (scoring.totalRevenue > 0.0) {
                    scoring.totalRevenue
                } else {
                    deal.dealValue
                }
                val restoredTotalCogs = if (restoredCogsUnit > 0.0 && deal.dealVolumeUnits > 0) {
                    restoredCogsUnit * deal.dealVolumeUnits
                } else if (restoredRevenue > 0.0) {
                    (restoredRevenue * (1.0 - deal.marginPct / 100.0)).coerceAtLeast(0.0)
                } else {
                    0.0
                }
                pnlRevenue.value = if (restoredRevenue != 0.0) session.formatCleanNum(restoredRevenue) else ""
                pnlCogs.value = if (restoredTotalCogs > 0.0) session.formatCleanNum(restoredTotalCogs) else ""
                unitPrice.value = if (restoredNetUnit != 0.0) session.formatCleanNum(restoredNetUnit) else ""
                unitCost.value = if (restoredCogsUnit > 0.0) session.formatCleanNum(restoredCogsUnit) else ""
                updatePnlCalculations()
            }
        } else {
            val impliedCost = if (deal.dealValue > 0.0) (deal.dealValue * (1.0 - deal.marginPct / 100.0)).coerceAtLeast(0.0) else 0.0
            onMarginCostOrPriceChanged(
                newCost = if (deal.dealValue > 0.0) session.formatCleanNum(impliedCost) else "",
                newPrice = if (deal.dealValue > 0.0) session.formatCleanNum(deal.dealValue) else ""
            )
            if (legacy && !deal.hasPnlSnapshot) {
                pnlOpex.value = ""
                pnlInvestment.value = ""
                pnlDurationMonths.value = ""
                fixedCosts.value = ""
                pnlRevenue.value = if (deal.dealValue > 0.0) session.formatCleanNum(deal.dealValue) else ""
                pnlCogs.value = if (deal.dealValue > 0.0) session.formatCleanNum(impliedCost) else ""
                unitPrice.value = ""
                unitCost.value = ""
                updatePnlCalculations()
            }

            // Never reuse form volume/discounts or fabricate per-unit terms for legacy deals without snapshot
            dealApprovalSellingPrice.value = ""
            dealApprovalCostPrice.value = ""
            dealApprovalVolumeUnits.value = ""
            dealApprovalDiscountPct.value = ""
            dealApprovalBonusPct.value = ""
            dealApprovalLogisticsCost.value = ""
            dealApprovalPaymentDays.value = ""
            dealApprovalFinancingRate.value = ""
            clearNominalNpvTracking()
            kamVault.recalculateDealScoring()
            kamVault.dealApprovalStatus.value = restoredStatus
            kamVault.loadedLegacyDealSummary.value = if (!legacy || deal.hasFinancingSnapshot || deal.hasPnlSnapshot) null else deal
        }

        // An empty P&L in a versioned record is intentional. Only old totals
        // need the previous revenue and cost estimates.
        if (deal.hasPnlSnapshot || !legacy) {
            pnlRevenue.value = if (deal.pnlRevenue != 0.0) session.formatCleanNum(deal.pnlRevenue) else ""
            pnlCogs.value = if (deal.pnlCogs > 0.0) session.formatCleanNum(deal.pnlCogs) else ""
            pnlOpex.value = if (deal.pnlOpex > 0.0) session.formatCleanNum(deal.pnlOpex) else ""
            pnlInvestment.value = if (deal.pnlInvestment > 0.0) session.formatCleanNum(deal.pnlInvestment) else ""
            pnlDurationMonths.value = if (deal.pnlDurationMonths > 0.0) session.formatCleanNum(deal.pnlDurationMonths) else ""
            fixedCosts.value = if (deal.pnlFixedCosts > 0.0) session.formatCleanNum(deal.pnlFixedCosts) else ""
            unitPrice.value = if (deal.pnlUnitPrice != 0.0) session.formatCleanNum(deal.pnlUnitPrice) else ""
            unitCost.value = if (deal.pnlUnitCost > 0.0) session.formatCleanNum(deal.pnlUnitCost) else ""
            updatePnlCalculations()
        }

        planFactPlanIsNpvAdjusted.value = false
        if (deal.hasPlanFactData) {
            planFactPlanIsNpvAdjusted.value = deal.planFactPlanIsNpvAdjusted
            planFactPlanPrice.value = if (deal.planFactPlanPrice != 0.0) session.formatCleanNum(deal.planFactPlanPrice) else ""
            planFactPlanVolume.value = if (deal.planFactPlanVolume > 0) deal.planFactPlanVolume.toString() else ""
            planFactPlanCost.value = if (deal.planFactPlanCost > 0.0) session.formatCleanNum(deal.planFactPlanCost) else ""
            planFactPlanDays.value = if (deal.planFactPlanDays > 0) deal.planFactPlanDays.toString() else ""
            kamVault.restorePlanFactActuals(deal)
            planFactCapitalRate.value = if (deal.planFactCapitalRate > 0.0) session.formatCleanNum(deal.planFactCapitalRate) else ""
        } else if (deal.hasDealTermsSnapshot && legacy) {
            val scoring = dealScoringResult.value
            planFactPlanIsNpvAdjusted.value = scoring.isNpvAdjusted
            val planUnit = if (scoring.volumeUnits > 0 && scoring.sellingPrice > 0.0) {
                scoring.netNetPrice
            } else {
                deal.dealSellingPrice
            }
            val priceStr = if (planUnit != 0.0) session.formatCleanNum(planUnit) else ""
            val costStr = if (deal.dealCostPrice > 0.0) session.formatCleanNum(deal.dealCostPrice) else ""
            val volStr = if (deal.dealVolumeUnits > 0) deal.dealVolumeUnits.toString() else ""
            val daysStr = if (deal.dealPaymentTermsDays > 0) deal.dealPaymentTermsDays.toString() else ""
            val rateStr = if (deal.dealFinancingAnnualRatePct > 0.0) session.formatCleanNum(deal.dealFinancingAnnualRatePct) else ""
            planFactPlanPrice.value = priceStr
            planFactPlanVolume.value = volStr
            planFactPlanCost.value = costStr
            planFactPlanDays.value = daysStr
            planFactActualPrice.value = ""
            planFactActualVolume.value = ""
            planFactActualCost.value = ""
            planFactActualDays.value = ""
            planFactActualPenalties.value = ""
            planFactCapitalRate.value = rateStr
        } else {
            planFactPlanPrice.value = ""
            planFactPlanVolume.value = ""
            planFactPlanCost.value = ""
            planFactPlanDays.value = ""
            planFactActualPrice.value = ""
            planFactActualVolume.value = ""
            planFactActualCost.value = ""
            planFactActualDays.value = ""
            planFactActualPenalties.value = ""
            planFactCapitalRate.value = ""
        }
        val restored = draftStorage.loadModules(deal.moduleInputs, financing, pricing, workingCapital, kamVault)
        restoreContext(deal.moduleInputs)
        val legacySummary = kamVault.loadedLegacyDealSummary.value
        recalculateAll()
        kamVault.loadedLegacyDealSummary.value = legacySummary
        refreshForm()
        previous.value = liveForm.value
        session.savedForm = previous.value

        if (!restored && (deal.hasDealTermsSnapshot || deal.hasFinancingSnapshot || deal.hasPnlSnapshot)) {
            session.emitLocalized(
                "Loaded ${deal.title}. Additional module inputs are unavailable.",
                "Загружена сделка «${deal.title}». Данные дополнительных модулей недоступны."
            )
        } else if (restored || deal.hasDealTermsSnapshot || deal.hasFinancingSnapshot || deal.hasPnlSnapshot) {
            session.emitLocalized(
                "Loaded scenario: ${deal.title}",
                "Загружен сценарий: ${deal.title}"
            )
        } else {
            session.emitLocalized(
                "Loaded legacy totals for '${deal.title}' (per-unit terms not saved in older archive)",
                "Загружены архивные итоги «${deal.title}» (поштучные условия не сохранялись в старой записи)"
            )
        }
    }

    fun deleteDeal(dealId: String) = kamVault.deleteDeal(dealId)

    // --- Export, Auth & AI / OCR ---
    private fun buildActiveSavedDeal(): SavedDeal {
        val scoring = dealScoringResult.value
        val scoringRevenue = scoring.totalRevenue
        val currentDealValue = if (scoringRevenue > 0.0) {
            scoringRevenue
        } else {
            (dealApprovalSellingPrice.value.toCleanDouble() ?: 0.0) *
                (dealApprovalVolumeUnits.value.toCleanInt() ?: 0)
        }
        val fin = currentFinancingSnapshot()
        val pnlSnap = currentPnlSnapshot()
        return kamVault.attachPnlSnapshot(
            kamVault.attachFinancingSnapshot(
                kamVault.attachDealTermsSnapshot(
                    SavedDeal(
                        title = dealTitle.value,
                        clientName = clientName.value,
                        currencyCode = activeCurrency.value.code,
                        dealValue = if (currentDealValue > 0.0) currentDealValue else fin.principal,
                        ltv = ltvMetrics.value.ltv ?: 0.0,
                        ltvCacRatio = ltvMetrics.value.ltvCacRatio ?: 0.0,
                        marginPct = if (scoringRevenue > 0.0) scoring.netNetMarginPct else marginState.value.marginPct,
                        markupPct = marginState.value.markupPct,
                        roiPct = pnlModel.value.roiPct,
                        paybackMonths = if (pnlModel.value.initialInvestment > 0.0 && pnlModel.value.isPaybackAchievable) pnlModel.value.paybackMonths else 0.0,
                        updatedAt = System.currentTimeMillis()
                    )
                ),
                snapshot = fin
            ),
            snapshot = pnlSnap
        )
    }

    internal val exportChoice = MutableStateFlow<ReportFile?>(null)
    internal var pendingSave: ReportFile? = null

    internal fun captureReport(): DealReport {
        val deal = buildActiveSavedDeal()
        fun entered(vararg fields: StateFlow<String>) = fields.any { it.value.isNotBlank() }
        val hasPnl = entered(pnlRevenue, pnlCogs, pnlOpex, pnlInvestment, fixedCosts, unitPrice, unitCost)
        val hasLoan = deal.hasFinancingSnapshot && entered(principalAmount)
        return DealReport(
            deal = deal,
            scoring = dealScoringResult.value.takeIf { entered(dealApprovalSellingPrice, dealApprovalCostPrice, dealApprovalVolumeUnits) },
            cashGap = cashGapResult.value.takeIf { entered(cashGapRevenue, cashGapCogs) },
            pnl = pnlModel.value.takeIf { hasPnl },
            amortization = if (hasLoan) amortization.value.schedule.toList() else emptyList(),
            planFact = planFactResult.value.takeIf {
                entered(planFactPlanPrice, planFactPlanVolume, planFactPlanCost, planFactActualPrice,
                    planFactActualVolume, planFactActualCost, planFactActualPenalties)
            },
            pricing = marginState.value.takeIf { entered(marginCostInput, marginPriceInput) },
            waterfall = waterfallResult.value.takeIf { entered(waterfallRsp, waterfallCogs, waterfallLogistics) },
            landed = landedCostResult.value.takeIf { entered(fobPriceInput, targetLandedCostInput) },
            giveGet = giveGetResult.value.takeIf { entered(giveConcessionValue) },
            tornado = tornadoResult.value.takeIf { hasPnl },
            loan = amortization.value.takeIf { hasLoan },
            status = dealApprovalStatus.value
        )
    }

    internal fun requestExport(format: ExportFormat) {
        if (format == ExportFormat.REGISTRY) {
            val saved = savedDeals.value
            if (saved.isEmpty()) session.emitLocalized("No saved deals to export.", "Нет сохранённых сделок для экспорта.")
            else exportChoice.value = ReportFile.registry(saved)
            return
        }
        if (!validForSave()) return
        val report = captureReport()
        if (report.isEmpty) {
            session.emitLocalized("Enter deal data before exporting.", "Сначала заполните данные сделки.")
            return
        }
        exportChoice.value = ReportFile.model(format, report)
    }

    internal fun saveDocument(context: Context, file: ReportFile, uri: android.net.Uri) {
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) { file.save(context, uri) }
                session.emitLocalized("Document saved", "Документ сохранён")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val reason = e.localizedMessage ?: e.javaClass.simpleName
                session.emitLocalized("Could not save the document: $reason", "Не удалось сохранить документ. $reason")
            }
        }
    }

    internal fun shareDocument(context: Context, file: ReportFile) {
        val app = context.applicationContext
        viewModelScope.launch {
            try {
                val chooser = withContext(Dispatchers.IO) { file.chooser(app, file.prepareShare(app)) }
                context.startActivity(chooser)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val reason = e.localizedMessage ?: e.javaClass.simpleName
                session.emitLocalized("Could not share the document: $reason", "Не удалось передать документ. $reason")
            }
        }
    }

    fun exportProductFlyerPdf(context: Context) = aiExport.exportProductFlyerPdf(context)

    fun signInWithGoogle(activityContext: Context) {
        if (com.example.util.OfflineMode.strict) return
        viewModelScope.launch {
            val result = authRepository.signInWithGoogle(activityContext)
            result.onSuccess { user ->
                session.emitMessage("Connected as ${user.displayName ?: user.email}")
                dealRepository.startFirestoreSync(viewModelScope)
                clientRepository.startFirestoreSync(viewModelScope)
            }.onFailure { e ->
                session.emitMessage("Sign-in cancelled or failed: ${e.message}")
            }
        }
    }

    fun signOut() {
        viewModelScope.launch {
            withContext(NonCancellable) {
                clientRepository.stopFirestoreSync()
                dealRepository.resetForSignOut()
                clientRepository.resetToDefaults()
                clientRepository.refreshFirestoreInstanceAfterReset()
                generation++
                originalDeal = null
                session.resetSessionMetadata()
                kamVault.resetApprovalSession()
                aiExport.resetSessionState()
                authRepository.signOut()
            }
            session.emitLocalized(
                "Signed out and session cache cleared",
                "Выход выполнен, данные сессии очищены"
            )
        }
    }

    fun resetAiAuditState() = aiExport.resetAiAuditState()

    fun runExpressAudit(forceLocal: Boolean = false) {
        aiExport.runExpressAudit(
            margin = marginState.value,
            waterfall = waterfallResult.value,
            terms = paymentTermsResult.value,
            cashGap = cashGapResult.value,
            promo = promoResult.value,
            forceLocal = forceLocal || com.example.util.OfflineMode.strict
        )
    }

    fun runLocalAudit() = runExpressAudit(forceLocal = true)
    fun openOcrDialog() {
        if (!com.example.util.OfflineMode.strict) aiExport.openOcrDialog()
    }
    fun closeOcrDialog() = aiExport.closeOcrDialog()
    fun scanDocumentBitmap(bitmap: Bitmap) = aiExport.scanDocumentBitmap(bitmap)

    fun applyOcrExtractedData(rawData: OcrExtractedDealData) {
        val data = CommercialOcrScanner.sanitizeOcrResult(rawData)
        if (data.clientName.isNotBlank()) {
            session.useClient(data.clientName)
        }
        session.syncCurrencyIfKnown(data.currencyCode)
        data.shelfPriceRsp?.let {
            val s = session.formatCleanNum(it)
            waterfallRsp.value = s
            dealApprovalSellingPrice.value = s
            clearNominalNpvTracking()
        }
        data.vatRatePct?.let {
            waterfallVat.value = if (it % 1.0 == 0.0) it.toInt().toString() else String.format(Locale.US, "%.1f", it)
        }
        data.retailerMarginPct?.let {
            waterfallRetailerMargin.value = if (it % 1.0 == 0.0) it.toInt().toString() else String.format(Locale.US, "%.1f", it)
        }
        data.frontDiscountPct?.let {
            val s = if (it % 1.0 == 0.0) it.toInt().toString() else String.format(Locale.US, "%.1f", it)
            waterfallFrontDiscount.value = s
            dealApprovalDiscountPct.value = s
        }
        data.backBonusPct?.let {
            val s = if (it % 1.0 == 0.0) it.toInt().toString() else String.format(Locale.US, "%.1f", it)
            waterfallBackBonus.value = s
            dealApprovalBonusPct.value = s
        }
        data.logisticsCostPerUnit?.let {
            val s = session.formatCleanNum(it)
            waterfallLogistics.value = s
            dealApprovalLogisticsCost.value = s
        }
        data.supplierCogs?.let {
            val s = session.formatCleanNum(it)
            waterfallCogs.value = s
            dealApprovalCostPrice.value = s
            marginCostInput.value = s
        }
        data.paymentTermsDays?.let {
            dealApprovalPaymentDays.value = it.toString()
            termsDays.value = it.toString()
        }
        data.contractVolumeUnits?.let {
            dealApprovalVolumeUnits.value = it.toString()
            promoBaseVolume.value = it.toString()
        }

        updateWaterfallCalculations()
        recalculateDealScoring()
        updatePaymentTermsCalculations()
        updateCurrencyConversion()
        updateMultiCreditCalculations()
        isOcrDialogOpen.value = false

        session.emitLocalized(
            "OCR terms applied to Deal Desk!",
            "Коммерческие условия OCR применены к сделке!"
        )
    }
}
