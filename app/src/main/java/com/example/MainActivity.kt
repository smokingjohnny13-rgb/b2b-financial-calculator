// SPDX-License-Identifier: AGPL-3.0-or-later
// Copyright (C) 2026 NotaBigDeal (www.linkedin.com/in/snitkor) — Dual-Licensed: AGPLv3 or Commercial
package com.example

import com.example.ui.components.ExportDialog
import com.example.service.ExportFormat
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Assessment
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.Functions
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.Percent
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.TableChart
import androidx.compose.material.icons.filled.Translate
import com.example.ui.components.AiAuditUiState
import com.example.ui.components.AiDealAuditDialog
import com.example.ui.components.CommercialOcrDialog
import com.example.ui.components.FinancialFormulaDialog
import com.example.util.configureAppCheck
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.material3.Surface
import com.example.ui.i18n.AppLanguage
import com.example.ui.i18n.LocalAppLanguage
import com.example.ui.i18n.tr
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.di.AppContainer
import com.example.ui.components.CurrencySelectionDialog
import com.example.ui.components.KamOnePagerDialog
import com.example.ui.screens.AppModule
import com.example.ui.screens.DealModuleCategory
import com.example.ui.screens.DealVaultScreen
import com.example.ui.screens.ModulesHubScreen
import com.example.ui.theme.BigDealTheme
import com.example.ui.theme.CyanInk
import com.example.ui.theme.EmeraldInk
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.ExecutiveBorder
import com.example.ui.theme.ExecutiveMidnight
import com.example.ui.theme.ExecutiveSurface
import com.example.ui.theme.ExecutiveSurfaceVariant
import com.example.ui.theme.GoldAccent
import com.example.ui.theme.GoldInk
import com.example.ui.viewmodel.BigDealViewModel

enum class NavigationTab(val label: String, val icon: ImageVector) {
    PRICING("Pricing", Icons.Default.Percent),
    FINANCE("Finance", Icons.Default.Payments),
    ANALYTICS("Import & P&L", Icons.Default.Assessment),
    VAULT("Vault", Icons.Default.PictureAsPdf)
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Configure App Check with launch intent before any UI or Firebase operations
        com.example.util.OfflineMode.load(this)
        if (!com.example.util.OfflineMode.strict) configureAppCheck(this, intent)
        enableEdgeToEdge()

        val appContainer = AppContainer(applicationContext)

