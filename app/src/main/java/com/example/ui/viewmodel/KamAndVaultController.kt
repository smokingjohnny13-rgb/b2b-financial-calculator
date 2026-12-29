package com.example.ui.viewmodel

import com.example.data.model.AmortizationScheme
import com.example.data.model.ClientNegotiationProfile
import com.example.data.model.DealApprovalStatus
import com.example.data.model.DealScoringResult
import com.example.data.model.NegotiationTouchpoint
import com.example.data.model.PaymentFrequency
import com.example.data.model.PnlModel
import com.example.data.model.SavedDeal
import com.example.data.repository.ClientNegotiationRepository
import com.example.data.repository.DealRepository
import com.example.domain.calculator.BasketSkuItem
import com.example.domain.calculator.BlendedBasketResult
import com.example.domain.calculator.CashGapResult
import com.example.domain.calculator.CommercialAnalystEngine
import com.example.domain.calculator.DealScoringEngine
import com.example.domain.calculator.FinancialLimits
import com.example.domain.calculator.FxStressTestResult
import com.example.domain.calculator.GiveConcessionType
import com.example.domain.calculator.GiveGetEngine
import com.example.domain.calculator.GiveGetResult
import com.example.domain.calculator.KamCorridorResult
import com.example.domain.calculator.KamNegotiationEngine
import com.example.domain.calculator.KamOnePagerSummary
import com.example.domain.calculator.KamScenarioType
import com.example.domain.calculator.PlanFactResult
import com.example.domain.calculator.PlanFactVarianceEngine
import com.example.domain.calculator.RebateTierSimulationResult
import com.example.domain.calculator.RetailSlaPenaltyResult
import com.example.domain.calculator.TradeOffArbitrageResult
import com.example.ui.i18n.AppLanguage
import com.example.util.toCleanDouble
import com.example.util.toCleanInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * Controller for Deal Scoring, Approval Desk, KAM Negotiation Corridor/SLA,
 * Give-Get Balancing, Commercial Analyst tools, Plan-Fact Variance, Clients, and Deal Vault.
 */
data class FinancingSnapshot(
    val principal: Double = 0.0,
    val annualRatePct: Double = 0.0,
    val tenureMonths: Int = 0,
    val frequency: PaymentFrequency = PaymentFrequency.MONTHLY,
    val periodicPayment: Double = 0.0,
    val downPayment: Double = 0.0,
    val scheme: AmortizationScheme = AmortizationScheme.ANNUITY,
    val isGraceEnabled: Boolean = false,
    val graceTenureMonths: Int = 0,
    val graceInterestRatePct: Double = 0.0,
    val postGraceInterestRatePct: Double = 0.0,
    val customPayment: Double = 0.0,
    val hasPostGraceRate: Boolean = false,
    val customGracePayment: Double = customPayment
) {
    val hasData: Boolean
        get() = principal > 0.0 || annualRatePct > 0.0 || tenureMonths > 0 ||
            downPayment > 0.0 || isGraceEnabled || customPayment > 0.0 || customGracePayment > 0.0
}

data class PnlSnapshot(
    val revenue: Double = 0.0,
    val cogs: Double = 0.0,
    val opex: Double = 0.0,
    val investment: Double = 0.0,
    val durationMonths: Double = 0.0,
    val fixedCosts: Double = 0.0,
    val unitPrice: Double = 0.0,
    val unitCost: Double = 0.0
) {
    val hasData: Boolean
        get() = revenue != 0.0 || cogs > 0.0 || opex > 0.0 || investment > 0.0 ||
            durationMonths > 0.0 || fixedCosts > 0.0 || unitPrice != 0.0 || unitCost > 0.0
}

