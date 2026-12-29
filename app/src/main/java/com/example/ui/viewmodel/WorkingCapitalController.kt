package com.example.ui.viewmodel

import com.example.data.model.FunnelSummary
import com.example.data.model.LtvMetrics
import com.example.data.model.PnlModel
import com.example.domain.calculator.CashGapEngine
import com.example.domain.calculator.CashGapResult
import com.example.domain.calculator.CurrencyEngine
import com.example.domain.calculator.FunnelCalculator
import com.example.domain.calculator.FxStressTestEngine
import com.example.domain.calculator.FxStressTestResult
import com.example.domain.calculator.HurdleRoicEngine
import com.example.domain.calculator.HurdleRoicResult
import com.example.domain.calculator.LtvCalculator
import com.example.domain.calculator.PaymentTermsEngine
import com.example.domain.calculator.PaymentTermsResult
import com.example.domain.calculator.PnlRoiEngine
import com.example.domain.calculator.RoiPnlForecast
import com.example.domain.calculator.TornadoAnalysisResult
import com.example.domain.calculator.TornadoSensitivityEngine
import com.example.util.toCleanDouble
import com.example.util.toCleanInt
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Controller for SaaS Funnel/LTV, Contract P&L / ROI, Tornado Sensitivity,
 * Payment Terms, Cash Gap / Factoring, FX Stress-Test, and Hurdle ROIC.
 */
