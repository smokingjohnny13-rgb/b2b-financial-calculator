package com.example.ui.screens

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.*
import com.example.data.model.*
import com.example.ui.i18n.tr
import com.example.ui.i18n.AppLanguage
import com.example.ui.i18n.LocalAppLanguage
import com.example.ui.viewmodel.*
import com.example.util.toCleanDouble
import kotlinx.coroutines.*

internal enum class Metric(val en:String,val ru:String,val pct:Boolean=false) {
    INVENTORY("Inventory cost","На складе"), LANDED("Landed cost","Ввоз с НДС"), FOB("FOB","FOB"),
    IMPORT_VAT("Import VAT","Ввозной НДС"), DEDUCTION("Recoverable VAT","НДС к вычету"),
    FREIGHT("Freight","Доставка"), DUTY("Duty","Пошлина"), BROKER("Fees","Сборы"), COEFFICIENT("Coefficient","Коэффициент"),
    NET("Net profit","Чистая прибыль"), GROSS("Gross profit","Валовая прибыль"), EBITDA_VALUE("EBITDA","EBITDA"),
    ROI("ROI","ROI",true), PAYBACK("Payback, mo.","Окупаемость, мес."),
    BE_UNITS("Break-even, units","Безубыток, шт."), BE_REVENUE("Break-even sales","Порог выручки"),
    PROMO_PRICE("Promo price","Промоцена"), PROMO_UNIT("Profit per unit","Прибыль по акции / ед."),
    PROMO_PROFIT("Promo profit","Прибыль по акции"), PROMO_DELTA("Profit vs base","Разница с базой"),
    LIFT("Required lift","Порог роста",true), REQUIRED("Required units","Нужно продать, шт."),
    LTV("LTV","LTV"), ACQUISITION("CAC","CAC"), RATIO("LTV/CAC","LTV/CAC"),
    LIFETIME("Lifetime, mo.","Срок жизни, мес."), RECOVERY("CAC payback, mo.","Возврат CAC, мес."),
    PIPELINE("Won sales","Сумма продаж"), CONVERSION("Win rate","Конверсия",true),
    MQL("Leads → MQL","Лиды → MQL",true), SQL("MQL → SQL","MQL → SQL",true),
    OPP("SQL → Offers","SQL → КП",true), WON("Offers → Wins","КП → Сделки",true),
    COST("Cost","Себестоимость"), PRICE("Price","Цена"), MARGIN("Margin","Маржа",true),
    PROFIT("Profit / unit","Прибыль / ед."), MARKUP("Markup","Наценка",true),
    PRINCIPAL("Loan","Кредит"), TOTAL("Total payments","Всего к выплате"),
    INTEREST("Interest","Переплата"), COUNT("Payments","Платежей"),
    GRACE("Grace payment","Платёж в грейс"), REGULAR("First regular","Первый основной"),
    LAST("Last payment","Последний платёж"), SAVING("Savings","Экономия")
}
internal typealias Figures = Map<Metric,Double?>

internal fun Inputs.priceFigures(): Figures {
    val result = pricingResult()
    return linkedMapOf(
        Metric.PRICE to this["margin.price"].toCleanDouble(),
        Metric.MARGIN to result?.takeIf { it.sellingPrice>0 }?.marginPct,
        Metric.PROFIT to result?.grossProfit,
        Metric.MARKUP to result?.takeIf { it.cost>0 }?.markupPct,
        Metric.COST to this["margin.cost"].toCleanDouble()
    )
}

internal fun Inputs.loanFigures(summary:AmortizationSummary? = null): Figures {
    val loan = (summary ?: loanSummary(this)).takeIf { it.schedule.isNotEmpty() && it.inputError==null }
    return linkedMapOf(
        Metric.TOTAL to loan?.totalPayments, Metric.INTEREST to loan?.totalInterest,
        Metric.COUNT to loan?.schedule?.size?.toDouble(),
        Metric.GRACE to loan?.schedule?.firstOrNull { it.isGracePeriod }?.payment,
        Metric.REGULAR to loan?.schedule?.firstOrNull { !it.isGracePeriod }?.payment,
        Metric.LAST to loan?.schedule?.lastOrNull()?.payment, Metric.SAVING to loan?.interestSaved,
        Metric.PRINCIPAL to this["fin.principal"].toCleanDouble()
    )
}