class KamAndVaultController(
    private val scope: CoroutineScope,
    private val session: DealSessionState,
    private val dealRepository: DealRepository,
    private val clientRepository: ClientNegotiationRepository,
    private val fxStressProvider: () -> FxStressTestResult,
    private val cashGapProvider: () -> CashGapResult,
    private val hurdleRateProvider: () -> Double,
    private val pnlProvider: () -> PnlModel = { PnlModel() },
    private val financingSnapshotProvider: () -> FinancingSnapshot = { FinancingSnapshot() },
    private val pnlSnapshotProvider: () -> PnlSnapshot = { PnlSnapshot() },
    private val modulesProvider: () -> String = { "" },
    private val ltvProvider: () -> com.example.data.model.LtvMetrics? = { null }
) {
    val savedDeals: StateFlow<List<SavedDeal>> = dealRepository.deals
    val isSyncing: StateFlow<Boolean> = dealRepository.isSyncing
    val loadedLegacyDealSummary = MutableStateFlow<SavedDeal?>(null)

    // Plan-Fact Variance Bridge
    val planFactPlanPrice = MutableStateFlow("")
    val planFactPlanVolume = MutableStateFlow("")
    val planFactPlanCost = MutableStateFlow("")
    val planFactPlanDays = MutableStateFlow("")
    val planFactActualPrice = MutableStateFlow("")
    val planFactActualVolume = MutableStateFlow("")
    val planFactActualCost = MutableStateFlow("")
    val planFactActualDays = MutableStateFlow("")
    val planFactActualPenalties = MutableStateFlow("")
    val planFactCapitalRate = MutableStateFlow("")
    val planFactPlanIsNpvAdjusted = MutableStateFlow(false)

    private val planFactActualInputs = listOf(
        planFactActualPrice, planFactActualVolume, planFactActualCost,
        planFactActualDays, planFactActualPenalties
    )

    private val _planFactResult = MutableStateFlow(
        PlanFactVarianceEngine.calculate(
            planPrice = 0.0,
            planVolume = 0,
            planCost = 0.0,
            planDays = 0,
            actualPrice = 0.0,
            actualVolume = 0,
            actualCost = 0.0,
            actualDays = 0,
            actualPenalties = 0.0,
            capitalRatePct = 0.0
        )
    )
    val planFactResult: StateFlow<PlanFactResult> = _planFactResult.asStateFlow()

    // KAM Corridor, SLA & One-Pager
    val kamBaseShelfPrice = MutableStateFlow("")
    val kamBaseCogs = MutableStateFlow("")
    val kamActiveScenarioType = MutableStateFlow(KamScenarioType.TARGET)
    private val _kamCorridorResult = MutableStateFlow(
        KamNegotiationEngine.calculateCorridor(0.0, 0.0, KamScenarioType.TARGET)
    )
    val kamCorridorResult: StateFlow<KamCorridorResult> = _kamCorridorResult.asStateFlow()

    val kamDealAmount = MutableStateFlow("")
    val kamFillRatePct = MutableStateFlow("")
    val kamPenaltyRatePct = MutableStateFlow("")
    val kamTimeSlotPenalty = MutableStateFlow("")
    private val _kamSlaResult = MutableStateFlow(
        KamNegotiationEngine.calculateRetailSlaPenalty(0.0, 0.0, 0.0, 0.0, 0.0)
    )
    val kamSlaResult: StateFlow<RetailSlaPenaltyResult> = _kamSlaResult.asStateFlow()

    private val _kamOnePagerSummary = MutableStateFlow(
        KamNegotiationEngine.buildOnePagerSummary(_kamCorridorResult.value, _kamSlaResult.value)
    )
    val kamOnePagerSummary: StateFlow<KamOnePagerSummary> = _kamOnePagerSummary.asStateFlow()
    val showKamOnePagerDialog = MutableStateFlow(false)

    // Give-Get Engine
    val giveConcessionType = MutableStateFlow(GiveConcessionType.PAYMENT_DEFERRAL)
    val giveConcessionValue = MutableStateFlow("")
    private val _giveGetResult = MutableStateFlow(
        GiveGetEngine.calculate(
            sellingPrice = 0.0,
            cogs = 0.0,
            baseVolume = 0,
            currentDiscountPct = 0.0,
            currentBonusPct = 0.0,
            currentPaymentDays = 0,
            waccRatePct = 0.0,
            concessionType = GiveConcessionType.PAYMENT_DEFERRAL,
            concessionValue = 0.0
        )
    )
    val giveGetResult: StateFlow<GiveGetResult> = _giveGetResult.asStateFlow()

    // Commercial Analyst
    val tradeOffDealAmount = MutableStateFlow("")
    val tradeOffDiscountPct = MutableStateFlow("")
    val tradeOffDeferralDays = MutableStateFlow("")
    val tradeOffAnnualRate = MutableStateFlow("")
    private val _tradeOffResult = MutableStateFlow(
        CommercialAnalystEngine.calculateTradeOff(0.0, 0.0, 0, 0.0)
    )
    val tradeOffResult: StateFlow<TradeOffArbitrageResult> = _tradeOffResult.asStateFlow()

    private val _basketItems = MutableStateFlow<List<BasketSkuItem>>(emptyList())
    val basketItems: StateFlow<List<BasketSkuItem>> = _basketItems.asStateFlow()
    private val _blendedBasketResult = MutableStateFlow(
        CommercialAnalystEngine.calculateBlendedBasket(emptyList())
    )
    val blendedBasketResult: StateFlow<BlendedBasketResult> = _blendedBasketResult.asStateFlow()

    val rebateActualVolume = MutableStateFlow("")
    val rebateBaseMarginPct = MutableStateFlow("")
    private val _rebateSimulationResult = MutableStateFlow(
        CommercialAnalystEngine.simulateRebateTiers(0.0, 0.0)
    )
    val rebateSimulationResult: StateFlow<RebateTierSimulationResult> = _rebateSimulationResult.asStateFlow()

    // Deal Scoring & Clients
    val clientsList: StateFlow<List<ClientNegotiationProfile>> = clientRepository.clients
    val selectedClientId = MutableStateFlow<String?>(null)
    val selectedClient: StateFlow<ClientNegotiationProfile?> = combine(clientsList, selectedClientId) { list, id ->
        if (id.isNullOrBlank()) null else list.firstOrNull { it.id == id }
    }.stateIn(scope, SharingStarted.Eagerly, null)

    val dealApprovalSellingPrice = MutableStateFlow("")
    val dealApprovalCostPrice = MutableStateFlow("")
    val dealApprovalVolumeUnits = MutableStateFlow("")
    val dealApprovalDiscountPct = MutableStateFlow("")
    val dealApprovalBonusPct = MutableStateFlow("")
    val dealApprovalLogisticsCost = MutableStateFlow("")
    val dealApprovalPaymentDays = MutableStateFlow("")
    val dealApprovalFinancingRate = MutableStateFlow("")
    val dealApprovalStatus = MutableStateFlow(DealApprovalStatus.DRAFT)

    private val _dealScoringResult = MutableStateFlow(
        DealScoringEngine.calculate(
            sellingPrice = 0.0,
            costPrice = 0.0,
            volumeUnits = 0,
            onInvoiceDiscountPct = 0.0,
            offInvoiceBonusPct = 0.0,
            paymentTermsDays = 0,
            financingAnnualRatePct = 0.0,
            languageRu = false,
            logisticsCostPerUnit = 0.0,
            isPriceAlreadyNpvAdjusted = false
        )
    )
    val dealScoringResult: StateFlow<DealScoringResult> = _dealScoringResult.asStateFlow()
    val invalidDealInput = MutableStateFlow(false)

    fun termsValid(): Boolean = with(FinancialLimits) {
        validNumber(dealApprovalPaymentDays.value, DAYS.toDouble(), true) &&
            validNumber(dealApprovalFinancingRate.value, RATE) &&
            validNumber(dealApprovalVolumeUnits.value, Int.MAX_VALUE.toDouble(), true) &&
            listOf(dealApprovalDiscountPct, dealApprovalBonusPct).all { validNumber(it.value, 100.0) } &&
            listOf(dealApprovalSellingPrice, dealApprovalCostPrice, dealApprovalLogisticsCost)
                .all { validNumber(it.value, MONEY) }
    }

    fun planFactValid(): Boolean = with(FinancialLimits) {
        listOf(planFactPlanDays, planFactActualDays).all { validNumber(it.value, DAYS.toDouble(), true) } &&
            validNumber(planFactCapitalRate.value, RATE) &&
            listOf(planFactPlanCost, planFactActualCost, planFactActualPenalties).all { validNumber(it.value, MONEY) } &&
            listOf(planFactPlanPrice, planFactActualPrice).all { validNumber(it.value.removePrefix("-"), MONEY) } &&
            listOf(planFactPlanVolume, planFactActualVolume).all {
                it.value.isBlank() || (it.value.trim().toIntOrNull() ?: -1) >= 0
            }
    }

    fun updatePlanFactCalculations() {
        val volume = planFactActualVolume.value.trim().toIntOrNull()?.takeIf { it >= 0 }
        val price = planFactActualPrice.value.toCleanDouble()
        val cost = planFactActualCost.value.toCleanDouble()?.takeIf { it >= 0 }
        val days = planFactActualDays.value.trim().toIntOrNull()?.takeIf { it >= 0 }
        val penalties = planFactActualPenalties.value.toCleanDouble()?.takeIf { it >= 0 }
        val hasCompleteActual = planFactValid() && volume != null && (volume == 0 || (price != null && cost != null)) &&
            (planFactActualDays.value.isBlank() || days != null) &&
            (planFactActualPenalties.value.isBlank() || penalties != null)

        _planFactResult.value = PlanFactVarianceEngine.calculate(
            planPrice = planFactPlanPrice.value.toCleanDouble() ?: 0.0,
            planVolume = planFactPlanVolume.value.toCleanInt() ?: 0,
            planCost = planFactPlanCost.value.toCleanDouble() ?: 0.0,
            planDays = planFactPlanDays.value.toCleanInt() ?: 0,
            actualPrice = price ?: 0.0,
            actualVolume = volume ?: 0,
            actualCost = cost ?: 0.0,
            actualDays = days ?: 0,
            actualPenalties = penalties ?: 0.0,
            capitalRatePct = planFactCapitalRate.value.toCleanDouble() ?: 0.0,
            hasActualData = hasCompleteActual,
            planPriceIsNpvAdjusted = planFactPlanIsNpvAdjusted.value
        )
    }

    fun restorePlanFactActuals(deal: SavedDeal) {
        val values = listOf(
            deal.planFactActualPrice, deal.planFactActualVolume.toDouble(), deal.planFactActualCost,
            deal.planFactActualDays.toDouble(), deal.planFactActualPenalties
        )
        planFactActualInputs.forEachIndexed { index, input ->
            val value = values[index]
            val recorded = (deal.planFactActualFields and (1 shl index)) != 0
            input.value = if (recorded || value != 0.0) session.formatCleanNum(value) else ""
        }
    }

    fun attachPlanFact(deal: SavedDeal): SavedDeal = deal.copy(
        hasPlanFactData = listOf(
            planFactPlanPrice, planFactPlanVolume, planFactPlanCost, planFactPlanDays, planFactCapitalRate
        ).any { it.value.isNotBlank() } || planFactActualInputs.any { it.value.isNotBlank() },
        planFactPlanIsNpvAdjusted = planFactPlanIsNpvAdjusted.value,
        // Store presence separately so a recorded zero survives a save and reload.
        planFactActualFields = planFactActualInputs.withIndex().fold(0) { fields, (index, input) ->
            val valid = when (input) {
                planFactActualPrice -> input.value.toCleanDouble() != null
                planFactActualVolume, planFactActualDays -> input.value.trim().toIntOrNull()?.let { it >= 0 } == true
                else -> input.value.toCleanDouble()?.let { it >= 0 } == true
            }
            if (valid) fields or (1 shl index) else fields
        },
        planFactPlanPrice = planFactPlanPrice.value.toCleanDouble() ?: 0.0,
        planFactPlanVolume = planFactPlanVolume.value.toCleanInt() ?: 0,
        planFactPlanCost = planFactPlanCost.value.toCleanDouble() ?: 0.0,
        planFactPlanDays = planFactPlanDays.value.toCleanInt() ?: 0,
        planFactActualPrice = planFactActualPrice.value.toCleanDouble() ?: 0.0,
        planFactActualVolume = planFactActualVolume.value.trim().toIntOrNull() ?: 0,
        planFactActualCost = planFactActualCost.value.toCleanDouble() ?: 0.0,
        planFactActualDays = planFactActualDays.value.trim().toIntOrNull() ?: 0,
        planFactActualPenalties = planFactActualPenalties.value.toCleanDouble() ?: 0.0,
        planFactCapitalRate = planFactCapitalRate.value.toCleanDouble() ?: 0.0
    )

    fun attachDealTermsSnapshot(
        deal: SavedDeal,
        status: DealApprovalStatus = dealApprovalStatus.value
    ): SavedDeal {
        val sp = dealApprovalSellingPrice.value.toCleanDouble() ?: 0.0
        val cp = dealApprovalCostPrice.value.toCleanDouble() ?: 0.0
        val vol = dealApprovalVolumeUnits.value.toCleanInt() ?: 0
        val disc = (dealApprovalDiscountPct.value.toCleanDouble() ?: 0.0).coerceIn(0.0, 100.0)
        val bonus = (dealApprovalBonusPct.value.toCleanDouble() ?: 0.0).coerceIn(0.0, 100.0)
        val logistics = (dealApprovalLogisticsCost.value.toCleanDouble() ?: 0.0).coerceAtLeast(0.0)
        val days = (dealApprovalPaymentDays.value.toCleanInt() ?: 0).coerceAtLeast(0)
        val rate = (dealApprovalFinancingRate.value.toCleanDouble() ?: 0.0).coerceAtLeast(0.0)

        val hasSnapshot = sp > 0.0 || cp > 0.0 || vol > 0 || disc > 0.0 || bonus > 0.0 ||
            logistics > 0.0 || days > 0 || rate > 0.0 || session.isDealPriceNpvAdjusted

        val nominalSp = if (session.isDealPriceNpvAdjusted) {
            session.nominalBaseUnitPriceBeforeNpv ?: sp
        } else {
            sp
        }

        return deal.copy(
            hasDealTermsSnapshot = hasSnapshot,
            approvalStatus = status.name,
            dealSellingPrice = sp,
            dealNominalSellingPriceBeforeNpv = nominalSp,
            dealIsNpvAdjusted = session.isDealPriceNpvAdjusted,
            dealCostPrice = cp,
            dealVolumeUnits = vol,
            dealOnInvoiceDiscountPct = disc,
            dealOffInvoiceBonusPct = bonus,
            dealLogisticsCostPerUnit = logistics,
            dealPaymentTermsDays = days,
            dealFinancingAnnualRatePct = rate
        )
    }

    fun attachFinancingSnapshot(
        deal: SavedDeal,
        snapshot: FinancingSnapshot = financingSnapshotProvider()
    ): SavedDeal = deal.copy(
        hasFinancingSnapshot = snapshot.hasData,
        financingPrincipal = if (snapshot.hasData) snapshot.principal.coerceAtLeast(0.0) else 0.0,
        interestRatePct = if (snapshot.hasData) snapshot.annualRatePct.coerceAtLeast(0.0) else 0.0,
        tenureMonths = if (snapshot.hasData) snapshot.tenureMonths.coerceAtLeast(0) else 0,
        frequency = snapshot.frequency,
        periodicPayment = if (snapshot.hasData) snapshot.periodicPayment.coerceAtLeast(0.0) else 0.0,
        financingDownPayment = if (snapshot.hasData) snapshot.downPayment.coerceAtLeast(0.0) else 0.0,
        financingScheme = snapshot.scheme.name,
        financingIsGraceEnabled = snapshot.hasData && snapshot.isGraceEnabled,
        financingGraceTenureMonths = if (snapshot.hasData && snapshot.isGraceEnabled) snapshot.graceTenureMonths.coerceAtLeast(0) else 0,
        financingGraceInterestRatePct = if (snapshot.hasData && snapshot.isGraceEnabled) snapshot.graceInterestRatePct.coerceAtLeast(0.0) else 0.0,
        financingPostGraceInterestRatePct = if (snapshot.hasData && snapshot.isGraceEnabled) snapshot.postGraceInterestRatePct.coerceAtLeast(0.0) else 0.0,
        financingCustomPayment = if (snapshot.hasData) snapshot.customPayment.coerceAtLeast(0.0) else 0.0,
        financingHasPostGraceRate = snapshot.hasData && snapshot.isGraceEnabled && snapshot.hasPostGraceRate,
        financingCustomGracePayment = snapshot.customGracePayment.coerceAtLeast(0.0)
            .takeIf { snapshot.hasData && it != snapshot.customPayment.coerceAtLeast(0.0) }
    )

    fun attachPnlSnapshot(
        deal: SavedDeal,
        snapshot: PnlSnapshot = pnlSnapshotProvider()
    ): SavedDeal = deal.copy(
        moduleInputs = modulesProvider(),
        ltvAvailable = ltvProvider()?.let { it.ltv != null },
        ratioAvailable = ltvProvider()?.let { it.ltvCacRatio != null },
        hasPnlSnapshot = snapshot.hasData,
        pnlRevenue = if (snapshot.hasData) snapshot.revenue else 0.0,
        pnlCogs = if (snapshot.hasData) snapshot.cogs.coerceAtLeast(0.0) else 0.0,
        pnlOpex = if (snapshot.hasData) snapshot.opex.coerceAtLeast(0.0) else 0.0,
        pnlInvestment = if (snapshot.hasData) snapshot.investment.coerceAtLeast(0.0) else 0.0,
        pnlDurationMonths = if (snapshot.hasData) snapshot.durationMonths.coerceAtLeast(0.0) else 0.0,
        pnlFixedCosts = if (snapshot.hasData) snapshot.fixedCosts.coerceAtLeast(0.0) else 0.0,
        pnlUnitPrice = if (snapshot.hasData) snapshot.unitPrice else 0.0,
        pnlUnitCost = if (snapshot.hasData) snapshot.unitCost.coerceAtLeast(0.0) else 0.0
    )

    fun dismissLegacyDealNotice() {
        loadedLegacyDealSummary.value = null
    }

    fun saveDealScenario(
        principal: Double,
        interestRatePct: Double,
        tenureMonths: Int,
        frequency: PaymentFrequency,
        periodicPayment: Double,
        ltv: Double,
        ltvCacRatio: Double,
        marginPct: Double,
        markupPct: Double,
        roiPct: Double,
        paybackMonths: Double,
        hasFinancingSnapshot: Boolean = false,
        financingPrincipal: Double = 0.0,
        fullFinancingSnapshot: FinancingSnapshot? = null,
        pnlSnapshot: PnlSnapshot = pnlSnapshotProvider()
    ) {
        // Freeze all inputs before dispatch so a quick switch cannot mix clients.
        val finSnapshot = fullFinancingSnapshot ?: if (hasFinancingSnapshot) {
            FinancingSnapshot(
                principal = financingPrincipal,
                annualRatePct = interestRatePct,
                tenureMonths = tenureMonths,
                frequency = frequency,
                periodicPayment = periodicPayment
            )
        } else {
            FinancingSnapshot(frequency = frequency)
        }
        val deal = attachPnlSnapshot(
            attachFinancingSnapshot(
                attachDealTermsSnapshot(
                    attachPlanFact(
                        SavedDeal(
                            title = session.dealTitle.value,
                            clientName = session.clientName.value,
                            currencyCode = session.selectedCurrency.value,
                            dealValue = principal,
                            ltv = ltv,
                            ltvCacRatio = ltvCacRatio,
                            marginPct = marginPct,
                            markupPct = markupPct,
                            roiPct = roiPct,
                            paybackMonths = paybackMonths,
                            updatedAt = System.currentTimeMillis()
                        )
                    )
                ),
                snapshot = finSnapshot
            ),
            snapshot = pnlSnapshot
        )
        scope.launch {
            dealRepository.saveDeal(deal)
                .onSuccess {
                    if (dealRepository.usesCloud) session.emitLocalized(
                        "Deal proposal saved & synced: ${deal.title}",
                        "Сценарий сделки сохранен и синхронизирован: ${deal.title}"
                    ) else session.emitLocalized(
                        "Deal saved on this device: ${deal.title}",
                        "Сделка сохранена на устройстве: ${deal.title}"
                    )
                }
                .onFailure {
                    if (it is IllegalArgumentException) {
                        session.emitLocalized("Deal not saved. Check numeric limits.",
                            "Сделка не сохранена. Проверьте допустимые диапазоны значений.")
                    } else if (!dealRepository.usesCloud) session.emitLocalized(
                        "Could not save the deal on this device.", "Не удалось сохранить сделку на устройстве."
                    ) else session.emitLocalized("Could not save the deal. Check the connection.",
                        "Не удалось сохранить сделку. Проверьте связь.")
                }
        }
    }

    fun deleteDeal(dealId: String) {
        scope.launch {
            dealRepository.deleteDeal(dealId)
                .onSuccess {
                    session.emitLocalized("Deal scenario deleted", "Сценарий сделки удален")
                }
                .onFailure {
                    session.emitLocalized(
                        "Removed locally, but cloud deletion failed.",
                        "Удалено локально, но удаление в облаке не удалось."
                    )
                }
        }
    }

    fun updateKamCorridor() {
        _kamCorridorResult.value = KamNegotiationEngine.calculateCorridor(
            baseShelfPrice = kamBaseShelfPrice.value.toCleanDouble() ?: 0.0,
            baseCogs = kamBaseCogs.value.toCleanDouble() ?: 0.0,
            activeType = kamActiveScenarioType.value
        )
        updateKamSla()
        updateGiveGetCalculation()
    }

    fun selectKamScenario(type: KamScenarioType) {
        kamActiveScenarioType.value = type
        updateKamCorridor()
    }

    fun updateKamSla() {
        val baseMargin = _kamCorridorResult.value.activeScenario.marginPct
        _kamSlaResult.value = KamNegotiationEngine.calculateRetailSlaPenalty(
            dealAmount = kamDealAmount.value.toCleanDouble() ?: 0.0,
            plannedFillRatePct = kamFillRatePct.value.toCleanDouble() ?: 0.0,
            penaltyRatePct = kamPenaltyRatePct.value.toCleanDouble() ?: 0.0,
            timeSlotPenaltyAmount = kamTimeSlotPenalty.value.toCleanDouble() ?: 0.0,
            baseGrossMarginPct = baseMargin
        )
        updateKamOnePager()
    }

    fun updateKamOnePager() {
        val fxStress = fxStressProvider()
        val cashGap = cashGapProvider()
        _kamOnePagerSummary.value = KamNegotiationEngine.buildOnePagerSummary(
            corridorResult = _kamCorridorResult.value,
            slaResult = _kamSlaResult.value,
            criticalFxRate = fxStress.marginWipeoutRate,
            fxCurrencyCode = fxStress.foreignCurrencyCode,
            fxSafetyBufferPoints = fxStress.safetyBufferPoints,
            peakCashGapAmount = cashGap.peakCashDeficit,
            corporateWaccRatePct = hurdleRateProvider()
        )
    }

    fun toggleKamOnePager(show: Boolean) {
        showKamOnePagerDialog.value = show
        if (show) updateKamOnePager()
    }

    fun setGiveConcessionType(type: GiveConcessionType) {
        giveConcessionType.value = type
        updateGiveGetCalculation()
    }

    fun setGiveConcessionValue(value: String) {
        giveConcessionValue.value = value
        updateGiveGetCalculation()
    }

    fun updateGiveGetCalculation() {
        val scenario = _kamCorridorResult.value.activeScenario
        _giveGetResult.value = GiveGetEngine.calculate(
            sellingPrice = scenario.shelfPrice,
            cogs = scenario.cogs,
            baseVolume = dealApprovalVolumeUnits.value.toCleanInt() ?: 0,
            currentDiscountPct = scenario.frontDiscountPct,
            currentBonusPct = scenario.backBonusPct,
            currentPaymentDays = scenario.paymentDays,
            waccRatePct = hurdleRateProvider(),
            concessionType = giveConcessionType.value,
            concessionValue = giveConcessionValue.value.toCleanDouble() ?: 0.0,
            logisticsPerUnit = scenario.logisticsCost
        )
    }

    fun updateTradeOff() {
        _tradeOffResult.value = CommercialAnalystEngine.calculateTradeOff(
            dealAmount = tradeOffDealAmount.value.toCleanDouble() ?: 0.0,
            discountPct = tradeOffDiscountPct.value.toCleanDouble() ?: 0.0,
            deferralDays = tradeOffDeferralDays.value.toCleanInt() ?: 0,
            annualCapitalRatePct = tradeOffAnnualRate.value.toCleanDouble() ?: 0.0
        )
    }

    fun updateBasketItem(id: String, newVolume: Double, newPrice: Double, newCogs: Double) {
        val updated = _basketItems.value.map { item ->
            if (item.id == id) item.copy(volume = newVolume, unitPrice = newPrice, unitCogs = newCogs) else item
        }
        _basketItems.value = updated
        _blendedBasketResult.value = CommercialAnalystEngine.calculateBlendedBasket(updated)
    }

    fun addBasketItem(name: String, volume: Double, unitPrice: Double, unitCogs: Double, isKvi: Boolean) {
        val cleanName = name.trim()
        if (cleanName.isEmpty()) return
        val newItem = BasketSkuItem(
            id = "sku_${System.currentTimeMillis()}_${_basketItems.value.size}",
            name = cleanName,
            volume = volume.coerceAtLeast(0.0),
            unitPrice = unitPrice.coerceAtLeast(0.0),
            unitCogs = unitCogs.coerceAtLeast(0.0),
            isKvi = isKvi
        )
        val updated = _basketItems.value + newItem
        _basketItems.value = updated
        _blendedBasketResult.value = CommercialAnalystEngine.calculateBlendedBasket(updated)
    }

    fun removeBasketItem(id: String) {
        val updated = _basketItems.value.filterNot { it.id == id }
        _basketItems.value = updated
        _blendedBasketResult.value = CommercialAnalystEngine.calculateBlendedBasket(updated)
    }

    fun resetBasketToDefaults() {
        _basketItems.value = emptyList()
        _blendedBasketResult.value = CommercialAnalystEngine.calculateBlendedBasket(emptyList())
    }

    fun restoreBasketItems(items: List<BasketSkuItem>) {
        _basketItems.value = items
        _blendedBasketResult.value = CommercialAnalystEngine.calculateBlendedBasket(items)
    }

    fun updateRebateSimulation() {
        _rebateSimulationResult.value = CommercialAnalystEngine.simulateRebateTiers(
            actualVolume = rebateActualVolume.value.toCleanDouble() ?: 0.0,
            baseGrossMarginPct = rebateBaseMarginPct.value.toCleanDouble() ?: 0.0
        )
    }

    fun recalculateDealScoring() {
        loadedLegacyDealSummary.value = null
        val isRu = session.appLanguage.value == AppLanguage.RU
        invalidDealInput.value = !termsValid()
        if (invalidDealInput.value) {
            _dealScoringResult.value = DealScoringEngine.calculate(0.0, 0.0, languageRu = isRu)
            return
        }
        var sp = dealApprovalSellingPrice.value.toCleanDouble() ?: 0.0
        val cp = dealApprovalCostPrice.value.toCleanDouble() ?: 0.0
        val vol = dealApprovalVolumeUnits.value.toCleanInt() ?: 0
        if (_giveGetResult.value.baseVolume != vol) updateGiveGetCalculation()
        val disc = dealApprovalDiscountPct.value.toCleanDouble() ?: 0.0
        val bonus = dealApprovalBonusPct.value.toCleanDouble() ?: 0.0
        val logistics = dealApprovalLogisticsCost.value.toCleanDouble() ?: 0.0
        val days = dealApprovalPaymentDays.value.toCleanInt() ?: 0
        val rate = dealApprovalFinancingRate.value.toCleanDouble() ?: 0.0

        val nominal = session.nominalBaseUnitPriceBeforeNpv
        val isStillNpvAdjusted = session.isDealPriceNpvAdjusted && nominal != null &&
            sp == session.lastAppliedNpvUnitPrice
        if (!isStillNpvAdjusted) {
            session.clearNominalNpvTracking()
        } else {
            // Derive the display price again after every edit, including saved drafts.
            val factor = (1 - disc.coerceIn(0.0, 100.0) / 100) * (1 - bonus.coerceIn(0.0, 100.0) / 100)
            val actualNet = nominal!! * factor - logistics
            val divisor = 1 + rate * days / 36500.0
            val adjusted = if (factor > 0 && actualNet > 0) (actualNet / divisor + logistics) / factor else nominal
            dealApprovalSellingPrice.value = session.formatCleanNum(adjusted)
            sp = dealApprovalSellingPrice.value.toCleanDouble() ?: nominal
            session.lastAppliedNpvUnitPrice = sp
            session.lastNpvVolumeUnits = vol
        }

        _dealScoringResult.value = DealScoringEngine.calculate(
            sellingPrice = sp,
            costPrice = cp,
            volumeUnits = vol,
            onInvoiceDiscountPct = disc,
            offInvoiceBonusPct = bonus,
            paymentTermsDays = days,
            financingAnnualRatePct = rate,
            languageRu = isRu,
            logisticsCostPerUnit = logistics,
            isPriceAlreadyNpvAdjusted = isStillNpvAdjusted,
            nominalPriceForNpv = nominal
        )
    }

    fun submitDealForApproval() {
        dealApprovalStatus.value = DealApprovalStatus.PENDING_APPROVAL
        session.emitLocalized("Deal submitted for approval (Pending)", "Сделка отправлена на согласование")
    }

    fun approveDeal() {
        val currentScoring = _dealScoringResult.value
        val client = clientsList.value.firstOrNull { it.id == selectedClientId.value }
        val totalDealCost = currentScoring.costPrice * currentScoring.volumeUnits
        val calculatedRoiPct = if (totalDealCost > 0.0) {
            kotlin.math.round(((currentScoring.profitAfterCostOfCapital / totalDealCost) * 100.0) * 100.0) / 100.0
        } else 0.0
        val pnl = pnlProvider()
        val realPaybackMonths = if (pnl.initialInvestment > 0.0 && pnl.isPaybackAchievable) {
            pnl.paybackMonths
        } else {
            0.0
        }
        val newDeal = attachPnlSnapshot(
            attachFinancingSnapshot(
                attachDealTermsSnapshot(
                    attachPlanFact(
                        SavedDeal(
                            title = session.dealTitle.value,
                            clientName = client?.name ?: session.clientName.value,
                            currencyCode = session.activeCurrency.value.code,
                            dealValue = currentScoring.totalRevenue,
                            marginPct = currentScoring.netNetMarginPct,
                            markupPct = if (currentScoring.costPrice > 0) ((currentScoring.netNetPrice - currentScoring.costPrice) / currentScoring.costPrice) * 100.0 else 0.0,
                            ltv = ltvProvider()?.ltv ?: 0.0,
                            ltvCacRatio = ltvProvider()?.ltvCacRatio ?: 0.0,
                            roiPct = calculatedRoiPct,
                            paybackMonths = realPaybackMonths
                        )
                    ),
                    status = DealApprovalStatus.APPROVED
                )
            )
        )
        scope.launch {
            val saveResult = dealRepository.saveDeal(newDeal)
            if (saveResult.isFailure) {
                session.emitLocalized(
                    "Failed to save deal approval; client portfolio not modified.",
                    "Не удалось сохранить утверждение сделки; портфель клиента не изменён."
                )
                return@launch
            }
            dealApprovalStatus.value = DealApprovalStatus.APPROVED
            if (client != null) {
                val updatedClient = clientRepository.attachPastDealToClient(client.id, newDeal)
                if (updatedClient != null) {
                    val clientSync = clientRepository.saveClientToCloud(updatedClient)
                    if (clientSync.isSuccess) {
                        session.emitLocalized(
                            "Deal approved and saved to client portfolio!",
                            "Сделка утверждена и добавлена в портфель клиента!"
                        )
                    } else {
                        session.emitLocalized(
                            "Deal approved & saved, but client portfolio cloud sync failed.",
                            "Сделка утверждена и сохранена, но синхронизация портфеля клиента в облако не удалась."
                        )
                    }
                    return@launch
                }
            }
            session.emitLocalized(
                "Deal approved and saved!",
                "Сделка утверждена и сохранена!"
            )
        }
    }

    fun rejectDeal(reason: String = "") {
        dealApprovalStatus.value = DealApprovalStatus.REJECTED
        session.emitLocalized("Deal rejected: $reason", "Сделка отклонена: $reason")
    }

    fun selectClient(clientId: String) {
        selectedClientId.value = clientId
        val client = clientsList.value.firstOrNull { it.id == clientId } ?: return
        session.useClient(client.name)
        dealApprovalPaymentDays.value = if (client.agreedPaymentTermsDays > 0) client.agreedPaymentTermsDays.toString() else ""
        dealApprovalDiscountPct.value = if (client.standardOnInvoiceDiscountPct > 0.0) session.formatCleanNum(client.standardOnInvoiceDiscountPct) else ""
        dealApprovalBonusPct.value = if (client.standardOffInvoiceBonusPct > 0.0) session.formatCleanNum(client.standardOffInvoiceBonusPct) else ""
        recalculateDealScoring()
    }

    fun saveClientProfile(profile: ClientNegotiationProfile, isNew: Boolean) {
        if (isNew) {
            clientRepository.addClient(profile)
            selectClient(profile.id)
        } else {
            clientRepository.updateClient(profile)
            if (selectedClientId.value == profile.id) {
                selectClient(profile.id)
            }
        }
        scope.launch {
            clientRepository.saveClientToCloud(profile)
                .onSuccess {
                    if (isNew) {
                        session.emitLocalized(
                            "Client '${profile.name}' added & synced!",
                            "Контрагент '${profile.name}' добавлен и синхронизирован!"
                        )
                    } else {
                        session.emitLocalized(
                            "Client '${profile.name}' updated & synced!",
                            "Данные контрагента '${profile.name}' обновлены и синхронизированы!"
                        )
                    }
                }
                .onFailure {
                    session.emitLocalized(
                        "Client saved locally, but cloud sync failed.",
                        "Контрагент сохранен локально, но облачная синхронизация не удалась."
                    )
                }
        }
    }

    fun deleteClientProfile(clientId: String) {
        val client = clientsList.value.firstOrNull { it.id == clientId }
        val name = client?.name ?: "Client"
        clientRepository.deleteClient(clientId)
        val remaining = clientsList.value
        if (selectedClientId.value == clientId) {
            val next = remaining.firstOrNull()
            if (next != null) {
                selectClient(next.id)
            } else {
                selectedClientId.value = ""
                session.useClient("")
            }
        }
        scope.launch {
            clientRepository.deleteClientFromCloud(clientId)
                .onSuccess {
                    session.emitLocalized("Client '$name' deleted", "Контрагент '$name' удален")
                }
                .onFailure {
                    session.emitLocalized(
                        "Removed locally, but cloud deletion failed.",
                        "Удалено локально, но удаление в облаке не удалось."
                    )
                }
        }
    }

    fun addNegotiationRound(
        clientId: String,
        buyerDemands: String,
        kamCounter: String,
        discountPct: Double,
        bonusPct: Double,
        termsDays: Int,
        outcome: String
    ) {
        val client = clientsList.value.firstOrNull { it.id == clientId } ?: return
        val nextRound = client.negotiationHistory.size + 1
        val touchpoint = NegotiationTouchpoint(
            roundNumber = nextRound,
            discountDemandedPct = discountPct,
            bonusDemandedPct = bonusPct,
            paymentTermsDemandedDays = termsDays,
            buyerDemands = buyerDemands,
            kamCounterOffer = kamCounter,
            outcomeStatus = outcome
        )
        val updated = clientRepository.addNegotiationTouchpoint(clientId, touchpoint)
        scope.launch {
            if (updated != null) {
                clientRepository.saveClientToCloud(updated)
            }
            session.emitLocalized(
                "Round $nextRound logged to client history!",
                "Раунд $nextRound зафиксирован в истории переговоров!"
            )
        }
    }

    fun resetApprovalSession() {
        selectedClientId.value = null
        dealApprovalStatus.value = DealApprovalStatus.DRAFT
    }
}
