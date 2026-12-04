package com.example.domain.calculator

import java.math.BigDecimal
import java.math.RoundingMode
import kotlin.math.abs
import kotlin.math.max

enum class PlanFactHealthStatus {
    OUTPERFORMING,  // 🟢 План перевыполнен
    ACCEPTABLE,     // 🟡 Допустимое отклонение
    EROSION,        // 🔴 Эрозия прибыли
    PENDING_ACTUALS // ⏳ Факт ещё не внесён
}

data class PlanFactResult(
    val planPrice: Double,
    val planVolume: Int,
    val planCost: Double,
    val planDays: Int,
    val actualPrice: Double,
    val actualVolume: Int,
    val actualCost: Double,
    val actualDays: Int,
    val actualPenalties: Double,
    val capitalRatePct: Double,

    // Aggregates
    val planRevenue: Double,
    val planCogs: Double,
    val planGrossProfit: Double,
    val planMarginPct: Double,
    val planDeferralCost: Double,
    val planNetProfit: Double,

    val actualRevenue: Double,
    val actualCogs: Double,
    val actualGrossProfit: Double,
    val actualMarginPct: Double,
    val actualDeferralCost: Double,
    val actualNetProfit: Double,

    // Deltas
    val revenueDelta: Double,
    val revenueDeltaPct: Double,
    val grossProfitDelta: Double,
    val netProfitDelta: Double,
    val netProfitDeltaPct: Double,
    val marginPctDeltaPts: Double,

    // Variance Bridge (Факторный анализ отклонений прибыли)
    val volumeEffectProfit: Double,
    val priceEffectProfit: Double,
    val costEffectProfit: Double,
    val dsoDeferralEffectProfit: Double,
    val penaltiesEffectProfit: Double,

    val status: PlanFactHealthStatus,
    val verdictRu: String,
    val verdictEn: String,
    val hasActualData: Boolean = true
)

object PlanFactVarianceEngine {

    private fun bd(value: Double): BigDecimal =
        if (value.isFinite()) BigDecimal.valueOf(value) else BigDecimal.ZERO

    private fun r2(value: Double): Double =
        if (!value.isFinite()) 0.0
        else BigDecimal.valueOf(value).setScale(2, RoundingMode.HALF_UP).toDouble()

    private fun cleanUnit(value: Double): Double =
        if (!value.isFinite()) 0.0
        else BigDecimal.valueOf(value).setScale(8, RoundingMode.HALF_UP).stripTrailingZeros().toDouble()

