package com.example

import com.example.data.repository.BookStore
import com.example.domain.calculator.*
import com.example.ui.components.cash
import org.junit.Assert.*
import org.junit.Test
import java.math.BigDecimal

class NegotiationAnalyticsTest {
    private val base = Quote.parse(listOf("100","70","1000","0","0","0","0","0"), false)!!
    private fun n(v: Int) = v.toBigDecimal()
    private fun money(v: String, scaled: BigDecimal?) {
        assertNotNull(scaled)
        assertEquals("$v vs " + scaled!!.toPlainString() + "/365", 0, (v.toBigDecimal() * n(365)).compareTo(scaled))
    }
    private val buyer = RoundDetails(ConcessionKind.DISCOUNT, RequestOrigin.BUYER)
    private fun row(q: Quote, state: RoundState = RoundState.ACCEPTED, d: RoundDetails = buyer) =
        NegotiationRound(q, state, "", "", terms = d)
    private fun book(q: Quote = base) = NegotiationBook("North", "Spring", "USD", n(15),
        listOf(row(q, RoundState.OPENING, RoundDetails())))

    @Test fun tinyAveragesRetainSignAndNeverDisplayTheTotal() {
        for ((currency, minor) in listOf("USD" to "0.01", "JPY" to "1", "KWD" to "0.001")) {
            val one = minor.toBigDecimal() * n(365)
            val single = one.cash(currency)
            assertEquals("< $single", one.cash(currency, 3))
            assertEquals("> −$single", (-one).cash(currency, 3))
            assertEquals(single, one.cash(currency, 2)) // exact half, round away from zero
            assertEquals((-one).cash(currency), (-one).cash(currency, 2))
            assertEquals(n(0).cash(currency), n(0).cash(currency, 3))
            assertEquals(single, (one * n(3)).cash(currency, 3))
        }
    }

    @Test fun threeRequestsTwoDealsOneGrantedDeal() {
        val a = book().add(row(base.copy(discount = n(2)), RoundState.PROPOSED))
            .decide(1, RoundState.ACCEPTED).add(row(base.copy(discount = n(5)))).finish()
        val b = book().add(row(base.copy(discount = n(3)), RoundState.REJECTED)).finish()
        val stats = ConcessionStats(a.impacts() + b.impacts())
        assertEquals(3, stats.requested.size)
        assertEquals(2, stats.requestedDeals)
        assertEquals(1, stats.grantedDeals)
        assertEquals(2, stats.granted)
        assertEquals(3, stats.decided)
        assertEquals(2, stats.requested.count { it.finalRound })
        money("5000", stats.total365)
        money("3000", stats.accepted.last().terms365)
        assertEquals(2, stats.accepted.last().number)
        assertEquals(1, stats.accepted.first().source)
        assertEquals(2, stats.accepted.first().event)
    }

    @Test fun pendingAndSellerInitiativesAreNotBuyerApprovals() {
        val b = book().add(row(base, RoundState.PROPOSED))
            .add(row(base.copy(discount = n(1)), d = buyer.copy(origin = RequestOrigin.SELLER)))
        assertTrue(runCatching { b.finish() }.isFailure)
        val s = ConcessionStats(b.impacts())
        assertEquals(1, s.pending)
        assertEquals(0, s.decided)
        assertEquals(0, s.granted)
        assertNull(ratioPct(n(0), n(0)))
        val decided = b.decide(1, RoundState.ACCEPTED).impacts()
        assertEquals(listOf(2,3), decided.map { it.event })
        money("-1000", decided.last().terms365)
        money("0", ConcessionStats(decided).total365)
    }

    @Test fun repeatedTermsAndPartialRollback() {
        val q = base.copy(discount = n(5))
        val s = ConcessionStats(book().add(row(q)).add(row(q)).add(row(base.copy(discount = n(2)))).impacts())
        money("0", s.accepted[1].terms365)
        money("-3000", s.accepted.last().terms365)
        money("2000", s.total365)
        assertEquals(1, s.missing)
    }

    @Test fun additionalBenefitRequiresEvidenceAndIsNeverRepeatedOnDecision() {
        val d = buyer.copy(outcome = Delivery.PROMISED, promised = n(4000))
        val b = book().add(row(base.copy(discount = n(5)), RoundState.PROPOSED, d)).decide(1, RoundState.ACCEPTED)
        val original = ConcessionStats(b.impacts())
        assertNull(original.actual365)
        assertNull(original.recoveryPct)
        assertTrue(original.worst.isEmpty())
        val changed = b.annotate(2, d.copy(outcome = Delivery.PARTIAL, actual = n(1000)))
        assertNull(changed.rounds[1].terms.actual)
        val confirmed = ConcessionStats(changed.impacts())
        money("1000", confirmed.actual365)
        money("4000", confirmed.balance365)
        assertEquals("20.00", confirmed.recoveryPct!!.toPlainString())
        assertEquals(1, confirmed.worst.size)
        val mixed = ConcessionStats(changed.impacts() + book().add(row(base)).impacts())
        assertNull(mixed.balance365)
        assertNull(mixed.recoveryPct)
        assertEquals(changed, BookStore.decode(BookStore.encode(changed)))
    }

