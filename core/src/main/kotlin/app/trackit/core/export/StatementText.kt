package app.trackit.core.export

import app.trackit.core.format.Rupees
import app.trackit.core.model.TxnType

/** One transaction as it is printed in the PDF: every detail, already worded (EX-2). */
data class PrintRow(
    val date: String,
    val payee: String,
    val note: String,
    val account: String,
    val categoryAndTags: String,
    val amount: String,
)

/** Everything the PDF says, in order: the summary first, then every transaction. Drawing is left to the app. */
data class StatementText(
    val title: String,
    val subtitle: String,
    val filters: String?,
    val totals: List<Pair<String, String>>,
    val categories: List<Triple<String, String, String>>,
    val rows: List<PrintRow>,
    val footer: String,
) {
    companion object {
        private fun month(m: Int) = java.time.Month.of(m).name.take(3).lowercase().replaceFirstChar { it.uppercase() }

        fun of(s: Statement): StatementText {
            val rows = s.lines.map { l ->
                val amt = Rupees.format(l.amount)
                PrintRow(
                    date = "${l.at.dayOfMonth} ${month(l.at.monthValue)} ${l.at.year}",
                    payee = l.payee.ifBlank { "Transaction" },
                    note = l.note,
                    account = l.account.ifBlank { "No account" },
                    categoryAndTags = (listOf(
                        when (l.type) {
                            TxnType.TRANSFER -> "Transfer"
                            TxnType.CARD_PAYMENT -> "Card payment"
                            TxnType.REFUND -> "Refund" + (l.category?.let { " · $it" } ?: "")
                            else -> l.category ?: "No category"
                        },
                    ) + l.tags.map { "#$it" }).joinToString(" "),
                    amount = when (l.type) {
                        TxnType.INCOME, TxnType.REFUND -> "+$amt"
                        else -> amt
                    },
                )
            }
            val n = s.lines.size
            return StatementText(
                title = "Track-it statement",
                subtitle = s.range.label(),
                filters = s.filters.takeIf { it.isNotEmpty() }?.joinToString(", ")?.let { "Only: $it" },
                totals = listOf("Spent" to Rupees.format(s.spent), "Came in" to Rupees.format(s.cameIn)) +
                    (if (s.invested.paise > 0) listOf("Invested" to Rupees.format(s.invested)) else emptyList()) +
                    listOf("Left over" to Rupees.format(s.leftOver)),
                categories = s.categories.map { Triple(it.name, if (it.count == 1) "1 payment" else "${it.count} payments", Rupees.format(it.amount)) },
                rows = rows,
                footer = (if (n == 1) "1 transaction" else "$n transactions") + ". Moves between your own accounts and card bill payments are never counted as spending or income.",
            )
        }
    }
}
