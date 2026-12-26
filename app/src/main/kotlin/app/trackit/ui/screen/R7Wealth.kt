package app.trackit.ui.screen

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.trackit.core.format.Rupees
import app.trackit.core.model.Money
import app.trackit.core.wealth.Emergency
import app.trackit.core.wealth.Liquidity
import app.trackit.core.wealth.WealthMath
import app.trackit.data.EmergencySource
import app.trackit.data.HideState
import app.trackit.data.Repo
import app.trackit.data.Settings
import app.trackit.data.WealthItem
import app.trackit.data.emergencyHistory
import app.trackit.data.emergencySources
import app.trackit.data.emergencyView
import app.trackit.data.observeHide
import app.trackit.data.observeSnapshots
import app.trackit.data.setEmergency
import app.trackit.data.setEmergencyTarget
import app.trackit.data.setReachDays
import app.trackit.data.emergencyPlan
import app.trackit.data.setPurposes
import app.trackit.data.wealthItems
import app.trackit.data.holdingTypeNames
import app.trackit.data.ledger
import app.trackit.data.firstDayMillis
import app.trackit.ui.component.Bar
import app.trackit.ui.component.Bar3
import app.trackit.ui.component.Caption
import app.trackit.ui.component.Chev
import app.trackit.ui.component.FitText
import app.trackit.ui.component.Fmt
import app.trackit.ui.component.Hairline
import app.trackit.ui.component.HBar
import app.trackit.ui.component.HBars
import app.trackit.ui.component.IndianGrouping
import app.trackit.ui.component.InkField
import app.trackit.ui.component.PickedLine
import app.trackit.ui.component.PickerDialog
import app.trackit.ui.component.PrimaryButton
import app.trackit.ui.component.Row3
import app.trackit.ui.component.RowsCard
import app.trackit.ui.component.RowsOf
import app.trackit.ui.component.ScreenFrame
import app.trackit.ui.component.Segmented
import app.trackit.ui.component.TapBar
import app.trackit.ui.component.TapBars
import app.trackit.ui.component.Tile
import app.trackit.ui.component.moneyText
import app.trackit.ui.theme.AppIcons
import app.trackit.ui.theme.Ink
import app.trackit.ui.theme.T
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

private val shortMonth = DateTimeFormatter.ofPattern("MMM", Locale.ENGLISH)
private val monthYearFmt = DateTimeFormatter.ofPattern("MMM yyyy", Locale.ENGLISH)

/** A tappable donut: each slice can be picked by tapping it on the ring (R7-16). */
data class DonutSlice(val key: String, val label: String, val value: Money, val color: Color)

