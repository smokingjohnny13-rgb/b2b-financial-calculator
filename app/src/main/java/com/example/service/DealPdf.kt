package com.example.service

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Measured A4 layout. A header and the first row always travel together. */
internal class DealPdf(private val report: DealReport) {
    private val regular = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 9f }
    private val bold = Paint(regular).apply { typeface = Typeface.DEFAULT_BOLD }
    private val navy = 0xff17314a.toInt()
    private val green = 0xff056b60.toInt()
    private val pale = 0xffe6f4f1.toInt()
    private val stripe = 0xfff3f6fa.toInt()
    private val ink = 0xff22364b.toInt()

    internal data class Line(val text: String, val x: Float, val y: Float, val size: Float, val color: Int, val strong: Boolean)
    internal data class Band(val top: Float, val bottom: Float, val color: Int)
    internal class Page {
        val lines = mutableListOf<Line>()
        val bands = mutableListOf<Band>()
        fun label(text: String, x: Float, y: Float, size: Float, color: Int, strong: Boolean = false) {
            lines += Line(text, x, y, size, color, strong)
        }
    }

    private fun wrap(value: String, width: Float, paint: Paint): List<String> {
        val result = mutableListOf<String>()
        var rest = value.replace('\n', ' ').replace('\r', ' ').trim()
        while (rest.isNotEmpty()) {
            var n = paint.breakText(rest, true, width, null).coerceIn(1, rest.length)
            if (n < rest.length) {
                val space = rest.lastIndexOf(' ', n)
                if (space > 0) n = space
            }
            result += rest.take(n)
            rest = rest.drop(n).trimStart()
        }
        return result
    }

    internal fun layout(): List<Page> {
        val pages = mutableListOf<Page>()
        val deal = report.deal
        val date = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date(deal.updatedAt))
        var y = 0f
        fun next(): Page {
            val page = Page()
            pages += page
            page.label("NotaBigDeal", 32f, 35f, 15f, green, true)
            page.label("FINANCIAL MODEL   /   ${deal.currencyCode}    •    $date", 327f, 34f, 9f, navy, true)
            y = 58f
            for (s in wrap(deal.title.ifBlank { "Financial model" }, 530f, Paint(bold).apply { textSize = 16f })) {
                page.label(s, 32f, y, 16f, navy, true)
                y += 19f
            }
            if (deal.clientName.isNotBlank()) {
                for (s in wrap(deal.clientName, 530f, regular)) {
                    page.label(s, 32f, y - 2f, 9f, ink)
                    y += 12f
                }
            }
            y += 5f
            return page
        }
        var page = next()
        for (table in report.tables()) {
            val widths = when (table.columns.size) {
                2 -> listOf(160, 371)
                3 -> listOf(215, 187, 129)
                4 -> listOf(158, 118, 75, 180)
                5 -> listOf(140, 110, 110, 86, 85)
                6 -> listOf(135, 77, 77, 80, 52, 110)
                7 -> listOf(46, 86, 86, 73, 91, 94, 55)
                else -> error("Unsupported table width")
            }
            fun cells(row: List<String>, header: Boolean) = row.mapIndexed { i, value ->
                wrap(value, widths[i] - 12f, if (header) bold else regular)
            }
            fun height(row: List<List<String>>) = 8f + 12f * row.maxOf { it.size }.coerceAtLeast(1)
            fun draw(row: List<List<String>>, bg: Int, header: Boolean = false) {
                val h = height(row)
                page.bands += Band(y, y + h, bg)
                var x = 38f
                for ((i, lines) in row.withIndex()) {
                    for ((j, text) in lines.withIndex()) {
                        page.label(text, x, y + 13f + j * 12f, 9f, if (header) green else ink, header)
                    }
                    x += widths[i]
                }
                y += h
            }
            val header = cells(table.columns, true)
            for ((i, row) in table.rows.withIndex()) {
                val data = cells(row, false)
                val space = height(data) + if (i == 0) height(header) + 22f else 0f
                val continued = y + space > 796f
                if (continued) page = next()
                if (i == 0 || continued) {
                    page.bands += Band(y, y + 22f, navy)
                    page.label(table.title, 38f, y + 15f, 10f, android.graphics.Color.WHITE, true)
                    y += 22f
                    draw(header, pale, true)
                }
                require(y + height(data) <= 796f) { "Report row exceeds page" }
                draw(data, if (i % 2 == 0) stripe else android.graphics.Color.WHITE)
            }
            y += 14f
        }
        pages.forEachIndexed { index, p ->
            p.label("NotaBigDeal    /    ${deal.currencyCode}", 32f, 819f, 9f, green)
            p.label("${index + 1}  /  ${pages.size}", 515f, 819f, 9f, ink)
        }
        return pages
    }

    internal fun drawPage(canvas: Canvas, page: Page) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        canvas.drawColor(android.graphics.Color.WHITE)
        for (band in page.bands) {
            paint.color = band.color
            canvas.drawRect(32f, band.top, 563f, band.bottom, paint)
        }
        for (line in page.lines) {
            paint.color = line.color
            paint.textSize = line.size
            paint.typeface = if (line.strong) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
            canvas.drawText(line.text, line.x, line.y, paint)
        }
    }

    fun write(out: OutputStream) {
        val pages = layout()
        val document = PdfDocument()
        try {
            pages.forEachIndexed { index, data ->
                val page = document.startPage(PdfDocument.PageInfo.Builder(595, 842, index + 1).create())
                try { drawPage(page.canvas, data) } finally { document.finishPage(page) }
            }
            document.writeTo(out)
        } finally {
            document.close()
        }
    }
}
