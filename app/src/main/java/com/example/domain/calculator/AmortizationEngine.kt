package com.example.domain.calculator

import com.example.data.model.AmortizationRow
import com.example.data.model.AmortizationScheme
import com.example.data.model.AmortizationSummary
import com.example.data.model.PaymentFrequency
import java.math.BigDecimal
import java.math.RoundingMode
import kotlin.math.max
import kotlin.math.pow

object AmortizationEngine {

    private fun toCents(value: Double): Long {
        if (!value.isFinite()) return 0L
        return BigDecimal.valueOf(value)
            .movePointRight(2)
            .setScale(0, RoundingMode.HALF_UP)
            .longValueExact()
    }

    private fun fromCents(cents: Long): Double = cents / 100.0

    /**
     * Solves the true Actuarial Internal Rate of Return (IRR / ПСК / Effective APR)
     * and compounded Effective Annual Rate (EAR) from exact cash flows using Bisection.
     * Cash flow at t=0: +principal
     * Cash flow at t=1..N: -payment_t
     * Equation: principal - \sum_{t=1}^N payment_t / (1 + r)^t = 0
     */
    fun calculateIrr(principal: Double, payments: List<Double>, periodsPerYear: Int): Pair<Double, Double> {
        if (principal <= 0.0 || payments.isEmpty()) return Pair(0.0, 0.0)
        val totalPayments = payments.sum()
        if (totalPayments <= principal) return Pair(0.0, 0.0)

        var low = 0.0
        var high = 5.0 // up to 500% periodic rate
        var periodicRate = 0.0

        for (iter in 0 until 40) {
            val mid = (low + high) / 2.0
            var npv = principal
            var discountFactor = 1.0
            val factorStep = 1.0 + mid

            for (payment in payments) {
                discountFactor *= factorStep
                npv -= payment / discountFactor
            }

            if (npv > 0.0) {
                high = mid
            } else {
                low = mid
            }
            periodicRate = mid
        }

        val nominalApr = roundTwoDecimals(periodicRate * periodsPerYear * 100.0)
        val compoundEar = roundTwoDecimals(((1.0 + periodicRate).pow(periodsPerYear.toDouble()) - 1.0) * 100.0)
        return Pair(nominalApr, compoundEar)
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
        fun accrued(balanceCents: Long, annualPct: Double): Long =
            (balanceCents.toBigDecimal() * annualPct.toBigDecimal())
                .divide(rateDenominator, 0, RoundingMode.HALF_UP).longValueExact()

        // --- 1. FLOATING RATE ENGINE (Плавающая ставка: бенчмарк + спред с пересмотром) ---
        if (isFloatingRate) {
            var currentAnnualRate = max(0.0, floatingBenchmarkRatePct + floatingSpreadPct)
            val resetIntervalPeriods = max(1, kotlin.math.round((floatingResetIntervalMonths / 12.0) * frequency.periodsPerYear).toInt())
            val trendPerReset = floatingRateTrendAnnualPct * (floatingResetIntervalMonths / 12.0)

            var remainingCents = initialPrincipalCents
            val schedule = mutableListOf<AmortizationRow>()
            var sumInterestCents = 0L
            var sumPaymentCents = 0L
            var sumRates = 0.0
            var firstStandardPayment = 0.0
            var period = 1

            val hasPrepayment = customPeriodicPayment != null && customPeriodicPayment > 0.0

            while (remainingCents > 0L && period <= totalPeriods) {
                val balance = fromCents(remainingCents)
                if (period > 1 && (period - 1) % resetIntervalPeriods == 0) {
                    currentAnnualRate = max(0.0, currentAnnualRate + trendPerReset)
                }
                val periodicRate = (currentAnnualRate / 100.0) / frequency.periodsPerYear
                sumRates += currentAnnualRate

                val remainingPeriods = totalPeriods - period + 1
                val standardPeriodicPayment = if (scheme == AmortizationScheme.DIFFERENTIATED) {
                    val basePrincipalPart = balance / remainingPeriods
                    val interestPart = if (periodicRate > 0.0) balance * periodicRate else 0.0
                    basePrincipalPart + interestPart
                } else {
                    if (periodicRate <= 0.000001) {
                        balance / remainingPeriods
                    } else {
                        val factor = (1.0 + periodicRate).pow(remainingPeriods.toDouble())
                        balance * (periodicRate * factor) / (factor - 1.0)
                    }
                }

                if (period == 1) firstStandardPayment = standardPeriodicPayment

                val interestCents = accrued(remainingCents, currentAnnualRate)
                val targetPayment = if (hasPrepayment) maxOf(standardPeriodicPayment, customPeriodicPayment!!) else standardPeriodicPayment
                val rawPrincipalCents = toCents(targetPayment - fromCents(interestCents)).coerceAtLeast(0L)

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
                        rateAppliedPct = roundTwoDecimals(currentAnnualRate)
                    )
                )
                period++
            }

