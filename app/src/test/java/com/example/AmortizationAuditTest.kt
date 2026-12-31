package com.example

import com.example.data.model.AmortizationScheme.DIFFERENTIATED
import com.example.data.model.PaymentFrequency
import com.example.domain.calculator.AmortizationEngine.calculate
import com.example.domain.calculator.AmortizationEngine.calculateIrr
import org.junit.Assert.*
import org.junit.Test

class AmortizationAuditTest {
    @Test fun roundingIsNotEarlyRepayment() {
        val tiny = calculate(0.04, 0.0, 1, frequency = PaymentFrequency.WEEKLY)
        assertEquals(4, tiny.schedule.size)
        assertFalse(tiny.isAccelerated)
        assertEquals(0, tiny.periodsSaved)
        val ordinary = calculate(1000.0, 0.0, 600)
        val paid = calculate(1000.0, 0.0, 600, customPeriodicPayment = 2000.0)
        assertEquals(599, ordinary.schedule.size)
        assertEquals(1, paid.schedule.size)
        assertEquals(598, paid.periodsSaved)
        assertTrue(paid.isAccelerated)
    }

    @Test fun smallInterestSavingsAreVisibleEvenWithoutShorteningTheTerm() {
        val grace = calculate(1000.0, 12.0, 3, hasGracePeriod = true, graceTenureMonths = 1,
            graceInterestRatePct = 0.0, postGraceInterestRatePct = 12.0, customGracePeriodicPayment = 1.0)
        val floating = calculate(1000.0, 12.0, 3, isFloatingRate = true, floatingBenchmarkRatePct = 12.0,
            floatingSpreadPct = 0.0, customPeriodicPayment = 341.0)
        assertEquals(0.01, grace.interestSaved, 0.0)
        assertEquals(0.03, floating.interestSaved, 0.0)
        for (loan in listOf(grace, floating)) {
            assertEquals(0, loan.periodsSaved)
            assertTrue(loan.isAccelerated)
        }
    }

    @Test fun savedPaymentsAlwaysUseAnUnmodifiedScheduleAsBaseline() {
        for (frequency in PaymentFrequency.entries) for (scheme in com.example.data.model.AmortizationScheme.entries) {
            for (grace in listOf(0, 2, 7)) {
                fun run(prepayment: Double?) = calculate(1.11, 3.75, 7, frequency = frequency,
                    scheme = scheme, hasGracePeriod = grace > 0, graceTenureMonths = grace,
                    graceInterestRatePct = 0.0, postGraceInterestRatePct = 15.75,
                    customPeriodicPayment = prepayment, customGracePeriodicPayment = prepayment)
                val base = run(null)
                for (custom in listOf(0.01, 0.3, 10.0)) {
                    val changed = run(custom)
                    assertEquals((base.schedule.size - changed.schedule.size).coerceAtLeast(0), changed.periodsSaved)
                    assertEquals((base.totalInterest - changed.totalInterest).coerceAtLeast(0.0), changed.interestSaved, 1e-8)
                }
            }
        }
    }

    @Test fun f15TargetBecomesActiveOnlyAfterMinimumFalls() {
        val loan = calculate(12000.0, 12.0, 12, scheme = DIFFERENTIATED, customPeriodicPayment = 1100.0)
        assertEquals(listOf(1120.0, 1110.0) + List(9) { 1100.0 } + 637.78, loan.schedule.map { it.payment })
        assertEquals(767.78, loan.totalInterest, 0.0)
        assertEquals(12.22, loan.interestSaved, 0.0)
        assertEquals(0, loan.periodsSaved)
        assertTrue(loan.isAccelerated)
        assertEquals(1120.0, loan.periodicPayment, 0.0)
        assertEquals(0.0, loan.schedule.last().remainingBalance, 0.0)
    }

    @Test fun f15EqualFirstPaymentAndIneffectiveTarget() {
        fun loan(target: Double?) = calculate(12000.0, 12.0, 12, scheme = DIFFERENTIATED,
            customPeriodicPayment = target)
        assertEquals(1120.0, loan(1120.0).schedule[1].payment, 0.0)
        assertEquals(loan(null).schedule, loan(1000.0).schedule)
        assertFalse(loan(1000.0).isAccelerated)
        assertEquals(780.0, loan(null).totalInterest, 0.0)
    }

    @Test fun f16PayoffCapsTheDisplayedAmount() {
        val loan = calculate(1000.0, 12.0, 12, customPeriodicPayment = 2000.0)
        assertEquals(1010.0, loan.schedule.single().payment, 0.0)
        assertEquals(1010.0, loan.periodicPayment, 0.0)
        assertEquals(1010.0, loan.postGracePeriodicPayment, 0.0)
        assertEquals(2000.0, loan.customPayment)
    }

