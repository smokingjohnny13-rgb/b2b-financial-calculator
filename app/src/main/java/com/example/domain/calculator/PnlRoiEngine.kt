package com.example.domain.calculator

import com.example.data.model.PnlModel
import java.math.BigDecimal
import java.math.RoundingMode
import kotlin.math.max

object PnlRoiEngine {

    private fun r2(value: Double): Double =
        if (!value.isFinite()) 0.0
        else BigDecimal.valueOf(value).setScale(2, RoundingMode.HALF_UP).toDouble()

    /**
     * Compute comprehensive PnL and ROI analytics.
     */
    fun calculate(
        revenue: Double,
        cogs: Double,
        opex: Double,
        initialInvestment: Double,
        fixedCosts: Double = opex * 0.7,
        pricePerUnit: Double = 100.0,
        variableCostPerUnit: Double = 35.0,
        dealDurationMonths: Double = 12.0
    ): PnlModel {
        val safeRevenue = if (revenue.isFinite()) revenue else 0.0
        val safeCogs = max(0.0, cogs)
        val safeOpex = max(0.0, opex)
        val safeInvestment = max(0.0, initialInvestment)

        val grossProfit = safeRevenue - safeCogs
        val grossMarginPct = if (safeRevenue > 0.0) (grossProfit / safeRevenue) * 100.0 else 0.0

        val ebitda = grossProfit - safeOpex
        val ebitdaMarginPct = if (safeRevenue > 0.0) (ebitda / safeRevenue) * 100.0 else 0.0

        // Assume standard corporate tax estimate for net profit (or 20% effective tax if positive)
        val tax = if (ebitda > 0.0) ebitda * 0.20 else 0.0
        val netProfit = ebitda - tax
        val netMarginPct = if (safeRevenue > 0.0) (netProfit / safeRevenue) * 100.0 else 0.0

        // ROI based on initial investment vs net profit generated
        val roiPct = if (safeInvestment > 0.0) {
            ((netProfit) / safeInvestment) * 100.0
        } else {
            0.0
        }

        // Payback period within finite contract horizon
        val safeDuration = if (dealDurationMonths.isFinite()) max(0.0, dealDurationMonths) else 0.0
        val isPaybackAchievable = when {
            safeInvestment <= 0.0 -> false
            safeDuration <= 0.0 -> false
            else -> netProfit >= safeInvestment
        }
        val paybackMonths = if (safeInvestment > 0.0 && isPaybackAchievable && netProfit > 0.0) {
            (safeInvestment / netProfit) * safeDuration
        } else {
            0.0
        }

        // Break-even analysis using BigDecimal so 2500.10 / 25 stays 100.004 (ceil = 101)
        val safeFixedCosts = max(0.0, fixedCosts)
        val safePricePerUnit = max(0.0, pricePerUnit)
        val safeVarCostPerUnit = max(0.0, variableCostPerUnit)
        val unitContributionBd = BigDecimal.valueOf(safePricePerUnit).subtract(BigDecimal.valueOf(safeVarCostPerUnit))
        val unitContribution = unitContributionBd.toDouble()
        val isBreakEvenAttainable = safeFixedCosts <= 0.0 || unitContribution > 0.0
        val exactBreakEvenUnits = if (unitContribution > 0.0 && safeFixedCosts > 0.0) {
            BigDecimal.valueOf(safeFixedCosts)
                .divide(unitContributionBd, 8, RoundingMode.HALF_UP)
                .stripTrailingZeros()
                .toDouble()
        } else {
            0.0
        }
        val discreteBreakEvenUnits = if (unitContribution > 0.0 && safeFixedCosts > 0.0) {
            BigDecimal.valueOf(safeFixedCosts).divide(unitContributionBd, 0, RoundingMode.CEILING)
        } else {
            BigDecimal.ZERO
        }
        val breakEvenRevenue = discreteBreakEvenUnits.multiply(BigDecimal.valueOf(safePricePerUnit))

        return PnlModel(
            grossRevenue = r2(safeRevenue),
            cogs = r2(safeCogs),
            operatingExpenses = r2(safeOpex),
            grossProfit = r2(grossProfit),
            grossMarginPct = r2(grossMarginPct),
            ebitda = r2(ebitda),
            ebitdaMarginPct = r2(ebitdaMarginPct),
            netProfit = r2(netProfit),
            netMarginPct = r2(netMarginPct),
            initialInvestment = r2(safeInvestment),
            roiPct = r2(roiPct),
            paybackMonths = r2(paybackMonths),
            fixedCosts = r2(safeFixedCosts),
            variableCostPerUnit = r2(safeVarCostPerUnit),
            pricePerUnit = r2(safePricePerUnit),
            breakEvenUnits = exactBreakEvenUnits,
            breakEvenRevenue = breakEvenRevenue.setScale(2, RoundingMode.HALF_UP).toDouble(),
            breakEvenRequiredUnits = discreteBreakEvenUnits,
            isPaybackAchievable = isPaybackAchievable,
            isBreakEvenAttainable = isBreakEvenAttainable
        )
    }
}
