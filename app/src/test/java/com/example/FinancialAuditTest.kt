package com.example

import com.example.data.model.*
import com.example.data.repository.*
import com.example.domain.calculator.*
import com.example.ui.viewmodel.*
import kotlinx.coroutines.*
import kotlinx.coroutines.test.*
import org.junit.*
import org.junit.Assert.*

@OptIn(ExperimentalCoroutinesApi::class)
class FinancialAuditTest {
    @Before fun start() = Dispatchers.setMain(UnconfinedTestDispatcher())
    @After fun finish() = Dispatchers.resetMain()

    private fun model() = BigDealViewModel(dealRepository = DealRepository(),
        authRepository = AuthRepository(), clientRepository = ClientNegotiationRepository())

    private fun money(expected: Double, actual: Double) = assertEquals(expected, actual, 0.000001)

    @Test fun f01LargeAmountsAndF05Loss() {
        with(CommercialAnalystEngine) {
            money(30000000.0, calculateBlendedBasket(listOf(BasketSkuItem("a", "A", 30000.0, 1000.0, 500.0))).totalRevenue)
            money(30000000.0, calculateTradeOff(100000000.0, 30.0, 30, 12.0).discountCostAmount)
            money(28500000.0, simulateRebateTiers(30000000.0, 30.0, listOf(RebateTier(1, 100.0, 5.0))).netRevenueAfterRebate)
        }
        for (x in listOf(21474836.46, 21474836.47, 21474836.48, 30000000.0)) {
            money(x, KamNegotiationEngine.calculateRetailSlaPenalty(x, 100.0, 10.0, 0.0, 20.0).deliveredAmount)
        }
        val sla = KamNegotiationEngine.calculateRetailSlaPenalty(10000.0, 80.0, 10.0, 1000.0, 10.0)
        money(-400.0, sla.pocketNetProfit)
        money(-5.0, sla.pocketMarginPct)
        money(-30000000.0, KamNegotiationEngine.calculateRetailSlaPenalty(100.0, 0.0, 0.0, 30000000.0, 10.0).pocketNetProfit)
    }

    @Test fun f02RepriceFromNominalAndRestore() = with(model()) {
        dealApprovalSellingPrice.value = "100"
        dealApprovalCostPrice.value = "70"
        dealApprovalVolumeUnits.value = "1000"
        dealApprovalFinancingRate.value = "36.5"
        dealApprovalPaymentDays.value = "100"
        recalculateDealScoring()
        importTermsFromDeal()
        applyEffectiveNetToDeal()
        money(20909.09, dealScoringResult.value.profitAfterCostOfCapital)
        dealApprovalPaymentDays.value = "200"
        recalculateDealScoring()
        money(13333.33, dealScoringResult.value.profitAfterCostOfCapital)
        money(83333.33, pnlRevenue.value.toDouble())
        importTermsFromDeal()
        applyEffectiveNetToDeal()
        money(13333.33, dealScoringResult.value.profitAfterCostOfCapital)
        val snapshot = kamVault.attachDealTermsSnapshot(SavedDeal())
        loadDeal(snapshot)
        money(13333.33, dealScoringResult.value.profitAfterCostOfCapital)
        dealApprovalFinancingRate.value = "18.25"
        dealApprovalVolumeUnits.value = "500"
        dealApprovalDiscountPct.value = "10"
        dealApprovalBonusPct.value = "5"
        dealApprovalLogisticsCost.value = "3"
        recalculateDealScoring()
        money(2500.0, dealScoringResult.value.profitAfterCostOfCapital)
        dealApprovalSellingPrice.value = "99.99"
        recalculateDealScoring()
        assertFalse(dealScoringResult.value.isNpvAdjusted)
    }

