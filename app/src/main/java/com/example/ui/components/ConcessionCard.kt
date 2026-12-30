package com.example.ui.components

import android.app.DatePickerDialog
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.domain.calculator.*
import com.example.ui.i18n.tr
import com.example.ui.viewmodel.BigDealViewModel
import com.example.ui.viewmodel.NegotiationInputs
import com.example.ui.viewmodel.ScenarioField
import com.example.ui.viewmodel.ScenarioField.*
import java.math.BigDecimal
import java.math.RoundingMode
import java.text.NumberFormat
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

private typealias Fields = Map<ScenarioField, String>
private fun Fields.number(field: ScenarioField) = this[field]
    ?.takeIf { it.length <= 24 && it.all { c -> c.isDigit() || c in ".,-" } }
    ?.replace(',', '.')?.toBigDecimalOrNull()
private fun Fields.percent(field: ScenarioField) = number(field)?.takeIf { it.validPercent() }

private fun BigDecimal.pretty(digits: Int = 2): String =
    NumberFormat.getNumberInstance(Locale.getDefault()).apply {
        maximumFractionDigits = digits
        minimumFractionDigits = digits
        roundingMode = RoundingMode.HALF_UP
    }.format(this)

@Composable
private fun Panel(title: String, body: @Composable ColumnScope.() -> Unit) {
    OutlinedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            body()
        }
    }
}

