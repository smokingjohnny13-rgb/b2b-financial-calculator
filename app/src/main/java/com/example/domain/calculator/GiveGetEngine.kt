package com.example.domain.calculator

import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.round

enum class GiveConcessionType(val labelEn: String, val labelRu: String) {
    PAYMENT_DEFERRAL("Payment Deferral (+Days)", "Отсрочка платежа (+дней)"),
    PRICE_DISCOUNT("Extra Discount (+%)", "Дополнительная скидка (+%)"),
    RETRO_BONUS("Extra Retro-Rebate (+%)", "Ретро-бонус / Премия (+%)"),
    FREIGHT_DELIVERY("Freight / Delivery Concession", "Бесплатная доставка / Логистика"),
    LISTING_FEE("Listing / Slotting Fee", "Плата за ввод / Маркетинг")
}

data class GiveGetCounterTrade(
    val id: String,
    val titleEn: String,
    val titleRu: String,
    val valueHeadlineEn: String,
    val valueHeadlineRu: String,
    val descriptionEn: String,
    val descriptionRu: String,
    val isPrimary: Boolean = false
)

data class GiveGetResult(
    val concessionType: GiveConcessionType,
    val concessionValue: Double,
    val baseRevenue: Double,
    val baseVolume: Int,
    val baseNetNetPrice: Double,
    val unitContributionMargin: Double,
    val baseMarginPct: Double,
    val concessionFinancialCost: Double,
    val postConcessionMarginPct: Double,
    val marginErosionPp: Double,
    val requiredVolumeLiftUnits: Int,
    val requiredVolumeLiftPct: Double,
    val newTargetVolumeUnits: Int,
    val requiredPriceCompensationPct: Double,
    val requiredBonusCutPct: Double,
    val requiredPaymentTermsReductionDays: Int,
    val counterTrades: List<GiveGetCounterTrade>,
    val negotiationScriptEn: String,
    val negotiationScriptRu: String
)

object GiveGetEngine {

    private fun r2(value: Double): Double = round(value * 100.0) / 100.0

