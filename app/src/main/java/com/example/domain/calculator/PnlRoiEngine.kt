package com.example.domain.calculator

import com.example.data.model.PnlModel
import java.math.BigDecimal
import java.math.RoundingMode

object PnlRoiEngine {

    /**
     * Compute comprehensive PnL and ROI analytics.
     */
    fun calculate(
        revenue: Double,
        cogs: Double,
        opex: Double,
        initialInvestment: Double,
        fixedCosts: Double = if (opex.isFinite()) (opex.toBigDecimal() * BigDecimal("0.7")).toDouble() else 0.0,
        pricePerUnit: Double = 100.0,
        variableCostPerUnit: Double = 35.0,
        dealDurationMonths: Double = 12.0
    ): PnlModel {
        fun decimal(value: Double) = if (value.isFinite()) value.toBigDecimal() else BigDecimal.ZERO
        fun nonNegative(value: Double) = decimal(value).max(BigDecimal.ZERO)
        fun rounded(value: BigDecimal) = value.setScale(2, RoundingMode.HALF_UP).toDouble()
        fun percentage(value: BigDecimal, base: BigDecimal): Double =
            if (base.signum() <= 0) 0.0 else value.movePointRight(2)
                .divide(base, 2, RoundingMode.HALF_UP).toDouble().takeIf { it.isFinite() } ?: 0.0

        val safeRevenue = decimal(revenue)
        val safeCogs = nonNegative(cogs)
        val safeOpex = nonNegative(opex)
        val safeInvestment = nonNegative(initialInvestment)
        val grossProfit = safeRevenue - safeCogs
        val ebitda = grossProfit - safeOpex
        // Model assumption: 20% of positive EBITDA. Do not round before comparing
        // the modeled profit for the entire term to the initial investment.
        val netProfit = if (ebitda.signum() > 0) ebitda * BigDecimal("0.80") else ebitda
        val duration = nonNegative(dealDurationMonths)
        val isPaybackAchievable = safeInvestment.signum() > 0 && duration.signum() > 0 &&
            netProfit >= safeInvestment
        val paybackMonths = if (isPaybackAchievable)
            (safeInvestment * duration).divide(netProfit, 2, RoundingMode.HALF_UP).toDouble() else 0.0

        // Break-even analysis using BigDecimal so 2500.10 / 25 stays 100.004 (ceil = 101)
        val safeFixedCosts = nonNegative(fixedCosts)
        val safePricePerUnit = nonNegative(pricePerUnit)
        val safeVarCostPerUnit = nonNegative(variableCostPerUnit)
        val unitContribution = safePricePerUnit - safeVarCostPerUnit
        val isBreakEvenAttainable = safeFixedCosts.signum() == 0 || unitContribution.signum() > 0
        val exactBreakEvenUnits = if (unitContribution.signum() > 0 && safeFixedCosts.signum() > 0) {
            safeFixedCosts
                .divide(unitContribution, 8, RoundingMode.HALF_UP)
                .stripTrailingZeros()
                .toDouble()
        } else {
            0.0
        }
        val discreteBreakEvenUnits = if (unitContribution.signum() > 0 && safeFixedCosts.signum() > 0) {
            safeFixedCosts.divide(unitContribution, 0, RoundingMode.CEILING)
        } else {
            BigDecimal.ZERO
        }
        val breakEvenRevenue = discreteBreakEvenUnits.multiply(safePricePerUnit)

        return PnlModel(
            grossRevenue = rounded(safeRevenue),
            cogs = rounded(safeCogs),
            operatingExpenses = rounded(safeOpex),
            grossProfit = rounded(grossProfit),
            grossMarginPct = percentage(grossProfit, safeRevenue),
            ebitda = rounded(ebitda),
            ebitdaMarginPct = percentage(ebitda, safeRevenue),
            netProfit = rounded(netProfit),
            netMarginPct = percentage(netProfit, safeRevenue),
            initialInvestment = rounded(safeInvestment),
            roiPct = percentage(netProfit, safeInvestment),
            paybackMonths = paybackMonths,
            fixedCosts = rounded(safeFixedCosts),
            variableCostPerUnit = rounded(safeVarCostPerUnit),
            pricePerUnit = rounded(safePricePerUnit),
            breakEvenUnits = exactBreakEvenUnits,
            breakEvenRevenue = breakEvenRevenue.setScale(2, RoundingMode.HALF_UP).toDouble(),
            breakEvenRequiredUnits = discreteBreakEvenUnits,
            isPaybackAchievable = isPaybackAchievable,
            isBreakEvenAttainable = isBreakEvenAttainable
        )
    }
}