            val accumulatedInterest = fromCents(sumInterestCents)
            val totalPayments = fromCents(sumPaymentCents)
            val actualPeriods = schedule.size
            val periodsSaved = if (hasPrepayment) max(0, totalPeriods - actualPeriods) else 0
            var baselineInterestCents = sumInterestCents
            if (hasPrepayment) {
                var baseRate = max(0.0, floatingBenchmarkRatePct + floatingSpreadPct)
                var baseRemCents = initialPrincipalCents
                var baseIntCents = 0L
                for (p in 1..totalPeriods) {
                    if (baseRemCents <= 0L) break
                    val baseBal = fromCents(baseRemCents)
                    if (p > 1 && (p - 1) % resetIntervalPeriods == 0) {
                        baseRate = max(0.0, baseRate + trendPerReset)
                    }
                    val pRate = (baseRate / 100.0) / frequency.periodsPerYear
                    val rem = totalPeriods - p + 1
                    val schedPmt = if (scheme == AmortizationScheme.DIFFERENTIATED) {
                        (baseBal / rem) + (if (pRate > 0.0) baseBal * pRate else 0.0)
                    } else if (pRate <= 0.000001) {
                        baseBal / rem
                    } else {
                        val factor = (1.0 + pRate).pow(rem.toDouble())
                        baseBal * (pRate * factor) / (factor - 1.0)
                    }
                    val intCents = accrued(baseRemCents, baseRate)
                    val rawPrincCents = toCents(schedPmt - fromCents(intCents)).coerceAtLeast(0L)
                    val princCents = if (p == totalPeriods || rawPrincCents >= baseRemCents) baseRemCents else rawPrincCents
                    baseRemCents -= princCents
                    baseIntCents += intCents
                }
                baselineInterestCents = baseIntCents
            }
            val interestSaved = if (hasPrepayment) fromCents(max(0L, baselineInterestCents - sumInterestCents)) else 0.0
            val (trueApr, trueEar) = calculateIrr(netPrincipal, schedule.map { it.payment }, frequency.periodsPerYear)
            val avgRate = if (actualPeriods > 0) sumRates / actualPeriods else currentAnnualRate
            val firstRowPmt = schedule.firstOrNull()?.payment ?: roundTwoDecimals(firstStandardPayment)
            val lastRowPmt = schedule.lastOrNull()?.payment ?: 0.0

