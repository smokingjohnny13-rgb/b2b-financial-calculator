package com.example.domain.calculator

import com.example.data.model.AmortizationRow
import com.example.data.model.AmortizationScheme
import com.example.data.model.AmortizationSummary
import com.example.data.model.PaymentFrequency
import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode
import kotlin.math.max

object AmortizationEngine {

    private fun toCents(value: Double): Long {
        if (!value.isFinite()) return 0L
        return BigDecimal.valueOf(value)
            .movePointRight(2)
            .setScale(0, RoundingMode.HALF_UP)
            .longValueExact()
    }

    private fun fromCents(cents: Long): Double = cents / 100.0

    // Recompute from the initial quote, never from a rounded previous reset.
    internal fun rateAtReset(initial: BigDecimal, trend: Double, elapsedMonths: Int): BigDecimal {
        val change = (trend.toBigDecimal() * elapsedMonths.toBigDecimal())
            .divide(12.toBigDecimal(), MathContext.DECIMAL128)
        return (initial + change).max(BigDecimal.ZERO)
    }

    // A regular annuity in minor units. Keep extra digits for cancellation in factor - 1.
    private fun annuityCents(balance: Long, rate: BigDecimal, periods: Int, denominator: BigDecimal): Long {
        val principal = balance.toBigDecimal()
        if (rate.signum() == 0) {
            return principal.divide(periods.toBigDecimal(), 0, RoundingMode.HALF_UP).longValueExact()
        }
        val guardDigits = max(0, denominator.precision() + rate.scale() - rate.precision() + 1)
        val mc = MathContext(MathContext.DECIMAL128.precision + guardDigits, RoundingMode.HALF_EVEN)
        val factor = (BigDecimal.ONE + rate.divide(denominator, mc)).pow(periods, mc)
        val numerator = principal * rate * factor
        val divisor = denominator * (factor - BigDecimal.ONE)
        val cents = numerator.divide(divisor, 12, RoundingMode.HALF_EVEN)
        // Near a half-cent even DECIMAL128 can pick the wrong side of a tie.
        // Cancel the rate denominator before exponentiation, then round the exact quotient once.
        if (cents.remainder(BigDecimal.ONE).compareTo(BigDecimal("0.5")) == 0) {
            val growth = (denominator + rate).stripTrailingZeros().pow(periods)
            val base = denominator.stripTrailingZeros().pow(periods)
            return (principal * rate * growth).divide(denominator * (growth - base),
                0, RoundingMode.HALF_UP).longValueExact()
        }
        return cents.setScale(0, RoundingMode.HALF_UP).longValueExact()
    }

    /** Conventional loan cash flows, with one advance and nonnegative repayments.
     * Returns nominal APR and compounded EAR in percent. No negative-rate loans.
     */
    fun calculateIrr(principal: Double, payments: List<Double>, periodsPerYear: Int): Pair<Double, Double> =
        loanRates(principal, payments, periodsPerYear, 12)