    /**
     * Calculates the exact financial cost of a buyer's concession ("THE GIVE")
     * and derives 4 mathematical counter-trades ("THE GETS") to keep deal EBITDA neutral.
     */
    fun calculate(
        sellingPrice: Double = 0.0,
        cogs: Double = 0.0,
        baseVolume: Int = 0,
        currentDiscountPct: Double = 0.0,
        currentBonusPct: Double = 0.0,
        currentPaymentDays: Int = 0,
        waccRatePct: Double = 0.0,
        concessionType: GiveConcessionType = GiveConcessionType.PAYMENT_DEFERRAL,
        concessionValue: Double = 0.0
    ): GiveGetResult {
        if (sellingPrice <= 0.0 || baseVolume <= 0) {
            return GiveGetResult(
                concessionType = concessionType,
                concessionValue = r2(max(0.0, concessionValue)),
                baseRevenue = 0.0,
                baseVolume = max(0, baseVolume),
                baseNetNetPrice = 0.0,
                unitContributionMargin = 0.0,
                baseMarginPct = 0.0,
                concessionFinancialCost = 0.0,
                postConcessionMarginPct = 0.0,
                marginErosionPp = 0.0,
                requiredVolumeLiftUnits = 0,
                requiredVolumeLiftPct = 0.0,
                newTargetVolumeUnits = max(0, baseVolume),
                requiredPriceCompensationPct = 0.0,
                requiredBonusCutPct = 0.0,
                requiredPaymentTermsReductionDays = 0,
                counterTrades = emptyList(),
                negotiationScriptEn = "Enter selling price, COGS, and volume in Deal Desk to compute Give-Get counter-trades.",
                negotiationScriptRu = "Заполните цену, себестоимость и объём в сделке для расчёта размена Give-Get."
            )
        }
        val safePrice = max(0.0, sellingPrice)
        val safeCogs = max(0.0, cogs)
        val safeVolume = max(0, baseVolume)
        val safeDisc = currentDiscountPct.coerceIn(0.0, 50.0) / 100.0
        val safeBonus = currentBonusPct.coerceIn(0.0, 50.0) / 100.0
        val safeDays = max(0, currentPaymentDays)
        val safeWacc = max(0.0, waccRatePct) / 100.0
        val safeVal = max(0.0, concessionValue)

        val netNetPrice = safePrice * (1.0 - safeDisc) * (1.0 - safeBonus)
        val baseRevenue = netNetPrice * safeVolume
        val unitContribution = netNetPrice - safeCogs
        val baseGrossProfit = unitContribution * safeVolume
        val baseMarginPct = if (netNetPrice > 0.0) (unitContribution / netNetPrice) * 100.0 else 0.0

        val concessionFinancialCost: Double
        val newUnitContribution: Double

        when (concessionType) {
            GiveConcessionType.PAYMENT_DEFERRAL -> {
                val extraDays = safeVal
                concessionFinancialCost = baseRevenue * safeWacc * (extraDays / 365.0)
                newUnitContribution = unitContribution
            }
            GiveConcessionType.PRICE_DISCOUNT -> {
                val extraDiscRate = safeVal.coerceIn(0.0, 50.0) / 100.0
                val totalDiscRate = (safeDisc + extraDiscRate).coerceAtMost(0.99)
                val newInvoice = safePrice * (1.0 - totalDiscRate)
                val newNetNet = max(0.0, newInvoice * (1.0 - safeBonus))
                concessionFinancialCost = (netNetPrice - newNetNet) * safeVolume
                newUnitContribution = newNetNet - safeCogs
            }
            GiveConcessionType.RETRO_BONUS -> {
                val extraBonusRate = safeVal.coerceIn(0.0, 50.0) / 100.0
                val newNetNet = max(0.0, netNetPrice * (1.0 - extraBonusRate))
                concessionFinancialCost = (netNetPrice - newNetNet) * safeVolume
                newUnitContribution = newNetNet - safeCogs
            }
            GiveConcessionType.FREIGHT_DELIVERY -> {
                val freightPerUnit = safeVal
                concessionFinancialCost = freightPerUnit * safeVolume
                newUnitContribution = unitContribution - freightPerUnit
            }
            GiveConcessionType.LISTING_FEE -> {
                concessionFinancialCost = safeVal
                newUnitContribution = unitContribution
            }
        }

        // Breakeven Volume Lift (only finite if post-concession contribution per unit is positive)
        val isVolumeLiftViable = newUnitContribution > 0.0001
        val requiredVolumeLiftUnits = if (isVolumeLiftViable) {
            ceil(concessionFinancialCost / newUnitContribution).toInt()
        } else 0
        val requiredVolumeLiftPct = (requiredVolumeLiftUnits.toDouble() / safeVolume.toDouble()) * 100.0
        val newTargetVolume = safeVolume + requiredVolumeLiftUnits

        // Price Compensation % on base price
        val reqPriceCompPct = if (baseRevenue > 0.0) (concessionFinancialCost / baseRevenue) * 100.0 else 0.0

        // Bonus clawback % applied to invoice price base: invoice * V = baseRevenue / (1 - safeBonus)
        val reqBonusCutPct = reqPriceCompPct * (1.0 - safeBonus)

        // Payment Terms reduction equivalent
        val dailyCapitalCost = baseRevenue * (safeWacc / 365.0)
        val reqPaymentReductionDays = if (dailyCapitalCost > 0.0) ceil(concessionFinancialCost / dailyCapitalCost).toInt() else 0

        // Margin Impact (discount & retro-bonus reduce net-net revenue as well as profit)
        val postConcessionRevenue = when (concessionType) {
            GiveConcessionType.PRICE_DISCOUNT, GiveConcessionType.RETRO_BONUS ->
                max(0.0, baseRevenue - concessionFinancialCost)
            else -> baseRevenue
        }
        val postConcessionProfit = baseGrossProfit - concessionFinancialCost
        val postConcessionMarginPct = if (postConcessionRevenue > 0.0) (postConcessionProfit / postConcessionRevenue) * 100.0 else 0.0
        val marginErosionPp = baseMarginPct - postConcessionMarginPct

        val counterTrades = listOf(
            GiveGetCounterTrade(
                id = "volume_lift",
                titleEn = "Contracted Volume Lift",
                titleRu = "Увеличение объёма закупки",
                valueHeadlineEn = if (isVolumeLiftViable) "+${requiredVolumeLiftUnits} units (+${"%.1f".format(requiredVolumeLiftPct)}%)" else "Infeasible (Unit Margin <= 0)",
                valueHeadlineRu = if (isVolumeLiftViable) "+${requiredVolumeLiftUnits} шт. (+${"%.1f".format(requiredVolumeLiftPct)}%)" else "Невозможно (убыток на ед.)",
                descriptionEn = if (isVolumeLiftViable) "Increase total contract volume from ${safeVolume} to ${newTargetVolume} units to keep EBITDA neutral." else "Post-concession unit margin is non-positive; extra volume increases losses. Use price indexation or rebate cuts instead.",
                descriptionRu = if (isVolumeLiftViable) "Увеличить контрактный объём с ${safeVolume} до ${newTargetVolume} шт., чтобы полностью покрыть уступку за счёт маржинального дохода." else "Маржа на единицу после уступки отрицательна или нулевая — рост объёма только увеличит убыток. Компенсируйте ценой или бонусами.",
                isPrimary = true
            ),
            GiveGetCounterTrade(
                id = "price_indexation",
                titleEn = "Base Price Compensation",
                titleRu = "Компенсация базовой цены",
                valueHeadlineEn = "+${"%.2f".format(reqPriceCompPct)}% on List Price",
                valueHeadlineRu = "+${"%.2f".format(reqPriceCompPct)}% к прайс-листу",
                descriptionEn = "Adjust invoice price if customer cannot provide volume lift.",
                descriptionRu = "Повысить базовую цену поставки, если клиент не может дать дополнительный объём."
            ),
            GiveGetCounterTrade(
                id = "bonus_clawback",
                titleEn = "Rebate & Marketing Offset",
                titleRu = "Размен на ретро-бонусы",
                valueHeadlineEn = "-${"%.2f".format(reqBonusCutPct)}% Retro Rebate",
                valueHeadlineRu = "Сократить ретро-бонусы на ${"%.2f".format(reqBonusCutPct)}%",
                descriptionEn = "Reallocate cost from quarterly marketing budget or volume retro-bonuses.",
                descriptionRu = "Снизить квартальную маркетинговую премию или ретро-бонусы на эквивалентную сумму."
            ),
            GiveGetCounterTrade(
                id = "payment_term_offset",
                titleEn = "Payment Term / Prepayment Trade",
                titleRu = "Аванс или ускорение платежа",
                valueHeadlineEn = if (concessionType == GiveConcessionType.PAYMENT_DEFERRAL) "Require 30% Upfront Prepayment" else "-${reqPaymentReductionDays} Days Deferral",
                valueHeadlineRu = if (concessionType == GiveConcessionType.PAYMENT_DEFERRAL) "Требовать аванс 30% на предзаказ" else "Сократить отсрочку на ${reqPaymentReductionDays} дн.",
                descriptionEn = "Neutralize working capital capital freeze by trading liquidity.",
                descriptionRu = "Устранить кассовый разрыв и заморозку оборотного капитала встречным ускорением оплаты."
            )
        )

        val concessionDescEn = when (concessionType) {
            GiveConcessionType.PAYMENT_DEFERRAL -> "+${concessionValue.toInt()} days deferral"
            GiveConcessionType.PRICE_DISCOUNT -> "+${"%.1f".format(concessionValue)}% discount"
            GiveConcessionType.RETRO_BONUS -> "+${"%.1f".format(concessionValue)}% retro-rebate"
            GiveConcessionType.FREIGHT_DELIVERY -> "+$${"%.2f".format(concessionValue)}/unit freight absorption"
            GiveConcessionType.LISTING_FEE -> "$${concessionValue.toInt()} listing fee"
        }
        val concessionDescRu = when (concessionType) {
            GiveConcessionType.PAYMENT_DEFERRAL -> "+${concessionValue.toInt()} дн. отсрочки"
            GiveConcessionType.PRICE_DISCOUNT -> "+${"%.1f".format(concessionValue)}% скидки"
            GiveConcessionType.RETRO_BONUS -> "+${"%.1f".format(concessionValue)}% ретро-бонуса"
            GiveConcessionType.FREIGHT_DELIVERY -> "+${"%.2f".format(concessionValue)}/ед. доставка за счет поставщика"
            GiveConcessionType.LISTING_FEE -> "${concessionValue.toInt()} плата за листинг"
        }

        val negotiationScriptEn = if (isVolumeLiftViable) {
            "We can support your request for $concessionDescEn, provided we align on a contract volume commitment of $newTargetVolume units (+${"%.1f".format(requiredVolumeLiftPct)}%), which preserves our required corporate EBITDA threshold."
        } else {
            "This $concessionDescEn puts unit margin below break-even, so extra volume cannot offset it. We can proceed only with a +${"%.2f".format(reqPriceCompPct)}% list price adjustment or equivalent rebate cut."
        }
        val negotiationScriptRu = if (isVolumeLiftViable) {
            "Мы готовы согласовать $concessionDescRu, при условии фиксации объёма закупки на уровне $newTargetVolume шт. (+${"%.1f".format(requiredVolumeLiftPct)}%), что сохраняет целевую рентабельность по корпоративным правилам."
        } else {
            "Уступка ($concessionDescRu) обнуляет маржу на единицу — рост объёма её не окупит. Готовы обсуждать только при индексации базовой цены на +${"%.2f".format(reqPriceCompPct)}% или сокращении бонусов."
        }

        return GiveGetResult(
            concessionType = concessionType,
            concessionValue = r2(safeVal),
            baseRevenue = r2(baseRevenue),
            baseVolume = safeVolume,
            baseNetNetPrice = r2(netNetPrice),
            unitContributionMargin = r2(unitContribution),
            baseMarginPct = r2(baseMarginPct),
            concessionFinancialCost = r2(concessionFinancialCost),
            postConcessionMarginPct = r2(postConcessionMarginPct),
            marginErosionPp = r2(marginErosionPp),
            requiredVolumeLiftUnits = requiredVolumeLiftUnits,
            requiredVolumeLiftPct = r2(requiredVolumeLiftPct),
            newTargetVolumeUnits = newTargetVolume,
            requiredPriceCompensationPct = r2(reqPriceCompPct),
            requiredBonusCutPct = r2(reqBonusCutPct),
            requiredPaymentTermsReductionDays = reqPaymentReductionDays,
            counterTrades = counterTrades,
            negotiationScriptEn = negotiationScriptEn,
            negotiationScriptRu = negotiationScriptRu
        )
    }
}