@Composable
internal fun ImpactTable(a:Figures,b:Figures,left:String,right:String,onlyChanges:Boolean=false,
                         deltas:Boolean=true) {
    val keys = (a.keys+b.keys).filter { (a[it]!=null || b[it]!=null) && (!onlyChanges || a[it]!=b[it]) }
    @Composable fun cell(t:String, bold:Boolean=false, start:Boolean=false, extra:String="") {
        Column(Modifier.fillMaxWidth()) {
            Text(t,Modifier.fillMaxWidth(),fontSize=13.sp,lineHeight=17.sp,
                fontWeight=if(bold) FontWeight.Bold else FontWeight.Normal,
                textAlign=if(start)TextAlign.Start else TextAlign.End)
            if(extra.isNotEmpty()) Text(extra,Modifier.fillMaxWidth(),fontSize=12.sp,lineHeight=15.sp,
                textAlign=TextAlign.End,color=MaterialTheme.colorScheme.primary)
        }
    }
    @Composable fun line(k:String,x:String,y:String,extra:String="") {
        Row(Modifier.fillMaxWidth().padding(vertical=5.dp),horizontalArrangement=Arrangement.spacedBy(5.dp)) {
            Box(Modifier.weight(1.09f)){cell(k,start=true)}
            Box(Modifier.weight(1f)){cell(x)}
            Box(Modifier.weight(1.1f)){cell(y,bold=true,extra=extra)}
        }
    }
    Column(Modifier.fillMaxWidth().testTag("impact_table")) {
        line(tr("Metric","Показатель"),left,right)
        if(keys.isEmpty()) Text(tr("No differences to show","Нет различий для показа"),fontSize=13.sp)
        keys.forEach { key ->
            val x=a[key]; val y=b[key]
            fun show(v:Double?)=when {
                v==null -> "—"
                key==Metric.COUNT || key==Metric.REQUIRED || key==Metric.BE_UNITS -> v.toLong().toString()
                key==Metric.RATIO -> dec(v)+"×"
                key==Metric.COEFFICIENT -> v.toBigDecimal().stripTrailingZeros().toPlainString()
                else -> dec(v)+if(key.pct)" %" else ""
            }
            val diff=if(x!=null && y!=null) y.toBigDecimal().subtract(x.toBigDecimal()).toDouble() else null
            val extra=if(!deltas || diff==null || show(x)==show(y)) "" else
                (if(diff>0)"+" else "")+(if(key.pct)dec(diff)+tr(" pp"," п. п.") else show(diff))
            HorizontalDivider()
            line(tr(key.en,key.ru),show(x),show(y),extra)
        }
    }
}

