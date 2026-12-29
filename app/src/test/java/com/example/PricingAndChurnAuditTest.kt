package com.example

import com.example.data.model.AmortizationScheme
import com.example.domain.calculator.AmortizationEngine
import com.example.domain.calculator.LtvCalculator
import com.example.domain.calculator.MarginMarkupSolver
import com.example.domain.calculator.RoiForecastEngine
import com.example.ui.viewmodel.DealSessionState
import com.example.ui.viewmodel.PricingMarginController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.*
import org.junit.Test

class PricingAndChurnAuditTest {
    @Test fun missingZeroAndPositiveChurnAreDistinct() {
        fun metrics(churn: Double?) = LtvCalculator.calculate(100.0, 50.0, churn, 100.0)
        assertNull(metrics(null).churnRatePct)
        assertNull(metrics(null).ltv)
        val zero = metrics(0.0)
        assertEquals(0.0, zero.churnRatePct)
        assertNull(zero.ltv)
        assertNull(zero.avgCustomerLifetimeMonths)
        assertNull(zero.ltvCacRatio)
        assertEquals("Neutral", LtvCalculator.getLtvCacHealthLabel(zero.ltvCacRatio).second)
        assertEquals(2.0, zero.monthsToRecoverCac, 0.0)
        assertEquals(50.0, metrics(100.0).ltv)
        assertEquals(1000.0, metrics(5.0).ltv)
        assertEquals(0.0, LtvCalculator.calculate(0.0, 50.0, 5.0, 100.0).ltv)
    }

    @Test fun invalidChurnCannotProduceNegativeCohorts() {
        for (rate in listOf(-0.01, 100.01, 110.0, Double.NaN, Double.POSITIVE_INFINITY)) {
            val invalid = LtvCalculator.calculate(100.0, 50.0, rate, 100.0)
            assertNull(invalid.ltv)
            assertNull(invalid.churnRatePct)
            assertThrows(IllegalArgumentException::class.java) {
                RoiForecastEngine.calculate12MonthForecast(10, 100.0, 100.0, rate, 50.0)
            }
        }
        val full = RoiForecastEngine.calculate12MonthForecast(10, 100.0, 50.0, 100.0, 50.0)
        assertEquals(10.0, full.monthlyPoints.first().activeCustomers, 0.0)
        assertTrue(full.monthlyPoints.drop(1).all { it.activeCustomers == 0.0 })
        assertEquals(1000.0, full.total12MonthRevenue, 0.0)
    }

    @Test fun zeroChurnForecastUsesMonthlyRevenueAndIgnoresStaleLtv() {
        fun forecast(arpu: Double?) = RoiForecastEngine.calculate12MonthForecast(
            10, 100.0, 999.0, 0.0, 50.0, 50.0, arpu
        )
        for (bad in listOf(null, -0.01, Double.NaN, Double.POSITIVE_INFINITY)) {
            assertThrows(IllegalArgumentException::class.java) { forecast(bad) }
        }
        val result = forecast(100.0)
        assertNull(result.ltv)
        assertEquals(12, result.monthlyPoints.size)
        assertTrue(result.monthlyPoints.all { it.activeCustomers == 10.0 })
        assertEquals(12000.0, result.total12MonthRevenue, 0.0)
        assertEquals(6000.0, result.total12MonthGrossProfit, 0.0)
        assertEquals(4400.0, result.total12MonthNetProfit, 0.0)
        assertEquals(0.0, forecast(0.0).total12MonthRevenue, 0.0)
    }

    @Test fun targetIsNeverClampedOrRoundedBeforePricing() {
        val high = MarginMarkupSolver.fromCostAndMargin(100.0, 99.99)
        assertEquals(99.99, high.marginPct, 0.0)
        assertEquals(1_000_000.0, high.sellingPrice, 0.0)
        assertEquals(999_900.0, high.markupPct, 0.0)
        assertEquals(high, MarginMarkupSolver.fromCostAndMarkup(100.0, 999_900.0))
        assertEquals(10_000_000.0, MarginMarkupSolver.fromCostAndMargin(100.0, 99.999).sellingPrice, 0.0)
        assertEquals(10.0, MarginMarkupSolver.fromCostAndMargin(100.0, -900.0).sellingPrice, 0.0)
        assertEquals(1200.0, MarginMarkupSolver.fromCostAndMarkup(100.0, 1100.0).sellingPrice, 0.0)
    }