    // One full period is 12 ticks. Only the last period can be short.
    internal fun loanRates(
        principal: Double, payments: List<Double>, periodsPerYear: Int, lastTicks: Int
    ): Pair<Double, Double> {
        require(principal.isFinite() && principal > 0 && periodsPerYear > 0 && lastTicks in 1..12)
        require(payments.isNotEmpty() && payments.all { it.isFinite() && it >= 0.0 })
        val advance = principal.toBigDecimal()
        val flows = payments.map { it.toBigDecimal() }
        val total = flows.fold(BigDecimal.ZERO, BigDecimal::add)
        require(total >= advance) { "Repayments below principal require a negative rate" }
        if (total.compareTo(advance) == 0) return 0.0 to 0.0

        val mc = MathContext.DECIMAL128
        val one = BigDecimal.ONE
        val fraction = lastTicks.toBigDecimal().divide(12.toBigDecimal(), mc)
        // Discount backwards. The second value is -dPV/dr for safeguarded Newton steps.
        fun evaluate(rate: BigDecimal): Pair<BigDecimal, BigDecimal> {
            val discount = one.divide(one + rate, mc)
            var pv = BigDecimal.ZERO
            var slope = BigDecimal.ZERO
            for (i in flows.indices.reversed()) {
                val weight = if (i == flows.lastIndex) fraction else one
                val df = if (weight == one) discount else one.divide(one + rate * weight, mc)
                pv = (pv + flows[i]).multiply(df, mc)
                slope = (slope + pv * weight).multiply(df, mc)
            }
            return (pv - advance) to slope
        }

        // PV strictly decreases. Keep the root bracketed even for rates above 500%.
        val two = 2.toBigDecimal()
        var low = BigDecimal.ZERO
        var high = one
        while (evaluate(high).first.signum() > 0) {
            high *= two
            require(high.toDouble().isFinite()) { "IRR outside numeric range" }
        }
        val tolerance = advance.movePointLeft(26)
        var rate = if (high > one) high.divide(two) else low
        repeat(128) {
            val (residual, slope) = evaluate(rate)
            if (residual.abs() <= tolerance) {
                fun percent(value: BigDecimal): Double {
                    // Remove solver noise well below the output precision at exact half ties.
                    val result = value.movePointRight(2).setScale(22, RoundingMode.HALF_EVEN)
                        .setScale(2, RoundingMode.HALF_UP).toDouble()
                    require(result.isFinite()) { "Annual rate outside numeric range" }
                    return result
                }
                return percent(rate * periodsPerYear.toBigDecimal()) to
                    percent((one + rate).pow(periodsPerYear, mc) - one)
            }
            if (residual.signum() > 0) low = rate else high = rate
            val next = rate.add(residual.divide(slope, mc), mc)
            rate = if (next > low && next <= high) next else (low + high).divide(two, mc)
        }
        error("IRR failed the present value check")
    }