@Composable
internal fun PreviewField(vm:BigDealViewModel,key:String,close:()->Unit) {
    val base=remember(key) { vm.form() }
    val group=if(key.startsWith("target."))"margin" else key.substringBefore('.')
    val loan=group=="fin"
    val target=key==TARGET_MARGIN || key==TARGET_MARKUP
    val custom=key.startsWith("fin.custom")
    val whole=key=="fin.tenure" || key=="fin.graceTenure"
    val initial=remember(key) {
        if(target || (key=="fin.graceTenure" && base["fin.graceEnabled"]!="true")) "" else base[key].orEmpty()
    }
    var raw by rememberSaveable(key) { mutableStateOf(initial) }
    var stale by remember { mutableStateOf(false) }
    val old=remember(base) { if(loan) base.loanFigures(vm.amortization.value) else base.figures(group) }
    val pending=remember(raw,key) { mutableStateOf<Proposal?>(null) }
    LaunchedEffect(raw,key) {
        if(loan) delay(100)
        pending.value=withContext(Dispatchers.Default) { propose(base,key,raw) }
    }
    val change=pending.value
    val title=when(key) {
        TARGET_MARGIN -> tr("Target margin, %","Желаемая маржа, %")
        TARGET_MARKUP -> tr("Target markup, %","Желаемая наценка, %")
        else -> vm.fieldTitle(key)
    }
    val error=when {
        stale -> tr("Deal changed. Reopen this field.","Сделка изменилась. Откройте поле заново.")
        change?.error==null -> null
        change.error=="share" -> tr("Enter 0–100%.","Введите значение от 0 до 100 %.")
        change.error=="count" -> tr("Enter a whole number up to 2,147,483,647.","Введите целое число до 2 147 483 647.")
        change.error=="lift" -> tr("Sales cannot fall by more than 100%.","Продажи не могут снизиться больше чем на 100 %.")
        change.error=="duration" -> tr("Enter up to 600 months.","Максимальный срок 600 месяцев.")
        change.error=="coefficient" -> tr("The coefficient must be at least 1.","Коэффициент должен быть не меньше 1.")
        change.error=="volume" -> tr("Volume must be positive.","Объём должен быть больше нуля.")
        change.error=="source" -> tr("Check the import mode.","Проверьте режим расчёта импорта.")
        change.error=="margin" -> tr("Margin must be below 100%.","Маржа должна быть меньше 100 %.")
        change.error=="cost" -> tr("Set a positive cost first.","Сначала задайте положительную себестоимость.")
        change.error=="rate" -> tr("Rate must be between 0 and 1,000%.","Допустимая ставка от 0 до 1 000 %.")
        change.error=="term" -> tr("Use 1–600 months. Grace cannot exceed term.","Срок от 1 до 600 месяцев. Грейс не длиннее срока.")
        change.error=="down" -> tr("Down payment must be below principal.","Взнос должен быть меньше суммы кредита.")
        change.error=="amount" -> tr("Check the amount.","Проверьте сумму.")
        else -> tr("Enter a non-negative number.","Введите неотрицательное число.")
    }
    var hint by remember(key) { mutableStateOf(false) }
    val focus=remember { FocusRequester() }
    // The host Scaffold already consumes IME insets. Keep action buttons out of the scroll area.
    Box(Modifier.fillMaxSize(),contentAlignment=Alignment.BottomCenter) {
        Box(Modifier.matchParentSize().background(Color.Black.copy(alpha=.42f))
            .clickable(interactionSource=remember { MutableInteractionSource() },indication=null,onClick=close))
        Surface(Modifier.widthIn(max=560.dp).fillMaxWidth().semantics { paneTitle=title },
            shape=RoundedCornerShape(topStart=22.dp,topEnd=22.dp),tonalElevation=3.dp) {
        Column(Modifier.fillMaxWidth().padding(horizontal=16.dp,vertical=10.dp)) {
            Row(verticalAlignment=Alignment.CenterVertically) {
                Text(title,Modifier.weight(1f),fontSize=18.sp,fontWeight=FontWeight.Bold)
                TextButton(onClick={hint=!hint}){ Text(tr("Help / RU","Подсказка"),fontSize=12.sp) }
            }
            OutlinedTextField(raw,{raw=it},modifier=Modifier.fillMaxWidth().focusRequester(focus).testTag("preview_input"),
                singleLine=true,isError=error!=null && raw!=initial,keyboardOptions=KeyboardOptions(
                    keyboardType=if(whole || key in countFields)KeyboardType.Number else KeyboardType.Decimal),
                suffix={Text(when {
                    whole || key=="pnl.dur" -> tr("mo.","мес.")
                    key in countFields -> tr("units","шт.")
                    key=="land.coeff" -> "×"
                    target || key in shareFields || key in costComponents || key=="promo.simLift" ||
                        key.endsWith("Rate") || key=="fin.rate" -> "%"
                    else -> vm.selectedCurrency.value })})
            Column(Modifier.weight(1f,fill=false).verticalScroll(rememberScrollState())) {
                if(hint) GroupHelp(group)
                if(key in costComponents && base.landedPreview().hasManualCoeffOverride)
                    Text(tr("This rate replaces the manual coefficient.","При изменении ставки ручной коэффициент будет пересчитан."),fontSize=12.sp)
                if(custom) TextButton(onClick={raw=""}){ Text(tr("Use scheduled payment","Вернуть платёж по графику")) }
                if(key=="fin.graceTenure") Text(tr("0 disables grace","0 отключает грейс"),fontSize=12.sp)
                if(key=="margin.cost" && vm.session.contextFields.value["link.MARGIN_MARKUP"].orEmpty().isNotBlank())
                    Text(tr("Manual cost unlinks the source.","Ручной ввод отключит связь с источником."),fontSize=12.sp)
                when {
                    error!=null && (raw!=initial || !target) -> Text(error,color=MaterialTheme.colorScheme.error)
                    change==null -> LinearProgressIndicator(Modifier.fillMaxWidth())
                    else -> {
                        val next = if(loan) change.fields.loanFigures(change.loan) else change.fields.figures(group)
                        ImpactTable(old,next,tr("Now","Сейчас"),tr("After","Будет"))
                        if(loan && next[Metric.TOTAL]==null) Text(tr("Enter loan amount and term.","Укажите сумму и срок кредита."))
                        if(group in extraGroups)ScenarioNote(group,change.fields,next)
                        if(group=="margin" && next[Metric.PROFIT]==null) Text(tr("Enter cost and sale price.","Укажите себестоимость и цену продажи."))
                    }
                }
            }
            Row(Modifier.fillMaxWidth().padding(top=6.dp),horizontalArrangement=Arrangement.spacedBy(10.dp)) {
                OutlinedButton(onClick=close,modifier=Modifier.weight(1f).testTag("preview_cancel")){
                    Text(tr("Cancel","Отмена"))
                }
                Button(enabled=change!=null && error==null && change.fields!=base && (raw!=initial || custom),
                    onClick={if(change!=null && vm.applyProposal(base,change))close() else stale=true},
                    modifier=Modifier.weight(1.3f).testTag("preview_apply")){Text(tr("Apply","Применить"))}
            }
        }
        }
    }
    LaunchedEffect(key){focus.requestFocus()}
}