        setContent {
            val viewModel: BigDealViewModel = viewModel {
                appContainer.createBigDealViewModel()
            }
            val isDarkTheme by viewModel.isDarkTheme.collectAsState()
            val isPrivacyMode by viewModel.isPrivacyModeEnabled.collectAsState()

            LaunchedEffect(isPrivacyMode) {
                if (isPrivacyMode) {
                    window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
                } else {
                    window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
                }
            }

            BigDealTheme(darkTheme = isDarkTheme) {
                val snackbarHostState = remember { SnackbarHostState() }

                LaunchedEffect(Unit) {
                    viewModel.userMessage.collect { message ->
                        snackbarHostState.showSnackbar(message)
                    }
                }

                BigDealAppRoot(
                    viewModel = viewModel,
                    snackbarHostState = snackbarHostState
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BigDealAppRoot(
    viewModel: BigDealViewModel,
    snackbarHostState: SnackbarHostState
) {
    val selectedTab by viewModel.selectedTabIndex.collectAsState()
    var activeModuleName by rememberSaveable { mutableStateOf<String?>(null) }
    val activeModule = remember(activeModuleName) {
        activeModuleName?.let { name -> AppModule.entries.find { it.name == name } }
    }
    var showCurrencyDialog by remember { mutableStateOf(false) }
    var showAiAuditDialog by remember { mutableStateOf(false) }
    var showFormulaGlossary by remember { mutableStateOf(false) }
    var showPdfExportMenu by remember { mutableStateOf(false) }
    var showMoreToolsMenu by remember { mutableStateOf(false) }
    var showBatchVolumeDialog by remember { mutableStateOf(false) }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, viewModel) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                viewModel.saveDraftNow()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val activeCurrency by viewModel.activeCurrency.collectAsState()
    val tabs = NavigationTab.values()
    val activeDealTitle by viewModel.dealTitle.collectAsState()
    val activeClientName by viewModel.clientName.collectAsState()
    val batchVolume by viewModel.dealApprovalVolumeUnits.collectAsState()
    val context = LocalContext.current

    val currentLanguage by viewModel.appLanguage.collectAsState()
    val isDarkTheme by viewModel.isDarkTheme.collectAsState()
    val showKamOnePager by viewModel.showKamOnePagerDialog.collectAsState()
    val aiAuditState by viewModel.aiAuditState.collectAsState()

    if (showBatchVolumeDialog) {
        var volInput by remember(batchVolume) { mutableStateOf(batchVolume) }
        AlertDialog(
            onDismissRequest = { showBatchVolumeDialog = false },
            containerColor = ExecutiveSurface,
            title = {
                Text(
                    text = tr("Batch / Contract Volume (pcs)", "Объём партии / контракта (шт)"),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = tr(
                            "Used to scale per-unit costs & prices (FOB, Waterfall, KAM) into total contract P&L, Financing, and Scoring.",
                            "Используется для пересчёта цен за единицу (FOB, Водопад, КАМ) в общую сумму контракта, P&L и скоринг."
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = volInput,
                        onValueChange = { volInput = it.filter { ch -> ch.isDigit() } },
                        singleLine = true,
                        label = { Text(tr("Units (pcs)", "Количество (шт)")) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("batch_volume_input")
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.updateBatchVolume(volInput)
                        showBatchVolumeDialog = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = EmeraldPrimary),
                    modifier = Modifier.testTag("btn_save_batch_volume")
                ) {
                    Text(
                        text = tr("Apply", "Применить"),
                        color = if (isDarkTheme) Color(0xFF052419) else Color.White,
                        fontWeight = FontWeight.Bold
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { showBatchVolumeDialog = false }) {
                    Text(tr("Cancel", "Отмена"))
                }
            }
        )
    }

    if (showCurrencyDialog) {
        CurrencySelectionDialog(
            viewModel = viewModel,
            onDismissRequest = { showCurrencyDialog = false }
        )
    }

    if (showKamOnePager) {
        KamOnePagerDialog(
            viewModel = viewModel,
            onDismissRequest = { viewModel.toggleKamOnePager(false) }
        )
    }

    if (showAiAuditDialog) {
        AiDealAuditDialog(
            state = aiAuditState,
            onAuditRequest = { viewModel.runExpressAudit() },
            onLocalAuditRequest = { viewModel.runLocalAudit() },
            onDismissRequest = { showAiAuditDialog = false }
        )
    }

    if (showFormulaGlossary) {
        FinancialFormulaDialog(
            onDismissRequest = { showFormulaGlossary = false }
        )
    }

    val isOcrDialogOpen by viewModel.isOcrDialogOpen.collectAsState()
    if (isOcrDialogOpen) {
        CommercialOcrDialog(
            viewModel = viewModel,
            onDismiss = { viewModel.closeOcrDialog() }
        )
    }

    CompositionLocalProvider(LocalAppLanguage provides currentLanguage) {
        ExportDialog(viewModel)
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = ExecutiveMidnight,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            topBar = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(ExecutiveMidnight)
                        .windowInsetsPadding(WindowInsets.statusBars)
                ) {
                    TopAppBar(
                        title = {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(34.dp)
                                        .clip(RoundedCornerShape(9.dp))
                                        .background(
                                            Brush.linearGradient(
                                                listOf(EmeraldPrimary, Color(0xFF059669))
                                            )
                                        ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = "NBD",
                                        fontWeight = FontWeight.Black,
                                        fontSize = 11.sp,
                                        color = Color.Black
                                    )
                                }

                                Column {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = "NotaBigDeal",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Spacer(modifier = Modifier.size(4.dp))
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(4.dp))
                                            .background(EmeraldPrimary.copy(alpha = 0.16f))
                                            .padding(horizontal = 4.dp, vertical = 1.dp)
                                    ) {
                                        Text(
                                            text = if (com.example.util.OfflineMode.strict) "OFFLINE" else "PRO",
                                            fontSize = 9.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            color = EmeraldInk
                                        )
                                    }
                                }
                                Text(
                                    text = tr("B2B Commercial Deal Desk", "B2B Калькулятор сделок"),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontSize = 10.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    },
                    actions = {
                        // AI Express Risk Audit Button
                        Button(
                            onClick = {
                                showAiAuditDialog = true
                                if (aiAuditState is AiAuditUiState.Idle) {
                                    viewModel.runExpressAudit()
                                }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = GoldAccent.copy(alpha = 0.16f)),
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 9.dp, vertical = 6.dp),
                            modifier = Modifier.testTag("action_express_audit")
                        ) {
                            Icon(
                                imageVector = Icons.Default.AutoAwesome,
                                contentDescription = null,
                                tint = GoldInk,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = tr("AI", "AI"),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = GoldInk
                            )
                        }

                        Spacer(modifier = Modifier.width(4.dp))

                        // Currency Selector Button
                        Button(
                            onClick = { showCurrencyDialog = true },
                            colors = ButtonDefaults.buttonColors(containerColor = ExecutiveSurfaceVariant),
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 9.dp, vertical = 6.dp),
                            modifier = Modifier.testTag("action_select_currency")
                        ) {
                            Text(
                                text = "${activeCurrency.symbol} ${activeCurrency.code}",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = EmeraldInk
                            )
                        }

                        // Quick PDF / CSV Export Menu
                        Box {
                            IconButton(
                                onClick = { showPdfExportMenu = true },
                                modifier = Modifier.testTag("action_export_pdf")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.PictureAsPdf,
                                    contentDescription = tr("Export PDF Documents", "Экспорт документов в PDF"),
                                    tint = EmeraldInk
                                )
                            }

                            DropdownMenu(
                                expanded = showPdfExportMenu,
                                onDismissRequest = { showPdfExportMenu = false },
                                modifier = Modifier.background(ExecutiveSurface)
                            ) {
                                DropdownMenuItem(
                                    text = {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Icon(
                                                imageVector = Icons.Default.PictureAsPdf,
                                                contentDescription = null,
                                                tint = EmeraldInk,
                                                modifier = Modifier.size(18.dp)
                                            )
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Column {
                                                Text(
                                                    text = tr("Executive Proposal (PDF)", "Коммерческое предложение (PDF)"),
                                                    fontWeight = FontWeight.Bold,
                                                    fontSize = 13.sp,
                                                    color = MaterialTheme.colorScheme.onSurface
                                                )
                                                Text(
                                                    text = tr("Deal financial model & metrics", "Финансовая модель текущей сделки"),
                                                    fontSize = 10.sp,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        }
                                    },
                                    onClick = {
                                        showPdfExportMenu = false
                                        viewModel.requestExport(ExportFormat.PDF)
                                    }
                                )

                                DropdownMenuItem(
                                    text = {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Icon(
                                                imageVector = Icons.Default.Campaign,
                                                contentDescription = null,
                                                tint = CyanInk,
                                                modifier = Modifier.size(18.dp)
                                            )
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Column {
                                                Text(
                                                    text = tr("LinkedIn Product Flyer (PDF)", "Рекламная листовка LinkedIn (PDF)"),
                                                    fontWeight = FontWeight.Bold,
                                                    fontSize = 13.sp,
                                                    color = MaterialTheme.colorScheme.onSurface
                                                )
                                                Text(
                                                    text = tr("Executive modules & capabilities overview", "Обзор модулей и возможностей"),
                                                    fontSize = 10.sp,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        }
                                    },
                                    onClick = {
                                        showPdfExportMenu = false
                                        viewModel.exportProductFlyerPdf(context)
                                    }
                                )

                                DropdownMenuItem(
                                    text = {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Icon(
                                                imageVector = Icons.Default.TableChart,
                                                contentDescription = null,
                                                tint = CyanInk,
                                                modifier = Modifier.size(18.dp)
                                            )
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Column {
                                                Text(
                                                    text = tr("Financial Model (CSV / Excel)", "Финансовая модель (CSV / Excel)"),
                                                    fontWeight = FontWeight.Bold,
                                                    fontSize = 13.sp,
                                                    color = MaterialTheme.colorScheme.onSurface
                                                )
                                                Text(
                                                    text = tr("Compatible with MS Excel & Sheets", "Открывается в MS Excel и Таблицах"),
                                                    fontSize = 10.sp,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        }
                                    },
                                    onClick = {
                                        showPdfExportMenu = false
                                        viewModel.requestExport(ExportFormat.CSV)
                                    }
                                )
                            }
                        }

                        // Overflow Tools Menu (48dp accessible touch target)
                        Box {
                            IconButton(
                                onClick = { showMoreToolsMenu = true },
                                modifier = Modifier.testTag("action_more_tools")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.MoreVert,
                                    contentDescription = tr("Workspace tools & settings", "Инструменты и настройки"),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }

                            DropdownMenu(
                                expanded = showMoreToolsMenu,
                                onDismissRequest = { showMoreToolsMenu = false },
                                modifier = Modifier.background(ExecutiveSurface)
                            ) {
                                DropdownMenuItem(
                                    leadingIcon = {
                                        Icon(Icons.Default.Bolt, contentDescription = null, tint = EmeraldInk)
                                    },
                                    text = {
                                        Text(tr("KAM One-Pager", "КАМ-шпаргалка (One-Pager)"), fontWeight = FontWeight.SemiBold)
                                    },
                                    onClick = {
                                        showMoreToolsMenu = false
                                        viewModel.toggleKamOnePager(true)
                                    },
                                    modifier = Modifier.testTag("action_kam_one_pager")
                                )
                                if (!com.example.util.OfflineMode.strict) DropdownMenuItem(
                                    leadingIcon = {
                                        Icon(Icons.Default.DocumentScanner, contentDescription = null, tint = CyanInk)
                                    },
                                    text = {
                                        Text(tr("OCR Document Scanner", "OCR Скан накладной"), fontWeight = FontWeight.SemiBold)
                                    },
                                    onClick = {
                                        showMoreToolsMenu = false
                                        viewModel.openOcrDialog()
                                    },
                                    modifier = Modifier.testTag("action_open_ocr")
                                )
                                DropdownMenuItem(
                                    leadingIcon = {
                                        Icon(Icons.Default.Functions, contentDescription = null, tint = CyanInk)
                                    },
                                    text = {
                                        Text(tr("Formulas & Playbook (∑)", "Справочник формул (∑)"), fontWeight = FontWeight.SemiBold)
                                    },
                                    onClick = {
                                        showMoreToolsMenu = false
                                        showFormulaGlossary = true
                                    },
                                    modifier = Modifier.testTag("action_open_formulas")
                                )

                                HorizontalDivider(color = ExecutiveBorder)

                                DropdownMenuItem(
                                    leadingIcon = {
                                        Icon(Icons.Default.Translate, contentDescription = null, tint = CyanInk)
                                    },
                                    text = {
                                        Text(
                                            tr(
                                                "Language: ${if (currentLanguage == AppLanguage.EN) "English" else "Русский"}",
                                                "Язык: ${if (currentLanguage == AppLanguage.EN) "English" else "Русский"}"
                                            ),
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    },
                                    onClick = {
                                        showMoreToolsMenu = false
                                        viewModel.toggleLanguage()
                                    },
                                    modifier = Modifier.testTag("action_toggle_language")
                                )
                                DropdownMenuItem(
                                    leadingIcon = {
                                        Icon(
                                            imageVector = if (isDarkTheme) Icons.Default.LightMode else Icons.Default.DarkMode,
                                            contentDescription = null,
                                            tint = GoldInk
                                        )
                                    },
                                    text = {
                                        Text(
                                            if (isDarkTheme) {
                                                tr("Switch to Daylight Paper", "Светлая тема (Alabaster)")
                                            } else {
                                                tr("Switch to Obsidian Dark", "Тёмная тема (Obsidian)")
                                            },
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    },
                                    onClick = {
                                        showMoreToolsMenu = false
                                        viewModel.toggleTheme()
                                    },
                                    modifier = Modifier.testTag("action_toggle_theme")
                                )
                            }
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = ExecutiveMidnight
                    )
                )

                // Active Deal Context Banner Strip
                val activeDeal = activeDealTitle.ifBlank { tr("Untitled Deal", "Без названия") }
                val activeClient = activeClientName.ifBlank { tr("No Client", "Без клиента") }

                Surface(
                    color = ExecutiveSurface.copy(alpha = 0.9f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(width = 0.5.dp, color = ExecutiveBorder)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Payments,
                                contentDescription = null,
                                tint = CyanInk,
                                modifier = Modifier.size(13.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "$activeDeal • $activeClient",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Surface(
                                onClick = { showBatchVolumeDialog = true },
                                color = ExecutiveSurfaceVariant,
                                shape = RoundedCornerShape(6.dp),
                                modifier = Modifier.testTag("strip_batch_volume")
                            ) {
                                Text(
                                    text = "×${batchVolume.ifBlank { "0" }} ${tr("pcs", "шт")} ✎",
                                    fontSize = 10.sp,
                                    color = CyanInk,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                                )
                            }
                            Surface(
                                onClick = { viewModel.toggleKamOnePager(true) },
                                color = EmeraldPrimary.copy(alpha = 0.14f),
                                shape = RoundedCornerShape(6.dp),
                                modifier = Modifier.testTag("strip_kam_one_pager")
                            ) {
                                Text(
                                    text = "⚡ ${tr("KAM", "КАМ")}",
                                    fontSize = 10.sp,
                                    color = EmeraldInk,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                                )
                            }
                            Surface(
                                onClick = { viewModel.selectTab(3) },
                                color = ExecutiveSurfaceVariant,
                                shape = RoundedCornerShape(6.dp),
                                modifier = Modifier.testTag("strip_open_vault")
                            ) {
                                Text(
                                    text = tr("Vault ➔", "Сделки ➔"),
                                    fontSize = 10.sp,
                                    color = EmeraldInk,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                                )
                            }
                        }
                    }
                }
            }
        },
        bottomBar = {
            NavigationBar(
                containerColor = ExecutiveSurface,
                contentColor = MaterialTheme.colorScheme.primary,
                tonalElevation = 8.dp,
                modifier = Modifier
                    .border(width = 0.5.dp, color = ExecutiveBorder)
                    .windowInsetsPadding(WindowInsets.navigationBars)
                    .testTag("main_navigation_bar")
            ) {
                tabs.forEachIndexed { index, tab ->
                    val selected = selectedTab == index
                    val tabLabel = when (tab) {
                        NavigationTab.PRICING -> tr("Pricing", "Цены")
                        NavigationTab.FINANCE -> tr("Finance", "Финансы")
                        NavigationTab.ANALYTICS -> tr("P&L & FOB", "Импорт/P&L")
                        NavigationTab.VAULT -> tr("Vault", "Сделки")
                    }
                    NavigationBarItem(
                        selected = selected,
                        onClick = {
                            activeModuleName = null
                            if (selectedTab != index) {
                                viewModel.selectTab(index)
                            }
                        },
                        icon = {
                            Icon(
                                imageVector = tab.icon,
                                contentDescription = tabLabel
                            )
                        },
                        label = {
                            Text(
                                text = tabLabel,
                                fontSize = 11.sp,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                maxLines = 1,
                                softWrap = false
                            )
                        },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = if (isDarkTheme) Color(0xFF052419) else Color.White,
                            selectedTextColor = EmeraldInk,
                            indicatorColor = EmeraldPrimary,
                            unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                        ),
                        modifier = Modifier.testTag("nav_tab_${tab.name.lowercase()}")
                    )
                }
            }
        }
    ) { innerPadding ->
        val jumpToModule: (AppModule) -> Unit = { target ->
            val targetTab = when (target.category) {
                DealModuleCategory.PRICING -> 0
                DealModuleCategory.FINANCE -> 1
                DealModuleCategory.ANALYTICS -> 2
            }
            activeModuleName = target.name
            viewModel.selectTab(targetTab)
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            Crossfade(targetState = selectedTab, label = "ScreenTransition") { tabIndex ->
                when (tabIndex) {
                    0 -> ModulesHubScreen(
                        domainCategory = DealModuleCategory.PRICING,
                        viewModel = viewModel,
                        activeModule = activeModule,
                        onSelectModule = { activeModuleName = it?.name },
                        onJumpToModule = jumpToModule,
                        onNavigateToVault = { viewModel.navigateToDealScoring() }
                    )
                    1 -> ModulesHubScreen(
                        domainCategory = DealModuleCategory.FINANCE,
                        viewModel = viewModel,
                        activeModule = activeModule,
                        onSelectModule = { activeModuleName = it?.name },
                        onJumpToModule = jumpToModule,
                        onNavigateToVault = { viewModel.navigateToDealScoring() }
                    )
                    2 -> ModulesHubScreen(
                        domainCategory = DealModuleCategory.ANALYTICS,
                        viewModel = viewModel,
                        activeModule = activeModule,
                        onSelectModule = { activeModuleName = it?.name },
                        onJumpToModule = jumpToModule,
                        onNavigateToVault = { viewModel.navigateToDealScoring() }
                    )
                    3 -> DealVaultScreen(viewModel = viewModel)
                }
            }
        }
    }
    }
}