    @Test fun f03FinancingForAllUnitsAndF10ExactPrice() {
        fun defer(days: Double) = GiveGetEngine.calculate(100.0, 70.0, 1000, waccRatePct = 36.5, concessionValue = days)
        val q = defer(100.0).newTargetVolumeUnits
        assertEquals(1500L, q)
        assertTrue(q * 20 >= 30000 && (q - 1) * 20 < 30000)
        assertFalse(defer(365.0).volumeFeasible)
        val offer = GiveGetEngine.calculate(100.0, 70.0, 1000,
            concessionType = GiveConcessionType.PRICE_DISCOUNT, concessionValue = 10.0)
        assertEquals("111.12", offer.minimumListPrice?.toPlainString())
        money(11.12, offer.requiredPriceCompensationPct)
    }

    @Test fun f04ExistingLogisticsCrossesController() = with(model()) {
        dealApprovalVolumeUnits.value = "1000"
        kamBaseShelfPrice.value = "100"
        kamBaseCogs.value = "86"
        selectKamScenario(KamScenarioType.TARGET)
        setGiveConcessionType(GiveConcessionType.LISTING_FEE)
        setGiveConcessionValue("1000")
        money(1.25, giveGetResult.value.unitContributionMargin)
        assertEquals(1800L, giveGetResult.value.newTargetVolumeUnits)
    }

    @Test fun f06WaterfallTransfersLoss() = with(model()) {
        waterfallRsp.value = "100"
        listOf(waterfallVat, waterfallRetailerMargin, waterfallFrontDiscount, waterfallBackBonus).forEach { it.value = "0" }
        waterfallLogistics.value = "120"
        waterfallCogs.value = "40"
        dealApprovalVolumeUnits.value = "1000"
        updateWaterfallCalculations()
        money(-60.0, waterfallResult.value.supplierGrossProfit)
        applyWaterfallToPnl()
        money(-60000.0, pnlRevenue.value.toDouble() - pnlCogs.value.toDouble())
    }

    @Test fun f07LongVolumeAndOverflow() {
        assertEquals(3003000000L, PromoBreakEvenEngine.calculate(100.0, 89.99, 10.0, 3000000).breakEvenRequiredUnits)
        fun target(cost: Double) = GiveGetEngine.calculate(100.0, cost, 3000000,
            concessionType = GiveConcessionType.PRICE_DISCOUNT, concessionValue = 10.0)
        assertEquals(3003000000L, target(89.99).newTargetVolumeUnits)
        assertTrue(target(89.99999999999999).volumeOutOfRange)
        assertTrue(PromoBreakEvenEngine.calculate(100.0, 89.99999999999999, 10.0, 3000000).volumeOutOfRange)
        assertFalse(PromoBreakEvenEngine.calculate(100.0, 0.0, 100.0, 1).isFeasible)
    }

    @Test fun f08StubAndF09GraceBoundary() {
        val am = AmortizationEngine
        val half = am.calculate(100000.0, 12.0, 6, frequency = PaymentFrequency.ANNUALLY)
        money(6000.0, half.totalInterest)
        money(12.0, half.trueEffectiveAprPct)
        money(6000.0, am.calculate(100000.0, 12.0, 12, frequency = PaymentFrequency.ANNUALLY,
            hasGracePeriod = true, graceTenureMonths = 6).totalInterest)
        val all = am.calculate(12000.0, 12.0, 12, hasGracePeriod = true, graceTenureMonths = 12)
        money(0.0, all.totalInterest)
        assertEquals(12, all.gracePeriodsCount)
        money(12000.0, all.schedule.last().principal)
        val split = am.calculate(1000.0, 12.0, 5, frequency = PaymentFrequency.QUARTERLY,
            hasGracePeriod = true, graceTenureMonths = 1, scheme = AmortizationScheme.DIFFERENTIATED)
        assertEquals(listOf(20.0, 10.0), split.schedule.map { it.interest })
        for (f in PaymentFrequency.values()) {
            val a = am.calculate(12000.0, 12.0, 1, frequency = f, hasGracePeriod = true,
                graceTenureMonths = 1, graceInterestRatePct = 12.0)
            money(12000.0, a.schedule.last().principal)
            assertEquals(120.0, a.totalInterest, 0.005 * a.schedule.size)
        }
    }

