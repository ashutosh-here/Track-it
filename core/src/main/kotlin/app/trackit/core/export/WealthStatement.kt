package app.trackit.core.export

import app.trackit.core.format.Rupees
import app.trackit.core.model.Money
import app.trackit.core.wealth.Liquidity
import java.time.LocalDate

/** One holding or account as the wealth part of the PDF sees it (R7-19). */
data class WealthLine(
    val name: String, val type: String, val worth: Money, val invested: Money?, val days: Int, val penalty: Boolean,
    val matures: LocalDate? = null, val repeats: String? = null, val emergency: Money = Money.ZERO,
)

data class Share(val label: String, val amount: Money, val pct: Int, val count: Int)

/**
 * R7-19: the wealth part of an export: totals, each type's share (for the pie and the bars), how quickly each
 * amount can be taken out, and every holding. Card dues are owed, so they come off net worth.
 */
data class WealthStatement(
    val on: LocalDate,
    val total: Money,
    val owed: Money,
    val netWorth: Money,
    val invested: Money,
    val emergency: Money,
    val byType: List<Share>,
    val byReach: List<Share>,
    val lines: List<WealthLine>,
) {
    companion object {
        fun build(on: LocalDate, lines: List<WealthLine>, owed: Money = Money.ZERO): WealthStatement {
            val l = lines.filter { it.worth.paise > 0 }.sortedByDescending { it.worth.paise }
            val total = l.sumOf { it.worth.paise }
            fun pct(a: Long) = if (total > 0) Math.round(a * 100.0 / total).toInt() else 0
            val byType = l.groupBy { it.type }.map { (t, x) -> x.sumOf { it.worth.paise }.let { a -> Share(t, Money(a), pct(a), x.size) } }
                .sortedByDescending { it.amount.paise }
            val byReach = Liquidity.groups(l.map { Liquidity.Item(it.name, it.worth, it.days) })
                .map { Share(it.group.label, it.amount, it.share, it.items.size) }
            return WealthStatement(
                on, Money(total), owed, Money(total - owed.paise), Money(l.sumOf { it.invested?.paise ?: 0L }),
                Money(l.sumOf { it.emergency.paise }), byType, byReach, l,
            )
        }
    }
}

/** Everything the wealth pages of the PDF say, already worded. */
data class WealthText(
    val title: String,
    val subtitle: String,
    val totals: List<Pair<String, String>>,
    /** label, share text, amount, and the fraction for the pie and bars. */
    val types: List<WealthShareRow>,
    val reach: List<WealthShareRow>,
    val rows: List<List<String>>,
    val footer: String,
) {
    companion object {
        val headers = listOf("Holding", "Type", "Take out in", "Matures", "Worth")

        fun of(w: WealthStatement): WealthText = WealthText(
            title = "Track-it wealth",
            subtitle = "As on ${w.on.dayOfMonth} ${w.on.month.name.take(3).lowercase().replaceFirstChar { it.uppercase() }} ${w.on.year}",
            totals = buildList {
                add("Net worth" to Rupees.format(w.netWorth))
                if (w.owed.paise > 0) add("Card dues" to Rupees.format(w.owed))
                add("Emergency money" to Rupees.format(w.emergency))
            },
            types = w.byType.map { WealthShareRow(it.label, app.trackit.core.format.Share.text(it.amount.paise, w.total.paise), Rupees.format(it.amount), if (w.total.paise > 0) it.amount.paise.toDouble() / w.total.paise else 0.0, it.count) },
            reach = w.byReach.map { WealthShareRow(it.label, app.trackit.core.format.Share.text(it.amount.paise, w.total.paise), Rupees.format(it.amount), if (w.total.paise > 0) it.amount.paise.toDouble() / w.total.paise else 0.0, it.count) },
            rows = w.lines.map { l ->
                listOf(
                    l.name, l.type, Liquidity.label(l.days, l.penalty),
                    l.matures?.let { "${it.dayOfMonth} ${it.month.name.take(3).lowercase().replaceFirstChar { c -> c.uppercase() }} ${it.year}" } ?: "",
                    Rupees.format(l.worth),
                )
            },
            footer = "${w.lines.size} ${if (w.lines.size == 1) "item" else "items"}. Worth is the latest value you entered or the bank last reported.",
        )
    }
}

data class WealthShareRow(val label: String, val share: String, val amount: String, val fraction: Double, val count: Int)
