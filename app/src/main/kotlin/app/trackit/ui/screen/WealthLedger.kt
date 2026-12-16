package app.trackit.ui.screen

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.trackit.core.format.Rupees
import app.trackit.core.ledger.Line
import app.trackit.core.ledger.Why
import app.trackit.core.model.Money
import app.trackit.data.LedgerView
import app.trackit.ui.component.Caption
import app.trackit.ui.component.Fmt
import app.trackit.ui.component.Hairline
import app.trackit.ui.component.Row3
import app.trackit.ui.component.RowsCard
import app.trackit.ui.component.SecondaryButton
import app.trackit.ui.component.Tile
import app.trackit.ui.theme.Ink
import app.trackit.ui.theme.T
import java.time.LocalDate

/** What each kind of change is called in the ledger (R11-8b). */
/** R13-4f: money taken out of a holding (for a used goal, say) reads as taken out, not as a negative "Put in". */
fun whyLabel(w: Why, paise: Long): String = if (w == Why.PUT_IN && paise < 0) "Taken out" else whyLabel(w)

fun whyLabel(w: Why): String = when (w) {
    Why.SALARY -> "Salary"
    Why.INCOME -> "Income"
    Why.SPEND -> "Spend"
    Why.REFUND -> "Refund"
    Why.MOVE_IN -> "Moved in"
    Why.MOVE_OUT -> "Moved out"
    Why.CARD_SPEND -> "Card spend, owed"
    Why.CARD_BILL -> "Card bill paid"
    Why.PUT_IN -> "Put in"
    Why.MARKET -> "Market"
    Why.BALANCE_HAND -> "Balance you set"
    Why.BALANCE_BANK -> "Balance from your bank"
    Why.ASSUMED -> "Taken as paid"
}

private fun whyIcon(w: Why): String = when (w) {
    Why.SALARY, Why.INCOME, Why.REFUND -> "wallet"
    Why.SPEND -> "bag"
    Why.CARD_SPEND -> "card"
    Why.MOVE_IN, Why.MOVE_OUT, Why.CARD_BILL -> "swap"
    Why.PUT_IN, Why.MARKET -> "trend"
    else -> "edit"
}

/**
 * R11-8: the ledger at the bottom of Wealth. Every plus and minus in the period with what caused it and on which
 * account or holding, and a line showing that the start plus the changes is exactly today's net worth.
 */
@Composable
fun LedgerSection(v: LedgerView, hidden: Boolean, periodText: String, open: (Line) -> Unit) {
    var shown by remember(v.from) { mutableIntStateOf(8) }
    fun m(x: Long) = if (hidden) "••••" else Rupees.format(Money(x))
    fun signed(x: Long) = if (hidden) "••••" else (if (x < 0) "−" + Rupees.format(Money(-x)) else "+" + Rupees.format(Money(x)))
    Caption("What changed your net worth · ${periodText.lowercase()}")
    RowsCard(Modifier.testTag("ledger_section")) {
        Column(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            SumRow("At the start", m(v.sums.start), "ledger_start")
            SumRow("Changes below", signed(v.sums.lines), "ledger_changes")
            SumRow("Net worth now", m(v.sums.end), "ledger_end", strong = true)
            // By reason, largest first, so the cause is clear without reading every line.
            // Money taken out of a holding is its own reason, not a negative "Put in" (R13-4j).
            val byWhy = v.lines.groupBy { whyLabel(it.why, it.paise) }.mapValues { (_, l) -> l.sumOf { it.paise } }.filterValues { it != 0L }
                .entries.sortedByDescending { kotlin.math.abs(it.value) }
            if (byWhy.isNotEmpty()) Text(
                byWhy.joinToString(" · ") { "${it.key} ${signed(it.value)}" },
                style = T.small, color = Ink.textSecondary, modifier = Modifier.testTag("ledger_reasons"),
            )
        }
        if (v.lines.isEmpty()) {
            Hairline()
            Text("Nothing changed in this period.", style = T.label, color = Ink.textMuted, modifier = Modifier.padding(vertical = 14.dp))
        }
        for (l in v.lines.take(shown)) {
            Hairline()
            val date = Fmt.date(java.time.Instant.ofEpochMilli(l.atMillis).atZone(java.time.ZoneId.systemDefault()).toLocalDate(), LocalDate.now())
            Row3(
                l.label.ifBlank { whyLabel(l.why, l.paise) }, "${whyLabel(l.why, l.paise)} · ${l.bookName} · $date",
                lead = { Tile(whyIcon(l.why), if (l.paise < 0) Ink.spend else Ink.wealth) },
                onClick = if (l.txnId != null || l.holdingId != null || l.accountId != null) ({ open(l) }) else null,
            ) {
                Text(signed(l.paise), style = T.amountS, color = if (l.paise < 0) Ink.spend else Ink.wealth, maxLines = 1,
                    modifier = Modifier.testTag("ledger_line"))
            }
        }
    }
    if (v.lines.size > shown) SecondaryButton("Show ${minOf(20, v.lines.size - shown)} more of ${v.lines.size - shown}", { shown += 20 }, Modifier.testTag("ledger_more"))
}

@Composable
private fun SumRow(label: String, value: String, tag: String, strong: Boolean = false) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = if (strong) T.bodyM else T.body, color = if (strong) Ink.text else Ink.textSecondary, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.width(8.dp))
        Text(value, style = if (strong) T.amount else T.amountS, color = Ink.text, maxLines = 1, modifier = Modifier.testTag(tag))
    }
}
