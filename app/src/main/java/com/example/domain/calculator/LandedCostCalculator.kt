package com.example.domain.calculator

import com.example.data.model.CountryTradeProfile
import com.example.data.model.LandedCostResult
import java.math.BigDecimal
import java.math.RoundingMode
import kotlin.math.max

object LandedCostCalculator {

    private fun bd(value: Double): BigDecimal =
        if (value.isFinite()) BigDecimal.valueOf(value) else BigDecimal.ZERO

    private fun r2(value: Double): Double =
        if (!value.isFinite()) 0.0
        else BigDecimal.valueOf(value).setScale(2, RoundingMode.HALF_UP).toDouble()

    private fun cleanCoeff(value: Double): Double =
        if (!value.isFinite()) 0.0
        else BigDecimal.valueOf(value).setScale(8, RoundingMode.HALF_UP).stripTrailingZeros().toDouble()

    val COUNTRY_PROFILES = listOf(
        CountryTradeProfile(
            code = "BY",
            nameRu = "Беларусь (ЕАЭС)",
            nameEn = "Belarus (EAEU)",
            flag = "🇧🇾",
            defaultVatPct = 20.0,
            defaultDutyPct = 7.5,
            defaultLogisticsPct = 15.0,
            defaultBrokerFeesPct = 2.5,
            typicalCoeffRange = "1.45 – 1.50"
        ),
        CountryTradeProfile(
            code = "RU",
            nameRu = "Россия (ЕАЭС)",
            nameEn = "Russia (EAEU)",
            flag = "🇷🇺",
            defaultVatPct = 22.0,
            defaultDutyPct = 7.5,
            defaultLogisticsPct = 13.0,
            defaultBrokerFeesPct = 2.5,
            typicalCoeffRange = "1.43 – 1.48"
        ),
        CountryTradeProfile(
            code = "KZ",
            nameRu = "Казахстан (ЕАЭС)",
            nameEn = "Kazakhstan (EAEU)",
            flag = "🇰🇿",
            defaultVatPct = 16.0,
            defaultDutyPct = 7.5,
            defaultLogisticsPct = 17.0,
            defaultBrokerFeesPct = 2.0,
            typicalCoeffRange = "1.36 – 1.42"
        ),
        CountryTradeProfile(
            code = "DE",
            nameRu = "Германия",
            nameEn = "Germany",
            flag = "🇩🇪",
            defaultVatPct = 19.0,
            defaultDutyPct = 4.5,
            defaultLogisticsPct = 10.0,
            defaultBrokerFeesPct = 2.0,
            typicalCoeffRange = "1.34 – 1.40"
        ),
        CountryTradeProfile(
            code = "PL",
            nameRu = "Польша",
            nameEn = "Poland",
            flag = "🇵🇱",
            defaultVatPct = 23.0,
            defaultDutyPct = 4.5,
            defaultLogisticsPct = 10.0,
            defaultBrokerFeesPct = 2.0,
            typicalCoeffRange = "1.34 – 1.40"
        ),
        CountryTradeProfile(
            code = "US",
            nameRu = "США (United States)",
            nameEn = "United States",
            flag = "🇺🇸",
            defaultVatPct = 0.0, // No federal VAT. State and local taxes are separate.
            defaultDutyPct = 4.0,
            defaultLogisticsPct = 12.0,
            defaultBrokerFeesPct = 2.0,
            typicalCoeffRange = "1.22 – 1.28"
        ),
        CountryTradeProfile(
            code = "AE",
            nameRu = "ОАЭ (Дубай / GCC)",
            nameEn = "UAE (Dubai / GCC)",
            flag = "🇦🇪",
            defaultVatPct = 5.0,
            defaultDutyPct = 5.0,
            defaultLogisticsPct = 9.0,
            defaultBrokerFeesPct = 1.5,
            typicalCoeffRange = "1.18 – 1.24"
        ),
        CountryTradeProfile(
            code = "TR",
            nameRu = "Турция (Turkey)",
            nameEn = "Turkey",
            flag = "🇹🇷",
            defaultVatPct = 20.0,
            defaultDutyPct = 15.0,
            defaultLogisticsPct = 12.0,
            defaultBrokerFeesPct = 3.0,
            typicalCoeffRange = "1.50 – 1.65"
        )
    )

    /**
     * Builds the exact custom express coefficient from component percentages without premature r4 rounding.
     * Formula:
     * Multiplier = (1 + freightRate) * (1 + dutyRate) * (1 + vatRate) + brokerFeesRate
     */
    fun buildCoefficientFromComponents(
        logisticsPct: Double,
        dutyPct: Double,
        vatPct: Double,
        brokerFeesPct: Double
    ): Double {
        val hundred = BigDecimal(100)
        val f = bd(max(0.0, logisticsPct)).divide(hundred, 12, RoundingMode.HALF_UP)
        val d = bd(max(0.0, dutyPct)).divide(hundred, 12, RoundingMode.HALF_UP)
        val v = bd(max(0.0, vatPct)).divide(hundred, 12, RoundingMode.HALF_UP)
        val b = bd(max(0.0, brokerFeesPct)).divide(hundred, 12, RoundingMode.HALF_UP)

        val multiplier = BigDecimal.ONE.add(f)
            .multiply(BigDecimal.ONE.add(d))
            .multiply(BigDecimal.ONE.add(v))
            .add(b)
        return multiplier.setScale(8, RoundingMode.HALF_UP).stripTrailingZeros().toDouble()
    }

