package com.example.domain.calculator

import java.math.BigDecimal
import java.math.MathContext

/** All amounts are on the same nominal, pre-financing basis. */
data class VolumeOffer(
    val price: BigDecimal,
    val cost: BigDecimal,
    val baseUnits: Int,
    val promisedUnits: Int,
    val discountPct: BigDecimal
) {
    init {
        require(price.signum() > 0 && cost.signum() >= 0)
        require(baseUnits > 0 && promisedUnits >= baseUnits)
        require(discountPct.validPercent())
    }

    val discountedPrice = price - price * discountPct.movePointLeft(2)
    val baseline = (price - cost) * baseUnits.toBigDecimal()
    fun profit(units: Int): BigDecimal {
        require(units >= 0)
        return (discountedPrice - cost) * units.toBigDecimal()
    }

    val missed = profit(baseUnits)
    val fulfilled = profit(promisedUnits)

    // A larger order below cost can make the loss worse. Never divide by zero
    // or clamp an unreachable threshold to 100%.
    val threshold: BreakEven = when {
        missed.compareTo(fulfilled) == 0 -> BreakEven.Constant(missed.compareTo(baseline))
        fulfilled < baseline -> BreakEven.NoGain(missed.compareTo(baseline) == 0)
        fulfilled.compareTo(baseline) == 0 -> BreakEven.FullOnly
        else -> BreakEven.Crossing(baseline - missed, fulfilled - missed)
    }

    fun expected(fullPct: BigDecimal, partial: PartialOrder? = null): BigDecimal {
        val partialPct = partial?.probabilityPct ?: BigDecimal.ZERO
        require(fullPct.validPercent() && partialPct.validPercent())
        require((fullPct + partialPct).validPercent())
        if (partial != null) require(partial.units > baseUnits && partial.units < promisedUnits)
        val middle = partial?.let { (profit(it.units) - missed) * it.probabilityPct } ?: BigDecimal.ZERO
        return missed + ((fulfilled - missed) * fullPct + middle).movePointLeft(2)
    }
}

data class PartialOrder(val units: Int, val probabilityPct: BigDecimal)

sealed interface BreakEven {
    /** Exact ratio. Only divide for display. */
    data class Crossing(val required: BigDecimal, val spread: BigDecimal) : BreakEven {
        fun compareProbability(percent: BigDecimal): Int {
            require(percent.validPercent())
            return (spread * percent).compareTo(required.movePointRight(2))
        }

        fun fraction(): Pair<java.math.BigInteger, java.math.BigInteger> {
            val scale = maxOf(required.scale(), spread.scale())
            val n = required.setScale(scale).unscaledValue()
            val d = spread.setScale(scale).unscaledValue()
            val gcd = n.gcd(d)
            return n / gcd to d / gcd
        }
    }

    data object FullOnly : BreakEven
    data class NoGain(val tiedAtZero: Boolean) : BreakEven
    data class Constant(val comparison: Int) : BreakEven
}

internal fun BigDecimal.validPercent() = signum() >= 0 && this <= 100.toBigDecimal()

/** Same simple ACT/365 convention as PaymentTermsEngine. No invoice NPV input. */
data class RebateComparison(
    val nominal: BigDecimal,
    val presentValue: BigDecimal,
    val immediateDiscount: BigDecimal,
    val days: Long,
    val advantageSign: Int
) {
    val savings get() = immediateDiscount - presentValue

    companion object {
        fun calculate(
            nominalBase: BigDecimal, discountPct: BigDecimal, rebatePct: BigDecimal,
            annualRatePct: BigDecimal, asOf: java.time.LocalDate, payout: java.time.LocalDate
        ): RebateComparison {
            require(nominalBase.signum() > 0 && discountPct.validPercent() && rebatePct.validPercent())
            require(annualRatePct.signum() >= 0 && !payout.isBefore(asOf))
            val days = payout.toEpochDay() - asOf.toEpochDay()
            val discount = nominalBase * discountPct.movePointLeft(2)
            val bonus = nominalBase * rebatePct.movePointLeft(2)
            val year = 365.toBigDecimal()
            val denominator = year + annualRatePct.movePointLeft(2) * days.toBigDecimal()
            val pv = if (denominator.compareTo(year) == 0) bonus
                else (bonus * year).divide(denominator, MathContext.DECIMAL128)
            return RebateComparison(bonus, pv, discount, days,
                (discount * denominator).compareTo(bonus * year))
        }
    }
}