    /**
     * Calculates the periodic payment and generates full amortization schedule,
     * supporting both Annuity (равные платежи) and Differentiated (равные доли основного долга),
     * with optional Grace Period (льготный период), two-tier interest rate,
     * and optional Floating Rate (плавающая ставка: бенчмарк + спред с периодическим пересмотром).
     */
    fun calculate(
        principal: Double,
        annualInterestRatePct: Double,
        tenureMonths: Int,
        downPayment: Double = 0.0,
        frequency: PaymentFrequency = PaymentFrequency.MONTHLY,
        hasGracePeriod: Boolean = false,
        graceTenureMonths: Int = 0,
        graceInterestRatePct: Double = 0.0,
        postGraceInterestRatePct: Double = annualInterestRatePct,
        scheme: AmortizationScheme = AmortizationScheme.ANNUITY,
        // Floating Rate Parameters
        isFloatingRate: Boolean = false,
        floatingBenchmarkRatePct: Double = 0.0,
        floatingSpreadPct: Double = 0.0,
        floatingResetIntervalMonths: Int = 3,
        floatingRateTrendAnnualPct: Double = 0.0,
        // Custom Periodic Payment / Prepayment modeling (Досрочное погашение)
        customPeriodicPayment: Double? = null,
        customGracePeriodicPayment: Double? = customPeriodicPayment
    ): AmortizationSummary {
        fun invalid(field: String) = AmortizationSummary(0.0, 0.0, 0.0, emptyList(), frequency, inputError = field)
        if (!FinancialLimits.amount(principal) || !FinancialLimits.amount(downPayment) ||
            listOfNotNull(customPeriodicPayment, customGracePeriodicPayment).any { !FinancialLimits.amount(it) }
        ) return invalid("amount")
        if (tenureMonths !in 0..FinancialLimits.MONTHS ||
            (hasGracePeriod && graceTenureMonths !in 0..tenureMonths)) return invalid("term")
        if (!FinancialLimits.rate(annualInterestRatePct) ||
            (hasGracePeriod && (!FinancialLimits.rate(graceInterestRatePct) ||
                !FinancialLimits.rate(postGraceInterestRatePct)))) return invalid("rate")
        if (isFloatingRate) {
            val first = floatingBenchmarkRatePct + floatingSpreadPct
            val last = first + floatingRateTrendAnnualPct * tenureMonths / 12.0
            if (floatingResetIntervalMonths !in 1..FinancialLimits.MONTHS ||
                !first.isFinite() || !last.isFinite() || max(first, last) > FinancialLimits.RATE ||
                kotlin.math.abs(floatingRateTrendAnnualPct) > FinancialLimits.RATE) return invalid("rate")
        }
        val initialPrincipalCents = (principal.toBigDecimal() - downPayment.toBigDecimal())
            .max(BigDecimal.ZERO).movePointRight(2).setScale(0, RoundingMode.HALF_UP).longValueExact()
        val netPrincipal = fromCents(initialPrincipalCents)
        if (initialPrincipalCents <= 0L || tenureMonths <= 0) {
            return AmortizationSummary(
                periodicPayment = 0.0,
                totalPayments = 0.0,
                totalInterest = 0.0,
                schedule = emptyList(),
                frequency = frequency
            )
        }

        // A month has frequency.periodsPerYear ticks and a regular period has 12.
        val ticks = tenureMonths * frequency.periodsPerYear
        val graceTicks = if (hasGracePeriod) graceTenureMonths * frequency.periodsPerYear else 0
        if (ticks % 12 != 0 || graceTicks % 12 != 0 || graceTicks == ticks) {
            return fractionalSchedule(initialPrincipalCents, ticks, graceTicks, frequency, scheme,
                graceInterestRatePct, if (graceTicks > 0) postGraceInterestRatePct else annualInterestRatePct,
                customGracePeriodicPayment, customPeriodicPayment, isFloatingRate,
                floatingBenchmarkRatePct, floatingSpreadPct, floatingResetIntervalMonths, floatingRateTrendAnnualPct)
        }
        val totalPeriods = ticks / 12
        val rateDenominator = (100 * frequency.periodsPerYear).toBigDecimal()
        // Round once, in minor units, including exact half-cent ties.
        fun accrued(balanceCents: Long, annualPct: BigDecimal): Long =
            (balanceCents.toBigDecimal() * annualPct)
                .divide(rateDenominator, 0, RoundingMode.HALF_UP).longValueExact()

        val targetCents = toCents(customPeriodicPayment ?: 0.0)
        fun scheduledCents(balance: Long, rate: BigDecimal, periods: Int, interest: Long): Long =
            if (scheme == AmortizationScheme.DIFFERENTIATED) {
                interest + balance.toBigDecimal().divide(periods.toBigDecimal(), 0, RoundingMode.HALF_UP).longValueExact()
            } else annuityCents(balance, rate, periods, rateDenominator)

        // --- 1. FLOATING RATE ENGINE ---
        if (isFloatingRate) {
            val initialRate = (floatingBenchmarkRatePct.toBigDecimal() + floatingSpreadPct.toBigDecimal()).max(BigDecimal.ZERO)
            var currentAnnualRate = initialRate
            val resetIntervalPeriods = max(1, kotlin.math.round((floatingResetIntervalMonths / 12.0) * frequency.periodsPerYear).toInt())
            fun resetRate(period: Int) = rateAtReset(initialRate, floatingRateTrendAnnualPct,
                ((period - 1) / resetIntervalPeriods) * floatingResetIntervalMonths)

            var remainingCents = initialPrincipalCents
            val schedule = mutableListOf<AmortizationRow>()
            var sumInterestCents = 0L
            var sumPaymentCents = 0L
            var sumRates = 0.0
            var period = 1

            val hasPrepayment = targetCents > 0L

            while (remainingCents > 0L && period <= totalPeriods) {
                if (period > 1 && (period - 1) % resetIntervalPeriods == 0) {
                    currentAnnualRate = resetRate(period)
                }
                sumRates += currentAnnualRate.toDouble()
                val interestCents = accrued(remainingCents, currentAnnualRate)
                val minimum = scheduledCents(remainingCents, currentAnnualRate, totalPeriods - period + 1, interestCents)
                val rawPrincipalCents = (maxOf(minimum, targetCents) - interestCents).coerceAtLeast(0L)

                val principalCents = if (period == totalPeriods || rawPrincipalCents >= remainingCents) {
                    remainingCents
                } else {
                    rawPrincipalCents
                }
                val paymentCents = principalCents + interestCents
                remainingCents -= principalCents
                sumInterestCents += interestCents
                sumPaymentCents += paymentCents

                schedule.add(
                    AmortizationRow(
                        period = period,
                        payment = fromCents(paymentCents),
                        principal = fromCents(principalCents),
                        interest = fromCents(interestCents),
                        remainingBalance = fromCents(remainingCents),
                        isGracePeriod = false,
                        rateAppliedPct = roundTwoDecimals(currentAnnualRate.toDouble())
                    )
                )
                period++
            }

            val accumulatedInterest = fromCents(sumInterestCents)
            val totalPayments = fromCents(sumPaymentCents)
            val actualPeriods = schedule.size
            var baselinePeriods = actualPeriods
            var baselineInterestCents = sumInterestCents
            if (hasPrepayment) {
                var baseRate = initialRate
                var baseRemCents = initialPrincipalCents
                var baseIntCents = 0L
                for (p in 1..totalPeriods) {
                    if (baseRemCents <= 0L) break
                    baselinePeriods = p
                    if (p > 1 && (p - 1) % resetIntervalPeriods == 0) {
                        baseRate = resetRate(p)
                    }
                    val intCents = accrued(baseRemCents, baseRate)
                    val minimum = scheduledCents(baseRemCents, baseRate, totalPeriods - p + 1, intCents)
                    val rawPrincCents = (minimum - intCents).coerceAtLeast(0L)
                    val princCents = if (p == totalPeriods || rawPrincCents >= baseRemCents) baseRemCents else rawPrincCents
                    baseRemCents -= princCents
                    baseIntCents += intCents
                }
                baselineInterestCents = baseIntCents
            }
            val periodsSaved = max(0, baselinePeriods - actualPeriods)
            val interestSaved = if (hasPrepayment) fromCents(max(0L, baselineInterestCents - sumInterestCents)) else 0.0
            val (trueApr, trueEar) = calculateIrr(netPrincipal, schedule.map { it.payment }, frequency.periodsPerYear)
            val avgRate = if (actualPeriods > 0) sumRates / actualPeriods else currentAnnualRate.toDouble()
            val firstRowPmt = schedule.first().payment
            val lastRowPmt = schedule.last().payment

            return AmortizationSummary(
                periodicPayment = firstRowPmt,
                totalPayments = totalPayments,
                totalInterest = accumulatedInterest,
                schedule = schedule,
                frequency = frequency,
                hasGracePeriod = false,
                gracePeriodsCount = 0,
                gracePeriodicPayment = 0.0,
                postGracePeriodicPayment = firstRowPmt,
                graceInterestRatePct = 0.0,
                postGraceInterestRatePct = roundTwoDecimals(currentAnnualRate.toDouble()),
                totalGracePayments = 0.0,
                totalPostGracePayments = totalPayments,
                isFloatingRate = true,
                floatingBenchmarkRatePct = floatingBenchmarkRatePct,
                floatingSpreadPct = floatingSpreadPct,
                effectiveAverageRatePct = roundTwoDecimals(avgRate),
                customPayment = customPeriodicPayment,
                isAccelerated = periodsSaved > 0 || interestSaved > 0.0,
                acceleratedPeriods = actualPeriods,
                periodsSaved = periodsSaved,
                interestSaved = interestSaved,
                scheme = scheme,
                firstPeriodicPayment = firstRowPmt,
                lastPeriodicPayment = lastRowPmt,
                trueEffectiveAprPct = trueApr,
                effectiveAnnualRatePct = trueEar
            )
        }

        // --- 2. FIXED RATE / GRACE PERIOD CALCULATION ---
        val isGraceActive = hasGracePeriod && graceTenureMonths > 0
        val calculatedGracePeriods = graceTicks / 12

        // Single-tier fixed rate. The contractual principal share stays fixed even
        // after extra payments. Compare the target with each row's own minimum.
        if (!isGraceActive || calculatedGracePeriods <= 0) {
            val annualRate = annualInterestRatePct.toBigDecimal()
            val differentiated = scheme == AmortizationScheme.DIFFERENTIATED
            val installment = annuityCents(initialPrincipalCents,
                if (differentiated) BigDecimal.ZERO else annualRate, totalPeriods, rateDenominator)
            fun minimum(interest: Long) = if (differentiated) installment + interest else installment
            // A rounded installment can retire the balance before contractual maturity.
            // Compare against the actual number of dues without a custom payment.
            var baselinePeriods = 0
            var baselineInterestCents = 0L
            var baseRemCents = initialPrincipalCents
            if (targetCents > 0) {
                for (p in 1..totalPeriods) {
                    if (baseRemCents <= 0L) break
                    baselinePeriods = p
                    val interest = accrued(baseRemCents, annualRate)
                    baselineInterestCents += interest
                    baseRemCents -= (minimum(interest) - interest).coerceIn(0L, baseRemCents)
                }
            }

            var remainingCents = initialPrincipalCents
            val schedule = mutableListOf<AmortizationRow>()
            var sumInterestCents = 0L
            var sumPaymentCents = 0L
            var period = 1
            val maxPeriods = totalPeriods

            while (remainingCents > 0L && period <= maxPeriods) {
                val interestCents = accrued(remainingCents, annualRate)
                val due = minimum(interestCents)
                val rawPrincipalCents = (maxOf(due, targetCents) - interestCents).coerceAtLeast(0L)

                val principalCents = if (period == maxPeriods || rawPrincipalCents >= remainingCents) {
                    remainingCents
                } else {
                    rawPrincipalCents
                }
                val paymentCents = principalCents + interestCents
                remainingCents -= principalCents
                sumInterestCents += interestCents
                sumPaymentCents += paymentCents

                schedule.add(
                    AmortizationRow(
                        period = period,
                        payment = fromCents(paymentCents),
                        principal = fromCents(principalCents),
                        interest = fromCents(interestCents),
                        remainingBalance = fromCents(remainingCents),
                        isGracePeriod = false,
                        rateAppliedPct = annualInterestRatePct
                    )
                )
                period++
            }

            val accumulatedInterest = fromCents(sumInterestCents)
            val totalPayments = fromCents(sumPaymentCents)
            val actualPeriods = schedule.size
            val periodsSaved = max(0, baselinePeriods - actualPeriods)
            val interestSaved = fromCents(max(0L, baselineInterestCents - sumInterestCents))
            val (trueApr, trueEar) = calculateIrr(netPrincipal, schedule.map { it.payment }, frequency.periodsPerYear)
            val firstRowPmt = schedule.first().payment
            val lastRowPmt = schedule.last().payment

            return AmortizationSummary(
                periodicPayment = firstRowPmt,
                totalPayments = totalPayments,
                totalInterest = accumulatedInterest,
                schedule = schedule,
                frequency = frequency,
                hasGracePeriod = false,
                gracePeriodsCount = 0,
                gracePeriodicPayment = 0.0,
                postGracePeriodicPayment = firstRowPmt,
                graceInterestRatePct = 0.0,
                postGraceInterestRatePct = annualInterestRatePct,
                totalGracePayments = 0.0,
                totalPostGracePayments = totalPayments,
                isFloatingRate = false,
                effectiveAverageRatePct = annualInterestRatePct,
                customPayment = customPeriodicPayment,
                isAccelerated = periodsSaved > 0 || interestSaved > 0.0,
                acceleratedPeriods = actualPeriods,
                periodsSaved = periodsSaved,
                interestSaved = interestSaved,
                scheme = scheme,
                firstPeriodicPayment = firstRowPmt,
                lastPeriodicPayment = lastRowPmt,
                trueEffectiveAprPct = trueApr,
                effectiveAnnualRatePct = trueEar
            )
        }

        // --- TWO-TIER / GRACE PERIOD CALCULATION ---
        val graceRate = graceInterestRatePct.toBigDecimal()
        val postGraceRate = postGraceInterestRatePct.toBigDecimal()
        val graceTargetCents = toCents(customGracePeriodicPayment ?: 0.0)
        val hasCustomPayment = graceTargetCents > 0 || targetCents > 0
        var baselinePeriods = 0
        var baselineInterestCents = 0L
        if (hasCustomPayment) {
            var balance = initialPrincipalCents
            for (p in 1..totalPeriods) {
                if (balance == 0L) break
                baselinePeriods = p
                val inGrace = p <= calculatedGracePeriods
                val rate = if (inGrace) graceRate else postGraceRate
                val interest = accrued(balance, rate)
                baselineInterestCents += interest
                if (!inGrace) {
                    val minimum = scheduledCents(balance, rate, totalPeriods - p + 1, interest)
                    balance -= (minimum - interest).coerceIn(0L, balance)
                }
            }
        }

        var remainingCents = initialPrincipalCents
        val schedule = mutableListOf<AmortizationRow>()
        var sumInterestCents = 0L
        var sumGracePaidCents = 0L
        var sumPostGracePaidCents = 0L
        var period = 1

        while (remainingCents > 0L && period <= totalPeriods) {
            val isGrace = period <= calculatedGracePeriods
            val appliedRatePct = if (isGrace) graceRate else postGraceRate

            val interestCents = accrued(remainingCents, appliedRatePct)
            val minimum = if (isGrace) interestCents else
                scheduledCents(remainingCents, appliedRatePct, totalPeriods - period + 1, interestCents)
            val target = if (isGrace) graceTargetCents else targetCents
            val principalCents = if (period == totalPeriods) remainingCents else
                (maxOf(minimum, target) - interestCents).coerceIn(0L, remainingCents)
            val paymentCents = principalCents + interestCents
            remainingCents -= principalCents
            if (isGrace) sumGracePaidCents += paymentCents else sumPostGracePaidCents += paymentCents

            sumInterestCents += interestCents

            schedule.add(
                AmortizationRow(
                    period = period,
                    payment = fromCents(paymentCents),
                    principal = fromCents(principalCents),
                    interest = fromCents(interestCents),
                    remainingBalance = fromCents(remainingCents),
                    isGracePeriod = isGrace,
                    rateAppliedPct = appliedRatePct.toDouble()
                )
            )
            period++
        }

        val accumulatedInterest = fromCents(sumInterestCents)
        val totalGracePaid = fromCents(sumGracePaidCents)
        val totalPostGracePaid = fromCents(sumPostGracePaidCents)
        val totalPayments = fromCents(sumGracePaidCents + sumPostGracePaidCents)
        val actualPeriods = schedule.size
        val periodsSaved = max(0, baselinePeriods - actualPeriods)
        val interestSaved = if (hasCustomPayment) fromCents(max(0L, baselineInterestCents - sumInterestCents)) else 0.0
        val isAccelerated = periodsSaved > 0 || interestSaved > 0.0

        val (trueApr, trueEar) = calculateIrr(netPrincipal, schedule.map { it.payment }, frequency.periodsPerYear)
        val firstRowPmt = schedule.first().payment
        val lastRowPmt = schedule.last().payment

        val firstPostGracePayment = schedule.firstOrNull { !it.isGracePeriod }?.payment
        return AmortizationSummary(
            periodicPayment = firstRowPmt,
            totalPayments = totalPayments,
            totalInterest = accumulatedInterest,
            schedule = schedule,
            frequency = frequency,
            hasGracePeriod = true,
            gracePeriodsCount = schedule.count { it.isGracePeriod },
            gracePeriodicPayment = firstRowPmt,
            postGracePeriodicPayment = firstPostGracePayment ?: 0.0,
            graceInterestRatePct = graceInterestRatePct,
            postGraceInterestRatePct = postGraceInterestRatePct,
            totalGracePayments = totalGracePaid,
            totalPostGracePayments = totalPostGracePaid,
            isFloatingRate = false,
            effectiveAverageRatePct = trueApr,
            customPayment = customPeriodicPayment,
            isAccelerated = isAccelerated,
            acceleratedPeriods = actualPeriods,
            periodsSaved = periodsSaved,
            interestSaved = interestSaved,
            scheme = scheme,
            firstPeriodicPayment = firstRowPmt,
            lastPeriodicPayment = lastRowPmt,
            trueEffectiveAprPct = trueApr,
            effectiveAnnualRatePct = trueEar
        )
    }

