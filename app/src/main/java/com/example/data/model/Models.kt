package com.example.data.model

import java.math.BigDecimal
import java.util.UUID
import kotlin.math.ceil

enum class PaymentFrequency(val displayName: String, val periodsPerYear: Int) {
    WEEKLY("Weekly", 52),
    BIWEEKLY("Bi-Weekly", 26),
    MONTHLY("Monthly", 12),
    QUARTERLY("Quarterly", 4),
    ANNUALLY("Yearly", 1)
}

enum class AmortizationScheme(val displayName: String, val displayNameRu: String) {
    ANNUITY("Annuity", "Аннуитетный"),
    DIFFERENTIATED("Differentiated", "Дифференцированный")
}

data class CurrencyRate(
    val code: String,
    val name: String,
    val symbol: String,
    val rateToBaseUsd: Double // 1 USD = rateToBaseUsd units of this currency
)

data class AmortizationRow(
    val period: Int,
    val payment: Double,
    val principal: Double,
    val interest: Double,
    val remainingBalance: Double,
    val isGracePeriod: Boolean = false,
    val rateAppliedPct: Double = 0.0
)

data class AmortizationSummary(
    val periodicPayment: Double,
    val totalPayments: Double,
    val totalInterest: Double,
    val schedule: List<AmortizationRow>,
    val frequency: PaymentFrequency,
    val hasGracePeriod: Boolean = false,
    val gracePeriodsCount: Int = 0,
    val gracePeriodicPayment: Double = 0.0,
    val postGracePeriodicPayment: Double = 0.0,
    val graceInterestRatePct: Double = 0.0,
    val postGraceInterestRatePct: Double = 0.0,
    val totalGracePayments: Double = 0.0,
    val totalPostGracePayments: Double = 0.0,
    val isFloatingRate: Boolean = false,
    val floatingBenchmarkRatePct: Double = 0.0,
    val floatingSpreadPct: Double = 0.0,
    val effectiveAverageRatePct: Double = 0.0,
    // Custom Payment & Prepayment (Досрочное погашение)
    val customPayment: Double? = null,
    val isAccelerated: Boolean = false,
    val acceleratedPeriods: Int = 0,
    val periodsSaved: Int = 0,
    val interestSaved: Double = 0.0,
    // Professional Banking Fields (Аннуитет vs Дифференцированный, ПСК / IRR)
    val scheme: AmortizationScheme = AmortizationScheme.ANNUITY,
    val firstPeriodicPayment: Double = periodicPayment,
    val lastPeriodicPayment: Double = periodicPayment,
    val trueEffectiveAprPct: Double = effectiveAverageRatePct,
    val effectiveAnnualRatePct: Double = effectiveAverageRatePct,
    val inputError: String? = null,
    val hasFractionalPeriods: Boolean = false
)

data class LtvMetrics(
    val arpu: Double = 0.0, // Average Revenue Per User/Account per period
    val grossMarginPct: Double = 0.0,
    val churnRatePct: Double? = null,
    val cac: Double = 0.0, // Customer Acquisition Cost
    val ltv: Double? = null,
    val ltvCacRatio: Double? = null,
    val monthsToRecoverCac: Double = 0.0,
    val avgCustomerLifetimeMonths: Double? = null
)

data class FunnelStage(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val count: Int,
    val conversionRateFromPrev: Double = 100.0,
    val dropOffPct: Double = 0.0
)

data class FunnelSummary(
    val stages: List<FunnelStage>,
    val overallConversionPct: Double,
    val avgDealValue: Double,
    val totalPipelineValue: Double
)

data class MarginMarkupState(
    val cost: Double = 0.0,
    val sellingPrice: Double = 0.0,
    val grossProfit: Double = 0.0,
    val marginPct: Double = 0.0,
    val markupPct: Double = 0.0,
    // Preserve the ratio for thresholds and transfers. marginPct is the displayed value.
    val calculationMarginPct: Double = marginPct
)

