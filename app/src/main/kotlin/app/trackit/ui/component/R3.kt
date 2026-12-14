package app.trackit.ui.component

import androidx.compose.ui.semantics.getTextLayoutResult
import androidx.compose.ui.semantics.text
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.layout.Layout
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.trackit.ui.theme.AppIcons
import app.trackit.ui.theme.Ink
import app.trackit.ui.theme.T

// Round 3 building blocks (R3-30 to R3-36, DESIGN §12): a short top bar with up to three icon buttons,
// compact rows inside one card, a main number that always fits one line, underline tabs and the floating +.

/** Test tags the layout tests look for (TESTING §8). */
object Tags {
    const val FAB = "fab_add"
    const val GEAR = "settings_gear"
    const val HERO = "hero_number"
    const val BUTTON = "button"
    const val SQUARE = "square_shape"
    const val TABS = "underline_tabs"
}

/** A 40 dp round icon button on the surface colour, with a 48 dp touch area. */
@Composable
fun IconBtn(icon: String, label: String, onClick: () -> Unit, modifier: Modifier = Modifier, tint: Color = Ink.text, bg: Color = Ink.surface) {
    Box(
        modifier.size(48.dp).clip(CircleShape).clickable(role = Role.Button, onClickLabel = label, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.size(40.dp).clip(CircleShape).background(bg), contentAlignment = Alignment.Center) {
            Icon(AppIcons.get(icon), null, tint = tint, modifier = Modifier.size(20.dp))
        }
    }
}

/** The gear that opens Settings, on the top bar of the four main screens (R3-47). */
@Composable
fun GearBtn(onClick: () -> Unit) = IconBtn("settings", "Settings", onClick, Modifier.testTag(Tags.GEAR))

/**
 * The round 3 top bar (R3-32): an optional back button, the title on the left in 22 sp with an
 * optional small line above it, and up to three icon buttons on the right.
 */
