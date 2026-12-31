package com.example.ui.viewmodel

import android.content.Context
import android.graphics.Bitmap
import com.example.data.ai.AiDealRiskAuditor
import com.example.data.ai.CommercialOcrScanner
import com.example.data.ai.OcrExtractedDealData
import com.example.data.model.MarginMarkupState
import com.example.domain.calculator.CashGapResult
import com.example.domain.calculator.PaymentTermsResult
import com.example.domain.calculator.PriceWaterfallResult
import com.example.domain.calculator.PromoBreakEvenResult
import com.example.service.PdfExportService
import com.example.ui.components.AiAuditUiState
import com.example.ui.i18n.AppLanguage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Delegate for AI Express Risk Audit, Commercial OCR Scanning,
 * and PDF / CSV document exports.
 */
class AiAndExportDelegate(
    private val scope: CoroutineScope,
    private val session: DealSessionState,
    private val aiRiskAuditor: AiDealRiskAuditor,
    private val commercialOcrScanner: CommercialOcrScanner
) {
    private val _aiAuditState = MutableStateFlow<AiAuditUiState>(AiAuditUiState.Idle)
    val aiAuditState: StateFlow<AiAuditUiState> = _aiAuditState.asStateFlow()

    val isOcrScanning = MutableStateFlow(false)
    val ocrScanResult = MutableStateFlow<OcrExtractedDealData?>(null)
    val ocrError = MutableStateFlow<String?>(null)
    val isOcrDialogOpen = MutableStateFlow(false)

    fun resetAiAuditState() {
        _aiAuditState.value = AiAuditUiState.Idle
    }

    fun runExpressAudit(
        margin: MarginMarkupState,
        waterfall: PriceWaterfallResult,
        terms: PaymentTermsResult,
        cashGap: CashGapResult,
        promo: PromoBreakEvenResult,
        forceLocal: Boolean = false
    ) {
        scope.launch {
            _aiAuditState.value = AiAuditUiState.Loading
            val isRu = session.appLanguage.value == AppLanguage.RU
            val result = aiRiskAuditor.auditDeal(
                dealTitle = session.dealTitle.value,
                clientName = session.clientName.value,
                currency = session.activeCurrency.value.code,
                costPrice = margin.cost,
                sellingPrice = margin.sellingPrice,
                grossMarginPct = margin.marginPct,
                netNetPrice = waterfall.netNetPrice,
                netNetMarginPct = waterfall.supplierMarginPct,
                paymentTermsDays = terms.paymentDays,
                financingCostPct = terms.annualInterestRatePct,
                cashGapDays = cashGap.cashConversionCycleDays,
                logisticsAndRebatesPct = waterfall.backBonusPct + waterfall.frontDiscountPct,
                breakEvenVolumeLiftPct = promo.breakEvenVolumeLiftPct,
                languageRu = isRu,
                forceLocal = forceLocal
            )
            result.fold(
                onSuccess = { audit -> _aiAuditState.value = AiAuditUiState.Success(audit) },
                onFailure = { error -> _aiAuditState.value = AiAuditUiState.Error(error.localizedMessage ?: "Audit failed") }
            )
        }
    }

    fun openOcrDialog() {
        ocrError.value = null
        isOcrDialogOpen.value = true
    }

    fun closeOcrDialog() {
        isOcrDialogOpen.value = false
    }

    fun scanDocumentBitmap(bitmap: Bitmap) {
        scope.launch {
            isOcrScanning.value = true
            ocrError.value = null
            ocrScanResult.value = null

            val result = commercialOcrScanner.scanDocumentImage(bitmap)
            result.fold(
                onSuccess = { data ->
                    isOcrScanning.value = false
                    ocrScanResult.value = data
                },
                onFailure = { error ->
                    isOcrScanning.value = false
                    val msg = error.localizedMessage ?: "OCR scanning failed"
                    ocrError.value = msg
                    session.emitLocalized("OCR error: $msg", "Ошибка OCR: $msg")
                }
            )
        }
    }

    fun exportProductFlyerPdf(context: Context) {
        scope.launch {
            val result = PdfExportService.generateAndShareProductFlyerPdf(context)
            result.onSuccess {
                session.emitLocalized(
                    "LinkedIn Executive Product Flyer generated successfully!",
                    "Рекламная листовка для LinkedIn успешно создана!"
                )
            }.onFailure { e ->
                session.emitLocalized(
                    "Error generating flyer: ${e.localizedMessage}",
                    "Ошибка создания листовки: ${e.localizedMessage}"
                )
            }
        }
    }

    fun resetSessionState() {
        ocrScanResult.value = null
        ocrError.value = null
        isOcrDialogOpen.value = false
        _aiAuditState.value = AiAuditUiState.Idle
    }
}
