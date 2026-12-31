package com.example.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.domain.calculator.RoiForecastEngine
import com.example.domain.calculator.RoiPnlForecast
import com.example.ui.i18n.AppLanguage
import com.example.ui.i18n.tr
import com.example.ui.screens.AppModule.*
import com.example.ui.viewmodel.*
import kotlinx.coroutines.flow.MutableStateFlow

internal data class Move(val to:AppModule,val label:String,val lines:List<String>,val enabled:Boolean,val stamp:String,val proposedCost:String?=null,val apply:()->Unit)
private fun num(raw:String?) = raw?.replace(',','.')?.toDoubleOrNull()?.takeIf(Double::isFinite)

internal fun BigDealViewModel.cohort():RoiPnlForecast? {
    val fields=session.contextFields.value
    fun input(k:String)=num(fields["cohort.$k"])
    val n=fields["cohort.cohort"]?.toIntOrNull()?.takeIf{it>0}?:return null
    val h=input("churn")?.takeIf{it in 0.0..100.0}?:return null
    val m=input("grossMargin")?.takeIf{it in 0.0..100.0}?:return null
    val a=input("arpu")
    if(h==0.0 && a==null)return null
    if(h>0.0 && input("ltv")==null)return null
    return RoiForecastEngine.calculate12MonthForecast(cohortSize=n,cac=input("cac")?:0.0,ltv=input("ltv")?:0.0,
        churnRatePct=h,grossMarginPct=m,monthlyOpex=input("opex")?:0.0,arpu=a)
}

private val titles=mapOf(
    "fin.frequency" to "Частота платежей|Payment frequency","fin.scheme" to "Схема погашения|Repayment scheme",
    "session.dealTitle" to "Название|Title","session.clientName" to "Клиент|Client","session.selectedCurrency" to "Валюта|Currency",
    "ltv.gm" to "Валовая маржа, %|Gross margin, %","ltv.churn" to "Отток за месяц, %|Monthly churn, %",
    "ltv.arpu" to "ARPU|ARPU","ltv.cac" to "CAC|CAC","margin.cost" to "Себестоимость|Cost","margin.price" to "Цена продажи|Price",
    "fin.principal" to "Кредит|Principal","fin.rate" to "Ставка, %|Rate, %","fin.tenure" to "Срок, мес.|Term, months",
    "fin.graceEnabled" to "Грейс|Grace","fin.graceTenure" to "Льготный срок|Grace term","fin.graceRate" to "Ставка в грейс, %|Grace rate, %",
    "fin.postGraceRate" to "После грейса, %|Post-grace rate, %","fin.customMonthly" to "Основной платёж|Regular payment",
    "fin.customGraceMonthly" to "Платёж в грейс|Grace payment","fin.downPayment" to "Первый взнос|Down payment",
    "pnl.rev" to "Выручка|Revenue","pnl.cogs" to "Себестоимость|COGS","pnl.opex" to "Операционные расходы|Operating expenses",
    "pnl.inv" to "Инвестиции|Investment","pnl.dur" to "Срок, мес.|Term, months","wf.cogs" to "Себестоимость|Cost",
    "land.fob" to "Закупка FOB|FOB","wf.rsp" to "Цена на полке|Shelf price","wf.logistics" to "Логистика|Freight",
    "deal.vol" to "Объём|Volume","deal.sp" to "Цена|Price","deal.cp" to "Затраты|Costs",
    "terms.amt" to "Номинал|Nominal","terms.days" to "Отсрочка, дн.|Days","terms.rate" to "Ставка|Rate"
)

private fun BigDealViewModel.lang(ru:String,en:String)=if(appLanguage.value==AppLanguage.RU)ru else en
internal fun BigDealViewModel.fieldTitle(k:String):String {
    val name=titles[k]?:return when {
        k.startsWith("workspace.cohort.") -> lang("Когорта","Cohort")+" · "+k.substringAfterLast('.')
        else->k
    }
    return lang(name.substringBefore('|'),name.substringAfter('|'))
}