@Composable
internal fun QuickInputs(vm:BigDealViewModel, module:AppModule, form:Inputs, edit:(String)->Unit) {
    val margin=module==AppModule.MARGIN_MARKUP
    val grace=form["fin.graceEnabled"]=="true"
    val groups=previewGroups[module].orEmpty()
    val keys=if(groups.any { it in extraGroups }) vm.moduleFields().keys.filter { k->
        k.substringBefore('.') in groups && (k !in listOf("land.fob","land.target") || k==form.importSource())
    } else if(margin) listOf("margin.cost","margin.price",TARGET_MARGIN,TARGET_MARKUP) else
        listOf("fin.principal","fin.tenure","fin.downPayment","fin.graceTenure")+
        (if(grace)listOf("fin.graceRate","fin.customGraceMonthly","fin.postGraceRate") else listOf("fin.rate"))+"fin.customMonthly"
    Column {
        Text(tr("Preview changes","Проверить изменения"),fontWeight=FontWeight.Bold)
        keys.forEach { k ->
            if(k=="fn.leads")Text(tr("Sales funnel","Воронка продаж"),fontWeight=FontWeight.Bold,
                modifier=Modifier.padding(top=10.dp))
            if(k=="pnl.fixed")Text(tr("Break-even","Безубыточность"),fontWeight=FontWeight.Bold,
                modifier=Modifier.padding(top=10.dp))
            val title=when(k) {
                TARGET_MARGIN -> tr("Target margin, %","Желаемая маржа, %")
                TARGET_MARKUP -> tr("Target markup, %","Желаемая наценка, %")
                else -> vm.fieldTitle(k)
            }
            val value=when {
                k=="fin.graceTenure" && !grace -> tr("Off","Выкл.")
                k=="fin.postGraceRate" && form[k].isNullOrBlank() -> form["fin.rate"].orEmpty()
                k.startsWith("fin.custom") && form[k].isNullOrBlank() -> tr("Scheduled","По графику")
                else -> form[k].orEmpty()
            }
            Row(Modifier.fillMaxWidth().testTag("quick_$k").clickable { edit(k) }.heightIn(min=48.dp),
                verticalAlignment=Alignment.CenterVertically) {
                Text(title,Modifier.weight(1f),fontSize=14.sp)
                Text(value.ifBlank{"—"}+"  ›",Modifier.widthIn(max=140.dp),fontWeight=FontWeight.Bold,
                    color=MaterialTheme.colorScheme.primary,fontSize=14.sp)
            }
            HorizontalDivider()
        }
    }
}

@Composable
internal fun SavedFigures(deal:SavedDeal):Figures? {
    val result=remember(deal) { mutableStateOf<Figures?>(null) }
    LaunchedEffect(deal) {
        result.value=withContext(Dispatchers.Default) {
            val f=deal.previewInputs()
            f.priceFigures() + f.extraFigures(extraGroups) + if(deal.hasFinancingSnapshot) f.loanFigures() else emptyMap()
        }
    }
    return result.value
}

