package app.trackit.ui.component

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.trackit.core.format.Rupees
import app.trackit.core.model.Money
import app.trackit.data.HideState
import app.trackit.ui.theme.AppIcons
import app.trackit.ui.theme.Ink
import app.trackit.ui.theme.T

// Round 2 building blocks: category icons (R2-20), the budget ring (R2-26, R2-28) and hidden amounts (R2-25).

/** Which amounts the closed eye hides now. Screens read it; the eye and the sheet change it. */
val LocalHide = compositionLocalOf { HideState(on = false, wealth = true, spends = true, txns = false) }

/** "₹4,500", or dots when [hidden]. */
fun moneyText(m: Money, hidden: Boolean, sign: String = ""): String = if (hidden) "••••" else sign + Rupees.format(m)

/** A category's icon on a soft square of its colour. */
@Composable
fun CategoryIcon(icon: String, color: Color, size: Dp = 40.dp, modifier: Modifier = Modifier, round: Boolean = false) {
    Box(
        modifier.size(size).clip(if (round) CircleShape else RoundedCornerShape(size * 0.3f)).background(Ink.tint(color, 0.18f)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(AppIcons.get(icon.ifBlank { "dots" }), null, tint = color, modifier = Modifier.size(size * 0.5f))
    }
}

/** A bank's first letter on a circle of its colour, as on the Accounts and Wealth screens. */
@Composable
fun BankBadge(name: String, color: Color, size: Dp = 40.dp) {
    Box(Modifier.size(size).clip(CircleShape).background(Ink.tint(color, 0.2f)), contentAlignment = Alignment.Center) {
        Text(name.trim().take(1).uppercase(), style = T.bodyM, color = color)
    }
}

/** The ring of how much of the month's budget is spent, with two lines of text in the middle. */
@Composable
fun BudgetRing(fraction: Double, top: String, bottom: String, size: Dp = 150.dp, color: Color = Ink.spend, topStyle: TextStyle = T.amountM) {
    Box(Modifier.size(size).semantics { contentDescription = "$top $bottom" }, contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(size)) {
            val w = this.size.minDimension * 0.09f
            val inset = w / 2
            val arc = Size(this.size.width - w, this.size.height - w)
            drawArc(Ink.surfaceSelected, 0f, 360f, false, Offset(inset, inset), arc, style = Stroke(w))
            val sweep = (fraction.coerceIn(0.0, 1.0) * 360).toFloat()
            if (sweep > 0) drawArc(if (fraction > 1) Ink.warning else color, -90f, sweep, false, Offset(inset, inset), arc, style = Stroke(w, cap = StrokeCap.Round))
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            // Round 4: the figure inside the ring drops its paise and shrinks to fit inside the ring, never over it.
            val whole = if (top.contains('.')) moneyShortForms(top).firstOrNull() ?: top else top
            FitText(whole, topStyle, Ink.text, Modifier.widthIn(max = size * 0.7f), tag = "ring_amount")
            Text(bottom, style = T.label, color = Ink.textSecondary, maxLines = 1)
        }
    }
}

/** The eye in a screen header: a tap closes or opens it, a long press opens what it hides (R2-25). */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun EyeButton(on: Boolean, onToggle: () -> Unit, onSettings: () -> Unit) {
    Box(
        Modifier.size(48.dp).clip(CircleShape).background(Ink.surface)
            .combinedClickable(role = Role.Button, onClickLabel = if (on) "Show amounts" else "Hide amounts", onLongClick = onSettings, onClick = onToggle)
            .semantics { contentDescription = if (on) "Show amounts" else "Hide amounts" },
        contentAlignment = Alignment.Center,
    ) {
        Icon(AppIcons.get(if (on) "eyeoff" else "eye"), null, tint = Ink.text, modifier = Modifier.size(22.dp))
    }
}

/** A round header button with one of the design's icons. */
@Composable
fun HeaderButton(icon: String, label: String, onClick: () -> Unit) {
    Box(
        Modifier.size(48.dp).clip(CircleShape).background(Ink.surface).clickable(role = Role.Button, onClick = onClick).semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) { Icon(AppIcons.get(icon), null, tint = Ink.text, modifier = Modifier.size(22.dp)) }
}

