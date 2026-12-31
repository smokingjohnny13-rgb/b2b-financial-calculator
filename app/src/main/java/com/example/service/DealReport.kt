package com.example.service

import com.example.data.model.*
import com.example.domain.calculator.*
import java.text.NumberFormat
import java.util.Locale
import java.util.Properties

/** Published totals belong to this particular archive entry, never to the currently open customer. */
internal data class AccountMetrics(
    val arpu: Double?, val margin: Double?, val churn: Double?, val cac: Double?,
    val ltv: Double?, val ratio: Double?
) {
    fun summary(currency: String): String = listOfNotNull(
        ltv?.let { "LTV ${amount(it)} $currency" },
        cac?.let { "CAC ${amount(it)} $currency" },
        ratio?.let { "LTV/CAC ${amount(it)}×" }
    ).joinToString("   ·   ")

    companion object {
        fun amount(value: Double): String = String.format(Locale.US, "%.2f", value)
    }
}

internal fun SavedDeal.accountMetrics(): AccountMetrics? {
    val p = Properties()
    val readable = moduleInputs.startsWith("v1\n") && moduleInputs.length <= 131072 &&
        runCatching { p.load(moduleInputs.substring(3).reader()) }.isSuccess
    fun number(name: String): Double? = if (!readable) null else
        p.getProperty("ltv.$name")?.replace(',', '.')?.toDoubleOrNull()?.takeIf { it.isFinite() }
    val arpu = number("arpu")
    val margin = number("gm")
    val churn = number("churn")?.takeIf { it in 0.0..100.0 }
    val cac = number("cac")
    // In the legacy schema zero was also the default when no calculation had been performed.
    val lifetime = ltv.takeIf { it.isFinite() && ltvAvailable != false &&
        if (readable) arpu != null && margin != null && churn != null && churn > 0
        else ltvAvailable == true || it != 0.0 }
    val ratio = ltvCacRatio.takeIf { it.isFinite() && ratioAvailable != false && lifetime != null &&
        if (readable) cac != null && cac > 0 else ratioAvailable == true || it != 0.0 }
    if (listOf(arpu, margin, churn, cac, lifetime, ratio).all { it == null }) return null
    return AccountMetrics(arpu, margin, churn, cac, lifetime, ratio)
}

