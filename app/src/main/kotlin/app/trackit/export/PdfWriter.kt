package app.trackit.export

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.text.TextPaint
import android.text.TextUtils
import app.trackit.core.export.StatementText
import app.trackit.core.export.WealthText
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
    fun write(t: StatementText, out: OutputStream): Int = write(t, null, out)

    /** Type colours for the pie and bars in the wealth pages (R7-19), in order of size. */
    private val shades = intArrayOf(
        Color.rgb(0x4F, 0x8A, 0x6B), Color.rgb(0xD9, 0x8C, 0x2B), Color.rgb(0x5B, 0x7F, 0xB8), Color.rgb(0xB0, 0x5C, 0x7A),
        Color.rgb(0x8A, 0x7A, 0x4F), Color.rgb(0x6B, 0x5B, 0xA8), Color.rgb(0x3F, 0x9A, 0x9A), Color.rgb(0x99, 0x99, 0x99),
    )

    /**
     * R7-18, R7-19: spends, wealth or both in one PDF. The spends part is the statement (summary, categories, every
     * transaction); the wealth part has its totals, a pie of each type's share, bars by type, how quickly each amount
     * can be taken out, and every holding. Returns the number of pages written.
     */
    fun write(t: StatementText?, w: WealthText?, out: OutputStream): Int {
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
                c!!.drawText(if (t != null) t.title + " · " + t.subtitle else w!!.title + " · " + w.subtitle, M, H - 24f, small)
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

        if (t != null) {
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
        }

        if (w != null) {
            newPage()
            c!!.drawText(w.title, M, y + 14f, paint(22f, bold = true, serif = true)); y += 34f
            c!!.drawText(w.subtitle, M, y, paint(12f, grey)); y += 26f
            val tw = (W - 2 * M) / w.totals.size
            w.totals.forEachIndexed { i, (label, value) ->
                c!!.drawText(label, M + i * tw, y, small)
                c!!.drawText(value, M + i * tw, y + 22f, paint(17f, bold = true, serif = true))
            }
            y += 48f
            fun shade(i: Int) = shades[i.coerceAtMost(shades.size - 1)]
            if (w.types.isNotEmpty()) {
                c!!.drawText("Share by type", M, y, bodyB); y += 8f; rule(y); y += 14f
                // Pie on the left, legend with share and amount on the right.
                val r = 70f; val cx = M + r; val cy = y + r
                var start = -90f
                w.types.forEachIndexed { i, x ->
                    val sweep = (x.fraction * 360.0).toFloat()
                    c!!.drawArc(android.graphics.RectF(cx - r, cy - r, cx + r, cy + r), start, sweep.coerceAtLeast(0.5f), true, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = shade(i) })
                    start += sweep
                }
                c!!.drawCircle(cx, cy, r * 0.55f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE })
                var ly = y + 10f
                val lx = M + 2 * r + 30f
                w.types.forEachIndexed { i, x ->
                    if (i >= 9) return@forEachIndexed
                    c!!.drawRect(lx, ly - 8f, lx + 9f, ly + 1f, Paint().apply { color = shade(i) })
                    c!!.drawText(fit(x.label, body, 170f), lx + 16f, ly, body)
                    c!!.drawText(x.share, lx + 200f, ly, small)
                    c!!.drawText(x.amount, W - M - body.measureText(x.amount), ly, body)
                    ly += 16f
                }
                y = maxOf(cy + r, ly) + 20f

                // Bars by type.
                if (y > H - 160f) newPage()
                c!!.drawText("By type", M, y, bodyB); y += 8f; rule(y); y += 16f
                val barX = M + 150f; val barW = W - M - 90f - barX
                w.types.forEachIndexed { i, x ->
                    if (y > H - 60f) newPage()
                    c!!.drawText(fit(x.label, small, 140f), M, y, small)
                    c!!.drawRect(barX, y - 8f, barX + barW, y + 1f, Paint().apply { color = line })
                    c!!.drawRect(barX, y - 8f, barX + (barW * x.fraction).toFloat().coerceAtLeast(1f), y + 1f, Paint().apply { color = shade(i) })
                    c!!.drawText(x.amount, W - M - small.measureText(x.amount), y, small)
                    y += 16f
                }
                y += 12f
            }
            if (w.reach.isNotEmpty()) {
                if (y > H - 140f) newPage()
                c!!.drawText("How quickly you can take it out", M, y, bodyB); y += 8f; rule(y); y += 16f
                var x0 = M
                val full = W - 2 * M
                w.reach.forEachIndexed { i, x ->
                    val wd = (full * x.fraction).toFloat()
                    c!!.drawRect(x0, y - 10f, x0 + wd, y + 2f, Paint().apply { color = shade(i) })
                    x0 += wd
                }
                y += 18f
                w.reach.forEachIndexed { i, x ->
                    c!!.drawRect(M, y - 8f, M + 9f, y + 1f, Paint().apply { color = shade(i) })
                    c!!.drawText(x.label, M + 16f, y, body)
                    c!!.drawText(x.share, M + 200f, y, small)
                    c!!.drawText(x.amount, W - M - body.measureText(x.amount), y, body)
                    y += 16f
                }
                y += 12f
            }
            // Every holding and account.
            val hc = floatArrayOf(M, M + 170f, M + 290f, M + 400f)
            fun hHeader() {
                for (i in 0 until 4) c!!.drawText(WealthText.headers[i], hc[i], y, small)
                c!!.drawText(WealthText.headers[4], W - M - small.measureText(WealthText.headers[4]), y, small)
                y += 6f; rule(y); y += 14f
            }
            if (y > H - 120f) newPage()
            c!!.drawText("Everything you hold", M, y, bodyB); y += 16f
            hHeader()
            for (row in w.rows) {
                if (y + 18f > H - 50f) { newPage(); hHeader() }
                c!!.drawText(fit(row[0], body, hc[1] - hc[0] - 8f), hc[0], y, body)
                c!!.drawText(fit(row[1], small, hc[2] - hc[1] - 8f), hc[1], y, small)
                c!!.drawText(fit(row[2], small, hc[3] - hc[2] - 8f), hc[2], y, small)
                c!!.drawText(fit(row[3], small, 70f), hc[3], y, small)
                c!!.drawText(row[4], W - M - body.measureText(row[4]), y, body)
                y += 12f; rule(y - 4f); y += 8f
            }
            y += 6f
            if (y > H - 60f) newPage()
            c!!.drawText(fit(w.footer, small, W - 2 * M), M, y, small)
        }
        finish()
        doc.writeTo(out)
        doc.close()
        return pageNo
    }
}