@Composable
internal fun ChangeRows(vm:BigDealViewModel,keys:List<String>,old:Map<String,String>,now:Map<String,String>) {
    fun ltv(f:Map<String,String>):Double? {
        val a=num(f["ltv.arpu"])?:return null
        val g=num(f["ltv.gm"])?.takeIf{it in 0.0..100.0}?:return null
        val c=num(f["ltv.churn"])?.takeIf{it>0&&it<=100}?:return null
        return a*g/c
    }
    if(keys.any{it.startsWith("ltv.")}){
        val a=ltv(old)
        val b=vm.ltvMetrics.value.ltv
        val ratioA=num(old["ltv.cac"])?.takeIf{it>0}?.let {a?.div(it)}
        Text("LTV   "+dec(a)+" → "+dec(b),fontWeight=FontWeight.Bold)
        Text("LTV/CAC   "+dec(ratioA)+" → "+dec(vm.ltvMetrics.value.ltvCacRatio))
    }
    keys.forEach { k->
        Text(vm.fieldTitle(k),fontWeight=FontWeight.Bold)
        Text((old[k].orEmpty().ifBlank{"—"}).take(100)+" → "+now[k].orEmpty().ifBlank{"—"}.take(100))
    }
}

@Composable
internal fun SaaSInputs(vm:BigDealViewModel) {
    var key by remember { mutableStateOf("") }
    var raw by remember { mutableStateOf("") }
    val opts=listOf("ltv.arpu" to vm.arpu,"ltv.gm" to vm.grossMarginPct,"ltv.churn" to vm.churnRatePct,"ltv.cac" to vm.cac)
    Column(verticalArrangement=Arrangement.spacedBy(4.dp),modifier=Modifier.padding(top=10.dp)){
        opts.forEach { (k,field) ->
            val x by field.collectAsState()
            Pane(vm.fieldTitle(k),trailing=x.ifBlank{"—"}) { key=k;raw=x }
        }
        Text(tr("LTV = ARPU × margin ÷ churn","LTV = ARPU × маржа ÷ отток"))
    }
    if(key.isEmpty())return
    val max=if(key=="ltv.gm"||key=="ltv.churn")100.0 else 1e12
    val valid=raw.isBlank()||num(raw)?.let{it in 0.0..max}==true
    AlertDialog(onDismissRequest={key=""},title={Text(vm.fieldTitle(key))},text={
        Column{
            OutlinedTextField(raw,{raw=it.take(20)},singleLine=true,isError=!valid,
                keyboardOptions=androidx.compose.foundation.text.KeyboardOptions(keyboardType=androidx.compose.ui.text.input.KeyboardType.Decimal))
            if(!valid)Text(if(max==100.0)tr("Enter 0–100%","Введите от 0 до 100 %") else tr("Check the amount","Проверьте сумму"),color=MaterialTheme.colorScheme.error)
        }
    },confirmButton={TextButton(enabled=valid,onClick={opts.first{it.first==key}.second.value=raw.trim();vm.updateLtvCalculations();vm.refreshForm();key=""}){Text(tr("Apply","Применить"))}},
    dismissButton={TextButton(onClick={key=""}){Text(tr("Cancel","Отмена"))}})
}

