package com.example

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.example.data.model.SavedDeal
import com.example.data.repository.AuthRepository
import com.example.data.repository.DealRepository
import com.example.service.*
import com.example.ui.viewmodel.BigDealViewModel
import java.io.ByteArrayOutputStream
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class Report172Test {
    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private fun model() = BigDealViewModel(DealRepository(), AuthRepository())

    private fun BigDealViewModel.input(first: Boolean) {
        dealTitle.value = if (first) "Альфа" else "Бета"
        clientName.value = "Клиент, Минск"
        arpu.value = if (first) "100" else "777"
        grossMarginPct.value = if (first) "50" else "80"
        churnRatePct.value = if (first) "5" else "8"
        cac.value = if (first) "100" else "333"
        updateLtvCalculations()
    }

    @Test fun independentAccountsMatchAfterReopenAndRender() = with(model()) {
        input(true)
        saveCurrentDeal()
        val alpha = savedDeals.value.first()
        requestExport(ExportFormat.CSV)
        val frozen = exportChoice.value!!
        input(false)
        saveCurrentDeal()
        val beta = savedDeals.value.first { it.title == "Бета" }
        val bytes = ByteArrayOutputStream()
        frozen.writeTo(bytes)
        assertTrue(bytes.toString("UTF-8").contains("LTV,1000.00,USD"))
        for (saved in listOf(beta, alpha, beta)) {
            loadDeal(saved)
            val a = saved.title == "Альфа"
            val expected = if (a) listOf("100.00", "50.0", "5.0", "100.00", "1000.00", "10.00")
                else listOf("777.00", "80.0", "8.0", "333.00", "7770.00", "23.33")
            val report = captureReport()
            assertEquals(ltvMetrics.value.ltv, report.account!!.ltv)
            assertEquals(saved.accountMetrics(), report.account)
            val card = saved.accountMetrics()!!.summary("USD")
            assertTrue(card.contains("LTV ${expected[4]} USD"))
            assertTrue(card.contains("CAC ${expected[3]} USD"))
            assertTrue(card.contains("LTV/CAC ${expected[5]}×"))
            val tables = report.tables()
            assertEquals(listOf("SAAS & UNIT ECONOMICS"), tables.map { it.title })
            assertEquals(expected, tables.single().rows.take(6).map { it[1] })
            val csv = CsvExportService.activeCsv(report)
            assertTrue(csv.contains("Contract Title,${saved.title}"))
            assertFalse(csv.contains("FINANCING AMORTIZATION"))
            val pdf = DealPdf(report)
            val page = pdf.layout().single()
            val bitmap = Bitmap.createBitmap(595, 842, Bitmap.Config.ARGB_8888)
            pdf.drawPage(Canvas(bitmap), page)
            assertNotEquals(android.graphics.Color.WHITE, bitmap.getPixel(34, page.bands.first().top.toInt() + 2))
            bitmap.recycle()
            for ((label, value, unit) in tables.single().rows) {
                assertTrue(csv.contains("$label,$value,$unit"))
                val y = page.lines.single { it.text == label }.y
                assertTrue(page.lines.any { it.text == value && it.y == y })
            }
        }
    }

    @Test fun noDefaultsOrStaleAccountOnBlankInvalidAndZero() = with(model()) {
        assertTrue(captureReport().isEmpty)
        requestExport(ExportFormat.PDF)
        assertNull(exportChoice.value)
        input(true)
        churnRatePct.value = "110"
        updateLtvCalculations()
        requestExport(ExportFormat.CSV)
        assertNull(exportChoice.value)
        saveCurrentDeal()
        assertTrue(savedDeals.value.isEmpty())
        churnRatePct.value = "0"
        cac.value = "0"
        updateLtvCalculations()
        val zero = CsvExportService.activeCsv(captureReport())
        assertTrue(zero.contains("CAC,0.00,USD"))
        assertTrue(zero.contains("LTV,Unbounded,USD"))
        assertTrue(zero.contains("LTV/CAC,N/A,x"))
        cac.value = ""
        updateLtvCalculations()
        assertFalse(CsvExportService.activeCsv(captureReport()).contains("\nCAC,"))
        assertNull(SavedDeal().accountMetrics())
        val old = SavedDeal(ltv = 200.0, ltvCacRatio = 2.0)
        assertNull(old.accountMetrics()!!.cac)
        assertEquals(200.0, old.accountMetrics()!!.ltv!!, 0.0)
    }

    @Suppress("DEPRECATION")
    @Test fun pickerAndShareUseTheSameDocumentWithoutPromotionalText() = with(model()) {
        input(true)
        saveCurrentDeal()
        val files = listOf(ReportFile.model(ExportFormat.CSV, captureReport()), ReportFile.registry(savedDeals.value))
        for (file in files) {
            val create = file.createIntent()
            assertEquals(Intent.ACTION_CREATE_DOCUMENT, create.action)
            assertEquals("text/csv", create.type)
            assertTrue(create.hasCategory(Intent.CATEGORY_OPENABLE))
            assertTrue(create.getStringExtra(Intent.EXTRA_TITLE)!!.endsWith(".csv"))
            val target = Uri.parse("content://test/output/" + file.filename)
            val bytes = ByteArrayOutputStream()
            shadowOf(context.contentResolver).registerOutputStream(target, bytes)
            file.save(context, target)
            val shared = file.prepareShare(context)
            assertArrayEquals(bytes.toByteArray(), shared.readBytes())
            assertTrue(bytes.toString("UTF-8").contains("Альфа"))
            val send = file.chooser(context, shared).getParcelableExtra<Intent>(Intent.EXTRA_INTENT)!!
            assertFalse(send.hasExtra(Intent.EXTRA_TEXT))
            assertEquals(send.getParcelableExtra<Uri>(Intent.EXTRA_STREAM), send.clipData!!.getItemAt(0).uri)
            assertTrue(send.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
            assertEquals(0, send.flags and Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        }
    }

    @Test fun creditAndLossRemainSignedAndCarryBothRates() = with(model()) {
        principalAmount.value = "1000"
        tenureMonths.value = "6"
        annualInterestRate.value = "12"
        toggleGracePeriod(true)
        graceTenureMonths.value = "2"
        graceInterestRate.value = "12"
        postGraceInterestRate.value = "24"
        setCustomGraceMonthlyPayment("100")
        setCustomMonthlyPayment("300")
        waterfallRsp.value = "100"
        waterfallCogs.value = "70"
        waterfallLogistics.value = "120"
        recalculateAll()
        val r = captureReport()
        val csv = CsvExportService.activeCsv(r)
        assertTrue(csv.contains("Gross profit per unit,-90.0,USD"))
        assertTrue(csv.contains("Net-Net,-20.0,USD"))
        assertTrue(csv.contains("Total payments,1051.11,USD"))
        assertTrue(csv.contains("Grace Period,12.0"))
        assertTrue(csv.contains("Standard Installment,24.0"))
        val pages = DealPdf(r).layout()
        val labels = pages.flatMap { it.lines }.map { it.text }
        assertTrue(labels.containsAll(listOf("-90.0", "-20.0", "1051.11", "251.11")))
        val create = ReportFile.model(ExportFormat.PDF, r).createIntent()
        assertEquals("application/pdf", create.type)
        assertTrue(create.getStringExtra(Intent.EXTRA_TITLE)!!.endsWith(".pdf"))
    }

    @Test fun entireLongScheduleFitsInRepeatedPageHeaders() = with(model()) {
        principalAmount.value = "999999999999"
        tenureMonths.value = "600"
        annualInterestRate.value = "0"
        updateFinancing()
        val report = captureReport()
        assertEquals(600, report.amortization.size)
        val pages = DealPdf(report).layout()
        assertTrue(pages.size > 2)
        assertTrue(pages.all { p -> p.lines.all { it.y in 0f..842f && it.x in 0f..595f } })
        assertTrue(pages.all { p -> p.lines.any { it.text == "Period" } })
        assertEquals((1..600).toList(), pages.flatMap { p -> p.lines.filter { it.x == 38f }.mapNotNull { it.text.toIntOrNull() } })
        assertTrue(CsvExportService.activeCsv(report).contains("\n600,"))
    }
}
