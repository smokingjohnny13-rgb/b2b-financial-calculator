package com.example

import com.example.data.model.ClientNegotiationProfile
import com.example.data.model.SavedDeal
import com.example.domain.calculator.*
import com.example.ui.viewmodel.NegotiationInputs
import com.example.ui.viewmodel.ScenarioField.*
import org.junit.Assert.*
import org.junit.Test
import java.math.BigDecimal
import java.time.LocalDate
import java.util.Properties

class ConcessionEngineTest {
    private fun n(value: String) = value.toBigDecimal()
    private fun checkAmount(expected: String, actual: BigDecimal?) {
        assertNotNull(actual)
        assertEquals("Expected $expected, found $actual", 0, n(expected).compareTo(actual!!))
    }

    private val deal = VolumeOffer(n("100"), n("70"), 1000, 1300, n("5"))
    private val start = LocalDate.of(2028, 1, 1)

    @Test fun exactTwoThirdsAndAdjacentProbabilities() {
        checkAmount("30000", deal.baseline)
        checkAmount("25000", deal.missed)
        checkAmount("32500", deal.fulfilled)
        val point = deal.threshold as BreakEven.Crossing
        assertEquals(2.toBigInteger() to 3.toBigInteger(), point.fraction())
        val (num, den) = point.fraction()
        // Evaluate the rational boundary without converting 2/3 to a rounded percentage.
        checkAmount("30000", (deal.missed * den.toBigDecimal() +
            (deal.fulfilled - deal.missed) * num.toBigDecimal()).divide(den.toBigDecimal()))
        checkAmount("29500", deal.expected(n("60")))
        checkAmount("30250", deal.expected(n("70")))
        assertTrue(point.compareProbability(n("66.66666666")) < 0)
        assertTrue(point.compareProbability(n("66.66666667")) > 0)
        assertTrue(deal.expected(n("66.66666666")) < deal.baseline)
        assertTrue(deal.expected(n("66.66666667")) > deal.baseline)
    }

    @Test fun partialVolumeIsNotASecondFullOrder() {
        val offer = deal.copy(promisedUnits = 1200)
        checkAmount("30000", offer.fulfilled)
        checkAmount("27500", offer.profit(1100))
        checkAmount("25000", offer.missed)
        checkAmount("28500", offer.expected(n("60"), PartialOrder(1100, n("20"))))
        checkAmount("27500", offer.expected(n("0"), PartialOrder(1100, n("100"))))
        assertEquals(BreakEven.FullOnly, offer.threshold)
    }

    @Test fun equalPayoffsUnreachableAndNegativeMargins() {
        assertEquals(BreakEven.Constant(-1), deal.copy(promisedUnits = 1000).threshold)
        assertEquals(BreakEven.Constant(-1), deal.copy(cost = n("95")).threshold)
        assertEquals(BreakEven.Constant(0), deal.copy(discountPct = n("0"), cost = n("100")).threshold)
        assertEquals(BreakEven.NoGain(false), deal.copy(promisedUnits = 1199).threshold)
        assertEquals(BreakEven.NoGain(false), deal.copy(cost = n("98")).threshold)
        assertEquals(BreakEven.NoGain(true), deal.copy(discountPct = n("0"), cost = n("110")).threshold)
        val zero = deal.copy(discountPct = n("0")).threshold as BreakEven.Crossing
        assertEquals(0, zero.compareProbability(n("0")))
    }

    @Test fun rejectsAmbiguousOrImpossibleTerms() {
        listOf<() -> Any>(
            { deal.copy(discountPct = n("101")) }, { deal.copy(baseUnits = 0) },
            { deal.copy(promisedUnits = 900) }, { deal.expected(n("-1")) },
            { deal.expected(n("60"), PartialOrder(1100, n("40.01"))) },
            { deal.expected(n("50"), PartialOrder(1300, n("10"))) },
            { rebate(payout = start.minusDays(1)) }, { rebate(rate = "-1") }
        ).forEach { invalid ->
            assertTrue(runCatching { invalid() }.exceptionOrNull() is IllegalArgumentException)
        }
    }

    private fun rebate(
        rate: String = "12", payout: LocalDate = start.plusMonths(6), pct: String = "5"
    ) = RebateComparison.calculate(n("100000"), n("5"), n(pct), n(rate), start, payout)

    @Test fun halfYearCountsActualDaysAndDiscountsOnlyTheRebate() {
        val result = rebate()
        assertEquals(182L, result.days)
        checkAmount("5000", result.nominal)
        checkAmount("5000", result.immediateDiscount)
        assertTrue(result.advantageSign > 0)
        val expected = n("182500000").divide(n("38684"), java.math.MathContext.DECIMAL128)
        checkAmount(expected.toPlainString(), result.presentValue)
        checkAmount("5000", result.savings + result.presentValue)
        assertTrue(rebate(pct = "7").advantageSign < 0)
    }

