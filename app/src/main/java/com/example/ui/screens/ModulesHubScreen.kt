package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.CompareArrows
import androidx.compose.material.icons.automirrored.filled.ShowChart
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.Assessment
import androidx.compose.material.icons.filled.Balance
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.CurrencyExchange
import androidx.compose.material.icons.filled.FilterAlt
import androidx.compose.material.icons.filled.Handshake
import androidx.compose.material.icons.filled.LocalShipping
import androidx.compose.material.icons.filled.Percent
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Storefront
import androidx.compose.material.icons.filled.Timeline
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.components.CashGapTimelineCard
import com.example.ui.components.CommercialAnalystCard
import com.example.ui.components.FxStressTestCard
import com.example.ui.components.HurdleRoicGuardrailCard
import com.example.ui.components.KamNegotiationCard
import com.example.ui.components.MultiCurrencyCreditCard
import com.example.ui.components.ConcessionCard
import com.example.ui.components.RebateTimingCard
import com.example.ui.components.PaymentTermsCard
import com.example.ui.components.PlanFactVarianceCard
import com.example.ui.components.PriceWaterfallCard
import com.example.ui.components.PromoBreakEvenCard
import com.example.ui.components.RoiPnlModeler
import com.example.ui.components.TornadoSensitivityCard
import com.example.ui.i18n.tr
import com.example.ui.theme.CyanInk
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.EmeraldInk
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.ExecutiveBorder
import com.example.ui.theme.ExecutiveCard
import com.example.ui.theme.ExecutiveSurface
import com.example.ui.theme.ExecutiveSurfaceVariant
import com.example.ui.theme.GoldAccent
import com.example.ui.theme.GoldInk
import com.example.ui.viewmodel.BigDealViewModel
import java.util.Locale

enum class DealModuleCategory(val en: String, val ru: String, val bannerEn: String, val bannerRu: String) {
    PRICING("Pricing", "Цены", "PRICING & MARGIN DESK", "ЦЕНЫ, МАРЖА И ТОРГ"),
    FINANCE("Finance", "Финансы", "TREASURY, CREDIT & FX", "ФИНАНСЫ, КРЕДИТ И FX"),
    ANALYTICS("Import & P&L", "Импорт и P&L", "IMPORT, P&L & GROWTH", "ИМПОРТ, P&L И РОСТ")
}