    @Test fun f16FloatingPaymentIncludesPrepayment() {
        val loan = calculate(12000.0, 12.0, 12, isFloatingRate = true,
            floatingBenchmarkRatePct = 12.0, customPeriodicPayment = 2000.0)
        assertEquals(2000.0, loan.schedule.first().payment, 0.0)
        assertEquals(2000.0, loan.periodicPayment, 0.0)
        assertEquals(2000.0, loan.postGracePeriodicPayment, 0.0)
    }

    @Test fun f16GraceAndRegularPaymentsRemainDistinct() {
        for (freq in listOf(PaymentFrequency.MONTHLY, PaymentFrequency.QUARTERLY)) {
            val loan = calculate(12000.0, 12.0, 12, frequency = freq, hasGracePeriod = true,
                graceTenureMonths = 4, graceInterestRatePct = 3.0, customGracePeriodicPayment = 250.0,
                customPeriodicPayment = 4000.0)
            assertEquals(250.0, loan.periodicPayment, 0.0)
            assertEquals(250.0, loan.gracePeriodicPayment, 0.0)
            // Quarterly minimum exceeds the target after a split-rate interval.
            val expected = if (freq == PaymentFrequency.QUARTERLY) 4155.32 else 4000.0
            assertEquals(expected, loan.postGracePeriodicPayment, 0.0)
            assertEquals(expected, loan.schedule.first { !it.isGracePeriod }.payment, 0.0)
        }
    }

    @Test fun f17SmallRateIsNotZero() {
        val loan = calculate(100000000.0, 0.001, 120)
        assertEquals(833375.35, loan.periodicPayment, 0.0)
        assertEquals(833375.10, loan.lastPeriodicPayment, 0.0)
        assertEquals(5041.75, loan.totalInterest, 0.0)
        assertEquals(833333.33, calculate(100000000.0, 0.0, 120).periodicPayment, 0.0)
    }

    @Test fun f17SmallRateAfterGraceAndAtFloatingReset() {
        val floating = calculate(100000000.0, 0.001, 120, isFloatingRate = true,
            floatingBenchmarkRatePct = 0.001)
        val grace = calculate(100000000.0, 0.001, 121, hasGracePeriod = true, graceTenureMonths = 1)
        assertEquals(833375.35, floating.periodicPayment, 0.0)
        assertEquals(833375.35, grace.postGracePeriodicPayment, 0.0)
        assertEquals(0.0, grace.periodicPayment, 0.0)
    }

    @Test fun f18IrrIsBracketedAboveFiveHundredPercent() {
        assertEquals(600.0 to 600.0, calculateIrr(100.0, listOf(700.0), 1))
        assertEquals(0.0 to 0.0, calculateIrr(100.0, listOf(50.0, 50.0), 12))
        val full = calculate(100.0, 1000.0, 12, frequency = PaymentFrequency.ANNUALLY)
        assertEquals(1000.0, full.trueEffectiveAprPct, 0.0)
        val partial = calculate(100.0, 1000.0, 9, frequency = PaymentFrequency.ANNUALLY)
        assertEquals(1000.0, partial.trueEffectiveAprPct, 0.0)
    }

    @Test fun f18MultiplePaymentsAndHalfCentInPercent() {
        // 350/7 + 2450/49 = 100. Nominal APR and compounded EAR differ.
        assertEquals(1200.0 to 4800.0, calculateIrr(100.0, listOf(350.0, 2450.0), 2))
        assertEquals(12.35 to 12.35, calculateIrr(200.0, listOf(224.69), 1))
        assertEquals(12.34 to 12.34, calculateIrr(200.0, listOf(224.68999), 1))
    }

    @Test fun f18UnsupportedFlowsDoNotMasqueradeAsZero() {
        for (flows in listOf(emptyList(), listOf(99.0), listOf(-1.0, 105.0), listOf(Double.NaN))) {
            assertThrows(IllegalArgumentException::class.java) { calculateIrr(100.0, flows, 12) }
        }
        assertThrows(IllegalArgumentException::class.java) { calculateIrr(100.0, listOf(105.0), 0) }
    }

    @Test fun f15SmallFloatingRateSurvivesRepeatedResetsInBothSchedules() {
        fun loan(target: Double?) = calculate(12000.0, 0.001, 120, scheme = DIFFERENTIATED,
            isFloatingRate = true, floatingBenchmarkRatePct = 0.001, floatingRateTrendAnnualPct = 1.0,
            floatingResetIntervalMonths = 3, customPeriodicPayment = target)
        // Period 61: balance 6000 at 5.001% gives exactly 25.005 of interest.
        val regular = loan(null)
        assertEquals(125.01, regular.schedule[60].payment, 0.0)
        assertEquals(1950.62, regular.totalInterest, 0.0)
        assertEquals(1938.47, loan(1100.0).interestSaved, 0.0)
    }
}
