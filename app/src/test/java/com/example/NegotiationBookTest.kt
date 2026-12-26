package com.example

import com.example.data.repository.BookStore
import com.example.domain.calculator.*
import org.junit.Assert.*
import org.junit.Test
import java.math.BigDecimal

class NegotiationBookTest {
    private fun amount(v: String, actual: BigDecimal?) = assertEquals(0, v.toBigDecimal().compareTo(actual!!))
    private fun offer(off: String = "0", bonus: String = "0", units: Int = 1000, net: Boolean = false) =
        Quote.parse(listOf("100","70",units.toString(),off,bonus,"0","0","0"), net)!!
    private fun round(q: Quote, s: RoundState = RoundState.ACCEPTED) =
        NegotiationRound(q, s, "Скидка\n+ бонус", "Объём | Q1")
    private val book = NegotiationBook("Client", "Deal", "USD", "24".toBigDecimal(),
        listOf(round(offer(), RoundState.OPENING)))

    @Test fun cumulativeTermsReplaceRatherThanStack() {
        val a = book.add(round(offer("2")))
        val b = a.add(round(offer("5")))
        val c = b.add(round(offer("5","3")))
        amount("28000", a.current.profit)
        amount("25000", b.current.profit)
        amount("22000", c.current.profit)
        amount("-8000", c.change)
        amount("-3000", c.current.difference(b.current))
        amount("22150", offer("5","3", net = true).profit)
        assertTrue(c.current.below(c.floor))
        assertFalse(b.current.below(b.floor))
    }

    @Test fun aCounterOfferDoesNotMoveTheAgreedTotal() {
        val p = book.add(round(offer("5"), RoundState.PROPOSED))
        amount("0", p.change)
        amount("0", p.decide(1, RoundState.REJECTED).change)
        val accepted = p.decide(1, RoundState.ACCEPTED)
        amount("-5000", accepted.change)
        assertTrue(accepted.resolved(1))
        assertTrue(runCatching { accepted.decide(1, RoundState.ACCEPTED) }.isFailure)
        assertEquals(RoundState.PROPOSED, accepted.rounds[1].status)
    }

    @Test fun alternativePreservesHistoryAndSeparatesVolumeEffect() {
        val p = book.add(round(offer("5")))
        val new = offer("5", units = 1300)
        val b = p.add(round(new).copy(basedOn = 0))
        amount("2500", b.change)
        amount("-5000", p.change)
        amount("7500", new.difference(new.copy(units = p.current.units)))
        assertTrue(runCatching { b.add(round(new).copy(basedOn = 3)) }.isFailure)
    }

    @Test fun financingUsesNetProceedsAndMarginBeforeRounding() {
        val q = offer("5").copy(days = 73, annual = "10".toBigDecimal(), freight = BigDecimal.ONE)
        amount("22100", q.profit)
        val start = offer()
        assertFalse(start.below("30".toBigDecimal()))
        assertTrue(start.below("30.0000001".toBigDecimal()))
        assertNull(offer("100").margin)
        assertTrue(offer("100").below(BigDecimal.ZERO))
        assertNull(start.sacrificePct(offer("30")))
    }

    @Test fun invalidInputsFailClosed() {
        assertNull(Quote.parse(listOf("1e2","0","1","0","0","0","0","0"), false))
        assertTrue(runCatching { offer("80","30") }.isFailure)
        assertTrue(runCatching { offer(units = 0) }.isFailure)
        assertTrue(runCatching { offer().copy(days = -1) }.isFailure)
        amount("5", offer("50","90", units = 1, net = true).revenue)
    }

    @Test fun exactLocalRoundTripIncludingNotesAndDecision() {
        val a = book.add(round(offer("1.234567890123","3", net = true), RoundState.PROPOSED))
            .decide(1, RoundState.ACCEPTED)
        assertEquals(a, BookStore.decode(BookStore.encode(a)))
        assertNotEquals(book.id, NegotiationBook(book.client, book.title, book.currency, book.floor, book.rounds).id)
    }
}