@Composable
fun Bar3(title: String, onBack: (() -> Unit)? = null, over: String? = null, actions: @Composable RowScope.() -> Unit = {}) {
    Row(Modifier.fillMaxWidth().heightIn(min = 60.dp).padding(start = if (onBack != null) 8.dp else 20.dp, end = 12.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        if (onBack != null) { IconBtn("back", "Back", onBack); Spacer(Modifier.width(6.dp)) }
        Column(Modifier.weight(1f)) {
            if (over != null) Text(over, style = T.small, color = Ink.textMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(title, style = T.titleS.copy(fontFamily = T.bar.fontFamily, fontSize = 22.sp, lineHeight = 27.sp), color = Ink.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Row(verticalAlignment = Alignment.CenterVertically, content = actions)
    }
}

/** The floating + (R3-9): opens Add on Expense. */
@Composable
fun AddFab(onClick: () -> Unit, modifier: Modifier = Modifier) {
    Box(
        modifier.size(56.dp).clip(RoundedCornerShape(18.dp)).background(Ink.wealth)
            .clickable(role = Role.Button, onClickLabel = "Add", onClick = onClick)
            .semantics { contentDescription = "Add a transaction" }.testTag(Tags.FAB),
        contentAlignment = Alignment.Center,
    ) { Icon(AppIcons.get("plus"), null, tint = Ink.onWealth, modifier = Modifier.size(26.dp)) }
}

/** One of the four main screens: top bar, scrolling body, the floating + and the bottom tabs. */
@Composable
fun MainFrame(tab: Tab, onTab: (Tab) -> Unit, onAdd: () -> Unit, top: @Composable () -> Unit, showAdd: Boolean = tab == Tab.HOME || tab == Tab.SPENDS, content: @Composable ColumnScope.() -> Unit) {
    Box(Modifier.fillMaxSize().background(Ink.bg)) {
        val sc = androidx.compose.foundation.rememberScrollState()
        // R6-3: the + steps aside while the page moves down, so it never sits on the text being read, and comes
        // back on the way up, at the top and at the end of the page (where the spacer below keeps it clear).
        var showFab by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(true) }
        androidx.compose.runtime.LaunchedEffect(sc) {
            var last = sc.value
            androidx.compose.runtime.snapshotFlow { sc.value }.collect { v ->
                showFab = v <= 0 || v >= sc.maxValue || v < last
                last = v
            }
        }
        ScreenFrame(top = top, bottom = { BottomBar(tab, onTab) }, scrollState = sc) {
            content()
            Spacer(Modifier.height(96.dp))
        }
        // R7-12: the floating + belongs to Home and Spends only; Wealth has its own add button at the top.
        if (showAdd) androidx.compose.animation.AnimatedVisibility(
            showFab, Modifier.align(Alignment.BottomEnd).navigationBarsPadding().padding(end = 20.dp, bottom = 64.dp + 16.dp),
            enter = androidx.compose.animation.fadeIn() + androidx.compose.animation.scaleIn(),
            exit = androidx.compose.animation.fadeOut() + androidx.compose.animation.scaleOut(),
        ) { AddFab(onAdd) }
    }
}

/**
 * Text that always fits one line (R3-30): it shrinks down to 70% of [style]'s size before it would
 * wrap, and if it still does not fit it shows [short] instead.
 */
@Composable
fun FitText(text: String, style: TextStyle, color: Color = Ink.text, modifier: Modifier = Modifier, short: String? = null, tag: String = Tags.HERO) {
    // A plain Layout, not BoxWithConstraints: it sits inside rows that ask for intrinsic heights,
    // which subcomposition cannot answer. The size is chosen during measuring, from the width it
    // is given, so there is no state to loop on; the chosen layout is only read when drawing.
    val measurer = rememberTextMeasurer()
    val shown = remember { mutableStateOf<TextLayoutResult?>(null) }
    Layout(
        content = {},
        modifier = modifier
            .semantics {
                this.text = AnnotatedString(text)
                getTextLayoutResult { out -> shown.value?.let { out.add(it) } != null }
            }
            .drawBehind { shown.value?.let { drawText(it, color = color) } }
            .testTag(tag),
    ) { _, c ->
        val max = c.maxWidth
        fun measure(t: String, st: TextStyle, w: Constraints) =
            measurer.measure(t, st, overflow = TextOverflow.Clip, softWrap = false, maxLines = 1, constraints = w)
        // Measured with no width limit: a limited measure reports at most the limit, so it would
        // never look too wide.
        val free = Constraints()
        var st = style
        var res = measure(text, style, free)
        var step = 0
        while (max != Constraints.Infinity && res.size.width > max && step < 6) {
            step++
            st = style.copy(fontSize = style.fontSize * (1f - step * 0.05f), lineHeight = style.lineHeight * (1f - step * 0.05f))
            res = measure(text, st, free)
        }
        if (max != Constraints.Infinity && res.size.width > max) {
            // Shorter forms of the same figure, tried in order: the one given, then without paise, then ₹2.1L.
            for (alt in short?.let { listOf(it) } ?: moneyShortForms(text)) {
                res = measure(alt, st, free)
                if (res.size.width <= max) break
            }
        }
        val w = res.size.width.coerceIn(c.minWidth, max)
        if (w != res.size.width) res = measure(res.layoutInput.text.text, st, Constraints.fixedWidth(w))
        shown.value = res
        layout(w, res.size.height.coerceIn(c.minHeight, c.maxHeight)) {}
    }
}

/**
 * A short label under an icon square: up to two centred lines, never split inside a word. When the
 * longest word is wider than the space, the font steps down (to 80% at most) until it fits; past that
 * the label ends in "…" rather than breaking "Subscriptions" into "Subscriptio / ns".
 */
@Composable
fun GridLabel(text: String, style: TextStyle, color: Color, modifier: Modifier = Modifier, tag: String = "cell_label") {
    val measurer = rememberTextMeasurer()
    val shown = remember { mutableStateOf<TextLayoutResult?>(null) }
    Layout(
        content = {},
        modifier = modifier
            .semantics {
                this.text = AnnotatedString(text)
                getTextLayoutResult { out -> shown.value?.let { out.add(it) } != null }
            }
            .drawBehind { shown.value?.let { drawText(it, color = color) } }
            .testTag(tag),
    ) { _, c ->
        val max = c.maxWidth
        val words = text.split(' ').filter { it.isNotEmpty() }
        fun widest(st: TextStyle) = words.maxOfOrNull { measurer.measure(it, st, softWrap = false, maxLines = 1).size.width } ?: 0
        var st = style
        var step = 0
        fun twoLinesFit(st: TextStyle) =
            !measurer.measure(text, st, overflow = TextOverflow.Ellipsis, maxLines = 2, constraints = Constraints(maxWidth = max)).hasVisualOverflow
        while (max != Constraints.Infinity && (widest(st) > max || !twoLinesFit(st)) && step < 4) {
            step++
            st = style.copy(fontSize = style.fontSize * (1f - step * 0.05f), lineHeight = style.lineHeight * (1f - step * 0.05f))
        }
        val tooLong = max != Constraints.Infinity && widest(st) > max
        val res = measurer.measure(
            text, st, overflow = TextOverflow.Ellipsis, softWrap = !tooLong, maxLines = if (tooLong) 1 else 2,
            constraints = if (max == Constraints.Infinity) Constraints() else Constraints(maxWidth = max),
        )
        val w = (if (max == Constraints.Infinity) res.size.width else max).coerceAtLeast(c.minWidth)
        // R7-10: always lay out at the cell's full width. A text measured with only a maximum width
        // comes back as wide as its words, so a one-line label ("PPF") sat at the cell's left edge
        // while two-line labels were centred. At a fixed width the centre alignment works on every line.
        val laid = measurer.measure(
            text, st.copy(textAlign = androidx.compose.ui.text.style.TextAlign.Center), overflow = TextOverflow.Ellipsis,
            softWrap = !tooLong, maxLines = if (tooLong) 1 else 2, constraints = Constraints.fixedWidth(w),
        )
        shown.value = laid
        layout(w, laid.size.height.coerceIn(c.minHeight, c.maxHeight)) {}
    }
}

private val moneyPattern = Regex("^([+−-]?)₹([0-9,]+)(\\.[0-9]{1,2})?$")

/** "+₹2,10,394.50" → ["+₹2,10,394", "+₹2.1L"]; nothing for text that is not an amount. */
internal fun moneyShortForms(text: String): List<String> {
    val m = moneyPattern.matchEntire(text.trim()) ?: return emptyList()
    val sign = m.groupValues[1]
    val rupees = m.groupValues[2].replace(",", "").toLongOrNull() ?: return emptyList()
    val out = mutableListOf<String>()
    if (m.groupValues[3].isNotEmpty()) out += sign + "₹" + m.groupValues[2]
    val compact = app.trackit.core.format.Rupees.compact(app.trackit.core.model.Money(rupees * 100)).removePrefix("−")
    out += sign + compact
    return out
}

/** A label above a group of rows, with an optional link on the right. */
@Composable
fun Caption(text: String, link: String? = null, onLink: (() -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().padding(top = 8.dp, start = 4.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, style = T.labelM.copy(fontSize = 14.sp), color = Ink.textSecondary, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (link != null && onLink != null) Text(
            link, style = T.labelM.copy(fontSize = 14.sp), color = Ink.wealth, maxLines = 1,
            modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(role = Role.Button, onClick = onLink).padding(horizontal = 8.dp, vertical = 12.dp),
        )
    }
}

/** One card holding compact rows separated by hairlines (R3-31). */
@Composable
fun RowsCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier.fillMaxWidth().clip(CardShape).background(Ink.surface).padding(horizontal = 16.dp, vertical = 2.dp), content = content)
}

/** A hairline between rows in a [RowsCard]. */
@Composable
fun Hairline() { Box(Modifier.fillMaxWidth().height(1.dp).background(Ink.outline.copy(alpha = 0.7f))) }

/** A 36 dp square icon tile on a soft square of its colour. */
@Composable
fun Tile(icon: String, color: Color, size: Dp = 36.dp) = CategoryIcon(icon, color, size, Modifier.testTag(Tags.SQUARE))

/** A compact list row: icon, title, one sub-line, something on the right (R3-31). */
@Composable
fun Row3(
    title: String,
    sub: String? = null,
    lead: @Composable (() -> Unit)? = null,
    onClick: (() -> Unit)? = null,
    subColor: Color = Ink.textMuted,
    subRich: androidx.compose.ui.text.AnnotatedString? = null,
    trailing: @Composable RowScope.() -> Unit = {},
) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp)
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (lead != null) { lead(); Spacer(Modifier.width(12.dp)) }
        Column(Modifier.weight(1f)) {
            Text(title, style = T.body, color = Ink.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (subRich != null) Text(subRich, style = T.small, color = subColor, maxLines = 1, overflow = TextOverflow.Ellipsis)
            else if (!sub.isNullOrBlank()) Text(sub, style = T.small, color = subColor, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.width(8.dp))
        trailing()
    }
}

/** A chevron for the end of a row. */
@Composable
fun Chev() = Icon(AppIcons.get("chev"), null, tint = Ink.textMuted, modifier = Modifier.size(18.dp))

/** Rows from a list with hairlines between them. */
@Composable
fun <T> RowsOf(items: List<T>, row: @Composable (T) -> Unit) {
    items.forEachIndexed { i, it -> if (i > 0) Hairline(); row(it) }
}

/**
 * Underline tabs (R3-34, R3-36). They share the width in proportion to their labels when they fit; otherwise the row scrolls
 * sideways and keeps the selected tab in view. A label is never cut mid-word.
 */
@Composable
fun UnderlineTabs(options: List<String>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    val measurer = rememberTextMeasurer()
    val style = T.bodyM.copy(fontSize = 15.sp)
    val density = LocalDensity.current
    BoxWithConstraints(modifier.fillMaxWidth().testTag(Tags.TABS)) {
        val padPx = with(density) { 24.dp.roundToPx() }
        val widths = options.map { measurer.measure(it, style, maxLines = 1, softWrap = false).size.width + padPx }
        val fits = widths.sum() <= constraints.maxWidth
        val scroll = rememberScrollState()
        LaunchedEffect(selected, fits) {
            if (!fits) scroll.animateScrollTo(widths.take(selected).sum())
        }
        Column {
            Row(if (fits) Modifier.fillMaxWidth() else Modifier.horizontalScroll(scroll)) {
                options.forEachIndexed { i, o ->
                    val on = i == selected
                    Column(
                        (if (fits) Modifier.weight(widths[i].toFloat()) else Modifier.widthIn(min = with(density) { widths[i].toDp() }))
                            .clickable(role = Role.Tab) { onSelect(i) }.semantics { this.selected = on },
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(o, style = style, color = if (on) Ink.text else Ink.textMuted, maxLines = 1, softWrap = false, modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp))
                        Box(Modifier.fillMaxWidth().padding(horizontal = 12.dp).height(2.dp).background(if (on) Ink.wealth else Color.Transparent))
                    }
                }
            }
            Hairline()
        }
    }
}

