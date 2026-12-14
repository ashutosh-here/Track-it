package app.trackit.core.export

import app.trackit.core.csv.Csv
import app.trackit.core.model.Money
import app.trackit.core.model.PaidFrom
import app.trackit.core.model.TxnType
import java.time.LocalDate
import java.time.LocalDateTime

/** One transaction for transactions.csv (R7-20). */
data class CsvTxn(
    val at: LocalDateTime, val type: TxnType, val amount: Money, val payee: String, val account: String, val toAccount: String,
    val category: String?, val tags: List<String>, val note: String, val invest: PaidFrom?, val source: String,
)

/** One holding for holdings.csv. */
data class CsvHolding(
    val name: String, val type: String, val group: String, val invested: Money, val worth: Money?, val worthOn: LocalDate?,
    val repeatingAmount: Money?, val repeats: String?, val paidFrom: String?, val start: LocalDate?, val tenureMonths: Int?, val matures: LocalDate?,
    val atMaturity: String?, val ratePct: String?, val units: String?, val reach: String, val emergency: Money, val notes: String,
)

/** One account for accounts.csv. */
data class CsvAccount(val name: String, val bank: String, val kind: String, val last4: String?, val balance: Money?, val balanceOn: LocalDate?, val emergency: Money)

/** One repeating item for repeating.csv. */
data class CsvRepeat(
    val name: String, val kind: String, val amount: Money, val repeats: String, val day: Int?, val starts: LocalDate?, val ends: LocalDate?,
    val account: String, val paidFrom: String?, val category: String?, val addsTo: String?, val tags: List<String>, val paused: Boolean,
)

/**
 * R7-18, R7-20: the CSV files for an export of spends, wealth or both. Each file's header is exactly the columns its
 * README section explains, in the same order, so the README is always right about the data.
 */
object CsvTables {
    fun rupees(m: Money?): String = m?.toBigDecimal()?.setScale(2)?.toPlainString() ?: ""
    private fun line(v: List<Any?>) = v.joinToString(",") { Csv.escape(it?.toString() ?: "") }
    private fun table(doc: FileDoc, rows: List<List<Any?>>): String = buildString {
        appendLine(line(doc.columns.map { it.name }))
        for (r in rows) {
            require(r.size == doc.columns.size) { "${doc.file}: ${r.size} values for ${doc.columns.size} columns" }
            appendLine(line(r))
        }
    }

    fun repeatsLabel(unit: String, step: Int): String = when {
        step == 1 && unit == "WEEK" -> "weekly"
        step == 1 && unit == "MONTH" -> "monthly"
        step == 3 && unit == "MONTH" -> "quarterly"
        step == 6 && unit == "MONTH" -> "every 6 months"
        step == 1 && unit == "YEAR" -> "yearly"
        step == 1 && unit == "DAY" -> "daily"
        else -> "every $step ${unit.lowercase()}s"
    }

    fun transactions(rows: List<CsvTxn>): String = table(ExportReadme.transactions, rows.sortedByDescending { it.at }.map { t ->
        listOf(
            t.at.toLocalDate(), "%02d:%02d".format(t.at.hour, t.at.minute), t.type.name.lowercase(), rupees(t.amount), t.payee, t.account,
            t.toAccount, if (t.type.isMove) "" else t.category, t.tags.joinToString(";"), t.note,
            if (t.type == TxnType.EXPENSE || t.type == TxnType.REFUND) "yes" else "no",
            when (t.invest) { PaidFrom.BANK -> "bank"; PaidFrom.SALARY -> "salary"; null -> "" }, t.source.lowercase(),
        )
    })

    fun holdings(rows: List<CsvHolding>): String {
        val total = rows.sumOf { it.worth?.paise ?: 0L }
        return table(ExportReadme.holdings, rows.sortedByDescending { it.worth?.paise ?: 0L }.map { h ->
            listOf(
                h.name, h.type, h.group, rupees(h.invested), rupees(h.worth), h.worthOn,
                if (total > 0 && h.worth != null) java.math.BigDecimal(h.worth.paise * 100.0 / total).setScale(1, java.math.RoundingMode.HALF_UP).toPlainString() else "",
                rupees(h.repeatingAmount), h.repeats, h.paidFrom, h.start,
                when { h.tenureMonths != null -> app.trackit.core.wealth.Tenure.label(h.tenureMonths); h.matures == null -> "No end"; else -> "" }, h.matures,
                h.atMaturity ?: "nothing", h.ratePct, h.units, h.reach, rupees(h.emergency), h.notes,
            )
        })
    }

    fun accounts(rows: List<CsvAccount>): String = table(ExportReadme.accounts, rows.map { a ->
        listOf(a.name, a.bank, a.kind.lowercase(), a.last4, rupees(a.balance), a.balanceOn, rupees(a.emergency))
    })

    fun repeating(rows: List<CsvRepeat>): String = table(ExportReadme.repeating, rows.map { r ->
        listOf(
            r.name, r.kind.lowercase(), rupees(r.amount), r.repeats, r.day, r.starts, r.ends, r.account, r.paidFrom, r.category, r.addsTo,
            r.tags.joinToString(";"), if (r.paused) "yes" else "no",
        )
    })

    /**
     * The files in the zip, README first. Spends: transactions and repeating items. Wealth: holdings, accounts and
     * repeating items. Both: all four.
     */
    fun files(
        scope: ExportScope, period: String, made: String,
        txns: List<CsvTxn>, holdings: List<CsvHolding>, accounts: List<CsvAccount>, repeating: List<CsvRepeat>,
    ): Map<String, String> {
        val out = LinkedHashMap<String, String>()
        out["README.md"] = ExportReadme.text(scope, period, made)
        for (f in ExportReadme.files(scope)) out["${f.file}.csv"] = when (f.file) {
            "transactions" -> transactions(txns)
            "holdings" -> holdings(holdings)
            "accounts" -> accounts(accounts)
            else -> repeating(if (scope == ExportScope.SPENDS) repeating.filter { it.kind.uppercase() != "INVESTMENT" } else if (scope == ExportScope.WEALTH) repeating.filter { it.kind.uppercase() == "INVESTMENT" } else repeating)
        }
        return out
    }
}
