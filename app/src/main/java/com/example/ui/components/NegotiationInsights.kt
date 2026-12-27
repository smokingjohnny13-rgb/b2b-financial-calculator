package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.domain.calculator.*
import com.example.ui.i18n.tr
import java.math.BigDecimal
import java.math.RoundingMode
import java.text.NumberFormat
import java.time.LocalDate
import java.time.ZoneId
import java.util.Currency

private fun BigDecimal.amount(ccy: String, belowPrecision: Boolean = false): String {
    val digits = runCatching { Currency.getInstance(ccy).defaultFractionDigits }.getOrDefault(2)
        .takeIf { it >= 0 } ?: 2
    val fmt = NumberFormat.getNumberInstance().apply {
        maximumFractionDigits = digits
        minimumFractionDigits = digits
        roundingMode = RoundingMode.HALF_UP
    }
    val tiny = belowPrecision || signum() != 0 && setScale(digits, RoundingMode.HALF_UP).signum() == 0
    return (if (tiny) (if (signum() > 0) "< " else "> −") + fmt.format(BigDecimal.ONE.movePointLeft(digits))
        else fmt.format(this)) + " " + ccy
}

internal fun BigDecimal.cash(ccy: String, count: Int = 1): String {
    val digits = runCatching { Currency.getInstance(ccy).defaultFractionDigits }.getOrDefault(2)
        .takeIf { it >= 0 } ?: 2
    val rounded = divide(365.toBigDecimal() * count.toBigDecimal(), digits, RoundingMode.HALF_UP)
    // Even when the total is representable, its average may be below half a minor unit.
    // Preserve only the sign in that case, never substitute the undivided total.
    return if (rounded.signum() == 0 && signum() != 0) amount(ccy, belowPrecision = true)
        else rounded.amount(ccy)
}

@Composable
internal fun ReturnInfo(detail: RoundDetails, ccy: String) {
    Text(tr("Commitment", "Обязательство") + " · " + detail.outcome.title())
    if (detail.promised != null || detail.actual != null) {
        Text(tr("Promised → received", "Обещано → получено") + " · " +
            (detail.promised?.amount(ccy) ?: "—") + " → " + (detail.actual?.amount(ccy) ?: "—"))
    }
}

@Composable
private fun Trend(values: List<BigDecimal>) {
    if (values.isEmpty()) return
    val color = MaterialTheme.colorScheme.primary
    val axis = MaterialTheme.colorScheme.outlineVariant
    val max = values.maxOrNull()!!.max(BigDecimal.ZERO)
    val min = values.minOrNull()!!.min(BigDecimal.ZERO)
    val range = (max - min).takeIf { it.signum() != 0 } ?: BigDecimal.ONE
    Canvas(Modifier.fillMaxWidth().height(78.dp).padding(5.dp)) {
        fun point(i: Int, v: BigDecimal) = Offset(
            size.width * i / values.lastIndex.coerceAtLeast(1),
            size.height * (max - v).divide(range, 8, RoundingMode.HALF_UP).toFloat()
        )
        val zero = point(0, BigDecimal.ZERO)
        drawLine(axis, zero, Offset(size.width, zero.y), 1.dp.toPx())
        values.forEachIndexed { i, v ->
            val to = point(i, v)
            if (i > 0) drawLine(color, point(i - 1, values[i - 1]), to, 2.dp.toPx())
            drawCircle(color, 3.dp.toPx(), to)
        }
    }
}

