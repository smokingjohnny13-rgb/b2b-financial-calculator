package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.CompareArrows
import androidx.compose.material.icons.automirrored.filled.ShowChart
import androidx.compose.material.icons.filled.Assessment
import androidx.compose.material.icons.filled.MonetizationOn
import androidx.compose.material.icons.filled.Timelapse
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.components.FinancialInputField
import com.example.ui.components.MetricCard
import com.example.ui.components.PlanFactVarianceCard
import com.example.ui.components.RoiPnlModeler
import com.example.ui.components.TornadoSensitivityCard
import com.example.ui.i18n.tr
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.ExecutiveBorder
import com.example.ui.theme.ExecutiveCard
import com.example.ui.theme.ExecutiveSurface
import com.example.ui.theme.GoldAccent
import com.example.ui.viewmodel.BigDealViewModel
import java.text.NumberFormat
import java.util.Locale

@Composable
fun AnalyticsPnlScreen(
    viewModel: BigDealViewModel,
    modifier: Modifier = Modifier,
    singleModuleOnly: Boolean = false
) {
    val activeCurrency by viewModel.activeCurrency.collectAsState()
    val currencySym = activeCurrency.symbol

    val revenue by viewModel.pnlRevenue.collectAsState()
    val cogs by viewModel.pnlCogs.collectAsState()
    val opex by viewModel.pnlOpex.collectAsState()
    val investment by viewModel.pnlInvestment.collectAsState()
    val durationMonths by viewModel.pnlDurationMonths.collectAsState()
    val fixedCosts by viewModel.fixedCosts.collectAsState()
    val unitPrice by viewModel.unitPrice.collectAsState()
    val unitCost by viewModel.unitCost.collectAsState()
    val pnl by viewModel.pnlModel.collectAsState()
    val tornadoResult by viewModel.tornadoResult.collectAsState()
    var activeSubTab by remember { mutableIntStateOf(0) }

    LazyColumn(
        state = rememberEditorListState(),
        modifier = modifier
            .fillMaxSize()
            .testTag("analytics_pnl_screen")
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        if (!singleModuleOnly) {
            item {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = tr("BUSINESS PERFORMANCE & P&L", "ФИНАНСОВЫЙ РЕЗУЛЬТАТ И P&L"),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    letterSpacing = 1.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = tr(
                        "Evaluate deal profitability, net margins, EBITDA, ROI, payback horizon, and break-even volume.",
                        "Оценка рентабельности сделки, чистой маржи, EBITDA, ROI, окупаемости и точки безубыточности."
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            // Subtab Switcher: P&L Model vs Plan-Fact Variance Bridge
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = { activeSubTab = 0 },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (activeSubTab == 0) EmeraldPrimary else ExecutiveSurface,
                            contentColor = if (activeSubTab == 0) Color.Black else MaterialTheme.colorScheme.onSurfaceVariant
                        ),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1f).testTag("tab_pnl_model")
                    ) {
                        Icon(Icons.Default.Assessment, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(tr("P&L & Breakeven", "P&L и Окупаемость"), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }

                    Button(
                        onClick = { activeSubTab = 1 },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (activeSubTab == 1) ElectricCyan else ExecutiveSurface,
                            contentColor = if (activeSubTab == 1) Color.Black else MaterialTheme.colorScheme.onSurfaceVariant
                        ),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1f).testTag("tab_plan_fact_bridge")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.CompareArrows, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(tr("Plan-Fact Bridge", "План-Факт мост"), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        if (activeSubTab == 1) {
            item {
                PlanFactVarianceCard(viewModel = viewModel)
            }
        } else {
        // 1. Top KPI Row: ROI % and Payback Period
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Min),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                MetricCard(
                    title = tr("Projected ROI", "Прогнозный ROI"),
                    value = if (pnl.hasInvestment) "${pnl.roiPct}%" else "—",
                    subtitle = tr("Gain on Investment", "Доходность на вложенный капитал"),
                    badgeText = when {
                        !pnl.hasActivity -> "—"
                        !pnl.hasInvestment -> tr("No investment", "Нет вложений")
                        pnl.roiPct > 0 -> tr("Positive", "В плюсе")
                        pnl.roiPct == 0.0 -> tr("Break-even", "Без прибыли")
                        else -> tr("Deficit", "Убыток")
                    },
                    badgeColor = if (!pnl.hasInvestment || pnl.roiPct == 0.0) ElectricCyan
                        else if (pnl.roiPct > 0) EmeraldPrimary else MaterialTheme.colorScheme.error,
                    icon = Icons.AutoMirrored.Filled.ShowChart,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                    testTag = "card_roi_pct"
                )
                val paybackText = when {
                    !pnl.hasActivity -> "—"
                    !pnl.hasInvestment -> tr("N/A", "—")
                    !pnl.isPaybackAchievable -> tr("Not recovered", "Не окупается")
                    else -> "${pnl.paybackMonths} ${tr("mo", "мес")}"
                }
                MetricCard(
                    title = tr("Payback Horizon", "Срок окупаемости"),
                    value = paybackText,
                    subtitle = tr("Capital Recovery", "Возврат инвестиций"),
                    badgeText = when {
                        !pnl.hasActivity -> "—"
                        !pnl.hasInvestment -> tr("No investment", "Нет вложений")
                        !pnl.isPaybackAchievable -> tr("Within this term", "За этот срок")
                        else -> "EBITDA: ${pnl.ebitdaMarginPct}%"
                    },
                    badgeColor = if (pnl.hasInvestment && !pnl.isPaybackAchievable) MaterialTheme.colorScheme.error else ElectricCyan,
                    icon = Icons.Default.Timelapse,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                    testTag = "card_payback_months"
                )
            }
        }

        // 2. 12-Month Cohort ROI & PnL Modeler (CAC, LTV, Churn)
        if (!singleModuleOnly) {
            item {
                RoiPnlModeler(
                    initialCac = viewModel.cac.value.replace(',', '.').toDoubleOrNull() ?: 0.0,
                    initialLtv = viewModel.ltvMetrics.value.ltv,
                    initialChurn = viewModel.churnRatePct.value,
                    initialArpu = viewModel.arpu.value,
                    initialGrossMarginPct = viewModel.grossMarginPct.value.replace(',', '.').toDoubleOrNull() ?: 0.0,
                    currencySymbol = currencySym,
                    onApplyForecastToPnl = { forecast ->
                        viewModel.applyRoiPnlForecast(forecast)
                    },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        // 3. Comprehensive PnL Income Statement Breakdown
        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(ExecutiveSurface)
                    .border(1.dp, ExecutiveBorder, RoundedCornerShape(14.dp))
                    .padding(16.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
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
                                imageVector = Icons.Default.Assessment,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.size(6.dp))
                            Text(
                                text = tr("CONTRACT P&L STATEMENT", "ОТЧЕТ О ПРИБЫЛЯХ И УБЫТКАХ (P&L)"),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "${tr("Net Margin", "Чистая маржа")}: ${pnl.netMarginPct}%",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (pnl.netProfit >= 0) EmeraldPrimary else MaterialTheme.colorScheme.error,
                            fontWeight = FontWeight.Bold,
                            softWrap = false,
                            maxLines = 1
                        )
                    }

                    // Financial line items
                    PnlRowItem(
                        title = tr("Gross Contract Revenue", "Выручка по контракту"),
                        value = viewModel.formatCurrency(pnl.grossRevenue),
                        isPositive = pnl.grossRevenue >= 0.0,
                        valueColor = if (pnl.grossRevenue >= 0.0) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.error
                    )
                    PnlRowItem(tr("Direct Delivery / COGS", "Прямая себестоимость / COGS"), "- ${viewModel.formatCurrency(pnl.cogs)}", isDeduction = true)

                    HorizontalDivider(color = ExecutiveBorder, thickness = 1.dp)
                    PnlRowItem("${tr("Gross Profit", "Валовая прибыль")} (${pnl.grossMarginPct}%)", viewModel.formatCurrency(pnl.grossProfit), isBold = true, valueColor = if (pnl.grossProfit >= 0) EmeraldPrimary else MaterialTheme.colorScheme.error)

                    PnlRowItem(tr("Sales & Delivery OPEX", "Операционные расходы (OPEX)"), "- ${viewModel.formatCurrency(pnl.operatingExpenses)}", isDeduction = true)

                    HorizontalDivider(color = ExecutiveBorder, thickness = 1.dp)
                    PnlRowItem("${tr("Operating EBITDA", "Операционная EBITDA")} (${pnl.ebitdaMarginPct}%)", viewModel.formatCurrency(pnl.ebitda), isBold = true, valueColor = if (pnl.ebitda >= 0) ElectricCyan else MaterialTheme.colorScheme.error)
                    PnlRowItem(tr("Estimated Tax (20% est.)", "Налог на прибыль (расчет 20%)"), "- ${viewModel.formatCurrency(if (pnl.ebitda > 0) pnl.ebitda * 0.20 else 0.0)}", isDeduction = true)

                    HorizontalDivider(color = MaterialTheme.colorScheme.primary.copy(alpha = 0.5f), thickness = 1.5.dp)
                    PnlRowItem("${tr("Net Contract Profit", "Чистая прибыль контракта")} (${pnl.netMarginPct}%)", viewModel.formatCurrency(pnl.netProfit), isBold = true, valueColor = if (pnl.netProfit >= 0) EmeraldPrimary else MaterialTheme.colorScheme.error)
                }
            }
        }

        // 3b. Tornado Profit Leverage & Sensitivity Analysis (McKinsey / DuPont)
        if (!singleModuleOnly) {
            item {
                TornadoSensitivityCard(
                    tornadoResult = tornadoResult,
                    currencySymbol = currencySym,
                    onSelectDeltaPct = { pct ->
                        viewModel.setTornadoDeltaPct(pct)
                    },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        // 4. PnL & Investment Input Modeler
        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(ExecutiveSurface)
                    .border(1.dp, ExecutiveBorder, RoundedCornerShape(14.dp))
                    .padding(16.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = tr("FINANCIAL MODEL DRIVERS", "ПАРАМЕТРЫ ФИНАНСОВОЙ МОДЕЛИ"),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Bold
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        FinancialInputField(
                            label = tr("Gross Revenue", "Выручка сделки"),
                            value = revenue,
                            onValueChange = {
                                viewModel.pnlRevenue.value = it
                                viewModel.updatePnlCalculations()
                            },
                            prefix = currencySym,
                            modifier = Modifier.weight(1f),
                            testTag = "input_pnl_revenue"
                        )
                        FinancialInputField(
                            label = tr("COGS / Delivery", "Себестоимость COGS"),
                            value = cogs,
                            onValueChange = {
                                viewModel.pnlCogs.value = it
                                viewModel.updatePnlCalculations()
                            },
                            prefix = currencySym,
                            modifier = Modifier.weight(1f),
                            testTag = "input_pnl_cogs"
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        FinancialInputField(
                            label = tr("Operating Expenses", "Расходы OPEX"),
                            value = opex,
                            onValueChange = {
                                viewModel.pnlOpex.value = it
                                viewModel.updatePnlCalculations()
                            },
                            prefix = currencySym,
                            modifier = Modifier.weight(1f),
                            testTag = "input_pnl_opex"
                        )
                        FinancialInputField(
                            label = tr("Initial Investment", "Инвестиции / CAC"),
                            value = investment,
                            onValueChange = {
                                viewModel.pnlInvestment.value = it
                                viewModel.updatePnlCalculations()
                            },
                            prefix = currencySym,
                            modifier = Modifier.weight(1f),
                            testTag = "input_pnl_investment"
                        )
                    }
                }
            }
        }

        // 5. Break-Even Analysis Card
        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(ExecutiveSurface)
                    .border(1.dp, ExecutiveBorder, RoundedCornerShape(14.dp))
                    .padding(16.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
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
                                imageVector = Icons.Default.MonetizationOn,
                                contentDescription = null,
                                tint = GoldAccent,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.size(6.dp))
                            Text(
                                text = tr("BREAK-EVEN ANALYSIS", "АНАЛИЗ БЕЗУБЫТОЧНОСТИ"),
                                style = MaterialTheme.typography.labelSmall,
                                color = GoldAccent,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Spacer(modifier = Modifier.size(8.dp))

                        Text(
                            text = tr("Volume Threshold", "Порог объема"),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            softWrap = false
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FinancialInputField(
                            label = tr("Fixed Costs", "Постоянные затраты"),
                            value = fixedCosts,
                            onValueChange = {
                                viewModel.fixedCosts.value = it
                                viewModel.updatePnlCalculations()
                            },
                            prefix = currencySym,
                            modifier = Modifier.weight(1f),
                            testTag = "input_fixed_costs"
                        )
                        FinancialInputField(
                            label = tr("Price / Unit", "Цена за ед."),
                            value = unitPrice,
                            onValueChange = {
                                viewModel.unitPrice.value = it
                                viewModel.updatePnlCalculations()
                            },
                            prefix = currencySym,
                            modifier = Modifier.weight(1f),
                            testTag = "input_unit_price"
                        )
                        FinancialInputField(
                            label = tr("Cost / Unit", "Переменные на ед."),
                            value = unitCost,
                            onValueChange = {
                                viewModel.unitCost.value = it
                                viewModel.updatePnlCalculations()
                            },
                            prefix = currencySym,
                            modifier = Modifier.weight(1f),
                            testTag = "input_unit_cost"
                        )
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(ExecutiveCard)
                            .padding(12.dp)
                    ) {
                        val unitP = unitPrice.replace(',', '.').toDoubleOrNull() ?: 0.0
                        val unitC = unitCost.replace(',', '.').toDoubleOrNull() ?: 0.0
                        val hasBreakEvenInputs = unitP > 0.0 || unitC > 0.0
                        val isAttainable = (unitP - unitC) > 0.0

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1.2f)) {
                                Text(
                                    text = tr("BREAK-EVEN VOLUME", "ТОЧКА БЕЗУБЫТОЧНОСТИ"),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = when {
                                        !hasBreakEvenInputs -> "—"
                                        isAttainable -> "${pnl.breakEvenRequiredUnits.toPlainString()} ${tr("units / licenses", "шт. / лицензий")}"
                                        else -> tr("Unattainable (Price ≤ Cost)", "Недостижимо (Цена ≤ Себест.)")
                                    },
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = when {
                                        !hasBreakEvenInputs -> MaterialTheme.colorScheme.onSurfaceVariant
                                        isAttainable -> MaterialTheme.colorScheme.onSurface
                                        else -> MaterialTheme.colorScheme.error
                                    }
                                )
                            }
                            Column(horizontalAlignment = Alignment.End, modifier = Modifier.weight(1f)) {
                                Text(
                                    text = tr("MINIMUM REVENUE", "МИНИМАЛЬНАЯ ВЫРУЧКА"),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = if (hasBreakEvenInputs && isAttainable) viewModel.formatCurrency(pnl.breakEvenRevenue) else "—",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = if (hasBreakEvenInputs && isAttainable) GoldAccent else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }
        }

        item {
            Spacer(modifier = Modifier.height(24.dp))
        }
    }
}

@Composable
private fun PnlRowItem(
    title: String,
    value: String,
    isDeduction: Boolean = false,
    isPositive: Boolean = false,
    isBold: Boolean = false,
    valueColor: Color = MaterialTheme.colorScheme.onSurface
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = if (isBold) FontWeight.Bold else FontWeight.Normal,
            color = if (isBold) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f)
        )
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = if (isBold) FontWeight.Bold else FontWeight.SemiBold,
            color = if (isDeduction) MaterialTheme.colorScheme.onSurfaceVariant else valueColor,
            softWrap = false,
            maxLines = 1,
            textAlign = androidx.compose.ui.text.style.TextAlign.End
        )
    }
}
