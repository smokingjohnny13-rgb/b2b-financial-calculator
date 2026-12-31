package com.example.ui.screens

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.sp
import com.example.ui.i18n.*
import com.example.ui.screens.AppModule.*
import com.example.ui.screens.Metric.*
import com.example.ui.viewmodel.*
import com.example.util.toCleanDouble

internal val previewGroups = mapOf(
    MARGIN_MARKUP to listOf("margin"), LOAN_AMORT to listOf("fin"),
    LANDED_COST to listOf("land"), PNL_BREAKEVEN to listOf("pnl"),
    PROMO_BREAKEVEN to listOf("promo"), SAAS_LTV_FUNNEL to listOf("ltv","fn")
)

internal fun Inputs.figures(group:String):Figures {
    fun number(k:String)=get(k).toCleanDouble()
    fun positive(k:String)=(number(k) ?: 0.0)>0
    fun present(vararg keys:String)=keys.all { number(it)!=null }
    return when(group) {
        "margin" -> priceFigures()
        "fin" -> loanFigures()
        "land" -> if(!present(importSource())) emptyMap() else with(landedPreview()) {
            linkedMapOf(INVENTORY to inventoryCost, LANDED to landedCost, FOB to fobPrice,
                IMPORT_VAT to importVatAmount, DEDUCTION to recoverableVat,
                FREIGHT to freightAmount, DUTY to customsDutyAmount, BROKER to brokerFeesAmount,
                COEFFICIENT to coefficient)
        }
        "pnl" -> with(pnlPreview()) {
            val sales=present("pnl.rev")
            val unit=present("pnl.unitPrice","pnl.unitCost","pnl.fixed") && isBreakEvenAttainable
            linkedMapOf(NET to netProfit.takeIf { sales }, GROSS to grossProfit.takeIf { sales },
                EBITDA_VALUE to ebitda.takeIf { sales }, ROI to roiPct.takeIf { sales && initialInvestment>0 },
                PAYBACK to paybackMonths.takeIf { sales && isPaybackAchievable },
                BE_UNITS to breakEvenRequiredUnits.toDouble().takeIf { unit && it<=MAX_EXACT_UNITS },
                BE_REVENUE to breakEvenRevenue.takeIf { unit && it.isFinite() })
        }
        "promo" -> if(!positive("promo.basePrice") || !positive("promo.baseVol") || !present("promo.unitCost"))
            emptyMap() else with(promoPreview()) {
                linkedMapOf(PROMO_PRICE to promoPrice, PROMO_UNIT to promoUnitMargin,
                    PROMO_PROFIT to simulatedProfit, PROMO_DELTA to simulatedProfitDelta,
                    LIFT to breakEvenVolumeLiftPct.takeIf { isFeasible },
                    REQUIRED to breakEvenRequiredUnits.toDouble().takeIf { isFeasible && it<=MAX_EXACT_UNITS })
            }
        "ltv" -> with(ltvPreview()) {
            val ready=present("ltv.arpu","ltv.gm") && grossMarginPct in 0.0..100.0
            linkedMapOf(LTV to ltv?.takeIf { ready }, ACQUISITION to number("ltv.cac"),
                RATIO to ltvCacRatio?.takeIf { ready }, LIFETIME to avgCustomerLifetimeMonths,
                RECOVERY to monthsToRecoverCac.takeIf { ready && arpu>0 && grossMarginPct>0 && present("ltv.cac") && it.isFinite() })
        }
        "fn" -> with(funnelPreview()) {
            val steps=listOf("fn.leads","fn.mqls","fn.sqls","fn.opps","fn.won")
            val conversions=listOf(MQL,SQL,OPP,WON)
            linkedMapOf(PIPELINE to totalPipelineValue.takeIf { present("fn.won","fn.avgDeal") },
                CONVERSION to overallConversionPct.takeIf { positive("fn.leads") && present("fn.won") }) +
                conversions.mapIndexed { i,m->m to stages[i+1].conversionRateFromPrev.takeIf {
                    positive(steps[i]) && present(steps[i+1]) } }
        }
        else -> emptyMap()
    }
}

private const val MAX_EXACT_UNITS = 9007199254740991.0

internal fun Inputs.extraFigures(groups:Set<String>):Figures = buildMap {
    for(group in groups) if(group in extraGroups)putAll(figures(group))
}

