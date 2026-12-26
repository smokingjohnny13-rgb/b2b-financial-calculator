package com.example.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.repository.BookStore
import com.example.domain.calculator.*
import com.example.ui.i18n.tr
import com.example.ui.viewmodel.BigDealViewModel
import com.example.util.OfflineMode
import java.math.BigDecimal
import java.math.RoundingMode
import java.text.DateFormat
import java.text.NumberFormat
import java.util.Date
import kotlinx.coroutines.*

private fun BigDecimal.display(): String = NumberFormat.getNumberInstance().apply {
    minimumFractionDigits = 2
    maximumFractionDigits = 2
    roundingMode = RoundingMode.HALF_UP
}.format(this)

@Composable
private fun RoundState.label() = when (this) {
    RoundState.OPENING -> tr("Opening", "Старт")
    RoundState.PROPOSED -> tr("Proposed", "Предложено")
    RoundState.ACCEPTED -> tr("Accepted", "Принято")
    RoundState.REJECTED -> tr("Rejected", "Отклонено")
}

@Composable
private fun MemoryBlock(title: String, body: @Composable ColumnScope.() -> Unit) {
    OutlinedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            body()
        }
    }
}

@Composable
private fun QuoteResult(q: Quote, currency: String, floor: BigDecimal, opening: Quote?, current: Quote?) {
    Text(tr("Profit after financing", "Прибыль после финансирования"), style = MaterialTheme.typography.labelLarge)
    Text(q.profit.display() + " " + currency, style = MaterialTheme.typography.headlineSmall)
    val pct = q.margin?.let { it.display() + "%" } ?: "—"
    Text(tr("Margin $pct · minimum $floor%", "Маржа $pct · минимум $floor%"))
    if (q.below(floor)) Text(if (q.margin == null) tr("No net sales. Margin undefined.",
        "Выручка равна нулю. Маржа не определена.") else tr("Below minimum margin", "Маржа ниже минимума"),
        color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.Bold)
    Text(tr("Financing cost", "Стоимость отсрочки") + " · " + (q.gross - q.profit).display() + " " + currency)
    if (opening != null) {
        val delta = q.difference(opening)
        Text(tr("Change since opening", "Изменение от старта") + " · " + delta.display() + " " + currency)
        q.sacrificePct(opening)?.let {
            if (it.signum() > 0) Text(tr("Original profit given up", "Уступили от исходной прибыли") + " · " + it.display() + "%")
        }
    }
    if (current != null) {
        val sameUnits = q.copy(units = current.units)
        Text(tr("Change vs agreed terms", "Изменение к принятым условиям") + " · " + q.difference(current).display() + " " + currency,
            fontWeight = FontWeight.Bold)
        Text(tr("Terms at previous volume", "Условия при прежнем объёме") + " · " + sameUnits.difference(current).display() +
            " " + currency + "\n" + tr("Volume effect", "Эффект объёма") + " · " + q.difference(sameUnits).display() + " " + currency)
    }
}

