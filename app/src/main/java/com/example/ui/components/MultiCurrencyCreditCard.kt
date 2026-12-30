package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CurrencyExchange
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.TrendingDown
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.domain.calculator.CurrencyCreditLegResult
import com.example.ui.i18n.tr
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.ExecutiveBorder
import com.example.ui.theme.ExecutiveCard
import com.example.ui.theme.ExecutiveSurface
import com.example.ui.theme.ExecutiveSurfaceVariant
import com.example.ui.theme.GoldAccent
import com.example.ui.viewmodel.BigDealViewModel
import java.util.Locale

@Composable
fun MultiCurrencyCreditCard(
    viewModel: BigDealViewModel,
    modifier: Modifier = Modifier
) {
    val reviewMove = com.example.ui.screens.LocalMoveReview.current
    val activeCurrency by viewModel.activeCurrency.collectAsState()
    val currencySym = activeCurrency.symbol

    val creditPrincipalInput by viewModel.creditPrincipal.collectAsState()
    val creditTenureInput by viewModel.creditTenureMonths.collectAsState()
    val selectedCurrencies by viewModel.creditSelectedCurrencies.collectAsState()
    val isHedgeEnabled by viewModel.creditHedgeEnabled.collectAsState()
    val hedgeCostInput by viewModel.creditHedgeCostPct.collectAsState()
    val fxShiftInput by viewModel.creditExpectedFxShiftPct.collectAsState()
    val currencyRatesMap by viewModel.creditCurrencyRates.collectAsState()
    val allocationsMap by viewModel.creditAllocations.collectAsState()
    val result by viewModel.multiCreditResult.collectAsState()

    var showLegDetails by remember { mutableStateOf(true) }

    val popularCurrencies = listOf("USD", "EUR", "CNY", "RUB", "BYN", "KZT", "AED", "TRY")

    Box(
        modifier = modifier
            .testTag("multi_currency_credit_card")
            .clip(RoundedCornerShape(16.dp))
            .background(ExecutiveSurface)
            .border(1.dp, ExecutiveBorder, RoundedCornerShape(16.dp))
            .padding(16.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {

            // Header Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.CurrencyExchange,
                        contentDescription = null,
                        tint = ElectricCyan,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Column {
                        Text(
                            text = tr("CREDIT IN 1–4 CURRENCIES WITH HEDGING", "КРЕДИТ В 1–4 ВАЛЮТАХ С ХЕДЖИРОВАНИЕМ"),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = tr("Cross-rates, currency basket and settlement date hedging", "Кросс-курсы, валютная корзина и фиксация цены на день расчетов"),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 10.sp
                        )
                    }
                }
                Spacer(modifier = Modifier.width(8.dp))
                OutlinedButton(
                    onClick = { viewModel.importDealToMultiCredit() },
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.testTag("btn_import_deal_to_credit")
                ) {
                    Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(13.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(tr("From Deal", "Из сделки"), fontSize = 11.sp, softWrap = false, maxLines = 1)
                }
            }

            // Quick Preset: 1, 2, 3, or 4 Currencies
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = tr("CURRENCY SELECTION (1 TO 4):", "ВЫБОР ВАЛЮТ (ОТ 1 ДО 4):"),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "${tr("Selected", "Выбрано")}: ${selectedCurrencies.size} ${tr("of", "из")} 4",
                        style = MaterialTheme.typography.labelSmall,
                        color = ElectricCyan,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        softWrap = false
                    )
                }

                // Currency multi-selection chips
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(popularCurrencies) { code ->
                        val isSelected = selectedCurrencies.contains(code)
                        FilterChip(
                            selected = isSelected,
                            onClick = { viewModel.toggleCreditCurrency(code) },
                            label = { Text(code) },
                            leadingIcon = if (isSelected) {
                                { Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(14.dp)) }
                            } else null,
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = if (code == activeCurrency.code) EmeraldPrimary else ElectricCyan,
                                selectedLabelColor = Color.Black,
                                containerColor = ExecutiveSurfaceVariant,
                                labelColor = MaterialTheme.colorScheme.onSurface
                            ),
                            border = FilterChipDefaults.filterChipBorder(
                                enabled = true,
                                selected = isSelected,
                                borderColor = ExecutiveBorder
                            )
                        )
                    }
                }
            }

            // Equalized Hero Outcome Cards (Rate with Hedge & Total Repayment)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Min),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val hasForeignLeg = result.legs.any { !it.currencyCode.equals(result.baseCurrency, ignoreCase = true) }
                val missingList = result.missingFxCurrencyCodes.joinToString(", ")
                MetricCard(
                    title = tr("Rate with Hedge", "Ставка с хеджем"),
                    value = if (result.hasMissingFxRates) tr("No FX rate", "Нет курса") else "${result.weightedEffectiveRateWithHedgePct}%",
                    subtitle = if (result.hasMissingFxRates) {
                        tr("Missing: $missingList", "Нет курса: $missingList")
                    } else {
                        "${tr("Base rate", "Базовая ставка")}: ${result.weightedInterestRatePct}%"
                    },
                    badgeText = when {
                        result.hasMissingFxRates -> tr("Blocked", "Заблокировано")
                        !isHedgeEnabled -> tr("No hedge", "Без страховки")
                        !hasForeignLeg -> tr("Domestic (0% FX)", "Своя валюта (0% FX)")
                        else -> "+${hedgeCostInput}% ${tr("insurance", "страховка")}"
                    },
                    badgeColor = when {
                        result.hasMissingFxRates -> MaterialTheme.colorScheme.error
                        isHedgeEnabled -> EmeraldPrimary
                        else -> GoldAccent
                    },
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                    testTag = "card_credit_rate"
                )
                MetricCard(
                    title = tr("Total Repayment", "Итого к возврату"),
                    value = if (result.hasMissingFxRates) {
                        tr("No FX rate", "Нет курса")
                    } else {
                        viewModel.formatCurrency(if (isHedgeEnabled) result.totalRepaymentInBaseHedged else result.totalRepaymentInBaseUnhedged)
                    },
                    subtitle = when {
                        result.hasMissingFxRates -> tr("FX rate required", "Требуется курс валюты")
                        isHedgeEnabled -> tr("Fixed forward rate", "С фиксацией курса")
                        else -> tr("Devaluation risk", "С риском девальвации")
                    },
                    badgeText = when {
                        result.hasMissingFxRates -> tr("No rate", "Нет курса")
                        result.isHedgeAdvantageous && isHedgeEnabled ->
                            "${tr("Benefit", "Выгода")}: ${viewModel.formatCurrency(result.totalFxRiskDeltaInBase)}"
                        else -> "${tr("Nominal", "Номинал")}: ${viewModel.formatCurrency(result.dealAmountInBase)}"
                    },
                    badgeColor = when {
                        result.hasMissingFxRates -> MaterialTheme.colorScheme.error
                        result.isHedgeAdvantageous && isHedgeEnabled -> EmeraldPrimary
                        else -> ElectricCyan
                    },
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                    testTag = "card_credit_repayment"
                )
            }

            // Inputs Box
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(ExecutiveCard)
                    .padding(12.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = tr("CREDIT & HEDGING PARAMETERS", "ПАРАМЕТРЫ КРЕДИТОВАНИЯ И ХЕДЖИРОВАНИЯ"),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Bold
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FinancialInputField(
                            label = "${tr("Credit Principal", "Объем кредита")} (${activeCurrency.code})",
                            value = creditPrincipalInput,
                            onValueChange = {
                                viewModel.creditPrincipal.value = it
                                viewModel.updateMultiCreditCalculations()
                            },
                            prefix = currencySym,
                            modifier = Modifier.weight(1.3f),
                            testTag = "input_credit_principal"
                        )
                        FinancialInputField(
                            label = tr("Credit Tenure", "Срок кредита"),
                            value = creditTenureInput,
                            onValueChange = {
                                viewModel.creditTenureMonths.value = it
                                viewModel.updateMultiCreditCalculations()
                            },
                            suffix = tr("mo", "мес"),
                            modifier = Modifier.weight(1f),
                            testTag = "input_credit_tenure"
                        )
                    }

                    // Hedging Toggle & Risk Scenarios
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(ExecutiveSurfaceVariant)
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.Security,
                                contentDescription = null,
                                tint = if (isHedgeEnabled) EmeraldPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Column {
                                Text(
                                    text = tr("Hedging on Payment Date", "Хеджирование на дату платежа"),
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = if (isHedgeEnabled) {
                                        tr("Locked forward purchase FX rate", "Фиксация форвардного курса покупки")
                                    } else {
                                        tr("Open currency position (risk)", "Открытая валютная позиция (риск)")
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontSize = 10.sp
                                )
                            }
                        }

                        Switch(
                            checked = isHedgeEnabled,
                            onCheckedChange = { viewModel.setCreditHedgeEnabled(it) },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = Color.Black,
                                checkedTrackColor = EmeraldPrimary
                            )
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (isHedgeEnabled) {
                            FinancialInputField(
                                label = tr("Hedge Cost (% p.a.)", "Стоимость хеджа (% год.)"),
                                value = hedgeCostInput,
                                onValueChange = {
                                    viewModel.creditHedgeCostPct.value = it
                                    viewModel.updateMultiCreditCalculations()
                                },
                                suffix = "%",
                                modifier = Modifier.weight(1f),
                                testTag = "input_credit_hedge_cost"
                            )
                        }
                        FinancialInputField(
                            label = tr("Expected FX Shock (%)", "Сценарий скачка валюты (%)"),
                            value = fxShiftInput,
                            onValueChange = {
                                viewModel.creditExpectedFxShiftPct.value = it
                                viewModel.updateMultiCreditCalculations()
                            },
                            suffix = "%",
                            modifier = Modifier.weight(1f),
                            testTag = "input_credit_fx_shift"
                        )
                    }
                }
            }

            // Expandable Leg Breakdown (for each selected currency)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(ExecutiveCard)
                    .clickable { showLegDetails = !showLegDetails }
                    .padding(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "${tr("CURRENCY BREAKDOWN", "РАЗБИВКА ПО ВАЛЮТАМ")} (${result.legs.size}):",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Bold
                    )
                    Icon(
                        imageVector = if (showLegDetails) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            AnimatedVisibility(visible = showLegDetails) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    result.legs.forEach { leg ->
                        CurrencyLegCardItem(
                            leg = leg,
                            baseCurrencyCode = result.baseCurrency,
                            isHedgeEnabled = isHedgeEnabled,
                            formatBaseCurrency = viewModel::formatCurrency
                        )
                    }
                }
            }

            // Action Button: Apply Rate to Financing
            Button(
                onClick = { if(reviewMove!=null) reviewMove(com.example.ui.screens.AppModule.MULTI_CCY_BASKET,com.example.ui.screens.AppModule.LOAN_AMORT) else { viewModel.applyCreditHedgedRateToFinancing() } },
                enabled = !result.hasMissingFxRates,
                colors = ButtonDefaults.buttonColors(containerColor = EmeraldPrimary),
                shape = RoundedCornerShape(10.dp),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("btn_apply_credit_to_financing")
            ) {
                Icon(Icons.Default.AccountBalance, contentDescription = null, tint = Color.Black, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (result.hasMissingFxRates) {
                        tr(
                            "No FX rate for ${result.missingFxCurrencyCodes.joinToString(", ")} — total calculation blocked",
                            "Нет курса для ${result.missingFxCurrencyCodes.joinToString(", ")} — расчёт заблокирован"
                        )
                    } else {
                        "${tr("Apply rate", "Применить ставку")} ${result.weightedEffectiveRateWithHedgePct}% ${tr("to deal financing", "к финансированию сделки")}"
                    },
                    fontWeight = FontWeight.Bold,
                    color = Color.Black,
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

@Composable
private fun CurrencyLegCardItem(
    leg: CurrencyCreditLegResult,
    baseCurrencyCode: String,
    isHedgeEnabled: Boolean,
    formatBaseCurrency: (Double) -> String
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(ExecutiveSurfaceVariant)
            .border(1.dp, ExecutiveBorder, RoundedCornerShape(10.dp))
            .padding(10.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            // Header Row: Currency Code, Cross Rate, Share
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(ElectricCyan.copy(alpha = 0.15f))
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = leg.currencyCode,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = ElectricCyan
                        )
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (!leg.hasValidFxRate) {
                            tr("No FX rate for ${leg.currencyCode}", "Нет курса для ${leg.currencyCode}")
                        } else {
                            "1 $baseCurrencyCode = ${leg.spotCrossRate} ${leg.currencyCode}"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = if (!leg.hasValidFxRate) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 10.sp
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))

                Text(
                    text = "${tr("Share", "Доля")}: ${leg.allocationPct}%",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    softWrap = false
                )
            }

            HorizontalDivider(color = ExecutiveBorder, thickness = 0.5.dp)

            // Details Grid
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1.1f)) {
                    Text(
                        text = tr("Credit Principal", "Тело кредита"),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 10.sp
                    )
                    Text(
                        text = if (!leg.hasValidFxRate) {
                            "—"
                        } else {
                            "${leg.currencySymbol} ${String.format(Locale.US, "%,.0f", leg.principalInCurrency)}"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        softWrap = false,
                        maxLines = 1
                    )
                }

                Column(modifier = Modifier.weight(0.9f)) {
                    Text(
                        text = tr("Loan Rate", "Ставка займа"),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 10.sp
                    )
                    Text(
                        text = "${leg.annualRatePct}% ${tr("p.a.", "год.")}",
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Bold,
                        color = GoldAccent,
                        softWrap = false,
                        maxLines = 1
                    )
                }

                Column(modifier = Modifier.weight(1.2f), horizontalAlignment = Alignment.End) {
                    val isForeign = !leg.currencyCode.equals(baseCurrencyCode, ignoreCase = true)
                    val displayedRepayment = if (isHedgeEnabled) leg.totalRepaymentInBaseHedged else leg.totalRepaymentInBaseUnhedged
                    Text(
                        text = if (isHedgeEnabled) {
                            tr("Repayment (Hedged)", "Возврат (с хеджем)")
                        } else {
                            tr("Repayment (Unhedged)", "Возврат (без хеджа)")
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 10.sp,
                        textAlign = TextAlign.End
                    )
                    Text(
                        text = if (!leg.hasValidFxRate) tr("No FX rate", "Нет курса") else formatBaseCurrency(displayedRepayment),
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Bold,
                        color = when {
                            !leg.hasValidFxRate -> MaterialTheme.colorScheme.error
                            isHedgeEnabled || !isForeign -> EmeraldPrimary
                            else -> GoldAccent
                        },
                        softWrap = false,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.End
                    )
                }
            }

            if (isHedgeEnabled && leg.isHedgeProfitable) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = tr("Without hedge under FX surge:", "Без хеджа при скачке курса:"),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 9.sp,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "${formatBaseCurrency(leg.totalRepaymentInBaseUnhedged)} (+${formatBaseCurrency(leg.fxRiskDeltaInBase)})",
                        style = MaterialTheme.typography.labelSmall,
                        color = GoldAccent,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 9.sp,
                        softWrap = false,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.End
                    )
                }
            }
        }
    }
}