@Composable
fun Donut(slices: List<DonutSlice>, selected: String?, onTap: (DonutSlice) -> Unit, center: String, under: String, modifier: Modifier = Modifier, tag: String = "donut", onClear: (() -> Unit)? = null) {
    val total = slices.sumOf { it.value.paise }.coerceAtLeast(1)
    val desc = slices.joinToString(", ") { "${it.label} ${app.trackit.core.format.Share.text(it.value.paise, total)}" }
    Box(modifier.size(200.dp).testTag(tag).semantics { contentDescription = desc }, contentAlignment = Alignment.Center) {
        Canvas(
            Modifier.size(200.dp).pointerInput(slices) {
                detectTapGestures { p ->
                    val c = Offset(size.width / 2f, size.height / 2f)
                    val d = p - c
                    val r = kotlin.math.sqrt(d.x * d.x + d.y * d.y)
                    // R10-13: a tap off the ring (in the middle or outside it) clears the picked slice.
                    if (r < size.width * 0.25f || r > size.width * 0.52f) { onClear?.invoke(); return@detectTapGestures }
                    // Angle from the top, clockwise, 0..360.
                    var a = Math.toDegrees(kotlin.math.atan2(d.y.toDouble(), d.x.toDouble())) + 90.0
                    if (a < 0) a += 360.0
                    var start = 0.0
                    for (s in slices) {
                        val sweep = s.value.paise * 360.0 / total
                        if (a >= start && a < start + sweep) { onTap(s); break }
                        start += sweep
                    }
                }
            },
        ) {
            val w = 26.dp.toPx()
            val inset = w / 2 + 6.dp.toPx()
            val arc = Size(size.width - 2 * inset, size.height - 2 * inset)
            var start = -90f
            for (s in slices) {
                val sweep = (s.value.paise * 360.0 / total).toFloat()
                val picked = selected == null || selected == s.key
                val grow = if (selected == s.key) 4.dp.toPx() else 0f
                drawArc(
                    s.color.copy(alpha = if (picked) 1f else 0.35f), start + 0.6f, (sweep - 1.2f).coerceAtLeast(0.5f), false,
                    Offset(inset - grow / 2, inset - grow / 2), Size(arc.width + grow, arc.height + grow), style = Stroke(w + grow),
                )
                start += sweep
            }
        }
        Column(Modifier.width(120.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            FitText(center, T.amountM, Ink.text, Modifier.fillMaxWidth(), tag = "donut_center")
            Text(under, style = T.small, color = Ink.textMuted, maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        }
    }
}

// ---------------- Wealth detail (R7-16, R7-17) ----------------

data class TypeShare(val type: String, val amount: Money, val share: Int, val items: List<WealthItem>, val pct: String = "$share%")

data class WealthDetailState(
    val today: LocalDate,
    val total: Money,
    val types: List<TypeShare>,
    val reach: List<Liquidity.GroupTotal>,
    val items: List<WealthItem>,
    val trend: List<Pair<LocalDate, Money>>,
    val hide: HideState,
)

@OptIn(ExperimentalCoroutinesApi::class)
class WealthDetailVm(val repo: Repo) : ViewModel() {
    val state: StateFlow<WealthDetailState?> = combine(
        repo.observeAccounts(), repo.observeHoldings(), repo.observeHoldingValues(), repo.observeSnapshots(), repo.observeHide(),
    ) { _, _, values, snaps, h -> Triple(values, snaps, h) }.mapLatest { (values, snaps, h) ->
        val items = repo.wealthItems()
        TypeColourMap.set(items.map { it.type } + repo.holdingTypeNames())
        val total = Money(items.sumOf { it.value.paise })
        val types = items.groupBy { it.type }.map { (t, l) ->
            val a = l.sumOf { it.value.paise }
            TypeShare(t, Money(a), if (total.paise > 0) Math.round(a * 100.0 / total.paise).toInt() else 0, l.sortedByDescending { it.value.paise }, app.trackit.core.format.Share.text(a, total.paise))
        }.sortedByDescending { it.amount.paise }
        val reach = Liquidity.groups(items.map { Liquidity.Item(it.name, it.value, it.days) })
        // R7-16 / R11-10: net worth at each month end for the last 12 months, read from the same ledger as the total,
        // so a holding entered today is today's starting value and the last bar does not jump.
        val today = repo.clock.today()
        val ledger = repo.ledger()
        val firstData = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { repo.clock.dateTime(repo.firstDayMillis()).toLocalDate() }
        // R14-2: no month before every account's balance was known.
        val first = ledger.knownFrom()?.let { repo.clock.dateTime(it).toLocalDate() }?.takeIf { it.isAfter(firstData) } ?: firstData
        val byMonth = (11 downTo 1).map { YearMonth.from(today).minusMonths(it.toLong()).atEndOfMonth() }
            .filter { !it.isBefore(first) }
            .map { d -> d to Money(ledger.netWorth(repo.clock.millis(d.plusDays(1).atStartOfDay()) - 1)) }
        WealthDetailState(today, total, types, reach, items, byMonth + (today to total), h)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun setDays(id: Long, days: Int?) = viewModelScope.launch { repo.setReachDays(id, days) }
}

@Composable
fun WealthDetailRoute(vm: WealthDetailVm, go: (String) -> Unit, back: () -> Unit) {
    val s by vm.state.collectAsStateWithLifecycle()
    // R11-2: a bank or cash row opens that account's own sheet, not the net worth screen.
    var bank by remember { mutableStateOf<Long?>(null) }
    s?.let { WealthDetailScreen(it, go, back, vm::setDays, onBank = { id -> bank = id }) }
    bank?.let { id -> BankSheet(vm.repo, id, go, onDone = { bank = null }) }
}

@Composable
fun WealthDetailScreen(s: WealthDetailState, go: (String) -> Unit, back: () -> Unit, setDays: (Long, Int?) -> Unit, onBank: (Long) -> Unit = {}) {
    val hidden = s.hide.hideWealth
    fun m(x: Money) = moneyText(x, hidden)
    var type by remember { mutableStateOf<String?>(null) }
    var month by remember { mutableStateOf<String?>(null) }
    var group by remember { mutableStateOf<Liquidity.Group?>(null) }
    var editDays by remember { mutableStateOf<WealthItem?>(null) }
    ScreenFrame(top = { Bar3("Your wealth", back, "Every type and how quickly you can take it out") }) {
        if (s.items.isEmpty()) {
            app.trackit.ui.component.EmptyNote("Add bank balances or what you hold to see how your wealth is split.")
            return@ScreenFrame
        }
        // Share of each type.
        Caption("Share by type")
        RowsCard(Modifier.testTag("wd_share")) {
            Column(Modifier.fillMaxWidth().pointerInput(Unit) { detectTapGestures { type = null } }.padding(vertical = 14.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                val picked = s.types.firstOrNull { it.type == type }
                Donut(
                    s.types.map { DonutSlice(it.type, it.type, it.amount, holdingColor(it.type)) }, type, { sl -> type = if (type == sl.key) null else sl.key },
                    center = picked?.pct ?: m(s.total), under = picked?.type ?: "${s.items.size} items",
                    tag = "wd_donut", onClear = { type = null },
                )
                Text(
                    if (type != null) "Tap the slice again, or anywhere off the ring, to see all types." else "Shares are of all your wealth: bank, cash and investments.",
                    style = T.small, color = Ink.textMuted, modifier = Modifier.testTag("wd_base"),
                )
                for (t in s.types) {
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable(role = Role.Button) { type = if (type == t.type) null else t.type }
                            .background(if (type == t.type) Ink.surfaceRaised else Color.Transparent).padding(horizontal = 8.dp, vertical = 8.dp).testTag("wd_type_${t.type}"),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Box(Modifier.size(10.dp).clip(CircleShape).background(holdingColor(t.type)))
                        Text(t.type, style = T.body, color = Ink.text, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(t.pct, style = T.label, color = Ink.textSecondary, maxLines = 1)
                        Text(m(t.amount), style = T.amountS, color = Ink.text, maxLines = 1)
                    }
                }
            }
        }
        // R11-1: the "Where your net worth comes from" link is gone; the list below already shows every source.
        // Bars by type.
        Caption("By type")
        RowsCard(Modifier.testTag("wd_bars")) {
            Column(Modifier.padding(vertical = 14.dp)) {
                HBars(
                    s.types.map { HBar(it.type, it.amount, "${it.pct} · ${it.items.size} ${if (it.items.size == 1) "item" else "items"}", holdingColor(it.type), it.type) },
                    hidden, onTap = { b -> type = if (type == b.key) null else b.key }, selected = type, tag = "wd_type_bars",
                )
            }
        }
        s.types.firstOrNull { it.type == type }?.let { t ->
            RowsCard(Modifier.testTag("wd_picked_type")) {
                Column(Modifier.padding(vertical = 8.dp)) {
                    PickedLine(t.type, m(t.amount), "${t.pct} of all your wealth", onClear = { type = null })
                    RowsOf(t.items) { x -> ItemRow(x, hidden, go, onBank) }
                }
            }
        }
        // Trend.
        if (s.trend.size >= 2) {
            Caption("Trend")
            RowsCard(Modifier.testTag("wd_trend")) {
                Column(Modifier.padding(vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    val bars = s.trend.map { (d, v) -> TapBar(if (d == s.today) "Now" else d.format(shortMonth), v, d.toString()) }
                    TapBars(bars, month, { b -> month = if (month == b.key) null else b.key }, hidden, Ink.wealth, tag = "wd_trend_bars")
                    val pick = s.trend.firstOrNull { it.first.toString() == month }
                    if (pick != null) {
                        val i = s.trend.indexOf(pick)
                        val prev = s.trend.getOrNull(i - 1)?.second
                        PickedLine(
                            if (pick.first == s.today) "Today" else "End of " + pick.first.format(monthYearFmt), m(pick.second),
                            prev?.let { p -> val d = pick.second - p; (if (d.isNegative) "−" else "+") + moneyText(if (d.isNegative) -d else d, hidden) + " on the month before" },
                            onClear = { month = null },
                        )
                    } else Text("Net worth at each month end. Tap a bar for its amount.", style = T.small, color = Ink.textMuted)
                }
            }
        }
        // How quickly it can be reached (R7-17).
        Caption("How quickly you can take it out")
        RowsCard(Modifier.testTag("wd_reach")) {
            Column(Modifier.padding(vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                app.trackit.ui.component.SplitBar(s.reach.map { it.share / 100.0 to reachColor(it.group) })
                for (g in s.reach) {
                    Row3(
                        g.group.label, "${app.trackit.core.format.Share.text(g.amount.paise, s.reach.sumOf { it.amount.paise })} · ${g.group.note}",
                        lead = { Box(Modifier.size(12.dp).clip(CircleShape).background(reachColor(g.group))) },
                        onClick = { group = if (group == g.group) null else g.group },
                    ) {
                        Text(m(g.amount), style = T.amountS, color = Ink.text, maxLines = 1)
                        Spacer(Modifier.width(4.dp))
                        Icon(AppIcons.get(if (group == g.group) "chevd" else "chev"), null, tint = Ink.textMuted, modifier = Modifier.size(18.dp))
                    }
                    if (group == g.group) Column(Modifier.padding(start = 24.dp).testTag("wd_reach_${g.group.name}")) {
                        for (it in s.items.filter { x -> Liquidity.groupOf(x.days) == g.group }) {
                            Hairline()
                            Row3(it.name, if (it.holding && it.days != it.usualDays) it.type + " · you set " + Liquidity.label(it.days, it.penalty).lowercase() else it.type, onClick = if (it.holding) ({ editDays = it }) else ({ onBank(it.id) })) {
                                Text(m(it.value), style = T.amountS, color = Ink.text, maxLines = 1)
                                Spacer(Modifier.width(4.dp)); Chev()
                            }
                        }
                    }
                }
                Text("Tap a group to see what's in it, and tap a holding to change how long it takes.", style = T.small, color = Ink.textMuted)
            }
        }
        // Every type with its holdings.
        Caption("Everything you hold")
        RowsCard(Modifier.testTag("wd_all")) {
            for ((i, t) in s.types.withIndex()) {
                if (i > 0) Hairline()
                Row3(t.type, t.pct, lead = { Tile(holdingIcon(t.type), holdingColor(t.type)) }) {
                    Text(m(t.amount), style = T.amount, color = Ink.text, maxLines = 1)
                }
                Column(Modifier.padding(start = 48.dp)) {
                    for (x in t.items) { Hairline(); ItemRow(x, hidden, go, onBank) }
                }
            }
        }
    }
    editDays?.let { x ->
        PickerDialog(
            "How quickly can you take out ${x.name}?", listOf<Int?>(null, 0, 1, 2, 3, 5, 7, 15, 30, Liquidity.LOCKED),
            { it?.let { d -> Liquidity.label(d) } ?: "Usual for ${x.type} (${Liquidity.label(x.usualDays)})" },
            { d -> setDays(x.id, d); editDays = null }, { editDays = null },
        )
    }
}

@Composable
private fun ItemRow(x: WealthItem, hidden: Boolean, go: (String) -> Unit, onBank: (Long) -> Unit) {
    Box(Modifier.testTag("wd_item_${x.name}")) {
        Row3(x.name, Liquidity.label(x.days, x.penalty), onClick = { if (x.holding) go(Routes.assetEdit(x.id)) else onBank(x.id) }) {
            Text(moneyText(x.value, hidden), style = T.amountS, color = Ink.text, maxLines = 1)
            Spacer(Modifier.width(4.dp)); Chev()
        }
    }
}

fun reachColor(g: Liquidity.Group): Color = when (g) {
    Liquidity.Group.SAME_DAY -> Ink.wealth
    Liquidity.Group.NEXT_DAY -> Color(0xFF7FA7F5)
    Liquidity.Group.FEW_DAYS -> Color(0xFFB79CF2)
    Liquidity.Group.WEEK_PLUS -> Color(0xFFE3A869)
    Liquidity.Group.LOCKED -> Ink.textMuted
}

// ---------------- Emergency money (R7-13..R7-15, R7-22, R10-1..R10-5) ----------------

data class EmergencyState(
    val today: LocalDate,
    val view: Emergency,
    val plan: app.trackit.core.wealth.EmergencyPlan,
    val purposes: List<app.trackit.core.wealth.Purpose>,
    val sources: List<EmergencySource>,
    val history: List<Pair<LocalDate, Money>>,
    val hide: HideState,
)

@OptIn(ExperimentalCoroutinesApi::class)
class EmergencyVm(val repo: Repo) : ViewModel() {
    val state: StateFlow<EmergencyState?> = combine(
        repo.observeAccounts(), repo.observeHoldings(), repo.observeHoldingValues(), repo.observeSettings(), repo.observeHide(),
    ) { _, _, _, settings, h -> settings to h }.mapLatest { (settings, h) ->
        EmergencyState(
            repo.clock.today(), repo.emergencyView(), repo.emergencyPlan(), app.trackit.data.purposesOf(settings),
            repo.emergencySources(), repo.emergencyHistory(12), h,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun set(src: EmergencySource, on: Boolean, cap: Money?) = viewModelScope.launch { repo.setEmergency(src.holding, src.id, on, cap) }
    fun target(months: Int?, amount: Money?) = viewModelScope.launch { repo.setEmergencyTarget(months, amount) }
    /** R10-4: saves the whole list of purposes after an add, rename, amount change or delete. */
    fun purposes(list: List<app.trackit.core.wealth.Purpose>) = viewModelScope.launch { repo.setPurposes(list) }
}

@Composable
fun EmergencyRoute(vm: EmergencyVm, go: (String) -> Unit, back: () -> Unit) {
    val s by vm.state.collectAsStateWithLifecycle()
    s?.let { EmergencyScreen(it, back, vm::set, vm::target, vm::purposes) }
}

/** R10-1: need against have, with the target marked on the bar. */
@Composable
fun NeedHaveBar(plan: app.trackit.core.wealth.EmergencyPlan, modifier: Modifier = Modifier) {
    val fill = if (plan.surplus) Ink.wealth else Ink.warning
    val desc = "Have ${Rupees.format(plan.have)}, need ${Rupees.format(plan.target)}"
    Canvas(modifier.fillMaxWidth().height(22.dp).testTag("em_needbar").semantics { contentDescription = desc }) {
        val h = 10.dp.toPx()
        val top = (size.height - h) / 2
        val r = androidx.compose.ui.geometry.CornerRadius(h / 2, h / 2)
        drawRoundRect(Ink.surfaceSelected, Offset(0f, top), Size(size.width, h), r)
        drawRoundRect(fill, Offset(0f, top), Size((size.width * plan.filled).toFloat().coerceAtLeast(0f), h), r)
        if (plan.target.paise > 0) {
            val x = (size.width * plan.markerAt).toFloat().coerceIn(1.5f, size.width - 1.5f)
            drawLine(Ink.text, Offset(x, 0f), Offset(x, size.height), strokeWidth = 3f)
        }
    }
}

@Composable
fun EmergencyScreen(
    s: EmergencyState, back: () -> Unit, set: (EmergencySource, Boolean, Money?) -> Unit, target: (Int?, Money?) -> Unit,
    savePurposes: (List<app.trackit.core.wealth.Purpose>) -> Unit = {},
) {
    val hidden = s.hide.hideWealth
    fun m(x: Money) = moneyText(x, hidden)
    val e = s.view
    val plan = s.plan
    var month by remember { mutableStateOf<String?>(null) }
    var editing by remember { mutableStateOf<EmergencySource?>(null) }
    var targetSheet by remember { mutableStateOf(false) }
    var purpose by remember { mutableStateOf<Int?>(null) }
    var reachOpen by remember { mutableStateOf<app.trackit.core.wealth.Reach?>(null) }
    ScreenFrame(top = { Bar3("Emergency money", back, "What you need, what you have, and how soon you can use it") }) {
        RowsCard(Modifier.testTag("em_top")) {
            Column(Modifier.padding(vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("You have", style = T.label, color = Ink.textSecondary)
                FitText(m(e.reachable), T.amountXL, Ink.text, Modifier.fillMaxWidth(), tag = "em_total")
                NeedHaveBar(plan)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        if (hidden) "${(e.fraction * 100).toInt()}% of your target"
                        else "of ${Rupees.format(e.target)} target" + (e.months?.let { " · lasts ${it.stripTrailingZeros().toPlainString()} months" } ?: ""),
                        style = T.label, color = Ink.textSecondary, modifier = Modifier.weight(1f).testTag("em_target_line"), maxLines = 2,
                    )
                    Text(
                        "Change", style = T.labelM, color = Ink.wealth,
                        modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(role = Role.Button) { targetSheet = true }.padding(10.dp).testTag("em_target_change"),
                    )
                }
                // R10-1: the surplus or the shortfall, in rupees.
                val gap = plan.gap
                val tint = if (plan.surplus) Ink.wealth else Ink.warning
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(tint.copy(alpha = 0.14f)).padding(horizontal = 12.dp, vertical = 10.dp).testTag("em_gap"),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        when {
                            plan.target.isZero -> "Add a purpose below to set what you need."
                            plan.surplus && gap.isZero -> "Exactly what you need."
                            plan.surplus -> "${m(gap)} more than you need"
                            else -> "${m(-gap)} short of what you need"
                        },
                        style = T.labelM, color = tint, modifier = Modifier.weight(1f),
                    )
                }
            }
        }
        // R10-2: how soon the money can be used.
        Caption("How soon you can use it")
        RowsCard(Modifier.testTag("em_reach")) {
            Column(Modifier.padding(vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                val tot = plan.have.paise.coerceAtLeast(1)
                app.trackit.ui.component.SplitBar(plan.groups.filter { it.second.paise > 0 }.map { it.second.paise.toDouble() / tot to reachTint(it.first) })
                for ((r, amt) in plan.groups) {
                    Box(Modifier.testTag("em_reach_${r.name}")) {
                        Row3(
                            r.label, r.note, lead = { Box(Modifier.size(12.dp).clip(CircleShape).background(reachTint(r))) },
                            onClick = { reachOpen = if (reachOpen == r) null else r },
                        ) { Text(m(amt), style = T.amountS, color = if (amt.isZero) Ink.textMuted else Ink.text, maxLines = 1) }
                    }
                    if (reachOpen == r) Column(Modifier.padding(start = 24.dp)) {
                        val inIt = s.sources.filter { it.on && it.reach == r && it.counted.paise > 0 }
                        if (inIt.isEmpty()) Text("Nothing counted here.", style = T.small, color = Ink.textMuted, modifier = Modifier.padding(vertical = 6.dp))
                        for (x in inIt) { Hairline(); Row3(x.name, x.type) { Text(m(x.counted), style = T.amountS, color = Ink.text, maxLines = 1) } }
                    }
                }
            }
        }
        // R10-3, R10-4: what the money is for.
        Caption("What it's for")
        RowsCard(Modifier.testTag("em_purposes")) {
            for ((i, pair) in plan.purposes.withIndex()) {
                val (p, amt) = pair
                if (i > 0) Hairline()
                Box(Modifier.testTag("em_purpose_$i")) {
                    Row3(
                        p.name, if (p.byMonths) "${p.months} months × ${if (hidden) "••" else Rupees.format(plan.monthly)}" else "Set in rupees",
                        onClick = { purpose = i },
                    ) { Text(m(amt), style = T.amountS, color = Ink.text, maxLines = 1); Spacer(Modifier.width(4.dp)); Chev() }
                }
            }
            if (plan.purposes.isNotEmpty()) Hairline()
            Row3("Add a purpose", "Job loss, medical, anything else", lead = { Tile("plus", Ink.wealth) }, onClick = { purpose = -1 })
            if (plan.purposes.size > 1) {
                Hairline()
                Row3("Total you need", "${plan.purposes.size} purposes") { Text(m(plan.target), style = T.amount, color = Ink.text, maxLines = 1) }
            }
        }
        if (s.history.size >= 2) {
            Caption("Month by month")
            RowsCard(Modifier.testTag("em_history")) {
                Column(Modifier.padding(vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    val bars = s.history.map { (d, v) -> TapBar(if (d == s.today) "Now" else d.format(shortMonth), v, d.toString()) }
                    TapBars(bars, month, { b -> month = if (month == b.key) null else b.key }, hidden, Ink.wealth, line = e.target.takeIf { it.paise > 0 }, tag = "em_bars")
                    val pick = s.history.firstOrNull { it.first.toString() == month }
                    if (pick != null) {
                        val i = s.history.indexOf(pick)
                        val prev = s.history.getOrNull(i - 1)?.second
                        PickedLine(
                            if (pick.first == s.today) "Today" else "End of " + pick.first.format(monthYearFmt), m(pick.second),
                            prev?.let { p -> val d = pick.second - p; (if (d.isNegative) "−" else "+") + moneyText(if (d.isNegative) -d else d, hidden) + " on the month before" },
                            onClear = { month = null },
                        )
                    } else Text("What the money counted below was worth at each month end, from when you had it. The dashed line is your target.", style = T.small, color = Ink.textMuted)
                }
            }
        }
        val on = s.sources.filter { it.on }
        val off = s.sources.filter { !it.on }
        Caption("Counted (${on.size})")
        RowsCard(Modifier.testTag("em_on")) {
            if (on.isEmpty()) Text("Nothing is counted yet. Switch on an account or holding below.", style = T.label, color = Ink.textSecondary, modifier = Modifier.padding(vertical = 14.dp))
            RowsOf(on) { x -> SourceRow(x, hidden, { v -> set(x, v, x.cap) }, { editing = x }) }
        }
        if (off.isNotEmpty()) {
            Caption("Not counted")
            RowsCard(Modifier.testTag("em_off")) {
                RowsOf(off) { x -> SourceRow(x, hidden, { v -> set(x, v, x.cap) }, { editing = x }) }
            }
        }
    }
    editing?.let { x -> PartDialog(x, { cap -> set(x, true, cap); editing = null }, { editing = null }) }
    if (targetSheet) TargetDialog(e, { mo, amt -> target(mo, amt); targetSheet = false }, { targetSheet = false })
    purpose?.let { i ->
        val list = s.purposes
        PurposeDialog(
            list.getOrNull(i), plan.monthly,
            onSave = { p -> savePurposes(if (i in list.indices) list.mapIndexed { j, x -> if (j == i) p else x } else list + p); purpose = null },
            onDelete = if (i in list.indices) ({ savePurposes(list.filterIndexed { j, _ -> j != i }); purpose = null }) else null,
            onDismiss = { purpose = null },
        )
    }
}

fun reachTint(r: app.trackit.core.wealth.Reach): Color = when (r) {
    app.trackit.core.wealth.Reach.READY_NOW -> Ink.wealth
    app.trackit.core.wealth.Reach.SOON -> Color(0xFF7FA7F5)
    app.trackit.core.wealth.Reach.LOCKED -> Ink.textMuted
}

/** R10-4: add, rename, re-amount or delete one purpose. */
@Composable
private fun PurposeDialog(
    p: app.trackit.core.wealth.Purpose?, monthly: Money, onSave: (app.trackit.core.wealth.Purpose) -> Unit, onDelete: (() -> Unit)?, onDismiss: () -> Unit,
) {
    var name by remember { mutableStateOf(p?.name ?: "") }
    var byAmount by remember { mutableStateOf(p?.byMonths != true && (p != null || monthly.isZero)) }
    var months by remember { mutableStateOf(p?.months ?: 6) }
    var text by remember { mutableStateOf(p?.amount?.toBigDecimal()?.stripTrailingZeros()?.toPlainString() ?: "") }
    Dialog(onDismissRequest = onDismiss) {
        Column(Modifier.clip(RoundedCornerShape(20.dp)).background(Ink.surfaceRaised).padding(20.dp).testTag("em_purpose_dialog"), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(if (p == null) "New purpose" else "Edit purpose", style = T.titleS, color = Ink.text)
            InkField(name, { name = it.take(40) }, "e.g. Medical, Job loss", Modifier.testTag("em_purpose_name"))
            Segmented(listOf("Months of spending", "Amount in ₹"), if (byAmount) 1 else 0, { byAmount = it == 1 }, Modifier.testTag("em_purpose_mode"))
            if (byAmount) {
                InkField(text, { text = IndianGrouping.clean(it) }, "e.g. 1,00,000", Modifier.testTag("em_purpose_amount"), keyboard = KeyboardOptions(keyboardType = KeyboardType.Decimal))
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (n in listOf(1, 3, 6, 9, 12)) {
                        val sel = months == n
                        Text(
                            "$n", style = T.labelM, color = if (sel) Ink.onWealth else Ink.text,
                            modifier = Modifier.clip(RoundedCornerShape(10.dp)).background(if (sel) Ink.wealth else Ink.surface).clickable(role = Role.Button) { months = n }
                                .padding(horizontal = 14.dp, vertical = 10.dp).testTag("em_purpose_months_$n"),
                        )
                    }
                }
                Text(if (monthly.isZero) "Set a monthly budget first, or use an amount in rupees." else "$months × ${Rupees.format(monthly)} = ${Rupees.format(monthly * months)}", style = T.label, color = Ink.textSecondary)
            }
            val amount = Money.parsePositive(text)
            val ok = name.isNotBlank() && (if (byAmount) amount != null else !monthly.isZero)
            PrimaryButton(
                "Save", { onSave(if (byAmount) app.trackit.core.wealth.Purpose(name.trim(), amount = amount) else app.trackit.core.wealth.Purpose(name.trim(), months = months)) },
                Modifier.testTag("em_purpose_save"), enabled = ok,
            )
            if (onDelete != null) app.trackit.ui.component.SecondaryButton("Delete this purpose", onDelete, Modifier.fillMaxWidth().testTag("em_purpose_delete"), color = Ink.warning)
        }
    }
}

@Composable
private fun SourceRow(x: EmergencySource, hidden: Boolean, onToggle: (Boolean) -> Unit, onEdit: () -> Unit) {
    val sub = buildString {
        append(x.type)
        if (x.value == null) append(" · no balance yet")
        else if (x.on && x.cap != null && x.cap < x.value) append(" · ${moneyText(x.cap, hidden)} of ${moneyText(x.value, hidden)}")
        if (x.goalsHere.paise > 0) append(" · ${moneyText(x.goalsHere, hidden)} for goals")
    }
    Row(Modifier.fillMaxWidth().testTag("em_src_${if (x.holding) "h" else "a"}${x.id}"), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f)) {
            Row3(x.name, sub, onClick = onEdit) {
                Text(x.value?.let { if (x.on) moneyText(x.counted, hidden) else moneyText(it, hidden) } ?: "—", style = T.amountS, color = if (x.on) Ink.text else Ink.textMuted, maxLines = 1)
            }
        }
        Switch(
            x.on, onToggle, Modifier.padding(start = 8.dp).testTag("em_toggle_${if (x.holding) "h" else "a"}${x.id}"),
            colors = SwitchDefaults.colors(checkedTrackColor = Ink.wealth, checkedThumbColor = Ink.onWealth, uncheckedTrackColor = Ink.surfaceRaised),
        )
    }
}

@Composable
private fun PartDialog(x: EmergencySource, onSave: (Money?) -> Unit, onDismiss: () -> Unit) {
    var text by remember { mutableStateOf(x.cap?.toBigDecimal()?.stripTrailingZeros()?.toPlainString() ?: "") }
    Dialog(onDismissRequest = onDismiss) {
        Column(Modifier.clip(RoundedCornerShape(20.dp)).background(Ink.surfaceRaised).padding(20.dp).testTag("em_part_dialog"), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Emergency part of ${x.name}", style = T.titleS, color = Ink.text)
            Text(x.value?.let { "Worth ${Rupees.format(it)} now. Leave empty to count all of it." } ?: "No balance yet. Leave empty to count all of it.", style = T.label, color = Ink.textSecondary)
            // R13-2: emergency money and goals share one split, so the emergency part can be no more than goals leave free.
            val free = x.value?.let { Money((it.paise - x.goalsHere.paise).coerceAtLeast(0)) }
            if (x.goalsHere.paise > 0) Text(
                "${Rupees.format(x.goalsHere)} of it is set aside for goals, so up to ${free?.let { Rupees.format(it) } ?: "the rest"} can count.",
                style = T.small, color = Ink.textMuted, modifier = Modifier.testTag("em_part_goals"),
            )
            InkField(text, { text = IndianGrouping.clean(it) }, "Amount in ₹", Modifier.testTag("em_part_amount"), keyboard = KeyboardOptions(keyboardType = KeyboardType.Decimal))
            val want = Money.parsePositive(text)
            val tooMuch = want != null && free != null && want > free
            if (tooMuch) Text("Only ${Rupees.format(free!!)} is free here once goals are counted.", style = T.label, color = Ink.warning, modifier = Modifier.testTag("em_part_error"))
            PrimaryButton("Save", { onSave(want) }, Modifier.testTag("em_part_save"), enabled = !tooMuch)
        }
    }
}

@Composable
private fun TargetDialog(e: Emergency, onSave: (Int?, Money?) -> Unit, onDismiss: () -> Unit) {
    var byAmount by remember { mutableStateOf(e.byAmount) }
    var months by remember { mutableStateOf(e.targetMonths) }
    var text by remember { mutableStateOf(e.targetAmount?.toBigDecimal()?.stripTrailingZeros()?.toPlainString() ?: "") }
    Dialog(onDismissRequest = onDismiss) {
        Column(Modifier.clip(RoundedCornerShape(20.dp)).background(Ink.surfaceRaised).padding(20.dp).testTag("em_target_dialog"), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Set one total target", style = T.titleS, color = Ink.text)
            Text("This replaces the purposes with one amount. You can split it again under What it's for.", style = T.small, color = Ink.textMuted)
            Segmented(listOf("Months of spending", "Amount in ₹"), if (byAmount) 1 else 0, { byAmount = it == 1 }, Modifier.testTag("em_target_mode"))
            if (byAmount) {
                InkField(text, { text = IndianGrouping.clean(it) }, "e.g. 3,60,000", Modifier.testTag("em_target_amount"), keyboard = KeyboardOptions(keyboardType = KeyboardType.Decimal))
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (n in listOf(3, 6, 9, 12)) {
                        val sel = months == n
                        Text(
                            "$n", style = T.labelM, color = if (sel) Ink.onWealth else Ink.text,
                            modifier = Modifier.clip(RoundedCornerShape(10.dp)).background(if (sel) Ink.wealth else Ink.surface).clickable(role = Role.Button) { months = n }
                                .padding(horizontal = 16.dp, vertical = 10.dp).testTag("em_months_$n"),
                        )
                    }
                }
                if (!e.monthly.isZero) Text("${months} × ${Rupees.format(e.monthly)} = ${Rupees.format(e.monthly * months)}", style = T.label, color = Ink.textSecondary)
            }
            PrimaryButton(
                "Save", { if (byAmount) onSave(null, Money.parsePositive(text)) else onSave(months, null) },
                Modifier.testTag("em_target_save"), enabled = !byAmount || Money.parsePositive(text) != null,
            )
        }
    }
}