@Composable
fun NegotiationMemoryCard(vm: BigDealViewModel) {
    val user by vm.currentUser.collectAsState()
    val owner = if (OfflineMode.strict) OfflineMode.offlineOwner else user?.uid.orEmpty()
    val context = LocalContext.current
    key(owner) {
        val store = remember { BookStore(context, owner) }
        var books by remember { mutableStateOf<List<NegotiationBook>?>(null) }
        var selected by rememberSaveable(owner) { mutableStateOf("") }
        var error by remember { mutableStateOf(false) }
        var busy by remember { mutableStateOf(false) }
        val scope = rememberCoroutineScope()
        fun update(book: NegotiationBook? = null, remove: Boolean = false) {
            if (busy) return
            busy = true
            error = false
            scope.launch {
                try {
                    books = withContext(Dispatchers.IO) {
                        if (book != null) check(if (remove) store.delete(book) else store.save(book))
                        store.books()
                    }
                    if (book != null) selected = if (remove) "" else book.id
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    error = true
                } finally { busy = false }
            }
        }
        LaunchedEffect(store) { update() }
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(tr("Saved on this device only. Each negotiation has its own opening offer.",
                "Хранится только на этом устройстве. У каждых переговоров своё исходное предложение."),
                style = MaterialTheme.typography.bodyMedium)
            if (error) {
                Text(tr("Storage error. Check saved rounds before continuing.",
                    "Ошибка хранения. Проверьте сохранённые раунды."), color = MaterialTheme.colorScheme.error)
                TextButton(onClick = { update() }) { Text(tr("Reload", "Обновить")) }
                return@Column
            }
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            val all = books ?: return@Column
            val book = all.find { it.id == selected }
            if (book == null && selected != "new") {
                Button(onClick = { selected = "new" }) { Text(tr("Start negotiation", "Начать переговоры")) }
                for (b in all) {
                    OutlinedButton(onClick = { selected = b.id }, modifier = Modifier.fillMaxWidth()) {
                        Text(b.client + " · " + b.title + "\n" + b.current.profit.display() + " " + b.currency +
                            " · " + tr("Rounds", "Раундов") + " " + (b.rounds.size - 1))
                    }
                }
            } else {
                TextButton(enabled = !busy, onClick = { selected = "" }) { Text(tr("← All negotiations", "← Все переговоры")) }
                key(selected, book?.rounds?.size) {
                    MemoryEditor(vm, book, !busy, { update(it) }, { if (book != null) update(book, true) })
                }
            }
        }
    }
}

