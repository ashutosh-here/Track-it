package app.trackit.export

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import app.trackit.core.csv.Csv
import app.trackit.core.model.Money
import app.trackit.data.Clock
import app.trackit.data.TrackitDb
import java.time.format.DateTimeFormatter

/** EX-1: transactions, holdings and repeating items as three CSV files. Amounts are in rupees with two decimals. */
object CsvExport {
    private val date = DateTimeFormatter.ISO_LOCAL_DATE
    private val time = DateTimeFormatter.ofPattern("HH:mm")

    private fun rupees(paise: Long?) = paise?.let { Money(it).toBigDecimal().setScale(2).toPlainString() } ?: ""
    private fun row(vararg v: Any?) = v.joinToString(",") { Csv.escape(it?.toString() ?: "") }

    fun build(db: TrackitDb, clock: Clock): Map<String, String> {
        val accounts = db.accounts().all().associateBy { it.id }
        val cats = db.categories().all().associateBy { it.id }
        val holdings = db.wealth().holdings()
        val types = db.wealth().types().associateBy { it.id }
        fun acc(id: Long?) = id?.let(accounts::get)?.let { a -> if (a.last4 != null) "${a.name} ${a.last4}" else a.name } ?: ""

        val txns = buildString {
            appendLine(row("date", "time", "type", "amount", "payee", "account", "to account", "category", "tags", "note", "source"))
            for (t in db.txns().allWithTags().asReversed()) {
                val at = clock.dateTime(t.txn.atMillis)
                appendLine(row(
                    at.format(date), at.format(time), t.txn.type.name.lowercase(), rupees(t.txn.amountPaise), t.txn.payee,
                    acc(t.txn.accountId), acc(t.txn.toAccountId), t.txn.categoryId?.let(cats::get)?.name,
                    t.tags.joinToString(" ") { it.name }, t.txn.note, t.txn.source.name.lowercase(),
                ))
            }
        }
        val values = db.wealth().values().groupBy { it.holdingId }
        val hold = buildString {
            appendLine(row("name", "type", "group", "invested", "worth", "worth on", "units", "matures", "rate %", "reachable in a day", "notes"))
            for (h in holdings) {
                val last = values[h.id]?.maxByOrNull { it.date }
                val type = types[h.assetTypeId]
                appendLine(row(
                    h.name, type?.name, type?.group?.name?.lowercase(), rupees(h.investedPaise), rupees(last?.valuePaise), last?.date,
                    h.units, h.maturityDate, h.rateBp?.let { java.math.BigDecimal(it).movePointLeft(2).toPlainString() },
                    if (h.reachable) "yes" else "no", h.notes,
                ))
            }
        }
        val hById = holdings.associateBy { it.id }
        val rec = buildString {
            appendLine(row("name", "kind", "amount", "every months", "day", "starts", "ends", "account", "category", "adds to", "tags", "paused"))
            for (r in db.recurring().all()) {
                val e = r.rule
                appendLine(row(
                    e.name, e.kind.name.lowercase(), rupees(e.amountPaise), e.everyMonths, e.dayOfMonth, e.startDate, e.endDate,
                    acc(e.accountId), e.categoryId?.let(cats::get)?.name, e.holdingId?.let(hById::get)?.name,
                    r.tags.joinToString(" ") { it.name }, if (e.paused) "yes" else "no",
                ))
            }
        }
        val stamp = clock.today().format(date)
        return linkedMapOf("trackit-transactions-$stamp.csv" to txns, "trackit-holdings-$stamp.csv" to hold, "trackit-repeating-$stamp.csv" to rec)
    }

    /** Writes the files into a folder the user picked. Returns how many were written. */
    fun writeTo(ctx: Context, folder: Uri, files: Map<String, String>): Int {
        val dir = DocumentFile.fromTreeUri(ctx, folder) ?: return 0
        var n = 0
        for ((name, text) in files) {
            dir.findFile(name)?.delete()
            val f = dir.createFile("text/csv", name) ?: continue
            ctx.contentResolver.openOutputStream(f.uri)?.use { it.write(text.toByteArray(Charsets.UTF_8)); n++ }
        }
        return n
    }
}