    private fun roundTwoDecimals(value: Double): Double {
        if (!value.isFinite()) return 0.0
        return BigDecimal.valueOf(value).setScale(2, RoundingMode.HALF_UP).toDouble()
    }

    /**
     * Financial & mathematical evaluation of Credit Prolongation / Restructuring:
     * Compares original tenure vs prolonged tenure (month-to-month, week-to-week, etc.)
     * Measures installment cashflow relief vs cumulative additional interest burden.
     */
    fun analyzeProlongation(
        principal: Double,
        downPayment: Double = 0.0,
        originalTenureMonths: Int,
        prolongedTenureMonths: Int,
        annualInterestRatePct: Double,
        prolongedInterestRatePct: Double = annualInterestRatePct,
        frequency: PaymentFrequency = PaymentFrequency.MONTHLY,
        scheme: AmortizationScheme = AmortizationScheme.ANNUITY
    ): CreditProlongationAnalysis {
        val orig = calculate(
            principal = principal,
            annualInterestRatePct = annualInterestRatePct,
            tenureMonths = originalTenureMonths,
            downPayment = downPayment,
            frequency = frequency,
            scheme = scheme
        )
        val prolonged = calculate(
            principal = principal,
            annualInterestRatePct = prolongedInterestRatePct,
            tenureMonths = prolongedTenureMonths,
            downPayment = downPayment,
            frequency = frequency,
            scheme = scheme
        )

        val paymentRelief = max(0.0, orig.periodicPayment - prolonged.periodicPayment)
        val paymentReliefPct = if (orig.periodicPayment > 0.0) (paymentRelief / orig.periodicPayment) * 100.0 else 0.0

        val extraInterest = max(0.0, prolonged.totalInterest - orig.totalInterest)
        val interestIncreasePct = if (orig.totalInterest > 0.0) (extraInterest / orig.totalInterest) * 100.0 else 0.0

        return CreditProlongationAnalysis(
            originalTenureMonths = max(1, originalTenureMonths),
            prolongedTenureMonths = max(1, prolongedTenureMonths),
            extensionMonths = max(0, prolongedTenureMonths - originalTenureMonths),
            frequency = frequency,
            principal = roundTwoDecimals(max(0.0, principal - downPayment)),
            annualRatePct = roundTwoDecimals(annualInterestRatePct),
            prolongedRatePct = roundTwoDecimals(prolongedInterestRatePct),
            originalPeriodicPayment = orig.periodicPayment,
            prolongedPeriodicPayment = prolonged.periodicPayment,
            periodicPaymentRelief = roundTwoDecimals(paymentRelief),
            periodicPaymentReliefPct = roundTwoDecimals(paymentReliefPct),
            originalTotalInterest = orig.totalInterest,
            prolongedTotalInterest = prolonged.totalInterest,
            additionalInterestCost = roundTwoDecimals(extraInterest),
            interestCostIncreasePct = roundTwoDecimals(interestIncreasePct),
            originalTotalRepayments = orig.totalPayments,
            prolongedTotalRepayments = prolonged.totalPayments
        )
    }
}

data class CreditProlongationAnalysis(
    val originalTenureMonths: Int,
    val prolongedTenureMonths: Int,
    val extensionMonths: Int,
    val frequency: PaymentFrequency,
    val principal: Double,
    val annualRatePct: Double,
    val prolongedRatePct: Double,
    val originalPeriodicPayment: Double,
    val prolongedPeriodicPayment: Double,
    val periodicPaymentRelief: Double,
    val periodicPaymentReliefPct: Double,
    val originalTotalInterest: Double,
    val prolongedTotalInterest: Double,
    val additionalInterestCost: Double,
    val interestCostIncreasePct: Double,
    val originalTotalRepayments: Double,
    val prolongedTotalRepayments: Double
)