@Composable
internal fun ProfitTrend(book: NegotiationBook) {
    val events = remember(book) { book.impacts() }
    MemoryBlock(tr("Agreed profit by decision", "Прибыль по ходу переговоров")) {
        Trend(listOf(book.opening.scaledProfit) + events.map { it.agreed.scaledProfit })
        Text(tr("Start", "Старт") + " · " + book.opening.scaledProfit.cash(book.currency))
        events.forEach { e ->
            Text("#" + e.event + "  " + e.agreed.scaledProfit.cash(book.currency) + "   " +
                tr("Cost", "Уступка") + " " + e.terms365.cash(book.currency),
                style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun Summary(rows: List<RoundImpact>, ccy: String) {
    val s = remember(rows) { ConcessionStats(rows) }
    val grantedPct = ratioPct(s.granted.toBigDecimal(), s.decided.toBigDecimal())
    Text(tr("Buyer requests", "Запросы клиента") + " · " + s.requested.size +
        "   " + tr("Pending", "Без решения") + " · " + s.pending)
    if (s.decided > 0) Text(tr("Granted / decided", "Одобрено / рассмотрено") + " · " + s.granted + "/" + s.decided +
        (grantedPct?.let { "  (" + it.display() + "%)" } ?: ""))
    if (s.requestedDeals > 0) Text(tr("Deals granted / requested", "Сделок с одобрением / запросом") + " · " +
        s.grantedDeals + "/" + s.requestedDeals)
    if (s.requested.any { it.book.closed }) Text(tr("Final-round requests in closed deals", "Запросов в последнем раунде завершённых сделок") +
        " · " + s.requested.count { it.finalRound } + "/" + s.requested.count { it.book.closed })
    Text(tr("All accepted rounds", "Все принятые раунды") + " · " + s.accepted.size +
        "   " + tr("Deals", "Сделок") + " · " + s.acceptedDeals)
    if (s.accepted.isEmpty()) return
    Text(tr("Net cost of terms", "Стоимость уступок с учётом отмен") + " · " + s.total365.cash(ccy),
        fontWeight = FontWeight.Bold)
    Text(tr("Average per acceptance", "В среднем за принятый раунд") + " · " + s.total365.cash(ccy, s.accepted.size))
    Text(tr("Volume effect", "Эффект объёма") + " · " + s.volume365.cash(ccy))
    Text(tr("Cost and rate effect", "Себестоимость и ставка") + " · " + s.inputs365.cash(ccy))
    Text(tr("Profit change", "Изменение прибыли") + " · " + (s.inputs365 + s.volume365 - s.total365).cash(ccy))
    Text(tr("No recorded return", "Без встречного обязательства") + " · " + s.missing)
    val promised = s.accepted.filter { it.details.outcome !in listOf(Delivery.UNKNOWN, Delivery.NONE) }
    if (promised.isNotEmpty()) Text(tr("Delivered / partial / missed / pending", "Выполнено / частично / не выполнено / ждём") +
        " · " + listOf(Delivery.MET, Delivery.PARTIAL, Delivery.MISSED, Delivery.PROMISED)
            .joinToString(" / ") { state -> promised.count { it.details.outcome == state }.toString() })
    if (s.actual365 != null) {
        Text(tr("Additional return", "Дополнительная выгода") + " · " + s.actual365.cash(ccy))
        Text(tr("Cost less additional return", "Цена за вычетом доп. выгоды") + " · " + s.balance365!!.cash(ccy))
        s.recoveryPct?.let { Text(tr("Recovered by extra benefits", "Компенсировано доп. выгодой") + " · " + it.display() + "%") }
    } else {
        Text(tr("Recovery unknown. Confirmed amounts", "Компенсация неизвестна. Суммы подтверждены") +
            " · " + s.valued + "/" + s.accepted.size)
    }
}

@Composable
private fun SourceRow(e: RoundImpact, open: (String, Int) -> Unit) {
    val ccy = e.book.currency
    HorizontalDivider()
    Text(e.book.client + " · " + e.book.title + " · #" + e.source +
        (if (e.source != e.event) " → #" + e.event else ""), fontWeight = FontWeight.Bold)
    Text(e.details.type.title() + " · " + e.details.origin.title() + " · " + e.row.status.label())
    if (e.details.request.isNotBlank()) Text(e.details.request)
    if (e.finalRound) Text(tr("Final round", "Последний раунд"), color = MaterialTheme.colorScheme.primary)
    if (e.accepted) {
        Text(tr("Terms cost", "Цена условий") + " · " + e.terms365.cash(ccy))
        ReturnInfo(e.details, ccy)
        e.remaining365?.let { Text(tr("After extra return", "За вычетом выгоды") + " · " + it.cash(ccy)) }
    }
    TextButton(onClick = { open(e.book.id, e.event) }) { Text(tr("View round", "Открыть раунд")) }
}

@Composable
internal fun AnalyticsView(all: List<NegotiationBook>, open: (String, Int) -> Unit) {
    if (all.isEmpty()) {
        Text(tr("Record your first round in Negotiation Memory.", "Сохраните первый раунд в «Памяти переговоров»."))
        return
    }
    val currencies = all.map { it.currency }.distinct().sorted()
    var choice by rememberSaveable { mutableStateOf(all.first().currency) }
    val ccy = choice.takeIf { it in currencies } ?: currencies.first()
    var mode by rememberSaveable { mutableIntStateOf(0) }
    var yearOnly by rememberSaveable { mutableStateOf(false) }
    val names = listOf(tr("By type", "По типам"), tr("By client", "По клиентам"), tr("What if", "Что если"))
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        names.forEachIndexed { i, title ->
            SegmentedButton(selected = mode == i, onClick = { mode = i },
                shape = SegmentedButtonDefaults.itemShape(i, names.size)) { Text(title, style = MaterialTheme.typography.labelSmall) }
        }
    }
    if (currencies.size > 1) Picker(tr("Currency", "Валюта"), ccy, currencies, { it }) { choice = it }
    else Text(tr("Currency", "Валюта") + " · " + ccy)
    Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
        Checkbox(yearOnly, { yearOnly = it })
        Text(tr("Deals active in the last 12 months, full history", "Активные за 12 месяцев сделки, вся история"))
    }
    val books = remember(ccy, yearOnly, all) {
        val since = LocalDate.now().minusMonths(12).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
        all.filter { it.currency == ccy && (!yearOnly || it.rounds.last().time >= since) }
    }
    val events = remember(books) { books.flatMap { it.impacts() } }
    if (events.isEmpty()) {
        Text(tr("No rounds in this selection.", "В этой выборке нет раундов."))
        return
    }
    if (mode == 2) {
        Simulation(books, ccy, open)
        return
    }
    val clients = events.associate { it.clientKey to it.book.client.trim() }
    val groups = if (mode == 0) events.groupBy { it.details.type.name } else events.groupBy { it.clientKey }
    Text(tr("Only buyer requests enter the approval rate. Costs include all accepted terms at the previous volume. Positive cost means profit given up. Commitments count only at confirmed additional value.",
        "Доля одобрений считается по запросам клиентов. Стоимость включает все принятые условия при прежнем объёме. Плюс означает потерю прибыли. В компенсацию входит только подтверждённая дополнительная выгода."),
        style = MaterialTheme.typography.bodySmall)
    for ((id, group) in groups.entries.sortedByDescending { it.value.size }) {
        key(mode, ccy, yearOnly, id) {
            var expanded by rememberSaveable { mutableStateOf(false) }
            val title = if (mode == 0) ConcessionKind.valueOf(id).title() else clients.getValue(id)
            MemoryBlock(title) {
                val s = remember(group) { ConcessionStats(group) }
                Text(tr("Requests", "Запросов") + " · " + s.requested.size + "   " +
                    tr("Terms cost", "Цена условий") + " · " + s.total365.cash(ccy))
                TextButton(onClick = { expanded = !expanded }) {
                    Text(if (expanded) tr("Collapse", "Свернуть") else tr("Details", "Подробнее"))
                }
                if (expanded) {
                    Summary(group, ccy)
                    val subgroups = if (mode == 0) group.groupBy { it.clientKey } else group.groupBy { it.details.type.name }
                    for ((key, sub) in subgroups) {
                        val label = if (mode == 0) clients.getValue(key) else ConcessionKind.valueOf(key).title()
                        var sources by rememberSaveable(key) { mutableStateOf(false) }
                        OutlinedButton(onClick = { sources = !sources }) {
                            Text(label + " · " + tr("Requests", "Запросов") + " " + sub.count { it.requested } + " · " + sub.sumOf { it.terms365 }.cash(ccy))
                        }
                        if (sources) {
                            if (subgroups.size > 1) Summary(sub, ccy)
                            sub.forEach { SourceRow(it, open) }
                        }
                    }
                }
            }
        }
    }
    MemoryBlock(tr("All selected deals", "Итоги выборки")) {
        Summary(events, ccy)
        val byNumber = events.groupBy { it.number }.toSortedMap()
        Text(tr("Net cost by request / offer number", "Цена уступок по номеру запроса или предложения"),
            fontWeight = FontWeight.Bold)
        Trend(byNumber.values.map { list -> list.sumOf { it.terms365 } })
        byNumber.forEach { (number, list) ->
            Text("#$number · " + list.sumOf { it.terms365 }.cash(ccy) + " · " +
                tr("Accepted", "Принято") + " " + list.count { it.accepted } + "/" + list.size)
        }
        val worst = ConcessionStats(events).worst.take(3)
        if (worst.isNotEmpty()) {
            Text(tr("Highest costs after confirmed returns", "Самые дорогие раунды с известной компенсацией"),
                fontWeight = FontWeight.Bold)
            worst.forEach { SourceRow(it, open) }
        }
    }
}

@Composable
private fun Simulation(books: List<NegotiationBook>, ccy: String, open: (String, Int) -> Unit) {
    var option by rememberSaveable { mutableIntStateOf(0) }
    val titles = listOf(tr("Shorten added payment time", "Сократить доп. отсрочку"),
        tr("Cap the total discount", "Ограничить скидку"),
        tr("Minimum order for free delivery", "Порог бесплатной доставки"))
    Picker(tr("Strategy", "Стратегия"), option, titles.indices.toList(), { titles[it] }) { option = it }
    var raw by rememberSaveable(option) { mutableStateOf(listOf("10", "3", "1000")[option]) }
    val label = listOf(tr("Fewer days", "На сколько дней"), tr("Discount cap, %", "Максимум, %"),
        tr("Minimum units", "Минимум, шт."))[option]
    FinancialInputField(label = label, value = raw, testTag = "strategy_input",
        onValueChange = { if (it.length <= 24) raw = it })
    Text(when (option) {
        0 -> tr("Only extra days above the opening terms. Simple interest on net sales, actual days / 365.",
            "Только дополнительные дни сверх исходного срока. Простые проценты от чистой выручки, факт/365.")
        1 -> tr("Applies to the entire final discount. Rebates on the discounted price are recalculated.",
            "Ограничение на всю итоговую скидку. Бонус от цены после скидки пересчитывается.")
        else -> tr("Below the minimum, the buyer covers additional freight above the opening cost per unit.",
            "Ниже порога покупатель возмещает дополнительные расходы на доставку сверх исходных затрат на единицу.")
    })
    val rule = runCatching {
        val n = requireNotNull(raw.moneyInput())
        when (option) {
            0 -> HistoryRule.Shorten(n.intValueExact())
            1 -> HistoryRule.DiscountCap(n)
            else -> HistoryRule.FreightThreshold(n.intValueExact())
        }
    }.getOrNull()
    if (rule == null) {
        Text(tr("Check the value. Use whole units and days, and 0–100% for discounts.",
            "Проверьте значение. Дни и штуки целые, скидка от 0 до 100%."))
        return
    }
    val results = remember(rule, books) { rule.simulate(books) }
    if (results.isEmpty()) {
        Text(tr("No accepted rounds.", "Принятых раундов нет."))
        return
    }
    val changes = results.filter { it.alternative != it.book.current }
    MemoryBlock(tr("Potential profit change", "Возможное изменение прибыли")) {
        Text(results.sumOf { it.delta365 }.cash(ccy), style = MaterialTheme.typography.headlineSmall)
        Text(tr("Changed deals", "Затронуто сделок") + " · " + changes.size + "/" + results.size)
        Text(tr("Agreed → scenario", "Согласовано → сценарий") + "\n" +
            results.sumOf { it.book.current.scaledProfit }.cash(ccy) + " → " +
            results.sumOf { it.alternative.scaledProfit }.cash(ccy))
        Text(tr("One latest accepted offer per negotiation. Same volume and other terms. Buyer acceptance is not predicted. History stays unchanged.",
            "По одному последнему принятому варианту на переговоры. Объём и прочие условия неизменны. Согласие покупателя не прогнозируется. История не меняется."))
        for (result in changes.sortedByDescending { it.delta365 }) {
            TextButton(onClick = { open(result.book.id, result.book.rounds.indexOfLast { it.status == RoundState.ACCEPTED }) }) {
                Text(result.book.client + " · " + result.book.title + " · " + result.delta365.cash(ccy))
            }
        }
    }
}
