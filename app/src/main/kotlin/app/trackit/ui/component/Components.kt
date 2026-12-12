package app.trackit.ui.component

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.trackit.core.format.Rupees
import app.trackit.core.model.Money
import app.trackit.ui.theme.Ink
import app.trackit.ui.theme.T
import app.trackit.ui.theme.TrackitIcons

val CardShape = RoundedCornerShape(18.dp)

@Composable
fun InkCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    padding: PaddingValues = PaddingValues(18.dp),
    color: Color = Ink.surface,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier
            .fillMaxWidth()
            .clip(CardShape)
            .background(color)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(padding),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        content = content,
    )
}

@Composable
fun Amount(m: Money, style: TextStyle = T.amount, color: Color = Ink.text, modifier: Modifier = Modifier, sign: String = "") {
    Text(sign + Rupees.format(m), style = style, color = color, modifier = modifier, maxLines = 1)
}

@Composable
fun CapsLabel(text: String, modifier: Modifier = Modifier, color: Color = Ink.textMuted) {
    Text(text.uppercase(), style = T.caps, color = color, modifier = modifier)
}

@Composable
fun RoundIconButton(icon: ImageVector, label: String, onClick: () -> Unit, modifier: Modifier = Modifier, tint: Color = Ink.text, bg: Color = Ink.surface) {
    Box(
        modifier.size(44.dp).clip(CircleShape).background(bg).clickable(onClickLabel = label, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) { Icon(icon, null, tint = tint, modifier = Modifier.size(20.dp)) }
}

@Composable
fun PlainIconButton(icon: ImageVector, label: String, onClick: () -> Unit, tint: Color = Ink.text) {
    Box(
        Modifier.size(44.dp).clip(CircleShape).clickable(onClickLabel = label, role = Role.Button, onClick = onClick).semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) { Icon(icon, null, tint = tint, modifier = Modifier.size(22.dp)) }
}

/** Top bar: back arrow, centred title, optional action. */
@Composable
fun TopBar(title: String, onBack: (() -> Unit)?, action: @Composable RowScope.() -> Unit = {}) {
    Box(Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 8.dp)) {
        if (onBack != null) Box(Modifier.align(Alignment.CenterStart)) { PlainIconButton(TrackitIcons.Back, "Back", onBack) }
        Text(title, style = T.bar, color = Ink.text, modifier = Modifier.align(Alignment.Center))
        Row(Modifier.align(Alignment.CenterEnd), verticalAlignment = Alignment.CenterVertically, content = action)
    }
}

@Composable
fun TextAction(text: String, onClick: () -> Unit, color: Color = Ink.textSecondary, enabled: Boolean = true) {
    Text(
        text, style = T.bodyM, color = if (enabled) color else Ink.textMuted.copy(alpha = 0.5f),
        modifier = Modifier.clip(RoundedCornerShape(10.dp)).clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 12.dp),
    )
}

@Composable
fun PrimaryButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, color: Color = Ink.wealth, textColor: Color = Ink.onWealth) {
    Box(
        modifier.fillMaxWidth().height(54.dp).clip(CardShape)
            .background(if (enabled) color else Ink.surfaceRaised)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { FitText(text, T.button, if (enabled) textColor else Ink.textMuted, Modifier.padding(horizontal = 14.dp), tag = Tags.BUTTON) }
}

@Composable
fun SecondaryButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, color: Color = Ink.text) {
    Box(
        modifier.fillMaxWidth().height(54.dp).clip(CardShape).background(Ink.surface).border(1.dp, Ink.outline, CardShape)
            .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { FitText(text, T.button, color, Modifier.padding(horizontal = 14.dp), tag = Tags.BUTTON) }
}

@Composable
fun LinkButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().heightIn(min = 44.dp).clip(RoundedCornerShape(12.dp)).clickable(role = Role.Button, onClick = onClick), contentAlignment = Alignment.Center) {
        Text(text, style = T.bodyM, color = Ink.textSecondary)
    }
}

/** A colour dot. */
@Composable
fun Dot(color: Color, size: Dp = 8.dp) {
    Box(Modifier.size(size).clip(CircleShape).background(color))
}

/**
 * A chip with an optional colour dot. Selected chips are outlined and tinted in [color]
 * (or sage when there is no colour), as in the designs.
 */
