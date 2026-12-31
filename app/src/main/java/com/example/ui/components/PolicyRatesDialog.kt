package com.example.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import com.example.data.repository.PolicyRateSeries
import com.example.data.repository.PolicyRatesRepository
import com.example.ui.i18n.tr
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.launch

@Composable
fun PolicyRatesButton(
    loanCurrency: String,
    label: String = tr("Check central bank rate", "Проверить ставку ЦБ"),
    onApply: (Double) -> Unit
) {
    var showRates by rememberSaveable { mutableStateOf(false) }
    TextButton(onClick = { showRates = true }) {
        Text(label)
    }
    if (showRates) {
        PolicyRatesDialog(
            loanCurrency = loanCurrency,
            title = label,
            onClose = { showRates = false },
            onApply = { rate ->
                onApply(rate)
                showRates = false
            }
        )
    }
}

@Composable
private fun PolicyRatesDialog(
    loanCurrency: String,
    title: String,
    onClose: () -> Unit,
    onApply: (Double) -> Unit
) {
    val context = LocalContext.current.applicationContext
    val repository = remember(context) { PolicyRatesRepository(context) }
    val uriHandler = LocalUriHandler.current
    val scope = rememberCoroutineScope()
    var selected by rememberSaveable {
        mutableStateOf(PolicyRateSeries.forCurrency(loanCurrency)?.name ?: PolicyRateSeries.BYN.name)
    }
    val series = PolicyRateSeries.valueOf(selected)
    var showCurrencies by remember { mutableStateOf(false) }
    var snapshot by remember(series) { mutableStateOf(repository.cached(series)) }
    var loading by remember { mutableStateOf(false) }
    var failed by remember(series) { mutableStateOf(false) }
    var live by remember(series) { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(title) },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Column {
                    OutlinedButton(onClick = { showCurrencies = true }, enabled = !loading) {
                        Text("${tr("Currency", "Валюта")}: ${series.currency} ▾")
                    }
                    DropdownMenu(expanded = showCurrencies, onDismissRequest = { showCurrencies = false }) {
                        PolicyRateSeries.entries.forEach { option ->
                            DropdownMenuItem(
                                text = { Text("${option.currency} · ${tr(option.nameEn, option.nameRu)}") },
                                onClick = {
                                    selected = option.name
                                    showCurrencies = false
                                }
                            )
                        }
                    }
                }
                Text(tr(series.nameEn, series.nameRu), style = MaterialTheme.typography.titleSmall)
                Text(
                    tr("Use as a reference for the loan rate.", "Ориентир для выбора ставки по кредиту."),
                    style = MaterialTheme.typography.bodySmall
                )
                snapshot?.let { saved ->
                    val rate = saved.observation
                    val lower = formatPolicyRate(rate.lowerPct)
                    val upper = formatPolicyRate(rate.upperPct)
                    Text(
                        if (rate.lowerPct == rate.upperPct) "$lower%" else "$lower–$upper%",
                        style = MaterialTheme.typography.headlineSmall
                    )
                    val dateLabel = if (series.hasEffectiveDate && !saved.legacyBis) {
                        tr("Effective since", "Действует с")
                    } else {
                        tr("Source date", "Дата данных")
                    }
                    val checkedAt = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")
                        .withZone(ZoneId.systemDefault()).format(saved.checkedAt)
                    if (saved.legacyBis) Text(tr("Previous source: BIS", "Прежний источник: BIS"))
                    Text("$dateLabel ${rate.sourceDate}", style = MaterialTheme.typography.bodySmall)
                    val checkedLabel = if (live) tr("Checked", "Проверено") else tr("Cached · checked", "Из кэша · проверено")
                    Text("$checkedLabel $checkedAt", style = MaterialTheme.typography.bodySmall)
                }

                if (failed) {
                    Text(
                        tr("The source did not return a current rate. Try again or open the source.",
                            "Источник не вернул актуальную ставку. Повторите проверку или откройте источник."),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall
                    )
                } else if (snapshot == null && !loading) {
                    Text(
                        tr("No confirmed rate for this currency yet.", "Подтверждённой ставки для этой валюты пока нет."),
                        style = MaterialTheme.typography.bodySmall
                    )
                }

                val sourceLink = snapshot?.nbkRubric?.takeIf { series == PolicyRateSeries.KZT }
                    ?.let { "${series.sourceUrl}/rubrics/$it" } ?: series.sourceUrl
                TextButton(enabled = !com.example.util.OfflineMode.strict, onClick = { uriHandler.openUri(sourceLink) }) {
                    Text("${tr("Source", "Источник")}: ${series.sourceName}")
                }

                if (com.example.util.OfflineMode.strict) {
                    Text(tr("Strict offline · cached rates only", "Строгий офлайн · только сохранённые ставки"))
                } else if (loading) {
                    CircularProgressIndicator(modifier = Modifier.size(24.dp))
                } else {
                    OutlinedButton(onClick = {
                        loading = true
                        failed = false
                        scope.launch {
                            try {
                                val result = repository.refresh(series)
                                if (result != null) {
                                    snapshot = result
                                    live = true
                                } else {
                                    failed = true
                                    live = false
                                }
                            } finally {
                                loading = false
                            }
                        }
                    }) {
                        Text(tr("Check online", "Проверить онлайн"))
                    }
                }

                val rate = snapshot?.observation
                if (rate != null && !loading) {
                    if (loanCurrency != series.currency) {
                        Text(
                            tr("To apply this rate, select ${series.currency} as the loan currency.",
                                "Чтобы применить ставку, выберите ${series.currency} валютой кредита."),
                            style = MaterialTheme.typography.bodySmall
                        )
                    } else if (rate.lowerPct == rate.upperPct) {
                        TextButton(onClick = { onApply(rate.lowerPct) }) { Text(tr("Apply rate", "Применить ставку")) }
                    } else {
                        TextButton(onClick = { onApply(rate.lowerPct) }) {
                            Text(tr("Apply lower bound ${formatPolicyRate(rate.lowerPct)}%",
                                "Применить нижнюю границу ${formatPolicyRate(rate.lowerPct)}%"))
                        }
                        TextButton(onClick = { onApply(rate.upperPct) }) {
                            Text(tr("Apply upper bound ${formatPolicyRate(rate.upperPct)}%",
                                "Применить верхнюю границу ${formatPolicyRate(rate.upperPct)}%"))
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text(tr("Close", "Закрыть")) } }
    )
}

private fun formatPolicyRate(value: Double): String = value.toBigDecimal().stripTrailingZeros().toPlainString()
