package com.example.domain.calculator

import com.example.data.model.*
import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode
import kotlin.math.pow

/** No start date is supplied. One year is 12 months or 52/26 equal weekly/biweekly periods.
 * Interest is accrued on both sides of a grace/reset boundary. A payment belongs to its due date.
 * Annuities are valued by discounting each due date, including the final short interval.
 */
internal fun fractionalSchedule(
    principal: Long, ticks: Int, grace: Int, frequency: PaymentFrequency, scheme: AmortizationScheme,
    graceRate: Double, standardRate: Double, graceTarget: Double?, target: Double?, floating: Boolean,
    benchmark: Double, spread: Double, resetMonths: Int, trend: Double
): AmortizationSummary {
    val periods = (ticks + 11) / 12
    val perYear = frequency.periodsPerYear
    val year = (1200 * perYear).toBigDecimal()
    val mc = MathContext.DECIMAL128
    fun money(cents: Long) = cents / 100.0
    fun cents(amount: Double?) = (amount ?: 0.0).toBigDecimal().movePointRight(2)
        .setScale(0, RoundingMode.HALF_UP).longValueExact()
    val graceCents = cents(graceTarget)
    val targetCents = cents(target)
    fun end(i: Int) = minOf(ticks, 12 * (i + 1))
    val rates = Array(periods) { i ->
        var start = 12 * i
        var weighted = BigDecimal.ZERO
        while (start < end(i)) {
            val reset = if (floating) resetMonths * perYear else ticks
            val step = start / reset
            val stop = minOf(end(i), (step + 1) * reset, if (start < grace) grace else ticks)
            val rate = when {
                start < grace -> graceRate
                floating -> (benchmark + spread + trend * step * resetMonths / 12.0).coerceIn(0.0, FinancialLimits.RATE)
                else -> standardRate
            }
            weighted += rate.toBigDecimal() * (stop - start).toBigDecimal()
            start = stop
        }
        weighted
    }
    // a[i] = PV of one unit at each remaining payment date.
    val annuity = Array(periods + 1) { BigDecimal.ZERO }
    for (i in periods - 1 downTo 0) {
        annuity[i] = ((BigDecimal.ONE + annuity[i + 1]) * year).divide(year + rates[i], mc)
    }
    fun build(custom: Boolean): List<AmortizationRow> = buildList {
        var balance = principal
        var regular: Long? = null
        for (i in 0 until periods) {
            if (balance == 0L) break
            val inGrace = end(i) <= grace
            val interest = (balance.toBigDecimal() * rates[i]).divide(year, 0, RoundingMode.HALF_UP).longValueExact()
            val minimum = when {
                inGrace -> interest
                scheme == AmortizationScheme.DIFFERENTIATED -> interest + balance.toBigDecimal()
                    .divide((periods - i).toBigDecimal(), 0, RoundingMode.HALF_UP).longValueExact()
                else -> regular ?: balance.toBigDecimal().divide(annuity[i], 0, RoundingMode.HALF_UP)
                    .longValueExact().also { regular = it }
            }
            val goal = if (!custom) 0L else if (inGrace) graceCents else targetCents
            val paid = if (i == periods - 1) balance else
                (maxOf(minimum, goal) - interest).coerceIn(0L, balance)
            balance -= paid
            val annual = rates[i].divide((end(i) - i * 12).toBigDecimal(), mc).toDouble()
            add(AmortizationRow(i + 1, money(paid + interest), money(paid), money(interest),
                money(balance), inGrace, annual.decimalRound()))
        }
    }
    val rows = build(true)
    val totalInterest = rows.sumOf { cents(it.interest) }
    val paidInGrace = rows.filter { it.isGracePeriod }.sumOf { cents(it.payment) }
    val savings = if (graceCents == 0L && targetCents == 0L) 0L else
        (build(false).sumOf { cents(it.interest) } - totalInterest).coerceAtLeast(0L)
    val graceCount = rows.count { it.isGracePeriod }
    val first = rows.first().payment
    val post = rows.getOrNull(graceCount)?.payment
    val firstGrace = rows.firstOrNull { it.isGracePeriod }?.payment ?: 0.0
    // Actuarial fractional charge i*f. The final shortened payment is not a full period.
    var lo = 0.0
    var hi = 16.0
    if (totalInterest > 0) repeat(60) {
        val rate = (lo + hi) / 2
        var pv = 0.0
        for (i in rows.indices.reversed()) {
            pv = (pv + rows[i].payment) / (1 + rate * (end(i) - 12 * i) / 12.0)
        }
        if (pv > money(principal)) lo = rate else hi = rate
    }
    val apr = (lo * perYear * 100).decimalRound()
    return AmortizationSummary(
        periodicPayment = post ?: first, totalPayments = money(principal + totalInterest),
        totalInterest = money(totalInterest), schedule = rows, frequency = frequency,
        hasGracePeriod = grace > 0, gracePeriodsCount = graceCount,
        gracePeriodicPayment = firstGrace, postGracePeriodicPayment = post ?: 0.0,
        graceInterestRatePct = graceRate, postGraceInterestRatePct = standardRate,
        totalGracePayments = money(paidInGrace), totalPostGracePayments = money(principal + totalInterest - paidInGrace),
        isFloatingRate = floating, floatingBenchmarkRatePct = benchmark, floatingSpreadPct = spread,
        effectiveAverageRatePct = apr, customPayment = target, isAccelerated = savings > 0 || rows.size < periods,
        acceleratedPeriods = rows.size, periodsSaved = periods - rows.size, interestSaved = money(savings),
        scheme = scheme, firstPeriodicPayment = first, lastPeriodicPayment = rows.last().payment,
        trueEffectiveAprPct = apr, effectiveAnnualRatePct = (((1 + lo).pow(perYear) - 1) * 100).decimalRound(),
        hasFractionalPeriods = true
    )
}