@Composable
fun Chip(text: String, selected: Boolean, onClick: () -> Unit, color: Color? = null, modifier: Modifier = Modifier, leading: ImageVector? = null) {
    val accent = color ?: Ink.wealth
    val shape = RoundedCornerShape(12.dp)
    Row(
        modifier.heightIn(min = 40.dp).clip(shape)
            .background(if (selected) accent.copy(alpha = 0.14f) else Ink.surface)
            .border(BorderStroke(1.dp, if (selected) accent else Ink.outline), shape)
            .clickable(role = Role.Checkbox, onClick = onClick)
            .semantics { this.selected = selected }
            .padding(horizontal = 13.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (leading != null) Icon(leading, null, tint = if (selected) accent else Ink.textSecondary, modifier = Modifier.size(16.dp))
        if (color != null) Dot(color)
        Text(text, style = T.labelM.copy(fontSize = T.body.fontSize), color = if (selected) Ink.text else Ink.textSecondary, maxLines = 1)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ChipFlow(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    FlowRow(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { content() }
}

/** The small tag pill shown under a transaction. */
@Composable
fun TagPill(text: String, color: Color) {
    Text(
        text, style = T.small.copy(fontWeight = T.labelM.fontWeight), color = color, maxLines = 1,
        modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(color.copy(alpha = 0.16f)).padding(horizontal = 7.dp, vertical = 2.dp),
    )
}

/** Segmented control: Expense / Income / Transfer and the like. */
@Composable
fun Segmented(options: List<String>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Ink.surface).padding(4.dp)) {
        options.forEachIndexed { i, o ->
            val on = i == selected
            Box(
                Modifier.weight(1f).height(44.dp).clip(RoundedCornerShape(11.dp))
                    .background(if (on) Ink.surfaceSelected else Color.Transparent)
                    .clickable(role = Role.Tab, onClick = { onSelect(i) })
                    .semantics { this.selected = on },
                contentAlignment = Alignment.Center,
            ) {
                // Four options share a phone's width, so they take a smaller size to keep space around each word.
                val style = if (options.size >= 4) T.bodyM.copy(fontSize = T.label.fontSize) else T.bodyM
                // Shrinks rather than spill or cut mid-word at large font sizes (R3-33).
                FitText(o, style, if (on) Ink.text else Ink.textSecondary, Modifier.padding(horizontal = 4.dp), tag = Tags.BUTTON)
            }
        }
    }
}

/** A thin progress bar. Past 100% it turns coral (PL-4). */
@Composable
fun Bar(fraction: Double, color: Color, modifier: Modifier = Modifier, height: Dp = 6.dp, track: Color = Ink.surfaceSelected) {
    val f = fraction.coerceIn(0.0, 1.0).toFloat()
    val c = if (fraction > 1.0) Ink.warning else color
    Canvas(modifier.fillMaxWidth().height(height)) {
        val r = CornerRadius(size.height / 2, size.height / 2)
        drawRoundRect(track, cornerRadius = r)
        if (f > 0f) drawRoundRect(c, size = Size(size.width * f, size.height), cornerRadius = r)
    }
}

/** A bar split into parts (allocation, invest/spend/keep). */
@Composable
fun SplitBar(parts: List<Pair<Double, Color>>, modifier: Modifier = Modifier, height: Dp = 8.dp) {
    Row(modifier.fillMaxWidth().height(height), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        val total = parts.sumOf { it.first }.takeIf { it > 0 } ?: 1.0
        for ((v, c) in parts) if (v > 0) Box(Modifier.weight((v / total).toFloat()).height(height).clip(RoundedCornerShape(height / 2)).background(c))
    }
}

/** A line chart for net worth and the like. [points] are already in order. */
@Composable
fun Sparkline(points: List<Double>, color: Color, modifier: Modifier = Modifier, fill: Boolean = false) {
    Canvas(modifier) {
        if (points.size < 2) return@Canvas
        val min = points.min(); val max = points.max()
        val span = (max - min).takeIf { it > 0 } ?: 1.0
        val dx = size.width / (points.size - 1)
        val pad = 3f
        fun y(v: Double) = (pad + (size.height - 2 * pad) * (1 - (v - min) / span)).toFloat()
        val path = Path().apply {
            moveTo(0f, y(points[0]))
            for (i in 1 until points.size) lineTo(dx * i, y(points[i]))
        }
        if (fill) {
            val area = Path().apply { addPath(path); lineTo(size.width, size.height); lineTo(0f, size.height); close() }
            drawPath(area, color.copy(alpha = 0.12f))
        }
        drawPath(path, color, style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        drawCircle(color, 3.dp.toPx(), Offset(dx * (points.size - 1), y(points.last())))
    }
}

/** The square letter avatar used in lists. */
@Composable
fun LetterAvatar(name: String, color: Color, size: Dp = 40.dp) {
    Box(Modifier.size(size).clip(RoundedCornerShape(12.dp)).background(color.copy(alpha = 0.16f)), contentAlignment = Alignment.Center) {
        Text(name.trim().firstOrNull()?.uppercase() ?: "•", style = T.bodyM, color = color)
    }
}

/** A row inside a card: icon, label, value, chevron. */
@Composable
fun FieldRow(icon: ImageVector?, label: String, value: String, onClick: (() -> Unit)?, valueColor: Color = Ink.text, chevron: Boolean = onClick != null) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 52.dp)
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) { Icon(icon, null, tint = Ink.textMuted, modifier = Modifier.size(20.dp)); Spacer(Modifier.width(12.dp)) }
        Text(label, style = T.body, color = Ink.textSecondary, modifier = Modifier.width(96.dp))
        Spacer(Modifier.width(12.dp))
        Text(value, style = T.body, color = valueColor, modifier = Modifier.weight(1f), maxLines = 3, overflow = TextOverflow.Ellipsis)
        if (chevron) Icon(TrackitIcons.ChevronRight, null, tint = Ink.textMuted, modifier = Modifier.size(18.dp))
    }
}