@Composable
private fun MemoryEditor(vm: BigDealViewModel, book: NegotiationBook?, enabled: Boolean,
                         save: (NegotiationBook) -> Unit, delete: () -> Unit) {
    val currency = book?.currency ?: vm.selectedCurrency.value
    var name by rememberSaveable { mutableStateOf(book?.client ?: vm.clientName.value) }
    var title by rememberSaveable { mutableStateOf(book?.title ?: vm.dealTitle.value) }
    var floorText by rememberSaveable { mutableStateOf(book?.floor?.toPlainString() ?: "0") }
    val floor = floorText.replace(',', '.').takeIf { it.all { c -> c.isDigit() || c == '.' } }
        ?.toBigDecimalOrNull()?.takeIf { it.validPercent() }
    val lastAgreed = book?.rounds?.indexOfLast { it.status == RoundState.ACCEPTED }?.coerceAtLeast(0) ?: 0
    var from by rememberSaveable { mutableIntStateOf(lastAgreed) }
    var fields by rememberSaveable { mutableStateOf(ArrayList(book?.current?.fields() ?: listOf("", "", "", "0", "0", "0", "0", "0"))) }
    var net by rememberSaveable { mutableStateOf(book?.current?.bonusOnNet ?: false) }
    var give by rememberSaveable { mutableStateOf("") }
    var receive by rememberSaveable { mutableStateOf("") }
    var status by rememberSaveable { mutableStateOf(RoundState.PROPOSED) }
    var editing by rememberSaveable { mutableStateOf(book == null) }
    var confirmDelete by remember { mutableStateOf(false) }
    var decision by remember { mutableStateOf<Pair<Int, RoundState>?>(null) }
    fun model(index: Int) {
        val row = book!!.rounds[index]
        fields = ArrayList(row.quote.fields())
        net = row.quote.bonusOnNet
        from = index
        status = RoundState.PROPOSED
        give = row.give
        receive = row.get
        editing = true
    }
    if (book != null) {
        MemoryBlock(book.client + " · " + book.title) {
            Text(tr("Opening profit", "Прибыль на старте") + " · " + book.opening.profit.display() + " " + currency)
            QuoteResult(book.current, currency, book.floor, book.opening, null)
            Text(tr("Only accepted terms affect this total.", "В итоге учтены только принятые условия."))
            if (!editing) Button(onClick = { model(lastAgreed); give = ""; receive = "" }) {
                Text(tr("New round", "Новый раунд"))
            }
        }
    }
    if (editing) {
        MemoryBlock(if (book == null) tr("Opening offer", "Исходное предложение")
            else tr("Model from #$from", "Расчёт от раунда №$from")) {
            if (book == null) {
                OutlinedTextField(name, { name = it.take(100) }, label = { Text(tr("Client", "Клиент")) }, singleLine = true)
                OutlinedTextField(title, { title = it.take(120) }, label = { Text(tr("Negotiation", "Переговоры")) }, singleLine = true)
                FinancialInputField(label = tr("Minimum margin", "Минимальная маржа"), value = floorText,
                    suffix = "%", onValueChange = { floorText = it.take(18) })
                if (!vm.session.isDealPriceNpvAdjusted) TextButton(onClick = {
                    fields = arrayListOf(vm.dealApprovalSellingPrice.value, vm.dealApprovalCostPrice.value,
                        vm.dealApprovalVolumeUnits.value, vm.dealApprovalDiscountPct.value.ifBlank { "0" },
                        vm.dealApprovalBonusPct.value.ifBlank { "0" }, vm.dealApprovalPaymentDays.value.ifBlank { "0" },
                        vm.dealApprovalFinancingRate.value.ifBlank { "0" }, vm.dealApprovalLogisticsCost.value.ifBlank { "0" })
                    net = true
                }) { Text(tr("Copy approval terms", "Взять условия из согласования")) }
            }
            val labels = listOf(tr("List price per unit", "Цена за штуку до скидок"), tr("Unit cost", "Себестоимость единицы"),
                tr("Units", "Объём, шт."), tr("Total discount", "Скидка всего"), tr("Total rebate", "Бонус всего"),
                tr("Payment days", "Отсрочка, дней"), tr("Annual funding rate", "Ставка финансирования в год"),
                tr("Freight per unit", "Логистика за штуку"))
            labels.forEachIndexed { i, label ->
                FinancialInputField(label = label, value = fields[i], onValueChange = { input ->
                    fields = ArrayList(fields).apply { set(i, input.take(24)) }
                }, suffix = when (i) { 0, 1, 7 -> currency; 3, 4, 6 -> "%"; else -> null })
            }
            Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                Checkbox(checked = net, onCheckedChange = { net = it })
                Text(if (net) tr("Rebate on discounted price", "Бонус от цены после скидки")
                    else tr("Rebate on list price", "Бонус от исходной цены"))
            }
            Text(tr("Enter totals for the whole order. Financing is simple interest on net sales, actual days / 365. Enter only committed units. Test promises in Concession Risk.",
                "Вводите итоговые условия всего заказа. Отсрочку считаем от выручки за вычетом скидки и бонуса, простые проценты, факт/365. Указывайте согласованный объём. Обещания проверяйте в «Риске уступки»."),
                style = MaterialTheme.typography.bodySmall)
            OutlinedTextField(give, { give = it.take(500) }, label = { Text(tr("What we offer", "Что уступаем")) })
            OutlinedTextField(receive, { receive = it.take(500) }, label = { Text(tr("What we get back", "Что получаем взамен")) })
            if (book != null) {
                for (s in RoundState.entries.drop(1)) {
                    Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                        RadioButton(selected = status == s, onClick = { status = s })
                        Text(s.label())
                    }
                }
            }
            val q = Quote.parse(fields, net)
            if (q != null && floor != null && name.isNotBlank() && title.isNotBlank()) {
                QuoteResult(q, currency, floor, book?.opening, book?.current)
                Button(enabled = enabled, onClick = {
                    val r = NegotiationRound(q, if (book == null) RoundState.OPENING else status, give, receive, from)
                    save(book?.add(r) ?: NegotiationBook(name.trim(), title.trim(), currency, floor, listOf(r)))
                }) { Text(if (book == null) tr("Save opening", "Сохранить старт") else tr("Record round", "Записать раунд")) }
            } else Text(tr("Check the client, title, price, volume and percentages. Enter zero for unused costs.",
                "Проверьте клиента, название, цену, объём и проценты. Для отсутствующих затрат укажите ноль."))
            if (book != null) TextButton(onClick = { editing = false }) { Text(tr("Cancel", "Отмена")) }
        }
    }
    if (book == null || editing) return
    val date = remember { DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT) }
    var prior = book.opening
    val before = book.rounds.map { r ->
        val old = prior
        if (r.status == RoundState.ACCEPTED) prior = r.quote
        old
    }
    for (i in book.rounds.indices.reversed()) {
        val r = book.rounds[i]
        val q = r.quote
        MemoryBlock("#$i · " + r.status.label() + " · " + date.format(Date(r.time))) {
            if (i > 0) Text(tr("Based on", "На основе") + " #" + r.basedOn)
            Text(q.units.toString() + " × " + q.price.toPlainString() + " " + currency +
                " · " + tr("Cost", "Себестоимость") + " " + q.cost + " · " + tr("Freight", "Логистика") + " " + q.freight)
            Text(tr("Discount", "Скидка") + " " + q.discount + "% · " + tr("Rebate", "Бонус") + " " + q.bonus +
                "% " + if (q.bonusOnNet) tr("on net", "после скидки") else tr("on list", "от исходной цены"))
            Text(q.days.toString() + tr(" days at ", " дн. под ") + q.annual + "%")
            if (r.give.isNotBlank()) Text(tr("Give", "Уступаем") + " · " + r.give)
            if (r.get.isNotBlank()) Text(tr("Get", "Получаем") + " · " + r.get)
            if (r.status == RoundState.ACCEPTED && q.difference(before[i]).signum() < 0 && r.get.isBlank())
                Text(tr("No return commitment recorded", "Встречное обязательство не указано"), color = MaterialTheme.colorScheme.error)
            QuoteResult(q, currency, book.floor, null, before[i].takeIf { i > 0 })
            if (r.status == RoundState.PROPOSED && !book.resolved(i)) {
                Row {
                    TextButton(enabled = enabled, onClick = { decision = i to RoundState.ACCEPTED }) { Text(tr("Accept", "Принять")) }
                    TextButton(enabled = enabled, onClick = { decision = i to RoundState.REJECTED }) { Text(tr("Reject", "Отклонить")) }
                }
            }
            OutlinedButton(enabled = enabled, onClick = { model(i) }) { Text(tr("Model alternative", "Рассчитать вариант")) }
        }
    }
    decision?.let { (i, state) ->
        AlertDialog(onDismissRequest = { decision = null }, title = { Text("#$i · " + state.label()) },
            text = { QuoteResult(book.rounds[i].quote, currency, book.floor, book.opening, book.current) },
            confirmButton = { TextButton(onClick = { decision = null; save(book.decide(i, state)) }) { Text(tr("Confirm", "Подтвердить")) } },
            dismissButton = { TextButton(onClick = { decision = null }) { Text(tr("Cancel", "Отмена")) } })
    }
    TextButton(enabled = enabled, onClick = { confirmDelete = true }) { Text(tr("Delete negotiation", "Удалить переговоры")) }
    if (confirmDelete) AlertDialog(onDismissRequest = { confirmDelete = false },
        title = { Text(tr("Delete all rounds?", "Удалить все раунды?")) },
        text = { Text(book.client + " · " + book.title + "\n" + tr("This cannot be undone.", "Восстановить их будет нельзя.")) },
        confirmButton = { TextButton(onClick = { confirmDelete = false; delete() }) { Text(tr("Delete", "Удалить")) } },
        dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text(tr("Cancel", "Отмена")) } })
}