            return AmortizationSummary(
                periodicPayment = roundTwoDecimals(firstStandardPayment),
                totalPayments = totalPayments,
                totalInterest = accumulatedInterest,
                schedule = schedule,
                frequency = frequency,
                hasGracePeriod = false,
                gracePeriodsCount = 0,
                gracePeriodicPayment = 0.0,
                postGracePeriodicPayment = roundTwoDecimals(firstStandardPayment),
                graceInterestRatePct = 0.0,
                postGraceInterestRatePct = roundTwoDecimals(currentAnnualRate),
                totalGracePayments = 0.0,
                totalPostGracePayments = totalPayments,
                isFloatingRate = true,
                floatingBenchmarkRatePct = floatingBenchmarkRatePct,
                floatingSpreadPct = floatingSpreadPct,
                effectiveAverageRatePct = roundTwoDecimals(avgRate),
                customPayment = customPeriodicPayment,
                isAccelerated = hasPrepayment && (periodsSaved > 0 || interestSaved > 0.5),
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
        val postGracePeriods = totalPeriods - calculatedGracePeriods

        val standardPeriodicRate = (annualInterestRatePct / 100.0) / frequency.periodsPerYear
        val gracePeriodicRate = (graceInterestRatePct / 100.0) / frequency.periodsPerYear
        val postGracePeriodicRate = (postGraceInterestRatePct / 100.0) / frequency.periodsPerYear

        // Single-tier fixed rate calculation
        if (!isGraceActive || calculatedGracePeriods <= 0) {
            val standardPaymentAnnuity = if (standardPeriodicRate <= 0.000001) {
                netPrincipal / totalPeriods
            } else {
                val factor = (1.0 + standardPeriodicRate).pow(totalPeriods.toDouble())
                netPrincipal * (standardPeriodicRate * factor) / (factor - 1.0)
            }
            val basePrincipalChunk = netPrincipal / totalPeriods

            // Calculate standard baseline interest (without prepayment) according to scheme
            var baselineInterestCents = 0L
            var baseRemCents = initialPrincipalCents
            var baselineFirstPayment = 0.0
            for (p in 1..totalPeriods) {
                if (baseRemCents <= 0L) break
                val intCents = accrued(baseRemCents, annualInterestRatePct)
                val targetPmt = if (scheme == AmortizationScheme.DIFFERENTIATED) {
                    basePrincipalChunk + fromCents(intCents)
                } else {
                    standardPaymentAnnuity
                }
                val rawPrincCents = if (scheme == AmortizationScheme.DIFFERENTIATED) {
                    toCents(basePrincipalChunk)
                } else {
                    toCents(targetPmt - fromCents(intCents)).coerceAtLeast(0L)
                }
                val princCents = if (p == totalPeriods || rawPrincCents >= baseRemCents) baseRemCents else rawPrincCents
                baseRemCents -= princCents
                baselineInterestCents += intCents
                if (p == 1) baselineFirstPayment = fromCents(princCents + intCents)
            }

            val requiredMinPayment = if (scheme == AmortizationScheme.DIFFERENTIATED) baselineFirstPayment else standardPaymentAnnuity
            val isAccelerated = customPeriodicPayment != null && customPeriodicPayment > requiredMinPayment

            var remainingCents = initialPrincipalCents
            val schedule = mutableListOf<AmortizationRow>()
            var sumInterestCents = 0L
            var sumPaymentCents = 0L
            var period = 1
            val maxPeriods = totalPeriods

            while (remainingCents > 0L && period <= maxPeriods) {
                val interestCents = accrued(remainingCents, annualInterestRatePct)
                val standardScheduledPayment = if (scheme == AmortizationScheme.DIFFERENTIATED) {
                    basePrincipalChunk + fromCents(interestCents)
                } else {
                    standardPaymentAnnuity
                }

                val targetPayment = if (isAccelerated) customPeriodicPayment!! else standardScheduledPayment
                val rawPrincipalCents = if (!isAccelerated && scheme == AmortizationScheme.DIFFERENTIATED) {
                    toCents(basePrincipalChunk)
                } else {
                    toCents(targetPayment - fromCents(interestCents)).coerceAtLeast(0L)
                }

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
            val periodsSaved = if (isAccelerated) max(0, totalPeriods - actualPeriods) else 0
            val interestSaved = if (isAccelerated) fromCents(max(0L, baselineInterestCents - sumInterestCents)) else 0.0
            val (trueApr, trueEar) = calculateIrr(netPrincipal, schedule.map { it.payment }, frequency.periodsPerYear)
            val firstRowPmt = schedule.firstOrNull()?.payment ?: 0.0
            val lastRowPmt = schedule.lastOrNull()?.payment ?: 0.0

            return AmortizationSummary(
                periodicPayment = roundTwoDecimals(if (isAccelerated) customPeriodicPayment!! else (if (scheme == AmortizationScheme.DIFFERENTIATED) firstRowPmt else standardPaymentAnnuity)),
                totalPayments = totalPayments,
                totalInterest = accumulatedInterest,
                schedule = schedule,
                frequency = frequency,
                hasGracePeriod = false,
                gracePeriodsCount = 0,
                gracePeriodicPayment = 0.0,
                postGracePeriodicPayment = roundTwoDecimals(if (scheme == AmortizationScheme.DIFFERENTIATED) firstRowPmt else standardPaymentAnnuity),
                graceInterestRatePct = 0.0,
                postGraceInterestRatePct = annualInterestRatePct,
                totalGracePayments = 0.0,
                totalPostGracePayments = totalPayments,
                isFloatingRate = false,
                effectiveAverageRatePct = annualInterestRatePct,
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

        // --- TWO-TIER / GRACE PERIOD CALCULATION ---
        val standardPostGracePaymentAnnuity = if (postGracePeriodicRate <= 0.000001) {
            netPrincipal / postGracePeriods
        } else {
            val factor = (1.0 + postGracePeriodicRate).pow(postGracePeriods.toDouble())
            netPrincipal * (postGracePeriodicRate * factor) / (factor - 1.0)
        }
        val basePostGracePrincipalChunk = netPrincipal / postGracePeriods

        // Calculate baseline standard interest for comparison
        var baselineInterestCents = 0L
        var baseRemCents = initialPrincipalCents
        for (p in 1..totalPeriods) {
            if (baseRemCents <= 0L) break
            val isG = p <= calculatedGracePeriods
            val intCents = accrued(baseRemCents, if (isG) graceInterestRatePct else postGraceInterestRatePct)
            val princCents = if (isG) {
                0L
            } else {
                val raw = if (scheme == AmortizationScheme.DIFFERENTIATED) {
                    toCents(basePostGracePrincipalChunk)
                } else {
                    toCents(standardPostGracePaymentAnnuity - fromCents(intCents)).coerceAtLeast(0L)
                }
                if (p == totalPeriods || raw >= baseRemCents) baseRemCents else raw
            }
            baseRemCents -= princCents
            baselineInterestCents += intCents
        }

        val graceCustom = customGracePeriodicPayment?.takeIf { it.isFinite() && it > 0.0 }
        val postGraceCustom = customPeriodicPayment?.takeIf { it.isFinite() && it > 0.0 }
        val hasCustomPayment = graceCustom != null || postGraceCustom != null

        var remainingCents = initialPrincipalCents
        val schedule = mutableListOf<AmortizationRow>()
        var sumInterestCents = 0L
        var sumGracePaidCents = 0L
        var sumPostGracePaidCents = 0L
        var period = 1

        while (remainingCents > 0L && period <= totalPeriods) {
            val balance = fromCents(remainingCents)
            val isGrace = period <= calculatedGracePeriods
            val appliedRatePct = if (isGrace) graceInterestRatePct else postGraceInterestRatePct
            val activeRate = if (isGrace) gracePeriodicRate else postGracePeriodicRate

            val interestCents = accrued(remainingCents, appliedRatePct)
            val principalCents: Long
            val paymentCents: Long

            if (isGrace) {
                val interestFloat = fromCents(interestCents)
                if (graceCustom != null && graceCustom > interestFloat) {
                    val excessCents = toCents(graceCustom - interestFloat).coerceAtLeast(0L)
                    principalCents = if (period == totalPeriods || excessCents >= remainingCents) {
                        remainingCents
                    } else {
                        excessCents
                    }
                } else {
                    principalCents = if (period == totalPeriods) remainingCents else 0L
                }
                paymentCents = principalCents + interestCents
                remainingCents -= principalCents
                sumGracePaidCents += paymentCents
            } else {
                val remainingPostGrace = totalPeriods - period + 1
                val standardPostGraceScheduled = if (scheme == AmortizationScheme.DIFFERENTIATED) {
                    (balance / remainingPostGrace) + fromCents(interestCents)
                } else {
                    if (activeRate <= 0.000001) balance / remainingPostGrace
                    else {
                        val factor = (1.0 + activeRate).pow(remainingPostGrace.toDouble())
                        balance * (activeRate * factor) / (factor - 1.0)
                    }
                }
                val targetPayment = postGraceCustom?.let { maxOf(standardPostGraceScheduled, it) } ?: standardPostGraceScheduled
                val rawPrincipalCents = toCents(targetPayment - fromCents(interestCents)).coerceAtLeast(0L)
                principalCents = if (period == totalPeriods || rawPrincipalCents >= remainingCents) {
                    remainingCents
                } else {
                    rawPrincipalCents
                }
                paymentCents = principalCents + interestCents
                remainingCents -= principalCents
                sumPostGracePaidCents += paymentCents
            }

            sumInterestCents += interestCents

            schedule.add(
                AmortizationRow(
                    period = period,
                    payment = fromCents(paymentCents),
                    principal = fromCents(principalCents),
                    interest = fromCents(interestCents),
                    remainingBalance = fromCents(remainingCents),
                    isGracePeriod = isGrace,
                    rateAppliedPct = appliedRatePct
                )
            )
            period++
        }

        val accumulatedInterest = fromCents(sumInterestCents)
        val totalGracePaid = fromCents(sumGracePaidCents)
        val totalPostGracePaid = fromCents(sumPostGracePaidCents)
        val totalPayments = fromCents(sumGracePaidCents + sumPostGracePaidCents)
        val actualPeriods = schedule.size
        val periodsSaved = if (hasCustomPayment) max(0, totalPeriods - actualPeriods) else 0
        val interestSaved = if (hasCustomPayment) fromCents(max(0L, baselineInterestCents - sumInterestCents)) else 0.0
        val isAccelerated = hasCustomPayment && (periodsSaved > 0 || interestSaved > 0.5)

        val (trueApr, trueEar) = calculateIrr(netPrincipal, schedule.map { it.payment }, frequency.periodsPerYear)
        val firstRowPmt = schedule.firstOrNull()?.payment ?: 0.0
        val lastRowPmt = schedule.lastOrNull()?.payment ?: 0.0

        val firstPostGracePayment = schedule.firstOrNull { !it.isGracePeriod }?.payment
        return AmortizationSummary(
            periodicPayment = firstPostGracePayment ?: firstRowPmt,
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