@Composable
fun Divider(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().height(1.dp).background(Ink.outline))
}

@Composable
fun ToggleRow(title: String, subtitle: String?, checked: Boolean, onChange: (Boolean) -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier.fillMaxWidth().heightIn(min = 56.dp).clickable(role = Role.Switch) { onChange(!checked) }.padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = T.bodyM, color = Ink.text)
            if (subtitle != null) Text(subtitle, style = T.small, color = Ink.textMuted)
        }
        Switch(
            checked = checked, onCheckedChange = onChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Ink.onWealth, checkedTrackColor = Ink.wealth,
                uncheckedThumbColor = Ink.textMuted, uncheckedTrackColor = Ink.surfaceRaised, uncheckedBorderColor = Ink.outline,
            ),
        )
    }
}

/** Bottom navigation for the four main screens. */
enum class Tab(val label: String) { HOME("Home"), SPENDS("Spends"), WEALTH("Wealth"), INSIGHTS("Insights") }

@Composable
fun BottomBar(current: Tab, onSelect: (Tab) -> Unit) {
    Column(Modifier.fillMaxWidth().background(Ink.bgNav)) {
        Divider()
        Row(Modifier.fillMaxWidth().navigationBarsPadding().height(64.dp)) {
            for (t in Tab.entries) {
                val on = t == current
                val c = if (on) Ink.wealth else Ink.textMuted
                Column(
                    Modifier.weight(1f).fillMaxWidth().height(64.dp)
                        .clickable(role = Role.Tab) { onSelect(t) }
                        .semantics { selected = on; role = Role.Tab },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    val icon = when (t) { Tab.HOME -> TrackitIcons.Home; Tab.SPENDS -> TrackitIcons.Receipt; Tab.WEALTH -> TrackitIcons.Trend; Tab.INSIGHTS -> app.trackit.ui.theme.AppIcons.get("pie") }
                    Icon(icon, null, tint = c, modifier = Modifier.size(22.dp))
                    Spacer(Modifier.height(3.dp))
                    Text(t.label, style = T.small.copy(fontWeight = T.labelM.fontWeight), color = c)
                    Spacer(Modifier.height(3.dp))
                    Box(Modifier.size(4.dp).clip(CircleShape).background(if (on) Ink.wealth else Color.Transparent))
                }
            }
        }
    }
}

/** A labelled text field in the Warm ink style. */
@Composable
fun InkField(
    value: String,
    onChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    style: TextStyle = T.body,
    singleLine: Boolean = true,
    keyboard: androidx.compose.foundation.text.KeyboardOptions = androidx.compose.foundation.text.KeyboardOptions.Default,
    secret: Boolean = false,
) {
    val shape = RoundedCornerShape(14.dp)
    Box(
        modifier.fillMaxWidth().heightIn(min = 52.dp).clip(shape).background(Ink.surface).border(1.dp, Ink.outline, shape).padding(horizontal = 16.dp, vertical = 14.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        androidx.compose.foundation.text.BasicTextField(
            value = value, onValueChange = onChange, singleLine = singleLine, keyboardOptions = keyboard,
            visualTransformation = if (secret) androidx.compose.ui.text.input.PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None,
            textStyle = style.copy(color = Ink.text),
            cursorBrush = androidx.compose.ui.graphics.SolidColor(Ink.wealth),
            modifier = Modifier.fillMaxWidth(),
            decorationBox = { inner ->
                if (value.isEmpty()) Text(placeholder, style = style, color = Ink.textMuted)
                inner()
            },
        )
    }
}