data class PnlModel(
    val grossRevenue: Double = 0.0,
    val cogs: Double = 0.0,
    val operatingExpenses: Double = 0.0,
    val grossProfit: Double = 0.0,
    val grossMarginPct: Double = 0.0,
    val ebitda: Double = 0.0,
    val ebitdaMarginPct: Double = 0.0,
    val netProfit: Double = 0.0,
    val netMarginPct: Double = 0.0,
    val initialInvestment: Double = 0.0,
    val roiPct: Double = 0.0,
    val paybackMonths: Double = 0.0,
    val fixedCosts: Double = 0.0,
    val variableCostPerUnit: Double = 0.0,
    val pricePerUnit: Double = 0.0,
    val breakEvenUnits: Double = 0.0,
    val breakEvenRevenue: Double = 0.0,
    val isPaybackAchievable: Boolean = initialInvestment > 0.0,
    val isBreakEvenAttainable: Boolean = true,
    val breakEvenRequiredUnits: BigDecimal = BigDecimal.valueOf(ceil(breakEvenUnits)).setScale(0)
) {
    val hasInvestment: Boolean get() = initialInvestment > 0.0
    val hasActivity: Boolean get() = hasInvestment || grossRevenue != 0.0 || netProfit != 0.0
}

data class SavedDeal(
    val id: String = UUID.randomUUID().toString(),
    val title: String = "",
    val clientName: String = "",
    val currencyCode: String = "USD",
    val dealValue: Double = 0.0,
    val interestRatePct: Double = 0.0,
    val tenureMonths: Int = 0,
    val frequency: PaymentFrequency = PaymentFrequency.MONTHLY,
    val periodicPayment: Double = 0.0,
    val ltv: Double = 0.0,
    val ltvCacRatio: Double = 0.0,
    val marginPct: Double = 0.0,
    val markupPct: Double = 0.0,
    val roiPct: Double = 0.0,
    val paybackMonths: Double = 0.0,
    val updatedAt: Long = System.currentTimeMillis(),
    val createdBy: String = "local_user",
    val hasPlanFactData: Boolean = false,
    val planFactPlanPrice: Double = 0.0,
    val planFactPlanVolume: Int = 0,
    val planFactPlanCost: Double = 0.0,
    val planFactPlanDays: Int = 0,
    val planFactActualPrice: Double = 0.0,
    val planFactActualVolume: Int = 0,
    val planFactActualCost: Double = 0.0,
    val planFactActualDays: Int = 0,
    val planFactActualPenalties: Double = 0.0,
    val planFactCapitalRate: Double = 0.0,
    val hasDealTermsSnapshot: Boolean = false,
    val approvalStatus: String = "DRAFT",
    val dealSellingPrice: Double = 0.0,
    val dealNominalSellingPriceBeforeNpv: Double = 0.0,
    val dealIsNpvAdjusted: Boolean = false,
    val dealCostPrice: Double = 0.0,
    val dealVolumeUnits: Int = 0,
    val dealOnInvoiceDiscountPct: Double = 0.0,
    val dealOffInvoiceBonusPct: Double = 0.0,
    val dealLogisticsCostPerUnit: Double = 0.0,
    val dealPaymentTermsDays: Int = 0,
    val dealFinancingAnnualRatePct: Double = 0.0,
    val hasFinancingSnapshot: Boolean = false,
    val financingPrincipal: Double = 0.0,
    val financingDownPayment: Double = 0.0,
    val financingScheme: String = AmortizationScheme.ANNUITY.name,
    val financingIsGraceEnabled: Boolean = false,
    val financingGraceTenureMonths: Int = 0,
    val financingGraceInterestRatePct: Double = 0.0,
    val financingPostGraceInterestRatePct: Double = 0.0,
    val financingCustomPayment: Double = 0.0,
    val hasPnlSnapshot: Boolean = false,
    val pnlRevenue: Double = 0.0,
    val pnlCogs: Double = 0.0,
    val pnlOpex: Double = 0.0,
    val pnlInvestment: Double = 0.0,
    val pnlDurationMonths: Double = 0.0,
    val pnlFixedCosts: Double = 0.0,
    val pnlUnitPrice: Double = 0.0,
    val pnlUnitCost: Double = 0.0,
    val financingHasPostGraceRate: Boolean = false,
    val planFactActualFields: Int = 0,
    val planFactPlanIsNpvAdjusted: Boolean = false,
    val financingCustomGracePayment: Double? = null,
    // Empty for older deals. Core loan, P&L and approval fields remain authoritative.
    val moduleInputs: String = "",
    val ltvAvailable: Boolean? = null,
    val ratioAvailable: Boolean? = null
)
