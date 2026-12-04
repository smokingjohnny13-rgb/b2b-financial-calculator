package com.example

import com.example.data.model.AmortizationScheme
import com.example.data.model.DealApprovalStatus
import com.example.data.model.SavedDeal
import com.example.data.repository.AuthRepository
import com.example.data.repository.ClientNegotiationRepository
import com.example.data.repository.DealRepository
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
        assertEquals(117, promo.breakEvenRequiredUnits)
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
        assertEquals(0.0, sameDayTerms.tradeCreditApr, 0.0)
        assertEquals(0.0, sameDayTerms.tradeCreditCompoundEarPct, 0.0)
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
}
