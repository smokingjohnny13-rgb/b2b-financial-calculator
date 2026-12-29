package com.example.domain.calculator

import java.math.BigDecimal
import java.math.RoundingMode

enum class SensitivityFactorType {
    PRICE,
    VOLUME,
    COGS,
    OPEX,
    REBATE_DISCOUNT
}

data class SensitivityFactorResult(
    val factorType: SensitivityFactorType,
    val nameEn: String,
    val nameRu: String,
    val baselineValue: Double,
    val upsideEbitda: Double,        // EBITDA at +delta for price/volume, -delta for costs
    val downsideEbitda: Double,      // EBITDA at the opposite change
    val ebitdaImpactDollar: Double,  // Absolute magnitude of EBITDA shift for delta%
    val ebitdaImpactPct: Double,     // % change in EBITDA relative to base
    val leverageMultiplier: Double,  // % EBITDA change per 1% change in this factor
    val rank: Int = 1,               // 1 = widest bar (top of tornado)
    val recommendationEn: String,
    val recommendationRu: String
)

data class TornadoAnalysisResult(
    val baseRevenue: Double,
    val baseCogs: Double,
    val baseOpex: Double,
    val baseEbitda: Double,
    val deltaPct: Double,             // 5.0 or 10.0
    val factors: List<SensitivityFactorResult>,
    val dominantFactor: SensitivityFactorResult?,
    val priceVsVolumeRatio: Double    // Price impact / Volume impact
)

object TornadoSensitivityEngine {

    private fun r2(value: BigDecimal) = value.setScale(2, RoundingMode.HALF_EVEN).toDouble()

