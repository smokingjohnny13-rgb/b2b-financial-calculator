package com.example.data.repository

import com.example.data.model.AmortizationScheme
import com.example.data.model.PaymentFrequency
import com.example.data.model.SavedDeal

/** One field mapping for Firestore documents and the private offline archive. */
internal fun encodeDeal(safeDeal: SavedDeal): Map<String, Any> {
    return hashMapOf<String, Any>(
        "id" to safeDeal.id,
        "title" to safeDeal.title,
        "clientName" to safeDeal.clientName,
        "currencyCode" to safeDeal.currencyCode,
        "dealValue" to safeDeal.dealValue,
        "interestRatePct" to safeDeal.interestRatePct,
        // Firestore requires a positive integer even when hasFinancingSnapshot is false.
        "tenureMonths" to (if (safeDeal.tenureMonths == 0) 1 else safeDeal.tenureMonths),
        "frequency" to safeDeal.frequency.name,
        "periodicPayment" to safeDeal.periodicPayment,
        "ltv" to safeDeal.ltv,
        "ltvCacRatio" to safeDeal.ltvCacRatio,
        "marginPct" to safeDeal.marginPct,
        "markupPct" to safeDeal.markupPct,
        "roiPct" to safeDeal.roiPct,
        "paybackMonths" to safeDeal.paybackMonths,
        "updatedAt" to safeDeal.updatedAt,
        "createdBy" to safeDeal.createdBy,
        "hasPlanFactData" to safeDeal.hasPlanFactData,
        "planFactPlanPrice" to safeDeal.planFactPlanPrice,
        "planFactPlanVolume" to safeDeal.planFactPlanVolume,
        "planFactPlanCost" to safeDeal.planFactPlanCost,
        "planFactPlanDays" to safeDeal.planFactPlanDays,
        "planFactActualPrice" to safeDeal.planFactActualPrice,
        "planFactActualVolume" to safeDeal.planFactActualVolume,
        "planFactActualCost" to safeDeal.planFactActualCost,
        "planFactActualDays" to safeDeal.planFactActualDays,
        "planFactActualPenalties" to safeDeal.planFactActualPenalties,
        "planFactCapitalRate" to safeDeal.planFactCapitalRate,
        "planFactActualFields" to safeDeal.planFactActualFields,
        "planFactPlanIsNpvAdjusted" to safeDeal.planFactPlanIsNpvAdjusted,
        "hasDealTermsSnapshot" to safeDeal.hasDealTermsSnapshot,
        "approvalStatus" to safeDeal.approvalStatus,
        "dealSellingPrice" to safeDeal.dealSellingPrice,
        "dealNominalSellingPriceBeforeNpv" to safeDeal.dealNominalSellingPriceBeforeNpv,
        "dealIsNpvAdjusted" to safeDeal.dealIsNpvAdjusted,
        "dealCostPrice" to safeDeal.dealCostPrice,
        "dealVolumeUnits" to safeDeal.dealVolumeUnits,
        "dealOnInvoiceDiscountPct" to safeDeal.dealOnInvoiceDiscountPct,
        "dealOffInvoiceBonusPct" to safeDeal.dealOffInvoiceBonusPct,
        "dealLogisticsCostPerUnit" to safeDeal.dealLogisticsCostPerUnit,
        "dealPaymentTermsDays" to safeDeal.dealPaymentTermsDays,
        "dealFinancingAnnualRatePct" to safeDeal.dealFinancingAnnualRatePct,
        "hasFinancingSnapshot" to safeDeal.hasFinancingSnapshot,
        "financingPrincipal" to safeDeal.financingPrincipal,
        "financingDownPayment" to safeDeal.financingDownPayment,
        "financingScheme" to safeDeal.financingScheme,
        "financingIsGraceEnabled" to safeDeal.financingIsGraceEnabled,
        "financingGraceTenureMonths" to safeDeal.financingGraceTenureMonths,
        "financingGraceInterestRatePct" to safeDeal.financingGraceInterestRatePct,
        "financingPostGraceInterestRatePct" to safeDeal.financingPostGraceInterestRatePct,
        "financingHasPostGraceRate" to safeDeal.financingHasPostGraceRate,
        "financingCustomPayment" to safeDeal.financingCustomPayment,
        "hasPnlSnapshot" to safeDeal.hasPnlSnapshot,
        "pnlRevenue" to safeDeal.pnlRevenue,
        "pnlCogs" to safeDeal.pnlCogs,
        "pnlOpex" to safeDeal.pnlOpex,
        "pnlInvestment" to safeDeal.pnlInvestment,
        "pnlDurationMonths" to safeDeal.pnlDurationMonths,
        "pnlFixedCosts" to safeDeal.pnlFixedCosts,
        "pnlUnitPrice" to safeDeal.pnlUnitPrice,
        "pnlUnitCost" to safeDeal.pnlUnitCost
    ).apply {
        safeDeal.financingCustomGracePayment?.let { put("financingCustomGracePayment", it) }
        if (safeDeal.moduleInputs.isNotEmpty()) put("moduleInputs", safeDeal.moduleInputs)
        safeDeal.ltvAvailable?.let { put("ltvAvailable", it) }
        safeDeal.ratioAvailable?.let { put("ratioAvailable", it) }
    }
}

