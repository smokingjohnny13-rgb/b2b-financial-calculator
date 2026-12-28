package com.example.domain.calculator

import java.math.BigDecimal
import java.math.RoundingMode
import kotlin.math.max

data class PromoScenarioPoint(
    val volumeLiftPct: Double,
    val unitsSold: Double,
    val totalRevenue: Double,
    val totalGrossProfit: Double,
    val profitDeltaVsBase: Double,
    val isProfitableVsBase: Boolean
)

data class PromoBreakEvenResult(
    val regularPrice: Double,
    val unitCost: Double,
    val baseMarginAmount: Double,
    val baseMarginPct: Double,
    val baseVolume: Int,
    val baseGrossProfit: Double,
    val promoDiscountPct: Double,
    val promoPrice: Double,
    val promoUnitMargin: Double,
    val promoMarginPct: Double,
    val breakEvenVolumeLiftPct: Double,
    val breakEvenTotalVolume: Double,
    val breakEvenDeltaUnits: Double,
    val requiredElasticity: Double,
    val isFeasible: Boolean, // False if discount >= base margin
    val simulatedLiftPct: Double,
    val simulatedUnits: Double,
    val simulatedProfit: Double,
    val simulatedProfitDelta: Double,
    val simulatedIsProfitable: Boolean,
    val scenarioTable: List<PromoScenarioPoint>,
    val breakEvenRequiredUnits: Long,
    val volumeOutOfRange: Boolean = false
)

object PromoBreakEvenEngine {

    private fun r2(value: Double): Double =
        if (!value.isFinite()) 0.0
        else BigDecimal.valueOf(value).setScale(2, RoundingMode.HALF_UP).toDouble()

