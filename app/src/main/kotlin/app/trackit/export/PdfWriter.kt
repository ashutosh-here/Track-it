package app.trackit.export

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.text.TextPaint
import android.text.TextUtils
import app.trackit.core.export.StatementText
import java.io.OutputStream

/**
 * Draws a statement on A4 pages (EX-2): the summary first, then every transaction with its
 * date, account, category, tags and note. Light paper so it prints well.
 */
object PdfWriter {
    private const val W = 595
    private const val H = 842
    private const val M = 40f
    private const val ROW = 30f

    private val ink = Color.rgb(0x1C, 0x19, 0x16)
    private val grey = Color.rgb(0x6B, 0x63, 0x58)
    private val line = Color.rgb(0xDD, 0xD6, 0xCC)

    private fun paint(size: Float, color: Int = ink, bold: Boolean = false, serif: Boolean = false) = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = size; this.color = color
        typeface = Typeface.create(if (serif) Typeface.SERIF else Typeface.SANS_SERIF, if (bold) Typeface.BOLD else Typeface.NORMAL)
    }

    private fun fit(text: String, p: TextPaint, width: Float) = TextUtils.ellipsize(text, p, width, TextUtils.TruncateAt.END).toString()

    /** Returns the number of pages written. */
    fun write(t: StatementText, out: OutputStream): Int {
        val doc = PdfDocument()
        var pageNo = 0
        var page: PdfDocument.Page? = null
        var c: Canvas? = null
        var y = 0f
        val small = paint(8.5f, grey)
        val body = paint(9.5f)
        val bodyB = paint(9.5f, bold = true)

        fun finish() {
            page?.let {
                c!!.drawText("Page $pageNo", W - M - small.measureText("Page $pageNo"), H - 24f, small)
                c!!.drawText(t.title + " · " + t.subtitle, M, H - 24f, small)
                doc.finishPage(it)
            }
        }
        fun newPage() {
            finish()
            pageNo++
            page = doc.startPage(PdfDocument.PageInfo.Builder(W, H, pageNo).create())
            c = page!!.canvas
            y = M + 10f
        }
        fun rule(at: Float) { c!!.drawLine(M, at, W - M, at, Paint().apply { color = line; strokeWidth = 0.7f }) }

        // Summary.
        newPage()
        c!!.drawText(t.title, M, y + 14f, paint(22f, bold = true, serif = true)); y += 34f
        c!!.drawText(t.subtitle, M, y, paint(12f, grey)); y += 16f
        t.filters?.let { c!!.drawText(fit(it, small, W - 2 * M), M, y, small); y += 14f }
        y += 10f
        val colW = (W - 2 * M) / t.totals.size
        t.totals.forEachIndexed { i, (label, value) ->
            c!!.drawText(label, M + i * colW, y, small)
            c!!.drawText(value, M + i * colW, y + 22f, paint(17f, bold = true, serif = true))
        }
        y += 44f
        if (t.categories.isNotEmpty()) {
            c!!.drawText("By category", M, y, bodyB); y += 8f; rule(y); y += 14f
            for ((name, count, amount) in t.categories) {
                if (y > H - 80f) newPage()
                c!!.drawText(fit(name, body, 260f), M, y, body)
                c!!.drawText(count, M + 280f, y, small)
                c!!.drawText(amount, W - M - body.measureText(amount), y, body)
                y += 16f
            }
            y += 8f
        }

        // Every transaction.
        val cols = floatArrayOf(M, M + 62f, M + 230f, M + 340f)
        fun header() {
            c!!.drawText("Date", cols[0], y, small); c!!.drawText("Payee and note", cols[1], y, small)
            c!!.drawText("Account", cols[2], y, small); c!!.drawText("Category and tags", cols[3], y, small)
            c!!.drawText("Amount", W - M - small.measureText("Amount"), y, small)
            y += 6f; rule(y); y += 12f
        }
        y += 10f
        if (y > H - 120f) newPage()
        c!!.drawText("Transactions", M, y, bodyB); y += 16f
        header()
        if (t.rows.isEmpty()) { c!!.drawText("No transactions match.", M, y, body); y += ROW }
        for (r in t.rows) {
            if (y + ROW > H - 50f) { newPage(); header() }
            c!!.drawText(r.date, cols[0], y, small)
            c!!.drawText(fit(r.payee, body, cols[2] - cols[1] - 8f), cols[1], y, body)
            if (r.note.isNotBlank()) c!!.drawText(fit(r.note, small, cols[2] - cols[1] - 8f), cols[1], y + 11f, small)
            c!!.drawText(fit(r.account, small, cols[3] - cols[2] - 8f), cols[2], y, small)
            val amtW = body.measureText(r.amount)
            c!!.drawText(fit(r.categoryAndTags, small, W - M - amtW - 12f - cols[3]), cols[3], y, small)
            c!!.drawText(r.amount, W - M - amtW, y, if (r.amount.startsWith("+")) paint(9.5f, Color.rgb(0x2E, 0x7D, 0x4F)) else body)
            y += ROW - 8f; rule(y - 6f); y += 8f
        }
        y += 6f
        if (y > H - 60f) newPage()
        val words = t.footer
        c!!.drawText(fit(words, small, W - 2 * M), M, y, small)
        finish()
        doc.writeTo(out)
        doc.close()
        return pageNo
    }
}
