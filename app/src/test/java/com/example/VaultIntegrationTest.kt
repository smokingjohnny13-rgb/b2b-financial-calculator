package com.example

import com.example.data.model.*
import com.example.data.repository.*
import com.example.domain.calculator.*
import com.example.service.CsvExportService
import com.example.service.PdfExportService
import com.example.ui.i18n.AppLanguage
import com.example.ui.viewmodel.*
import kotlinx.coroutines.*
import kotlinx.coroutines.test.*
import org.junit.*
import org.junit.Assert.*

@OptIn(ExperimentalCoroutinesApi::class)
class VaultIntegrationTest {
    @Before fun start() = Dispatchers.setMain(UnconfinedTestDispatcher())
    @After fun finish() = Dispatchers.resetMain()
    private fun model() = BigDealViewModel(DealRepository(), AuthRepository(), ClientNegotiationRepository())

    private fun BigDealViewModel.input(alpha: Boolean) {
        dealTitle.value = if (alpha) "Alpha" else "Bravo"
        clientName.value = if (alpha) "Клиент А, Минск" else "Клиент Б"
        dealApprovalSellingPrice.value = "100"
        dealApprovalCostPrice.value = "70"
        dealApprovalVolumeUnits.value = "10"
        dealApprovalLogisticsCost.value = "2"
        arpu.value = if (alpha) "100" else "777"
        grossMarginPct.value = if (alpha) "50" else "80"
        churnRatePct.value = if (alpha) "5" else "8"
        cac.value = if (alpha) "100" else "333"
        cashGapRevenue.value = if (alpha) "1000" else "98765"
        cashGapCogs.value = if (alpha) "700" else "54321"
        cashGapCustomerDays.value = if (alpha) "10" else "60"
        cashGapSupplierDays.value = "90"
        cashGapInventoryDays.value = "5"
        onMarginCostOrPriceChanged("70", if (alpha) "100" else "500")
        recalculateAll()
    }

    @Test fun switchBothWaysAndReopenInFreshModel() = with(model()) {
        setRememberDraftEnabled(false)
        input(true)
        saveCurrentDeal()
        val a = savedDeals.value.first()
        assertFalse(a.moduleInputs.contains("session."))
        assertFalse(a.moduleInputs.contains("Клиент"))
        input(false)
        approveDeal()
        val b = savedDeals.value.first { it.title == "Bravo" }
        assertEquals(7770.0, b.ltv, 0.0)
        appLanguage.value = AppLanguage.EN
        selectedClientId.value = "other"
        loadDeal(a)
        assertNull(selectedClientId.value)
        assertEquals(AppLanguage.EN, appLanguage.value)
        assertFalse(isRememberDraftEnabled.value)
        assertEquals(1000.0, ltvMetrics.value.ltv!!, 0.0)
        assertEquals(100.0, ltvMetrics.value.cac, 0.0)
        assertEquals(-135.62, cashGapResult.value.netWorkingCapital, 0.0)
        assertEquals("100", marginPriceInput.value)
        assertEquals("", planFactPlanPrice.value)
        assertEquals("", pnlRevenue.value)
        assertEquals("", pnlCogs.value)
        saveCurrentDeal()
        val again = savedDeals.value.first { it.id != a.id && it.title == a.title }
        assertEquals(a.ltv, again.ltv, 0.0)
        assertEquals(a.markupPct, again.markupPct, 0.0)
        val csv = CsvExportService.buildActiveDealCsv(again, dealScoringResult.value,
            cashGapResult.value, pnlModel.value, amortization.value.schedule)
        assertTrue(csv.contains("Contract Revenue,1000.0,USD"))
        assertFalse(csv.contains("98765"))
        loadDeal(b)
        assertEquals(7770.0, ltvMetrics.value.ltv!!, 0.0)
        assertEquals("98765", cashGapRevenue.value)
        assertEquals(DealApprovalStatus.APPROVED, dealApprovalStatus.value)
        with(model()) {
            loadDeal(decodeDeal(encodeDeal(a), "local_user", a.id))
            assertEquals(1000.0, ltvMetrics.value.ltv!!, 0.0)
            assertEquals("700", cashGapCogs.value)
        }
        for (old in listOf("", "v9", "v1\nltv.arpu=1")) {
            input(false)
            loadDeal(a.copy(moduleInputs = old))
            assertNull(ltvMetrics.value.ltv)
            assertEquals(0.0, cashGapResult.value.dealRevenue, 0.0)
            assertEquals("100", dealApprovalSellingPrice.value)
        }
    }