    /**
     * Calculates Promo Break-Even requirements:
     * Answers: "If we give a discount of d%, by what % must sales volume increase so company gross profit does not decrease?"
     * Formula: Required Lift % = (d% / (BaseMargin% - d%)) * 100
     */
    fun calculate(
        regularPrice: Double,
        unitCost: Double,
        promoDiscountPct: Double = 0.0,
        baseVolume: Int = 0,
        simulatedVolumeLiftPct: Double = 0.0
    ): PromoBreakEvenResult {
        if (regularPrice <= 0.0 || baseVolume <= 0) {
            return PromoBreakEvenResult(
                regularPrice = r2(max(0.0, regularPrice)),
                unitCost = r2(max(0.0, unitCost)),
                baseMarginAmount = 0.0,
                baseMarginPct = 0.0,
                baseVolume = max(0, baseVolume),
                baseGrossProfit = 0.0,
                promoDiscountPct = r2(promoDiscountPct.coerceIn(0.0, 100.0)),
                promoPrice = 0.0,
                promoUnitMargin = 0.0,
                promoMarginPct = 0.0,
                breakEvenVolumeLiftPct = 0.0,
                breakEvenTotalVolume = 0.0,
                breakEvenDeltaUnits = 0.0,
                requiredElasticity = 0.0,
                isFeasible = true,
                simulatedLiftPct = r2(simulatedVolumeLiftPct),
                simulatedUnits = 0.0,
                simulatedProfit = 0.0,
                simulatedProfitDelta = 0.0,
                simulatedIsProfitable = false,
                scenarioTable = emptyList(),
                breakEvenRequiredUnits = 0
            )
        }

        val safePrice = max(0.0, regularPrice)
        val safeCost = max(0.0, unitCost)
        val safeDiscount = max(0.0, promoDiscountPct).coerceAtMost(100.0)
        val safeBaseVol = max(1, baseVolume)

        val priceBd = BigDecimal.valueOf(safePrice)
        val costBd = BigDecimal.valueOf(safeCost)
        val discountFracBd = BigDecimal.valueOf(safeDiscount).movePointLeft(2)
        val baseVolBd = BigDecimal.valueOf(safeBaseVol.toLong())

        val baseUnitMarginBd = priceBd.subtract(costBd)
        val baseUnitMargin = baseUnitMarginBd.toDouble()
        val baseMarginPct = if (safePrice > 0) (baseUnitMargin / safePrice) * 100.0 else 0.0
        val baseGrossProfitBd = baseVolBd.multiply(baseUnitMarginBd)
        val baseGrossProfit = baseGrossProfitBd.toDouble()

        val promoPriceBd = priceBd.multiply(BigDecimal.ONE.subtract(discountFracBd))
        val promoUnitMarginBd = promoPriceBd.subtract(costBd)
        val promoPrice = promoPriceBd.toDouble()
        val promoUnitMargin = promoUnitMarginBd.toDouble()
        val promoMarginPct = if (promoPrice > 0) (promoUnitMargin / promoPrice) * 100.0 else 0.0

        val isFeasible = promoUnitMarginBd > BigDecimal.ZERO

        val breakEvenTotalVol: Double
        val breakEvenLiftPct: Double
        val breakEvenDeltaUnits: Double
        val requiredElasticity: Double
        val breakEvenRequiredUnits: Long
        var volumeOutOfRange = false

        if (isFeasible) {
            val exactVolBd = baseGrossProfitBd.divide(promoUnitMarginBd, 8, RoundingMode.HALF_UP).stripTrailingZeros()
            breakEvenTotalVol = exactVolBd.toDouble()
            val units = baseGrossProfitBd.divide(promoUnitMarginBd, 0, RoundingMode.CEILING)
            volumeOutOfRange = units > BigDecimal.valueOf(Long.MAX_VALUE)
            breakEvenRequiredUnits = if (volumeOutOfRange) 0L else units.longValueExact().coerceAtLeast(safeBaseVol.toLong())
            breakEvenDeltaUnits = breakEvenTotalVol - safeBaseVol
            breakEvenLiftPct = (breakEvenDeltaUnits / safeBaseVol) * 100.0
            requiredElasticity = if (safeDiscount > 0.0) breakEvenLiftPct / safeDiscount else 0.0
        } else {
            breakEvenTotalVol = Double.POSITIVE_INFINITY
            breakEvenDeltaUnits = Double.POSITIVE_INFINITY
            breakEvenLiftPct = 9999.0 // Infinite volume needed
            requiredElasticity = 99.0
            breakEvenRequiredUnits = 0
        }

        // Simulation point
        val safeSimLift = simulatedVolumeLiftPct
        val simUnits = safeBaseVol * (1.0 + safeSimLift / 100.0)
        val simProfit = simUnits * promoUnitMargin
        val simProfitDelta = simProfit - baseGrossProfit
        val simIsProfitable = simProfitDelta >= 0.0

        // Multi-scenario sensitivity table (e.g. +10%, +25%, +50%, +75%, +100%, +150%)
        val testLifts = listOf(10.0, 25.0, 50.0, 75.0, 100.0, 150.0)
        val scenarios = testLifts.map { lift ->
            val units = safeBaseVol * (1.0 + lift / 100.0)
            val rev = units * promoPrice
            val profit = units * promoUnitMargin
            val delta = profit - baseGrossProfit
            PromoScenarioPoint(
                volumeLiftPct = lift,
                unitsSold = r2(units),
                totalRevenue = r2(rev),
                totalGrossProfit = r2(profit),
                profitDeltaVsBase = r2(delta),
                isProfitableVsBase = delta >= 0.0
            )
        }

        return PromoBreakEvenResult(
            regularPrice = r2(safePrice),
            unitCost = r2(safeCost),
            baseMarginAmount = r2(baseUnitMargin),
            baseMarginPct = r2(baseMarginPct),
            baseVolume = safeBaseVol,
            baseGrossProfit = r2(baseGrossProfit),
            promoDiscountPct = r2(safeDiscount),
            promoPrice = r2(promoPrice),
            promoUnitMargin = r2(promoUnitMargin),
            promoMarginPct = r2(promoMarginPct),
            breakEvenVolumeLiftPct = r2(breakEvenLiftPct),
            breakEvenTotalVolume = if (breakEvenTotalVol.isFinite()) breakEvenTotalVol else 0.0,
            breakEvenDeltaUnits = if (breakEvenDeltaUnits.isFinite()) breakEvenDeltaUnits else 0.0,
            requiredElasticity = r2(requiredElasticity),
            isFeasible = isFeasible && !volumeOutOfRange,
            simulatedLiftPct = r2(safeSimLift),
            simulatedUnits = r2(simUnits),
            simulatedProfit = r2(simProfit),
            simulatedProfitDelta = r2(simProfitDelta),
            simulatedIsProfitable = simIsProfitable,
            scenarioTable = scenarios,
            breakEvenRequiredUnits = breakEvenRequiredUnits,
            volumeOutOfRange = volumeOutOfRange
        )
    }
}