enum class AppModule(
    val category: DealModuleCategory,
    val titleEn: String,
    val titleRu: String,
    val subtitleEn: String,
    val subtitleRu: String,
    val icon: ImageVector
) {
    MARGIN_MARKUP(
        DealModuleCategory.PRICING,
        "Margin & Markup",
        "Маржа и Наценка",
        "Unit economics & tax",
        "Юнит-экономика и налог",
        Icons.Default.Percent
    ),
    PRICE_WATERFALL(
        DealModuleCategory.PRICING,
        "Price Waterfall",
        "Водопад цен",
        "RSP to Net-Net realization",
        "От полки до Net-Net",
        Icons.Default.Storefront
    ),
    COMMERCIAL_MIX(
        DealModuleCategory.PRICING,
        "Give-Get & Mix",
        "Скидки и Микс",
        "Trade-off, basket, rebates",
        "Обмен, корзина, ретро",
        Icons.Default.Balance
    ),
    PROMO_BREAKEVEN(
        DealModuleCategory.PRICING,
        "Promo Lift",
        "Промо-лифт",
        "Discount volume threshold",
        "Рост объема для промо",
        Icons.Default.Campaign
    ),
    KAM_CORRIDOR(
        DealModuleCategory.PRICING,
        "KAM Corridor",
        "Коридор КАМ",
        "Walk-away floor & SLA",
        "Порог торга и штрафы SLA",
        Icons.Default.Handshake
    ),
    MEMORY(
        DealModuleCategory.PRICING,
        "Negotiation Memory", "Память переговоров",
        "Rounds & analytics", "Раунды и аналитика",
        Icons.Default.Timeline
    ),
    CONCESSION(
        DealModuleCategory.PRICING,
        "Concession risk", "Риск уступки",
        "Order size & break-even odds", "Объём и порог окупаемости",
        Icons.Default.Balance
    ),
    LOAN_AMORT(
        DealModuleCategory.FINANCE,
        "Credit & Loan",
        "График кредита",
        "Annuity vs differentiated",
        "Аннуитет и дифф. платеж",
        Icons.Default.AccountBalance
    ),
    FX_CONVERTER(
        DealModuleCategory.FINANCE,
        "FX & Central Banks",
        "Курсы и ЦБ",
        "Live NBP/ECB/CBR & spreads",
        "Курсы ЦБ и кросс-спред",
        Icons.Default.CurrencyExchange
    ),
    PAYMENT_TERMS(
        DealModuleCategory.FINANCE,
        "Payment Terms",
        "Отсрочка платежа",
        "NPV & early-pay discount",
        "NPV и скидка за предоплату",
        Icons.Default.Schedule
    ),
    REBATE_TIMING(
        DealModuleCategory.FINANCE,
        "Deferred rebate", "Ретро-бонус",
        "Discount now or bonus later", "Скидка или бонус позже",
        Icons.Default.Schedule
    ),
    CASH_GAP_FACTORING(
        DealModuleCategory.FINANCE,
        "NWC & Factoring",
        "Кассовый разрыв",
        "CCC days & factoring fee",
        "Цикл ДЗ и факторинг",
        Icons.Default.Timeline
    ),
    MULTI_CCY_BASKET(
        DealModuleCategory.FINANCE,
        "Multi-CCY Basket",
        "Мультивалюта",
        "Weighted cost & FX hedge",
        "Корзина долга и хедж",
        Icons.Default.Public
    ),
    FX_STRESS_ROIC(
        DealModuleCategory.FINANCE,
        "FX Stress & ROIC",
        "FX-стресс и ROIC",
        "Shock corridor & EVA",
        "Стресс курса и EVA",
        Icons.Default.Shield
    ),
    LANDED_COST(
        DealModuleCategory.ANALYTICS,
        "Landed Cost FOB",
        "Себестоимость FOB",
        "Import duties, freight, VAT",
        "Пошлины, фрахт и НДС",
        Icons.Default.LocalShipping
    ),
    PNL_BREAKEVEN(
        DealModuleCategory.ANALYTICS,
        "P&L & Break-Even",
        "P&L и Окупаемость",
        "EBITDA, net profit & units",
        "EBITDA, прибыль и порог",
        Icons.Default.Assessment
    ),
    COHORT_ROI(
        DealModuleCategory.ANALYTICS,
        "12-Mo Cohort ROI",
        "Когортный ROI",
        "CAC payback & 12m forecast",
        "Окупаемость CAC за 12 мес",
        Icons.AutoMirrored.Filled.ShowChart
    ),
    TORNADO(
        DealModuleCategory.ANALYTICS,
        "Tornado Drivers",
        "Торнадо-анализ",
        "Profit leverage sensitivity",
        "Чувствительность прибыли",
        Icons.Default.Tune
    ),
    PLAN_FACT(
        DealModuleCategory.ANALYTICS,
        "Plan-Fact Bridge",
        "План-Факт мост",
        "Price/volume variance",
        "Факторный анализ дельты",
        Icons.AutoMirrored.Filled.CompareArrows
    ),
    SAAS_LTV_FUNNEL(
        DealModuleCategory.ANALYTICS,
        "SaaS LTV & Funnel",
        "SaaS LTV и Воронка",
        "LTV/CAC & pipeline stages",
        "LTV/CAC и этапы воронки",
        Icons.Default.FilterAlt
    )
}

@Composable
fun ModulesHubScreen(
    domainCategory: DealModuleCategory,
    viewModel: BigDealViewModel,
    activeModule: AppModule?,
    onSelectModule: (AppModule?) -> Unit,
    onJumpToModule: (AppModule) -> Unit,
    onNavigateToVault: () -> Unit,
    modifier: Modifier = Modifier
) {
    val activeInDomain = activeModule?.takeIf { it.category == domainCategory }
    if (activeInDomain != null) {
        BackHandler { onSelectModule(null) }
    }

    Crossfade(
        targetState = activeInDomain,
        label = "ModuleIsolationTransition_${domainCategory.name}",
        modifier = modifier
            .fillMaxSize()
            .testTag("domain_hub_${domainCategory.name.lowercase()}")
    ) { module ->
        if (module == null) {
            ModulesDirectoryView(
                domainCategory = domainCategory,
                viewModel = viewModel,
                onSelectModule = { onSelectModule(it) }
            )
        } else {
            SingleModuleWorkspace(
                domainCategory = domainCategory,
                module = module,
                viewModel = viewModel,
                onBack = { onSelectModule(null) },
                onJumpToModule = onJumpToModule,
                onNavigateToVault = onNavigateToVault
            )
        }
    }
}

