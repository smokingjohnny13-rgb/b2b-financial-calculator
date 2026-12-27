package com.example.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.domain.calculator.*
import com.example.ui.i18n.tr
import java.math.BigDecimal

@Composable
internal fun ConcessionKind.title() = when (this) {
    ConcessionKind.DISCOUNT -> tr("Discount / price", "Скидка / цена")
    ConcessionKind.DAYS -> tr("Payment extension", "Отсрочка")
    ConcessionKind.FREIGHT -> tr("Free delivery", "Бесплатная доставка")
    ConcessionKind.REBATE -> tr("Rebate", "Ретро-бонус")
    ConcessionKind.SERVICE -> tr("Extra services", "Дополнительные услуги")
    ConcessionKind.PACKAGE -> tr("Package of terms", "Пакет условий")
    ConcessionKind.OTHER -> tr("Other", "Прочее")
    ConcessionKind.UNKNOWN -> tr("Unspecified", "Не указано")
}

@Composable
internal fun RequestOrigin.title() = when (this) {
    RequestOrigin.BUYER -> tr("Buyer requested", "Запрос клиента")
    RequestOrigin.SELLER -> tr("Our initiative", "Наша инициатива")
    RequestOrigin.UNKNOWN -> tr("Unspecified", "Не указано")
}

@Composable
internal fun Delivery.title() = when (this) {
    Delivery.UNKNOWN -> tr("Unknown", "Неизвестно")
    Delivery.PROMISED -> tr("Promise pending", "Обещано, ждём")
    Delivery.MET -> tr("Delivered", "Выполнено")
    Delivery.PARTIAL -> tr("Partly delivered", "Выполнено частично")
    Delivery.MISSED -> tr("Not delivered · 0", "Не выполнено · 0")
    Delivery.NONE -> tr("No extra return · 0", "Без доп. выгоды · 0")
}

@Composable
internal fun <T> Picker(label: String, current: T, options: List<T>,
                        title: @Composable (T) -> String, choose: (T) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Column {
        Text(label, style = MaterialTheme.typography.labelMedium)
        Box {
            OutlinedButton(onClick = { open = true }, modifier = Modifier.fillMaxWidth()) {
                Text(title(current) + "  ▾")
            }
            DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                options.forEach { item ->
                    DropdownMenuItem(text = { Text(title(item)) }, onClick = { open = false; choose(item) })
                }
            }
        }
    }
}

internal fun String.moneyInput(): BigDecimal? = replace(',', '.')
    .takeIf { it.length in 1..25 && it.all { c -> c in '0'..'9' || c == '.' } }?.toBigDecimalOrNull()

@Composable
internal fun RoundDetailsDialog(initial: RoundDetails, accepted: Boolean, currency: String,
                                cancel: () -> Unit, save: (RoundDetails) -> Unit) {
    var kind by rememberSaveable { mutableStateOf(initial.type) }
    var origin by rememberSaveable { mutableStateOf(initial.origin) }
    var note by rememberSaveable { mutableStateOf(initial.request) }
    var outcome by rememberSaveable { mutableStateOf(initial.outcome) }
    var promised by rememberSaveable { mutableStateOf(initial.promised?.toPlainString().orEmpty()) }
    var actual by rememberSaveable { mutableStateOf(initial.actual?.toPlainString().orEmpty()) }
    val canValue = outcome == Delivery.MET || outcome == Delivery.PARTIAL
    val hasPromise = outcome != Delivery.NONE
    val fact = when (outcome) {
        Delivery.NONE, Delivery.MISSED -> BigDecimal.ZERO
        Delivery.MET, Delivery.PARTIAL -> actual.moneyInput()
        else -> null
    }
    val valid = (!hasPromise || promised.isEmpty() || promised.moneyInput() != null) &&
        (!canValue || actual.isEmpty() || fact != null)
    AlertDialog(onDismissRequest = cancel,
        title = { Text(tr("Round details", "Данные раунда")) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Picker(tr("Initiator", "Инициатор"), origin, RequestOrigin.entries, { it.title() }) { origin = it }
                Picker(tr("Concession", "Вид уступки"), kind, ConcessionKind.entries, { it.title() }) { kind = it }
                Text(tr("One category per round. Use Package for multiple changes to count the cost once.",
                    "Одна категория на раунд. При нескольких изменениях выберите пакет, чтобы учесть общую цену один раз."))
                OutlinedTextField(note, { note = it.take(500) }, label = { Text(tr("Original request", "Что запросили")) })
                val states = if (accepted) Delivery.entries.toList() else listOf(Delivery.UNKNOWN, Delivery.PROMISED)
                Picker(tr("Return commitment", "Встречное обязательство"), outcome, states, { it.title() }) {
                    if (it != outcome) actual = ""
                    outcome = it
                }
                Text(tr("Enter only additional profit not already reflected in price, volume or costs. Record each benefit once. Leave unknown amounts blank.",
                    "Вносите только дополнительную прибыль, которая ещё не учтена в цене, объёме или затратах. Каждую выгоду учитывайте один раз. Неизвестную сумму оставьте пустой."))
                if (hasPromise) FinancialInputField(label = tr("Promised value", "Обещанная выгода"), value = promised,
                    suffix = currency, onValueChange = { if (it.length <= 24) promised = it })
                if (canValue) FinancialInputField(label = tr("Confirmed value", "Подтверждённая выгода"),
                    value = actual, suffix = currency, onValueChange = { if (it.length <= 24) actual = it })
                if (!valid) Text(tr("Check the amounts", "Проверьте суммы"), color = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = {
            TextButton(enabled = valid, onClick = {
                save(RoundDetails(kind, origin, note.trim(),
                    if (outcome == Delivery.UNKNOWN && promised.isNotEmpty()) Delivery.PROMISED else outcome,
                    if (hasPromise) promised.moneyInput() else null, fact))
            }) { Text(tr("Save round", "Сохранить раунд")) }
        },
        dismissButton = { TextButton(onClick = cancel) { Text(tr("Cancel", "Отмена")) } })
}
