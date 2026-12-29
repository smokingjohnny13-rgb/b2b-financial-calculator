package com.example.service

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import com.example.data.model.AmortizationRow
import com.example.data.model.DealScoringResult
import com.example.data.model.PnlModel
import com.example.data.model.SavedDeal
import com.example.data.model.AmortizationScheme
import com.example.domain.calculator.AmortizationEngine
import com.example.domain.calculator.summarizeVault
import com.example.domain.calculator.CashGapResult
import com.example.domain.calculator.PlanFactResult
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStreamWriter
import java.nio.charset.StandardCharsets
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Service generating boardroom-grade CSV/Excel compatible spreadsheets.
 * Formatted with UTF-8 BOM (\uFEFF) for seamless opening in Microsoft Excel and Google Sheets.
 */
object CsvExportService {

    /**
     * Exports a comprehensive financial breakdown of the active deal model to CSV/Excel and launches Android Share Sheet.
     */
    fun generateAndShareActiveDealCsv(
        context: Context,
        deal: SavedDeal,
        scoring: DealScoringResult?,
        cashGap: CashGapResult?,
        pnl: PnlModel?,
        amortization: List<AmortizationRow>,
        planFact: PlanFactResult? = null
    ): Result<File> {
        return runCatching {
            val reportsDir = File(context.cacheDir, "reports")
            if (!reportsDir.exists()) reportsDir.mkdirs()
            pruneStaleReports(reportsDir)

            val sanitizedTitle = deal.title.replace(Regex("[^a-zA-Z0-9_-]"), "_").take(30)
            val csvFile = File(reportsDir, "NotaBigDeal_${sanitizedTitle}_${System.currentTimeMillis()}.csv")

            val csvContent = buildActiveDealCsv(deal, scoring, cashGap, pnl, amortization, planFact)
            FileOutputStream(csvFile).use { fos ->
                // Write UTF-8 BOM for Microsoft Excel compatibility
                fos.write(byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()))
                OutputStreamWriter(fos, StandardCharsets.UTF_8).use { writer ->
                    writer.write(csvContent)
                }
            }

            dispatchShareIntent(context, csvFile, "NotaBigDeal Deal Breakdown: ${deal.title} (${deal.clientName})")
            csvFile
        }
    }

    fun buildActiveDealCsv(
        deal: SavedDeal,
        scoring: DealScoringResult?,
        cashGap: CashGapResult?,
        pnl: PnlModel?,
        amortization: List<AmortizationRow>,
        planFact: PlanFactResult? = null
    ): String {
        val sb = java.lang.StringBuilder()
        val dateStr = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date())
        val cur = deal.currencyCode

        // Header
        sb.append("NotaBigDeal Commercial Intelligence - Deal Underwriting Model\n")
        sb.append("Export Date,${csvCell(dateStr)}\n")
        sb.append("Contract Title,${csvCell(deal.title)}\n")
        sb.append("Client Account,${csvCell(deal.clientName)}\n")
        sb.append("Base Currency,${csvCell(cur)}\n")
        sb.append("Contact,${csvCell("www.linkedin.com/in/snitkor")}\n\n")

        // Section 1: Executive Deal Metrics & Approval
        sb.append("--- 1. EXECUTIVE METRICS & DEAL APPROVAL ---\n")
        sb.append("Metric,Value,Unit,Details\n")
        if (scoring != null) {
            sb.append("Net-Net Selling Price,${scoring.netNetPrice},$cur,Base List Price: ${scoring.sellingPrice}\n")
            sb.append("Net-Net Margin %,${scoring.netNetMarginPct},%,Gross Margin: ${scoring.grossMarginPct}%\n")
            sb.append("Margin Erosion,${scoring.marginErosionPts},p.p.,Discounts & Rebates deduction\n")
            sb.append("Cost of Deferral,-${scoring.costOfDeferralAmount},$cur,${scoring.paymentTermsDays} days deferral\n")
            sb.append("Deal Risk Score,${scoring.riskScore},Points (0-100),Level: ${scoring.scoringLevel.name}\n")
            sb.append("Net Profit After Capital Cost,${scoring.profitAfterCostOfCapital},$cur,Profit post financing cost\n")
        } else {
            sb.append("Contract Value,${deal.dealValue},$cur,Nominal value\n")
            sb.append("Margin %,${deal.marginPct},%,Gross profit percentage\n")
            sb.append("Markup %,${deal.markupPct},%,Price multiplier over cost\n")
        }
        sb.append("\n")

        // Section 2: Cash Gap, Working Capital (NWC) & Factoring Arbitrage (P2)
        if (cashGap != null) {
            sb.append("--- 2. NET WORKING CAPITAL (NWC) & FACTORING ARBITRAGE (P2) ---\n")
            sb.append("Indicator,Value,Unit,Note\n")
            sb.append("Contract Revenue,${cashGap.dealRevenue},$cur,Total deal turnover\n")
            sb.append("Total COGS,${cashGap.cogsTotal},$cur,Direct cost of goods\n")
            sb.append("DSO (Days Sales Outstanding),${cashGap.customerPayDays},Days,Customer payment deferral\n")
            sb.append("DIO (Days Inventory Outstanding),${cashGap.inventoryDays},Days,Transit & warehouse storage\n")
            sb.append("DPO (Days Payables Outstanding),${cashGap.supplierPayDays},Days,Supplier deferral\n")
            sb.append("Cash Conversion Cycle (CCC),${cashGap.cashConversionCycleDays},Days,Operating cash gap duration\n")
            sb.append("Accounts Receivable (AR),${cashGap.accountsReceivable},$cur,Tied up in unpaid client invoices\n")
            sb.append("Inventory Capital (Inv),${cashGap.inventoryValue},$cur,Tied up in goods/warehouse\n")
            sb.append("Accounts Payable (AP),${cashGap.accountsPayable},$cur,Funded by suppliers\n")
            sb.append("Net Working Capital (NWC),${cashGap.netWorkingCapital},$cur,Operating AR + Inv - AP (signed)\n")
            sb.append("Factoring Advance Rate,${cashGap.factoringAdvancePct},%,Immediate funding percentage\n")
            sb.append("Immediate Cash Day 0,${cashGap.factoringNetImmediateCash},$cur,Funded on shipment date\n")
            sb.append("Total Factoring Fee & Interest,${cashGap.factoringTotalCost},$cur,Direct factoring expense\n")
            sb.append("Factoring Bridge Overdraft,${cashGap.factoringBridgeOverdraftCost},$cur,Pre-invoice & uncovered gap overdraft\n")
            sb.append("Factoring Scenario Total Cost,${cashGap.factoringScenarioTotalCost},$cur,Factoring + bridge overdraft total\n")
            sb.append("Effective Factoring APR,${cashGap.factoringAprPct},%,Annualized factoring cost\n")
            val unavailable = if (cashGap.isFactoringApplicable) "Not achievable" else "Not applicable"
            sb.append("Factoring Cost Share,${cashGap.factoringCostSharePct ?: "Not applicable"},%,Direct costs divided by invoice\n")
            sb.append("Required Price Uplift %,${cashGap.factoringRequiredPriceUpliftPct ?: unavailable},%,Rounded up to 0.01 percentage points\n")
            sb.append("Minimum Invoice,${cashGap.factoringMinimumInvoice ?: unavailable},$cur,Covers fee and interest only\n")
            sb.append("Alternative Overdraft Cost,${cashGap.overdraftCost},$cur,Pure bank overdraft comparison\n")
            val strategy = when {
                !cashGap.isFactoringApplicable -> "Bank Overdraft (Factoring has 0% advance / 0 DSO)"
                cashGap.isFactoringCheaper -> "Factoring Arbitrage (Cheaper than bank)"
                else -> "Bank Overdraft (Cheaper than factor)"
            }
            sb.append("Recommended Capital Strategy,${csvCell(strategy)},-,Underwriting verdict\n\n")
        }

        // Section 3: Contract P&L & Investment Appraisal
        if (pnl != null) {
            sb.append("--- 3. CONTRACT P&L & BREAK-EVEN ANALYTICS ---\n")
            sb.append("Financial Line,Amount ($cur),Percentage (%)\n")
            sb.append("Gross Revenue,${pnl.grossRevenue},100.0%\n")
            sb.append("Cost of Goods Sold (COGS),${pnl.cogs},${if (pnl.grossRevenue > 0) String.format(Locale.US, "%.1f", pnl.cogs / pnl.grossRevenue * 100.0) else "0.0"}%\n")
            sb.append("Gross Profit,${pnl.grossProfit},${if (pnl.grossRevenue > 0) String.format(Locale.US, "%.1f", pnl.grossProfit / pnl.grossRevenue * 100.0) else "0.0"}%\n")
            sb.append("Operating Expenses (OPEX),${pnl.operatingExpenses},${if (pnl.grossRevenue > 0) String.format(Locale.US, "%.1f", pnl.operatingExpenses / pnl.grossRevenue * 100.0) else "0.0"}%\n")
            sb.append("EBITDA,${pnl.ebitda},${if (pnl.grossRevenue > 0) String.format(Locale.US, "%.1f", pnl.ebitda / pnl.grossRevenue * 100.0) else "0.0"}%\n")
            sb.append("Net Profit,${pnl.netProfit},${if (pnl.grossRevenue > 0) String.format(Locale.US, "%.1f", pnl.netProfit / pnl.grossRevenue * 100.0) else "0.0"}%\n")
            val roi = if (pnl.hasInvestment) pnl.roiPct.toString() else "No investment"
            sb.append("Net ROI %,$roi,%,Return on invested capital\n")
            val breakEvenUnitsCell = if (!pnl.isBreakEvenAttainable) "Unattainable" else pnl.breakEvenRequiredUnits.toPlainString()
            val breakEvenRevCell = if (!pnl.isBreakEvenAttainable) "Unattainable" else pnl.breakEvenRevenue.toString()
            val paybackCell = when {
                !pnl.hasInvestment -> "No investment"
                !pnl.isPaybackAchievable -> "Does not pay back"
                else -> pnl.paybackMonths.toString()
            }
            sb.append("Break-Even Units,$breakEvenUnitsCell,Units,Zero-profit sales volume (rounded up)\n")
            sb.append("Break-Even Revenue,$breakEvenRevCell,$cur,Zero-profit billing volume\n")
            sb.append("Capital Payback Horizon,$paybackCell,${if (pnl.hasInvestment && pnl.isPaybackAchievable) "Months" else "-"},Investment recovery period\n\n")
        }

        // Section 4: Financing & Amortization Schedule
        if (amortization.isNotEmpty()) {
            sb.append("--- 4. FINANCING AMORTIZATION SCHEDULE ---\n")
            sb.append("Period,Installment Payment ($cur),Principal Repaid ($cur),Interest Paid ($cur),Remaining Balance ($cur),Type\n")
            for (item in amortization) {
                val typeLabel = if (item.isGracePeriod) "Grace Period" else "Standard Installment"
                sb.append("${item.period},${item.payment},${item.principal},${item.interest},${item.remainingBalance},$typeLabel\n")
            }
            sb.append("\n")
        }

        // Section 5: Plan-Fact Variance Bridge (5-Factor Profit Decomposition)
        if (planFact != null) {
            sb.append("--- 5. PLAN-FACT VARIANCE BRIDGE ---\n")
            sb.append("Indicator,Plan,Actual,Delta / Impact,Unit,Note\n")
            if (!planFact.hasActualData || planFact.status == com.example.domain.calculator.PlanFactHealthStatus.PENDING_ACTUALS) {
                sb.append("Unit Selling Price,${planFact.planPrice},Pending,—,$cur,Per unit\n")
                sb.append("Sales Volume,${planFact.planVolume},Pending,—,Units,Shipped quantity\n")
                sb.append("Unit COGS,${planFact.planCost},Pending,—,$cur,Cost variance per unit\n")
                sb.append("Payment Deferral (DSO),${planFact.planDays},Pending,—,Days,At ${planFact.capitalRatePct}% capital rate\n")
                sb.append("Revenue,${planFact.planRevenue},Pending,—,$cur,—\n")
                sb.append("Gross Profit,${planFact.planGrossProfit},Pending,—,$cur,Gross Margin: ${planFact.planMarginPct}% -> —\n")
                sb.append("Deferral Financing Cost,${planFact.planDeferralCost},Pending,—,$cur,Working capital drag\n")
                sb.append("Penalties & Claims,0.0,Pending,—,$cur,Contractual deductions\n")
                sb.append("Net Profit,${planFact.planNetProfit},Pending,—,$cur,—\n")
                sb.append("1. Volume Effect,-,-,—,$cur,ΔQ × Plan Unit Margin\n")
                sb.append("2. Price Effect,-,-,—,$cur,ΔP × Actual Volume\n")
                sb.append("3. Cost / COGS Effect,-,-,—,$cur,ΔCOGS × Actual Volume\n")
                sb.append("4. DSO Deferral Effect,-,-,—,$cur,Excess deferral financing\n")
                sb.append("5. Penalties Effect,-,-,—,$cur,Commercial claims & write-offs\n")
                sb.append("Variance Bridge Status,${planFact.status.name},-,${csvCell(planFact.verdictEn)},-,Executive summary\n")
            } else {
                sb.append("Unit Selling Price,${planFact.planPrice},${planFact.actualPrice},${planFact.actualPrice - planFact.planPrice},$cur,Per unit\n")
                sb.append("Sales Volume,${planFact.planVolume},${planFact.actualVolume},${planFact.actualVolume - planFact.planVolume},Units,Shipped quantity\n")
                sb.append("Unit COGS,${planFact.planCost},${planFact.actualCost},${planFact.planCost - planFact.actualCost},$cur,Cost variance per unit\n")
                sb.append("Payment Deferral (DSO),${planFact.planDays},${planFact.actualDays},${planFact.actualDays - planFact.planDays},Days,At ${planFact.capitalRatePct}% capital rate\n")
                sb.append("Revenue,${planFact.planRevenue},${planFact.actualRevenue},${planFact.revenueDelta},$cur,${planFact.revenueDeltaPct}%\n")
                sb.append("Gross Profit,${planFact.planGrossProfit},${planFact.actualGrossProfit},${planFact.grossProfitDelta},$cur,Gross Margin: ${planFact.planMarginPct}% -> ${planFact.actualMarginPct}%\n")
                sb.append("Deferral Financing Cost,${planFact.planDeferralCost},${planFact.actualDeferralCost},${planFact.dsoDeferralEffectProfit},$cur,Working capital drag\n")
                sb.append("Penalties & Claims,0.0,${planFact.actualPenalties},${planFact.penaltiesEffectProfit},$cur,Contractual deductions\n")
                sb.append("Net Profit,${planFact.planNetProfit},${planFact.actualNetProfit},${planFact.netProfitDelta},$cur,${planFact.netProfitDeltaPct}%\n")
                sb.append("1. Volume Effect,-,-,${planFact.volumeEffectProfit},$cur,ΔQ × Plan Unit Margin\n")
                sb.append("2. Price Effect,-,-,${planFact.priceEffectProfit},$cur,ΔP × Actual Volume\n")
                sb.append("3. Cost / COGS Effect,-,-,${planFact.costEffectProfit},$cur,ΔCOGS × Actual Volume\n")
                sb.append("4. DSO Deferral Effect,-,-,${planFact.dsoDeferralEffectProfit},$cur,Excess deferral financing\n")
                sb.append("5. Penalties Effect,-,-,${planFact.penaltiesEffectProfit},$cur,Commercial claims & write-offs\n")
                sb.append("Variance Bridge Status,${planFact.status.name},-,${csvCell(planFact.verdictEn)},-,Executive summary\n")
            }
        }
        return sb.toString()
    }

    /**
     * Exports all saved deals in Deal Vault as a structured portfolio table.
     */
    fun generateAndShareVaultRegistryCsv(
        context: Context,
        deals: List<SavedDeal>
    ): Result<File> {
        return runCatching {
            val reportsDir = File(context.cacheDir, "reports")
            if (!reportsDir.exists()) reportsDir.mkdirs()
            pruneStaleReports(reportsDir)

            val csvFile = File(reportsDir, "NotaBigDeal_Portfolio_Registry_${System.currentTimeMillis()}.csv")

            val csvContent = buildVaultRegistryCsv(deals)
            FileOutputStream(csvFile).use { fos ->
                fos.write(byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()))
                OutputStreamWriter(fos, StandardCharsets.UTF_8).use { writer ->
                    writer.write(csvContent)
                }
            }

            dispatchShareIntent(context, csvFile, "NotaBigDeal Portfolio Registry (${deals.size} Contracts)")
            csvFile
        }
    }

    fun buildVaultRegistryCsv(deals: List<SavedDeal>): String {
        val sb = java.lang.StringBuilder()
        val dateFmt = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US)
        val exportDate = dateFmt.format(Date())

        // Summary Header
        sb.append("NotaBigDeal - Deal Vault Portfolio Registry\n")
        sb.append("Export Date,${csvCell(exportDate)}\n")
        sb.append("Total Contracts,${deals.size}\n")
        for (summary in summarizeVault(deals)) {
            val code = csvCell(summary.currency)
            sb.append("Total Portfolio Value,${String.format(Locale.US, "%.2f", summary.total)},$code\n")
            val weighted = summary.weightedMargin?.let { "$it%" } ?: "N/A"
            sb.append("Average Margin per Deal %,${summary.averageMargin}%,$code\n")
            sb.append("Weighted Average Margin %,$weighted,$code\n")
        }
        sb.append("Contact,${csvCell("www.linkedin.com/in/snitkor")}\n\n")

        // Table Columns
        sb.append("Contract ID,Deal Title,Client Account,Currency,Deal Value,Interest Rate %,Tenure (Mo),Frequency,Periodic Payment,Margin %,Markup %,ROI %,Payback (Mo),LTV,LTV:CAC,Last Updated,Grace (Mo),Grace Rate %,First Grace Payment,Post-Grace Rate %,First Post-Grace Payment\n")

        for (deal in deals) {
            val split = deal.hasFinancingSnapshot && deal.financingIsGraceEnabled
            val noInvestment = (deal.hasPnlSnapshot || deal.moduleInputs.isNotEmpty()) && deal.pnlInvestment <= 0.0
            val updatedStr = dateFmt.format(Date(deal.updatedAt))
            sb.append(
                listOf(
                    csvCell(deal.id),
                    csvCell(deal.title),
                    csvCell(deal.clientName),
                    csvCell(deal.currencyCode),
                    String.format(Locale.US, "%.2f", deal.dealValue),
                    if (split) "" else String.format(Locale.US, "%.2f", deal.interestRatePct),
                    deal.tenureMonths.toString(),
                    csvCell(deal.frequency.name),
                    if (split) "" else String.format(Locale.US, "%.2f", deal.periodicPayment),
                    String.format(Locale.US, "%.1f", deal.marginPct),
                    String.format(Locale.US, "%.1f", deal.markupPct),
                    if (noInvestment) "No investment" else String.format(Locale.US, "%.1f", deal.roiPct),
                    when {
                        noInvestment -> "No investment"
                        deal.pnlInvestment > 0 && deal.paybackMonths == 0.0 -> "Does not pay back"
                        else -> String.format(Locale.US, "%.1f", deal.paybackMonths)
                    },
                    if (deal.ltvAvailable == false) "N/A" else String.format(Locale.US, "%.2f", deal.ltv),
                    if (deal.ratioAvailable == false) "N/A" else String.format(Locale.US, "%.1f", deal.ltvCacRatio),
                    csvCell(updatedStr)
                ).plus(if (split) phaseColumns(deal) else List(5) { "" }).joinToString(",") + "\n"
            )
        }
        return sb.toString()
    }

    // A requested early payment can differ from the actual instalment. Use
    // the same schedule and legacy fallback as the financing screen.
    private fun phaseColumns(deal: SavedDeal): List<String> = with(deal) {
        val postRate = if (financingHasPostGraceRate || financingPostGraceInterestRatePct > 0.0)
            financingPostGraceInterestRatePct else interestRatePct
        val rows = AmortizationEngine.calculate(
            principal = financingPrincipal, annualInterestRatePct = interestRatePct,
            tenureMonths = tenureMonths, downPayment = financingDownPayment, frequency = frequency,
            hasGracePeriod = true, graceTenureMonths = financingGraceTenureMonths,
            graceInterestRatePct = financingGraceInterestRatePct, postGraceInterestRatePct = postRate,
            scheme = AmortizationScheme.entries.firstOrNull { it.name == financingScheme }
                ?: AmortizationScheme.ANNUITY,
            customPeriodicPayment = financingCustomPayment.takeIf { it > 0.0 },
            customGracePeriodicPayment = (financingCustomGracePayment ?: financingCustomPayment).takeIf { it > 0.0 }
        ).schedule
        fun firstPayment(grace: Boolean) = rows.firstOrNull { it.isGracePeriod == grace }
            ?.let { String.format(Locale.US, "%.2f", it.payment) } ?: "N/A"
        listOf(financingGraceTenureMonths.toString(), financingGraceInterestRatePct.toString(),
            firstPayment(true), postRate.toString(), firstPayment(false))
    }

    private val formulaTriggerChars = setOf('=', '+', '-', '@', '\t', '\r')

    fun csvCell(value: String): String {
        val trimmed = value.trimStart()
        val sanitized = if (value.firstOrNull() in formulaTriggerChars || trimmed.firstOrNull() in formulaTriggerChars) {
            "'$value"
        } else {
            value
        }
        return if (sanitized.contains(",") || sanitized.contains("\"") || sanitized.contains("\n") || sanitized.contains("\r") || sanitized.contains(";")) {
            "\"" + sanitized.replace("\"", "\"\"") + "\""
        } else {
            sanitized
        }
    }

    private fun dispatchShareIntent(context: Context, file: File, subject: String) {
        val contentUri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )

        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/csv"
            putExtra(Intent.EXTRA_STREAM, contentUri)
            putExtra(Intent.EXTRA_SUBJECT, subject)
            putExtra(
                Intent.EXTRA_TEXT,
                "Exported from NotaBigDeal — Commercial Intelligence & Underwriting Workstation (connect: www.linkedin.com/in/snitkor)."
            )
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }

        val chooser = Intent.createChooser(shareIntent, "Share CSV / Excel Spreadsheet")
        chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(chooser)
    }

    internal fun pruneStaleReports(
        reportsDir: File,
        nowMs: Long = System.currentTimeMillis(),
        maxAgeMs: Long = 15 * 60 * 1000L,
        keepNewest: Int = 3
    ) {
        val files = reportsDir.listFiles()?.filter { it.isFile } ?: return
        val sortedDesc = files.sortedByDescending { it.lastModified() }
        sortedDesc.forEachIndexed { index, file ->
            val isExpired = (nowMs - file.lastModified()) > maxAgeMs
            if (isExpired || index >= keepNewest) {
                file.delete()
            }
        }
    }
}