internal fun decodeDeal(fields: Map<String, Any?>, uid: String, id: String): SavedDeal {
    fun getString(key: String) = fields[key] as? String
    fun getBoolean(key: String) = fields[key] as? Boolean
    fun getLong(key: String) = (fields[key] as? Number)?.toLong()
    fun getDouble(key: String) = (fields[key] as? Number)?.toDouble()?.takeIf { it.isFinite() }
    val rawFrequency = getString("frequency")
    val parsedFrequency = enumValues<PaymentFrequency>()
        .firstOrNull { it.name == rawFrequency } ?: PaymentFrequency.MONTHLY
    return SavedDeal(
        id = getString("id") ?: id,
        title = getString("title") ?: "",
        clientName = getString("clientName") ?: "",
        currencyCode = getString("currencyCode") ?: "USD",
        dealValue = getDouble("dealValue") ?: 0.0,
        interestRatePct = getDouble("interestRatePct") ?: 0.0,
        tenureMonths = if (getBoolean("hasFinancingSnapshot") == false &&
            getLong("tenureMonths") == 1L && (getDouble("interestRatePct") ?: 0.0) == 0.0 &&
            (getDouble("periodicPayment") ?: 0.0) == 0.0) 0
            else (getLong("tenureMonths") ?: 0L).toInt(),
        frequency = parsedFrequency,
        periodicPayment = getDouble("periodicPayment") ?: 0.0,
        ltv = getDouble("ltv") ?: 0.0,
        ltvCacRatio = getDouble("ltvCacRatio") ?: 0.0,
        marginPct = getDouble("marginPct") ?: 0.0,
        markupPct = getDouble("markupPct") ?: 0.0,
        roiPct = getDouble("roiPct") ?: 0.0,
        paybackMonths = getDouble("paybackMonths") ?: 0.0,
        updatedAt = getLong("updatedAt") ?: System.currentTimeMillis(),
        createdBy = uid,
        hasPlanFactData = getBoolean("hasPlanFactData") ?: false,
        planFactPlanPrice = getDouble("planFactPlanPrice") ?: 0.0,
        planFactPlanVolume = (getLong("planFactPlanVolume") ?: 0L).toInt(),
        planFactPlanCost = getDouble("planFactPlanCost") ?: 0.0,
        planFactPlanDays = (getLong("planFactPlanDays") ?: 0L).toInt(),
        planFactActualPrice = getDouble("planFactActualPrice") ?: 0.0,
        planFactActualVolume = (getLong("planFactActualVolume") ?: 0L).toInt(),
        planFactActualCost = getDouble("planFactActualCost") ?: 0.0,
        planFactActualDays = (getLong("planFactActualDays") ?: 0L).toInt(),
        planFactActualPenalties = getDouble("planFactActualPenalties") ?: 0.0,
        planFactCapitalRate = getDouble("planFactCapitalRate") ?: 0.0,
        planFactActualFields = (getLong("planFactActualFields") ?: 0L).toInt(),
        planFactPlanIsNpvAdjusted = getBoolean("planFactPlanIsNpvAdjusted") ?: false,
        hasDealTermsSnapshot = getBoolean("hasDealTermsSnapshot") ?: false,
        approvalStatus = getString("approvalStatus")?.takeIf {
            it in listOf("DRAFT", "PENDING_APPROVAL", "APPROVED", "REJECTED")
        } ?: "DRAFT",
        dealSellingPrice = getDouble("dealSellingPrice") ?: 0.0,
        dealNominalSellingPriceBeforeNpv = getDouble("dealNominalSellingPriceBeforeNpv") ?: 0.0,
        dealIsNpvAdjusted = getBoolean("dealIsNpvAdjusted") ?: false,
        dealCostPrice = getDouble("dealCostPrice") ?: 0.0,
        dealVolumeUnits = (getLong("dealVolumeUnits") ?: 0L).toInt(),
        dealOnInvoiceDiscountPct = getDouble("dealOnInvoiceDiscountPct") ?: 0.0,
        dealOffInvoiceBonusPct = getDouble("dealOffInvoiceBonusPct") ?: 0.0,
        dealLogisticsCostPerUnit = getDouble("dealLogisticsCostPerUnit") ?: 0.0,
        dealPaymentTermsDays = (getLong("dealPaymentTermsDays") ?: 0L).toInt(),
        dealFinancingAnnualRatePct = getDouble("dealFinancingAnnualRatePct") ?: 0.0,
        hasFinancingSnapshot = getBoolean("hasFinancingSnapshot") ?: false,
        financingPrincipal = getDouble("financingPrincipal") ?: 0.0,
        financingDownPayment = getDouble("financingDownPayment") ?: 0.0,
        financingScheme = getString("financingScheme")?.takeIf {
            it in listOf(AmortizationScheme.ANNUITY.name, AmortizationScheme.DIFFERENTIATED.name)
        } ?: AmortizationScheme.ANNUITY.name,
        financingIsGraceEnabled = getBoolean("financingIsGraceEnabled") ?: false,
        financingGraceTenureMonths = (getLong("financingGraceTenureMonths") ?: 0L).toInt(),
        financingGraceInterestRatePct = getDouble("financingGraceInterestRatePct") ?: 0.0,
        financingPostGraceInterestRatePct = getDouble("financingPostGraceInterestRatePct") ?: 0.0,
        financingHasPostGraceRate = getBoolean("financingHasPostGraceRate") ?: false,
        financingCustomPayment = getDouble("financingCustomPayment") ?: 0.0,
        financingCustomGracePayment = getDouble("financingCustomGracePayment"),
        hasPnlSnapshot = getBoolean("hasPnlSnapshot") ?: false,
        pnlRevenue = getDouble("pnlRevenue") ?: 0.0,
        pnlCogs = getDouble("pnlCogs") ?: 0.0,
        pnlOpex = getDouble("pnlOpex") ?: 0.0,
        pnlInvestment = getDouble("pnlInvestment") ?: 0.0,
        pnlDurationMonths = getDouble("pnlDurationMonths") ?: 0.0,
        pnlFixedCosts = getDouble("pnlFixedCosts") ?: 0.0,
        pnlUnitPrice = getDouble("pnlUnitPrice") ?: 0.0,
        moduleInputs = getString("moduleInputs")?.takeIf { it.length <= 131072 }.orEmpty(),
        ltvAvailable = getBoolean("ltvAvailable"),
        ratioAvailable = getBoolean("ratioAvailable"),
        pnlUnitCost = getDouble("pnlUnitCost") ?: 0.0
    )
}