    /**
     * Conducts standard corporate variance bridge decomposition of Net Profit delta:
     * \Delta Net Profit = Volume Effect + Price Effect + Cost Effect + DSO Deferral Effect + Penalties
     */
    fun calculate(
        planPrice: Double,
        planVolume: Int,
        planCost: Double,
        planDays: Int,
        actualPrice: Double,
        actualVolume: Int,
        actualCost: Double,
        actualDays: Int,
        actualPenalties: Double = 0.0,
        capitalRatePct: Double = 0.0,
        hasActualData: Boolean? = null,
        planPriceIsNpvAdjusted: Boolean = false
    ): PlanFactResult {
        val safePlanPrice = if (planPrice.isFinite()) planPrice else 0.0
        val safePlanVol = max(0, planVolume)
        val safePlanCost = max(0.0, planCost)
        val safePlanDays = max(0, planDays)

        val safeActPrice = if (actualPrice.isFinite()) actualPrice else 0.0
        val safeActVol = max(0, actualVolume)
        val safeActCost = max(0.0, actualCost)
        val safeActDays = max(0, actualDays)
        val safePenalties = max(0.0, actualPenalties)

        val actualsPresent = hasActualData ?: (
            safeActPrice != 0.0 || safeActVol > 0 || safeActCost != 0.0 ||
                safeActDays > 0 || safePenalties > 0.0
            )

        val planPriceBd = bd(safePlanPrice)
        val planCostBd = bd(safePlanCost)
        val planVolBd = BigDecimal.valueOf(safePlanVol.toLong())

        val actPriceBd = bd(safeActPrice)
        val actCostBd = bd(safeActCost)
        val actVolBd = BigDecimal.valueOf(safeActVol.toLong())

        val rateBd = bd(max(0.0, capitalRatePct)).divide(BigDecimal(100), 12, RoundingMode.HALF_UP)
        val yearDaysBd = BigDecimal(365)

        // Plan calculations
        val planRevBd = planPriceBd.multiply(planVolBd)
        val planCogsBd = planCostBd.multiply(planVolBd)
        val planGrossBd = planRevBd.subtract(planCogsBd)
        val planRev = planRevBd.toDouble()
        val planGross = planGrossBd.toDouble()
        val planMargin = if (planRev > 0) (planGross / planRev) * 100.0 else 0.0
        val planDeferralBd = if (planPriceIsNpvAdjusted) {
            BigDecimal.ZERO
        } else {
            planRevBd.max(BigDecimal.ZERO).multiply(rateBd)
                .multiply(BigDecimal.valueOf(safePlanDays.toLong()))
                .divide(yearDaysBd, 12, RoundingMode.HALF_UP)
        }
        val planNetBd = planGrossBd.subtract(planDeferralBd)
        val planNet = planNetBd.toDouble()

        if (!actualsPresent) {
            return PlanFactResult(
                planPrice = cleanUnit(safePlanPrice),
                planVolume = safePlanVol,
                planCost = cleanUnit(safePlanCost),
                planDays = safePlanDays,
                actualPrice = 0.0,
                actualVolume = 0,
                actualCost = 0.0,
                actualDays = 0,
                actualPenalties = 0.0,
                capitalRatePct = r2(capitalRatePct),
                planRevenue = r2(planRev),
                planCogs = r2(planCogsBd.toDouble()),
                planGrossProfit = r2(planGross),
                planMarginPct = r2(planMargin),
                planDeferralCost = r2(planDeferralBd.toDouble()),
                planNetProfit = r2(planNet),
                actualRevenue = 0.0,
                actualCogs = 0.0,
                actualGrossProfit = 0.0,
                actualMarginPct = 0.0,
                actualDeferralCost = 0.0,
                actualNetProfit = 0.0,
                revenueDelta = 0.0,
                revenueDeltaPct = 0.0,
                grossProfitDelta = 0.0,
                netProfitDelta = 0.0,
                netProfitDeltaPct = 0.0,
                marginPctDeltaPts = 0.0,
                volumeEffectProfit = 0.0,
                priceEffectProfit = 0.0,
                costEffectProfit = 0.0,
                dsoDeferralEffectProfit = 0.0,
                penaltiesEffectProfit = 0.0,
                status = PlanFactHealthStatus.PENDING_ACTUALS,
                verdictRu = "Факт ещё не внесён: введите фактические итоги исполнения",
                verdictEn = "Actuals not entered yet: enter actual execution figures",
                hasActualData = false
            )
        }

        // Actual calculations
        val actRevBd = actPriceBd.multiply(actVolBd)
        val actCogsBd = actCostBd.multiply(actVolBd)
        val actGrossBd = actRevBd.subtract(actCogsBd)
        val actRev = actRevBd.toDouble()
        val actGross = actGrossBd.toDouble()
        val actMargin = if (actRev > 0) (actGross / actRev) * 100.0 else 0.0
        val actDeferralBd = actRevBd.max(BigDecimal.ZERO).multiply(rateBd)
            .multiply(BigDecimal.valueOf(safeActDays.toLong()))
            .divide(yearDaysBd, 12, RoundingMode.HALF_UP)
        val penaltiesBd = bd(safePenalties)
        val actNetBd = actGrossBd.subtract(actDeferralBd).subtract(penaltiesBd)
        val actNet = actNetBd.toDouble()

        // Deltas
        val revDelta = actRevBd.subtract(planRevBd).toDouble()
        val revDeltaPct = if (abs(planRev) > 0.001) (revDelta / abs(planRev)) * 100.0 else 0.0
        val grossDelta = actGrossBd.subtract(planGrossBd).toDouble()
        val netDelta = actNetBd.subtract(planNetBd).toDouble()
        val netDeltaPct = if (abs(planNet) > 0.001) (netDelta / abs(planNet)) * 100.0 else 0.0
        val marginDeltaPts = actMargin - planMargin

        // 1. Volume Effect: (Q_act - Q_plan) * (P_plan - C_plan)
        val unitPlanGrossBd = planPriceBd.subtract(planCostBd)
        val volumeEffect = actVolBd.subtract(planVolBd).multiply(unitPlanGrossBd).toDouble()

        // 2. Price Effect: (P_act - P_plan) * Q_act
        val priceEffect = actPriceBd.subtract(planPriceBd).multiply(actVolBd).toDouble()

        // 3. Cost Effect: (C_plan - C_act) * Q_act
        val costEffect = planCostBd.subtract(actCostBd).multiply(actVolBd).toDouble()

        // 4. Deferral / Working Capital Effect: -(ActDeferral - PlanDeferral)
        val deferralEffect = actDeferralBd.subtract(planDeferralBd).negate().toDouble()

        // 5. Penalties / Dispute deduction
        val penaltiesEffect = -safePenalties

        val status = when {
            netDelta >= 0.0 -> PlanFactHealthStatus.OUTPERFORMING
            actNet > 0.0 && actMargin >= planMargin * 0.85 -> PlanFactHealthStatus.ACCEPTABLE
            else -> PlanFactHealthStatus.EROSION
        }

        val verdictRu = when (status) {
            PlanFactHealthStatus.OUTPERFORMING -> "План перевыполнен: чистая прибыль выше плановой на +${r2(netDelta)}"
            PlanFactHealthStatus.ACCEPTABLE -> "Умеренное отклонение: маржа в допустимом коридоре (дельта: ${r2(netDelta)})"
            PlanFactHealthStatus.EROSION -> "Эрозия прибыли: фактическая прибыль существенно ниже плана (дельта: ${r2(netDelta)})"
            PlanFactHealthStatus.PENDING_ACTUALS -> "Факт ещё не внесён: введите фактические итоги исполнения"
        }

        val verdictEn = when (status) {
            PlanFactHealthStatus.OUTPERFORMING -> "Plan outperformed: net profit exceeded target by +${r2(netDelta)}"
            PlanFactHealthStatus.ACCEPTABLE -> "Acceptable variance: margins within corridor (delta: ${r2(netDelta)})"
            PlanFactHealthStatus.EROSION -> "Profit erosion: actual profit significantly behind plan (delta: ${r2(netDelta)})"
            PlanFactHealthStatus.PENDING_ACTUALS -> "Actuals not entered yet: enter actual execution figures"
        }

        return PlanFactResult(
            planPrice = cleanUnit(safePlanPrice),
            planVolume = safePlanVol,
            planCost = cleanUnit(safePlanCost),
            planDays = safePlanDays,
            actualPrice = cleanUnit(safeActPrice),
            actualVolume = safeActVol,
            actualCost = cleanUnit(safeActCost),
            actualDays = safeActDays,
            actualPenalties = r2(safePenalties),
            capitalRatePct = r2(capitalRatePct),
            planRevenue = r2(planRev),
            planCogs = r2(planCogsBd.toDouble()),
            planGrossProfit = r2(planGross),
            planMarginPct = r2(planMargin),
            planDeferralCost = r2(planDeferralBd.toDouble()),
            planNetProfit = r2(planNet),
            actualRevenue = r2(actRev),
            actualCogs = r2(actCogsBd.toDouble()),
            actualGrossProfit = r2(actGross),
            actualMarginPct = r2(actMargin),
            actualDeferralCost = r2(actDeferralBd.toDouble()),
            actualNetProfit = r2(actNet),
            revenueDelta = r2(revDelta),
            revenueDeltaPct = r2(revDeltaPct),
            grossProfitDelta = r2(grossDelta),
            netProfitDelta = r2(netDelta),
            netProfitDeltaPct = r2(netDeltaPct),
            marginPctDeltaPts = r2(marginDeltaPts),
            volumeEffectProfit = r2(volumeEffect),
            priceEffectProfit = r2(priceEffect),
            costEffectProfit = r2(costEffect),
            dsoDeferralEffectProfit = r2(deferralEffect),
            penaltiesEffectProfit = r2(penaltiesEffect),
            status = status,
            verdictRu = verdictRu,
            verdictEn = verdictEn,
            hasActualData = true
        )
    }
}