private class Replacement(val label:String,val old:String,val next:String,val set:()->Unit)
internal fun BigDealViewModel.moves(m:AppModule):List<Move> = buildList {
    val vm=this@moves
    fun n(x:Double)=session.formatCleanNum(x)
    fun pair(k:String,field:MutableStateFlow<String>,value:String) =
        Replacement(fieldTitle(k),field.value,value){field.value=value}
    fun context(k:String,name:String,v:String)=Replacement(name,session.contextFields.value["cohort.$k"].orEmpty(),v){session.tag("cohort.$k",v)}
    fun offer(destination:AppModule, vararg fields:Replacement, ok:Boolean=true, hint:String=""){
        val name=lang(m.titleRu,m.titleEn)+" → "+lang(destination.titleRu,destination.titleEn)
        val lines=fields.map { it.label+"\n"+it.old.ifBlank{"—"}+"   →   "+it.next.ifBlank{"—"} }+
            listOfNotNull(hint.takeIf{it.isNotBlank()},if(!ok)lang("Проверьте исходные данные","Check source inputs") else null)
        val stamp=fields.joinToString("|"){it.next}
        val cost=if(destination==MARGIN_MARKUP && m==LANDED_COST) fields.firstOrNull()?.next else null
        add(Move(destination,name,lines,ok,stamp,cost){
            fields.forEach { it.set() }
            vm.recalculateAll()
            session.tag("link."+destination.name,m.name+"|"+stamp)
        })
    }
    val base=selectedCurrency.value
    val target=targetCurrency.value
    val market=currencyRates.value
    fun quote(foreign:String):Double? {
        val b=market.firstOrNull { it.code==base }?.rateToBaseUsd ?: return null
        val f=market.firstOrNull { it.code==foreign }?.rateToBaseUsd ?: return null
        return (b/f).takeIf { it.isFinite() && it>0 && base!=foreign }
    }
    fun intoBasket(foreign:String,raw:String){
        val key="basket.$base.$foreign"
        val prev=session.contextFields.value[key]?:quote(foreign)?.let(::n).orEmpty()
        val ok=foreign in creditSelectedCurrencies.value && quote(foreign)!=null && (num(raw)?:0.0)>0
        offer(MULTI_CCY_BASKET,Replacement("$base / $foreign",prev,raw){session.tag(key,raw)},ok=ok,
            hint=if(foreign !in creditSelectedCurrencies.value)lang("Добавьте $foreign в корзину","Select $foreign in the basket")
            else lang("Только курс этой корзины. Ставки и доли сохранятся.","Basket quote only. Rates and allocations stay unchanged."))
    }
    fun intoStress(foreign:String,raw:String){
        offer(FX_STRESS_ROIC,pair(lang("Валюта","Currency"),fxForeignCurrency,foreign),
            pair("$base / $foreign",fxSpotRate,raw),ok=(num(raw)?:0.0)>0 && quote(foreign)!=null,
            hint=lang("Базовый курс за единицу иностранной валюты. Проверьте курс хеджа.",
                "Base price of one foreign unit. Check your hedge rate."))
    }
    val sim=session.negotiation
    fun scenario(k:ScenarioField,label:String,v:String) =
        Replacement(label,sim.values.value[k].orEmpty(),v){sim.put(k to v)}
    fun current(k:ScenarioField)=sim.values.value[k].orEmpty()
    val c=lang("Себестоимость","Unit cost")
    val price=lang("Цена","Price")
    val vol=dealApprovalVolumeUnits.value.toIntOrNull()?:0
    when(m){
        LANDED_COST->{
            val x=landedCostResult.value.inventoryCost
            offer(MARGIN_MARKUP,pair("margin.cost",marginCostInput,n(x)),ok=x>0,
                hint=lang("Цена продажи сохранится","Sale price stays unchanged"))
            offer(PRICE_WATERFALL,pair("wf.cogs",waterfallCogs,n(x)),ok=x>0)
            offer(KAM_CORRIDOR,pair(c,kamBaseCogs,n(x)),ok=x>0)
        }
        MARGIN_MARKUP->{
            val x=marginCostInput.value
            val y=marginPriceInput.value
            val valid=num(x)!=null&&num(y)!=null
            offer(KAM_CORRIDOR,pair(price,kamBaseShelfPrice,y),pair(c,kamBaseCogs,x),ok=valid)
            offer(PROMO_BREAKEVEN,pair(price,promoBasePrice,y),pair(c,promoUnitCost,x),ok=valid)
            offer(PRICE_WATERFALL,pair("wf.cogs",waterfallCogs,x),ok=num(x)!=null)
        }
        PRICE_WATERFALL->{
            val w=waterfallResult.value
            val net=w.invoicePrice.toBigDecimal().subtract(w.backBonusAmount.toBigDecimal()).toDouble()
            val costs=w.supplierCogs.toBigDecimal().add(w.logisticsCostPerUnit.toBigDecimal()).toDouble()
            val ok=num(waterfallRsp.value)!=null
            offer(PNL_BREAKEVEN,pair("pnl.rev",pnlRevenue,n(net*vol)),pair("pnl.cogs",pnlCogs,n(costs*vol)),
                pair(price,unitPrice,n(net)),pair(c,unitCost,n(costs)),ok=ok&&vol>0,
                hint=lang("Объём · $vol шт. Доставка включена в затраты один раз.","Volume · $vol units. Delivery is included once in costs."))
            offer(MARGIN_MARKUP,pair("margin.price",marginPriceInput,n(w.netNetPrice)),pair("margin.cost",marginCostInput,n(w.supplierCogs)),ok=ok)
            offer(PROMO_BREAKEVEN,pair(price,promoBasePrice,n(net)),pair(c,promoUnitCost,n(costs)),
                pair(lang("Объём","Volume"),promoBaseVolume,dealApprovalVolumeUnits.value),ok=ok&&net>0&&vol>0)
        }
        SAAS_LTV_FUNNEL->{
            val h=num(churnRatePct.value)
            val g=num(grossMarginPct.value)
            val l=ltvMetrics.value.ltv
            offer(COHORT_ROI,context("arpu","ARPU",arpu.value),context("ltv","LTV",l?.let{n(it)}.orEmpty()),
                context("grossMargin",lang("Маржа, %","Margin, %"),grossMarginPct.value),
                context("churn",lang("Отток, %","Churn, %"),churnRatePct.value),context("cac","CAC",cac.value),
                ok=h!=null&&h in 0.0..100.0&&g!=null&&g in 0.0..100.0&&num(arpu.value)!=null&&(h==0.0||l!=null))
        }
        COHORT_ROI->{
            val f=cohort()
            if(f!=null)offer(PNL_BREAKEVEN,pair("pnl.rev",pnlRevenue,n(f.total12MonthRevenue)),
                pair("pnl.cogs",pnlCogs,n((f.total12MonthRevenue-f.total12MonthGrossProfit).coerceAtLeast(0.0))),
                pair("pnl.opex",pnlOpex,n(f.total12MonthOpex)),pair("pnl.inv",pnlInvestment,n(f.totalCacInvestment)),pair("pnl.dur",pnlDurationMonths,"12"))
        }
        PLAN_FACT->{
            val f=planFactResult.value
            offer(PNL_BREAKEVEN,pair("pnl.rev",pnlRevenue,n(f.actualRevenue)),pair("pnl.cogs",pnlCogs,n(f.actualCogs)),
                pair(price,unitPrice,n(f.actualPrice)),pair(c,unitCost,n(f.actualCost)),ok=f.hasActualData)
        }
        PAYMENT_TERMS->{
            offer(CASH_GAP_FACTORING,pair("terms.amt",cashGapRevenue,termsDealAmount.value),
            pair("terms.days",cashGapCustomerDays,termsDays.value),ok=num(termsDealAmount.value)!=null,hint=lang("Переносится номинал без дисконтирования.","Nominal amount before discounting."))
            val start=runCatching{java.time.LocalDate.parse(current(ScenarioField.AS_OF))}.getOrNull()?:java.time.LocalDate.now()
            val days=termsDays.value.toIntOrNull()?.takeIf{it in 0..36500}
            offer(REBATE_TIMING,scenario(ScenarioField.AS_OF,lang("Дата расчёта","As of"),start.toString()),
                scenario(ScenarioField.PAYOUT,lang("Дата выплаты","Payout"),start.plusDays(days?.toLong()?:0L).toString()),
                scenario(ScenarioField.AMOUNT,lang("Номинал","Amount"),termsDealAmount.value),
                scenario(ScenarioField.CASH_DISCOUNT,lang("Скидка","Discount"),termsCashDiscount.value),
                scenario(ScenarioField.CAPITAL_RATE,lang("Ставка","Rate"),termsAnnualRate.value),ok=days!=null&&num(termsDealAmount.value)!=null)
        }
        REBATE_TIMING->{
            val days=runCatching { java.time.temporal.ChronoUnit.DAYS.between(
                java.time.LocalDate.parse(current(ScenarioField.AS_OF)),
                java.time.LocalDate.parse(current(ScenarioField.PAYOUT))) }.getOrNull()?.takeIf{it in 0L..36500L}
            offer(PAYMENT_TERMS,pair("terms.days",termsDays,days?.toString().orEmpty()),pair("terms.amt",termsDealAmount,current(ScenarioField.AMOUNT)),
            pair(lang("Скидка","Discount"),termsCashDiscount,current(ScenarioField.CASH_DISCOUNT)),
            pair("terms.rate",termsAnnualRate,current(ScenarioField.CAPITAL_RATE)),ok=days!=null&&num(current(ScenarioField.AMOUNT))!=null)
        }
        PROMO_BREAKEVEN->offer(CONCESSION,scenario(ScenarioField.PRICE,price,promoBasePrice.value),
            scenario(ScenarioField.COST,c,promoUnitCost.value),scenario(ScenarioField.BASE,lang("Объём","Volume"),promoBaseVolume.value),
            scenario(ScenarioField.DISCOUNT,lang("Скидка","Discount"),promoDiscountPct.value),ok=num(promoBasePrice.value)!=null)
        KAM_CORRIDOR->{
            val scenarioData=kamCorridorResult.value.activeScenario
            offer(CONCESSION,scenario(ScenarioField.PRICE,price,kamBaseShelfPrice.value),
                scenario(ScenarioField.COST,c,kamBaseCogs.value),
                scenario(ScenarioField.DISCOUNT,lang("Скидка","Discount"),n(scenarioData.frontDiscountPct)),
                ok=num(kamBaseShelfPrice.value)!=null,hint=lang("Без бонусов и логистики","Before bonus and delivery"))
        }
        CONCESSION->{
            val x=current(ScenarioField.PRICE)
            val d=num(current(ScenarioField.DISCOUNT))
            val discounted=num(x)?.let { n(it * (1-(d?:0.0)/100)) }.orEmpty()
            offer(KAM_CORRIDOR,pair(price,kamBaseShelfPrice,discounted),pair(c,kamBaseCogs,current(ScenarioField.COST)),
                ok=discounted.isNotEmpty() && d!=null && d in 0.0..100.0,
                hint=lang("Цена после уступки станет исходной ценой сценария.","The discounted price becomes the new scenario base."))
        }
        FX_CONVERTER->{
            val rate=quote(target)?.let(::n).orEmpty()
            intoStress(target,rate)
            intoBasket(target,rate)
        }
        FX_STRESS_ROIC->intoBasket(fxForeignCurrency.value,fxSpotRate.value)
        LOAN_AMORT->offer(MULTI_CCY_BASKET,pair("fin.principal",creditPrincipal,principalAmount.value),
             pair("fin.tenure",creditTenureMonths,tenureMonths.value),ok=(num(principalAmount.value)?:0.0)>0 && (tenureMonths.value.toIntOrNull()?:0)>0)
        PNL_BREAKEVEN->{
            val p=pnlModel.value
            offer(FX_STRESS_ROIC,pair("pnl.rev",hurdleDealRevenue,pnlRevenue.value),pair(lang("Прибыль","Net profit"),hurdleNetProfit,n(p.netProfit)),
                pair(lang("Капитал","Capital"),hurdleTiedUpCapital,pnlInvestment.value),ok=num(pnlRevenue.value)!=null&&p.netProfit>=0,
                hint=lang("Базовый сценарий ROIC. Проверьте длительность цикла.","ROIC baseline. Check the duration."))
            offer(PLAN_FACT,pair(price,planFactPlanPrice,unitPrice.value),pair(c,planFactPlanCost,unitCost.value),
                pair("deal.vol",planFactPlanVolume,dealApprovalVolumeUnits.value),
                ok=vol>0&&num(unitPrice.value)!=null&&num(unitCost.value)!=null,
                hint=lang("Нужны цена, затраты на единицу и объём партии. Факт сохранится.","Set price, unit cost and volume. Actuals stay intact."))
        }
        CASH_GAP_FACTORING->offer(PAYMENT_TERMS,pair("terms.amt",termsDealAmount,cashGapRevenue.value),pair("terms.days",termsDays,cashGapCustomerDays.value),ok=num(cashGapRevenue.value)!=null)
        COMMERCIAL_MIX->offer(PAYMENT_TERMS,pair("terms.amt",termsDealAmount,tradeOffDealAmount.value),pair("terms.days",termsDays,tradeOffDeferralDays.value),
            pair("terms.rate",termsAnnualRate,tradeOffAnnualRate.value),pair(lang("Скидка","Discount"),termsCashDiscount,tradeOffDiscountPct.value),ok=num(tradeOffDealAmount.value)!=null)
        MULTI_CCY_BASKET->{
            val foreign=target.takeIf { it!=base && it in creditSelectedCurrencies.value }
                ?: creditSelectedCurrencies.value.firstOrNull { it!=base } ?: target
            if(foreign in creditSelectedCurrencies.value && foreign!=base)
                intoStress(foreign,session.contextFields.value["basket.$base.$foreign"]?:quote(foreign)?.let(::n).orEmpty())
            val f=multiCreditResult.value
            offer(LOAN_AMORT,if(isGracePeriodEnabled.value)pair("fin.postGraceRate",postGraceInterestRate,n(f.weightedEffectiveRateWithHedgePct))
            else pair("fin.rate",annualInterestRate,n(f.weightedEffectiveRateWithHedgePct)),ok=!f.hasMissingFxRates&&num(creditPrincipal.value)!=null)
        }
        else->Unit
    }
}