/** A compact number with a label, used in a row of three under a hero number. */
@Composable
fun Stat3(label: String, value: String, color: Color = Ink.text, modifier: Modifier = Modifier) {
    // A little room on each side so a long figure never touches the dividers between the three.
    Column(modifier.padding(horizontal = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, style = T.small, color = Ink.textMuted, maxLines = 1)
        FitText(value, T.amountM.copy(fontSize = 17.sp), color, tag = "stat")
    }
}

/** A small round pill button, e.g. "Not the same". Label always on one line (R3-33). */
@Composable
fun SmallButton(text: String, onClick: () -> Unit, primary: Boolean = false, modifier: Modifier = Modifier, icon: String? = null) {
    val shape = RoundedCornerShape(14.dp)
    Row(
        modifier.heightIn(min = 44.dp).clip(shape)
            .background(if (primary) Ink.wealth else Color.Transparent)
            .then(if (primary) Modifier else Modifier.border(1.dp, Ink.outline, shape))
            .clickable(role = Role.Button, onClick = onClick).padding(horizontal = 14.dp).testTag(Tags.BUTTON),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
    ) {
        if (icon != null) Icon(AppIcons.get(icon), null, tint = if (primary) Ink.onWealth else Ink.text, modifier = Modifier.size(18.dp))
        Text(text, style = T.labelM.copy(fontSize = 15.sp), color = if (primary) Ink.onWealth else Ink.text, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
    }
}

/**
 * Two buttons side by side, or stacked full width when either label would not fit its half (R3-33).
 */
@Composable
fun ButtonPair(second: String, onSecond: () -> Unit, first: String, onFirst: () -> Unit, modifier: Modifier = Modifier, firstColor: Color = Ink.wealth, firstText: Color = Ink.onWealth) {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val half = (constraints.maxWidth - with(density) { 10.dp.roundToPx() }) / 2 - with(density) { 32.dp.roundToPx() }
        val fit = listOf(first, second).all { measurer.measure(it, T.button, maxLines = 1, softWrap = false).size.width <= half }
        if (fit) Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            SecondaryButton(second, onSecond, Modifier.weight(1f))
            PrimaryButton(first, onFirst, Modifier.weight(1f), color = firstColor, textColor = firstText)
        } else Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            PrimaryButton(first, onFirst, color = firstColor, textColor = firstText)
            SecondaryButton(second, onSecond)
        }
    }
}

/** A search box with a magnifier on the left and a clear button once something is typed. */
@Composable
fun SearchField(value: String, onChange: (String) -> Unit, placeholder: String, modifier: Modifier = Modifier, fieldModifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(14.dp)
    Row(
        modifier.fillMaxWidth().heightIn(min = 52.dp).clip(shape).background(Ink.surface).border(1.dp, Ink.outline, shape).padding(start = 14.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(AppIcons.get("search"), null, tint = Ink.textMuted, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(10.dp))
        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            if (value.isEmpty()) Text(placeholder, style = T.body, color = Ink.textMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            androidx.compose.foundation.text.BasicTextField(
                value, onChange, singleLine = true, textStyle = T.body.copy(color = Ink.text),
                cursorBrush = androidx.compose.ui.graphics.SolidColor(Ink.wealth), modifier = fieldModifier.fillMaxWidth().testTag("search_field"),
            )
        }
        if (value.isNotEmpty()) IconBtn("x", "Clear", { onChange("") }, bg = Color.Transparent) else Spacer(Modifier.width(10.dp))
    }
}