    /**
     * Direct Calculation: FOB Price * Express Coefficient = Landed Cost
     */
    fun calculateDirect(
        fobPrice: Double,
        coefficient: Double,
        logisticsPct: Double = 15.0,
        dutyPct: Double = 7.5,
        vatPct: Double = 20.0,
        brokerFeesPct: Double = 2.5,
        recoverableVatPct: Double = 0.0
    ): LandedCostResult {
        val safeFob = max(0.0, fobPrice)
        val safeCoeff = max(1.0, coefficient)
        val safeLogPct = max(0.0, logisticsPct)
        val safeDutyPct = max(0.0, dutyPct)
        val safeVatPct = max(0.0, vatPct)
        val safeBrokerPct = max(0.0, brokerFeesPct)

        val hundred = BigDecimal(100)
        val fobBd = bd(safeFob)
        val coeffBd = bd(safeCoeff)
        val landedCostBd = fobBd.multiply(coeffBd)
        val landedCost = landedCostBd.toDouble()
        val totalOverhead = landedCost - safeFob

        // Itemized breakdown in BigDecimal
        val freightBd = fobBd.multiply(bd(safeLogPct).divide(hundred, 12, RoundingMode.HALF_UP))
        val cifBd = fobBd.add(freightBd)
        val dutyBd = cifBd.multiply(bd(safeDutyPct).divide(hundred, 12, RoundingMode.HALF_UP))
        val vatBd = cifBd.add(dutyBd).multiply(bd(safeVatPct).divide(hundred, 12, RoundingMode.HALF_UP))
        val brokerBd = fobBd.multiply(bd(safeBrokerPct).divide(hundred, 12, RoundingMode.HALF_UP))

        val componentCoeff = buildCoefficientFromComponents(safeLogPct, safeDutyPct, safeVatPct, safeBrokerPct)
        val roundedFob = r2(safeFob)
        val roundedLanded = r2(landedCost)
        val roundedFreight = r2(freightBd.toDouble())
        val roundedDuty = r2(dutyBd.toDouble())
        val roundedVat = r2(vatBd.toDouble())
        val roundedBroker = r2(brokerBd.toDouble())
        val roundedComponentsSum = r2(
            roundedFob + roundedFreight + roundedDuty + roundedVat + roundedBroker
        )
        val hasManualOverride = safeFob > 0.0 && kotlin.math.abs(safeCoeff - componentCoeff) > 1e-6
        val adjustmentAmount = r2(roundedLanded - roundedComponentsSum)

        val totalOverheadPct = if (safeFob > 0.0) ((landedCost - safeFob) / safeFob) * 100.0 else 0.0

        // IAS 2.11: recoverable taxes are cash outflows, not inventory costs.
        require(recoverableVatPct in 0.0..100.0)
        val deduction = bd(roundedVat).multiply(bd(recoverableVatPct)).movePointLeft(2)
            .setScale(2, RoundingMode.HALF_UP)
        return LandedCostResult(
            fobPrice = roundedFob,
            coefficient = cleanCoeff(safeCoeff),
            landedCost = roundedLanded,
            freightAmount = roundedFreight,
            customsDutyAmount = roundedDuty,
            importVatAmount = roundedVat,
            brokerFeesAmount = roundedBroker,
            totalOverheadAmount = r2(totalOverhead),
            totalOverheadPct = r2(totalOverheadPct),
            isReverseCalculation = false,
            componentCoefficient = componentCoeff,
            manualCoeffAdjustmentAmount = adjustmentAmount,
            hasManualCoeffOverride = hasManualOverride,
            recoverableVat = deduction.toDouble(),
            inventoryCost = (bd(roundedLanded) - deduction).toDouble()
        )
    }

    /**
     * Reverse Calculation: Target Landed Cost / Express Coefficient = Max Allowable FOB Price (floored to 2dp)
     */
    fun calculateReverse(
        targetLandedCost: Double,
        coefficient: Double,
        logisticsPct: Double = 15.0,
        dutyPct: Double = 7.5,
        vatPct: Double = 20.0,
        brokerFeesPct: Double = 2.5,
        recoverableVatPct: Double = 0.0
    ): LandedCostResult {
        val safeLanded = max(0.0, targetLandedCost)
        val safeCoeff = max(1.0, coefficient)
        val maxFobFloor = if (safeCoeff > 0.0) {
            bd(safeLanded).divide(bd(safeCoeff), 2, RoundingMode.FLOOR).toDouble()
        } else {
            0.0
        }

        val directResult = calculateDirect(
            fobPrice = maxFobFloor,
            coefficient = safeCoeff,
            logisticsPct = logisticsPct,
            dutyPct = dutyPct,
            vatPct = vatPct,
            brokerFeesPct = brokerFeesPct,
            recoverableVatPct = recoverableVatPct
        )

        return directResult.copy(isReverseCalculation = true)
    }

    /**
     * Calibrate Realized Coefficient from Known FOB and Known Landed Cost:
     * Coefficient = Landed Cost / FOB Price
     */
    fun calibrateCoefficient(fobPrice: Double, landedCost: Double): Double {
        if (fobPrice <= 0.0 || landedCost <= 0.0) return 0.0
        return BigDecimal.valueOf(landedCost)
            .divide(BigDecimal.valueOf(fobPrice), 6, RoundingMode.HALF_UP)
            .stripTrailingZeros()
            .toDouble()
    }
}