    @Test fun zeroTimeOrZeroRateAndExactTie() {
        for (result in listOf(rebate("0"), rebate(payout = start),
            rebate("20", start.plusDays(365), "6"))) {
            assertEquals(0, result.advantageSign)
            checkAmount("5000", result.presentValue)
            checkAmount("0", result.savings)
        }
    }

    private val order = SavedDeal(id = "a", title = "A", clientName = "North", currencyCode = "USD",
        hasPlanFactData = true, planFactPlanVolume = 1000, planFactActualVolume = 800,
        planFactPlanDays = 30, planFactActualDays = 40, planFactActualFields = 10)

    @Test fun historyCountsRecordedZeroOnceAndRejectsOtherClientsAndCurrencies() {
        val profile = ClientNegotiationProfile(name = "North", industry = "Retail", pastDeals = listOf(order))
        val data = listOf(order, order.copy(id = "b", planFactActualVolume = 0, planFactActualDays = 0),
            order.copy(id = "c", planFactActualVolume = 0, planFactActualFields = 0),
            order.copy(id = "d", currencyCode = "EUR"), order.copy(id = "e", clientName = "South"),
            order.copy(id = "f", hasPlanFactData = false))
        val rows = ExecutionRecord.forClient(" north ", "USD", listOf(profile), data)
        assertEquals(listOf(800, 0), rows.map { it.actual })
        assertEquals(listOf(10, 0), rows.map { it.lateDays })
        assertTrue(ExecutionRecord.forClient("", "USD", listOf(profile), data).isEmpty())
        assertTrue(ExecutionRecord.forClient("North", "USD", listOf(profile, profile.copy(id = "other")), data).isEmpty())
    }

    @Test fun replayPreservesCorrelationBetweenOrderSizeAndDelay() {
        val rows = listOf(ExecutionRecord("A", 1000, 800, 30, 40), ExecutionRecord("B", 1000, 1200, 30, 23))
        val estimate = deal.replay(rows, n("36.5"))!!
        checkAmount("32500", estimate.gross)
        checkAmount("5", estimate.meanLateDays)
        checkAmount("494", estimate.delayCost)
        assertNull(deal.replay(emptyList(), n("10")))
    }

    @Test fun missingTermsAreNotInstantPayment() {
        val legacy = order.copy(planFactActualFields = 0, planFactActualDays = 0)
        val rows = ExecutionRecord.forClient("North", "USD", emptyList(), listOf(legacy))
        assertEquals(800, rows.single().actual)
        assertNull(rows.single().lateDays)
        assertNull(deal.replay(rows, n("12"))!!.delayCost)
        assertNull(ExecutionRecord.fromDraft("A", "100", "", "30", "0"))
        assertEquals(0, ExecutionRecord.fromDraft("A", "100", "0", "30", "0")!!.lateDays)
        assertNull(ExecutionRecord.fromDraft("A", "100", "10", "", "20")!!.lateDays)
    }

    @Test fun localWhatIfDraftDoesNotAlterExistingDealTerms() {
        val p = Properties().apply { setProperty("deal.sp", "200") }
        val state = NegotiationInputs()
        state.put(PRICE to "100", FULL_CHANCE to "0", PAYOUT to "2028-07-01")
        state.saveTo(p)
        assertEquals("200", p.getProperty("deal.sp"))
        val restored = NegotiationInputs()
        restored.restoreFrom(p)
        assertEquals(state.values.value, restored.values.value)
        restored.restoreFrom(Properties())
        assertTrue(restored.values.value.isEmpty())
    }

    @Test fun changingClientOrSigningOutClearsPrivateAssumptions() {
        val session = com.example.ui.viewmodel.DealSessionState(
            kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Unconfined))
        session.negotiation.put(FULL_CHANCE to "70")
        session.useClient("North")
        assertEquals("70", session.negotiation.values.value[FULL_CHANCE])
        session.useClient(" North ")
        assertEquals("70", session.negotiation.values.value[FULL_CHANCE])
        session.useClient("South")
        assertTrue(session.negotiation.values.value.isEmpty())
        session.negotiation.put(AMOUNT to "400")
        session.resetSessionMetadata()
        assertTrue(session.negotiation.values.value.isEmpty())
    }

    @Test fun plannedAndActualOrdersMatchOnlyTheNamedCounterparty() {
        val rows = listOf(order, order.copy(id = "s", clientName = "South", planFactActualVolume = 1200))
        val north = ExecutionRecord.forClient("North", "USD", emptyList(), rows)
        val south = ExecutionRecord.forClient("South", "USD", emptyList(), rows)
        checkAmount("26000", deal.replay(north, null)!!.gross)
        checkAmount("39000", deal.replay(south, null)!!.gross)
    }
}
