package com.example.domain.calculator

import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode
import java.util.Locale

enum class ConcessionKind { DISCOUNT, DAYS, FREIGHT, REBATE, SERVICE, PACKAGE, OTHER, UNKNOWN }
enum class RequestOrigin { BUYER, SELLER, UNKNOWN }
enum class Delivery { UNKNOWN, PROMISED, MET, PARTIAL, MISSED, NONE }

/** Monetary values here are incremental profit outside the quote, not turnover. */
data class RoundDetails(
    val type: ConcessionKind = ConcessionKind.UNKNOWN,
    val origin: RequestOrigin = RequestOrigin.UNKNOWN,
    val request: String = "",
    val outcome: Delivery = Delivery.UNKNOWN,
    val promised: BigDecimal? = null,
    val actual: BigDecimal? = null
) {
    init {
        require(promised == null || promised.signum() >= 0)
        require(actual == null || actual.signum() >= 0)
        when (outcome) {
            Delivery.PROMISED, Delivery.UNKNOWN -> require(actual == null)
            Delivery.NONE -> require(promised == null && actual?.signum() == 0)
            Delivery.MISSED -> require(actual?.signum() == 0)
            else -> Unit
        }
    }

    fun withoutActual() = copy(actual = null, outcome = if (promised != null ||
        outcome in listOf(Delivery.PROMISED, Delivery.MET, Delivery.MISSED, Delivery.PARTIAL))
        Delivery.PROMISED else Delivery.UNKNOWN)
}

// Monetary numerators share Quote's denominator 365. Only divide at presentation.
private val year = BigDecimal("365")
private val zero = BigDecimal.ZERO
fun BigDecimal.fromYear(scale: Int = 2) = divide(year, scale, RoundingMode.HALF_UP)
fun BigDecimal.unscaleYear() = divide(year, MathContext.DECIMAL128)
fun ratioPct(part: BigDecimal, whole: BigDecimal): BigDecimal? =
    if (whole.signum() <= 0) null else part.movePointRight(2).divide(whole, 2, RoundingMode.HALF_UP)

fun proposedKind(old: Quote, next: Quote): ConcessionKind {
    val kinds = buildSet {
        if (next.discount.compareTo(old.discount) != 0 || next.price.compareTo(old.price) != 0) add(ConcessionKind.DISCOUNT)
        if (next.days != old.days) add(ConcessionKind.DAYS)
        if (next.freight.compareTo(old.freight) != 0) add(ConcessionKind.FREIGHT)
        if (next.bonus.compareTo(old.bonus) != 0 ||
            (next.bonusOnNet != old.bonusOnNet && next.bonus.signum() != 0)) add(ConcessionKind.REBATE)
        if (next.serviceCost.compareTo(old.serviceCost) != 0) add(ConcessionKind.SERVICE)
    }
    return when (kinds.size) {
        0 -> ConcessionKind.OTHER
        1 -> kinds.first()
        else -> ConcessionKind.PACKAGE
    }
}

/**
 * One event per original offer. A later decision changes the quote at the time
 * of acceptance, never retroactively. A package gets one attribution, not one
 * copy of its cost per term. Positive cost = concession, negative = reversal.
 */
data class RoundImpact(
    val book: NegotiationBook, val source: Int, val event: Int, val number: Int,
    val previous: Quote, val agreed: Quote, val finalRound: Boolean
) {
    val row get() = book.rounds[event]
    val details get() = row.terms
    val accepted get() = row.status == RoundState.ACCEPTED
    val requested get() = details.origin == RequestOrigin.BUYER
    val clientKey = book.client.trim().lowercase(Locale.ROOT)
    // Hold economics and quantity constant for the comparison of terms.
    private val normalized = previous.copy(cost = agreed.cost, annual = agreed.annual)
    private val atPreviousVolume = agreed.copy(units = previous.units)
    val terms365 = normalized.scaledProfit - atPreviousVolume.scaledProfit
    val volume365 = agreed.scaledProfit - atPreviousVolume.scaledProfit
    val inputs365 = normalized.scaledProfit - previous.scaledProfit
    val actual365 = if (accepted) details.actual?.multiply(year) else null
    val remaining365 = actual365?.let { terms365 - it }
    val missingReturn = accepted && terms365.signum() > 0 && row.get.isBlank() &&
        details.promised == null && details.outcome in listOf(Delivery.UNKNOWN, Delivery.NONE)
}