    @Test fun trueZeroAndOverRecoveryAreNotClamped() {
        val q = base.copy(discount = n(1))
        val d = buyer.copy(outcome = Delivery.MISSED, actual = n(0))
        val b = book().add(row(q, d = d))
        val s = ConcessionStats(b.impacts())
        money("0", s.actual365)
        assertEquals("0.00", s.recoveryPct!!.toPlainString())
        val gain = ConcessionStats(b.annotate(1, d.copy(outcome = Delivery.MET, actual = n(1500))).impacts())
        money("-500", gain.balance365)
        assertEquals("150.00", gain.recoveryPct!!.toPlainString())
        assertTrue(runCatching { d.copy(actual = n(1)) }.isFailure)
        assertTrue(runCatching { d.copy(outcome = Delivery.PROMISED) }.isFailure)
        assertNull(ConcessionStats(book().add(row(base, d = d)).impacts()).recoveryPct)
    }

    @Test fun splitFactorsExactlyAndKeepFixedCostOnce() {
        val before = base.copy(days = 73)
        val q = before.copy(units = 1200, cost = n(71), annual = n(10), discount = n(5), serviceCost = n(300))
        assertEquals(ConcessionKind.PACKAGE, proposedKind(before,q))
        val e = book(before).add(row(q)).impacts().single()
        money("-3000", e.inputs365)
        money("5200", e.terms365)
        money("4420", e.volume365)
        money("-3780", q.scaledProfit - before.scaledProfit)
        assertEquals(0, (q.scaledProfit - before.scaledProfit).compareTo(e.inputs365 + e.volume365 - e.terms365))
    }

    @Test fun oneFinalOfferPerBookAndNoMutation() {
        val q = base.copy(days = 20, annual = n(10))
        val a = book(q).add(row(q.copy(days = 25))).add(row(q.copy(days = 93)))
            .add(row(q.copy(days = 400), RoundState.REJECTED))
        val short = HistoryRule.Shorten(100).simulate(listOf(a,a,book()))
        assertEquals(1, short.size)
        money("2000", short.single().delta365)
        assertEquals(83, HistoryRule.Shorten(10).apply(q,a.current).days)
        assertEquals(93, a.current.days)
        assertEquals(10, HistoryRule.Shorten(20).apply(q,q.copy(days = 10)).days)
        assertTrue(runCatching { HistoryRule.Shorten(-1) }.isFailure)
    }

    @Test fun capRecomputesRebateAndFinancingOnTheirCorrectBase() {
        val q = base.copy(discount = n(5), bonus = n(10), days = 73, annual = n(10))
        val cap = HistoryRule.DiscountCap(n(3))
        fun change(x: Quote) = cap.simulate(listOf(book().add(row(x)))).single().delta365
        money("1960", change(q))
        money("1764", change(q.copy(bonusOnNet = true)))
        money("0", change(q.copy(discount = n(1))))
        assertTrue(runCatching { HistoryRule.DiscountCap(n(101)) }.isFailure)
    }

    @Test fun freightStrictThresholdPreservesOriginalCost() {
        val start = base.copy(freight = n(2))
        val b = book(start).add(row(start.copy(freight = n(5))))
        money("3000", HistoryRule.FreightThreshold(1001).simulate(listOf(b)).single().delta365)
        money("0", HistoryRule.FreightThreshold(1000).simulate(listOf(b)).single().delta365)
        assertTrue(runCatching { HistoryRule.FreightThreshold(0) }.isFailure)
    }

    @Test fun independentCurrenciesAndLegacyRecords() {
        val b = book().add(row(base.copy(days = 10)))
        val other = b.copy(currency = "BYN")
        assertTrue(runCatching { ConcessionStats(b.impacts() + other.impacts()) }.isFailure)
        assertTrue(runCatching { HistoryRule.Shorten(10).simulate(listOf(b, other)) }.isFailure)
        val old = BookStore.encode(b).lines().filterNot { line ->
            listOf(".type=", ".origin=", ".request=", ".outcome=", "closed=").any { line.contains(it) }
        }.map { if (it.contains(".quote=")) it.substringBeforeLast('|') else it }.joinToString("\n")
        val restored = BookStore.decode(old)
        assertEquals(ConcessionKind.UNKNOWN, restored.impacts().single().details.type)
        assertEquals(b.current, restored.current)
        assertFalse(restored.closed)
        assertEquals(0, ConcessionStats(restored.impacts()).requested.size)
    }

    @Test fun totalsAreRoundedOnce() {
        val d = BigDecimal("0.000004")
        val b = List(3) { book().add(row(base.copy(discount = d))) }
        val s = ConcessionStats(b.flatMap { it.impacts() })
        assertEquals("0.00", s.rows.first().terms365.fromYear().toPlainString())
        assertEquals("0.01", s.total365.fromYear().toPlainString())
    }

    @Test fun deferralHabitUsesMatchedReturnsOnly() {
        // Each additional 73 days costs 2,000 on 100,000 at 10% ACT/365.
        val q = base.copy(days = 73, annual = n(10))
        val books = List(30) { i ->
            val state = if (i < 27) RoundState.ACCEPTED else RoundState.REJECTED
            val d = buyer.copy(type = ConcessionKind.DAYS,
                outcome = if (i < 9) Delivery.MET else Delivery.NONE,
                actual = if (i < 9) n(1000) else n(0))
            book().add(row(q, state, if (i < 27) d else d.withoutActual()))
        }
        val s = ConcessionStats(books.flatMap { it.impacts() })
        assertEquals("90.00", ratioPct(n(s.granted), n(s.decided))!!.toPlainString())
        money("54000", s.total365)
        money("9000", s.actual365)
        money("45000", s.balance365)
        assertEquals("16.67", s.recoveryPct!!.toPlainString())
        val savings = HistoryRule.Shorten(10).simulate(books).sumOf { it.delta365 }
        assertEquals("7397.26", savings.fromYear().toPlainString())
    }
}