@Composable
internal fun ScenarioNote(group:String,fields:Inputs,after:Figures) {
    fun number(key:String)=fields[key].toCleanDouble()
    val note=when(group) {
        "land" -> when {
            after[INVENTORY]==null -> if(fields.importSource()=="land.target")
                tr("Enter target landed cost.","Укажите целевую стоимость ввоза.") else tr("Enter FOB price.","Укажите цену FOB.")
            after[INVENTORY]!!<0 -> tr("Review the coefficient and recoverable VAT.","Проверьте коэффициент и сумму НДС к вычету.")
            else -> null
        }
        "promo" -> when {
            after[PROMO_PRICE]==null -> tr("Enter regular price, cost and base volume.","Укажите цену, себестоимость и базовый объём.")
            after[REQUIRED]!=null -> null
            (after[PROMO_UNIT] ?: 0.0)<=0 && !fields.promoPreview().isFeasible && !fields.promoPreview().volumeOutOfRange ->
                tr("No volume increase can recover the base profit.","Рост объёма не позволит сохранить базовую прибыль.")
            else -> tr("Required volume exceeds the display range.","Требуемый объём вне диапазона отображения.")
        }
        "pnl" -> when {
            (number("pnl.fixed") ?: 0.0)>0 && number("pnl.unitPrice")!=null &&
                number("pnl.unitCost")!=null && after[BE_UNITS]==null -> if(fields.pnlPreview().isBreakEvenAttainable)
                    tr("Required volume exceeds the display range.","Требуемый объём вне диапазона отображения.")
                else tr("Unit price does not cover variable cost. No break-even point.","Цена не превышает переменные затраты. Точка безубыточности недостижима.")
            after[NET]==null -> tr("Enter revenue to see profit.","Укажите выручку для расчёта прибыли.")
            (number("pnl.inv") ?: 0.0)>0 && (number("pnl.dur") ?: 0.0)>0 && after[PAYBACK]==null ->
                tr("Investment is not recovered within the term.","За указанный срок инвестиции не окупаются.")
            else -> null
        }
        "ltv" -> when {
            number("ltv.churn")==0.0 -> tr("Zero churn gives no finite LTV.","При нулевом оттоке конечная оценка LTV недоступна.")
            after[LTV]==null -> tr("Check ARPU, margin and churn.","Для LTV проверьте ARPU, маржу и отток.")
            after[RATIO]==null -> tr("LTV/CAC needs a positive CAC.","Для LTV/CAC нужен CAC больше нуля.")
            else -> null
        }
        else -> null
    }
    if(note!=null)Text(note,fontSize=13.sp,lineHeight=17.sp)
}

@Composable
internal fun GroupHelp(group:String) {
    val (en,ru)=when(group) {
        "land" -> "Changing freight, duty, VAT or fees recalculates the coefficient. Recoverable VAT reduces inventory cost." to
            "При изменении доставки, пошлины, НДС или сборов коэффициент пересчитывается. НДС к вычету уменьшает складскую себестоимость."
        "pnl" -> "The model estimates tax at 20% of positive EBITDA. Unit inputs affect the break-even point." to
            "Модель условно вычитает 20 % из положительной EBITDA. Это допущение для расчёта. Цена и затраты на единицу влияют на точку безубыточности."
        "promo" -> "Required lift preserves base gross profit. The forecast uses the entered volume change." to
            "Порог показывает рост продаж для сохранения базовой валовой прибыли. Прогноз учитывает заданное изменение объёма."
        "ltv" -> "LTV uses monthly ARPU, gross margin and monthly churn. CAC is the cost of acquiring a customer." to
            "LTV рассчитывается по месячному ARPU, валовой марже и месячному оттоку. CAC — стоимость привлечения клиента."
        "fn" -> "Conversion is relative to the preceding stage. Sales equal wins times average deal value." to
            "Конверсия этапа считается от предыдущего этапа. Сумма продаж равна числу выигранных сделок, умноженному на средний чек."
        "fin" -> "Enter the full periodic payment. Clear it to use the schedule." to
            "Укажите весь платёж за период. Очистите его, чтобы вернуться к графику."
        else -> "Margin uses price as the denominator, markup uses cost." to
            "Прибыль на единицу равна цене минус себестоимость. Маржа считается от цены продажи, наценка от себестоимости."
    }
    if(LocalAppLanguage.current!=AppLanguage.RU)Text(en,fontSize=13.sp)
    Text(ru,fontSize=13.sp)
}
