package com.example.ui.screens

import com.example.data.model.SavedDeal

import com.example.service.accountMetrics
import com.example.service.ExportFormat
import android.app.Activity
import com.example.util.OfflineMode
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.TableChart
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Business
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Gavel
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import com.example.ui.components.ClientNegotiationCard
import com.example.ui.components.DealApprovalScoringCard
import com.example.data.model.PaymentFrequency
import com.example.domain.calculator.summarizeVault
import com.example.ui.i18n.tr
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.ExecutiveBorder
import com.example.ui.theme.ExecutiveCard
import com.example.ui.theme.ExecutiveSurface
import com.example.ui.theme.ExecutiveSurfaceVariant
import com.example.ui.theme.GoldAccent
import com.example.ui.viewmodel.BigDealViewModel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun DealVaultScreen(
    viewModel: BigDealViewModel,
    modifier: Modifier = Modifier,
    onOpen: (SavedDeal) -> Unit = viewModel::loadDeal,
    onSave: () -> Unit = viewModel::saveCurrentDeal
) {
    val context = LocalContext.current
    val savedDeals by viewModel.savedDeals.collectAsState()
    val isSyncing by viewModel.isSyncing.collectAsState()
    val currentUser by viewModel.currentUser.collectAsState()
    val isPrivacyMode by viewModel.isPrivacyModeEnabled.collectAsState()
    val isRememberDraftEnabled by viewModel.isRememberDraftEnabled.collectAsState()

    val currentTitle by viewModel.dealTitle.collectAsState()
    val currentClient by viewModel.clientName.collectAsState()
    val currentDealValue by viewModel.principalAmount.collectAsState()
    val activeCurrency by viewModel.activeCurrency.collectAsState()
    val currencySym = activeCurrency.symbol

    var showSaveDialog by remember { mutableStateOf(false) }
    var saveTitleInput by remember { mutableStateOf(currentTitle) }
    var saveClientInput by remember { mutableStateOf(currentClient) }
    val vaultSubTab by viewModel.vaultSubTabIndex.collectAsState() // 0: Deal Approval & Scoring, 1: Client History, 2: Vault & PDF
    val listState = rememberLazyListState()
    LaunchedEffect(vaultSubTab) {
        listState.scrollToItem(0)
    }

    val dateFmt = remember { SimpleDateFormat("MMM dd, yyyy", Locale.US) }

    LazyColumn(
        state = listState,
        modifier = modifier
            .fillMaxSize()
            .testTag("deal_vault_screen")
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Spacer(modifier = Modifier.height(4.dp))
            val headerTitle = when (vaultSubTab) {
                0 -> tr("DEAL APPROVAL & SCORING", "СОГЛАСОВАНИЕ И СКОРИНГ СДЕЛКИ")
                1 -> tr("CLIENT NEGOTIATION HISTORY", "ИСТОРИЯ ПЕРЕГОВОРОВ ПО КЛИЕНТАМ")
                else -> tr("DEAL VAULT & CLOUD SYNC", "ХРАНИЛИЩЕ СДЕЛОК И ОБЛАЧНАЯ СИНХРОНИЗАЦИЯ")
            }
            val headerDesc = when (vaultSubTab) {
                0 -> tr("Automated Net-Net, margin, cost of deferral, and traffic light risk scoring.", "Автоматический расчет Net-Net, маржи, стоимости отсрочки и светофор рисков.")
                1 -> tr("Agreed terms, rebates, discounts, previous deals, and negotiation rounds.", "Согласованные условия, бонусы, скидки, предыдущие сделки и раунды переговоров.")
                else -> tr("Sync contract models across devices and export professional boardroom-ready PDF proposals.", "Синхронизация моделей контрактов между устройствами и экспорт презентабельных PDF-предложений.")
            }

            Text(
                text = headerTitle,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
                letterSpacing = 1.sp,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = headerDesc,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Spacer(modifier = Modifier.height(10.dp))

            // Sub-tab Navigation Switcher
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                VaultSubTabButton(
                    selected = vaultSubTab == 0,
                    label = tr("Approval &\nScoring", "Согласование\nи скоринг"),
                    icon = Icons.Default.Gavel,
                    onClick = { viewModel.selectVaultSubTab(0) },
                    modifier = Modifier
                        .weight(1.05f)
                        .testTag("vault_subtab_0")
                )
                VaultSubTabButton(
                    selected = vaultSubTab == 1,
                    label = tr("Client\nHistory", "История\nклиентов"),
                    icon = Icons.Default.Business,
                    onClick = { viewModel.selectVaultSubTab(1) },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("vault_subtab_1")
                )
                VaultSubTabButton(
                    selected = vaultSubTab == 2,
                    label = tr("Vault &\nPDF", "Хранилище\nи PDF"),
                    icon = Icons.Default.PictureAsPdf,
                    onClick = { viewModel.selectVaultSubTab(2) },
                    modifier = Modifier
                        .weight(0.95f)
                        .testTag("vault_subtab_2")
                )
            }
        }

        item(key = "network_policy") {
            NetworkPolicyCard(viewModel, currentUser?.uid.orEmpty(), isSyncing)
        }
        if (vaultSubTab == 0) {
            item(key = "subtab_approval") {
                DealApprovalScoringCard(viewModel = viewModel)
                Spacer(modifier = Modifier.height(36.dp))
            }
        } else if (vaultSubTab == 1) {
            item(key = "subtab_clients") {
                ClientNegotiationCard(viewModel = viewModel)
                Spacer(modifier = Modifier.height(36.dp))
            }
        } else {
            // 1. Cloud Sync & Multi-Device Collaboration Card
            item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(ExecutiveCard)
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
                                imageVector = if (currentUser != null) Icons.Default.CloudDone else Icons.Default.Cloud,
                                contentDescription = null,
                                tint = if (currentUser != null) EmeraldPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = tr("MULTI-DEVICE CLOUD SYNC", "ОБЛАЧНАЯ СИНХРОНИЗАЦИЯ FIRESTORE"),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))

                        if (isSyncing) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.primary
                            )
                        } else {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(
                                        if (currentUser != null) EmeraldPrimary.copy(alpha = 0.15f)
                                        else MaterialTheme.colorScheme.surfaceVariant
                                    )
                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                            ) {
                                Text(
                                    text = if (currentUser != null) tr("FIRESTORE SYNC ACTIVE", "СИНХРОНИЗАЦИЯ АКТИВНА") else tr("OFFLINE LOCAL MODE", "ЛОКАЛЬНЫЙ РЕЖИМ"),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (currentUser != null) EmeraldPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 10.sp,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                    }

                    if (OfflineMode.strict) {
                        Text(tr("Cloud sync is off. Save rounds in Negotiation Memory for local storage.",
                            "Синхронизация отключена. Для хранения раундов на телефоне используйте «Память переговоров»."))
                    } else if (currentUser == null) {
                        Text(
                            text = tr(
                                "Connect Google Account to backup deals and access real-time synchronized scenarios across your phone and tablet.",
                                "Подключите Google-аккаунт для резервного копирования и доступа к единым сценариям на телефоне и планшете."
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        Button(
                            onClick = {
                                (context as? Activity)?.let { activity ->
                                    viewModel.signInWithGoogle(activity)
                                }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("btn_google_signin")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Sync,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = tr("Sign in with Google to Sync", "Войти через Google для синхронизации"),
                                fontWeight = FontWeight.Bold,
                                color = Color.Black
                            )
                        }
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = currentUser?.displayName ?: tr("Executive Account", "Аккаунт руководителя"),
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = currentUser?.email ?: "",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))

                            OutlinedButton(
                                onClick = { viewModel.signOut() },
                                shape = RoundedCornerShape(8.dp),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)
                            ) {
                                Text(tr("Sign Out", "Выйти"), fontSize = 11.sp, maxLines = 1, softWrap = false)
                            }
                        }
                    }

                    HorizontalDivider(color = ExecutiveBorder, thickness = 0.5.dp)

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
                                imageVector = Icons.Default.Lock,
                                contentDescription = null,
                                tint = if (isPrivacyMode) EmeraldPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Column {
                                Text(
                                    text = tr("Screen Privacy (FLAG_SECURE)", "Защита экрана (FLAG_SECURE)"),
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = tr("Block screenshots & app-switcher previews", "Блокирует скриншоты и превью в недавних"),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontSize = 10.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Switch(
                            checked = isPrivacyMode,
                            onCheckedChange = { viewModel.setPrivacyMode(it) },
                            modifier = Modifier.testTag("switch_privacy_mode")
                        )
                    }

                    HorizontalDivider(color = ExecutiveBorder, thickness = 0.5.dp)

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
                                imageVector = Icons.Default.History,
                                contentDescription = null,
                                tint = if (isRememberDraftEnabled) EmeraldPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Column {
                                Text(
                                    text = tr("Remember Last Session", "Запоминать последние данные"),
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = tr(
                                        "Auto-save & restore all inputs for meetings",
                                        "Автосохранение расчётов к следующей встрече"
                                    ),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontSize = 10.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Switch(
                            checked = isRememberDraftEnabled,
                            onCheckedChange = { viewModel.setRememberDraftEnabled(it) },
                            modifier = Modifier.testTag("switch_remember_draft")
                        )
                    }
                }
            }
        }

        // 2. Export as PDF Proposal Card
        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(ExecutiveCard)
                    .border(1.5.dp, EmeraldPrimary.copy(alpha = 0.6f), RoundedCornerShape(14.dp))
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
                                imageVector = Icons.Default.PictureAsPdf,
                                contentDescription = null,
                                tint = EmeraldPrimary,
                                modifier = Modifier.size(22.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = tr("EXECUTIVE PROPOSAL EXPORT", "ЭКСПОРТ КОММЕРЧЕСКОГО ПРЕДЛОЖЕНИЯ"),
                                style = MaterialTheme.typography.labelSmall,
                                color = EmeraldPrimary,
                                fontWeight = FontWeight.Bold,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                            shape = RoundedCornerShape(6.dp)
                        ) {
                            Text(
                                text = "A4 Vector PDF",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontSize = 10.sp,
                                maxLines = 1,
                                softWrap = false,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
                            )
                        }
                    }

                    Column {
                        Text(
                            text = currentTitle,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "${tr("Account", "Клиент")}: $currentClient  |  ${tr("Contract", "Контракт")}: ${viewModel.formatCurrency(currentDealValue.toDoubleOrNull() ?: 0.0)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Button(
                            onClick = { viewModel.requestExport(ExportFormat.PDF) },
                            colors = ButtonDefaults.buttonColors(containerColor = EmeraldPrimary),
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                            modifier = Modifier
                                .weight(1.25f)
                                .heightIn(min = 48.dp)
                                .testTag("btn_export_pdf")
                        ) {
                            Icon(
                                imageVector = Icons.Default.PictureAsPdf,
                                contentDescription = null,
                                tint = Color.Black,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = tr("Export PDF", "Экспорт PDF"),
                                color = Color.Black,
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp,
                                lineHeight = 15.sp,
                                maxLines = 2
                            )
                        }

                        OutlinedButton(
                            onClick = {
                                saveTitleInput = currentTitle
                                saveClientInput = currentClient
                                showSaveDialog = true
                            },
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("btn_save_scenario")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Save,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = tr("Save Model", "Сохранить"),
                                fontSize = 12.sp,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    OutlinedButton(
                        onClick = { viewModel.requestExport(ExportFormat.CSV) },
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("btn_export_deal_csv")
                    ) {
                        Icon(
                            imageVector = Icons.Default.TableChart,
                            contentDescription = null,
                            tint = ElectricCyan,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = tr("Export Financial Model (CSV / Excel)", "Экспорт финансовой модели (CSV / Excel)"),
                            color = MaterialTheme.colorScheme.onSurface,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }
        }

        // 2b. LinkedIn Executive Product Flyer (Marketing & Outreach One-Pager)
        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(
                        Brush.linearGradient(
                            listOf(
                                Color(0xFF0F172A),
                                Color(0xFF1E293B)
                            )
                        )
                    )
                    .border(1.5.dp, ElectricCyan.copy(alpha = 0.5f), RoundedCornerShape(14.dp))
                    .padding(16.dp)
                    .testTag("linkedin_flyer_card")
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
                                imageVector = Icons.Default.Campaign,
                                contentDescription = null,
                                tint = ElectricCyan,
                                modifier = Modifier.size(22.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = tr("LINKEDIN PRODUCT FLYER", "РЕКЛАМНАЯ ЛИСТОВКА LINKEDIN"),
                                style = MaterialTheme.typography.labelSmall,
                                color = ElectricCyan,
                                fontWeight = FontWeight.Bold,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(ElectricCyan.copy(alpha = 0.15f))
                                .padding(horizontal = 8.dp, vertical = 3.dp)
                        ) {
                            Text(
                                text = tr("ONE-PAGER PDF", "ПДФ ЛИСТОВКА"),
                                style = MaterialTheme.typography.labelSmall,
                                color = ElectricCyan,
                                fontWeight = FontWeight.Bold,
                                fontSize = 10.sp,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }

                    Column {
                        Text(
                            text = tr("NotaBigDeal Executive Workstation — Killer Features", "NotaBigDeal: Обзор ключевых модулей и киллер-фич"),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                        Text(
                            text = tr(
                                "English A4 executive overview detailing 6 modules, CFO ROI metrics, and killer features for outreach on LinkedIn to CFOs, Commercial Directors, and Enterprise KAMs.",
                                "Презентабельная листовка на английском с описанием 6 модулей, финансовой выгоды и киллер-фич для рассылки финдиректорам и коммерческим лидерам в LinkedIn."
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = Color(0xFFCBD5E1)
                        )
                    }

                    Button(
                        onClick = { viewModel.exportProductFlyerPdf(context) },
                        colors = ButtonDefaults.buttonColors(containerColor = ElectricCyan),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("btn_export_linkedin_flyer")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Share,
                            contentDescription = null,
                            tint = Color.Black,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = tr("Export & Share LinkedIn Flyer (PDF)", "Экспорт листовки для LinkedIn (PDF)"),
                            color = Color.Black,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp
                        )
                    }
                }
            }
        }

        // 3. Saved Deal Scenarios List
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "${tr("SAVED DEAL SCENARIOS", "СОХРАНЕННЫЕ СДЕЛКИ")} (${savedDeals.size})",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f)
                )

                if (savedDeals.isNotEmpty()) {
                    Spacer(modifier = Modifier.width(8.dp))
                    TextButton(
                        onClick = { viewModel.requestExport(ExportFormat.REGISTRY) },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                        modifier = Modifier.testTag("btn_export_registry_csv")
                    ) {
                        Icon(
                            imageVector = Icons.Default.TableChart,
                            contentDescription = null,
                            tint = ElectricCyan,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = tr("Export CSV Registry", "Выгрузить реестр в CSV"),
                            color = ElectricCyan,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }
        }

        if (savedDeals.isNotEmpty()) {
            items(summarizeVault(savedDeals)) { summary ->

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(ExecutiveCard)
                        .padding(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1.2f)) {
                            Text(
                                text = tr("TOTAL BY CURRENCY", "СУММА ПО ВАЛЮТЕ"),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontSize = 10.sp
                            )
                            Text(
                                text = String.format(Locale.US, "%,.2f %s", summary.total, summary.currency),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Black,
                                color = EmeraldPrimary,
                                softWrap = false,
                                maxLines = 1
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Column(
                            modifier = Modifier.weight(0.8f),
                            horizontalAlignment = Alignment.End
                        ) {
                            Text(
                                text = tr("AVG PER DEAL", "СРЕДНЯЯ ПО СДЕЛКАМ"),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontSize = 10.sp,
                                textAlign = androidx.compose.ui.text.style.TextAlign.End
                            )
                            Text(
                                text = "${summary.averageMargin}%",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = GoldAccent,
                                softWrap = false,
                                maxLines = 1,
                                textAlign = androidx.compose.ui.text.style.TextAlign.End
                            )
                        }
                    }
                }
            }
        } else {
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(ExecutiveSurface)
                        .border(1.dp, ExecutiveBorder, RoundedCornerShape(14.dp))
                        .padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.FolderOpen,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                            modifier = Modifier.size(40.dp)
                        )
                        Text(
                            text = tr("No Saved Deal Scenarios", "Нет сохраненных сделок"),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = tr(
                                "Configure terms in any calculator tab and tap 'Save Model' above to keep records.",
                                "Настройте параметры в любом калькуляторе и нажмите 'Сохранить' выше."
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center
                        )
                    }
                }
            }
        }

        items(savedDeals, key = { it.id }) { deal ->
            val freqAbbr = when (deal.frequency) {
                PaymentFrequency.WEEKLY -> tr("wk", "нед")
                PaymentFrequency.BIWEEKLY -> tr("2-wk", "2нед")
                PaymentFrequency.MONTHLY -> tr("mo", "мес")
                PaymentFrequency.QUARTERLY -> tr("qtr", "кв")
                PaymentFrequency.ANNUALLY -> tr("yr", "год")
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(ExecutiveSurface)
                    .border(1.dp, ExecutiveBorder, RoundedCornerShape(12.dp))
                    .clickable { onOpen(deal) }
                    .padding(14.dp)
                    .testTag("deal_item_${deal.id}")
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Top
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = deal.title,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "${deal.clientName} • ${dateFmt.format(Date(deal.updatedAt))}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        IconButton(
                            onClick = { viewModel.deleteDeal(deal.id) },
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Delete,
                                contentDescription = "Delete deal",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }

                    HorizontalDivider(color = ExecutiveBorder, thickness = 1.dp)

                    val accountLine = remember(deal) { deal.accountMetrics()?.summary(deal.currencyCode).orEmpty() }
                    if (accountLine.isNotEmpty()) {
                        Text(accountLine, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.fillMaxWidth().testTag("vault_account_metrics"))
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1.1f)) {
                            Text(tr("VALUE", "СУММА"), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(String.format(Locale.US, "%,.2f %s", deal.dealValue, deal.currencyCode), style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Bold, color = EmeraldPrimary, softWrap = false, maxLines = 1)
                        }
                        Column(modifier = Modifier.weight(1.3f)) {
                            Text(tr("FIRST PAYMENT", "ПЕРВЫЙ ПЛАТЁЖ"), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text("${String.format(Locale.US, "%,.2f %s", deal.periodicPayment, deal.currencyCode)} / $freqAbbr", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface, softWrap = false, maxLines = 1)
                        }
                        Column(modifier = Modifier.weight(0.7f)) {
                            Text(tr("MARGIN", "МАРЖА"), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text("${deal.marginPct}%", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold, color = GoldAccent, softWrap = false, maxLines = 1)
                        }
                        Column(modifier = Modifier.weight(0.9f), horizontalAlignment = Alignment.End) {
                            Text(tr("TAP TO LOAD", "ОТКРЫТЬ"), style = MaterialTheme.typography.labelSmall, color = ElectricCyan, fontWeight = FontWeight.Bold, textAlign = androidx.compose.ui.text.style.TextAlign.End, softWrap = false, maxLines = 1)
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

    // Save Model Dialog
    if (showSaveDialog) {
        AlertDialog(
            onDismissRequest = { showSaveDialog = false },
            title = { Text(tr("Save Deal Scenario", "Сохранить сценарий сделки"), fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = saveTitleInput,
                        onValueChange = { saveTitleInput = it },
                        label = { Text(tr("Deal Title", "Название сделки")) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = saveClientInput,
                        onValueChange = { saveClientInput = it },
                        label = { Text(tr("Client / Account Name", "Клиент / Контрагент")) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.dealTitle.value = saveTitleInput
                        viewModel.session.useClient(saveClientInput)
                        onSave()
                        showSaveDialog = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = EmeraldPrimary)
                ) {
                    Text(if (OfflineMode.strict || currentUser == null) tr("Save locally", "Сохранить локально") else tr("Save & Sync", "Сохранить и синхр."), color = Color.Black, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showSaveDialog = false }) {
                    Text(tr("Cancel", "Отмена"))
                }
            }
        )
    }
}

@Composable
private fun VaultSubTabButton(
    selected: Boolean,
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        color = if (selected) MaterialTheme.colorScheme.primary else ExecutiveCard,
        shape = RoundedCornerShape(10.dp),
        border = androidx.compose.foundation.BorderStroke(
            width = 1.dp,
            color = if (selected) MaterialTheme.colorScheme.primary else ExecutiveBorder
        ),
        modifier = modifier.heightIn(min = 48.dp)
    ) {
        Row(
            modifier = Modifier.padding(vertical = 8.dp, horizontal = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected) Color.Black else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(15.dp)
            )
            Spacer(modifier = Modifier.width(5.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                fontSize = 10.5.sp,
                lineHeight = 13.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                color = if (selected) Color.Black else MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun NetworkPolicyCard(vm: BigDealViewModel, owner: String, syncing: Boolean) {
    val context = LocalContext.current
    var pending by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    val strict = OfflineMode.strict
    Column {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(tr("Strict offline", "Строгий офлайн"), Modifier.weight(1f), fontWeight = FontWeight.Bold)
            Switch(checked = strict, enabled = !syncing && context is Activity,
                onCheckedChange = { pending = true }, modifier = Modifier.testTag("strict_offline"))
        }
        Text(if (strict) tr("Local calculations only. No sync, online rates, cloud AI or OCR.",
            "Только локальные расчёты. Синхронизация, онлайн-ставки, курсы, облачный ИИ и OCR отключены.")
            else tr("Enable before a meeting to disable network services.",
                "Включите перед встречей, чтобы отключить сетевые функции."), style = MaterialTheme.typography.bodySmall)
        if (failed) Text(tr("Could not save setting", "Не удалось сохранить настройку"), color = MaterialTheme.colorScheme.error)
    }
    if (pending) AlertDialog(
        onDismissRequest = { pending = false },
        title = { Text(if (strict) tr("Allow online services?", "Разрешить сетевые функции?")
            else tr("Switch to strict offline?", "Включить строгий офлайн?")) },
        text = { Text(tr("The app will close. Reopen it to apply the change. Save your rounds first. Unsaved data may be lost. Sync can resume when you return online.",
            "Приложение закроется. Откройте его снова для смены режима. Сначала сохраните раунды. Несохранённые данные могут быть потеряны. При возврате в обычный режим синхронизация может возобновиться.")) },
        confirmButton = {
            TextButton(enabled = !syncing, onClick = {
                vm.saveDraftNow()
                pending = false
                if (OfflineMode.nextLaunch(context, !strict, owner)) {
                    (context as Activity).finishAndRemoveTask()
                    // Dispose of live SDK threads and sockets before starting a new policy.
                    android.os.Process.killProcess(android.os.Process.myPid())
                } else failed = true
            }) { Text(tr("Apply and close", "Применить и закрыть")) }
        },
        dismissButton = { TextButton(onClick = { pending = false }) { Text(tr("Cancel", "Отмена")) } }
    )
}
