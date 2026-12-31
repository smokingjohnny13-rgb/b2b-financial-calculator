package com.example.domain.calculator

import kotlin.math.max
import kotlin.math.pow
import kotlin.math.round

data class MonthlyForecastPoint(
    val month: Int,
    val activeCustomers: Double,
    val revenue: Double,
    val grossProfit: Double,
    val netCashflow: Double,
    val cumulativeProfit: Double,
    val isPaybackAchieved: Boolean
)

enum class CacPaybackStatus { NO_FORECAST, NO_INVESTMENT, NOT_RECOVERED, IMMEDIATE, RECOVERED }

data class RoiPnlForecast(
    val cohortSize: Int,
    val cac: Double,
    val ltv: Double?,
    val churnRatePct: Double,
    val arpu: Double,
    val grossMarginPct: Double,
    val totalCacInvestment: Double,
    val total12MonthRevenue: Double,
    val total12MonthGrossProfit: Double,
    val total12MonthOpex: Double,
    val total12MonthNetProfit: Double,
    val roi12MonthPct: Double?,
    val paybackMonth: Double?,
    val customerRetention12MoPct: Double,
    val monthlyPoints: List<MonthlyForecastPoint>
) {
    val paybackStatus: CacPaybackStatus get() = when {
        monthlyPoints.isEmpty() -> CacPaybackStatus.NO_FORECAST
        totalCacInvestment == 0.0 -> CacPaybackStatus.NO_INVESTMENT
        paybackMonth == null -> CacPaybackStatus.NOT_RECOVERED
        paybackMonth == 0.0 -> CacPaybackStatus.IMMEDIATE
        else -> CacPaybackStatus.RECOVERED
    }
}

object RoiForecastEngine {

    private fun r2(value: Double): Double = round(value * 100.0) / 100.0

    /**
     * Forecasts cohort net profit and ROI over a 12-month period based on CAC, LTV, and Churn rates.
     */
    fun calculate12MonthForecast(
        cohortSize: Int = 0,
        cac: Double = 0.0,
        ltv: Double = 0.0,
        churnRatePct: Double = 0.0,
        grossMarginPct: Double = 0.0,
        monthlyOpex: Double = 0.0,
        arpu: Double? = null
    ): RoiPnlForecast {
        require(churnRatePct in 0.0..100.0) { "Monthly churn must be in [0,100]%" }
        if (cohortSize > 0 && churnRatePct == 0.0) {
            require(arpu != null && arpu.isFinite() && arpu >= 0.0) { "Zero churn requires monthly ARPU" }
        }
        if (cohortSize <= 0 || (churnRatePct > 0.0 && ltv <= 0.0 && cac <= 0.0 && monthlyOpex <= 0.0)) {
            return RoiPnlForecast(
                cohortSize = max(0, cohortSize),
                cac = r2(max(0.0, cac)),
                ltv = if (churnRatePct == 0.0) null else r2(max(0.0, ltv)),
                churnRatePct = r2(max(0.0, churnRatePct)),
                arpu = 0.0,
                grossMarginPct = r2(max(0.0, grossMarginPct)),
                totalCacInvestment = 0.0,
                total12MonthRevenue = 0.0,
                total12MonthGrossProfit = 0.0,
                total12MonthOpex = 0.0,
                total12MonthNetProfit = 0.0,
                roi12MonthPct = null,
                paybackMonth = null,
                customerRetention12MoPct = 0.0,
                monthlyPoints = emptyList()
            )
        }
        val safeCohort = max(1, cohortSize)
        val safeCac = max(0.0, cac)
        val safeLtv = max(0.0, ltv)
        val safeChurn = churnRatePct / 100.0
        val safeMargin = max(0.0, grossMarginPct) / 100.0
        val safeOpex = max(0.0, monthlyOpex)

        // Derive monthly ARPU from LTV formula: LTV = (ARPU * GrossMargin) / Churn
        // ARPU = (LTV * Churn) / GrossMargin
        val derivedArpu = when {
            churnRatePct == 0.0 -> requireNotNull(arpu)
            safeMargin > 0.0 -> (safeLtv * safeChurn) / safeMargin
            else -> 0.0
        }

        val totalCacInvestment = safeCohort * safeCac

        val monthlyPoints = mutableListOf<MonthlyForecastPoint>()
        var runningCashflow = -totalCacInvestment
        var paybackAchievedMonth: Double? = null
        var totalRev = 0.0
        var totalGrossProfit = 0.0
        var totalOpexCumulative = 0.0

        for (m in 1..12) {
            // Decay curve: Active accounts at month m = N * (1 - churn)^(m-1)
            val activeAccounts = safeCohort * (1.0 - safeChurn).pow((m - 1).toDouble())
            val monthlyRevenue = activeAccounts * derivedArpu
            val monthlyGross = monthlyRevenue * safeMargin
            val monthlyNet = monthlyGross - safeOpex

            val prevCashflow = runningCashflow
            runningCashflow += monthlyNet

            if (totalCacInvestment > 0.0 && paybackAchievedMonth == null && runningCashflow >= 0.0) {
                // Exact linear interpolation for month of payback
                val deficit = -prevCashflow
                val fraction = if (monthlyNet > 0.0) (deficit / monthlyNet).coerceIn(0.0, 1.0) else 0.0
                paybackAchievedMonth = (m - 1) + fraction
            }

            totalRev += monthlyRevenue
            totalGrossProfit += monthlyGross
            totalOpexCumulative += safeOpex

            monthlyPoints.add(
                MonthlyForecastPoint(
                    month = m,
                    activeCustomers = r2(activeAccounts),
                    revenue = r2(monthlyRevenue),
                    grossProfit = r2(monthlyGross),
                    netCashflow = r2(monthlyNet),
                    cumulativeProfit = r2(runningCashflow),
                    isPaybackAchieved = totalCacInvestment > 0.0 && runningCashflow >= 0.0
                )
            )
        }

        val total12MonthNetProfit = runningCashflow // Total cumulative net gain after recovering initial CAC
        val roi12MonthPct = if (totalCacInvestment > 0.0) {
            r2((total12MonthNetProfit / totalCacInvestment) * 100.0)
        } else null

        val customerRetention12MoPct = (1.0 - safeChurn).pow(12.0) * 100.0

        return RoiPnlForecast(
            cohortSize = safeCohort,
            cac = r2(safeCac),
            ltv = if (churnRatePct == 0.0) null else r2(safeLtv),
            churnRatePct = r2(churnRatePct),
            arpu = r2(derivedArpu),
            grossMarginPct = r2(grossMarginPct),
            totalCacInvestment = totalCacInvestment,
            total12MonthRevenue = r2(totalRev),
            total12MonthGrossProfit = r2(totalGrossProfit),
            total12MonthOpex = r2(totalOpexCumulative),
            total12MonthNetProfit = r2(total12MonthNetProfit),
            roi12MonthPct = roi12MonthPct,
            paybackMonth = paybackAchievedMonth,
            customerRetention12MoPct = r2(customerRetention12MoPct),
            monthlyPoints = monthlyPoints
        )
    }
}