@Composable
internal fun ComparePanel(saved:List<SavedDeal>, first:SavedDeal, current:Inputs?, currency:String, name:String) {
    val others=saved.filter { it.id!=first.id }
    var selected by remember(first.id) { mutableStateOf(others.firstOrNull { it.currencyCode==currency }?.id) }
    val second=others.find { it.id==selected } ?: others.firstOrNull()
    if(second==null) {
        Text(tr("Save a second deal to compare.","Для сравнения сохраните вторую сделку."))
        return
    }
    var expanded by remember { mutableStateOf(false) }
    var reverse by remember { mutableStateOf(false) }
    var only by remember { mutableStateOf(true) }
    Box {
        OutlinedButton(onClick={expanded=true}){ Text(second.title+" · "+second.currencyCode+"  ▾") }
        DropdownMenu(expanded,{expanded=false}) {
            others.forEach { d->DropdownMenuItem(text={Text(d.title+" · "+d.clientName+" · "+d.currencyCode)},
                onClick={selected=d.id;expanded=false}) }
        }
    }
    Row(verticalAlignment=Alignment.CenterVertically) {
        Checkbox(only,{only=it})
        Text(tr("Differences only","Только различия"),Modifier.weight(1f),fontSize=13.sp)
        TextButton(onClick={reverse=!reverse}){ Text("⇄",fontSize=21.sp) }
    }
    val a=if(current==null) SavedFigures(first) else ReviewedFigures(current,true,true)
    val b=SavedFigures(second)
    val same=currency==second.currencyCode
    if(!same)Text(tr("Different currencies. No conversion or deltas.","Валюты различаются. Без пересчёта и разницы сумм."))
    if(a==null || b==null) LinearProgressIndicator() else {
        val x=name+" · "+currency
        val y=second.title+" · "+second.currencyCode
        if(reverse)ImpactTable(b,a,y,x,only && same,same) else ImpactTable(a,b,x,y,only && same,same)
        Text(tr("A dash means unavailable.","Прочерк означает отсутствие данных."),fontSize=12.sp)
        if(current!=null)Text(tr("Includes current edits.","Учтены текущие правки."),fontSize=12.sp)
    }
}

@Composable
private fun ReviewedFigures(form:Inputs,margin:Boolean,loan:Boolean,groups:Set<String> = extraGroups):Figures? {
    val state=remember(form,margin,loan,groups){ mutableStateOf<Figures?>(null) }
    LaunchedEffect(form,margin,loan,groups) {
        state.value=withContext(Dispatchers.Default) {
            val price=if(margin)form.priceFigures() else emptyMap()
            price + form.extraFigures(groups) + if(loan)form.loanFigures() else emptyMap()
        }
    }
    return state.value
}

@Composable
internal fun FinancialChanges(keys:List<String>,old:Inputs,now:Inputs) {
    val margin=keys.any { it.startsWith("margin.") }
    val loan=keys.any { it.startsWith("fin.") }
    val groups=keys.map { it.substringBefore('.') }.intersect(extraGroups)
    if(!margin && !loan && groups.isEmpty())return
    val a=ReviewedFigures(old,margin,loan,groups)
    val b=ReviewedFigures(now,margin,loan,groups)
    val x=old["session.selectedCurrency"].orEmpty()
    val y=now["session.selectedCurrency"].orEmpty()
    if(a!=null && b!=null){
        ImpactTable(a,b,tr("Saved","Сохранено")+" "+x,tr("After","Будет")+" "+y,x==y,x==y)
        groups.forEach { ScenarioNote(it,now,b) }
    } else LinearProgressIndicator()
}

@Composable
internal fun PaymentDetails(vm:BigDealViewModel, start:Int, close:()->Unit) {
    val loan by vm.amortization.collectAsState()
    if(loan.schedule.isEmpty())return
    AlertDialog(onDismissRequest=close,title={Text(tr("Payments","Платежи")+" · "+vm.selectedCurrency.value)},
        text={
            LazyColumn(state=rememberLazyListState(start.coerceIn(0,loan.schedule.lastIndex)),
                modifier=Modifier.heightIn(max=395.dp)) {
                items(loan.schedule) { r ->
                    Text(tr("Payment ","Платёж ")+r.period+" · "+dec(r.payment),fontWeight=FontWeight.Bold)
                    Text((if(r.isGracePeriod)tr("Grace · ","Грейс · ") else "")+dec(r.rateAppliedPct)+" %")
                    Text(tr("Principal ","Тело ")+dec(r.principal)+tr(" · Interest "," · Проценты ")+dec(r.interest),fontSize=13.sp)
                    Text(tr("Balance ","Остаток ")+dec(r.remainingBalance),fontSize=13.sp)
                    HorizontalDivider(Modifier.padding(vertical=8.dp))
                }
            }
        },confirmButton={TextButton(onClick=close){Text(tr("Close","Закрыть"))}})
}