@Composable
private fun ModulesDirectoryView(
    domainCategory: DealModuleCategory,
    viewModel: BigDealViewModel,
    onSelectModule: (AppModule) -> Unit
) {

    val activeCurrency by viewModel.activeCurrency.collectAsState()
    val sym = activeCurrency.symbol
    val marginState by viewModel.marginState.collectAsState()
    val waterfall by viewModel.waterfallResult.collectAsState()
    val tradeOff by viewModel.tradeOffResult.collectAsState()
    val promo by viewModel.promoResult.collectAsState()
    val kamCorridor by viewModel.kamCorridorResult.collectAsState()
    val amortization by viewModel.amortization.collectAsState()
    val targetCcy by viewModel.targetCurrency.collectAsState()
    val crossRate by viewModel.currentCrossRate.collectAsState()
    val paymentTerms by viewModel.paymentTermsResult.collectAsState()
    val cashGap by viewModel.cashGapResult.collectAsState()
    val multiCredit by viewModel.multiCreditResult.collectAsState()
    val fxStress by viewModel.fxStressResult.collectAsState()
    val landed by viewModel.landedCostResult.collectAsState()
    val pnl by viewModel.pnlModel.collectAsState()
    val ltv by viewModel.ltvMetrics.collectAsState()
    val tornado by viewModel.tornadoResult.collectAsState()
    val planFact by viewModel.planFactResult.collectAsState()

    val domainModules = remember(domainCategory) {
        AppModule.entries.filter { it.category == domainCategory }
    }
    val rows = remember(domainModules) { domainModules.chunked(2) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        contentPadding = PaddingValues(top = 12.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Compact domain-tailored KPI header
        item {
            Surface(
                color = ExecutiveSurface,
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, ExecutiveBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = tr(domainCategory.bannerEn, domainCategory.bannerRu),
                            style = MaterialTheme.typography.labelMedium,
                            color = EmeraldInk,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "${domainModules.size} ${tr("tools", "модулей")}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        when (domainCategory) {
                            DealModuleCategory.PRICING -> {
                                SnapshotPill(
                                    label = tr("Margin", "Маржа"),
                                    value = String.format(Locale.US, "%.1f%%", marginState.marginPct),
                                    accent = EmeraldInk,
                                    modifier = Modifier.weight(1f)
                                )
                                SnapshotPill(
                                    label = tr("Net-Net", "Net-Net"),
                                    value = String.format(Locale.US, "%.1f%%", waterfall.supplierMarginPct),
                                    accent = CyanInk,
                                    modifier = Modifier.weight(1f)
                                )
                                SnapshotPill(
                                    label = tr("KAM Floor", "Порог КАМ"),
                                    value = String.format(Locale.US, "%.1f%%", kamCorridor.activeScenario.marginPct),
                                    accent = GoldInk,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            DealModuleCategory.FINANCE -> {
                                SnapshotPill(
                                    label = tr("Monthly", "Платёж/м"),
                                    value = viewModel.formatCurrency(amortization.periodicPayment),
                                    accent = EmeraldInk,
                                    modifier = Modifier.weight(1f)
                                )
                                SnapshotPill(
                                    label = "1 ${activeCurrency.code}",
                                    value = "${String.format(Locale.US, "%.2f", crossRate)} $targetCcy",
                                    accent = CyanInk,
                                    modifier = Modifier.weight(1f)
                                )
                                SnapshotPill(
                                    label = tr("CCC Cycle", "Цикл ДЗ"),
                                    value = "${cashGap.cashConversionCycleDays} ${tr("d", "дн")}",
                                    accent = GoldInk,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            DealModuleCategory.ANALYTICS -> {
                                SnapshotPill(
                                    label = tr("Landed K", "Коэф. FOB"),
                                    value = "×${String.format(Locale.US, "%.2f", landed.coefficient)}",
                                    accent = GoldInk,
                                    modifier = Modifier.weight(1f)
                                )
                                SnapshotPill(
                                    label = "EBITDA",
                                    value = String.format(Locale.US, "%.1f%%", pnl.ebitdaMarginPct),
                                    accent = CyanInk,
                                    modifier = Modifier.weight(1f)
                                )
                                SnapshotPill(
                                    label = "ROI",
                                    value = String.format(Locale.US, "%.0f%%", pnl.roiPct),
                                    accent = EmeraldInk,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }
            }
        }

        // 2-column modular launch grid
        items(rows, key = { pair -> pair.joinToString("_") { it.name } }) { pair ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Min),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                pair.forEach { module ->
                    val (kpiText, accentColor) = when (module) {
                        AppModule.MEMORY -> tr("History", "История") to EmeraldInk
                        AppModule.CONCESSION -> tr("Scenarios", "Сценарии") to EmeraldInk
                        AppModule.REBATE_TIMING -> tr("PV", "Стоимость") to CyanInk
                        AppModule.MARGIN_MARKUP ->
                            "${String.format(Locale.US, "%.1f", marginState.marginPct)}% ${tr("margin", "маржа")}" to EmeraldInk
                        AppModule.PRICE_WATERFALL ->
                            "Net ${String.format(Locale.US, "%.1f", waterfall.supplierMarginPct)}%" to EmeraldInk
                        AppModule.COMMERCIAL_MIX ->
                            "${tr("Eq.", "Экв.")} ${String.format(Locale.US, "%.1f", tradeOff.equivalentDiscountForDaysPct)}%" to CyanInk
                        AppModule.PROMO_BREAKEVEN ->
                            "+${String.format(Locale.US, "%.0f", promo.breakEvenVolumeLiftPct)}% ${tr("vol", "объем")}" to GoldInk
                        AppModule.KAM_CORRIDOR ->
                            "${tr("Margin", "Маржа")} ${String.format(Locale.US, "%.1f", kamCorridor.activeScenario.marginPct)}%" to EmeraldInk
                        AppModule.LOAN_AMORT ->
                            "${viewModel.formatCurrency(amortization.periodicPayment)}/${tr("mo", "м")}" to CyanInk
                        AppModule.FX_CONVERTER ->
                            "1 ${activeCurrency.code} = ${String.format(Locale.US, "%.2f", crossRate)} $targetCcy" to CyanInk
                        AppModule.PAYMENT_TERMS ->
                            "NPV ${viewModel.formatCurrency(paymentTerms.netPresentValue)}" to GoldInk
                        AppModule.CASH_GAP_FACTORING ->
                            "CCC ${cashGap.cashConversionCycleDays} ${tr("d", "дн")}" to GoldInk
                        AppModule.MULTI_CCY_BASKET ->
                            if (multiCredit.hasMissingFxRates) {
                                tr("No FX rate", "Нет курса") to MaterialTheme.colorScheme.error
                            } else {
                                "${String.format(Locale.US, "%.1f", multiCredit.weightedEffectiveRateWithHedgePct)}% ${tr("eff.", "эфф.")}" to CyanInk
                            }
                        AppModule.FX_STRESS_ROIC ->
                            "${tr("Wipe", "Ноль")} ${String.format(Locale.US, "%.2f", fxStress.marginWipeoutRate)}" to GoldInk
                        AppModule.LANDED_COST ->
                            "$sym${String.format(Locale.US, "%.0f", landed.landedCost)} (×${String.format(Locale.US, "%.2f", landed.coefficient)})" to GoldInk
                        AppModule.PNL_BREAKEVEN ->
                            "ROI ${String.format(Locale.US, "%.0f", pnl.roiPct)}%" to EmeraldInk
                        AppModule.COHORT_ROI ->
                            "12m ${tr("Cohort", "Когорта")}" to EmeraldInk
                        AppModule.TORNADO ->
                            (tornado.dominantFactor?.let { "${tr(it.nameEn, it.nameRu).take(8)} Δ" } ?: "±${tornado.deltaPct.toInt()}%") to CyanInk
                        AppModule.PLAN_FACT ->
                            if (!planFact.hasActualData || planFact.status == com.example.domain.calculator.PlanFactHealthStatus.PENDING_ACTUALS) {
                                tr("Pending", "Нет факта") to CyanInk
                            } else {
                                "${if (planFact.netProfitDelta >= 0) "+" else ""}${String.format(Locale.US, "%.1f", planFact.netProfitDeltaPct)}%" to
                                    if (planFact.netProfitDelta >= 0) EmeraldInk else MaterialTheme.colorScheme.error
                            }
                        AppModule.SAAS_LTV_FUNNEL ->
                            (ltv.ltvCacRatio?.let { String.format(Locale.US, "LTV/CAC %.1fx", it) } ?: "LTV/CAC —") to CyanInk
                    }

                    ModuleLaunchTile(
                        module = module,
                        kpiText = kpiText,
                        accentColor = accentColor,
                        onClick = { onSelectModule(module) },
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                    )
                }
                if (pair.size == 1) {
                    Spacer(modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun SnapshotPill(
    label: String,
    value: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(ExecutiveSurfaceVariant)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Text(
            text = label,
            fontSize = 10.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = value,
            fontSize = 14.sp,
            fontWeight = FontWeight.ExtraBold,
            color = accent,
            maxLines = 1,
            softWrap = false
        )
    }
}

@Composable
private fun ModuleLaunchTile(
    module: AppModule,
    kpiText: String,
    accentColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        color = ExecutiveCard,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, ExecutiveBorder),
        modifier = modifier
            .heightIn(min = 112.dp)
            .testTag("module_tile_${module.name.lowercase()}")
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(12.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(RoundedCornerShape(9.dp))
                        .background(accentColor.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = module.icon,
                        contentDescription = null,
                        tint = accentColor,
                        modifier = Modifier.size(19.dp)
                    )
                }

                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(ExecutiveSurfaceVariant)
                        .padding(horizontal = 6.dp, vertical = 3.dp)
                ) {
                    Text(
                        text = kpiText,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = accentColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = tr(module.titleEn, module.titleRu),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = tr(module.subtitleEn, module.subtitleRu),
                    style = MaterialTheme.typography.bodySmall,
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun SingleModuleWorkspace(
    domainCategory: DealModuleCategory,
    module: AppModule,
    viewModel: BigDealViewModel,
    onBack: () -> Unit,
    onJumpToModule: (AppModule) -> Unit,
    onNavigateToVault: () -> Unit
) {
    val activeCurrency by viewModel.activeCurrency.collectAsState()
    val review = LocalMoveReview.current
    val tornadoResult by viewModel.tornadoResult.collectAsState()

    Column(modifier = Modifier.fillMaxSize()) {
        // Sticky Single-Module Back Header (48dp+ touch target)
        Surface(
            color = ExecutiveSurface,
            modifier = Modifier
                .fillMaxWidth()
                .border(0.5.dp, ExecutiveBorder)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    onClick = onBack,
                    color = ExecutiveSurfaceVariant,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("btn_back_to_modules")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = tr("Back", "Назад"),
                            tint = EmeraldInk,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = tr(domainCategory.en, domainCategory.ru),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = EmeraldInk
                        )
                    }
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = tr(module.titleEn, module.titleRu),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = tr(module.subtitleEn, module.subtitleRu),
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Icon(
                    imageVector = module.icon,
                    contentDescription = null,
                    tint = EmeraldInk,
                    modifier = Modifier.size(20.dp)
                )
            }
        }

        // Isolated Module Body
        when (module) {
            AppModule.MARGIN_MARKUP ->
                MarginMarkupScreen(viewModel = viewModel, initialSubTab = 0, singleModuleOnly = true)

            AppModule.LOAN_AMORT ->
                FinancingFxScreen(viewModel = viewModel, initialSubTab = FinancingSubTab.LOAN, singleModuleOnly = true)

            AppModule.FX_CONVERTER ->
                FinancingFxScreen(
                    viewModel = viewModel,
                    initialSubTab = FinancingSubTab.FX_BASKET,
                    singleModuleOnly = true,
                    fxConverterOnly = true
                )

            AppModule.LANDED_COST ->
                LandedCostScreen(
                    viewModel = viewModel,
                    onNavigateToMargin = { onJumpToModule(AppModule.MARGIN_MARKUP) },
                    onNavigateToDeal = onNavigateToVault,
                    singleModuleOnly = true
                )

            AppModule.PNL_BREAKEVEN ->
                AnalyticsPnlScreen(viewModel = viewModel, singleModuleOnly = true)

            AppModule.SAAS_LTV_FUNNEL ->
                PipelineLtvScreen(viewModel = viewModel, singleModuleOnly = true)

            else -> {
                LazyColumn(
                    state = rememberEditorListState(),
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    item {
                        when (module) {
                            AppModule.PRICE_WATERFALL -> PriceWaterfallCard(
                                viewModel = viewModel,
                                onNavigateToPromo = { onJumpToModule(AppModule.PROMO_BREAKEVEN) },
                                onNavigateToMarginSolver = { onJumpToModule(AppModule.MARGIN_MARKUP) }
                            )
                            AppModule.COMMERCIAL_MIX -> CommercialAnalystCard(
                                viewModel = viewModel,
                                onNavigateToTerms = { onJumpToModule(AppModule.PAYMENT_TERMS) },
                                onNavigateToMarginSolver = { onJumpToModule(AppModule.MARGIN_MARKUP) }
                            )
                            AppModule.MEMORY -> com.example.ui.components.NegotiationMemoryCard(viewModel)
                            AppModule.CONCESSION -> ConcessionCard(viewModel)
                            AppModule.REBATE_TIMING -> RebateTimingCard(viewModel)
                            AppModule.PROMO_BREAKEVEN -> PromoBreakEvenCard(viewModel = viewModel)
                            AppModule.KAM_CORRIDOR -> KamNegotiationCard(
                                viewModel = viewModel,
                                onNavigateToDeal = onNavigateToVault
                            )
                            AppModule.PAYMENT_TERMS -> PaymentTermsCard(viewModel = viewModel)
                            AppModule.CASH_GAP_FACTORING -> CashGapTimelineCard(viewModel = viewModel)
                            AppModule.MULTI_CCY_BASKET -> MultiCurrencyCreditCard(viewModel = viewModel)
                            AppModule.FX_STRESS_ROIC -> Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                                FxStressTestCard(viewModel = viewModel)
                                HurdleRoicGuardrailCard(viewModel = viewModel)
                            }
                            AppModule.COHORT_ROI -> RoiPnlModeler(
                                savedInputs = viewModel.session.contextFields.value,
                                onField = viewModel.session::tag,
                                initialCac = viewModel.cac.value.replace(',', '.').toDoubleOrNull() ?: 0.0,
                                initialLtv = viewModel.ltvMetrics.value.ltv,
                                initialChurn = viewModel.churnRatePct.value,
                                initialArpu = viewModel.arpu.value,
                                initialGrossMarginPct = viewModel.grossMarginPct.value.replace(',', '.').toDoubleOrNull() ?: 0.0,
                                currencySymbol = activeCurrency.symbol,
                                onApplyForecastToPnl = { forecast ->
                                    if (review == null) viewModel.applyRoiPnlForecast(forecast)
                                    else {
                                        val inputs=viewModel.session.contextFields.value
                                        listOf("cac" to viewModel.cac.value,"arpu" to viewModel.arpu.value,
                                            "churn" to viewModel.churnRatePct.value,"grossMargin" to viewModel.grossMarginPct.value,
                                            "ltv" to (viewModel.ltvMetrics.value.ltv?.toString()?:"")).forEach { (k,v) ->
                                            if ("cohort.$k" !in inputs) viewModel.session.tag("cohort.$k",v)
                                        }
                                        review(AppModule.COHORT_ROI, AppModule.PNL_BREAKEVEN)
                                    }
                                },
                                modifier = Modifier.fillMaxWidth()
                            )
                            AppModule.TORNADO -> TornadoSensitivityCard(
                                tornadoResult = tornadoResult,
                                currencySymbol = activeCurrency.symbol,
                                onSelectDeltaPct = { pct -> viewModel.setTornadoDeltaPct(pct) },
                                modifier = Modifier.fillMaxWidth()
                            )
                            AppModule.PLAN_FACT -> PlanFactVarianceCard(viewModel = viewModel)
                            else -> Unit
                        }
                    }
                    item { Spacer(modifier = Modifier.height(20.dp)) }
                }
            }
        }
    }
}
