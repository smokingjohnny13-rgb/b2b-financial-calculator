package com.example

import com.example.data.model.AmortizationScheme
import com.example.data.model.DealApprovalStatus
import com.example.data.model.SavedDeal
import com.example.data.repository.AuthRepository
import com.example.data.repository.ClientNegotiationRepository
import com.example.data.repository.DealRepository
import com.example.data.repository.InMemoryDraftStore
import com.example.data.repository.WorkspaceDraftStorage
import com.example.domain.calculator.AmortizationEngine
import com.example.domain.calculator.CashGapEngine
import com.example.domain.calculator.CurrencyCreditLegInput
import com.example.domain.calculator.CurrencyEngine
import com.example.domain.calculator.DealScoringEngine
import com.example.domain.calculator.LandedCostCalculator
import com.example.domain.calculator.MultiCurrencyCreditEngine
import com.example.domain.calculator.PaymentTermsEngine
import com.example.domain.calculator.PlanFactVarianceEngine
import com.example.domain.calculator.PnlRoiEngine
import com.example.domain.calculator.PromoBreakEvenEngine
import com.example.service.PdfExportService
import com.example.ui.viewmodel.BigDealViewModel
import com.example.ui.viewmodel.DealSessionState
import com.example.ui.viewmodel.FinancingController
import com.example.ui.viewmodel.LoanRateField
import com.example.ui.viewmodel.PricingMarginController
import com.example.ui.viewmodel.WorkingCapitalController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.text.NumberFormat
import java.util.Locale

