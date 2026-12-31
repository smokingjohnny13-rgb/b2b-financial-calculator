package com.example.service

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import com.example.data.model.SavedDeal
import java.io.File
import java.io.IOException
import java.io.OutputStream

internal enum class ExportFormat(val mime: String, val extension: String) {
    PDF("application/pdf", "pdf"), CSV("text/csv", "csv"), REGISTRY("text/csv", "csv")
}

/** The document picker can be open for minutes. Capture the model before leaving the app. */
internal class ReportFile private constructor(
    val format: ExportFormat, name: String, private val render: (OutputStream) -> Unit
) {
    val filename = "NotaBigDeal_" + name.replace(Regex("[^\\p{L}\\p{N}._-]+"), "_")
        .trim('_', '.').take(40).ifBlank { "Deal" } + "_${System.currentTimeMillis()}.${format.extension}"

    companion object {
        private fun OutputStream.csv(value: String) {
            write(byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()))
            write(value.toByteArray(Charsets.UTF_8))
        }

        fun model(format: ExportFormat, report: DealReport): ReportFile {
            require(format != ExportFormat.REGISTRY)
            return ReportFile(format, report.deal.title) { stream ->
                if (format == ExportFormat.PDF) DealPdf(report).write(stream)
                else stream.csv(CsvExportService.activeCsv(report))
            }
        }

        fun registry(deals: List<SavedDeal>): ReportFile {
            val rows = deals.toList()
            val at = java.util.Date()
            return ReportFile(ExportFormat.REGISTRY, "Registry") { it.csv(CsvExportService.buildVaultRegistryCsv(rows, at)) }
        }
    }

    fun createIntent() = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
        addCategory(Intent.CATEGORY_OPENABLE)
        type = format.mime
        putExtra(Intent.EXTRA_TITLE, filename)
    }

    fun writeTo(stream: OutputStream) {
        render(stream)
        stream.flush()
    }

    fun save(context: Context, uri: Uri) {
        val output = context.contentResolver.openOutputStream(uri, "wt") ?: throw IOException("No output stream")
        output.use(::writeTo)
    }

    fun prepareShare(context: Context): File {
        val dir = File(context.cacheDir, "reports")
        if (!dir.mkdirs() && !dir.isDirectory) throw IOException("Reports directory unavailable")
        CsvExportService.pruneStaleReports(dir)
        val file = File(dir, filename)
        try {
            file.outputStream().use(::writeTo)
            check(file.length() > 0)
            return file
        } catch (e: Exception) {
            file.delete()
            throw e
        }
    }

    fun chooser(context: Context, file: File): Intent {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = format.mime
            putExtra(Intent.EXTRA_STREAM, uri)
            clipData = ClipData.newUri(context.contentResolver, filename, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return Intent.createChooser(intent, null)
    }
}
