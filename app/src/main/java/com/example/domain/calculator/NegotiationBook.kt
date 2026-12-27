package com.example.domain.calculator

import java.math.BigDecimal
import java.math.MathContext
import java.util.UUID

enum class RoundState { OPENING, PROPOSED, ACCEPTED, REJECTED }

/** A complete quote, never a delta. Both percentages default to list price. */
data class Quote(
    val price: BigDecimal, val cost: BigDecimal, val units: Int,
    val discount: BigDecimal, val bonus: BigDecimal,
    val days: Int, val annual: BigDecimal, val freight: BigDecimal,
    val bonusOnNet: Boolean = false, val serviceCost: BigDecimal = BigDecimal.ZERO
) {
    init {
        require(price.signum() > 0 && cost.signum() >= 0 && units > 0)
        require(serviceCost.signum() >= 0)
        require(annual.signum() >= 0 && freight.signum() >= 0 && days >= 0)
        require(discount.validPercent() && bonus.validPercent())
        require(bonusOnNet || (discount + bonus).validPercent())
    }

    private val list = price * units.toBigDecimal()
    private val invoice = list - list * discount.movePointLeft(2)
    val revenue = invoice - (if (bonusOnNet) invoice else list) * bonus.movePointLeft(2)
    val gross = revenue - (cost + freight) * units.toBigDecimal() - serviceCost
    // Keep an exact common denominator for comparisons, including the margin floor.
    val scaledProfit = gross * YEAR - revenue * annual.movePointLeft(2) * days.toBigDecimal()
    val profit get() = scaledProfit.divide(YEAR, MathContext.DECIMAL128)
    val margin get() = if (revenue.signum() == 0) null else
        scaledProfit.movePointRight(2).divide(revenue * YEAR, MathContext.DECIMAL128)

    fun below(floor: BigDecimal) = revenue.signum() == 0 ||
        scaledProfit.movePointRight(2) < floor * revenue * YEAR

    fun difference(previous: Quote) = (scaledProfit - previous.scaledProfit)
        .divide(YEAR, MathContext.DECIMAL128)

    fun sacrificePct(opening: Quote): BigDecimal? = if (opening.scaledProfit.signum() <= 0) null
        else (opening.scaledProfit - scaledProfit).movePointRight(2)
            .divide(opening.scaledProfit, MathContext.DECIMAL128)

    fun fields() = listOf(price.toPlainString(), cost.toPlainString(), units.toString(),
        discount.toPlainString(), bonus.toPlainString(), days.toString(), annual.toPlainString(),
        freight.toPlainString(), serviceCost.toPlainString())

    companion object {
        private val YEAR = 365.toBigDecimal()
        fun parse(fields: List<String>, onNet: Boolean): Quote? = runCatching {
            require(fields.size in 8..9)
            val nums = fields.map {
                require(it.length in 1..25 && it.all { c -> c in '0'..'9' || c in ".," })
                it.replace(',', '.').toBigDecimal()
            }
            Quote(nums[0], nums[1], nums[2].intValueExact(), nums[3], nums[4],
                nums[5].intValueExact(), nums[6], nums[7], onNet, nums.getOrNull(8) ?: BigDecimal.ZERO)
        }.getOrNull()
    }
}

data class NegotiationRound(
    val quote: Quote, val status: RoundState, val give: String, val get: String,
    val basedOn: Int = 0, val decision: Boolean = false, val time: Long = System.currentTimeMillis(),
    val terms: RoundDetails = RoundDetails()
)

data class NegotiationBook(
    val client: String, val title: String, val currency: String,
    val floor: BigDecimal, val rounds: List<NegotiationRound>,
    val id: String = UUID.randomUUID().toString(),
    val closed: Boolean = false
) {
    init {
        require(client.isNotBlank() && title.isNotBlank() && currency.isNotBlank() && floor.validPercent())
        require(rounds.first().status == RoundState.OPENING)
        require(rounds.indices.drop(1).all { rounds[it].status != RoundState.OPENING && rounds[it].basedOn in 0 until it })
    }
    val opening get() = rounds.first().quote
    val current get() = rounds.lastOrNull { it.status == RoundState.ACCEPTED }?.quote ?: opening
    val change get() = current.difference(opening)
    fun add(round: NegotiationRound): NegotiationBook {
        require(!closed)
        return copy(rounds = rounds + round)
    }

    /** Corrections affect only annotations. Keep a proposal and its decision linked. */
    fun annotate(index: Int, details: RoundDetails): NegotiationBook {
        require(index in 1..rounds.lastIndex)
        val source = if (rounds[index].decision) rounds[index].basedOn else index
        return copy(rounds = rounds.mapIndexed { i, r ->
            if (i == source || (r.decision && r.basedOn == source)) {
                r.copy(terms = if (r.status == RoundState.ACCEPTED) details else details.withoutActual())
            } else r
        })
    }

    fun finish(): NegotiationBook {
        require(rounds.size > 1 && rounds.indices.none { rounds[it].status == RoundState.PROPOSED && !resolved(it) })
        return copy(closed = true)
    }
    fun decide(index: Int, status: RoundState): NegotiationBook {
        require(rounds[index].status == RoundState.PROPOSED)
        require(status == RoundState.ACCEPTED || status == RoundState.REJECTED)
        // Keep the original proposal and record the decision in chronological order.
        require(!resolved(index))
        return add(rounds[index].copy(status = status, basedOn = index, decision = true, time = System.currentTimeMillis()))
    }
    fun resolved(index: Int) = rounds.any { it.basedOn == index && it.decision }
}