fun NegotiationBook.impacts(): List<RoundImpact> {
    val decisions = rounds.indices.filter { rounds[it].decision }.associateBy { rounds[it].basedOn }
    val sources = rounds.indices.drop(1).filterNot { rounds[it].decision }
    val numbered = sources.withIndex().associate { it.value to it.index + 1 }
    var prior = opening
    return buildList {
        for (i in 1..rounds.lastIndex) {
            val r = rounds[i]
            if (i in decisions) continue
            val source = if (r.decision) r.basedOn else i
            val next = if (r.status == RoundState.ACCEPTED) r.quote else prior
            add(RoundImpact(this@impacts, source, i, numbered.getValue(source), prior, next,
                closed && source == sources.lastOrNull()))
            prior = next
        }
    }
}

class ConcessionStats(val rows: List<RoundImpact>) {
    init { require(rows.map { it.book.currency }.distinct().size <= 1) }
    val requested = rows.filter { it.requested }
    val accepted = rows.filter { it.accepted }
    val granted = requested.count { it.accepted }
    val pending = requested.count { it.row.status == RoundState.PROPOSED }
    val decided = requested.size - pending
    val requestedDeals = requested.map { it.book.id }.distinct().size
    val grantedDeals = requested.filter { it.accepted }.map { it.book.id }.distinct().size
    val acceptedDeals = accepted.map { it.book.id }.distinct().size
    val total365 = accepted.sumOf { it.terms365 }
    val volume365 = accepted.sumOf { it.volume365 }
    val inputs365 = accepted.sumOf { it.inputs365 }
    val missing = accepted.count { it.missingReturn }
    val valued = accepted.count { it.actual365 != null }
    // A partial amount must never be shown as the total or as an efficiency ratio.
    val actual365 = if (accepted.isNotEmpty() && accepted.size == valued)
        accepted.sumOf { requireNotNull(it.actual365) } else null
    val balance365 = actual365?.let { total365 - it }
    val recoveryPct = actual365?.let { ratioPct(it, total365) }
    val worst = accepted.filter { (it.remaining365?.signum() ?: 0) > 0 }
        .sortedByDescending { it.remaining365 }
}

sealed interface HistoryRule {
    fun apply(opening: Quote, current: Quote): Quote

    data class Shorten(val days: Int) : HistoryRule {
        init { require(days >= 0) }
        override fun apply(opening: Quote, current: Quote) = current.copy(
            days = current.days - minOf(days, (current.days - opening.days).coerceAtLeast(0)))
    }
    data class DiscountCap(val pct: BigDecimal) : HistoryRule {
        init { require(pct.validPercent()) }
        override fun apply(opening: Quote, current: Quote) = current.copy(discount = current.discount.min(pct))
    }
    data class FreightThreshold(val units: Int) : HistoryRule {
        init { require(units > 0) }
        override fun apply(opening: Quote, current: Quote) =
            if (current.units < units) current.copy(freight = current.freight.min(opening.freight)) else current
    }
}

data class StrategyResult(val book: NegotiationBook, val alternative: Quote) {
    val delta365 = alternative.scaledProfit - book.current.scaledProfit
}

fun HistoryRule.simulate(books: List<NegotiationBook>): List<StrategyResult> {
    require(books.map { it.currency }.distinct().size <= 1)
    return books.distinctBy { it.id }.filter { b -> b.rounds.any { it.status == RoundState.ACCEPTED } }
        .map { StrategyResult(it, apply(it.opening, it.current)) }
}
