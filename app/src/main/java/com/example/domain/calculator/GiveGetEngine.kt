package com.example.domain.calculator

import java.math.BigDecimal
import java.math.RoundingMode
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
    val requiredVolumeLiftUnits: Long,
    val requiredVolumeLiftPct: Double,
    val newTargetVolumeUnits: Long,
    val requiredPriceCompensationPct: Double,
    val requiredBonusCutPct: Double,
    val requiredPaymentTermsReductionDays: Int,
    val counterTrades: List<GiveGetCounterTrade>,
    val negotiationScriptEn: String,
    val negotiationScriptRu: String,
    val minimumListPrice: BigDecimal? = null,
    val volumeFeasible: Boolean = false,
    val volumeOutOfRange: Boolean = false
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
        concessionValue: Double = 0.0,
        logisticsPerUnit: Double = 0.0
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
                newTargetVolumeUnits = max(0, baseVolume).toLong(),
                requiredPriceCompensationPct = 0.0,
                requiredBonusCutPct = 0.0,
                requiredPaymentTermsReductionDays = 0,
                counterTrades = emptyList(),
                negotiationScriptEn = "Enter selling price, COGS, and volume in Deal Desk to compute Give-Get counter-trades.",
                negotiationScriptRu = "Заполните цену, себестоимость и объём в сделке для расчёта размена Give-Get."
            )
        }
        // Scale all unit contributions by 365. No interim rounding of rates or contributions.
        val year = BigDecimal.valueOf(365)
        val one = BigDecimal.ONE
        val zero = BigDecimal.ZERO
        val safeVolume = baseVolume
        val quantity = safeVolume.toBigDecimal()
        val price = sellingPrice.toBigDecimal()
        val cost = max(0.0, cogs).toBigDecimal() + max(0.0, logisticsPerUnit).toBigDecimal()
        val disc = currentDiscountPct.coerceIn(0.0, 100.0).toBigDecimal().movePointLeft(2)
        val bonus = currentBonusPct.coerceIn(0.0, 100.0).toBigDecimal().movePointLeft(2)
        val wacc = max(0.0, waccRatePct).toBigDecimal().movePointLeft(2)
        val safeVal = max(0.0, concessionValue)
        fun extra(type: GiveConcessionType) = if (concessionType == type) safeVal.toBigDecimal() else zero
        val invoice = price * (one - disc) * (one - bonus)
        val front = (one - disc - extra(GiveConcessionType.PRICE_DISCOUNT).movePointLeft(2)).max(zero)
        val rebate = (one - bonus) * (one - extra(GiveConcessionType.RETRO_BONUS).movePointLeft(2)).max(zero)
        val after = price * front * rebate
        val freight = extra(GiveConcessionType.FREIGHT_DELIVERY)
        val listing = extra(GiveConcessionType.LISTING_FEE)
        val days = extra(GiveConcessionType.PAYMENT_DEFERRAL)
        val retain = year - wacc * days
        val before365 = (invoice - cost) * year
        val after365 = after * retain - (cost + freight) * year
        val loss365 = (before365 - after365) * quantity + listing * year
        val lift = if (after365.signum() > 0) loss365.divide(after365, 0, RoundingMode.CEILING) else null
        val target = lift?.add(quantity)
        val outOfRange = target != null && target > Long.MAX_VALUE.toBigDecimal()
        val isVolumeLiftViable = target != null && !outOfRange
        val newTargetVolume = if (isVolumeLiftViable) target!!.longValueExact() else 0L
        val requiredVolumeLiftUnits = if (isVolumeLiftViable) newTargetVolume - safeVolume else 0L
        val requiredVolumeLiftPct = requiredVolumeLiftUnits * 100.0 / safeVolume
        // At original volume the new list price must also fund all percentage deductions.
        val priceFactor = front * rebate * retain * quantity
        val minimumPrice = if (priceFactor.signum() > 0)
            ((invoice + freight) * quantity + listing).multiply(year)
                .divide(priceFactor, 2, RoundingMode.CEILING) else null
        val reqPriceCompPct = minimumPrice?.let {
            (it - price).movePointRight(2).divide(price, 2, RoundingMode.CEILING).toDouble()
        } ?: 0.0
        val bonusBase = price * front * quantity * retain
        val reqBonusCutPct = if (bonusBase.signum() > 0)
            loss365.movePointRight(2).divide(bonusBase, 2, RoundingMode.CEILING).toDouble() else 0.0
        val canCut = bonusBase.signum() > 0 && loss365 <= bonusBase * (one - rebate)
        val daily = after * quantity * wacc
        val shorter = if (daily.signum() > 0) loss365.divide(daily, 0, RoundingMode.CEILING) else null
        val canShorten = shorter != null && shorter <= currentPaymentDays.toBigDecimal() + days &&
            shorter <= Int.MAX_VALUE.toBigDecimal()
        val reqPaymentReductionDays = if (canShorten) shorter!!.intValueExact() else 0
        val netNetPrice = (invoice - max(0.0, logisticsPerUnit).toBigDecimal()).toDouble()
        val baseRevenue = (invoice * quantity).toDouble()
        val unitContribution = (invoice - cost).toDouble()
        val baseMarginPct = if (invoice.signum() > 0) unitContribution / invoice.toDouble() * 100.0 else 0.0
        val concessionFinancialCost = loss365.divide(year, 2, RoundingMode.HALF_UP).toDouble()
        val postConcessionMarginPct = if (after.signum() > 0)
            (after365 * quantity - listing * year).movePointRight(2)
                .divide(after * quantity * year, 10, RoundingMode.HALF_UP).toDouble() else 0.0
        val marginErosionPp = baseMarginPct - postConcessionMarginPct
        val priceEn = minimumPrice?.let { "Minimum list price ${it.toPlainString()} (+${"%.2f".format(reqPriceCompPct)}%)" }
            ?: "A higher price cannot cover the concession"
        val priceRu = minimumPrice?.let { "Минимальная цена ${it.toPlainString()} (+${"%.2f".format(reqPriceCompPct)}%)" }
            ?: "Повышения цены недостаточно"

        val counterTrades = listOf(
            GiveGetCounterTrade(
                id = "volume_lift",
                titleEn = "Contracted Volume Lift",
                titleRu = "Увеличение объёма закупки",
                valueHeadlineEn = if (outOfRange) "Volume exceeds Long range" else if (isVolumeLiftViable) "+${requiredVolumeLiftUnits} units (+${"%.1f".format(requiredVolumeLiftPct)}%)" else "Infeasible (Unit Margin <= 0)",
                valueHeadlineRu = if (outOfRange) "Объём вне диапазона" else if (isVolumeLiftViable) "+${requiredVolumeLiftUnits} шт. (+${"%.1f".format(requiredVolumeLiftPct)}%)" else "Невозможно (убыток на ед.)",
                descriptionEn = if (outOfRange) "Required order exceeds the supported range." else if (isVolumeLiftViable) "Increase total contract volume from ${safeVolume} to ${newTargetVolume} units to preserve contribution after the concession." else "Post-concession unit margin is non-positive; extra volume increases losses. Use price indexation or rebate cuts instead.",
                descriptionRu = if (outOfRange) "Требуемый объём вне диапазона." else if (isVolumeLiftViable) "Увеличить контрактный объём с ${safeVolume} до ${newTargetVolume} шт., чтобы полностью покрыть уступку за счёт маржинального дохода." else "Маржа на единицу после уступки отрицательна или нулевая — рост объёма только увеличит убыток. Компенсируйте ценой или бонусами.",
                isPrimary = true
            ),
            GiveGetCounterTrade(
                id = "price_indexation",
                titleEn = "Base Price Compensation",
                valueHeadlineEn = priceEn,
                valueHeadlineRu = priceRu,
                titleRu = "Компенсация базовой цены",
                descriptionEn = "Adjust invoice price if customer cannot provide volume lift.",
                descriptionRu = "Повысить базовую цену поставки, если клиент не может дать дополнительный объём."
            ),
            GiveGetCounterTrade(
                id = "bonus_clawback",
                titleEn = "Rebate & Marketing Offset",
                valueHeadlineEn = if (canCut) "Reduce rebate by $reqBonusCutPct pp" else "Insufficient rebate",
                valueHeadlineRu = if (canCut) "Снизить бонус на $reqBonusCutPct п. п." else "Бонуса недостаточно",
                titleRu = "Размен на ретро-бонусы",
                descriptionEn = "Reallocate cost from quarterly marketing budget or volume retro-bonuses.",
                descriptionRu = "Снизить квартальную маркетинговую премию или ретро-бонусы на эквивалентную сумму."
            ),
            GiveGetCounterTrade(
                id = "payment_term_offset",
                titleEn = "Payment Term / Prepayment Trade",
                titleRu = "Аванс или ускорение платежа",
                valueHeadlineEn = if (canShorten) "Reduce terms by $reqPaymentReductionDays days" else "Insufficient payment term",
                valueHeadlineRu = if (canShorten) "Сократить отсрочку на $reqPaymentReductionDays дн." else "Сокращения отсрочки недостаточно",
                descriptionEn = "Neutralize working capital capital freeze by trading liquidity.",
                descriptionRu = "Устранить кассовый разрыв и заморозку оборотного капитала встречным ускорением оплаты."
            )
        )

        val concessionDescEn = when (concessionType) {
            GiveConcessionType.PAYMENT_DEFERRAL -> "+${concessionValue.toBigDecimal().stripTrailingZeros().toPlainString()} days deferral"
            GiveConcessionType.PRICE_DISCOUNT -> "+${"%.1f".format(concessionValue)}% discount"
            GiveConcessionType.RETRO_BONUS -> "+${"%.1f".format(concessionValue)}% retro-rebate"
            GiveConcessionType.FREIGHT_DELIVERY -> "+$${"%.2f".format(concessionValue)}/unit freight absorption"
            GiveConcessionType.LISTING_FEE -> "$${concessionValue.toBigDecimal().stripTrailingZeros().toPlainString()} listing fee"
        }
        val concessionDescRu = when (concessionType) {
            GiveConcessionType.PAYMENT_DEFERRAL -> "+${concessionValue.toBigDecimal().stripTrailingZeros().toPlainString()} дн. отсрочки"
            GiveConcessionType.PRICE_DISCOUNT -> "+${"%.1f".format(concessionValue)}% скидки"
            GiveConcessionType.RETRO_BONUS -> "+${"%.1f".format(concessionValue)}% ретро-бонуса"
            GiveConcessionType.FREIGHT_DELIVERY -> "+${"%.2f".format(concessionValue)}/ед. доставка за счет поставщика"
            GiveConcessionType.LISTING_FEE -> "${concessionValue.toBigDecimal().stripTrailingZeros().toPlainString()} плата за листинг"
        }

        val negotiationScriptEn = if (isVolumeLiftViable) {
            "For $concessionDescEn we need a volume commitment of $newTargetVolume units to preserve profit."
        } else if (outOfRange) "Required volume exceeds the supported range. $priceEn."
        else "Volume cannot offset $concessionDescEn. $priceEn."
        val negotiationScriptRu = if (isVolumeLiftViable) {
            "Для сохранения прибыли при уступке ($concessionDescRu) требуется подтверждение объёма закупки $newTargetVolume шт."
        } else if (outOfRange) "Требуемый объём вне диапазона. $priceRu."
        else "Рост объёма не окупит уступку ($concessionDescRu). $priceRu."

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
            negotiationScriptRu = negotiationScriptRu,
            minimumListPrice = minimumPrice,
            volumeFeasible = isVolumeLiftViable,
            volumeOutOfRange = outOfRange
        )
    }
}
