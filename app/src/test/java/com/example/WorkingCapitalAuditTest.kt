package com.example

import com.example.domain.calculator.CashGapEngine
import com.example.domain.calculator.SensitivityFactorType.VOLUME
import com.example.domain.calculator.TornadoSensitivityEngine
import org.junit.Assert.*
import org.junit.Test

class WorkingCapitalAuditTest {
    @Test fun f19LossGrowsWithUnitsAndMagnitudeDeterminesRank() {
        val x = TornadoSensitivityEngine.calculate(1000.0, 1200.0, 100.0, 10.0)
        val q = x.factors.single { it.factorType == VOLUME }
        assertEquals(-300.0, x.baseEbitda, 0.0)
        assertEquals(-320.0, q.upsideEbitda, 0.0)
        assertEquals(-280.0, q.downsideEbitda, 0.0)
        assertEquals(-200.0, q.baselineValue, 0.0)
        assertEquals(20.0, q.ebitdaImpactDollar, 0.0)
        assertEquals(-0.67, q.leverageMultiplier, 0.0)
        assertEquals(3, q.rank)
        assertEquals(5.0, x.priceVsVolumeRatio, 0.0)
    }

    @Test fun f19ContributionSignIsIndependentOfFixedCosts() {
        fun volume(cogs: Double) = TornadoSensitivityEngine.calculate(1000.0, cogs, 300.0, 10.0)
            .factors.single { it.factorType == VOLUME }
        assertEquals(-80.0, volume(800.0).upsideEbitda, 0.0)
        assertEquals(-300.0, volume(1000.0).upsideEbitda, 0.0)
        assertEquals(0.0, volume(1000.0).ebitdaImpactDollar, 0.0)
    }

    @Test fun f20SignedCapitalIsSeparateFromPeakDeficit() {
        val x = CashGapEngine.calculate(1000.0, 600.0, 0.0, 90, 10, 5)
        assertEquals(-112.33, x.netWorkingCapital, 0.0)
        assertEquals(0.0, x.peakCashDeficit, 0.0)
        val partial = CashGapEngine.calculate(1000.0, 600.0, 50.0, 90, 10, 5)
        assertEquals(-38.36, partial.netWorkingCapital, 0.0)
        assertEquals(300.0, partial.peakCashDeficit, 0.0)
        assertEquals(35.62, CashGapEngine.calculate(1000.0, 600.0, 100.0, 90, 10, 5).netWorkingCapital, 0.0)
    }

    @Test fun f21MarkupCoversFeeOnTheNewInvoice() {
        val x = CashGapEngine.calculate(1000.0, customerPayDays = 30, factoringAdvancePct = 80.0,
            factoringFeePct = 5.0)
        assertEquals("5.27", x.factoringRequiredPriceUpliftPct.toString())
    }

    @Test fun f21InvoiceIsMinimalBeforeAnyFeeRounding() {
        val x = CashGapEngine.calculate(1000.0, customerPayDays = 30, factoringAdvancePct = 80.0,
            factoringFeePct = 5.0, cogsTotal = 900.0, inventoryDays = 60, overdraftRatePct = 20.0)
        val invoice = requireNotNull(x.factoringMinimumInvoice)
        assertEquals("1052.64", invoice.toPlainString())
        val retained = "0.95".toBigDecimal()
        assertTrue(invoice * retained >= 1000.toBigDecimal())
        assertTrue((invoice - "0.01".toBigDecimal()) * retained < 1000.toBigDecimal())
        assertTrue(x.factoringBridgeOverdraftCost > 0.0)
        assertEquals("5.00", x.factoringCostSharePct.toString())
    }

    @Test fun f21NoAdvanceAndImpossibleRecoveryAreDistinct() {
        fun quote(advance: Double, fee: Double, rate: Double = 0.0, days: Int = 365) =
            CashGapEngine.calculate(1000.0, customerPayDays = days, factoringAdvancePct = advance,
                factoringFeePct = fee, factoringInterestRatePct = rate)
        for (x in listOf(quote(0.0, 5.0), quote(80.0, 5.0, days = 0))) {
            assertFalse(x.isFactoringApplicable)
            assertNull(x.factoringRequiredPriceUpliftPct)
            assertNull(x.factoringMinimumInvoice)
        }
        for (x in listOf(quote(80.0, 20.0, 100.0), quote(100.0, 101.0))) {
            assertTrue(x.isFactoringApplicable)
            assertNull(x.factoringMinimumInvoice)
            assertNull(x.factoringRequiredPriceUpliftPct)
            assertFalse(x.isFactoringCheaper)
        }
        assertEquals("1000.00", quote(80.0, 0.0).factoringMinimumInvoice.toString())
        assertEquals("10000000.00", quote(100.0, 99.99).factoringMinimumInvoice.toString())
    }

    @Test fun f20RoundNetOnlyAfterSubtractingPayables() {
        val x = CashGapEngine.calculate(1.0, 1.0, 0.0, 2, 1, 1)
        assertEquals(0.0, x.netWorkingCapital, 0.0)
        assertEquals(0.01, x.accountsPayable, 0.0)
    }
}