/** A frozen selection of modeled modules. Null means absent, distinct from an explicit zero. */
internal data class DealReport(
    val deal: SavedDeal,
    val scoring: DealScoringResult?,
    val cashGap: CashGapResult?,
    val pnl: PnlModel?,
    val amortization: List<AmortizationRow>,
    val planFact: PlanFactResult?,
    val pricing: MarginMarkupState? = null,
    val waterfall: PriceWaterfallResult? = null,
    val landed: LandedCostResult? = null,
    val giveGet: GiveGetResult? = null,
    val tornado: TornadoAnalysisResult? = null,
    val loan: AmortizationSummary? = null,
    val status: DealApprovalStatus? = null
) {
    val account = deal.accountMetrics()
    val currency get() = deal.currencyCode
    val hasTerms: Boolean get() = scoring != null || deal.hasDealTermsSnapshot ||
        (deal.moduleInputs.isEmpty() && deal.dealValue != 0.0 && !deal.hasFinancingSnapshot)
    val isEmpty: Boolean get() = !hasTerms && account == null && pricing == null && waterfall == null &&
        landed == null && giveGet == null && loan == null && cashGap == null && pnl == null && planFact == null
    fun tables(): List<ReportTable> = buildList {
        val cur = currency
        val money = NumberFormat.getNumberInstance(Locale.US).apply {
            isGroupingUsed = false
            minimumFractionDigits = 2
            maximumFractionDigits = 6
        }
        val percent = NumberFormat.getNumberInstance(Locale.US).apply { maximumFractionDigits = 2 }
        account?.let { a ->
            table("SAAS & UNIT ECONOMICS", "Metric", "Value", "Unit") {
                a.arpu?.let { row("Monthly ARPU", money.format(it), cur) }
                a.margin?.let { row("Gross Margin %", it, "%") }
                a.churn?.let { row("Monthly Churn %", it, "%") }
                a.cac?.let { row("CAC", AccountMetrics.amount(it), cur) }
                if (a.ltv != null) row("LTV", AccountMetrics.amount(a.ltv), cur)
                else if (a.churn == 0.0 && a.arpu != null && a.margin != null) row("LTV", "Unbounded", cur)
                if (a.ratio != null) row("LTV/CAC", AccountMetrics.amount(a.ratio), "x")
                else if (a.cac == 0.0 || a.churn == 0.0) row("LTV/CAC", "N/A", "x")
                if (a.arpu != null && a.margin != null && a.cac != null && a.cac > 0 && a.arpu > 0 && a.margin > 0) {
                    val metrics = LtvCalculator.calculate(a.arpu, a.margin, a.churn, a.cac)
                    row("CAC payback", money.format(metrics.monthsToRecoverCac), "Months")
                }
            }
        }
        pricing?.let {
            table("PRICING", "Metric", "Value", "Unit") {
                row("Unit cost", it.cost, cur)
                row("Selling price", it.sellingPrice, cur)
                row("Gross profit per unit", it.grossProfit, cur)
                row("Margin %", it.marginPct, "%")
                row("Markup %", it.markupPct, "%")
            }
        }
        waterfall?.let {
            table("PRICE WATERFALL", "Metric", "Value", "Unit") {
                row("Shelf price", it.shelfRspWithVat, cur)
                row("Excluding VAT", it.priceExVat, cur)
                row("Retail margin", it.retailerMarginAmount, cur)
                row("Front discount", it.frontDiscountAmount, cur)
                row("Invoice", it.invoicePrice, cur)
                row("Rebate", it.backBonusAmount, cur)
                row("Logistics", it.logisticsCostPerUnit, cur)
                row("Net-Net", it.netNetPrice, cur)
                row("COGS", it.supplierCogs, cur)
                row("Gross profit per unit", it.supplierGrossProfit, cur)
                row("Supplier margin", it.supplierMarginPct, "%")
            }
        }
        landed?.let {
            table("LANDED COST", "Metric", "Value", "Unit") {
                row("Coefficient", it.coefficient, "x")
                row("Cash outlay", it.landedCost, cur)
                row("Recoverable VAT", it.recoverableVat, cur)
                row("Inventory cost", it.inventoryCost, cur)
            }
        }
        financialTables()
        giveGet?.let {
            val g = PdfExportService.buildGiveGetSectionSnapshot(it, money, percent)
            if (g.isModeled) table("GIVE & GET ($cur)", "Concession", "Terms") {
                row(g.concessionTitle, g.concessionCostLine)
                row("Counteroffer", g.counterVolumeLine)
                row("Price", g.counterPriceLine)
                row("Negotiation", g.scriptText)
            }
        }
        tornado?.let {
            val t = PdfExportService.buildTornadoSectionSnapshot(it, money, percent)
            if (t.isModeled) table("SENSITIVITY ($cur)", "Factor", "Baseline", "EBITDA impact", "Impact %", "Leverage") {
                t.rows.forEach { r -> row(r.a, r.b, r.c, r.d, r.e) }
            }
        }
    }

    private fun MutableList<ReportTable>.financialTables() {
        val cur = currency
        if (hasTerms) {
            table("1. EXECUTIVE METRICS & DEAL APPROVAL", "Metric", "Value", "Unit", "Details") {
                if (scoring != null) {
                    row("Contract revenue", scoring.totalRevenue, cur, status?.labelEn ?: deal.approvalStatus)
                    row("Volume", scoring.volumeUnits, "Units", "Contract quantity")
                    row("Net-Net Selling Price", scoring.netNetPrice, cur, "Base List Price: ${scoring.sellingPrice}")
                    row("Net-Net Margin %", scoring.netNetMarginPct, "%", "Gross Margin: ${scoring.grossMarginPct}%")
                    row("Margin Erosion", scoring.marginErosionPts, "p.p.", "Discounts & Rebates deduction")
                    row("Cost of Deferral", "-${scoring.costOfDeferralAmount}", cur, "${scoring.paymentTermsDays} days deferral")
                    row("Deal Risk Score", scoring.riskScore, "Points (0-100)", "Level: ${scoring.scoringLevel.name}")
                    row("Net Profit After Capital Cost", scoring.profitAfterCostOfCapital, cur, "Profit post financing cost")
                } else {
                    row("Contract Value", deal.dealValue, cur, "Nominal value")
                    row("Margin %", deal.marginPct, "%", "Gross profit percentage")
                    row("Markup %", deal.markupPct, "%", "Price multiplier over cost")
                }
            }
        }
        if (cashGap != null) {
            table("2. NET WORKING CAPITAL (NWC) & FACTORING ARBITRAGE (P2)", "Indicator", "Value", "Unit", "Note") {
                row("Contract Revenue", cashGap.dealRevenue, cur, "Total deal turnover")
                row("Total COGS", cashGap.cogsTotal, cur, "Direct cost of goods")
                row("DSO (Days Sales Outstanding)", cashGap.customerPayDays, "Days", "Customer payment deferral")
                row("DIO (Days Inventory Outstanding)", cashGap.inventoryDays, "Days", "Transit & warehouse storage")
                row("DPO (Days Payables Outstanding)", cashGap.supplierPayDays, "Days", "Supplier deferral")
                row("Cash Conversion Cycle (CCC)", cashGap.cashConversionCycleDays, "Days", "Operating cash gap duration")
                row("Accounts Receivable (AR)", cashGap.accountsReceivable, cur, "Tied up in unpaid client invoices")
                row("Inventory Capital (Inv)", cashGap.inventoryValue, cur, "Tied up in goods/warehouse")
                row("Accounts Payable (AP)", cashGap.accountsPayable, cur, "Funded by suppliers")
                row("Net Working Capital (NWC)", cashGap.netWorkingCapital, cur, "Operating AR + Inv - AP (signed)")
                row("Factoring Advance Rate", cashGap.factoringAdvancePct, "%", "Immediate funding percentage")
                row("Immediate Cash Day 0", cashGap.factoringNetImmediateCash, cur, "Funded on shipment date")
                row("Total Factoring Fee & Interest", cashGap.factoringTotalCost, cur, "Direct factoring expense")
                row("Factoring Bridge Overdraft", cashGap.factoringBridgeOverdraftCost, cur, "Pre-invoice & uncovered gap overdraft")
                row("Factoring Scenario Total Cost", cashGap.factoringScenarioTotalCost, cur, "Factoring + bridge overdraft total")
                row("Effective Factoring APR", cashGap.factoringAprPct, "%", "Annualized factoring cost")
                val unavailable = if (cashGap.isFactoringApplicable) "Not achievable" else "Not applicable"
                row("Factoring Cost Share", cashGap.factoringCostSharePct ?: "Not applicable", "%", "Direct costs divided by invoice")
                row("Required Price Uplift %", cashGap.factoringRequiredPriceUpliftPct ?: unavailable, "%", "Rounded up to 0.01 percentage points")
                row("Minimum Invoice", cashGap.factoringMinimumInvoice ?: unavailable, cur, "Covers fee and interest only")
                row("Alternative Overdraft Cost", cashGap.overdraftCost, cur, "Pure bank overdraft comparison")
                val strategy = when {
                    !cashGap.isFactoringApplicable -> "Bank Overdraft (Factoring has 0% advance / 0 DSO)"
                    cashGap.isFactoringCheaper -> "Factoring Arbitrage (Cheaper than bank)"
                    else -> "Bank Overdraft (Cheaper than factor)"
                }
                row("Recommended Capital Strategy", strategy, "-", "Underwriting verdict")
            }
        }
        if (pnl != null) {
            table("3. CONTRACT P&L & BREAK-EVEN ANALYTICS", "Financial Line", "Amount ($cur)", "Percentage (%)", "Note") {
                row("Initial investment", pnl.initialInvestment, cur)
                row("Gross Revenue", pnl.grossRevenue, if (pnl.grossRevenue == 0.0) "—" else "100.0%")
                row("Cost of Goods Sold (COGS)", pnl.cogs, "${if (pnl.grossRevenue > 0) String.format(Locale.US, "%.1f", pnl.cogs / pnl.grossRevenue * 100.0) else "0.0"}%")
                row("Gross Profit", pnl.grossProfit, "${if (pnl.grossRevenue > 0) String.format(Locale.US, "%.1f", pnl.grossProfit / pnl.grossRevenue * 100.0) else "0.0"}%")
                row("Operating Expenses (OPEX)", pnl.operatingExpenses, "${if (pnl.grossRevenue > 0) String.format(Locale.US, "%.1f", pnl.operatingExpenses / pnl.grossRevenue * 100.0) else "0.0"}%")
                row("EBITDA", pnl.ebitda, "${if (pnl.grossRevenue > 0) String.format(Locale.US, "%.1f", pnl.ebitda / pnl.grossRevenue * 100.0) else "0.0"}%")
                row("Net Profit", pnl.netProfit, "${if (pnl.grossRevenue > 0) String.format(Locale.US, "%.1f", pnl.netProfit / pnl.grossRevenue * 100.0) else "0.0"}%")
                val roi = if (pnl.hasInvestment) pnl.roiPct.toString() else "No investment"
                row("Net ROI %", roi, "%", "Return on invested capital")
                val breakEvenUnitsCell = if (!pnl.isBreakEvenAttainable) "Unattainable" else pnl.breakEvenRequiredUnits.toPlainString()
                val breakEvenRevCell = if (!pnl.isBreakEvenAttainable) "Unattainable" else pnl.breakEvenRevenue.toString()
                val paybackCell = when {
                    !pnl.hasInvestment -> "No investment"
                    !pnl.isPaybackAchievable -> "Does not pay back"
                    else -> pnl.paybackMonths.toString()
                }
                row("Break-Even Units", breakEvenUnitsCell, "Units", "Zero-profit sales volume (rounded up)")
                row("Break-Even Revenue", breakEvenRevCell, cur, "Zero-profit billing volume")
                row("Capital Payback Horizon", paybackCell, if (pnl.hasInvestment && pnl.isPaybackAchievable) "Months" else "-", "Investment recovery period")
            }
        }
        if (amortization.isNotEmpty()) {
            loan?.let { summary ->
                table("LOAN TERMS", "Metric", "Value", "Unit") {
                    row("Principal", deal.financingPrincipal, cur)
                    row("Down payment", deal.financingDownPayment, cur)
                    row("Tenure", deal.tenureMonths, "Months")
                    row("Total payments", summary.totalPayments, cur)
                    row("Interest", summary.totalInterest, cur)
                }
            }
            table("4. FINANCING AMORTIZATION SCHEDULE", "Period", "Installment Payment ($cur)", "Principal Repaid ($cur)", "Interest Paid ($cur)", "Remaining Balance ($cur)", "Type", "APR %") {
                for (item in amortization) {
                    val typeLabel = if (item.isGracePeriod) "Grace Period" else "Standard Installment"
                    row(item.period, item.payment, item.principal, item.interest, item.remainingBalance, typeLabel, item.rateAppliedPct)
                }
            }
        }
        if (planFact != null) {
            table("5. PLAN-FACT VARIANCE BRIDGE", "Indicator", "Plan", "Actual", "Delta / Impact", "Unit", "Note") {
                if (!planFact.hasActualData || planFact.status == com.example.domain.calculator.PlanFactHealthStatus.PENDING_ACTUALS) {
                    row("Unit Selling Price", planFact.planPrice, "Pending", "—", cur, "Per unit")
                    row("Sales Volume", planFact.planVolume, "Pending", "—", "Units", "Shipped quantity")
                    row("Unit COGS", planFact.planCost, "Pending", "—", cur, "Cost variance per unit")
                    row("Payment Deferral (DSO)", planFact.planDays, "Pending", "—", "Days", "At ${planFact.capitalRatePct}% capital rate")
                    row("Revenue", planFact.planRevenue, "Pending", "—", cur, "—")
                    row("Gross Profit", planFact.planGrossProfit, "Pending", "—", cur, "Gross Margin: ${planFact.planMarginPct}% -> —")
                    row("Deferral Financing Cost", planFact.planDeferralCost, "Pending", "—", cur, "Working capital drag")
                    row("Penalties & Claims", "0.0", "Pending", "—", cur, "Contractual deductions")
                    row("Net Profit", planFact.planNetProfit, "Pending", "—", cur, "—")
                    row("1. Volume Effect", "-", "-", "—", cur, "ΔQ × Plan Unit Margin")
                    row("2. Price Effect", "-", "-", "—", cur, "ΔP × Actual Volume")
                    row("3. Cost / COGS Effect", "-", "-", "—", cur, "ΔCOGS × Actual Volume")
                    row("4. DSO Deferral Effect", "-", "-", "—", cur, "Excess deferral financing")
                    row("5. Penalties Effect", "-", "-", "—", cur, "Commercial claims & write-offs")
                    row("Variance Bridge Status", planFact.status.name, "-", planFact.verdictEn, "-", "Executive summary")
                } else {
                    row("Unit Selling Price", planFact.planPrice, planFact.actualPrice, planFact.actualPrice - planFact.planPrice, cur, "Per unit")
                    row("Sales Volume", planFact.planVolume, planFact.actualVolume, planFact.actualVolume - planFact.planVolume, "Units", "Shipped quantity")
                    row("Unit COGS", planFact.planCost, planFact.actualCost, planFact.planCost - planFact.actualCost, cur, "Cost variance per unit")
                    row("Payment Deferral (DSO)", planFact.planDays, planFact.actualDays, planFact.actualDays - planFact.planDays, "Days", "At ${planFact.capitalRatePct}% capital rate")
                    row("Revenue", planFact.planRevenue, planFact.actualRevenue, planFact.revenueDelta, cur, "${planFact.revenueDeltaPct}%")
                    row("Gross Profit", planFact.planGrossProfit, planFact.actualGrossProfit, planFact.grossProfitDelta, cur, "Gross Margin: ${planFact.planMarginPct}% -> ${planFact.actualMarginPct}%")
                    row("Deferral Financing Cost", planFact.planDeferralCost, planFact.actualDeferralCost, planFact.dsoDeferralEffectProfit, cur, "Working capital drag")
                    row("Penalties & Claims", "0.0", planFact.actualPenalties, planFact.penaltiesEffectProfit, cur, "Contractual deductions")
                    row("Net Profit", planFact.planNetProfit, planFact.actualNetProfit, planFact.netProfitDelta, cur, "${planFact.netProfitDeltaPct}%")
                    row("1. Volume Effect", "-", "-", planFact.volumeEffectProfit, cur, "ΔQ × Plan Unit Margin")
                    row("2. Price Effect", "-", "-", planFact.priceEffectProfit, cur, "ΔP × Actual Volume")
                    row("3. Cost / COGS Effect", "-", "-", planFact.costEffectProfit, cur, "ΔCOGS × Actual Volume")
                    row("4. DSO Deferral Effect", "-", "-", planFact.dsoDeferralEffectProfit, cur, "Excess deferral financing")
                    row("5. Penalties Effect", "-", "-", planFact.penaltiesEffectProfit, cur, "Commercial claims & write-offs")
                    row("Variance Bridge Status", planFact.status.name, "-", planFact.verdictEn, "-", "Executive summary")
                }
            }
        }
    }
}

internal data class ReportTable(val title: String, val columns: List<String>, val rows: List<List<String>>)

private class Rows {
    val values = mutableListOf<List<String>>()
    fun row(vararg cells: Any?) {
        values += cells.map { cell ->
            when (cell) {
                null -> "—"
                is Double -> if (cell.isFinite()) cell.toString() else "—"
                else -> cell.toString()
            }
        }
    }
}

private fun MutableList<ReportTable>.table(title: String, vararg columns: String, fill: Rows.() -> Unit) {
    val rows = Rows().apply(fill).values
    if (rows.isNotEmpty()) add(ReportTable(title, columns.toList(), rows))
}