    @Test fun undefinedRatiosHaveNoNumericSentinel() {
        for (value in listOf(100.0, 101.0, Double.NaN, Double.POSITIVE_INFINITY)) {
            assertThrows(IllegalArgumentException::class.java) { MarginMarkupSolver.marginToMarkup(value) }
            assertThrows(IllegalArgumentException::class.java) { MarginMarkupSolver.markupToMargin(-value) }
            assertThrows(IllegalArgumentException::class.java) { MarginMarkupSolver.fromCostAndMargin(100.0, value) }
            assertThrows(IllegalArgumentException::class.java) { MarginMarkupSolver.fromCostAndMarkup(100.0, -value) }
        }
    }

    @Test fun dealUsesTheSelectedTargetAndRetainsLastValidPrice() {
        val pricing = PricingMarginController(DealSessionState(CoroutineScope(Dispatchers.Unconfined)))
        pricing.onMarginCostOrPriceChanged(newCost = "100")
        pricing.applyMarginPercentPreset(99.99)
        assertEquals("1000000", pricing.marginPriceInput.value)
        pricing.applyMarginPercentPreset(100.0)
        assertEquals("1000000", pricing.marginPriceInput.value)
        pricing.applyMarkupPercentPreset(1234.56)
        assertEquals("1334.56", pricing.marginPriceInput.value)
        pricing.applyMarkupPercentPreset(-100.0)
        assertEquals("1334.56", pricing.marginPriceInput.value)
    }

    @Test fun annuityTiesAndAdjacentPrincipalAmountsMatchExactDiscountFactors() {
        // Sum the individual present values of unit payments as a rational number.
        // For an even reduced denominator, half that denominator in cents gives an exact tie.
        val base = 1200.toBigInteger()
        var checked = 0
        for (months in 2..6) for (annual in 1..100) {
            val growth = (1200 + annual).toBigInteger()
            val numerator = growth.pow(months)
            val denominator = (1..months).sumOf { base.pow(it) * growth.pow(months - it) }
            val reduced = denominator / denominator.gcd(numerator)
            if (reduced.testBit(0) || reduced > 200_000_000.toBigInteger()) continue
            for (offset in -1..1) {
                val cents = reduced.shiftRight(1) + offset.toBigInteger()
                val expected = (cents * numerator + denominator.shiftRight(1)) / denominator
                val loan = AmortizationEngine.calculate(cents.toDouble() / 100, annual.toDouble(), months)
                assertEquals("cents=$cents annual=$annual months=$months",
                    expected.toDouble() / 100, loan.schedule.first().payment, 0.0)
                checked++
            }
        }
        assertEquals(498, checked)
    }

    @Test fun halfCentInterestOnRemainingPrincipalRoundsUp() {
        val rows = AmortizationEngine.calculate(12.0, 17.5, 120, scheme = AmortizationScheme.DIFFERENTIATED).schedule
        assertEquals(2.40, rows[95].remainingBalance, 0.0)
        assertEquals(0.04, rows[96].interest, 0.0)
    }

    @Test fun halfCentAnnuitiesIncludeNonTerminatingMonthlyRates() {
        // At 4% the monthly rate is 1/300 and the unrounded payment is exactly 453.005.
        for ((principal, annual, payment) in listOf(
            Triple(100.50, 12.0, 51.01), Triple(901.49, 4.0, 453.00),
            Triple(901.50, 4.0, 453.01), Triple(901.51, 4.0, 453.01)
        )) {
            val loan = AmortizationEngine.calculate(principal, annual, 2)
            assertEquals(payment, loan.periodicPayment, 0.0)
            assertEquals(payment, loan.schedule.first().payment, 0.0)
            assertEquals(0.0, loan.schedule.last().remainingBalance, 0.0)
        }
    }
}