@Composable
private fun Hint(text: String) {
    Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun NegotiationInputs.field(key: ScenarioField, label: String, suffix: String? = null) {
    val data by values.collectAsState()
    FinancialInputField(label = label, value = data[key].orEmpty(), suffix = suffix,
        testTag = "scenario_" + key.name.lowercase(),
        onValueChange = { if (it.length <= 24) put(key to it) })
}

@Composable
private fun Amount(label: String, amount: BigDecimal, currency: String) {
    Column {
        Hint(label)
        val amountText = if (amount.signum() != 0 && amount.abs() < BigDecimal("0.005")) {
            (if (amount.signum() < 0) "−" else "") + "< " + BigDecimal("0.01").pretty()
        } else amount.pretty()
        Text(amountText + " " + currency, style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun ThresholdInfo(result: BreakEven) {
    val description = when (result) {
        is BreakEven.Crossing -> {
            val (num, den) = result.fraction()
            val pct = result.required.movePointRight(2).divide(result.spread, 4, RoundingMode.HALF_UP)
            val value = if (num.bitLength() < 24 && den.bitLength() < 24) "$num/$den" else ""
            val sign = if (result.compareProbability(pct) == 0) "" else "≈ "
            val summary = listOf(value, sign + pct.stripTrailingZeros().toPlainString() + "%")
                .filter { it.isNotBlank() }.joinToString("  ·  ")
            Text(summary, style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary)
            tr("At the threshold you break even against the original order. Above it you gain. This is not a forecast.",
                "На пороге ожидаемая прибыль равна исходной. Выше порога уступка выгодна. Это не прогноз надёжности клиента.")
        }
        BreakEven.FullOnly -> tr("Only 100% fulfillment matches the original profit. No upside.",
            "Только при 100% исполнения прибыль останется прежней. Выигрыша нет.")
        is BreakEven.NoGain -> if (result.tiedAtZero)
            tr("Only the original volume breaks even. More units increase the loss.",
                "Только прежний объём сохраняет прибыль. Рост объёма увеличит убыток.")
        else tr("Even full fulfillment cannot recover the discount.",
            "Даже полное исполнение не окупит скидку.")
        is BreakEven.Constant -> when {
            result.comparison == 0 -> tr("Same profit at any probability.", "Прибыль та же при любой вероятности.")
            result.comparison < 0 -> tr("Both outcomes earn less than the original order.", "Оба исхода хуже исходной сделки.")
            else -> tr("Both outcomes earn more.", "Оба исхода выгоднее.")
        }
    }
    Hint(description)
}

@Composable
fun ConcessionCard(viewModel: BigDealViewModel) {
    val form = viewModel.session.negotiation
    val data by form.values.collectAsState()
    val currency by viewModel.selectedCurrency.collectAsState()
    val price = data.number(PRICE)
    val cost = data.number(COST)
    val units = data[BASE]?.toIntOrNull()
    val promise = data[PROMISE]?.toIntOrNull()
    val discount = data.percent(DISCOUNT)
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Panel(tr("Discount on every unit", "Скидка на весь заказ")) {
            Hint(tr("Use the original price before financing. If the promise falls through, the buyer still takes the usual order.",
                "Введите цену до финансирования. Если клиент не выполнит обещание, он всё равно купит обычный объём со скидкой."))
            val reviewMove = com.example.ui.screens.LocalMoveReview.current
            TextButton(onClick = {
                if (reviewMove != null) reviewMove(com.example.ui.screens.AppModule.PROMO_BREAKEVEN, com.example.ui.screens.AppModule.CONCESSION)
                else form.put(PRICE to viewModel.promoBasePrice.value, COST to viewModel.promoUnitCost.value,
                    BASE to viewModel.promoBaseVolume.value, DISCOUNT to viewModel.promoDiscountPct.value)
            }) { Text(tr("Copy inputs from Promo Lift", "Взять условия из «Промо-лифта»")) }
            form.field(PRICE, tr("Original unit price", "Исходная цена за штуку"), currency)
            form.field(COST, tr("Unit cost", "Себестоимость единицы"), currency)
            form.field(DISCOUNT, tr("Discount", "Скидка"), "%")
            form.field(BASE, tr("Usual units", "Обычный объём, шт."))
            form.field(PROMISE, tr("Promised total units", "Обещанный объём, всего шт."))
        }
        if (price == null || price.signum() <= 0 || cost == null || cost.signum() < 0 ||
            discount == null || units == null || units <= 0 || promise == null || promise < units) {
            Hint(tr("Enter a positive price, cost, discount (0–100%) and whole quantities. Promised volume must be at least the usual order.",
                "Укажите цену выше нуля, себестоимость, скидку 0–100% и целые объёмы. Обещанный объём должен быть не меньше обычного."))
            return@Column
        }
        val offer = VolumeOffer(price, cost, units, promise, discount)
        ManualEstimate(form, data, offer, currency)
        HistoryEstimate(viewModel, offer, currency)
    }
}

@Composable
private fun ManualEstimate(form: NegotiationInputs, data: Fields, offer: VolumeOffer, currency: String) {
    val partial = data[PARTIAL].toBoolean()
    val middle = data[PARTIAL_UNITS]?.toIntOrNull()?.takeIf { it > offer.baseUnits && it < offer.promisedUnits }
    Panel(tr("Gross profit by outcome", "Валовая прибыль по сценариям")) {
        Amount(tr("No concession", "Без уступки"), offer.baseline, currency)
        Amount(tr("Same order with discount", "Прежний объём со скидкой"), offer.missed, currency)
        Amount(tr("Full order", "Полное исполнение"), offer.fulfilled, currency)
        Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            Checkbox(checked = partial, onCheckedChange = { form.put(PARTIAL to it.toString()) })
            Text(tr("Include partial fulfillment", "Учесть частичное исполнение"))
        }
        if (partial) {
            form.field(PARTIAL_UNITS, tr("Intermediate units", "Промежуточный объём, шт."))
            if (middle != null) Amount(tr("Partial order", "Частичное исполнение"), offer.profit(middle), currency)
            else Hint(tr("Use a whole quantity strictly between the two volumes.",
                "Укажите целое число строго между обычным и обещанным объёмами."))
        }
    }
    Spacer(Modifier.height(2.dp))
    Panel(tr("Break-even probability", "Порог окупаемости уступки")) {
        if (partial) Hint(tr("Three outcomes need separate probabilities. There is no single threshold without an assumption about the middle outcome.",
            "При трёх исходах единый порог зависит от вероятности частичного исполнения. Задайте вероятности ниже."))
        else {
            ThresholdInfo(offer.threshold)
            if (offer.threshold is BreakEven.Crossing || offer.threshold == BreakEven.FullOnly) {
                Amount(tr("Expected profit at the exact threshold", "Ожидаемая прибыль точно на пороге"),
                    offer.baseline, currency)
            }
        }
        form.field(FULL_CHANCE, tr("Chance of full order", "Вероятность полного заказа"), "%")
        if (partial) form.field(PARTIAL_CHANCE, tr("Chance of partial order", "Вероятность частичного заказа"), "%")
        val full = data.percent(FULL_CHANCE)
        val part = if (partial) data.percent(PARTIAL_CHANCE) else BigDecimal.ZERO
        if (full == null || part == null || !(full + part).validPercent() || (partial && middle == null)) {
            Hint(tr("Enter your estimates. Total probability cannot exceed 100%.",
                "Введите свои оценки. Сумма вероятностей не должна превышать 100%."))
        } else {
            val rest = (100.toBigDecimal() - full - part).stripTrailingZeros().toPlainString()
            Hint(tr("Usual volume: $rest%", "Прежний объём — $rest%"))
            val expected = offer.expected(full, if (partial && middle != null) PartialOrder(middle, part) else null)
            Amount(tr("Expected gross profit", "Ожидаемая валовая прибыль"), expected, currency)
            val change = expected - offer.baseline
            if (change.signum() == 0) Hint(tr("Equal to baseline", "Прибыль не изменится"))
            else Amount(if (change.signum() > 0) tr("Gain", "Выигрыш") else tr("Loss", "Потеря"),
                change.abs(), currency)
        }
    }
}

@Composable
private fun HistoryEstimate(viewModel: BigDealViewModel, offer: VolumeOffer, currency: String) {
    val form = viewModel.session.negotiation
    val data by form.values.collectAsState()
    val name by viewModel.clientName.collectAsState()
    val clients by viewModel.clientsList.collectAsState()
    val saved by viewModel.savedDeals.collectAsState()
    val plan by viewModel.planFactPlanVolume.collectAsState()
    val actual by viewModel.planFactActualVolume.collectAsState()
    val days by viewModel.planFactPlanDays.collectAsState()
    val paid by viewModel.planFactActualDays.collectAsState()
    val history = remember(name, currency, clients, saved) {
        ExecutionRecord.forClient(name, currency, clients, saved)
    }
    val current = ExecutionRecord.fromDraft(tr("Current Plan vs Actual", "Текущий план-факт"), plan, actual, days, paid)
    var draftOnly by remember(name, currency) { mutableStateOf(false) }
    var expanded by rememberSaveable { mutableStateOf(false) }
    val records = if (draftOnly) listOfNotNull(current) else history
    Panel(tr("Replay prior orders", "Проверка по фактическим заказам")) {
        Hint(tr("Saved orders match client name and currency. Switch to the current plan separately to avoid counting it twice.",
            "Отбор сохранённых сделок по имени клиента и валюте. Текущий план-факт рассматривается отдельно, чтобы избежать дублей."))
        if (!draftOnly) Text(name.ifBlank { tr("No client selected", "Клиент не выбран") } + " · " + currency)
        Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            Checkbox(checked = draftOnly, onCheckedChange = { draftOnly = it })
            Text(tr("Use current Plan vs Actual only", "Только открытый план-факт"))
        }
        if (records.isEmpty()) {
            Hint(tr("No usable volumes. Check client selection, planned and actual quantities, or use the manual scenarios above.",
                "Нет данных для расчёта. Проверьте выбор клиента, план и факт по объёму или используйте ручные сценарии выше."))
            return@Panel
        }
        Hint(tr("Each of the ${records.size} orders has equal weight. We apply each actual-to-planned ratio to the new promise. This is a scenario, not a reliability score.",
            "Заказов в расчёте — ${records.size}. Умножаем обещанный объём на отношение факта к плану для каждого заказа и усредняем. Это сценарий, а не рейтинг клиента."))
        val rate = data.number(LATE_RATE)?.takeIf { it.signum() >= 0 }
        val replay = offer.replay(records, rate) ?: return@Panel
        Amount(tr("Mean gross profit", "Средняя валовая прибыль"), replay.gross, currency)
        val count = replay.daysCount
        replay.meanLateDays?.let {
            Hint(tr("Mean extra days: ${it.pretty()} ($count/${records.size} orders)",
                "Средняя просрочка — ${it.pretty()} дн. Заказов с датами — $count из ${records.size}."))
        }
        if (count == records.size) {
            form.field(LATE_RATE, tr("Annual cost of capital", "Ставка финансирования в год"), "%")
            Hint(tr("Only days beyond agreed terms, simple interest, ACT/365.",
                "Только дни сверх согласованного срока. Простые проценты, факт/365."))
            replay.delayCost?.let {
                Amount(tr("Average delay cost", "Средняя стоимость просрочки"), it, currency)
                Amount(tr("After late payment costs", "После затрат на просрочку"), replay.gross - it, currency)
            }
        } else Hint(tr("Delay cost needs both payment terms for every order. Unknown terms are not zeros.",
            "Для расчёта стоимости просрочки нужны плановый и фактический сроки каждого заказа. Пропуски не считаем нулями."))
        TextButton(onClick = { expanded = !expanded }) {
            Text(if (expanded) tr("Hide orders", "Скрыть сделки") else tr("View source orders", "Какие сделки учтены"))
        }
        if (expanded) records.forEach { row ->
            val daysText = row.lateDays?.let { " · ${row.plannedDays} → ${row.actualDays} " + tr("days", "дн.") } ?: ""
            Hint("${row.title} · ${row.planned} → ${row.actual} " + tr("units", "шт.") + daysText)
        }
    }
}

@Composable
private fun PickDate(label: String, date: LocalDate, onPick: (LocalDate) -> Unit) {
    val context = LocalContext.current
    OutlinedButton(modifier = Modifier.fillMaxWidth(), onClick = {
        DatePickerDialog(context, { _, y, m, d -> onPick(LocalDate.of(y, m + 1, d)) },
            date.year, date.monthValue - 1, date.dayOfMonth).show()
    }) {
        Text(label + " · " + date.format(DateTimeFormatter.ofPattern("dd.MM.yyyy")))
    }
}

@Composable
fun RebateTimingCard(viewModel: BigDealViewModel) {
    val form = viewModel.session.negotiation
    val data by form.values.collectAsState()
    val currency by viewModel.selectedCurrency.collectAsState()
    val today = remember { LocalDate.now() }
    val start = data[AS_OF]?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: today
    val end = data[PAYOUT]?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: start.plusMonths(6)
    // Preserve implicit dates when resuming an existing estimate on another day.
    LaunchedEffect(data[AMOUNT], data[AS_OF], data[PAYOUT]) {
        if (!data[AMOUNT].isNullOrBlank() && (AS_OF !in data || PAYOUT !in data)) {
            form.put(AS_OF to start.toString(), PAYOUT to end.toString())
        }
    }
    val amount = data.number(AMOUNT)
    val discount = data.percent(CASH_DISCOUNT)
    val bonus = data.percent(REBATE)
    val rate = data.number(CAPITAL_RATE)
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Panel(tr("Discount now or rebate later?", "Скидка сразу или бонус позже?")) {
            Hint(tr("Use the same nominal invoice before discounting for both options. The invoice itself is not discounted here.",
                "Обе суммы считаем от одной номинальной базы до скидок. Приводим к дате сравнения только бонус."))
            val reviewMove = com.example.ui.screens.LocalMoveReview.current
            TextButton(onClick = {
                if (reviewMove != null) reviewMove(com.example.ui.screens.AppModule.PAYMENT_TERMS, com.example.ui.screens.AppModule.REBATE_TIMING)
                else form.put(AMOUNT to viewModel.termsDealAmount.value, CASH_DISCOUNT to viewModel.termsCashDiscount.value,
                    CAPITAL_RATE to viewModel.termsAnnualRate.value)
            }) { Text(tr("Copy amount, discount and rate from Payment Terms",
                "Взять сумму, скидку и ставку из «Отсрочки платежа»")) }
            form.field(AMOUNT, tr("Nominal invoice", "База начисления"), currency)
            form.field(CASH_DISCOUNT, tr("Immediate discount", "Скидка сразу"), "%")
            form.field(REBATE, tr("Deferred rebate", "Ретро-бонус"), "%")
            form.field(CAPITAL_RATE, tr("Annual cost of capital", "Стоимость капитала в год"), "%")
            PickDate(tr("Comparison date", "Дата сравнения"), start) {
                form.put(AS_OF to it.toString(), PAYOUT to end.toString())
            }
            PickDate(tr("Rebate payment", "Выплата бонуса"), end) {
                form.put(AS_OF to start.toString(), PAYOUT to it.toString())
            }
            TextButton(onClick = { form.put(AS_OF to start.toString(), PAYOUT to start.plusMonths(6).toString()) }) {
                Text(tr("Pay in six months", "Выплата через полгода"))
            }
        }
        if (end.isBefore(start)) {
            Text(tr("Payout must not precede the comparison date.", "Выплата не может быть раньше даты сравнения."),
                color = MaterialTheme.colorScheme.error)
        } else if (amount == null || amount.signum() <= 0 || discount == null || bonus == null ||
            rate == null || rate.signum() < 0) {
            Hint(tr("Enter a positive amount, both percentages (0–100%) and a nonnegative annual rate.",
                "Введите положительную сумму, скидку и бонус от 0 до 100% и неотрицательную годовую ставку."))
        } else {
            val r = RebateComparison.calculate(amount, discount, bonus, rate, start, end)
            Panel(tr("Cost to supplier · ${r.days} days", "Затраты поставщика · ${r.days} дн.")) {
                Amount(tr("Immediate discount", "Скидка сразу"), r.immediateDiscount, currency)
                Amount(tr("Rebate at payout", "Бонус к выплате"), r.nominal, currency)
                Amount(tr("Rebate at comparison date", "Приведённая стоимость бонуса"), r.presentValue, currency)
                when {
                    r.advantageSign == 0 -> Text(tr("Same cost", "Стоимость одинакова"))
                    r.advantageSign > 0 -> Amount(tr("Saved with rebate", "Экономия с бонусом"), r.savings, currency)
                    else -> Amount(tr("Saved with discount", "Экономия со скидкой"), r.savings.abs(), currency)
                }
                Hint(tr("Simple interest, ACT/365. PV = rebate ÷ (1 + annual rate × days ÷ 365).",
                    "Простые проценты. Стоимость = бонус ÷ (1 + ставка в долях × дни ÷ 365)."))
            }
        }
    }
}
