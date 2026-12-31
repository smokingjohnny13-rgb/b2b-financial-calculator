package com.example

import com.example.domain.calculator.*
import com.example.domain.model.FinancialFormulaGlossary
import com.example.ui.i18n.AppLanguage
import java.math.RoundingMode
import org.junit.Assert.*
import org.junit.Test

class FinancialBoundaryTest {
    @Test fun exactProfitAtEndOfTermRecoversInvestment() {
        val result = PnlRoiEngine.calculate(1000.06, 1000.01, 0.0, 0.04, dealDurationMonths = 12.0)
        assertTrue(result.isPaybackAchievable)
        assertEquals(12.0, result.paybackMonths, 0.0)
        assertEquals(100.0, result.roiPct, 0.0)
        assertFalse(PnlRoiEngine.calculate(1000.059, 1000.01, 0.0, 0.04).isPaybackAchievable)
        assertTrue(PnlRoiEngine.calculate(1000.061, 1000.01, 0.0, 0.04).isPaybackAchievable)
    }

    @Test fun defaultFixedCostsDoNotAddAUnitFromBinaryRounding() {
        val pnl = PnlRoiEngine.calculate(100.0, 0.0, 8.3, 0.0,
            pricePerUnit = 6.81, variableCostPerUnit = 1.0)
        assertEquals("1", pnl.breakEvenRequiredUnits.toPlainString())
    }

    @Test fun creditRatesHaveSeparateDomains() {
        val overflow = PaymentTermsEngine.analyzeTermsProlongation(1000.0, 0, 1, 12.0, 99.0, 0)
        assertTrue(overflow.isTradeCreditAprDefined)
        assertEquals(3613500.0, overflow.tradeCreditApr)
        assertNull(overflow.tradeCreditCompoundEarPct)
        assertTrue(overflow.isTradeCreditEarOutOfRange)
        for (invalid in listOf(-1.0, 100.0, 150.0, Double.NaN, Double.POSITIVE_INFINITY)) {
            val rates = PaymentTermsEngine.tradeCreditRates(invalid, 30, 10)
            assertFalse(rates.earOutOfRange)
            assertNull(rates.aprPct)
            assertNull(rates.earPct)
        }
        assertNull(PaymentTermsEngine.tradeCreditRates(2.0, 20, -1).aprPct)
        assertNull(PaymentTermsEngine.tradeCreditRates(2.0, 10, 10).earPct)
    }

    @Test fun ordinaryCreditAndLargeButFiniteRatesSurviveRounding() {
        val terms = PaymentTermsEngine.tradeCreditRates(2.0, 30, 10)
        assertEquals(37.24, terms.aprPct)
        assertEquals(44.59, terms.earPct)
        assertEquals(0.0, PaymentTermsEngine.tradeCreditRates(0.0, 30, 10).earPct)
        val large = PaymentTermsEngine.tradeCreditRates(85.4, 1, 0)
        val value = requireNotNull(large.earPct)
        assertTrue(value > 1e306 && value.isFinite())
        assertTrue(PaymentTermsEngine.tradeCreditRates(86.0, 1, 0).earOutOfRange)
    }

    @Test fun bothTipsUseTheSameEconomicsAsTheDiscountCalculator() {
        val item = requireNotNull(FinancialFormulaGlossary.findById("gross_margin"))
        for (language in listOf(AppLanguage.EN, AppLanguage.RU)) {
            val text = item.kamTip(language)
            assertTrue(text.contains("Q × (P − C) / (P × (1 − d) − C)"))
            assertTrue(text.contains("15") && text.contains("50%") && text.contains("20"))
        }
        assertFalse(item.kamTipEn.contains("100% volume increase"))
        val promo = PromoBreakEvenEngine.calculate(100.0, 70.0, 10.0, 10)
        assertEquals(15L, promo.breakEvenRequiredUnits)
        assertEquals(17L, PromoBreakEvenEngine.calculate(100.0, 70.0, 10.0, 11).breakEvenRequiredUnits)
        for (discount in listOf(30.0, 50.0)) {
            assertFalse(PromoBreakEvenEngine.calculate(100.0, 70.0, discount, 10).isFeasible)
        }
    }

    @Test fun signedHalfEvenBoundariesMatchTheOriginalAudit() {
        // Original audit grid. Expected margin in percent = (20000 - cost in cents) / 200.
        for (k in 1..9999 step 2) for (cost in listOf(k, 20000 + k)) {
            val margin = MarginMarkupSolver.fromCostAndPrice(cost / 100.0, 200.0)
            val expected = (20000 - cost).toBigDecimal().divide(200.toBigDecimal(), 2, RoundingMode.HALF_EVEN)
            assertEquals("cost in cents = $cost", expected.toDouble(), margin.marginPct, 0.0)
        }
    }

    @Test fun decisionsDoNotUseRoundedMargins() {
        val displayed = MarginMarkupSolver.fromCostAndPrice(36.17, 200.0)
        assertEquals(81.92, displayed.marginPct, 0.0)
        assertEquals(81.915, displayed.calculationMarginPct, 0.0)
        val near = MarginMarkupSolver.fromCostAndPrice(60.004, 100.0)
        assertEquals(40.0, near.marginPct, 0.0)
        assertTrue(near.calculationMarginPct < 40.0)
        val markup = MarginMarkupSolver.fromCostAndMarkup(100.0, 66.66)
        assertEquals(40.0, markup.marginPct, 0.0)
        assertTrue(markup.calculationMarginPct < 40.0)
    }

    @Test fun zeroCacRequiresNoRecoveryEvenWithNegativeOperatingCashflow() {
        for (opex in listOf(0.0, 1500.0)) {
            val f = RoiForecastEngine.calculate12MonthForecast(10, 0.0, 1000.0, 10.0, 50.0, opex)
            assertEquals(CacPaybackStatus.NO_INVESTMENT, f.paybackStatus)
            assertNull(f.paybackMonth)
            assertNull(f.roi12MonthPct)
            assertFalse(f.monthlyPoints.any { it.isPaybackAchieved })
            assertEquals(2000.0, f.monthlyPoints.first().revenue, 0.0)
        }
        assertNull(LtvCalculator.calculate(100.0, 50.0, 10.0, 0.0).ltvCacRatio)
    }

    @Test fun earlyExactAndUnrecoveredCashflowsStayDistinct() {
        fun forecast(cac: Double) = RoiForecastEngine.calculate12MonthForecast(
            cohortSize = 10, cac = cac, churnRatePct = 0.0, grossMarginPct = 50.0, arpu = 200.0)
        val tiny = forecast(0.01)
        assertEquals(CacPaybackStatus.RECOVERED, tiny.paybackStatus)
        assertEquals(0.0001, requireNotNull(tiny.paybackMonth), 1e-12)
        assertEquals(CacPaybackStatus.IMMEDIATE, tiny.copy(paybackMonth = 0.0).paybackStatus)
        assertEquals(1.0, forecast(100.0).paybackMonth)
        assertEquals(12.0, forecast(1200.0).paybackMonth)
        val late = forecast(1200.01)
        assertEquals(CacPaybackStatus.NOT_RECOVERED, late.paybackStatus)
        assertNull(late.paybackMonth)
        assertEquals(CacPaybackStatus.NO_FORECAST, RoiForecastEngine.calculate12MonthForecast().paybackStatus)
    }
}
