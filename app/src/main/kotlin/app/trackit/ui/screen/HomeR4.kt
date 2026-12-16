package app.trackit.ui.screen

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.trackit.core.format.Rupees
import app.trackit.core.model.Money
import app.trackit.ui.component.BudgetRing
import app.trackit.ui.component.CardShape
import app.trackit.ui.component.Chev
import app.trackit.ui.component.FitText
import app.trackit.ui.component.SmallButton
import app.trackit.ui.component.moneyText
import app.trackit.ui.theme.AppIcons
import app.trackit.ui.theme.Ink
import app.trackit.ui.theme.T

internal val OTHER = Color(0xFF8A8073)
internal val BANKS = Color(0xFF7AA7FF)
internal val HELD = listOf(Color(0xFF7AD3A8), Color(0xFFE8C07A), Color(0xFF6FC3FF))

@Composable
private fun CardHead(label: String, note: String? = null) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = T.label.copy(fontSize = 13.sp), color = Ink.textMuted, modifier = Modifier.weight(1f), maxLines = 1)
        if (note != null) Text(note, style = T.small, color = Ink.textMuted, maxLines = 1, modifier = Modifier.testTag("card_note"))
        Spacer(Modifier.width(6.dp))
        Chev()
    }
}

/** A thin bar split into parts, sized by amount. */
@Composable
fun MixBar(parts: List<Slice>, height: Int = 8) {
    val total = parts.sumOf { it.paise }.coerceAtLeast(1)
    Row(Modifier.fillMaxWidth().height(height.dp).clip(RoundedCornerShape((height / 2).dp)).background(Ink.outline).clearAndSetSemantics { }, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        parts.forEach { p -> Box(Modifier.weight((p.paise.toFloat() / total).coerceAtLeast(0.01f)).fillMaxHeight().background(p.color)) }
    }
}

/** Names under a bar, each with its colour; a percent after the name when asked for. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MixLegend(parts: List<Slice>, percent: Boolean, tag: String) {
    val total = parts.sumOf { it.paise }.coerceAtLeast(1)
    FlowRow(Modifier.fillMaxWidth().testTag(tag), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        parts.forEach { p ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(8.dp).clip(RoundedCornerShape(2.dp)).background(p.color))
                Spacer(Modifier.width(5.dp))
                Text(if (percent) "${p.name} ${app.trackit.core.format.Share.text(p.paise, total)}" else p.name, style = T.small, color = Ink.textSecondary, maxLines = 1)
            }
        }
    }
}

/**
 * Home's Spends card (R4-9): kept to three things, as the owner asked on approval: spent against the budget, what is
 * left, and where most of it went (names only). Pace, came in and amounts per category stay on Spends. Tap opens Spends.
 */
@Composable
fun SpendsCard4(b: BudgetView, mix: List<Slice>, hidden: Boolean, monthName: String, onOpen: () -> Unit, onSet: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().clip(CardShape).background(Ink.surface).clickable(role = Role.Button, onClickLabel = "Open spends", onClick = onOpen)
            .padding(16.dp).testTag("budget_card"),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        CardHead("Spends · $monthName")
        if (b.cap == null) {
            FitText(moneyText(b.spent, hidden), T.amountL.copy(fontSize = 28.sp), tag = "spent_amount")
            SmallButton("Set a monthly budget", onSet)
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.Bottom) {
                        FitText(if (hidden) "${b.percentSpent}%" else Rupees.format(b.spent), T.amountL.copy(fontSize = 28.sp), modifier = Modifier.weight(1f, fill = false), tag = "spent_amount")
                        Spacer(Modifier.width(6.dp))
                        Text(if (hidden) "spent" else "of ${Rupees.format(b.cap)}", style = T.label, color = Ink.textMuted, maxLines = 1, modifier = Modifier.padding(bottom = 4.dp))
                    }
                    val left = b.left!!
                    Text(
                        when {
                            left.isNegative && hidden -> "Over budget"
                            left.isNegative -> "${Rupees.format(-left)} over"
                            hidden -> "${b.percentLeft}% left"
                            else -> "${Rupees.format(left)} left"
                        },
                        style = T.label.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold), color = if (left.isNegative) Ink.warning else Ink.wealth, maxLines = 1,
                        modifier = Modifier.testTag("left_line"),
                    )
                }
                Spacer(Modifier.width(14.dp))
                BudgetRing(b.fraction, "${b.percentSpent}%", "", size = 64.dp, topStyle = T.label.copy(fontSize = 13.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold))
            }
        }
        if (mix.isNotEmpty()) {
            MixBar(mix)
            MixLegend(mix, percent = false, tag = "spend_mix")
        }
    }
}