class AuditRegressionFixesTest {

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `separate input amounts survive save and reopen including a deliberately empty phase`() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        try {
            val vm = BigDealViewModel(
                dealRepository = DealRepository(),
                authRepository = AuthRepository(),
                clientRepository = ClientNegotiationRepository()
            )
            vm.dealTitle.value = "Separate phase payments"
            vm.principalAmount.value = "1000"
            vm.tenureMonths.value = "6"
            vm.toggleGracePeriod(true)
            vm.graceTenureMonths.value = "2"
            vm.applyPolicyRate(LoanRateField.GRACE, 12.0)
            vm.applyPolicyRate(LoanRateField.POST_GRACE, 24.0)
            vm.setCustomMonthlyPayment("300")
            vm.setCustomGraceMonthlyPayment("100")
            assertEquals("300", vm.customMonthlyPayment.value)
            val expected = vm.amortization.value.schedule
            assertEquals(listOf(100.0, 100.0, 300.0, 300.0, 251.11), expected.map { it.payment })
            vm.saveCurrentDeal()
            val saved = vm.savedDeals.value.first()
            assertEquals(100.0, saved.financingCustomGracePayment ?: -1.0, 0.0)
            vm.clearCustomMonthlyPayment()
            assertEquals("100", vm.customGraceMonthlyPayment.value)
            vm.loadDeal(saved)
            assertEquals(expected, vm.amortization.value.schedule)
            vm.loadDeal(saved.copy(financingCustomGracePayment = 0.0))
            assertEquals("", vm.customGraceMonthlyPayment.value)
            assertEquals("300", vm.customMonthlyPayment.value)
            assertEquals(10.0, vm.amortization.value.schedule.first().payment, 0.0)
            vm.loadDeal(saved.copy(financingCustomGracePayment = null))
            assertEquals("300", vm.customGraceMonthlyPayment.value)
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun `separate grace and post-grace amounts reconcile to cents`() {
        val result = splitPaymentLoan(grace = 100.0, afterGrace = 300.0)
        assertEquals(listOf(100.0, 100.0, 300.0, 300.0, 251.11), result.schedule.map { it.payment })
        assertEquals(listOf(12.0, 12.0, 24.0, 24.0, 24.0), result.schedule.map { it.rateAppliedPct })
        assertEquals(819.10, result.schedule[1].remainingBalance, 0.0)
        assertEquals(0.0, result.schedule.last().remainingBalance, 0.0)
        assertEquals(100.0, result.gracePeriodicPayment, 0.0)
        assertEquals(300.0, result.postGracePeriodicPayment, 0.0)
        assertEquals(200.0, result.totalGracePayments, 0.0)
        assertEquals(851.11, result.totalPostGracePayments, 0.0)
        assertEquals(1051.11, result.totalPayments, 0.0)
        assertEquals(51.11, result.totalInterest, 0.0)
    }

    @Test
    fun `empty phase uses its own standard payment and grace can end in payoff`() {
        val afterOnly = splitPaymentLoan(grace = null, afterGrace = 300.0)
        assertEquals(listOf(10.0, 10.0), afterOnly.schedule.take(2).map { it.payment })
        assertEquals(300.0, afterOnly.postGracePeriodicPayment, 0.0)

        val graceOnly = splitPaymentLoan(grace = 100.0, afterGrace = null)
        assertEquals(100.0, graceOnly.gracePeriodicPayment, 0.0)
        assertEquals(215.12, graceOnly.postGracePeriodicPayment, 0.0)
        assertEquals(6, graceOnly.schedule.size)

        val early = splitPaymentLoan(grace = 1500.0, afterGrace = 300.0)
        assertEquals(listOf(1010.0), early.schedule.map { it.payment })
        assertEquals(1, early.gracePeriodsCount)
        assertEquals(0.0, early.postGracePeriodicPayment, 0.0)
        assertEquals(0.0, early.totalPostGracePayments, 0.0)
        assertEquals(1010.0, early.periodicPayment, 0.0)

        val noGrace = splitPaymentLoan(grace = 1500.0, afterGrace = 300.0, hasGrace = false)
        val noGraceControl = splitPaymentLoan(grace = null, afterGrace = 300.0, hasGrace = false)
        assertEquals(noGraceControl, noGrace)
        assertEquals(300.0, noGrace.schedule.first().payment, 0.0)
    }

    private fun splitPaymentLoan(grace: Double?, afterGrace: Double?, hasGrace: Boolean = true) =
        AmortizationEngine.calculate(
            principal = 1000.0,
            annualInterestRatePct = 12.0,
            tenureMonths = 6,
            hasGracePeriod = hasGrace,
            graceTenureMonths = 2,
            graceInterestRatePct = 12.0,
            postGraceInterestRatePct = 24.0,
            customPeriodicPayment = afterGrace,
            customGracePeriodicPayment = grace
        )

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `policy rate updates only the selected loan phase and survives reload`() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        try {
            val vm = BigDealViewModel(
                dealRepository = DealRepository(),
                authRepository = AuthRepository(),
                clientRepository = ClientNegotiationRepository()
            )
            vm.dealTitle.value = "Policy rate loan"
            vm.principalAmount.value = "10000"
            vm.tenureMonths.value = "12"
            vm.applyPolicyRate(LoanRateField.ANNUAL, 12.0)
            assertEquals(100.0, vm.amortization.value.schedule.first().interest, 0.0)

            vm.toggleGracePeriod(true)
            vm.graceTenureMonths.value = "3"
            vm.graceInterestRate.value = "0"
            vm.applyPolicyRate(LoanRateField.POST_GRACE, 9.0)
            val afterGrace = vm.amortization.value
            assertEquals("12", vm.annualInterestRate.value)
            assertEquals("0", vm.graceInterestRate.value)
            assertEquals(3, afterGrace.gracePeriodsCount)
            assertTrue(afterGrace.schedule.take(3).all { it.payment == 0.0 && it.remainingBalance == 10000.0 })
            assertEquals(9, afterGrace.schedule.drop(3).size)
            assertTrue(afterGrace.schedule.drop(3).all { it.rateAppliedPct == 9.0 })
            assertEquals(75.0, afterGrace.schedule[3].interest, 0.0)
            assertEquals(1153.19, afterGrace.schedule[3].payment, 0.0)
            assertEquals(378.74, afterGrace.totalInterest, 0.0)
            assertEquals(10378.74, afterGrace.totalPayments, 0.0)
            assertEquals(0.0, afterGrace.schedule.last().remainingBalance, 0.0)

            vm.saveCurrentDeal()
            val saved = vm.savedDeals.value.first()
            vm.applyPolicyRate(LoanRateField.GRACE, 3.75)
            val duringGrace = vm.amortization.value
            assertTrue(duringGrace.schedule.take(3).all { it.interest == 31.25 && it.principal == 0.0 })
            assertEquals(afterGrace.schedule.drop(3), duringGrace.schedule.drop(3))
            assertEquals(10472.49, duringGrace.totalPayments, 0.0)
            vm.loadDeal(saved)
            assertEquals(afterGrace.schedule, vm.amortization.value.schedule)
            assertEquals("9", vm.postGraceInterestRate.value)
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun `zero post-grace rate survives toggling grace and applying a grace rate`() {
        val financing = FinancingController(DealSessionState(CoroutineScope(Dispatchers.Unconfined)))
        financing.principalAmount.value = "10000"
        financing.tenureMonths.value = "12"
        financing.annualInterestRate.value = "12"
        financing.graceTenureMonths.value = "3"
        financing.postGraceInterestRate.value = "0.0"
        financing.toggleGracePeriod(true)
        financing.applyPolicyRate(LoanRateField.GRACE, 3.75)
        assertEquals("0.0", financing.postGraceInterestRate.value)
        assertEquals(93.75, financing.amortization.value.totalInterest, 0.0)
        assertTrue(financing.amortization.value.schedule.drop(3).all { it.interest == 0.0 })
    }

    // 1. CashGapEngine: withheld factoring fee + zero advance
    @Test
    fun `test factoring with upfront fee deductions never falsely beats cheaper overdraft`() {
        // Deal: Rev 1000, COGS 1000, 100% Prepaid, DSO 365, Overdraft 10% -> pure overdraft = 100.00
        // Factoring: 100% advance (1000) with 9.75% fee (97.50) -> netImmediateCash = 902.50
        // Remaining 97.50 uncovered gap at 10% for 365d costs 9.75 -> total 107.25 > 100.00 -> NOT cheaper
        val result = CashGapEngine.calculate(
            dealRevenue = 1000.0,
            cogsTotal = 1000.0,
            prepaidPct = 100.0,
            supplierPayDays = 0,
            customerPayDays = 365,
            inventoryDays = 0,
            overdraftRatePct = 10.0,
            factoringAdvancePct = 100.0,
            factoringFeePct = 9.75,
            factoringInterestRatePct = 0.0
        )

        assertEquals(100.0, result.overdraftCost, 0.01)
        assertEquals(902.50, result.factoringNetImmediateCash, 0.01)
        assertEquals(9.75, result.factoringBridgeOverdraftCost, 0.01)
        assertEquals(107.25, result.factoringScenarioTotalCost, 0.01)
        assertFalse(result.isFactoringCheaper)

        // Zero advance with fees -> netImmediateCash == 0 -> not applicable, not cheaper
        val zeroAdvance = CashGapEngine.calculate(
            dealRevenue = 1000.0,
            cogsTotal = 800.0,
            prepaidPct = 100.0,
            customerPayDays = 60,
            overdraftRatePct = 18.0,
            factoringAdvancePct = 0.0,
            factoringFeePct = 0.0,
            factoringInterestRatePct = 0.0
        )
        assertFalse(zeroAdvance.isFactoringApplicable)
        assertFalse(zeroAdvance.isFactoringCheaper)
    }

    // 2. Precision preservation across formatter, Deal load, Plan-Fact import
    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `test sub-cent precision preserved on reload and plan-fact transfer`() {
        val scope = CoroutineScope(Dispatchers.Unconfined)
        val session = DealSessionState(scope)
        assertEquals("100.005", session.formatCleanNum(100.005))
        assertEquals("97.445", session.formatCleanNum(97.445))
        assertEquals("1.509259", session.formatCleanNum(1.509259))

        val mainDispatcher = UnconfinedTestDispatcher()
        Dispatchers.setMain(mainDispatcher)
        try {
            val vm = BigDealViewModel(
                dealRepository = DealRepository(),
                authRepository = AuthRepository(),
                clientRepository = ClientNegotiationRepository()
            )
            // Case A: 100.005 * 10000 = 1,000,050.00
            vm.dealTitle.value = "Sub-Cent Deal"
            vm.dealApprovalSellingPrice.value = "100.005"
            vm.dealApprovalCostPrice.value = "60"
            vm.dealApprovalVolumeUnits.value = "10000"
            vm.recalculateDealScoring()
            assertEquals(1_000_050.0, vm.dealScoringResult.value.totalRevenue, 0.01)

            vm.approveDeal()
            val saved = vm.savedDeals.value.first()
            vm.dealApprovalSellingPrice.value = ""
            vm.loadDeal(saved)
            assertEquals("100.005", vm.dealApprovalSellingPrice.value)
            assertEquals(1_000_050.0, vm.dealScoringResult.value.totalRevenue, 0.01)

            // Case B: 100 * 0.97445 (e.g. 97.445 net-net) * 10000 = 974,450.00 transferred to Plan-Fact
            vm.dealApprovalSellingPrice.value = "100"
            vm.dealApprovalCostPrice.value = "50"
            vm.dealApprovalVolumeUnits.value = "10000"
            vm.dealApprovalDiscountPct.value = "2.555"
            vm.dealApprovalBonusPct.value = "0"
            vm.dealApprovalLogisticsCost.value = "0"
            vm.recalculateDealScoring()
            assertEquals(974_450.0, vm.dealScoringResult.value.totalRevenue, 0.01)

            vm.importPlanFromCurrentDeal()
            assertEquals("97.445", vm.planFactPlanPrice.value)
            assertEquals(974_450.0, vm.planFactResult.value.planRevenue, 0.01)

            val directPf = PlanFactVarianceEngine.calculate(
                planPrice = 97.445,
                planVolume = 10000,
                planCost = 50.0,
                planDays = 0,
                actualPrice = 0.0,
                actualVolume = 0,
                actualCost = 0.0,
                actualDays = 0
            )
            assertEquals(97.445, directPf.planPrice, 0.00001)
            assertEquals(974_450.0, directPf.planRevenue, 0.01)
        } finally {
            Dispatchers.resetMain()
        }
    }

    // 3. DealScoringEngine preserves negative Net-Net when logistics exceed invoice price
    @Test
    fun `test deal scoring preserves full loss when logistics exceed invoice price`() {
        val result = DealScoringEngine.calculate(
            sellingPrice = 100.0,
            costPrice = 60.0,
            volumeUnits = 10,
            logisticsCostPerUnit = 120.0
        )
        assertEquals(-20.0, result.netNetPrice, 0.01)
        assertEquals(-800.0, result.profitAfterCostOfCapital, 0.01)
    }

    // 4. Break-even ceiling accuracy in P&L and Promo Break-Even
    @Test
    fun `test pnl and promo break-even ceiling uses exact fractional threshold`() {
        // 2500.10 / 25 = 100.004 -> requires 101 units (not 100)
        val pnlFrac = PnlRoiEngine.calculate(
            revenue = 10_000.0,
            cogs = 7_500.0,
            opex = 0.0,
            initialInvestment = 0.0,
            fixedCosts = 2500.10,
            pricePerUnit = 100.0,
            variableCostPerUnit = 75.0
        )
        assertEquals(101, kotlin.math.ceil(pnlFrac.breakEvenUnits).toInt())

        // Fixed costs 2700, price 80, varCost 0 -> 33.75 -> 34 units * 80 = 2720.00 (not 2666.67)
        val pnlConsistent = PnlRoiEngine.calculate(
            revenue = 5000.0,
            cogs = 0.0,
            opex = 0.0,
            initialInvestment = 0.0,
            fixedCosts = 2700.0,
            pricePerUnit = 80.0,
            variableCostPerUnit = 0.0
        )
        assertEquals(34, kotlin.math.ceil(pnlConsistent.breakEvenUnits).toInt())
        assertEquals(2720.0, pnlConsistent.breakEvenRevenue, 0.01)

        // Promo Break-Even: base price 100, cost 50, vol 100 (base GP = 5000), promo disc 7% (promo margin = 43)
        // Exact break-even = 5000 / 43 = 116.279... -> must round UP to 117 units (116 * 43 = 4988 < 5000!)
        val promo = PromoBreakEvenEngine.calculate(
            regularPrice = 100.0,
            unitCost = 50.0,
            promoDiscountPct = 7.0,
            baseVolume = 100
        )
        assertEquals(117L, promo.breakEvenRequiredUnits)
        assertTrue(promo.breakEvenRequiredUnits * promo.promoUnitMargin >= promo.baseGrossProfit)
    }

    // 5. Amortization integer-cent schedule reconciliation
    @Test
    fun `test amortization schedule payment sum matches totalPayments across modes`() {
        // 1000 / 0% / 3 months -> [333.33, 333.33, 333.34], sum = 1000.00
        val zeroRate = AmortizationEngine.calculate(
            principal = 1000.0,
            annualInterestRatePct = 0.0,
            tenureMonths = 3
        )
        assertEquals(3, zeroRate.schedule.size)
        assertEquals(1000.0, zeroRate.totalPayments, 0.001)
        assertEquals(zeroRate.totalPayments, zeroRate.schedule.sumOf { it.payment }, 0.001)
        assertEquals(0.0, zeroRate.schedule.last().remainingBalance, 0.001)

        val diff = AmortizationEngine.calculate(
            principal = 10000.0,
            annualInterestRatePct = 14.5,
            tenureMonths = 7,
            scheme = AmortizationScheme.DIFFERENTIATED
        )
        assertEquals(diff.totalPayments, diff.schedule.sumOf { it.payment }, 0.001)
        assertEquals(diff.totalInterest, diff.schedule.sumOf { it.interest }, 0.001)
        assertEquals(0.0, diff.schedule.last().remainingBalance, 0.001)

        val grace = AmortizationEngine.calculate(
            principal = 50_000.0,
            annualInterestRatePct = 12.0,
            tenureMonths = 12,
            hasGracePeriod = true,
            graceTenureMonths = 3,
            graceInterestRatePct = 6.0,
            postGraceInterestRatePct = 15.0
        )
        assertEquals(grace.totalPayments, grace.schedule.sumOf { it.payment }, 0.001)
        assertEquals(grace.totalInterest, grace.schedule.sumOf { it.interest }, 0.001)
        assertEquals(0.0, grace.schedule.last().remainingBalance, 0.001)

        val floating = AmortizationEngine.calculate(
            principal = 25_000.0,
            annualInterestRatePct = 10.0,
            tenureMonths = 9,
            isFloatingRate = true,
            floatingBenchmarkRatePct = 9.5,
            floatingSpreadPct = 3.0,
            floatingRateTrendAnnualPct = -1.0
        )
        assertEquals(floating.totalPayments, floating.schedule.sumOf { it.payment }, 0.001)
        assertEquals(floating.totalInterest, floating.schedule.sumOf { it.interest }, 0.001)
        assertEquals(0.0, floating.schedule.last().remainingBalance, 0.001)
    }

    // 6. LandedCost exact component coefficient and override threshold
    @Test
    fun `test landed cost preserves 6dp component coefficient and detects small manual overrides`() {
        val exactCoeff = LandedCostCalculator.buildCoefficientFromComponents(
            logisticsPct = 15.0,
            dutyPct = 7.555,
            vatPct = 20.0,
            brokerFeesPct = 2.5
        )
        // 1.15 * 1.07555 * 1.20 + 0.025 = 1.484259 + 0.025 = 1.509259
        assertEquals(1.509259, exactCoeff, 1e-6)

        val directExact = LandedCostCalculator.calculateDirect(
            fobPrice = 1_000_000.0,
            coefficient = exactCoeff,
            logisticsPct = 15.0,
            dutyPct = 7.555,
            vatPct = 20.0,
            brokerFeesPct = 2.5
        )
        assertEquals(1_509_259.0, directExact.landedCost, 0.01)
        assertFalse(directExact.hasManualCoeffOverride)

        val directOverride = LandedCostCalculator.calculateDirect(
            fobPrice = 1_000_000.0,
            coefficient = 1.5093,
            logisticsPct = 15.0,
            dutyPct = 7.555,
            vatPct = 20.0,
            brokerFeesPct = 2.5
        )
        assertTrue(directOverride.hasManualCoeffOverride)
        assertEquals(41.0, directOverride.manualCoeffAdjustmentAmount, 0.01)
    }

    // 7. Unknown currency safety & undefined same-day trade credit APR
    @Test
    fun `test unknown currency returns zero rate and same-day trade credit marks APR undefined`() {
        assertEquals(0.0, CurrencyEngine.convert(1000.0, "ZZZ", "USD"), 0.0)
        assertEquals(0.0, CurrencyEngine.getCrossRate("ZZZ", "USD"), 0.0)
        assertNull(CurrencyEngine.convertOrNull(1000.0, "ZZZ", "USD"))
        assertNull(CurrencyEngine.getCrossRateOrNull("USD", "ZZZ"))

        val multiCredit = MultiCurrencyCreditEngine.calculate(
            dealAmount = 10_000.0,
            baseCurrencyCode = "USD",
            tenureMonths = 6,
            legsInput = listOf(CurrencyCreditLegInput(currencyCode = "ZZZ", annualRatePct = 10.0, allocationPct = 100.0))
        )
        assertEquals(0.0, multiCredit.legs.first().spotCrossRate, 0.0)

        val sameDayTerms = PaymentTermsEngine.analyzeTermsProlongation(
            dealAmount = 50_000.0,
            originalDays = 10,
            prolongedDays = 10,
            annualInterestRatePct = 18.0,
            cashDiscountPct = 2.0,
            cashDiscountTermsDays = 10
        )
        assertFalse(sameDayTerms.isTradeCreditAprDefined)
        org.junit.Assert.assertNull(sameDayTerms.tradeCreditApr)
        org.junit.Assert.assertNull(sameDayTerms.tradeCreditCompoundEarPct)
    }

    // 8. State isolation on loadDeal & importPlanFromCurrentDeal
    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `test loadDeal clears stale pnl opex capex and never copies plan into actuals`() {
        val mainDispatcher = UnconfinedTestDispatcher()
        Dispatchers.setMain(mainDispatcher)
        try {
            val vm = BigDealViewModel(
                dealRepository = DealRepository(),
                authRepository = AuthRepository(),
                clientRepository = ClientNegotiationRepository()
            )
            // Populate dirty P&L and Plan-Fact Actuals from another workspace session
            vm.pnlOpex.value = "12000"
            vm.pnlInvestment.value = "50000"
            vm.pnlDurationMonths.value = "24"
            vm.fixedCosts.value = "8000"
            vm.planFactActualPrice.value = "77"
            vm.planFactActualVolume.value = "555"
            vm.planFactActualCost.value = "44"
            vm.planFactActualDays.value = "90"
            vm.planFactActualPenalties.value = "1500"

            vm.applyCountryTradeProfile(LandedCostCalculator.COUNTRY_PROFILES.single { it.code == "KZ" })

            // Deal with commercial snapshot only, no Plan-Fact stored
            val targetDeal = SavedDeal(
                id = "clean-deal",
                title = "Clean Deal",
                clientName = "Clean Client",
                dealValue = 900.0,
                marginPct = 35.0,
                approvalStatus = DealApprovalStatus.DRAFT.name,
                hasDealTermsSnapshot = true,
                dealSellingPrice = 100.0,
                dealCostPrice = 65.0,
                dealVolumeUnits = 9,
                hasPlanFactData = false
            )
            vm.loadDeal(targetDeal)

            assertEquals("", vm.pnlOpex.value)
            assertEquals("", vm.pnlInvestment.value)
            assertEquals("", vm.pnlDurationMonths.value)
            assertEquals("", vm.fixedCosts.value)

            assertEquals("65", vm.dealApprovalCostPrice.value)
            assertEquals("65", vm.planFactPlanCost.value)
            assertEquals("100", vm.planFactPlanPrice.value)
            assertEquals("", vm.planFactActualPrice.value)
            assertEquals("", vm.planFactActualVolume.value)
            assertEquals("", vm.planFactActualCost.value)
            assertEquals("", vm.planFactActualDays.value)
            assertEquals("", vm.planFactActualPenalties.value)

            // Dirty actuals manually, then importPlanFromCurrentDeal -> must keep actuals untouched unless user sets them
            vm.planFactActualPrice.value = ""
            vm.importPlanFromCurrentDeal()
            assertEquals("", vm.planFactActualPrice.value)
            assertEquals("", vm.planFactActualVolume.value)
        } finally {
            Dispatchers.resetMain()
        }
    }

    // 9. PdfExportService zero-demo fallbacks on unmodeled data
    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `test pdf snapshot helpers contain no demo fallback numbers when unmodeled`() {
        val mainDispatcher = UnconfinedTestDispatcher()
        Dispatchers.setMain(mainDispatcher)
        try {
            val vm = BigDealViewModel(
                dealRepository = DealRepository(),
                authRepository = AuthRepository(),
                clientRepository = ClientNegotiationRepository()
            )
            val currencyFmt = NumberFormat.getCurrencyInstance(Locale.US)
            val percentFmt = NumberFormat.getNumberInstance(Locale.US).apply {
                maximumFractionDigits = 1
                minimumFractionDigits = 1
            }
            val emptyDeal = SavedDeal()
            val forbiddenDemoValues = listOf("86/100", "87.40", "2,400", "150,000", "47.48", "1.48x", "37.1%", "800")

            val scoringNull = PdfExportService.buildScoringSectionSnapshot(null, null, currencyFmt, percentFmt)
            val scoringEmpty = PdfExportService.buildScoringSectionSnapshot(vm.dealScoringResult.value, vm.dealApprovalStatus.value, currencyFmt, percentFmt)
            assertFalse(scoringNull.isModeled)
            assertFalse(scoringEmpty.isModeled)
            assertTrue(scoringEmpty.scoreSubtitle.contains("—/100"))
            assertEquals("—", scoringEmpty.priceRealizationText)

            val giveGet = PdfExportService.buildGiveGetSectionSnapshot(vm.giveGetResult.value, currencyFmt, percentFmt)
            assertFalse(giveGet.isModeled)
            assertEquals("Not modeled", giveGet.concessionTitle)

            val tornado = PdfExportService.buildTornadoSectionSnapshot(vm.tornadoResult.value, currencyFmt, percentFmt)
            assertFalse(tornado.isModeled)
            assertTrue(tornado.rows.isEmpty())

            val waterfall = PdfExportService.buildWaterfallSectionSnapshot(vm.waterfallResult.value, currencyFmt, percentFmt)
            assertFalse(waterfall.isModeled)
            assertTrue(waterfall.steps.all { it.second == "—" })

            val financing = PdfExportService.buildFinancingSectionSnapshot(emptyDeal, vm.amortization.value, currencyFmt)
            assertFalse(financing.isModeled)
            assertTrue(financing.costText.contains("—"))

            val landed = PdfExportService.buildLandedCostLine(vm.landedCostResult.value, currencyFmt)
            assertTrue(landed.startsWith("Landed Cost not modeled"))

            val breakEven = PdfExportService.formatBreakEvenSummary(vm.pnlModel.value, currencyFmt)
            assertEquals("—", breakEven)

            val combinedText = listOf(
                scoringNull.badgeTitle, scoringEmpty.badgeTitle, scoringEmpty.scoreSubtitle,
                scoringEmpty.priceRealizationText, scoringEmpty.guidanceText,
                giveGet.concessionTitle, giveGet.concessionCostLine, giveGet.scriptText,
                tornado.bannerText, waterfall.summaryText, financing.termText, financing.costText, landed, breakEven
            ).joinToString("\n")
            for (demo in forbiddenDemoValues) {
                assertFalse("Unexpected demo constant '$demo' in PDF fallback:\n$combinedText", combinedText.contains(demo))
            }
        } finally {
            Dispatchers.resetMain()
        }
    }

    // 10. MultiCurrencyCreditEngine: missing FX rate sets hasMissingFxRates and blocks totals / rate apply
    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `test unknown currency credit tranche flags missing fx rate and blocks zero-debt total`() {
        val result = MultiCurrencyCreditEngine.calculate(
            dealAmount = 1000.0,
            baseCurrencyCode = "USD",
            tenureMonths = 12,
            legsInput = listOf(CurrencyCreditLegInput(currencyCode = "ZZZ", annualRatePct = 10.0, allocationPct = 100.0))
        )
        assertTrue(result.hasMissingFxRates)
        assertEquals(listOf("ZZZ"), result.missingFxCurrencyCodes)
        assertFalse(result.legs.first().hasValidFxRate)
        assertEquals(0.0, result.totalRepaymentInBaseHedged, 0.0)
        assertEquals(0.0, result.totalRepaymentInBaseUnhedged, 0.0)
        assertEquals(0.0, result.weightedInterestRatePct, 0.0)
        assertEquals(0.0, result.weightedEffectiveRateWithHedgePct, 0.0)
        assertFalse(result.isHedgeAdvantageous)

        val mainDispatcher = UnconfinedTestDispatcher()
        Dispatchers.setMain(mainDispatcher)
        try {
            val vm = BigDealViewModel(
                dealRepository = DealRepository(),
                authRepository = AuthRepository(),
                clientRepository = ClientNegotiationRepository()
            )
            vm.annualInterestRate.value = "14.5"
            vm.creditPrincipal.value = "1000"
            vm.creditTenureMonths.value = "12"
            vm.creditSelectedCurrencies.value = listOf("ZZZ")
            vm.updateMultiCreditCalculations()

            assertTrue(vm.multiCreditResult.value.hasMissingFxRates)
            vm.applyCreditHedgedRateToFinancing()
            assertEquals("14.5", vm.annualInterestRate.value)
        } finally {
            Dispatchers.resetMain()
        }
    }

    // 11. Financing & P&L snapshots preserve downPayment, scheme, grace, OPEX, CapEx, duration on reload
    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `test saved deal preserves full financing and pnl parameters on reload`() {
        val mainDispatcher = UnconfinedTestDispatcher()
        Dispatchers.setMain(mainDispatcher)
        try {
            val vm = BigDealViewModel(
                dealRepository = DealRepository(),
                authRepository = AuthRepository(),
                clientRepository = ClientNegotiationRepository()
            )
            vm.dealTitle.value = "Full Loan & PnL Snapshot"
            vm.principalAmount.value = "10000"
            vm.downPayment.value = "2000"
            vm.annualInterestRate.value = "12"
            vm.tenureMonths.value = "12"
            vm.setAmortizationScheme(AmortizationScheme.DIFFERENTIATED)
            vm.toggleGracePeriod(true)
            vm.graceTenureMonths.value = "2"
            vm.graceInterestRate.value = "6"
            vm.postGraceInterestRate.value = "0"
            vm.customMonthlyPayment.value = ""
            vm.updateFinancing()
            val expectedPayments = vm.amortization.value.totalPayments

            vm.pnlRevenue.value = "25000"
            vm.pnlCogs.value = "10000"
            vm.pnlOpex.value = "3000"
            vm.pnlInvestment.value = "5000"
            vm.pnlDurationMonths.value = "12"
            vm.fixedCosts.value = "2000"
            vm.unitPrice.value = "250"
            vm.unitCost.value = "100"
            vm.updatePnlCalculations()
            val expectedNetProfit = vm.pnlModel.value.netProfit

            vm.saveCurrentDeal()
            val saved = vm.savedDeals.value.first()

            // Dirty every field before loading back
            vm.downPayment.value = ""
            vm.setAmortizationScheme(AmortizationScheme.ANNUITY)
            vm.toggleGracePeriod(false)
            vm.pnlOpex.value = ""
            vm.pnlInvestment.value = ""
            vm.pnlDurationMonths.value = ""
            vm.fixedCosts.value = ""

            vm.loadDeal(saved)

            assertEquals("2000", vm.downPayment.value)
            assertEquals(AmortizationScheme.DIFFERENTIATED, vm.amortizationScheme.value)
            assertTrue(vm.isGracePeriodEnabled.value)
            assertEquals("2", vm.graceTenureMonths.value)
            assertEquals("6", vm.graceInterestRate.value)
            assertEquals("0", vm.postGraceInterestRate.value)
            assertEquals(expectedPayments, vm.amortization.value.totalPayments, 0.01)

            assertEquals("3000", vm.pnlOpex.value)
            assertEquals("5000", vm.pnlInvestment.value)
            assertEquals("12", vm.pnlDurationMonths.value)
            assertEquals("2000", vm.fixedCosts.value)
            assertEquals(expectedNetProfit, vm.pnlModel.value.netProfit, 0.01)
        } finally {
            Dispatchers.resetMain()
        }
    }

    // 12. Plan-Fact empty actuals produce PENDING_ACTUALS instead of EROSION with zero delta
    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `test empty plan-fact actuals show PENDING_ACTUALS instead of fake erosion`() {
        val directPending = PlanFactVarianceEngine.calculate(
            planPrice = 100.0,
            planVolume = 10,
            planCost = 60.0,
            planDays = 0,
            actualPrice = 0.0,
            actualVolume = 0,
            actualCost = 0.0,
            actualDays = 0,
            hasActualData = false
        )
        assertEquals(com.example.domain.calculator.PlanFactHealthStatus.PENDING_ACTUALS, directPending.status)
        assertFalse(directPending.hasActualData)
        assertEquals(400.0, directPending.planNetProfit, 0.01)
        assertEquals(0.0, directPending.netProfitDelta, 0.0)

        val mainDispatcher = UnconfinedTestDispatcher()
        Dispatchers.setMain(mainDispatcher)
        try {
            val vm = BigDealViewModel(
                dealRepository = DealRepository(),
                authRepository = AuthRepository(),
                clientRepository = ClientNegotiationRepository()
            )
            vm.planFactPlanPrice.value = "100"
            vm.planFactPlanVolume.value = "10"
            vm.planFactPlanCost.value = "60"
            vm.planFactPlanDays.value = "0"
            vm.planFactActualPrice.value = ""
            vm.planFactActualVolume.value = ""
            vm.planFactActualCost.value = ""
            vm.planFactActualDays.value = ""
            vm.planFactActualPenalties.value = ""
            vm.updatePlanFactCalculations()

            val res = vm.planFactResult.value
            assertEquals(com.example.domain.calculator.PlanFactHealthStatus.PENDING_ACTUALS, res.status)
            assertFalse(res.hasActualData)
            assertEquals(400.0, res.planNetProfit, 0.01)
            assertEquals(0.0, res.netProfitDelta, 0.0)

            vm.pnlRevenue.value = "1234"
            vm.planFactActualVolume.value = "10"
            vm.updatePlanFactCalculations()
            assertFalse(vm.planFactResult.value.hasActualData)
            vm.applyFactToPnl()
            assertEquals("1234", vm.pnlRevenue.value)

            vm.planFactActualVolume.value = "0"
            vm.updatePlanFactCalculations()
            assertTrue(vm.planFactResult.value.hasActualData)
            vm.saveCurrentDeal()
            vm.loadDeal(vm.savedDeals.value.first())
            assertEquals("0", vm.planFactActualVolume.value)
            assertTrue(vm.planFactResult.value.hasActualData)
            assertEquals(-400.0, vm.planFactResult.value.netProfitDelta, 0.01)
        } finally {
            Dispatchers.resetMain()
        }
    }

    // 13. Logistics loss propagates intact to Plan-Fact and P&L without clamping to zero
    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `test negative net-net logistics loss propagates to Plan-Fact and Pnl on transfer and load`() {
        val mainDispatcher = UnconfinedTestDispatcher()
        Dispatchers.setMain(mainDispatcher)
        try {
            val vm = BigDealViewModel(
                dealRepository = DealRepository(),
                authRepository = AuthRepository(),
                clientRepository = ClientNegotiationRepository()
            )
            vm.dealTitle.value = "Logistics Loss Deal"
            vm.dealApprovalSellingPrice.value = "100"
            vm.dealApprovalCostPrice.value = "60"
            vm.dealApprovalLogisticsCost.value = "120"
            vm.dealApprovalVolumeUnits.value = "10"
            vm.dealApprovalPaymentDays.value = "0"
            vm.dealApprovalFinancingRate.value = "0"
            vm.recalculateDealScoring()
            assertEquals(-800.0, vm.dealScoringResult.value.profitAfterCostOfCapital, 0.01)

            vm.importPlanFromCurrentDeal()
            assertEquals("-20", vm.planFactPlanPrice.value)
            assertEquals(-800.0, vm.planFactResult.value.planNetProfit, 0.01)

            // Reload deal with terms snapshot only (no P&L or Plan-Fact stored) -> must keep -20 / -200 rev / -800 profit
            val termsOnlyDeal = SavedDeal(
                id = "loss-deal",
                title = "Logistics Loss Deal",
                approvalStatus = DealApprovalStatus.APPROVED.name,
                hasDealTermsSnapshot = true,
                dealSellingPrice = 100.0,
                dealCostPrice = 60.0,
                dealLogisticsCostPerUnit = 120.0,
                dealVolumeUnits = 10
            )
            vm.loadDeal(termsOnlyDeal)
            assertEquals("-200", vm.pnlRevenue.value)
            assertEquals(-800.0, vm.pnlModel.value.netProfit, 0.01)
            assertEquals(-800.0, vm.planFactResult.value.planNetProfit, 0.01)
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun `country VAT defaults leave manual and saved Landed Cost rates intact`() {
        val scope = CoroutineScope(Dispatchers.Unconfined)
        val session = DealSessionState(scope)
        val pricing = PricingMarginController(session)

        val rates = listOf(Triple("RU", 22.0, "20.0"), Triple("KZ", 16.0, "12.0"))
        for ((code, currentRate, legacyRate) in rates) {
            val profile = LandedCostCalculator.COUNTRY_PROFILES.single { it.code == code }
            pricing.applyCountryTradeProfile(profile)
            assertEquals(code, currentRate.toString(), pricing.customVatPct.value)

            pricing.fobPriceInput.value = "100"
            for (savedRate in listOf(legacyRate, "7.25", "0")) {
                pricing.customVatPct.value = savedRate
                pricing.recalculateCustomCoefficient()
                val original = pricing.landedCostResult.value
                val vatBase = original.fobPrice + original.freightAmount + original.customsDutyAmount
                assertEquals(savedRate, pricing.customVatPct.value)
                assertEquals(vatBase * savedRate.toDouble() / 100, original.importVatAmount, 0.01)

                val storage = WorkspaceDraftStorage(InMemoryDraftStore())
                storage.saveSnapshot(
                    session,
                    FinancingController(session),
                    pricing,
                    WorkingCapitalController(session) { 0.0 }
                )

                val reopenedSession = DealSessionState(scope)
                val reopened = PricingMarginController(reopenedSession)
                assertTrue(
                    storage.restoreInto(
                        reopenedSession,
                        FinancingController(reopenedSession),
                        reopened,
                        WorkingCapitalController(reopenedSession) { 0.0 },
                        recalculateAll = reopened::updateLandedCostCalculations
                    )
                )
                assertEquals(code, reopened.selectedCountry.value.code)
                assertEquals(savedRate, reopened.customVatPct.value)
                assertEquals(original, reopened.landedCostResult.value)
            }
        }
    }

    // 14. LandedCostCalculator reconciles itemized sum to total and floors reverse FOB
    @Test
    fun `test landed cost reconciles rounding drift in auto mode and floors reverse FOB`() {
        val direct = LandedCostCalculator.calculateDirect(
            fobPrice = 10.0,
            coefficient = 1.5085,
            logisticsPct = 15.0,
            dutyPct = 7.5,
            vatPct = 20.0,
            brokerFeesPct = 2.5
        )
        assertFalse(direct.hasManualCoeffOverride)
        assertEquals(15.09, direct.landedCost, 0.001)
        assertEquals(0.01, direct.manualCoeffAdjustmentAmount, 0.001)
        val componentsPlusAdj = direct.fobPrice + direct.freightAmount +
            direct.customsDutyAmount + direct.importVatAmount +
            direct.brokerFeesAmount + direct.manualCoeffAdjustmentAmount
        assertEquals(direct.landedCost, componentsPlusAdj, 0.001)

        val reverse = LandedCostCalculator.calculateReverse(
            targetLandedCost = 100.0,
            coefficient = 1.51
        )
        assertEquals(66.22, reverse.fobPrice, 0.001)
        assertTrue(reverse.fobPrice * 1.51 <= 100.0)
        assertEquals(99.99, reverse.landedCost, 0.001)
        assertEquals(reverse.landedCost, LandedCostCalculator.calculateDirect(reverse.fobPrice, 1.51).landedCost, 0.001)
    }

    @Test
    fun `whole-unit break even uses the unrounded quotient for quantity and revenue`() {
        val pnl = PnlRoiEngine.calculate(
            revenue = 0.0, cogs = 0.0, opex = 0.0, initialInvestment = 0.0,
            fixedCosts = 1_000_000_000.01, pricePerUnit = 1_000_000_000.0, variableCostPerUnit = 0.0
        )
        assertEquals("2", pnl.breakEvenRequiredUnits.toPlainString())
        assertEquals(2_000_000_000.0, pnl.breakEvenRevenue, 0.0)
    }

    @Test
    fun `zero allocation with no FX rate does not block the funded tranche`() {
        val result = MultiCurrencyCreditEngine.calculate(
            dealAmount = 1000.0, baseCurrencyCode = "USD", tenureMonths = 12,
            legsInput = listOf(
                CurrencyCreditLegInput("USD", 10.0, 100.0),
                CurrencyCreditLegInput("ZZZ", 10.0, 0.0)
            )
        )
        assertFalse(result.hasMissingFxRates)
        assertEquals(1100.0, result.totalRepaymentInBaseUnhedged, 0.01)
    }

    @Test
    fun `NPV adjusted plan skips deferral while actual still uses nominal cash terms`() {
        val result = PlanFactVarianceEngine.calculate(
            planPrice = 847.46, planVolume = 1, planCost = 0.0, planDays = 365,
            actualPrice = 1000.0, actualVolume = 1, actualCost = 0.0, actualDays = 365,
            capitalRatePct = 18.0, planPriceIsNpvAdjusted = true
        )
        assertEquals(0.0, result.planDeferralCost, 0.0)
        assertEquals(847.46, result.planNetProfit, 0.01)
        assertEquals(180.0, result.actualDeferralCost, 0.01)
    }

    // 15. PnlRoiEngine marks payback unreachable when net profit over contract horizon < CapEx
    @Test
    fun `test pnl finite horizon marks payback unachievable when profit below investment`() {
        // Revenue 1200 -> 20% tax => Net Profit 960; Investment 1000 over 6 months cannot pay back
        val shortHorizon = PnlRoiEngine.calculate(
            revenue = 1200.0,
            cogs = 0.0,
            opex = 0.0,
            initialInvestment = 1000.0,
            dealDurationMonths = 6.0
        )
        assertEquals(960.0, shortHorizon.netProfit, 0.01)
        assertFalse(shortHorizon.isPaybackAchievable)
        assertEquals(0.0, shortHorizon.paybackMonths, 0.0)

        val fullRecovery = PnlRoiEngine.calculate(
            revenue = 1200.0,
            cogs = 0.0,
            opex = 0.0,
            initialInvestment = 960.0,
            dealDurationMonths = 6.0
        )
        assertTrue(fullRecovery.isPaybackAchievable)
        assertEquals(6.0, fullRecovery.paybackMonths, 0.01)
    }

    @Test fun pdfShowsTheDirectionOfVolumeAndTheMinimumInvoice() {
        val currency = NumberFormat.getCurrencyInstance(Locale.US)
        val tornado = com.example.domain.calculator.TornadoSensitivityEngine.calculate(1000.0, 1200.0, 100.0, 10.0)
        val snapshot = PdfExportService.buildTornadoSectionSnapshot(tornado, currency, NumberFormat.getNumberInstance(Locale.US))
        assertTrue(snapshot.bannerText.contains("Volume +10%: EBITDA " + currency.format(-320.0)))
        val gap = CashGapEngine.calculate(1000.0, customerPayDays = 30, factoringAdvancePct = 80.0,
            factoringFeePct = 5.0)
        assertTrue(PdfExportService.formatFactoringSummary(gap, currency).contains(currency.format(1052.64)))
    }
}
