package com.example.domain.calculator

import kotlin.math.max
import java.math.MathContext
import java.math.RoundingMode
import kotlin.math.expm1
import kotlin.math.ln
import kotlin.math.ln1p
import kotlin.math.round

data class PaymentTermsResult(
    val dealAmount: Double,
    val paymentDays: Int,
    val annualInterestRatePct: Double,
    val cashDiscountPct: Double,
    val costOfCredit: Double,
    val effectiveDiscountPct: Double,
    val netPresentValue: Double,
    val cashDiscountAmount: Double,
    val cashDiscountNetProceeds: Double,
    val earlyPaymentNetAdvantage: Double,
    val isCashDiscountAdvantageous: Boolean,
    val dailyCostOfCapital: Double
)

object PaymentTermsEngine {

    private fun r2(value: Double): Double = round(value * 100.0) / 100.0

    /**
     * Calculates the real financial cost of payment terms / deferrals (30, 60, 90, 120 days):
     * - Working Capital Cost = Invoice Amount * Annual Interest Rate * (Days / 365)
     * - Hidden Discount % = Annual Rate * (Days / 365)
     * - Comparison with cash discount / prompt payment discount
     */
    fun calculate(
        dealAmount: Double,
        paymentDays: Int = 60,
        annualInterestRatePct: Double = 18.0,
        cashDiscountPct: Double = 2.0
    ): PaymentTermsResult {
        val safeAmount = max(0.0, dealAmount)
        val safeDays = max(0, paymentDays)
        val safeRate = max(0.0, annualInterestRatePct) / 100.0
        val safeCashDisc = max(0.0, cashDiscountPct) / 100.0

        val costOfCredit = safeAmount * safeRate * (safeDays.toDouble() / 365.0)
        val effectiveDiscountPct = safeRate * (safeDays.toDouble() / 365.0) * 100.0
        val netPresentValue = if (safeDays > 0) safeAmount / (1.0 + safeRate * (safeDays.toDouble() / 365.0)) else safeAmount

        val cashDiscountAmount = safeAmount * safeCashDisc
        val cashDiscountNetProceeds = max(0.0, safeAmount - cashDiscountAmount)

        // If proceeds from cash discount > net present value of delayed payment, cash discount is better!
        val earlyPaymentNetAdvantage = cashDiscountNetProceeds - netPresentValue
        val isCashDiscountAdvantageous = earlyPaymentNetAdvantage > 0.0

        val dailyCost = if (safeDays > 0) costOfCredit / safeDays else 0.0

        return PaymentTermsResult(
            dealAmount = r2(safeAmount),
            paymentDays = safeDays,
            annualInterestRatePct = r2(annualInterestRatePct),
            cashDiscountPct = r2(cashDiscountPct),
            costOfCredit = r2(costOfCredit),
            effectiveDiscountPct = r2(effectiveDiscountPct),
            netPresentValue = r2(netPresentValue),
            cashDiscountAmount = r2(cashDiscountAmount),
            cashDiscountNetProceeds = r2(cashDiscountNetProceeds),
            earlyPaymentNetAdvantage = r2(earlyPaymentNetAdvantage),
            isCashDiscountAdvantageous = isCashDiscountAdvantageous,
            dailyCostOfCapital = r2(dailyCost)
        )
    }

    /**
     * Financial evaluation of trade credit deferral prolongation (e.g. extending from 30 to 60, 90, or 120 days):
     * Computes additional working capital cost and APR of trade credit.
     */
    fun analyzeTermsProlongation(
        dealAmount: Double,
        originalDays: Int = 30,
        prolongedDays: Int = 60,
        annualInterestRatePct: Double = 18.0,
        cashDiscountPct: Double = 2.0,
        cashDiscountTermsDays: Int = 10
    ): PaymentTermsProlongation {
        val orig = calculate(dealAmount, originalDays, annualInterestRatePct, cashDiscountPct)
        val prolonged = calculate(dealAmount, prolongedDays, annualInterestRatePct, cashDiscountPct)

        val additionalDays = max(0, prolongedDays - originalDays)
        val additionalFinancingCost = max(0.0, prolonged.costOfCredit - orig.costOfCredit)
        val effectiveDiscountDelta = prolonged.effectiveDiscountPct - orig.effectiveDiscountPct

        val rates = tradeCreditRates(cashDiscountPct, prolongedDays, cashDiscountTermsDays)

        return PaymentTermsProlongation(
            dealAmount = r2(dealAmount),
            originalDays = originalDays,
            prolongedDays = prolongedDays,
            additionalDays = additionalDays,
            annualRatePct = r2(annualInterestRatePct),
            originalCostOfCredit = orig.costOfCredit,
            prolongedCostOfCredit = prolonged.costOfCredit,
            additionalFinancingCost = r2(additionalFinancingCost),
            effectiveDiscountIncreasePts = r2(effectiveDiscountDelta),
            tradeCreditApr = rates.aprPct,
            tradeCreditCompoundEarPct = rates.earPct
        )
    }

    /** Annual cost of forgoing a discount. The credit period starts at the discount deadline. */
    fun tradeCreditRates(discountPct: Double, dueDay: Int, discountDay: Int): TradeCreditRates {
        if (discountDay < 0 || dueDay <= discountDay || discountPct !in 0.0..<100.0) {
            return TradeCreditRates(null, null)
        }
        val days = dueDay - discountDay
        val discount = discountPct.toBigDecimal()
        val netPrice = 100.toBigDecimal() - discount
        val apr = (discount * 36500.toBigDecimal())
            .divide(netPrice * days.toBigDecimal(), 2, RoundingMode.HALF_EVEN).toDouble()
        val periodic = discount.divide(netPrice, MathContext.DECIMAL128).toDouble()
        // Check the range in log space, including the final conversion to percent.
        val exponent = ln1p(periodic) * 365.0 / days
        val ear = if (exponent > ln(Double.MAX_VALUE / 100.0)) null else {
            (expm1(exponent) * 100.0).takeIf { it.isFinite() }?.let {
                it.toBigDecimal().setScale(2, RoundingMode.HALF_EVEN).toDouble()
            }?.takeIf { it.isFinite() }
        }
        return TradeCreditRates(apr.takeIf { it.isFinite() }, ear)
    }
}

data class TradeCreditRates(val aprPct: Double?, val earPct: Double?) {
    val earOutOfRange: Boolean get() = aprPct != null && earPct == null
}

data class PaymentTermsProlongation(
    val dealAmount: Double,
    val originalDays: Int,
    val prolongedDays: Int,
    val additionalDays: Int,
    val annualRatePct: Double,
    val originalCostOfCredit: Double,
    val prolongedCostOfCredit: Double,
    val additionalFinancingCost: Double,
    val effectiveDiscountIncreasePts: Double,
    val tradeCreditApr: Double?,
    val tradeCreditCompoundEarPct: Double?
) {
    val isTradeCreditAprDefined: Boolean get() = tradeCreditApr != null
    val isTradeCreditEarOutOfRange: Boolean get() = isTradeCreditAprDefined && tradeCreditCompoundEarPct == null
}
