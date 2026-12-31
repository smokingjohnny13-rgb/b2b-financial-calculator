package com.example.domain.calculator

import java.math.BigDecimal
import java.math.RoundingMode
import kotlin.math.max
import kotlin.math.round

data class CashGapResult(
    val dealRevenue: Double,
    val cogsTotal: Double,
    val prepaymentsDayZero: Double,
    val supplierBalance: Double,
    val supplierPayDays: Int, // DPO
    val customerPayDays: Int, // DSO
    val inventoryDays: Int,   // DIO
    val cashConversionCycleDays: Int, // DIO + DSO - DPO
    val totalCashGapDays: Int, // (inventoryDays + customerPayDays)
    val peakCashDeficit: Double,
    val overdraftRatePct: Double,
    val overdraftCost: Double,
    val nominalProfit: Double,
    val nominalMarginPct: Double,
    val cashAdjustedProfit: Double,
    val cashAdjustedMarginPct: Double,
    // P2: Working Capital (NWC) & Factoring Arbitrage
    val accountsReceivable: Double = 0.0,
    val inventoryValue: Double = 0.0,
    val accountsPayable: Double = 0.0,
    val netWorkingCapital: Double = 0.0,
    val factoringAdvancePct: Double = 0.0,
    val factoringFeePct: Double = 0.0,
    val factoringInterestRatePct: Double = 0.0,
    val factoringAdvanceAmount: Double = 0.0,
    val factoringServiceFee: Double = 0.0,
    val factoringInterestCost: Double = 0.0,
    val factoringTotalCost: Double = 0.0,
    val factoringAprPct: Double = 0.0,
    val factoringNetImmediateCash: Double = 0.0,
    // null when factoring is inapplicable or the target cannot be reached.
    val factoringRequiredPriceUpliftPct: BigDecimal? = null,
    val factoringMinimumInvoice: BigDecimal? = null,
    val factoringCostSharePct: BigDecimal? = null,
    val factoringVsOverdraftSavings: Double = 0.0,
    val isFactoringCheaper: Boolean = false,
    val factoringBridgeOverdraftCost: Double = 0.0,
    val factoringScenarioTotalCost: Double = factoringTotalCost,
    val isFactoringApplicable: Boolean = false
)

object CashGapEngine {
    private fun r2(value: Double): Double = round(value * 100.0) / 100.0

