package com.example.ui.viewmodel

import com.example.data.model.CargoCategory
import com.example.domain.calculator.*
import com.example.util.toCleanDouble
import com.example.util.toCleanInt
import kotlinx.coroutines.flow.MutableStateFlow

/** The map mirrors WorkspaceDraftStorage. Bindings are only written after explicit approval. */
internal fun BigDealViewModel.moduleFields(): Map<String,MutableStateFlow<String>> = linkedMapOf(
    "land.fob" to pricing.fobPriceInput, "land.target" to pricing.targetLandedCostInput,
    "land.coeff" to pricing.expressCoeffInput, "land.logPct" to pricing.customLogisticsPct,
    "land.dutyPct" to pricing.customDutyPct, "land.vatPct" to pricing.customVatPct,
    "land.brokerPct" to pricing.customBrokerPct, "land.recoverablePct" to pricing.recoverableVatPct,
    "pnl.rev" to pnlRevenue, "pnl.cogs" to pnlCogs, "pnl.opex" to pnlOpex, "pnl.inv" to pnlInvestment,
    "pnl.dur" to pnlDurationMonths, "pnl.fixed" to fixedCosts, "pnl.unitPrice" to unitPrice,
    "pnl.unitCost" to unitCost, "promo.basePrice" to promoBasePrice, "promo.unitCost" to promoUnitCost,
    "promo.discPct" to promoDiscountPct, "promo.baseVol" to promoBaseVolume,
    "promo.simLift" to pricing.promoSimulatedLift, "ltv.arpu" to arpu, "ltv.gm" to grossMarginPct,
    "ltv.churn" to churnRatePct, "ltv.cac" to cac, "fn.leads" to workingCapital.funnelLeads,
    "fn.mqls" to workingCapital.funnelMqls, "fn.sqls" to workingCapital.funnelSqls,
    "fn.opps" to workingCapital.funnelOpps, "fn.won" to workingCapital.funnelClosedWon,
    "fn.avgDeal" to workingCapital.avgDealValue
)

internal val extraGroups = setOf("land","pnl","promo","ltv","fn")
internal val costComponents = setOf("land.logPct","land.dutyPct","land.vatPct","land.brokerPct")
internal val shareFields = setOf("land.recoverablePct","ltv.gm","ltv.churn","promo.discPct")
internal val countFields = setOf("promo.baseVol","fn.leads","fn.mqls","fn.sqls","fn.opps","fn.won")
internal fun Inputs.importSource() = if(get("land.reverse").toBoolean()) "land.target" else "land.fob"
private fun Inputs.n(key:String) = get(key).toCleanDouble(0.0)

internal fun Inputs.landedPreview() = with(LandedCostCalculator) {
    val coeff=get("land.coeff").toCleanDouble(1.0)
    val refund=n("land.recoverablePct").takeIf { it in 0.0..100.0 } ?: 0.0
    if(importSource()=="land.target")
        calculateReverse(n("land.target"),coeff,n("land.logPct"),n("land.dutyPct"),n("land.vatPct"),n("land.brokerPct"),refund)
    else calculateDirect(n("land.fob"),coeff,n("land.logPct"),n("land.dutyPct"),n("land.vatPct"),n("land.brokerPct"),refund)
}
internal fun Inputs.pnlPreview() = PnlRoiEngine.calculate(
    revenue=n("pnl.rev"), cogs=n("pnl.cogs"), opex=n("pnl.opex"), initialInvestment=n("pnl.inv"),
    fixedCosts=n("pnl.fixed"),pricePerUnit=n("pnl.unitPrice"),variableCostPerUnit=n("pnl.unitCost"),
    dealDurationMonths=n("pnl.dur")
)
internal fun Inputs.promoPreview() = PromoBreakEvenEngine.calculate(
    n("promo.basePrice"),n("promo.unitCost"),n("promo.discPct"),get("promo.baseVol").toCleanInt(0),n("promo.simLift")
)
internal fun Inputs.ltvPreview() = LtvCalculator.calculate(
    n("ltv.arpu"),n("ltv.gm"),get("ltv.churn").toCleanDouble(),n("ltv.cac")
)
internal fun Inputs.funnelPreview() = FunnelCalculator.calculate(
    get("fn.leads").toCleanInt(0),get("fn.mqls").toCleanInt(0),get("fn.sqls").toCleanInt(0),
    get("fn.opps").toCleanInt(0),get("fn.won").toCleanInt(0),n("fn.avgDeal")
)

internal fun proposeModule(base:Inputs,key:String,text:String):Proposal {
    fun invalid(reason:String)=Proposal(base,reason)
    if(key in setOf("land.target","land.fob") && key!=base.importSource()) return invalid("source")
    if(text.isNotEmpty()) {
        val signed=key=="pnl.rev" || key=="promo.simLift"
        val digits=if(signed)text.removePrefix("-") else text
        if(!digits.matches(Regex("""(?:[0-9]+(?:\.[0-9]*)?|\.[0-9]+)""")))return invalid("number")
        val n=text.toBigDecimalOrNull() ?: return invalid("number")
        if(n.abs()>FinancialLimits.MONEY.toBigDecimal())return invalid("amount")
        when {
            key in shareFields && n>100.toBigDecimal() -> return invalid("share")
            key in countFields && (n.stripTrailingZeros().scale()>0 || n>Int.MAX_VALUE.toBigDecimal()) -> return invalid("count")
            key=="promo.baseVol" && n.signum()==0 -> return invalid("volume")
            key=="promo.simLift" && n<(-100).toBigDecimal() -> return invalid("lift")
            key=="pnl.dur" && n>FinancialLimits.MONTHS.toBigDecimal() -> return invalid("duration")
            key=="land.coeff" && n<1.toBigDecimal() -> return invalid("coefficient")
        }
    }
    var next=base+(key to text)
    if(key in costComponents && base[key]!=text) {
        val k=LandedCostCalculator.buildCoefficientFromComponents(
            next.n("land.logPct"),next.n("land.dutyPct"),next.n("land.vatPct"),next.n("land.brokerPct"))
        next += "land.coeff" to k.toBigDecimal().stripTrailingZeros().toPlainString()
    }
    if(key=="land.coeff" && base[key]!=text)next += "land.category" to CargoCategory.CUSTOM.name
    if(key.startsWith("land.")) {
        val reverse=next.importSource()=="land.target"
        val price=next.landedPreview().let { if(reverse) it.fobPrice else it.landedCost }
        val value=if(next[next.importSource()].isNullOrBlank()) "" else price.toBigDecimal().stripTrailingZeros().toPlainString()
        next += (if(reverse)"land.fob" else "land.target") to value
    }
    return Proposal(next,field=key)
}

internal fun BigDealViewModel.applyModule(change:Proposal):Boolean {
    val key=change.field ?: return false
    val binding=moduleFields()[key] ?: return false
    binding.value=change.fields.getValue(key)
    when(key.substringBefore('.')) {
        "land" -> {
            if(key=="land.coeff") pricing.selectedCategory.value=CargoCategory.CUSTOM
            if(key in costComponents)recalculateCustomCoefficient() else updateLandedCostCalculations()
        }
        "pnl" -> updatePnlCalculations()
        "ltv" -> updateLtvCalculations()
        "fn" -> updateFunnelCalculations()
        "promo" -> updatePromoCalculations()
    }
    refreshForm()
    return true
}