@Composable
fun CheckRow(title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable(role = Role.Checkbox) { onChange(!checked) }
            .semantics { toggleableState = ToggleableState(checked); role = Role.Checkbox }.padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(28.dp).clip(RoundedCornerShape(8.dp))
                .background(if (checked) Ink.wealth else Color.Transparent)
                .border(2.dp, if (checked) Ink.wealth else Ink.outlineStrong, RoundedCornerShape(8.dp)),
            contentAlignment = Alignment.Center,
        ) { if (checked) Icon(AppIcons.get("check"), null, tint = Ink.onWealth, modifier = Modifier.size(18.dp)) }
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = T.bodyM.copy(fontSize = T.bar.fontSize), color = Ink.text)
            Text(subtitle, style = T.label, color = Ink.textSecondary)
        }
    }
}

/** The three hide checkboxes, in any mix (R2-25). */
@Composable
fun HideChoices(h: HideState, onChange: (wealth: Boolean, spends: Boolean, txns: Boolean) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        CheckRow("Wealth amounts", "Net worth and balances show only growth, like +4.1%", h.wealth) { onChange(it, h.spends, h.txns) }
        CheckRow("Spend amounts", "Budget and categories show percent, like 62% spent", h.spends) { onChange(h.wealth, it, h.txns) }
        CheckRow("Transaction amounts", "Each transaction's amount shows as dots", h.txns) { onChange(h.wealth, h.spends, it) }
        Text(
            "Tick any mix. With nothing ticked, closing the eye hides nothing. Tap the eye on Home, Spends or Wealth to switch.",
            style = T.label, color = Ink.textSecondary, modifier = Modifier.padding(top = 8.dp),
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HideSheet(h: HideState, onChange: (Boolean, Boolean, Boolean) -> Unit, onDone: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDone, containerColor = Ink.surface) {
        Column(Modifier.padding(start = 20.dp, end = 20.dp, bottom = 20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Hide amounts", style = T.titleS, color = Ink.text)
            Text("Tap the eye to turn hiding on or off. It hides what you tick here.", style = T.body, color = Ink.textSecondary)
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Ink.surfaceRaised).padding(horizontal = 16.dp)) {
                HideRow("trend", Ink.wealth, "Wealth", "Net worth, balances, investments", h.wealth) { onChange(it, h.spends, h.txns) }
                Box(Modifier.fillMaxWidth().height(1.dp).background(Ink.outline))
                HideRow("pie", Ink.spend, "Spends", "Budget, totals; shows percent instead", h.spends) { onChange(h.wealth, it, h.txns) }
                Box(Modifier.fillMaxWidth().height(1.dp).background(Ink.outline))
                HideRow("receipt", Ink.textSecondary, "Transactions", "Amounts in lists", h.txns) { onChange(h.wealth, h.spends, it) }
            }
            PrimaryButton("Done", onDone, Modifier.fillMaxWidth())
        }
    }
}

/** One choice in the Hide sheet (R3-48): icon, what it hides, and a checkbox. */
@Composable
private fun HideRow(icon: String, color: Color, title: String, sub: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 60.dp).clickable(role = Role.Checkbox) { onChange(!checked) }
            .semantics { toggleableState = ToggleableState(checked); role = Role.Checkbox }.padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(AppIcons.get(icon), null, tint = color, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = T.bodyM, color = Ink.text)
            Text(sub, style = T.small, color = Ink.textMuted)
        }
        Box(
            Modifier.size(26.dp).clip(RoundedCornerShape(8.dp))
                .background(if (checked) Ink.wealth else Color.Transparent)
                .border(2.dp, if (checked) Ink.wealth else Ink.outlineStrong, RoundedCornerShape(8.dp)),
            contentAlignment = Alignment.Center,
        ) { if (checked) Icon(AppIcons.get("check"), null, tint = Ink.onWealth, modifier = Modifier.size(18.dp)) }
    }
}

/** A steady colour for a bank's badge, by its short name. */
fun bankColor(bank: String): Color = when (bank.lowercase().trim()) {
    "hdfc" -> Color(0xFF7FA7F5)
    "sbi", "sbi card" -> Color(0xFF6CC3F0)
    "icici" -> Color(0xFFF0936C)
    "kotak" -> Color(0xFFF07C7C)
    "axis" -> Color(0xFF6FD3B8)
    "au" -> Color(0xFFE7A6F0)
    "cash" -> Ink.spend
    else -> listOf(Color(0xFF9ED6B0), Color(0xFFB79CF2), Color(0xFFF2C46B), Color(0xFF7FD6D0), Color(0xFFF29CB9))[Math.floorMod(bank.lowercase().hashCode(), 5)]
}
