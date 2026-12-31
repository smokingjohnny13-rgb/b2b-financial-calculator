package com.example.ui.viewmodel

import com.example.data.model.*
import com.example.domain.calculator.*
import com.example.util.toCleanDouble
import com.example.util.toCleanInt
import java.util.Properties

// Use the very same field keys as WorkspaceDraftStorage. No Flow is mutated during evaluation.
internal typealias Inputs = Map<String,String>

internal fun FinancingController.loanFields() = mapOf(
    "fin.principal" to principalAmount, "fin.downPayment" to downPayment,
    "fin.tenure" to tenureMonths, "fin.rate" to annualInterestRate,
    "fin.graceTenure" to graceTenureMonths, "fin.graceRate" to graceInterestRate,
    "fin.postGraceRate" to postGraceInterestRate, "fin.customMonthly" to customMonthlyPayment,
    "fin.customGraceMonthly" to customGraceMonthlyPayment
)

internal fun FinancingController.loanInputs(): Inputs = loanFields().mapValues { it.value.value } + mapOf(
    "fin.frequency" to paymentFrequency.value.name, "fin.scheme" to amortizationScheme.value.name,
    "fin.graceEnabled" to isGracePeriodEnabled.value.toString()
)

internal fun loanSummary(f: Inputs): AmortizationSummary {
    fun raw(k:String) = f["fin.$k"].orEmpty()
    fun number(k:String) = raw(k).toCleanDouble()
    val frequency = PaymentFrequency.entries.firstOrNull { it.name == raw("frequency") } ?: PaymentFrequency.MONTHLY
    val error = with(FinancialLimits) {
        when {
            listOf("principal","downPayment","customMonthly","customGraceMonthly")
                .any { !validNumber(raw(it), MONEY) } -> "amount"
            listOf("rate","graceRate","postGraceRate").any { !validNumber(raw(it), RATE) } -> "rate"
            listOf("tenure","graceTenure").any { !validNumber(raw(it), MONTHS.toDouble(), true) } ||
                (raw("tenure").isNotBlank() && raw("tenure").toCleanInt() == 0) -> "term"
            else -> null
        }
    }
    if (error != null) return AmortizationSummary(0.0,0.0,0.0,emptyList(),frequency,inputError=error)
    val rate = number("rate") ?: 0.0
    return AmortizationEngine.calculate(
        principal = number("principal") ?: 0.0,
        annualInterestRatePct = rate,
        tenureMonths = raw("tenure").toCleanInt() ?: 0,
        downPayment = number("downPayment") ?: 0.0,
        frequency = frequency,
        hasGracePeriod = raw("graceEnabled").toBoolean(),
        graceTenureMonths = raw("graceTenure").toCleanInt() ?: 0,
        graceInterestRatePct = number("graceRate") ?: 0.0,
        postGraceInterestRatePct = number("postGraceRate") ?: rate,
        scheme = AmortizationScheme.entries.firstOrNull { it.name == raw("scheme") } ?: AmortizationScheme.ANNUITY,
        customPeriodicPayment = number("customMonthly"),
        customGracePeriodicPayment = number("customGraceMonthly")
    )
}

internal fun SavedDeal.previewInputs(): Inputs {
    val p = Properties()
    if (moduleInputs.startsWith("v1\n") && moduleInputs.length <= 131072) {
        runCatching { p.load(moduleInputs.substring(3).reader()) }.onFailure { p.clear() }
    }
    val result = mutableMapOf<String,String>()
    for (key in listOf("margin.cost","margin.price")) p.getProperty(key)?.let { result[key]=it }
    for (key in p.stringPropertyNames()) {
        if (key.substringBefore('.') in extraGroups) result[key]=p.getProperty(key)
    }
    if(hasPnlSnapshot) {
        fun input(k:String,n:Double) = p.getProperty("input.$k") ?: n.toString()
        result += mapOf(
            "pnl.rev" to input("revenue",pnlRevenue),"pnl.cogs" to input("cogs",pnlCogs),
            "pnl.opex" to input("opex",pnlOpex),"pnl.inv" to input("investment",pnlInvestment),
            "pnl.dur" to input("duration",pnlDurationMonths),"pnl.fixed" to input("fixed",pnlFixedCosts),
            "pnl.unitPrice" to input("price",pnlUnitPrice),"pnl.unitCost" to input("cost",pnlUnitCost)
        )
    }
    if (hasFinancingSnapshot) {
        fun exact(key:String, n:Double) = p.getProperty("input.$key") ?: n.toString()
        result += mapOf(
            "fin.principal" to exact("principal",financingPrincipal), "fin.tenure" to tenureMonths.toString(),
            "fin.downPayment" to exact("down",financingDownPayment), "fin.rate" to exact("rate",interestRatePct),
            "fin.frequency" to frequency.name, "fin.scheme" to financingScheme,
            "fin.graceEnabled" to financingIsGraceEnabled.toString(), "fin.graceTenure" to financingGraceTenureMonths.toString(),
            "fin.graceRate" to exact("graceRate",financingGraceInterestRatePct),
            "fin.postGraceRate" to (p.getProperty("input.postRate") ?: financingPostGraceInterestRatePct
                .takeIf { financingHasPostGraceRate || it > 0 }?.toString().orEmpty()),
            "fin.customMonthly" to financingCustomPayment.toString(),
            "fin.customGraceMonthly" to (financingCustomGracePayment ?: financingCustomPayment).toString()
        )
    }
    return result
}

