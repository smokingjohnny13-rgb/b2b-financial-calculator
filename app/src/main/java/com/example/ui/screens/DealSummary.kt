package com.example.ui.screens

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.example.ui.viewmodel.importSource
import com.example.ui.viewmodel.TARGET_MARGIN
import com.example.ui.viewmodel.TARGET_MARKUP
import com.example.ui.viewmodel.BigDealViewModel
import com.example.ui.screens.AppModule.*
import com.example.ui.i18n.tr
import java.util.Locale

internal val jade = Color(0xFF006D5B)
internal val mint = Color(0xFFBDEEDD)
internal fun dec(v: Double?) = v?.takeIf { it.isFinite() }?.let {
    String.format(Locale.US,"%,.2f",it).replace(","," ").replace('.',',')
} ?: "—"

internal fun populated(m: AppModule, f: Map<String,String>): Boolean {
    fun has(vararg keys:String) = keys.any { !f[it].isNullOrBlank() }
    return when(m) {
        MARGIN_MARKUP -> has("margin.cost","margin.price")
        PRICE_WATERFALL -> has("wf.rsp","wf.cogs")
        COMMERCIAL_MIX -> has("to.amt")
        PROMO_BREAKEVEN -> has("promo.basePrice","promo.unitCost")
        KAM_CORRIDOR -> has("kam.shelf","kam.cogs")
        MEMORY -> has("deal.clientId")
        CONCESSION -> has("whatIf.PROMISE","whatIf.DISCOUNT")
        REBATE_TIMING -> has("whatIf.AMOUNT","whatIf.REBATE")
        LOAN_AMORT -> has("fin.principal")
        FX_CONVERTER -> false
        PAYMENT_TERMS -> has("terms.amt")
        CASH_GAP_FACTORING -> has("cg.rev","cg.cogs")
        MULTI_CCY_BASKET -> has("mc.principal")
        FX_STRESS_ROIC -> has("fxs.price","roic.rev")
        LANDED_COST -> has("land.fob","land.target")
        PNL_BREAKEVEN -> has("pnl.rev","pnl.cogs","pnl.opex","pnl.inv","pnl.fixed","pnl.unitPrice")
        COHORT_ROI -> has("workspace.cohort.cohort","workspace.cohort.cac","workspace.cohort.arpu")
        TORNADO -> has("pnl.rev","pnl.cogs")
        PLAN_FACT -> has("pf.aPrice","pf.pPrice","pf.aVol","pf.pVol")
        SAAS_LTV_FUNNEL -> has("ltv.arpu","ltv.cac","ltv.churn","fn.leads")
    }
}

