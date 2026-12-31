package com.example.domain.calculator

import com.example.data.model.DealScoringLevel
import com.example.data.model.DealScoringResult
import java.math.BigDecimal
import java.math.RoundingMode
import kotlin.math.max

object DealScoringEngine {

    private fun bd(value: Double): BigDecimal =
        if (value.isFinite()) BigDecimal.valueOf(value) else BigDecimal.ZERO

    private fun r2(value: Double): Double =
        if (!value.isFinite()) 0.0
        else BigDecimal.valueOf(value).setScale(2, RoundingMode.HALF_UP).toDouble()

    private fun cleanUnit(value: Double): Double =
        if (!value.isFinite()) 0.0
        else BigDecimal.valueOf(value).setScale(8, RoundingMode.HALF_UP).stripTrailingZeros().toDouble()

    /**
     * Calculates complete Deal Scoring & Approval economics:
     * 1. Net-Net Price: Selling Price * (1 - Discount%) * (1 - Bonus%) - Logistics
     * 2. Margin: Gross Margin % and Net-Net Margin %
     * 3. Cost of Deferral (Стоимость отсрочки): Deal Value * Annual Rate * (Days / 365)
     * 4. Risk & Traffic Light (Светофор: 🟢 Прибыльная / 🟡 Пограничная / 🔴 Уничтожает маржу)
     */
    fun calculate(
        sellingPrice: Double,
        costPrice: Double,
        volumeUnits: Int = 0,
        onInvoiceDiscountPct: Double = 0.0,
        offInvoiceBonusPct: Double = 0.0,
        paymentTermsDays: Int = 0,
        financingAnnualRatePct: Double = 0.0,
        languageRu: Boolean = true,
        logisticsCostPerUnit: Double = 0.0,
        isPriceAlreadyNpvAdjusted: Boolean = false,
        nominalPriceForNpv: Double? = null
    ): DealScoringResult {
        if (sellingPrice <= 0.0 || volumeUnits <= 0) {
            val emptySummaryRu = "Введите цену продажи, себестоимость и объём для расчёта сделки"
            val emptySummaryEn = "Enter selling price, COGS, and volume to score the deal"
            val emptyGuidanceRu = "Укажите параметры сделки или перенесите расчёт из Водопада цен / КАМ-коридора"
            val emptyGuidanceEn = "Enter deal parameters or transfer metrics from Price Waterfall / KAM Corridor"
            val emptyVerdictRu = "ОЖИДАНИЕ ДАННЫХ: Заполните параметры контракта"
            val emptyVerdictEn = "AWAITING INPUT: Enter contract parameters"
            return DealScoringResult(
                scoringLevel = DealScoringLevel.BORDERLINE,
                sellingPrice = cleanUnit(max(0.0, sellingPrice)),
                costPrice = cleanUnit(max(0.0, costPrice)),
                volumeUnits = max(0, volumeUnits),
                onInvoiceDiscountPct = cleanUnit(onInvoiceDiscountPct.coerceIn(0.0, 100.0)),
                offInvoiceBonusPct = cleanUnit(offInvoiceBonusPct.coerceIn(0.0, 100.0)),
                paymentTermsDays = max(0, paymentTermsDays),
                financingAnnualRatePct = cleanUnit(max(0.0, financingAnnualRatePct)),
                netNetPrice = 0.0,
                grossMarginPct = 0.0,
                netNetMarginPct = 0.0,
                marginErosionPts = 0.0,
                costOfDeferralAmount = 0.0,
                costOfDeferralPct = 0.0,
                totalRevenue = 0.0,
                totalGrossProfit = 0.0,
                totalNetNetProfit = 0.0,
                profitAfterCostOfCapital = 0.0,
                riskScore = 0,
                riskVerdict = if (languageRu) emptyVerdictRu else emptyVerdictEn,
                riskVerdictEn = emptyVerdictEn,
                riskVerdictRu = emptyVerdictRu,
                trafficLightSummary = if (languageRu) emptySummaryRu else emptySummaryEn,
                trafficLightSummaryEn = emptySummaryEn,
                trafficLightSummaryRu = emptySummaryRu,
                actionableGuidance = if (languageRu) emptyGuidanceRu else emptyGuidanceEn,
                actionableGuidanceEn = emptyGuidanceEn,
                actionableGuidanceRu = emptyGuidanceRu,
                canAutoApprove = false,
                logisticsCostPerUnit = cleanUnit(max(0.0, logisticsCostPerUnit)),
                isNpvAdjusted = isPriceAlreadyNpvAdjusted
            )
        }

        val safePrice = max(0.0, sellingPrice)
        val safeCost = max(0.0, costPrice)
        val safeVolume = max(0, volumeUnits)
        val safeLogistics = max(0.0, logisticsCostPerUnit)
        val safeDiscountPct = onInvoiceDiscountPct.coerceIn(0.0, 100.0)
        val safeBonusPct = offInvoiceBonusPct.coerceIn(0.0, 100.0)
        val safeRatePct = max(0.0, financingAnnualRatePct)

        val hundred = BigDecimal(100)
        val priceBd = bd(safePrice)
        val costBd = bd(safeCost)
        val volBd = BigDecimal.valueOf(safeVolume.toLong())
        val logisticsBd = bd(safeLogistics)
        val discFracBd = bd(safeDiscountPct).divide(hundred, 12, RoundingMode.HALF_UP)
        val bonusFracBd = bd(safeBonusPct).divide(hundred, 12, RoundingMode.HALF_UP)
        val safeDays = max(0, paymentTermsDays)
        val safeRate = safeRatePct / 100.0

        // 1. Exact Net-Net unit price (preserve negative values if logistics exceed realized invoice price)
        val invoicePriceBd = priceBd.multiply(BigDecimal.ONE.subtract(discFracBd)).max(BigDecimal.ZERO)
        val netInvoicePriceBd = invoicePriceBd.multiply(BigDecimal.ONE.subtract(bonusFracBd))
        // Discount the original cash flow once. Keep the display price out of the computation.
        val netNetPriceBd = if (isPriceAlreadyNpvAdjusted && nominalPriceForNpv != null) {
            val nominalNet = bd(nominalPriceForNpv) * (BigDecimal.ONE - discFracBd) *
                (BigDecimal.ONE - bonusFracBd) - logisticsBd
            if (nominalNet.signum() > 0) (nominalNet * BigDecimal(365)).divide(
                BigDecimal(365) + bd(safeRatePct).movePointLeft(2) * safeDays.toBigDecimal(),
                java.math.MathContext.DECIMAL128
            ) else nominalNet
        } else netInvoicePriceBd.subtract(logisticsBd)
        val netNetPrice = netNetPriceBd.toDouble()
        val netInvoicePrice = netInvoicePriceBd.toDouble()

        // 2. Margin (guard denominator so negative netNetPrice never flips margin positive)
        val grossMarginPct = if (safePrice > 0.0) ((safePrice - safeCost) / safePrice) * 100.0 else 0.0
        val netNetMarginPct = when {
            netNetPrice > 0.0 -> ((netNetPrice - safeCost) / netNetPrice) * 100.0
            netInvoicePrice > 0.0 -> ((netNetPrice - safeCost) / netInvoicePrice) * 100.0
            else -> 0.0
        }
        val marginErosionPts = grossMarginPct - netNetMarginPct

        // 3. Cost of Deferral (avoid double-discounting if sellingPrice already includes NPV adjustment)
        val totalRevenueBd = netNetPriceBd.max(BigDecimal.ZERO).multiply(volBd)
        val totalRevenue = totalRevenueBd.toDouble()
        val costOfDeferralAmount = if (isPriceAlreadyNpvAdjusted) {
            0.0
        } else {
            totalRevenue * safeRate * (safeDays.toDouble() / 365.0)
        }
        val costOfDeferralPct = if (isPriceAlreadyNpvAdjusted) {
            0.0
        } else {
            (safeRate * (safeDays.toDouble() / 365.0)) * 100.0
        }

        // Profits
        val totalGrossProfit = priceBd.subtract(costBd).multiply(volBd).toDouble()
        val totalNetNetProfit = netNetPriceBd.subtract(costBd).multiply(volBd).toDouble()
        val profitAfterCostOfCapital = totalNetNetProfit - costOfDeferralAmount

        // 4. Deal Risk & Traffic Light Scoring (Светофор)
        val isMarginDestroyer = netNetPrice <= safeCost ||
                netNetMarginPct < 10.0 ||
                profitAfterCostOfCapital <= 0.0 ||
                marginErosionPts > 20.0

        val isBorderline = !isMarginDestroyer && (
                netNetMarginPct < 22.0 ||
                        safeDays > 45 ||
                        costOfDeferralPct > 3.0 ||
                        (totalNetNetProfit > 0 && costOfDeferralAmount / totalNetNetProfit > 0.25)
                )

        val scoringLevel = when {
            isMarginDestroyer -> DealScoringLevel.MARGIN_DESTROYER
            isBorderline -> DealScoringLevel.BORDERLINE
            else -> DealScoringLevel.PROFITABLE
        }

        val riskScore = when (scoringLevel) {
            DealScoringLevel.PROFITABLE -> 85 + (netNetMarginPct.coerceIn(0.0, 15.0)).toInt()
            DealScoringLevel.BORDERLINE -> 50 + ((netNetMarginPct - 10.0) * 2.5).toInt().coerceIn(0, 30)
            DealScoringLevel.MARGIN_DESTROYER -> (netNetMarginPct * 2.0).toInt().coerceIn(5, 45)
        }

        val riskVerdictRu = when (scoringLevel) {
            DealScoringLevel.PROFITABLE -> "НИЗКИЙ РИСК: Сделка генерирует здоровую прибыль выше hurdle rate"
            DealScoringLevel.BORDERLINE -> "СРЕДНИЙ РИСК: Просадка маржи бонусами и длительной отсрочкой"
            DealScoringLevel.MARGIN_DESTROYER -> "КРИТИЧЕСКИЙ РИСК: Убыточная сделка или сжатие маржи ниже себестоимости"
        }
        val riskVerdictEn = when (scoringLevel) {
            DealScoringLevel.PROFITABLE -> "LOW RISK: Healthy margin well above hurdle rate threshold"
            DealScoringLevel.BORDERLINE -> "MEDIUM RISK: Margin compression via rebates and capital freeze"
            DealScoringLevel.MARGIN_DESTROYER -> "CRITICAL RISK: Deal destroys margin or sells below unit cost"
        }
        val riskVerdict = if (languageRu) riskVerdictRu else riskVerdictEn

        val trafficLightSummaryRu = when (scoringLevel) {
            DealScoringLevel.PROFITABLE -> "🟢 Прибыльная сделка: Net-Net маржа ${"%.1f".format(netNetMarginPct)}% с запасом покрывает отсрочку ${safeDays} дн."
            DealScoringLevel.BORDERLINE -> "🟡 Пограничная сделка: Бонусы (${"%.1f".format(safeBonusPct)}%) и отсрочка съедают ${"%.2f".format(costOfDeferralAmount)} прибыли."
            DealScoringLevel.MARGIN_DESTROYER -> "🔴 Уничтожает маржу: Net-Net цена (${"%.2f".format(netNetPrice)}) на грани себестоимости (${"%.2f".format(safeCost)}), прибыль с учетом отсрочки отрицательная или минимальна."
        }
        val trafficLightSummaryEn = when (scoringLevel) {
            DealScoringLevel.PROFITABLE -> "🟢 Profitable Deal: Net-Net margin ${"%.1f".format(netNetMarginPct)}% comfortably covers ${safeDays} days deferral."
            DealScoringLevel.BORDERLINE -> "🟡 Borderline Deal: Rebates (${"%.1f".format(safeBonusPct)}%) and deferral drain ${"%.2f".format(costOfDeferralAmount)} of profit."
            DealScoringLevel.MARGIN_DESTROYER -> "🔴 Margin Destroyer: Net-Net price (${"%.2f".format(netNetPrice)}) is near unit cost (${"%.2f".format(safeCost)}), capital cost turns deal toxic."
        }
        val trafficLightSummary = if (languageRu) trafficLightSummaryRu else trafficLightSummaryEn

        val actionableGuidanceRu = when (scoringLevel) {
            DealScoringLevel.PROFITABLE -> "Зеленый коридор: КАМ может утверждать сделку самостоятельно. Рекомендуется фиксировать контрактные объемы на квартал."
            DealScoringLevel.BORDERLINE -> "Требуется согласование коммерческого директора. Размен: сократить отсрочку с ${safeDays} до 30 дней в обмен на 1% скидки."
            DealScoringLevel.MARGIN_DESTROYER -> "БЛОКИРОВКА СОГЛАСОВАНИЯ: Снизить ретро-бонусы минимум на ${(marginErosionPts * 0.6).toInt()}% либо поднять базовую цену. Согласование только через CEO/CFO."
        }
        val actionableGuidanceEn = when (scoringLevel) {
            DealScoringLevel.PROFITABLE -> "Green corridor: KAM can self-approve. Secure quarterly volume commitments."
            DealScoringLevel.BORDERLINE -> "Commercial Director approval required. Counter-trade: reduce payment terms from ${safeDays} to 30 days for 1% cash discount."
            DealScoringLevel.MARGIN_DESTROYER -> "APPROVAL BLOCKED: Cut rebates by ${(marginErosionPts * 0.6).toInt()}% or raise list price. CEO/CFO escalation required."
        }
        val actionableGuidance = if (languageRu) actionableGuidanceRu else actionableGuidanceEn

        return DealScoringResult(
            scoringLevel = scoringLevel,
            sellingPrice = cleanUnit(safePrice),
            costPrice = cleanUnit(safeCost),
            volumeUnits = safeVolume,
            onInvoiceDiscountPct = cleanUnit(safeDiscountPct),
            offInvoiceBonusPct = cleanUnit(safeBonusPct),
            paymentTermsDays = safeDays,
            financingAnnualRatePct = cleanUnit(safeRatePct),
            netNetPrice = cleanUnit(netNetPrice),
            grossMarginPct = r2(grossMarginPct),
            netNetMarginPct = r2(netNetMarginPct),
            marginErosionPts = r2(marginErosionPts),
            costOfDeferralAmount = r2(costOfDeferralAmount),
            costOfDeferralPct = r2(costOfDeferralPct),
            totalRevenue = r2(totalRevenue),
            totalGrossProfit = r2(totalGrossProfit),
            totalNetNetProfit = r2(totalNetNetProfit),
            profitAfterCostOfCapital = r2(profitAfterCostOfCapital),
            riskScore = riskScore.coerceIn(0, 100),
            riskVerdict = riskVerdict,
            riskVerdictEn = riskVerdictEn,
            riskVerdictRu = riskVerdictRu,
            trafficLightSummary = trafficLightSummary,
            trafficLightSummaryEn = trafficLightSummaryEn,
            trafficLightSummaryRu = trafficLightSummaryRu,
            actionableGuidance = actionableGuidance,
            actionableGuidanceEn = actionableGuidanceEn,
            actionableGuidanceRu = actionableGuidanceRu,
            canAutoApprove = scoringLevel == DealScoringLevel.PROFITABLE,
            logisticsCostPerUnit = cleanUnit(safeLogistics),
            isNpvAdjusted = isPriceAlreadyNpvAdjusted
        )
    }
}