internal fun Inputs.pricingResult(): MarginMarkupState? {
    val cost = get("margin.cost").toCleanDouble()?.takeIf(FinancialLimits::amount) ?: return null
    val price = get("margin.price").toCleanDouble()?.takeIf(FinancialLimits::amount) ?: return null
    return runCatching { MarginMarkupSolver.fromCostAndPrice(cost,price) }.getOrNull()
}

internal const val TARGET_MARGIN = "target.margin"
internal const val TARGET_MARKUP = "target.markup"
internal data class Proposal(val fields: Inputs, val error:String? = null, val loan: AmortizationSummary? = null, val field:String? = null)

internal fun propose(base:Inputs, key:String, raw:String): Proposal {
    if(raw.length>64)return Proposal(base,"number")
    val text = raw.trim().replace(',','.')
    if(key.substringBefore('.') in extraGroups) return proposeModule(base,key,text)
    val number = text.toCleanDouble()
    val optional = key.startsWith("fin.") && key !in listOf("fin.principal","fin.tenure")
    if (!(optional && text.isEmpty()) &&
        (!text.matches(Regex("""(?:[0-9]+(?:\.[0-9]*)?|\.[0-9]+)""")) || number == null))
        return Proposal(base,"number")
    if (key.startsWith("fin.")) {
        var next = base + (key to text)
        if (key == "fin.graceTenure") next += "fin.graceEnabled" to ((number ?: 0.0)>0).toString()
        if (key == "fin.principal" && number == 0.0) return Proposal(base,"amount")
        if ((next["fin.principal"].toCleanDouble() ?: 0.0)>0 &&
            next["fin.downPayment"].toCleanDouble(0.0) >= next["fin.principal"].toCleanDouble(0.0))
            return Proposal(base,"down")
        val loan = loanSummary(next)
        return Proposal(next,loan.inputError,loan)
    }
    val n = number ?: return Proposal(base,"number")
    if (!FinancialLimits.amount(n)) return Proposal(base,"amount")
    if (key == "margin.price" || key == "margin.cost") {
        if (key=="margin.price" && n==0.0) return Proposal(base,"amount")
        return Proposal(base + (key to text))
    }
    val cost = base["margin.cost"].toCleanDouble()?.takeIf { it>0 && FinancialLimits.amount(it) }
        ?: return Proposal(base,"cost")
    val price = when (key) {
        TARGET_MARGIN -> {
            if (n >= 100.0) return Proposal(base,"margin")
            MarginMarkupSolver.fromCostAndMargin(cost,n).sellingPrice
        }
        TARGET_MARKUP -> MarginMarkupSolver.fromCostAndMarkup(cost,n).sellingPrice
        else -> return Proposal(base,"number")
    }
    if (price <= 0 || !FinancialLimits.amount(price)) return Proposal(base,"amount")
    return Proposal(base + ("margin.price" to price.toBigDecimal().stripTrailingZeros().toPlainString()))
}

// Refuse a stale preview if another edit landed while the dialog was open.
internal fun BigDealViewModel.applyProposal(base:Inputs, change:Proposal):Boolean {
    if (change.error!=null || writing.value || form()!=base) return false
    if(change.field!=null)return applyModule(change)
    val fields = change.fields
    if (change.loan!=null) {
        financing.loanFields().forEach { (k,flow) -> flow.value=fields[k].orEmpty() }
        isGracePeriodEnabled.value=fields["fin.graceEnabled"].toBoolean()
        updateFinancing()
    } else {
        onMarginCostOrPriceChanged(fields["margin.cost"].orEmpty(),fields["margin.price"].orEmpty())
        if (base["margin.cost"]!=fields["margin.cost"]) session.tag("link.MARGIN_MARKUP","")
    }
    refreshForm()
    return true
}