/** A small line of net worth at each known month end. */
@Composable
fun Sparkline(values: List<Long>, color: Color = Ink.wealth) {
    Canvas(Modifier.size(width = 112.dp, height = 40.dp).clearAndSetSemantics { }) {
        if (values.size < 2) return@Canvas
        val lo = values.min().toFloat(); val hi = values.max().toFloat()
        val span = (hi - lo).takeIf { it > 0f } ?: 1f
        fun pt(i: Int) = Offset(i * size.width / (values.size - 1), size.height - 4f - (values[i] - lo) / span * (size.height - 8f))
        val line = Path().apply { values.indices.forEach { i -> val p = pt(i); if (i == 0) moveTo(p.x, p.y) else lineTo(p.x, p.y) } }
        val fill = Path().apply { addPath(line); lineTo(size.width, size.height); lineTo(0f, size.height); close() }
        drawPath(fill, color.copy(alpha = 0.10f))
        drawPath(line, color, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round))
    }
}

/**
 * Home's Net worth card (R4-9): the amount, its growth on a line of its own (never cut), a small line of the last
 * months and what it is made of. Before any investment is added it says "not complete" and asks for them, so a
 * bank-only number is never shown as the whole net worth. Tap opens Wealth.
 */
@Composable
fun WorthCard4(s: HomeState, hidden: Boolean, onOpen: () -> Unit, onAdd: () -> Unit) {
    val partial = !s.hasHoldings
    Column(
        Modifier.fillMaxWidth().clip(CardShape).background(Ink.surface).clickable(role = Role.Button, onClickLabel = "Open wealth", onClick = onOpen)
            .padding(16.dp).testTag("worth_card"),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        CardHead("Net worth", if (partial && s.netWorth != null) "not complete" else null)
        if (s.netWorth == null) {
            Text("Add a bank balance or an investment to see it", style = T.body, color = Ink.textSecondary)
            return@Column
        }
        Row(verticalAlignment = Alignment.Bottom) {
            Column(Modifier.weight(1f)) {
                FitText(if (hidden) "••••" else Rupees.format(s.netWorth), T.amountL.copy(fontSize = 28.sp), tag = "worth_amount")
                val g = s.growth
                val ch = g.change
                val line = when {
                    partial -> "Bank accounts and cash only"
                    g.enough && ch != null && hidden -> (g.percentText() ?: "") + " in ${g.windowText()}"
                    g.enough && ch != null -> (if (ch.isNegative) "−" else "+") + Rupees.format(Money(kotlin.math.abs(ch.paise))) + " in ${g.windowText()}"
                    else -> "Growth shows after a few weeks"
                }
                Text(line, style = T.label, color = if (!partial && g.enough && ch?.isNegative == true) Ink.warning else if (!partial && g.enough) Ink.wealth else Ink.textSecondary, modifier = Modifier.testTag("growth_line"))
            }
            if (!partial && s.spark.size >= 2) { Spacer(Modifier.width(12.dp)); Sparkline(s.spark) }
        }
        if (partial) {
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Ink.spend.copy(alpha = 0.08f))
                    .clickable(role = Role.Button, onClickLabel = "Add investments", onClick = onAdd).padding(12.dp).testTag("investments_missing"),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(AppIcons.get("info"), null, tint = Ink.spend, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("Investments not added yet", style = T.bodyM.copy(fontSize = 14.sp), color = Ink.text)
                    Text("Mutual funds, FDs, EPF, PPF, NPS. Add them to see your real net worth.", style = T.small, color = Ink.textSecondary)
                }
            }
        } else if (s.worthMix.size > 1) {
            MixBar(s.worthMix)
            MixLegend(s.worthMix, percent = true, tag = "worth_mix")
        }
        s.cardDues?.let { if (!partial || it.paise > 0) Text("After ${moneyText(it, hidden)} card dues", style = T.small, color = Ink.textMuted) }
    }
}
