package com.example.domain.calculator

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
    val factoringRequiredPriceUpliftPct: Double = 0.0,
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
        val safeRev = max(0.0, dealRevenue)
        val safeCogs = max(0.0, cogsTotal)
        val safePrepaidPct = prepaidPct.coerceIn(0.0, 100.0)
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
        val ar = safeRev * (safeDso.toDouble() / 365.0)
        val inv = safeCogs * (safeDio.toDouble() / 365.0)
        val ap = supplierBal * (safeDpo.toDouble() / 365.0)
        val nwc = max(0.0, ar + inv - ap)

        // --- P2: Factoring of Accounts Receivable (covering identical cash dates) ---
        val safeAdvPct = factoringAdvancePct.coerceIn(0.0, 100.0)
        val safeFeePct = max(0.0, factoringFeePct)
        val safeFactRate = max(0.0, factoringInterestRatePct) / 100.0

        val advanceAmount = safeRev * (safeAdvPct / 100.0)
        val serviceFee = safeRev * (safeFeePct / 100.0)
        val factoringInterest = advanceAmount * safeFactRate * (safeDso.toDouble() / 365.0)
        val totalFactCost = serviceFee + factoringInterest

        val isFactoringApplicable = advanceAmount > 0.0 && safeDso > 0
        val factApr = if (isFactoringApplicable) {
            (totalFactCost / advanceAmount) * (365.0 / safeDso.toDouble()) * 100.0
        } else {
            0.0
        }
        val netImmediateCash = max(0.0, advanceAmount - totalFactCost)
        val priceUplift = if (safeRev > 0) (totalFactCost / safeRev) * 100.0 else 0.0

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
            accountsReceivable = r2(ar),
            inventoryValue = r2(inv),
            accountsPayable = r2(ap),
            netWorkingCapital = r2(nwc),
            factoringAdvancePct = r2(safeAdvPct),
            factoringFeePct = r2(safeFeePct),
            factoringInterestRatePct = r2(factoringInterestRatePct),
            factoringAdvanceAmount = r2(advanceAmount),
            factoringServiceFee = r2(serviceFee),
            factoringInterestCost = r2(factoringInterest),
            factoringTotalCost = r2(totalFactCost),
            factoringAprPct = r2(factApr),
            factoringNetImmediateCash = r2(netImmediateCash),
            factoringRequiredPriceUpliftPct = r2(priceUplift),
            factoringVsOverdraftSavings = r2(savingsVsOverdraft),
            isFactoringCheaper = isFactoringCheaper,
            factoringBridgeOverdraftCost = r2(bridgeOverdraftCost),
            factoringScenarioTotalCost = r2(factoringScenarioTotalCost),
            isFactoringApplicable = isFactoringApplicable
        )
    }
}