    @Test fun sameCurrencyAndZeroWeights() {
        val a = SavedDeal(currencyCode = "USD", dealValue = 100.0, marginPct = 10.0)
        val b = SavedDeal(currencyCode = "USD", dealValue = 900.0, marginPct = 50.0)
        val summary = summarizeVault(listOf(a, b)).single()
        assertEquals("30.0", summary.averageMargin.toPlainString())
        assertEquals("46.0", summary.weightedMargin.toString())
        assertNull(summarizeVault(listOf(a.copy(dealValue = 0.0))).single().weightedMargin)
        assertEquals(2, summarizeVault(listOf(a, b.copy(currencyCode = "JPY"))).size)
    }

    @Test fun signedNetAndExtremeMarkupSurviveSaving() = with(model()) {
        waterfallRsp.value = "100"
        waterfallCogs.value = "70"
        for (cost in listOf(120, 100, 80)) {
            waterfallLogistics.value = cost.toString()
            updateWaterfallCalculations()
            applyWaterfallToMarginSolver()
            assertEquals(100.0 - cost, marginState.value.sellingPrice, 0.0)
            assertEquals(30.0 - cost, marginState.value.grossProfit, 0.0)
            saveCurrentDeal()
            val deal = savedDeals.value.first()
            loadDeal(deal)
            assertEquals(100.0 - cost, marginState.value.sellingPrice, 0.0)
        }
        with(model()) {
            onMarginCostOrPriceChanged("100", "110")
            applyMarginPercentPreset(99.99)
            saveCurrentDeal()
            val saved = savedDeals.value.single()
            assertEquals(999900.0, saved.markupPct, 0.0)
            loadDeal(saved)
            assertEquals(1000000.0, marginState.value.sellingPrice, 0.0)
            assertNull(loadedLegacyDealSummary.value)
        }
    }

    @Test fun registryUsesBothActualLoanStages() = with(model()) {
        principalAmount.value = "1000"
        tenureMonths.value = "6"
        toggleGracePeriod(true)
        graceTenureMonths.value = "2"
        applyPolicyRate(LoanRateField.GRACE, 12.0)
        applyPolicyRate(LoanRateField.POST_GRACE, 24.0)
        setCustomMonthlyPayment("300")
        setCustomGraceMonthlyPayment("100")
        saveCurrentDeal()
        val a = savedDeals.value.single()
        fun row(d: SavedDeal) = CsvExportService.buildVaultRegistryCsv(listOf(d)).trim().lines().last()
        assertTrue(row(a).endsWith(",2,12.0,100.00,24.0,300.00"))
        assertTrue(row(a.copy(financingCustomGracePayment = 0.0)).endsWith(",2,12.0,10.00,24.0,300.00"))
        assertTrue(row(a.copy(financingHasPostGraceRate = true, financingPostGraceInterestRatePct = 0.0))
            .endsWith(",0.0,300.00"))
    }

    @Test fun noInvestmentAndUnboundedLtvAreNotZeros() = with(model()) {
        arpu.value = "100"
        grossMarginPct.value = "50"
        churnRatePct.value = "0"
        updateLtvCalculations()
        applyRoiPnlForecast(RoiForecastEngine.calculate12MonthForecast(10, 0.0, 1000.0, 10.0, 50.0, 0.0))
        saveCurrentDeal()
        val a = savedDeals.value.single()
        val pnl = pnlModel.value
        assertFalse(pnl.isPaybackAchievable)
        assertEquals("No investment", PdfExportService.formatPaybackSummary(pnl))
        val csv = CsvExportService.buildActiveDealCsv(a, null, null, pnl, emptyList())
        assertTrue(csv.contains("Net ROI %,No investment"))
        assertTrue(csv.contains("Capital Payback Horizon,No investment"))
        assertTrue(CsvExportService.buildVaultRegistryCsv(listOf(a)).contains(",No investment,No investment,N/A,N/A,"))
    }
}
