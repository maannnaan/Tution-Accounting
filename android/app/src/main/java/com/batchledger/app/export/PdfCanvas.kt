package com.batchledger.app.export

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import java.io.File

/**
 * Tiny layout helper over [PdfDocument]: tracks the cursor, breaks pages, draws text that is
 * truncated to fit, filled boxes and simple tables. Units are PostScript points (1/72 inch).
 */
class PdfCanvas(
    private val pageWidth: Int,
    private val pageHeight: Int,
    private val margin: Float = 36f,
    private val footer: String,
) {
    val doc = PdfDocument()
    private var pageNo = 0
    private var page: PdfDocument.Page? = null
    lateinit var canvas: Canvas
        private set
    var y = 0f
    val left get() = margin
    val right get() = pageWidth - margin
    val width get() = right - left
    private val bottom get() = pageHeight - margin - 18f

    fun paint(size: Float, bold: Boolean = false, color: Int = INK, align: Paint.Align = Paint.Align.LEFT) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = size
        typeface = Typeface.create(Typeface.SANS_SERIF, if (bold) Typeface.BOLD else Typeface.NORMAL)
        this.color = color
        textAlign = align
    }

    fun newPage() {
        finishPage()
        pageNo++
        page = doc.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNo).create())
        canvas = page!!.canvas
        y = margin
    }

    private fun finishPage() {
        page?.let {
            val p = paint(8f, color = MUTED)
            it.canvas.drawText("$footer · Page $pageNo", margin, pageHeight - margin + 6f, p)
            doc.finishPage(it)
        }
        page = null
    }

    /** Starts a new page if [needed] points will not fit. Returns true when it did. */
    fun ensure(needed: Float, onNewPage: (() -> Unit)? = null): Boolean {
        if (y + needed <= bottom) return false
        newPage()
        onNewPage?.invoke()
        return true
    }

    fun fit(text: String, paint: Paint, maxWidth: Float): String {
        if (paint.measureText(text) <= maxWidth) return text
        var t = text
        while (t.isNotEmpty() && paint.measureText("$t…") > maxWidth) t = t.dropLast(1)
        return "$t…"
    }

    fun text(text: String, x: Float, baseline: Float, paint: Paint, maxWidth: Float = width) {
        canvas.drawText(fit(text, paint, maxWidth), x, baseline, paint)
    }

    fun line(text: String, paint: Paint, gap: Float = 4f) {
        val h = paint.textSize
        ensure(h + gap)
        y += h
        text(text, left, y, paint)
        y += gap
    }

    fun rect(l: Float, t: Float, r: Float, b: Float, fill: Int, radius: Float = 6f) {
        canvas.drawRoundRect(RectF(l, t, r, b), radius, radius, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = fill })
    }

    fun rule(color: Int = RULE) {
        canvas.drawLine(left, y, right, y, Paint().apply { this.color = color; strokeWidth = 0.7f })
    }

    data class Col(val title: String, val weight: Float, val align: Paint.Align = Paint.Align.LEFT)

    /** Draws a table with a repeated header on every page. [rowColor] may tint individual rows. */
    fun table(cols: List<Col>, rows: List<List<String>>, rowColor: (Int) -> Int? = { null }, textColor: (Int, Int) -> Int = { _, _ -> INK }) {
        val total = cols.sumOf { it.weight.toDouble() }.toFloat()
        val widths = cols.map { it.weight / total * width }
        val head = paint(9f, bold = true, color = Color.WHITE)
        val body = paint(9f)
        val rowH = 18f

        fun header() {
            rect(left, y, right, y + rowH, NAVY, 3f)
            var x = left
            cols.forEachIndexed { i, c ->
                head.textAlign = c.align
                val tx = when (c.align) { Paint.Align.RIGHT -> x + widths[i] - 6f; Paint.Align.CENTER -> x + widths[i] / 2; else -> x + 6f }
                text(c.title, tx, y + 12.5f, head, widths[i] - 10f)
                x += widths[i]
            }
            y += rowH
        }

        ensure(rowH * 2)
        header()
        rows.forEachIndexed { r, row ->
            ensure(rowH) { header() }
            val tint = rowColor(r) ?: if (r % 2 == 1) ZEBRA else null
            if (tint != null) rect(left, y, right, y + rowH, tint, 0f)
            var x = left
            cols.forEachIndexed { i, c ->
                body.textAlign = c.align
                body.color = textColor(r, i)
                val tx = when (c.align) { Paint.Align.RIGHT -> x + widths[i] - 6f; Paint.Align.CENTER -> x + widths[i] / 2; else -> x + 6f }
                text(row.getOrElse(i) { "" }, tx, y + 12.5f, body, widths[i] - 10f)
                x += widths[i]
            }
            y += rowH
        }
    }

    fun save(file: File): File {
        finishPage()
        file.parentFile?.mkdirs()
        file.outputStream().use { doc.writeTo(it) }
        doc.close()
        return file
    }

    companion object {
        val INK = Color.rgb(17, 24, 39)
        val MUTED = Color.rgb(100, 116, 139)
        val RULE = Color.rgb(221, 226, 234)
        val NAVY = Color.rgb(27, 43, 75)
        val ZEBRA = Color.rgb(246, 248, 251)
        val EMERALD = Color.rgb(5, 150, 105)
        val EMERALD_BG = Color.rgb(231, 248, 240)
        val AMBER = Color.rgb(217, 119, 6)
        val AMBER_BG = Color.rgb(255, 245, 224)
        val CORAL = Color.rgb(224, 72, 62)
        val CORAL_BG = Color.rgb(253, 236, 234)
        val INDIGO = Color.rgb(79, 70, 229)
        val INDIGO_BG = Color.rgb(238, 240, 255)
        val SLATE_BG = Color.rgb(239, 242, 246)

        const val A4_W = 595
        const val A4_H = 842
    }
}
