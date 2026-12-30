package com.example.service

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
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Service generating boardroom-grade CSV/Excel compatible spreadsheets.
 * Formatted with UTF-8 BOM (\uFEFF) for seamless opening in Microsoft Excel and Google Sheets.
 */
object CsvExportService {

    fun buildActiveDealCsv(
        deal: SavedDeal,
        scoring: DealScoringResult?,
        cashGap: CashGapResult?,
        pnl: PnlModel?,
        amortization: List<AmortizationRow>,
        planFact: PlanFactResult? = null
    ): String {
        return activeCsv(DealReport(deal, scoring, cashGap, pnl, amortization, planFact))
    }

    private val numericCell = Regex("""-?\d+(?:\.\d+)?(?:[eE][+-]?\d+)?%?""")

    internal fun activeCsv(report: DealReport): String = buildString {
        val deal = report.deal
        appendLine("NotaBigDeal Commercial Intelligence - Deal Underwriting Model")
        val date = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date(deal.updatedAt))
        appendLine("Export Date,$date")
        appendLine("Contract Title,${csvCell(deal.title)}")
        appendLine("Client Account,${csvCell(deal.clientName)}")
        appendLine("Base Currency,${csvCell(deal.currencyCode)}")
        for (table in report.tables()) {
            appendLine()
            appendLine("--- ${csvCell(table.title)} ---")
            appendLine(table.columns.joinToString(",") { csvCell(it) })
            for (row in table.rows) {
                appendLine(row.joinToString(",") {
                    if (it == "-" || it.matches(numericCell)) it else csvCell(it)
                })
            }
        }
    }

    fun buildVaultRegistryCsv(deals: List<SavedDeal>, at: Date = Date()): String {
        val sb = java.lang.StringBuilder()
        val dateFmt = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US)
        val exportDate = dateFmt.format(at)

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
            val account = deal.accountMetrics()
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
                    account?.ltv?.let(AccountMetrics::amount) ?: "N/A",
                    account?.ratio?.let(AccountMetrics::amount) ?: "N/A",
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