    @Test fun f11ProfilesAndF12CashVersusInventory() = with(model()) {
        fun select(code: String) {
            fobPriceInput.value = "100000"
            applyCountryTradeProfile(LandedCostCalculator.COUNTRY_PROFILES.single { it.code == code })
        }
        select("US")
        money(0.0, landedCostResult.value.importVatAmount)
        select("PL")
        money(26438.50, landedCostResult.value.importVatAmount)
        select("DE")
        money(21840.50, landedCostResult.value.importVatAmount)
        for ((share, expected) in listOf("0" to 138790.50, "50" to 127870.25, "100" to 116950.0)) {
            recoverableVatPct.value = share
            updateLandedCostCalculations()
            money(138790.50, landedCostResult.value.landedCost)
            money(expected, landedCostResult.value.inventoryCost)
            transferLandedCostToMarginSolver()
            money(expected, marginCostInput.value.toDouble())
        }
        transferLandedCostToDeal()
        money(116950.0, dealApprovalCostPrice.value.toDouble())
        setLandedReverseMode(true)
        updateLandedCostCalculations()
        money(116950.0, landedCostResult.value.inventoryCost)
    }

    @Test fun f13RejectInsteadOfClamping() = runBlocking {
        val repo = DealRepository()
        val limit = SavedDeal(hasFinancingSnapshot = true, tenureMonths = 600, interestRatePct = 1000.0,
            hasDealTermsSnapshot = true, dealPaymentTermsDays = 3650, dealFinancingAnnualRatePct = 1000.0)
        repo.saveDeal(limit).getOrThrow()
        val saved = repo.deals.value.first()
        assertEquals(600, saved.tenureMonths)
        money(1000.0, saved.interestRatePct)
        assertEquals(3650, saved.dealPaymentTermsDays)
        for (bad in listOf(limit.copy(tenureMonths = 601), limit.copy(interestRatePct = 1001.0),
                limit.copy(dealFinancingAnnualRatePct = 1001.0), limit.copy(dealPaymentTermsDays = 3651))) {
            assertTrue(repo.saveDeal(bad).exceptionOrNull() is IllegalArgumentException)
            assertEquals(saved, repo.deals.value.first())
        }
    }

    @Test fun f13FormAndReopenedLoanUseSameLimits() = with(model()) {
        principalAmount.value = "12000"
        annualInterestRate.value = "1000"
        tenureMonths.value = "600"
        dealApprovalSellingPrice.value = "100"
        dealApprovalVolumeUnits.value = "10"
        dealApprovalPaymentDays.value = "3650"
        dealApprovalFinancingRate.value = "1000"
        updateFinancing()
        assertNull(amortization.value.inputError)
        val snap = kamVault.attachDealTermsSnapshot(kamVault.attachFinancingSnapshot(SavedDeal()))
        loadDeal(snap)
        assertEquals("600", tenureMonths.value)
        assertEquals("1000", annualInterestRate.value)
        assertEquals("3650", dealApprovalPaymentDays.value)
        assertEquals("1000", dealApprovalFinancingRate.value)
        dealApprovalPaymentDays.value = "3651"
        recalculateDealScoring()
        assertTrue(kamVault.invalidDealInput.value)
        val before = savedDeals.value
        saveCurrentDeal()
        assertEquals(before, savedDeals.value)
    }

    @Test fun f14InvalidInputsAndLimits() {
        for (bad in listOf(1e17, Double.POSITIVE_INFINITY, Double.NaN, -1.0))
            assertEquals("amount", AmortizationEngine.calculate(bad, 10.0, 12).inputError)
        assertNull(AmortizationEngine.calculate(1e12, 12.0, 600).inputError)
        assertEquals("term", AmortizationEngine.calculate(1000.0, 12.0, 601).inputError)
        assertEquals("rate", AmortizationEngine.calculate(1000.0, 1001.0, 12).inputError)
        with(model()) {
            principalAmount.value = "100000000000000000"
            tenureMonths.value = "12"
            updateFinancing()
            assertEquals("amount", amortization.value.inputError)
        }
    }
}