    /**
     * Calculates DuPont / McKinsey profit leverage sensitivity for key contract drivers.
     * All inputs are safe against negative numbers or divide-by-zero.
     */
    fun calculate(
        revenue: Double,
        cogs: Double,
        opex: Double,
        deltaPct: Double = 5.0,
        discountPct: Double = 5.0
    ): TornadoAnalysisResult {
        fun nonnegative(n: Double) = n.takeIf { it.isFinite() && it > 0.0 }?.toBigDecimal() ?: BigDecimal.ZERO
        val safeRevenue = nonnegative(revenue)
        val safeCogs = nonnegative(cogs)
        val safeOpex = nonnegative(opex)
        val safeDiscountPct = nonnegative(discountPct)
        val safeDeltaPct = deltaPct.takeIf { it.isFinite() && it > 0.0 } ?: 5.0
        val delta = safeDeltaPct.toBigDecimal().movePointLeft(2)

        val grossProfit = safeRevenue - safeCogs
        val baseEbitda = grossProfit - safeOpex
        val absEbitda = baseEbitda.abs()

        fun ratio(a: BigDecimal, b: BigDecimal) =
            if (b.signum() == 0) 0.0 else a.divide(b, 2, RoundingMode.HALF_EVEN).toDouble()

        // Bar widths are magnitudes. Leverage retains the direction relative to |EBITDA|.
        fun calcImpactPct(impact: BigDecimal) = ratio(impact.abs().movePointRight(2), absEbitda)
        fun calcLeverage(impact: BigDecimal) = ratio(impact, absEbitda * delta)

        // 1. Selling Price Sensitivity:
        // Favorable (+delta): Revenue expands by Revenue * delta. COGS and OPEX remain unchanged.
        // Unfavorable (-delta): Revenue drops by Revenue * delta.
        val priceImpact = safeRevenue * delta
        val priceUpside = baseEbitda + priceImpact
        val priceDownside = baseEbitda - priceImpact
        val priceFactor = SensitivityFactorResult(
            factorType = SensitivityFactorType.PRICE,
            nameEn = "Selling Price (P)",
            nameRu = "Цена продажи (P)",
            baselineValue = r2(safeRevenue),
            upsideEbitda = r2(priceUpside),
            downsideEbitda = r2(priceDownside),
            ebitdaImpactDollar = r2(priceImpact),
            ebitdaImpactPct = calcImpactPct(priceImpact),
            leverageMultiplier = calcLeverage(priceImpact),
            recommendationEn = "Highest profit sensitivity. Every 1% price concession drains EBITDA heavily. Defend shelf price first.",
            recommendationRu = "Максимальная чувствительность к прибыли. Каждый 1% скидки сильно режет EBITDA. Защищайте базовую цену в первую очередь."
        )

        // OpenStax, Managerial Accounting §3.1. Here COGS varies with volume and OPEX stays fixed.
        val volumeImpact = grossProfit * delta
        val volumeUpside = baseEbitda + volumeImpact
        val volumeDownside = baseEbitda - volumeImpact
        val volumeFactor = SensitivityFactorResult(
            factorType = SensitivityFactorType.VOLUME,
            nameEn = "Sales Volume (Q)",
            nameRu = "Объем продаж (Q)",
            baselineValue = r2(grossProfit),
            upsideEbitda = r2(volumeUpside),
            downsideEbitda = r2(volumeDownside),
            ebitdaImpactDollar = r2(volumeImpact.abs()),
            ebitdaImpactPct = calcImpactPct(volumeImpact),
            leverageMultiplier = calcLeverage(volumeImpact),
            recommendationEn = when (grossProfit.signum()) {
                -1 -> "Variable costs exceed revenue. Selling more at this price increases the loss."
                0 -> "Sales cover only variable costs. Volume alone does not change EBITDA."
                else -> "Additional units contribute to fixed costs and profit. Check the unit margin after any discount."
            },
            recommendationRu = when (grossProfit.signum()) {
                -1 -> "Переменные затраты выше выручки. При этой цене рост объёма увеличит убыток."
                0 -> "Продажи покрывают только переменные затраты. Изменение объёма не влияет на EBITDA."
                else -> "Каждая дополнительная единица покрывает часть постоянных затрат или увеличивает прибыль. Проверьте маржу после скидки."
            }
        )

        // 3. Direct Costs / COGS Sensitivity:
        // Favorable (-delta in cost): Cost savings of COGS * delta directly increase EBITDA.
        // Unfavorable (+delta in cost): Cost increase of COGS * delta reduces EBITDA.
        val cogsImpact = safeCogs * delta
        val cogsUpside = baseEbitda + cogsImpact
        val cogsDownside = baseEbitda - cogsImpact
        val cogsFactor = SensitivityFactorResult(
            factorType = SensitivityFactorType.COGS,
            nameEn = "Direct Costs (COGS)",
            nameRu = "Себестоимость (COGS)",
            baselineValue = r2(safeCogs),
            upsideEbitda = r2(cogsUpside),
            downsideEbitda = r2(cogsDownside),
            ebitdaImpactDollar = r2(cogsImpact),
            ebitdaImpactPct = calcImpactPct(cogsImpact),
            leverageMultiplier = calcLeverage(cogsImpact),
            recommendationEn = "Supply chain inflation buffer. A 5% supplier price increase reduces EBITDA by this amount if not passed through.",
            recommendationRu = "Буфер инфляции себестоимости. Рост цен поставщика на 5% уменьшит EBITDA на эту сумму, если не переложить на клиента."
        )

        // 4. Operating Expenses / OPEX Sensitivity:
        // Favorable (-delta in opex): OPEX savings of OPEX * delta increase EBITDA.
        // Unfavorable (+delta in opex): Overhead increases reduce EBITDA.
        val opexImpact = safeOpex * delta
        val opexUpside = baseEbitda + opexImpact
        val opexDownside = baseEbitda - opexImpact
        val opexFactor = SensitivityFactorResult(
            factorType = SensitivityFactorType.OPEX,
            nameEn = "Operating Overheads (OPEX)",
            nameRu = "Операционные расходы (OPEX)",
            baselineValue = r2(safeOpex),
            upsideEbitda = r2(opexUpside),
            downsideEbitda = r2(opexDownside),
            ebitdaImpactDollar = r2(opexImpact),
            ebitdaImpactPct = calcImpactPct(opexImpact),
            leverageMultiplier = calcLeverage(opexImpact),
            recommendationEn = "Fixed overhead efficiency. Lowest leverage on typical B2B contracts compared to price discipline.",
            recommendationRu = "Эффективность накладных расходов. Меньшее влияние на сделку по сравнению с дисциплиной контрактных цен."
        )

        // 5. Rebates & Commercial Concessions Sensitivity:
        // Concession pool is discountPct% of revenue. A delta shift in bonus expectations:
        val discountBase = safeRevenue * safeDiscountPct.movePointLeft(2)
        val discountImpact = discountBase * delta
        val discountUpside = baseEbitda + discountImpact
        val discountDownside = baseEbitda - discountImpact
        val rebateFactor = SensitivityFactorResult(
            factorType = SensitivityFactorType.REBATE_DISCOUNT,
            nameEn = "Rebates & Concessions",
            nameRu = "Ретро-бонусы и скидки",
            baselineValue = r2(discountBase),
            upsideEbitda = r2(discountUpside),
            downsideEbitda = r2(discountDownside),
            ebitdaImpactDollar = r2(discountImpact),
            ebitdaImpactPct = calcImpactPct(discountImpact),
            leverageMultiplier = calcLeverage(discountImpact),
            recommendationEn = "Back-margin leakage. Always bind retro-rebate concessions to strict volume milestones via Give-Get rules.",
            recommendationRu = "Утечка офф-инвойс маржи. Всегда привязывайте ретро-бонусы к четким ступеням объема через правила Give-Get."
        )

        // Sort by impact in descending order (Tornado shape)
        val unsorted = listOf(priceFactor, volumeFactor, cogsFactor, opexFactor, rebateFactor)
        val sortedFactors = unsorted
            .sortedByDescending { it.ebitdaImpactDollar }
            .mapIndexed { index, factor -> factor.copy(rank = index + 1) }

        val dominant = sortedFactors.firstOrNull()
        val priceVsVolRatio = ratio(priceImpact, volumeImpact.abs())

        return TornadoAnalysisResult(
            baseRevenue = r2(safeRevenue),
            baseCogs = r2(safeCogs),
            baseOpex = r2(safeOpex),
            baseEbitda = r2(baseEbitda),
            deltaPct = safeDeltaPct,
            factors = sortedFactors,
            dominantFactor = dominant,
            priceVsVolumeRatio = priceVsVolRatio
        )
    }
}