@Composable
internal fun Summary(vm: BigDealViewModel, m: AppModule, form:Map<String,String>, overview:Boolean=false, quick:(String)->Unit={}, schedule:(Int)->Unit={}, onEdit:()->Unit) {
    val currency by vm.activeCurrency.collectAsState()
    fun money(x:Double?) = x?.let { vm.formatCurrency(it) } ?: "—"
    fun value(k:String) = form[k]?.takeIf(String::isNotBlank) ?: "—"
    fun pct(x:Double?) = if(x==null) "—" else dec(x)+" %"
    val price = tr("Price","Цена")
    val cost = tr("Cost","Себестоимость")
    val margin = tr("Margin","Маржа")
    val profit = tr("Profit","Прибыль")
    val term = tr("Term","Срок")
    val discount = tr("Discount","Скидка")
    val days = tr("Days","Дней")
    val volume = tr("Volume","Объём")
    val sales = tr("Revenue","Выручка")
    val rate = tr("Rate","Ставка")
    val detail = tr("Details","Подробности")
    val loan by vm.amortization.collectAsState()
    val pairs = mutableListOf<Pair<String,String>>()
    fun summary(k:String,v:String,vararg values:Pair<String,String>) {
        pairs.add(k to v)
        pairs.addAll(values)
    }
    with(vm) {
        when(m) {
            SAAS_LTV_FUNNEL -> with(ltvMetrics.value) {
                val valid = !form["ltv.arpu"].isNullOrBlank() && listOf("ltv.churn","ltv.gm").all { form[it]?.replace(',','.')?.toDoubleOrNull()?.let { n->n in 0.0..100.0 }==true }
                summary("LTV",money(ltv.takeIf { valid }),"CAC" to value("ltv.cac"),
                    "LTV/CAC" to (ltvCacRatio?.takeIf { valid }?.let { dec(it)+"×" }?:"—"),
                    "ARPU" to value("ltv.arpu"),margin+" / "+tr("Churn","Отток") to (value("ltv.gm")+"% / "+value("ltv.churn")+"%"))
            }
            LOAN_AMORT -> with(loan) {
                val valid = loan.schedule.isNotEmpty() && inputError==null
                summary(tr("Total payments","Всего к выплате"),money(totalPayments.takeIf { valid }),
                    tr("Principal","Кредит") to value("fin.principal"), tr("Interest","Переплата") to money(totalInterest.takeIf { valid }))
            }
            MARGIN_MARKUP -> {
                val metrics=form.priceFigures()
                val unit=tr("Profit / unit","Прибыль на единицу") to money(metrics[Metric.PROFIT])
                val share=margin to pct(metrics[Metric.MARGIN])
                val main=if(overview) unit else share
                summary(main.first,main.second,cost to value("margin.cost"),price to value("margin.price"),
                    if(overview) share else unit,tr("Markup","Наценка") to pct(metrics[Metric.MARKUP]))
            }
            PRICE_WATERFALL -> with(waterfallResult.value) {
                summary(tr("Net price","Чистая цена"),money(netNetPrice),price to money(shelfRspWithVat),cost to money(supplierCogs),
                    profit to money(supplierGrossProfit),margin to pct(supplierMarginPct))
            }
            LANDED_COST -> with(landedCostResult.value) {
                summary(tr("Inventory cost","Стоимость на складе"),money(inventoryCost),"FOB" to money(fobPrice),
                  tr("Freight","Доставка") to money(freightAmount),tr("Duty","Пошлина") to money(customsDutyAmount),
                  tr("Import VAT","НДС при ввозе") to money(importVatAmount))
            }
            PNL_BREAKEVEN -> with(pnlModel.value) {
                summary(tr("Net profit","Чистая прибыль"),money(netProfit),sales to money(grossRevenue),cost to money(cogs),
                    "ROI" to pct(roiPct.takeIf { initialInvestment>0 }),tr("Payback, mo.","Окупаемость, мес.") to dec(paybackMonths.takeIf { isPaybackAchievable && initialInvestment>0 }))
            }
            PROMO_BREAKEVEN -> with(promoResult.value) {
                val lift=when {
                    baseVolume<=0 || regularPrice<=0 || form["promo.unitCost"].isNullOrBlank() -> "—"
                    volumeOutOfRange -> tr("Out of range","Вне диапазона")
                    !isFeasible -> tr("Unattainable","Недостижим")
                    else -> pct(breakEvenVolumeLiftPct)
                }
                summary(tr("Required lift","Порог роста продаж"),lift,price to money(regularPrice),
                    cost to money(unitCost),volume to baseVolume.toString(),discount+" %" to value("promo.discPct"))
            }
            KAM_CORRIDOR -> with(kamCorridorResult.value.activeScenario) {
                summary(margin,pct(marginPct),price to money(shelfPrice),"Net-Net" to money(netNetPrice),
                    tr("Bonus","Бонус") to pct(backBonusPct),days to paymentDays.toString())
            }
            COMMERCIAL_MIX -> summary(tr("Blended margin","Маржа корзины"),pct(blendedBasketResult.value.blendedMarginPct),
                    discount+" %" to value("to.disc"),days to value("to.days"),tr("Amount","Сумма") to value("to.amt"),
                    tr("Equivalent","Эквивалент") to pct(tradeOffResult.value.equivalentDiscountForDaysPct))
            CASH_GAP_FACTORING -> with(cashGapResult.value) {
                summary(tr("Peak deficit","Пиковый дефицит"),money(peakCashDeficit),days to totalCashGapDays.toString(),
                    tr("Overdraft cost","Овердрафт") to money(overdraftCost),sales to money(dealRevenue),cost to money(cogsTotal))
            }
            PAYMENT_TERMS -> summary(tr("Present value","Стоимость сегодня"),money(paymentTermsResult.value.netPresentValue),
                    tr("Face value","Номинал") to value("terms.amt"),days to value("terms.days"),rate+" %" to value("terms.rate"),discount+" %" to value("terms.cashDisc"))
            MULTI_CCY_BASKET -> with(multiCreditResult.value) {
                summary(tr("Hedged rate","Ставка с хеджем"),if(hasMissingFxRates) tr("Missing rate","Нет курса") else pct(weightedEffectiveRateWithHedgePct),
                    tr("Amount","Сумма") to value("mc.principal"),term to value("mc.tenure"))
            }
            FX_STRESS_ROIC -> summary(tr("Break-even FX","Курс нулевой маржи"),dec(fxStressResult.value.marginWipeoutRate),
                    price to value("fxs.price"),cost to value("fxs.cogs"),tr("Spot","Курс") to value("fxs.spot"),"ROIC" to pct(hurdleRoicResult.value.annualizedRoicPct.takeIf { hurdleRoicResult.value.tiedUpCapital>0 }))
            FX_CONVERTER -> summary(currency.code+" → "+targetCurrency.value,currentCrossRate.value.toString(),
                tr("Base","База") to currency.code,tr("Target","Котировка") to targetCurrency.value)
            TORNADO -> with(tornadoResult.value) { summary(tr("Top driver","Ключевой фактор"),
                dominantFactor?.let { tr(it.nameEn,it.nameRu) }?:"—",tr("Change","Изменение") to pct(deltaPct),"EBITDA" to money(baseEbitda),tr("Low","Минимум") to money(dominantFactor?.downsideEbitda),tr("High","Максимум") to money(dominantFactor?.upsideEbitda)) }
            PLAN_FACT -> with(planFactResult.value) {
                summary(tr("Profit change","Отклонение прибыли"),if(hasActualData) money(netProfitDelta) else tr("No actuals","Нет факта"),
                    tr("Plan","План") to money(planNetProfit),tr("Actual","Факт") to money(actualNetProfit.takeIf { hasActualData }))
            }
            COHORT_ROI -> if(vm.cohort()!=null) with(requireNotNull(vm.cohort())){
                summary("ROI · "+tr("12 months","12 месяцев"),pct(roi12MonthPct),sales to money(total12MonthRevenue),
                    "CAC" to money(totalCacInvestment),profit to money(total12MonthNetProfit),tr("Clients","Клиенты") to cohortSize.toString())
            } else summary(tr("Cohort · 12 mo.","Когорта · 12 мес."),value("workspace.cohort.cohort"),
                "LTV" to value("workspace.cohort.ltv"),"CAC" to value("workspace.cohort.cac"),
                margin+" %" to value("workspace.cohort.grossMargin"),tr("Churn","Отток")+" %" to value("workspace.cohort.churn"))
            CONCESSION -> {
                val offer=runCatching { com.example.domain.calculator.VolumeOffer(
                    value("whatIf.PRICE").replace(',','.').toBigDecimal(),
                    value("whatIf.COST").replace(',','.').toBigDecimal(),
                    value("whatIf.BASE").toInt(),value("whatIf.PROMISE").toInt(),
                    value("whatIf.DISCOUNT").replace(',','.').toBigDecimal()) }.getOrNull()
                summary(tr("If fulfilled","Если объём выполнен"),money(offer?.fulfilled?.toDouble()),
                    profit to money(offer?.baseline?.toDouble()),tr("If missed","Без роста объёма") to money(offer?.missed?.toDouble()),
                    price to value("whatIf.PRICE"),discount+" %" to value("whatIf.DISCOUNT"))
            }
            REBATE_TIMING -> {
                val rebate=runCatching { com.example.domain.calculator.RebateComparison.calculate(
                    value("whatIf.AMOUNT").replace(',','.').toBigDecimal(),value("whatIf.CASH_DISCOUNT").replace(',','.').toBigDecimal(),
                    value("whatIf.REBATE").replace(',','.').toBigDecimal(),value("whatIf.CAPITAL_RATE").replace(',','.').toBigDecimal(),
                    java.time.LocalDate.parse(value("whatIf.AS_OF")),java.time.LocalDate.parse(value("whatIf.PAYOUT"))) }.getOrNull()
                summary(tr("Present value of rebate","Бонус в деньгах сегодня"),money(rebate?.presentValue?.toDouble()),
                    discount to money(rebate?.immediateDiscount?.toDouble()),tr("Bonus","Бонус") to money(rebate?.nominal?.toDouble()),
                    days to (rebate?.days?.toString()?:"—"),rate+" %" to value("whatIf.CAPITAL_RATE"))
            }
            MEMORY -> summary(tr("Client","Клиент"),value("session.clientName"),tr("Deal","Сделка") to value("session.dealTitle"),price to value("deal.sp"))
        }
    }
    val fields = when(m) {
        MARGIN_MARKUP -> listOf(if(overview)null else TARGET_MARGIN,"margin.cost","margin.price",
            if(overview)TARGET_MARGIN else null,TARGET_MARKUP)
        LOAN_AMORT -> listOf(null,"fin.principal",null)
        PNL_BREAKEVEN -> listOf(null,"pnl.rev","pnl.cogs",null,null)
        PROMO_BREAKEVEN -> listOf(null,"promo.basePrice","promo.unitCost","promo.baseVol","promo.discPct")
        LANDED_COST -> listOf(null,if(form.importSource()=="land.fob") "land.fob" else null,"land.logPct","land.dutyPct","land.vatPct")
        SAAS_LTV_FUNNEL -> listOf(null,"ltv.cac",null,"ltv.arpu",null)
        else -> emptyList<String?>()
    }
    fun Modifier.editAt(index:Int):Modifier {
        val key=fields.getOrNull(index) ?: return this
        return this.testTag("metric_$key").clickable { quick(key) }
    }
    val dark = Color(0xFF0A3939)
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Brush.linearGradient(listOf(dark,jade)))
        .clickable(onClickLabel=detail,onClick=onEdit).padding(16.dp),verticalArrangement=Arrangement.spacedBy(9.dp)) {
        Row { Text(pairs[0].first,Modifier.weight(1f),color=mint,fontSize=13.sp);Text(currency.code,color=mint,fontSize=12.sp) }
        Text(pairs[0].second+(if(fields.firstOrNull()!=null)"  ›" else ""),Modifier.editAt(0),color=Color.White,fontWeight=FontWeight.Bold,fontSize=28.sp,lineHeight=32.sp)
        pairs.drop(1).chunked(2).forEachIndexed { index,row ->
            HorizontalDivider(color=Color.White.copy(alpha=.2f))
            Row(horizontalArrangement=Arrangement.spacedBy(10.dp)) {
                row.forEachIndexed { pos,(k,v) ->
                    val idx=index*2+pos+1
                    Column(Modifier.weight(1f).editAt(idx)) {
                    Text(k,color=mint,fontSize=12.sp)
                    Text(v+(if(fields.getOrNull(idx)!=null)"  ›" else ""),color=Color.White,fontWeight=FontWeight.Bold,fontSize=16.sp)
                } }
            }
        }
        if(m==LOAN_AMORT && loan.schedule.isNotEmpty()){
            val (grace,normal)=loan.schedule.partition { it.isGracePeriod }
            HorizontalDivider(color=Color.White.copy(alpha=.2f))
            @Composable fun line(k:String,a:String,b:String){
                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                    Text(k,Modifier.weight(1.2f),color=mint,fontSize=12.sp)
                    if(grace.isNotEmpty()) Text(a,Modifier.weight(1f),color=Color.White,fontSize=13.sp)
                    if(normal.isNotEmpty()) Text(b,Modifier.weight(1f),color=Color.White,fontSize=13.sp)
                }
            }
            line(tr("Payments","Платежи"),tr("Grace","Грейс"),if(grace.isEmpty()) tr("Regular","Основные") else tr("After grace","После грейса"))
            line(tr("Count","Количество"),grace.size.toString(),normal.size.toString())
            line(tr("Annual rate","Годовая ставка"),pct(grace.firstOrNull()?.rateAppliedPct),pct(normal.firstOrNull()?.rateAppliedPct))
            line(tr("First payment","Первый платёж"),money(grace.firstOrNull()?.payment),money(normal.firstOrNull()?.payment))
            line(tr("Subtotal","За период"),money(grace.sumOf { it.payment }),money(normal.sumOf { it.payment }))
            Text(tr("Last payment","Последний платёж")+"  "+money(loan.schedule.last().payment),color=Color.White,fontWeight=FontWeight.Bold)
            Text(tr("Payments","Платежи")+"  "+loan.schedule.size+"  ·  "+tr("Contract, mo.","Договор, мес.")+" "+value("fin.tenure"),color=mint,fontSize=12.sp)
            if(loan.interestSaved>0.0) Text(tr("Savings ","Экономия ")+money(loan.interestSaved)+
                if(loan.periodsSaved>0) tr(" · Fewer payments "," · Платежей меньше на ")+loan.periodsSaved else "",
                color=mint,fontWeight=FontWeight.Bold,fontSize=14.sp)
            if(loan.schedule.size<=12) Row(Modifier.fillMaxWidth().height(42.dp),horizontalArrangement=Arrangement.spacedBy(5.dp),verticalAlignment=Alignment.Bottom) {
                val max=loan.schedule.maxOf { it.payment }.coerceAtLeast(.01)
                loan.schedule.forEachIndexed { i,r ->
                    val desc=tr("Payment ","Платёж ")+r.period+" · "+money(r.payment)
                    Box(Modifier.weight(1f).fillMaxHeight().semantics { contentDescription=desc }
                        .clickable { schedule(i) },contentAlignment=Alignment.BottomCenter) {
                        Box(Modifier.fillMaxWidth().fillMaxHeight((r.payment/max).toFloat().coerceIn(0f,1f))
                            .background(if(r.isGracePeriod) mint else Color.White,RoundedCornerShape(4.dp)))
                    }
                }
            }
            TextButton(onClick={schedule(0)},modifier=Modifier.testTag("loan_schedule")) {
                Text(tr("Payment schedule","График выплат")+"  ›",color=Color.White)
            }
        }
    }
}