    /**
     * Models Cash Conversion Cycle (CCC), Net Working Capital (NWC),
     * overdraft bridge financing, and invoice factoring arbitrage.
     */
    fun calculate(
        dealRevenue: Double = 0.0,
        cogsTotal: Double = 0.0,
        prepaidPct: Double = 0.0,
        supplierPayDays: Int = 0,
        customerPayDays: Int = 0,
        inventoryDays: Int = 0,
        overdraftRatePct: Double = 0.0,
        factoringAdvancePct: Double = 0.0,
        factoringFeePct: Double = 0.0,
        factoringInterestRatePct: Double = 0.0
    ): CashGapResult {
        fun nonnegative(x: Double) = if (x.isFinite() && x > 0) x else 0.0
        val safeRev = nonnegative(dealRevenue)
        val safeCogs = nonnegative(cogsTotal)
        val safePrepaidPct = nonnegative(prepaidPct).coerceAtMost(100.0)
        val prepayDay0 = safeCogs * (safePrepaidPct / 100.0)
        val supplierBal = max(0.0, safeCogs - prepayDay0)
        val safeDpo = max(0, supplierPayDays)
        val safeDso = max(0, customerPayDays)
        val safeDio = max(0, inventoryDays)
        val safeRate = max(0.0, overdraftRatePct) / 100.0

        val ccc = safeDio + safeDso - safeDpo
        val totalOutDays = safeDio + safeDso

        // Prepayment (customs, freight, advance) is tied up for totalOutDays
        val interestPrepay = prepayDay0 * safeRate * (totalOutDays.toDouble() / 365.0)

        // Balance owed to supplier is paid at day safeDpo, tied up until day totalOutDays
        val supplierOutDays = max(0, totalOutDays - safeDpo)
        val interestSupplier = supplierBal * safeRate * (supplierOutDays.toDouble() / 365.0)

        val totalOverdraftCost = interestPrepay + interestSupplier
        val nominalProfit = safeRev - safeCogs
        val nominalMarginPct = if (safeRev > 0) (nominalProfit / safeRev) * 100.0 else 0.0

        val cashAdjProfit = nominalProfit - totalOverdraftCost
        val cashAdjMarginPct = if (safeRev > 0) (cashAdjProfit / safeRev) * 100.0 else 0.0

        // --- P2: Net Working Capital (NWC) Breakdown ---
        // Only the deferred supplier balance (after Day-0 prepayment) creates Accounts Payable.
        // Keep the sign of operating NWC. Round the sum once, independently of its displayed parts.
        val year = 365.toBigDecimal()
        val revenue = safeRev.toBigDecimal()
        val costs = safeCogs.toBigDecimal()
        val deferred = costs * (BigDecimal.ONE - safePrepaidPct.toBigDecimal().movePointLeft(2))
        val receivableDays = revenue * safeDso.toBigDecimal()
        val inventoryCostDays = costs * safeDio.toBigDecimal()
        val payableDays = deferred * safeDpo.toBigDecimal()
        fun annualized(value: BigDecimal) = value.divide(year, 2, RoundingMode.HALF_EVEN).toDouble()
        val nwc = annualized(receivableDays + inventoryCostDays - payableDays)

        // --- P2: Factoring of Accounts Receivable (covering identical cash dates) ---
        val safeAdvPct = nonnegative(factoringAdvancePct).coerceAtMost(100.0)
        val safeFeePct = nonnegative(factoringFeePct)
        val safeFactRate = nonnegative(factoringInterestRatePct).toBigDecimal().movePointLeft(2)

        // Fee on the invoice, interest on the advance. Keep the 365 denominator
        // until the final division, including at the boundary where nothing is retained.
        val advanceShare = safeAdvPct.toBigDecimal().movePointLeft(2)
        val feeShare = safeFeePct.toBigDecimal().movePointLeft(2)
        val interestWeight = advanceShare * safeFactRate * safeDso.toBigDecimal()
        val costWeight = feeShare * year + interestWeight
        val retainedWeight = year - costWeight
        val advanceAmount = (revenue * advanceShare).toDouble()
        val serviceFee = revenue * feeShare
        val interestDays = revenue * interestWeight
        val totalCostDays = revenue * costWeight
        val isFactoringApplicable = advanceAmount > 0.0 && safeDso > 0
        val canRecover = factoringFeePct.isFinite() && factoringInterestRatePct.isFinite() &&
            isFactoringApplicable && retainedWeight.signum() > 0
        // Invoice * (1 - cost share) >= original revenue. Round each quote up
        // independently. The overdraft bridge is not a proportional invoice charge.
        val minimumInvoice = if (canRecover)
            (revenue * year).divide(retainedWeight, 2, RoundingMode.CEILING) else null
        val priceUplift = if (canRecover)
            costWeight.movePointRight(2).divide(retainedWeight, 2, RoundingMode.CEILING) else null
        val costSharePct = if (isFactoringApplicable)
            costWeight.movePointRight(2).divide(year, 2, RoundingMode.HALF_EVEN) else null
        val totalFactCost = totalCostDays.divide(year, java.math.MathContext.DECIMAL128).toDouble()
        val factApr = if (isFactoringApplicable) {
            (totalFactCost / advanceAmount) * (365.0 / safeDso.toDouble()) * 100.0
        } else {
            0.0
        }
        val netImmediateCash = max(0.0, advanceAmount - totalFactCost)

        // Timeline bridge overdraft still required alongside factoring:
        // 1) Pre-invoice [0, DIO]: prepayDay0 for DIO days + supplierBal for max(0, DIO - DPO) days.
        val preInvoiceBridgeCost =
            prepayDay0 * safeRate * (safeDio.toDouble() / 365.0) +
                supplierBal * safeRate * (max(0, safeDio - safeDpo).toDouble() / 365.0)

        // 2) Post-invoice [DIO, DIO + DSO]: factor withholds totalFactCost upfront, leaving netImmediateCash to cover outlays.
        val dsoBeforeDpo = max(0, minOf(safeDpo, totalOutDays) - safeDio)
        val dsoAfterDpo = max(0, totalOutDays - max(safeDio, safeDpo))
        val uncoveredPrepayDuringDso = max(0.0, prepayDay0 - netImmediateCash)
        val uncoveredTotalDuringDso = max(0.0, safeCogs - netImmediateCash)
        val postInvoiceResidualCost =
            uncoveredPrepayDuringDso * safeRate * (dsoBeforeDpo.toDouble() / 365.0) +
                uncoveredTotalDuringDso * safeRate * (dsoAfterDpo.toDouble() / 365.0)

        val bridgeOverdraftCost = preInvoiceBridgeCost + postInvoiceResidualCost
        val factoringScenarioTotalCost = totalFactCost + bridgeOverdraftCost
        val savingsVsOverdraft = totalOverdraftCost - factoringScenarioTotalCost
        val isFactoringCheaper = isFactoringApplicable &&
            netImmediateCash > 0.0 &&
            factoringScenarioTotalCost < totalOverdraftCost

        // Supplier balance is only a pre-collection cash deficit if DPO falls before customer payment (DIO + DSO)
        val peakDeficit = if (safeDpo < totalOutDays) safeCogs else prepayDay0

        return CashGapResult(
            dealRevenue = r2(safeRev),
            cogsTotal = r2(safeCogs),
            prepaymentsDayZero = r2(prepayDay0),
            supplierBalance = r2(supplierBal),
            supplierPayDays = safeDpo,
            customerPayDays = safeDso,
            inventoryDays = safeDio,
            cashConversionCycleDays = ccc,
            totalCashGapDays = totalOutDays,
            peakCashDeficit = r2(peakDeficit),
            overdraftRatePct = r2(overdraftRatePct),
            overdraftCost = r2(totalOverdraftCost),
            nominalProfit = r2(nominalProfit),
            nominalMarginPct = r2(nominalMarginPct),
            cashAdjustedProfit = r2(cashAdjProfit),
            cashAdjustedMarginPct = r2(cashAdjMarginPct),
            accountsReceivable = annualized(receivableDays),
            inventoryValue = annualized(inventoryCostDays),
            accountsPayable = annualized(payableDays),
            netWorkingCapital = nwc,
            factoringAdvancePct = r2(safeAdvPct),
            factoringFeePct = r2(safeFeePct),
            factoringInterestRatePct = r2(nonnegative(factoringInterestRatePct)),
            factoringAdvanceAmount = r2(advanceAmount),
            factoringServiceFee = serviceFee.setScale(2, RoundingMode.HALF_EVEN).toDouble(),
            factoringInterestCost = annualized(interestDays),
            factoringTotalCost = annualized(totalCostDays),
            factoringAprPct = r2(factApr),
            factoringNetImmediateCash = r2(netImmediateCash),
            factoringRequiredPriceUpliftPct = priceUplift,
            factoringMinimumInvoice = minimumInvoice,
            factoringCostSharePct = costSharePct,
            factoringVsOverdraftSavings = r2(savingsVsOverdraft),
            isFactoringCheaper = isFactoringCheaper,
            factoringBridgeOverdraftCost = r2(bridgeOverdraftCost),
            factoringScenarioTotalCost = r2(factoringScenarioTotalCost),
            isFactoringApplicable = isFactoringApplicable
        )
    }
}
