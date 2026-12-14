package app.trackit.ui.component

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.trackit.core.format.Rupees
import app.trackit.core.model.Money
import app.trackit.ui.theme.Ink
import app.trackit.ui.theme.T

/** One bar of a tappable chart (R5-1, R5-2, R5-9). */
data class TapBar(val label: String, val value: Money, val key: String = label, val faint: Boolean = false)

/**
 * Bars with the amount printed above each one, every bar tappable (R5-1). The picked bar is full colour, the rest
 * dimmed, so the eye goes to the amount the user asked about. More than [fit] bars scroll sideways, newest in view.
 */
@Composable
fun TapBars(
    bars: List<TapBar>, selected: String?, onTap: (TapBar) -> Unit, hidden: Boolean,
    color: Color = Ink.spend, modifier: Modifier = Modifier, height: androidx.compose.ui.unit.Dp = 150.dp, fit: Int = 7,
    line: Money? = null, tag: String = "tap_bars",
) {
    if (bars.isEmpty()) return
    val max = (bars.maxOf { it.value.paise }.coerceAtLeast(line?.paise ?: 0)).coerceAtLeast(1)
    BoxWithConstraints(modifier.fillMaxWidth().testTag(tag)) {
        val scroll = bars.size > fit
        val slot = if (scroll) maxWidth / fit else maxWidth / bars.size
        val state = rememberScrollState()
        LaunchedEffect(bars.size) { if (scroll) state.scrollTo(state.maxValue) }
        Row(
            (if (scroll) Modifier.horizontalScroll(state) else Modifier.fillMaxWidth()).height(height),
            verticalAlignment = Alignment.Bottom,
        ) {
            for (b in bars) {
                val on = selected == null || selected == b.key
                val picked = selected == b.key
                Column(
                    Modifier.width(slot).fillMaxHeight().clickable(role = Role.Button) { onTap(b) }
                        .semantics { contentDescription = "${b.label} ${Rupees.format(b.value)}"; this.selected = picked }
                        .testTag("bar_${b.key}"),
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Bottom,
                ) {
                    Text(
                        if (hidden) "" else Rupees.compact(b.value), style = T.small.copy(fontSize = 11.sp, fontWeight = if (picked) FontWeight.SemiBold else FontWeight.Normal),
                        color = if (picked) Ink.text else Ink.textMuted, maxLines = 1, softWrap = false, overflow = TextOverflow.Clip, textAlign = TextAlign.Center,
                    )
                    val f = (b.value.paise.coerceAtLeast(0).toFloat() / max).coerceIn(0.02f, 1f)
                    Box(Modifier.fillMaxWidth().weight(1f).padding(top = 4.dp), contentAlignment = Alignment.BottomCenter) {
                        Box(
                            Modifier.fillMaxWidth(0.56f).fillMaxHeight(f).clip(RoundedCornerShape(6.dp))
                                .background(if (b.faint) color.copy(alpha = 0.18f) else if (on) color else color.copy(alpha = 0.35f)),
                        )
                        // R7-15: a target, such as the emergency target, as a dashed line across every bar.
                        if (line != null && line.paise > 0) {
                            val lf = (line.paise.toFloat() / max).coerceIn(0f, 1f)
                            val lineColor = Ink.text.copy(alpha = 0.75f)
                            androidx.compose.foundation.Canvas(Modifier.matchParentSize()) {
                                val y = size.height * (1f - lf)
                                drawLine(
                                    lineColor, androidx.compose.ui.geometry.Offset(0f, y), androidx.compose.ui.geometry.Offset(size.width, y),
                                    strokeWidth = 1.5.dp.toPx(), pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 4.dp.toPx())),
                                )
                            }
                        }
                    }
                    Text(
                        b.label, style = T.small, color = if (picked) Ink.text else Ink.textMuted, maxLines = 1, softWrap = false,
                        overflow = TextOverflow.Clip, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 4.dp),
                    )
                }
            }
        }
    }
}

/** A labelled horizontal bar per item, value at the end, each row tappable (R5-9). */
data class HBar(val label: String, val value: Money, val sub: String? = null, val color: Color = Ink.spend, val key: String = label)

@Composable
fun HBars(items: List<HBar>, hidden: Boolean, onTap: ((HBar) -> Unit)? = null, selected: String? = null, modifier: Modifier = Modifier, tag: String = "h_bars") {
    if (items.isEmpty()) return
    val max = items.maxOf { it.value.paise }.coerceAtLeast(1)
    Column(modifier.fillMaxWidth().testTag(tag), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        for (i in items) {
            val picked = selected == i.key
            Column(
                Modifier.fillMaxWidth().then(if (onTap != null) Modifier.clickable(role = Role.Button) { onTap(i) } else Modifier)
                    .semantics { contentDescription = "${i.label} ${Rupees.format(i.value)}"; this.selected = picked }.testTag("hbar_${i.key}"),
                verticalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                // The amount keeps its room; the label and the line under it share what is left (layout check at 360 dp, font 1.3).
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f).padding(end = 8.dp)) {
                        Text(i.label, style = T.label, color = if (picked) Ink.text else Ink.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        i.sub?.takeIf { it.isNotBlank() }?.let { Text(it, style = T.small, color = Ink.textMuted, maxLines = 2, overflow = TextOverflow.Ellipsis) }
                    }
                    Text(if (hidden) "•••" else Rupees.format(i.value), style = T.amountS, color = Ink.text, maxLines = 1, softWrap = false)
                }
                Box(Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)).background(Ink.surfaceRaised)) {
                    Box(Modifier.fillMaxWidth((i.value.paise.coerceAtLeast(0).toFloat() / max).coerceIn(0.01f, 1f)).fillMaxHeight().clip(RoundedCornerShape(3.dp)).background(i.color))
                }
            }
        }
    }
}

/** The line under a chart that says what the picked bar is (R5-1). */
@Composable
fun PickedLine(title: String, value: String, sub: String? = null, onClear: (() -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Ink.surfaceRaised).padding(horizontal = 12.dp, vertical = 10.dp).testTag("picked_line"), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = T.label, color = Ink.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            sub?.let { Text(it, style = T.small, color = Ink.textMuted, maxLines = 2) }
        }
        Text(value, style = T.amountS, color = Ink.text, maxLines = 1)
        if (onClear != null) Text("Clear", style = T.label, color = Ink.wealth, modifier = Modifier.padding(start = 12.dp).clickable(role = Role.Button, onClick = onClear).testTag("picked_clear"))
    }
}