class WorkingCapitalController(
    private val session: DealSessionState,
    private val dealDiscountPctProvider: () -> Double
) {
    // SaaS & Funnel Economics
    val arpu = MutableStateFlow("")
    val grossMarginPct = MutableStateFlow("")
    val churnRatePct = MutableStateFlow("")
    val cac = MutableStateFlow("")
    private val _ltvMetrics = MutableStateFlow(
        LtvMetrics()
    )
    val ltvMetrics: StateFlow<LtvMetrics> = _ltvMetrics.asStateFlow()

    val funnelLeads = MutableStateFlow("")
    val funnelMqls = MutableStateFlow("")
    val funnelSqls = MutableStateFlow("")
    val funnelOpps = MutableStateFlow("")
    val funnelClosedWon = MutableStateFlow("")
    val avgDealValue = MutableStateFlow("")
    private val _funnelSummary = MutableStateFlow(
        FunnelCalculator.calculate(0, 0, 0, 0, 0, 0.0)
    )
    val funnelSummary: StateFlow<FunnelSummary> = _funnelSummary.asStateFlow()

    // Analytics (ROI, P&L & Tornado)
    val pnlRevenue = MutableStateFlow("")
    val pnlCogs = MutableStateFlow("")
    val pnlOpex = MutableStateFlow("")
    val pnlInvestment = MutableStateFlow("")
    val pnlDurationMonths = MutableStateFlow("")
    val fixedCosts = MutableStateFlow("")
    val unitPrice = MutableStateFlow("")
    val unitCost = MutableStateFlow("")
    private val _pnlModel = MutableStateFlow(
        PnlRoiEngine.calculate(
            revenue = 0.0,
            cogs = 0.0,
            opex = 0.0,
            initialInvestment = 0.0,
            fixedCosts = 0.0,
            pricePerUnit = 0.0,
            variableCostPerUnit = 0.0,
            dealDurationMonths = 0.0
        )
    )
    val pnlModel: StateFlow<PnlModel> = _pnlModel.asStateFlow()

    val tornadoDeltaPct = MutableStateFlow(5.0)
    private val _tornadoResult = MutableStateFlow(
        TornadoSensitivityEngine.calculate(
            revenue = 0.0,
            cogs = 0.0,
            opex = 0.0,
            deltaPct = 5.0,
            discountPct = 0.0
        )
    )
    val tornadoResult: StateFlow<TornadoAnalysisResult> = _tornadoResult.asStateFlow()

    // Payment Terms
    val termsDealAmount = MutableStateFlow("")
    val termsDays = MutableStateFlow("")
    val termsAnnualRate = MutableStateFlow("")
    val termsCashDiscount = MutableStateFlow("")
    private val _paymentTermsResult = MutableStateFlow(
        PaymentTermsEngine.calculate(
            dealAmount = 0.0,
            paymentDays = 0,
            annualInterestRatePct = 0.0,
            cashDiscountPct = 0.0
        )
    )
    val paymentTermsResult: StateFlow<PaymentTermsResult> = _paymentTermsResult.asStateFlow()

    // Cash Gap & Working Capital Peak
    val cashGapRevenue = MutableStateFlow("")
    val cashGapCogs = MutableStateFlow("")
    val cashGapPrepaidPct = MutableStateFlow("")
    val cashGapSupplierDays = MutableStateFlow("")
    val cashGapCustomerDays = MutableStateFlow("")
    val cashGapInventoryDays = MutableStateFlow("")
    val cashGapOverdraftRate = MutableStateFlow("")
    val cashGapFactoringAdvancePct = MutableStateFlow("")
    val cashGapFactoringFeePct = MutableStateFlow("")
    val cashGapFactoringRatePct = MutableStateFlow("")
    private val _cashGapResult = MutableStateFlow(
        CashGapEngine.calculate(
            dealRevenue = 0.0,
            cogsTotal = 0.0,
            prepaidPct = 0.0,
            supplierPayDays = 0,
            customerPayDays = 0,
            inventoryDays = 0,
            overdraftRatePct = 0.0
        )
    )
    val cashGapResult: StateFlow<CashGapResult> = _cashGapResult.asStateFlow()

    // FX Stress-Test
    val fxContractPrice = MutableStateFlow("")
    val fxCogsForeign = MutableStateFlow("")
    val fxForeignCurrency = MutableStateFlow("USD")
    val fxSpotRate = MutableStateFlow("")
    val fxHedgedPct = MutableStateFlow("")
    val fxHedgeRate = MutableStateFlow("")
    val fxDomesticCost = MutableStateFlow("")
    private val _fxStressResult = MutableStateFlow(
        FxStressTestEngine.calculate(
            contractPrice = 0.0,
            cogsForeignAmount = 0.0,
            foreignCurrencyCode = "USD",
            spotRate = 0.0,
            hedgedPct = 0.0,
            hedgeRate = 0.0,
            domesticCost = 0.0
        )
    )
    val fxStressResult: StateFlow<FxStressTestResult> = _fxStressResult.asStateFlow()

    // Hurdle Rate & ROIC Guardrail
    val hurdleDealRevenue = MutableStateFlow("")
    val hurdleNetProfit = MutableStateFlow("")
    val hurdleTiedUpCapital = MutableStateFlow("")
    val hurdleCycleDays = MutableStateFlow("")
    val hurdleCorporateRate = MutableStateFlow("")
    private val _hurdleRoicResult = MutableStateFlow(
        HurdleRoicEngine.calculate(
            dealRevenue = 0.0,
            dealNetProfit = 0.0,
            tiedUpCapital = 0.0,
            cycleDays = 0,
            corporateHurdleRatePct = 0.0
        )
    )
    val hurdleRoicResult: StateFlow<HurdleRoicResult> = _hurdleRoicResult.asStateFlow()

    fun updateLtvCalculations() {
        _ltvMetrics.value = LtvCalculator.calculate(
            arpu = arpu.value.toCleanDouble() ?: 0.0,
            grossMarginPct = grossMarginPct.value.toCleanDouble() ?: 0.0,
            churnRatePct = churnRatePct.value.toCleanDouble(),
            cac = cac.value.toCleanDouble() ?: 0.0
        )
    }

    fun updateFunnelCalculations() {
        _funnelSummary.value = FunnelCalculator.calculate(
            leads = funnelLeads.value.toCleanInt() ?: 0,
            mqls = funnelMqls.value.toCleanInt() ?: 0,
            sqls = funnelSqls.value.toCleanInt() ?: 0,
            opportunities = funnelOpps.value.toCleanInt() ?: 0,
            closedWon = funnelClosedWon.value.toCleanInt() ?: 0,
            avgDealValue = avgDealValue.value.toCleanDouble() ?: 0.0
        )
    }

    fun updatePnlCalculations() {
        val rev = pnlRevenue.value.toCleanDouble() ?: 0.0
        val cogs = pnlCogs.value.toCleanDouble() ?: 0.0
        val opex = pnlOpex.value.toCleanDouble() ?: 0.0
        val inv = pnlInvestment.value.toCleanDouble() ?: 0.0
        val dur = pnlDurationMonths.value.toCleanDouble() ?: 0.0
        val fixed = fixedCosts.value.toCleanDouble() ?: 0.0
        val pUnit = unitPrice.value.toCleanDouble() ?: 0.0
        val cUnit = unitCost.value.toCleanDouble() ?: 0.0

        _pnlModel.value = PnlRoiEngine.calculate(
            revenue = rev,
            cogs = cogs,
            opex = opex,
            initialInvestment = inv,
            fixedCosts = fixed,
            pricePerUnit = pUnit,
            variableCostPerUnit = cUnit,
            dealDurationMonths = dur
        )
        updateTornadoCalculations()
    }

    fun setTornadoDeltaPct(pct: Double) {
        tornadoDeltaPct.value = pct
        updateTornadoCalculations()
    }

    fun updateTornadoCalculations() {
        _tornadoResult.value = TornadoSensitivityEngine.calculate(
            revenue = pnlRevenue.value.toCleanDouble() ?: 0.0,
            cogs = pnlCogs.value.toCleanDouble() ?: 0.0,
            opex = pnlOpex.value.toCleanDouble() ?: 0.0,
            deltaPct = tornadoDeltaPct.value,
            discountPct = dealDiscountPctProvider()
        )
    }

    fun applyRoiPnlForecast(forecast: RoiPnlForecast) {
        if (forecast.monthlyPoints.isEmpty()) return
        pnlRevenue.value = session.formatCleanNum(forecast.total12MonthRevenue)
        val cogs = maxOf(0.0, forecast.total12MonthRevenue - forecast.total12MonthGrossProfit)
        pnlCogs.value = session.formatCleanNum(cogs)
        pnlOpex.value = session.formatCleanNum(forecast.total12MonthOpex)
        pnlInvestment.value = session.formatCleanNum(forecast.totalCacInvestment)
        pnlDurationMonths.value = "12"
        updatePnlCalculations()
        session.emitLocalized(
            "Applied 12-Month Cohort Forecast to Contract P&L",
            "Прогноз когорты 12м применен к P&L контракта"
        )
    }

    fun updatePaymentTermsCalculations() {
        _paymentTermsResult.value = PaymentTermsEngine.calculate(
            dealAmount = termsDealAmount.value.toCleanDouble() ?: 0.0,
            paymentDays = termsDays.value.toCleanInt() ?: 0,
            annualInterestRatePct = termsAnnualRate.value.toCleanDouble() ?: 0.0,
            cashDiscountPct = termsCashDiscount.value.toCleanDouble() ?: 0.0
        )
    }

    fun updateCashGapCalculations() {
        _cashGapResult.value = CashGapEngine.calculate(
            dealRevenue = cashGapRevenue.value.toCleanDouble() ?: 0.0,
            cogsTotal = cashGapCogs.value.toCleanDouble() ?: 0.0,
            prepaidPct = cashGapPrepaidPct.value.toCleanDouble() ?: 0.0,
            supplierPayDays = cashGapSupplierDays.value.toCleanInt() ?: 0,
            customerPayDays = cashGapCustomerDays.value.toCleanInt() ?: 0,
            inventoryDays = cashGapInventoryDays.value.toCleanInt() ?: 0,
            overdraftRatePct = cashGapOverdraftRate.value.toCleanDouble() ?: 0.0,
            factoringAdvancePct = cashGapFactoringAdvancePct.value.toCleanDouble() ?: 0.0,
            factoringFeePct = cashGapFactoringFeePct.value.toCleanDouble() ?: 0.0,
            factoringInterestRatePct = cashGapFactoringRatePct.value.toCleanDouble() ?: 0.0
        )
    }

    fun updateFxStressCalculations() {
        _fxStressResult.value = FxStressTestEngine.calculate(
            contractPrice = fxContractPrice.value.toCleanDouble() ?: 0.0,
            cogsForeignAmount = fxCogsForeign.value.toCleanDouble() ?: 0.0,
            foreignCurrencyCode = fxForeignCurrency.value,
            spotRate = fxSpotRate.value.toCleanDouble() ?: 0.0,
            hedgedPct = fxHedgedPct.value.toCleanDouble() ?: 0.0,
            hedgeRate = fxHedgeRate.value.toCleanDouble() ?: 0.0,
            domesticCost = fxDomesticCost.value.toCleanDouble() ?: 0.0
        )
    }

    fun setFxStressForeignCurrency(curr: String) {
        fxForeignCurrency.value = curr
        val liveCrossRate = CurrencyEngine.getCrossRate(
            sourceCode = curr,
            targetCode = session.selectedCurrency.value,
            rates = session.currencyRates.value
        )
        fxSpotRate.value = if (liveCrossRate > 0.0) session.formatCleanNum(liveCrossRate) else ""
        fxHedgeRate.value = ""
        updateFxStressCalculations()
    }

    fun updateHurdleRoicCalculations() {
        _hurdleRoicResult.value = HurdleRoicEngine.calculate(
            dealRevenue = hurdleDealRevenue.value.toCleanDouble() ?: 0.0,
            dealNetProfit = hurdleNetProfit.value.toCleanDouble() ?: 0.0,
            tiedUpCapital = hurdleTiedUpCapital.value.toCleanDouble() ?: 0.0,
            cycleDays = hurdleCycleDays.value.toCleanInt() ?: 0,
            corporateHurdleRatePct = hurdleCorporateRate.value.toCleanDouble() ?: 0.0
        )
    }
}