@Composable
internal fun Connections(vm:BigDealViewModel,module:AppModule,form:Map<String,String>,confirm:(Move)->Unit,go:(AppModule)->Unit) {
    val ref=vm.session.contextFields.value["link."+module.name]
    val source=AppModule.entries.find { it.name==ref?.substringBefore('|') }
    val transfers=vm.moves(module)
    val related=when(module){
        PNL_BREAKEVEN->listOf(PLAN_FACT,COHORT_ROI,PRICE_WATERFALL)
        TORNADO->emptyList()
        KAM_CORRIDOR->listOf(MEMORY,CONCESSION)
        MEMORY->listOf(KAM_CORRIDOR)
        CONCESSION->listOf(KAM_CORRIDOR,PROMO_BREAKEVEN)
        PROMO_BREAKEVEN->listOf(CONCESSION,PRICE_WATERFALL)
        PAYMENT_TERMS->listOf(REBATE_TIMING)
        REBATE_TIMING->listOf(PAYMENT_TERMS)
        MULTI_CCY_BASKET->listOf(FX_CONVERTER,FX_STRESS_ROIC)
        FX_CONVERTER->listOf(LOAN_AMORT,MULTI_CCY_BASKET,FX_STRESS_ROIC)
        LOAN_AMORT->listOf(FX_CONVERTER)
        FX_STRESS_ROIC->listOf(MULTI_CCY_BASKET,FX_CONVERTER)
        COHORT_ROI->listOf(SAAS_LTV_FUNNEL)
        else->emptyList()
    }
    Column(verticalArrangement=Arrangement.spacedBy(8.dp)){
        if(module==TORNADO || module==PNL_BREAKEVEN){
            val desc=listOf("pnl.rev","pnl.cogs","pnl.opex").joinToString(" · "){vm.fieldTitle(it)+" "+form[it].orEmpty().ifBlank{"—"}}
            Pane(tr("Tornado uses current P&L","Торнадо использует текущий P&L"),desc){
                go(if(module==TORNADO)PNL_BREAKEVEN else TORNADO)
            }
        }
        if(module==MULTI_CCY_BASKET){
            val prefix="basket."+vm.selectedCurrency.value+"."
            vm.session.contextFields.value.filterKeys { it.startsWith(prefix) }.forEach { (key,v)->
                TextButton(onClick={
                    vm.session.contextFields.value=vm.session.contextFields.value-key
                    vm.recalculateAll()
                    vm.refreshForm()
                }){Text("1 "+key.removePrefix(prefix)+" = "+v+" "+vm.selectedCurrency.value+tr(" · Reset quote"," · Сбросить курс"))}
            }
        }
        if(module==PRICE_WATERFALL||module==PNL_BREAKEVEN) OutlinedTextField(form["deal.vol"].orEmpty(),{s->if(s.length<10&&s.all(Char::isDigit)) {vm.updateBatchVolume(s);vm.refreshForm()}},
            label={Text(tr("Batch volume","Объём партии, шт."))},modifier=Modifier.fillMaxWidth())
        if(source!=null){
            val next=vm.moves(source).firstOrNull{it.to==module}
            val changed=next==null||ref?.substringAfter('|')!=next.stamp
            Pane(tr("Source","Источник")+" · "+tr(source.titleEn,source.titleRu),
                if(changed)tr("Source changed · compare","Источник изменился · сравнить") else tr("Compare values","Сравнить значения")){if(next!=null)confirm(next) else go(source)}
        }
        if(transfers.isNotEmpty()) Text(tr("Transfer data","Передать данные"),fontWeight=FontWeight.Bold)
        transfers.forEach { op ->Pane(tr(op.to.titleEn,op.to.titleRu),tr("Review changes","Сравнить значения")){confirm(op)} }
        if(related.isNotEmpty()) Text(tr("Open without transfer","Открыть без переноса"),fontWeight=FontWeight.Bold)
        related.forEach { dest->Pane(tr(dest.titleEn,dest.titleRu)){go(dest)} }
    }
}

// Legacy editors can still run by themselves in tests and embedded layouts.
internal val LocalMoveReview = staticCompositionLocalOf<((AppModule,AppModule)->Unit)?> { null }
