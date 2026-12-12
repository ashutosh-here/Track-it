package app.trackit.ui.screen

import app.trackit.data.monthlyBase
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import app.trackit.core.insights.PartKind
import app.trackit.core.insights.PartSource
import app.trackit.core.wealth.GrowthView
import app.trackit.data.HideState
import app.trackit.data.observeHide
import app.trackit.data.toggleEye
import app.trackit.data.setHide
import app.trackit.data.netWorthParts
import app.trackit.data.emergencyMoney
import app.trackit.data.growth
import app.trackit.ui.component.EyeButton
import app.trackit.ui.component.HeaderButton
import app.trackit.ui.component.HideSheet
import app.trackit.ui.component.BankBadge
import app.trackit.ui.component.bankColor
import app.trackit.ui.component.moneyText
import app.trackit.ui.component.Fmt
import androidx.compose.ui.platform.testTag
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.flow.mapLatest

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.trackit.core.format.Rupees
import app.trackit.core.model.Money
import app.trackit.core.model.TxnType
import app.trackit.core.period.Period
import app.trackit.core.recurring.Recurrence
import app.trackit.core.wealth.HoldingInfo
import app.trackit.core.wealth.WealthView
import app.trackit.data.AssetGroup
import app.trackit.data.AssetTypeEntity
import app.trackit.data.HoldingEntity
import app.trackit.data.RecurringKind
import app.trackit.data.Repo
import app.trackit.data.Settings
import app.trackit.ui.component.Amount
import app.trackit.ui.component.BottomBar
import app.trackit.ui.component.CapsLabel
import app.trackit.ui.component.Dot
import app.trackit.ui.component.EmptyNote
import app.trackit.ui.component.InkCard
import app.trackit.ui.component.PeriodChips
import app.trackit.ui.component.PickerDialog
import app.trackit.ui.component.PrimaryButton
import app.trackit.ui.component.RoundIconButton
import app.trackit.ui.component.ScreenFrame
import app.trackit.ui.component.SplitBar
import app.trackit.ui.component.Bar
import app.trackit.ui.component.Tab
import app.trackit.ui.theme.Ink
import app.trackit.ui.theme.T
import app.trackit.ui.theme.TrackitIcons
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Display labels for asset groups, shared by the wealth screens (WL-2, WL-6). */
object Groups {
    fun label(g: AssetGroup) = when (g) {
        AssetGroup.MARKET -> "Market"
        AssetGroup.DEPOSITS -> "Cash and deposits"
        AssetGroup.RETIREMENT -> "Retirement"
        AssetGroup.OTHER -> "Other"
    }

    fun color(label: String): Color = when (label) {
        "Market" -> Ink.wealth
        "Cash and deposits" -> Ink.cashBar
        "Retirement" -> Ink.spend
        else -> Ink.warning
    }

    fun infos(holdings: List<HoldingEntity>, types: List<AssetTypeEntity>): List<HoldingInfo> {
        val t = types.associateBy { it.id }
        return holdings.filter { !it.archived }.map { h ->
            val type = t[h.assetTypeId]
            HoldingInfo(h.id, h.name, type?.name ?: "Other", type?.let { label(it.group) } ?: "Other", h.reachable, Money(h.investedPaise))
        }
    }

    private val monthYear = DateTimeFormatter.ofPattern("MMM yyyy", Locale.ENGLISH)
    fun monthYear(d: LocalDate): String = d.format(monthYear)
}

/** A bank's share of the money in accounts (R2-27). */
data class BankLine(val bank: String, val name: String, val amount: Money, val note: String, val cash: Boolean)
data class TypeLine(val type: String, val amount: Money, val share: Int)

data class WealthState(
    val period: Period?,
    val today: LocalDate,
    val from: LocalDate,
    val view: WealthView,
    val notes: Map<Long, String>,
    val hasHoldings: Boolean,
    val netWorth: Money,
    val growth: GrowthView,
    val banks: List<BankLine>,
    val types: List<TypeLine>,
    val growthPct: String?,
)

/** Wealth (WL-6, R2-27): all time first, grew / put in / market, worth against put in, by bank, by type, the emergency check and every holding. */
@OptIn(ExperimentalCoroutinesApi::class)
class WealthVm(val repo: Repo) : ViewModel() {
    private val clock = repo.clock
    private val period = MutableStateFlow<Period?>(null)
    private val spend = repo.observeRange(clock.today().withDayOfMonth(1).minusMonths(3), clock.today())
    val hide: StateFlow<HideState> = repo.observeHide().stateIn(viewModelScope, SharingStarted.Eagerly, HideState(false, true, true, false))

    val state: StateFlow<WealthState?> = combine(
        period,
        combine(repo.observeHoldings(), repo.observeAssetTypes(), repo.observeHoldingValues()) { h, t, v -> Triple(h, t, v) },
        repo.observeAccounts(),
        combine(repo.observeSettings(), repo.observeRecurring(), spend) { s, r, sp -> Triple(s, r, sp) },
    ) { p, hv, accounts, srs -> Quad4(p, hv, accounts, srs) }.mapLatest { (p, hv, accounts, srs) ->
        val (holdings, types, values) = hv
        val (settings, rec, spendTxns) = srs
        val today = clock.today()
        val first = listOfNotNull(values.minOfOrNull { it.date }?.let(LocalDate::parse)).minOrNull() ?: today.minusMonths(1)
        // All time starts the day before the first value, so the first value counts as money put in.
        val range = p?.range(today) ?: app.trackit.core.period.DateRange(first.minusDays(1), today)
        val infos = Groups.infos(holdings, types)
        val balances = WealthScreenMath.balances(accounts)
        val byMonth = HashMap<YearMonth, Money>()
        for (t in spendTxns) {
            val m = YearMonth.from(clock.dateTime(t.txn.atMillis))
            val a = Money(t.txn.amountPaise)
            when (t.txn.type) {
                TxnType.EXPENSE -> byMonth[m] = (byMonth[m] ?: Money.ZERO) + a
                TxnType.REFUND -> byMonth[m] = (byMonth[m] ?: Money.ZERO) - a
                else -> Unit
            }
        }
        // R3-21: the target is built on the budget the owner set, not on an average.
        val essential = withContext(Dispatchers.IO) { repo.monthlyBase(settings, today, WealthView.averageMonthlySpend(byMonth, today)) }
        val months = settings[Settings.EMERGENCY_MONTHS]?.toIntOrNull() ?: 6
        val base = WealthView.of(infos, WealthScreenMath.points(values), range, balances, balances, essential, months)
        // R2-8: only money marked for emergencies counts.
        val view = base.copy(emergency = base.emergency.copy(reachable = repo.emergencyMoney() ?: Money.ZERO))
        val sips = rec.map { it.rule }.filter { it.kind == RecurringKind.INVESTMENT && it.holdingId != null && !it.paused }.groupBy { it.holdingId!! }
        val typeOf = types.associateBy { it.id }
        val notes = holdings.associate { h ->
            val parts = mutableListOf(typeOf[h.assetTypeId]?.name ?: "Other")
            sips[h.id]?.let { l ->
                val per = l.fold(Money.ZERO) { a, r -> a + Recurrence.amountOn(Money(r.amountPaise), Repo.scheduleOf(r).start, Repo.riseOf(r), today) }
                parts += "${Rupees.format(per)} a month"
            }
            h.maturityDate?.let { runCatching { LocalDate.parse(it) }.getOrNull() }?.let { parts += (if (it.isBefore(today)) "matured " else "matures ") + Groups.monthYear(it) }
            h.id to parts.joinToString(" · ")
        }
        val parts = repo.netWorthParts()
        val banks = parts.filter { (it.kind == PartKind.ACCOUNT || it.kind == PartKind.CASH) && it.amount != null }.map { pt ->
            BankLine(
                pt.bank.ifBlank { pt.name }, pt.name, pt.amount!!,
                when (pt.source) {
                    PartSource.SMS -> "Last SMS balance" + (pt.asOf?.let { " · " + Fmt.dayLabel(it, today) } ?: "")
                    PartSource.HAND -> "Set by you"
                    PartSource.COMPUTED -> "Set by you, minus cash spends"
                    else -> ""
                },
                pt.kind == PartKind.CASH,
            )
        }.sortedByDescending { it.amount.paise }
        val totalHold = view.lines.fold(Money.ZERO) { a, l -> a + l.end }
        val typeLines = view.lines.groupBy { it.info.type }.map { (t, l) ->
            val amt = l.fold(Money.ZERO) { a, x -> a + x.end }
            TypeLine(t, amt, if (totalHold.paise > 0) Math.round(amt.paise * 100.0 / totalHold.paise).toInt() else 0)
        }.sortedByDescending { it.amount.paise }
        val growth = GrowthView.of(infos, WealthScreenMath.points(values), range.from, range.to)
        val pct = if (view.start.paise > 0) {
            val x = (view.end.paise - view.start.paise) * 100.0 / view.start.paise
            (if (x < 0) "−" else "+") + String.format(java.util.Locale.ENGLISH, "%.1f%%", kotlin.math.abs(x))
        } else repo.growth(183).percentText()
        WealthState(p, today, if (p == null) first else range.from, view, notes, infos.isNotEmpty(), Money(parts.sumOf { it.signed.paise }), growth, banks, typeLines, pct)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun period(p: Period?) { period.value = p }
    fun target(months: Int) = viewModelScope.launch { repo.putSetting(Settings.EMERGENCY_MONTHS, months.toString()) }
}

private data class Quad4<A, B, C, D>(val a: A, val b: B, val c: C, val d: D)

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun WealthRoute(vm: WealthVm, go: (String) -> Unit, tab: (Tab) -> Unit) {
    val s by vm.state.collectAsStateWithLifecycle()
    val h by vm.hide.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var sheet by remember { mutableStateOf(false) }
    var periods by remember { mutableStateOf(false) }
    s?.let { WealthScreen(it, h, { m -> vm.target(m) }, go, tab, onEye = { scope.launch { vm.repo.toggleEye() } }, onHideSettings = { sheet = true }, onPeriod = { periods = true }) }
    if (sheet) HideSheet(h, { w, sp, t -> scope.launch { vm.repo.setHide(w, sp, t) } }) { sheet = false }
    if (periods && s != null) androidx.compose.material3.ModalBottomSheet(onDismissRequest = { periods = false }, containerColor = Ink.surface) {
        Column(Modifier.padding(start = 24.dp, end = 24.dp, bottom = 28.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Show wealth for", style = T.titleS, color = Ink.text)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                app.trackit.ui.component.Chip("All time", s!!.period == null, { vm.period(null); periods = false })
                for (n in listOf(3, 6, 12, 36)) app.trackit.ui.component.Chip(Period.LastMonths(n).label(), s!!.period == Period.LastMonths(n), { vm.period(Period.LastMonths(n)); periods = false })
            }
        }
    }
}

@Composable
fun WealthScreen(
    s: WealthState, h: HideState, target: (Int) -> Unit, go: (String) -> Unit, tab: (Tab) -> Unit,
    onEye: () -> Unit = {}, onHideSettings: () -> Unit = {}, onPeriod: () -> Unit = {},
) {
    var pickTarget by remember { mutableStateOf(false) }
    val v = s.view
    val hidden = h.hideWealth
    fun m(x: Money) = moneyText(x, hidden)
    fun signed(x: Money) = if (hidden) "••••" else (if (x.isNegative) "−" + Rupees.format(-x) else "+" + Rupees.format(x))
    ScreenFrame(bottom = { BottomBar(Tab.WEALTH, tab) }) {
        Row(Modifier.fillMaxWidth().padding(top = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(if (s.period == null) "Since ${Groups.monthYear(s.from)}" else s.period.label(), style = T.label, color = Ink.textSecondary)
                Text("Wealth", style = T.title, color = Ink.text)
            }
            HeaderButton("cal", "Pick period") { onPeriod() }
            Spacer(Modifier.width(10.dp))
            EyeButton(h.on, onEye, onHideSettings)
            Spacer(Modifier.width(10.dp))
            RoundIconButton(TrackitIcons.Plus, "Add to wealth", { go(Routes.ASSET_TYPES) })
        }
        if (!s.hasHoldings && s.banks.isEmpty()) {
            EmptyNote("Add your funds, deposits, PF, gold or anything else you own to see your net worth grow.")
            PrimaryButton("Add what you own", { go(Routes.ASSET_TYPES) })
            return@ScreenFrame
        }
        InkCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Net worth · " + (if (s.period == null) "all time" else s.period.label().lowercase()), style = T.label, color = Ink.textSecondary, modifier = Modifier.weight(1f))
                Text("Where from ›", style = T.labelM, color = Ink.wealth, modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(role = Role.Button) { go(Routes.NET_WORTH) }.padding(6.dp))
            }
            Text(if (hidden) (s.growthPct ?: "••••") else Rupees.format(s.netWorth), style = T.amountXL, color = Ink.text, modifier = Modifier.testTag("net-worth"))
            if (hidden) Text(if (s.growthPct != null) "growth in this period" else "growth shows after a few weeks", style = T.label, color = Ink.textMuted)
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Stat3("Grew", signed(v.change), if (v.change.isNegative) Ink.spend else Ink.wealth, Modifier.weight(1f))
                Stat3("Put in", m(v.putIn), Ink.text, Modifier.weight(1f))
                Stat3("Market", signed(v.market), if (v.market.isNegative) Ink.spend else Ink.wealth, Modifier.weight(1f))
            }
            if (s.growth.worth.size >= 2) {
                GrowthChart(s.growth, Modifier.fillMaxWidth().height(150.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    Legend("Worth", false); Legend("Put in", true)
                    Spacer(Modifier.weight(1f))
                    Text("${Groups.monthYear(s.from)} to ${Groups.monthYear(s.today)}", style = T.small, color = Ink.textMuted)
                }
            } else Text("The chart fills in once your investments have a few values over time.", style = T.label, color = Ink.textMuted)
            Text("Growth from the market only is what changed beyond the money you put in.", style = T.small, color = Ink.textMuted)
        }
        if (s.banks.isNotEmpty()) {
            CapsLabel("By bank · balances from SMS", Modifier.padding(top = 4.dp))
            InkCard {
                val max = s.banks.maxOf { it.amount.paise }.coerceAtLeast(1)
                for (b in s.banks) Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (b.cash) app.trackit.ui.component.CategoryIcon("cash", Ink.cashBar, 40.dp) else BankBadge(b.bank, bankColor(b.bank), 40.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(if (b.cash) "Cash wallet" else b.name, style = T.bodyM, color = Ink.text, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(m(b.amount), style = T.amount, color = Ink.text)
                        }
                        Bar((b.amount.paise.toDouble() / max).coerceIn(0.0, 1.0), if (b.cash) Ink.cashBar else bankColor(b.bank))
                        if (b.note.isNotBlank()) Text(b.note, style = T.small, color = Ink.textMuted)
                    }
                }
            }
        }
        if (s.types.isNotEmpty()) {
            CapsLabel("By type", Modifier.padding(top = 4.dp))
            InkCard {
                SplitBar(s.types.map { it.amount.paise.toDouble() to holdingColor(it.type) }, height = 10.dp)
                for (t in s.types) Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    app.trackit.ui.component.CategoryIcon(holdingIcon(t.type), holdingColor(t.type), 36.dp)
                    Spacer(Modifier.width(12.dp))
                    Text(t.type, style = T.body, color = Ink.text, modifier = Modifier.weight(1f))
                    Text("${t.share}%", style = T.amountS, color = Ink.textSecondary)
                    Spacer(Modifier.width(12.dp))
                    Text(m(t.amount), style = T.amount, color = Ink.text)
                }
            }
        }
        EmergencyCard(s, hidden, onClick = { pickTarget = true })
        CapsLabel("Everything you own", Modifier.padding(top = 4.dp))
        for (l in v.lines) {
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(role = Role.Button) { go(Routes.assetEdit(l.info.id)) }.padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                app.trackit.ui.component.CategoryIcon(holdingIcon(l.info.type), holdingColor(l.info.type), 40.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(l.info.name, style = T.body, color = Ink.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(s.notes[l.info.id] ?: l.info.type, style = T.small, color = Ink.textMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(m(l.end), style = T.amount, color = Ink.text)
                    val c = l.change
                    val pct = if (l.start.paise > 0) " · " + (if (c.isNegative) "−" else "+") + "%.1f%%".format(kotlin.math.abs(c.paise * 100.0 / l.start.paise)) else ""
                    Text(if (hidden) pct.removePrefix(" · ").ifBlank { "${l.share}%" } else signed(c) + " · ${l.share}%", style = T.amountS, color = if (c.isNegative) Ink.spend else Ink.wealth)
                }
            }
        }
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(role = Role.Button) { go(Routes.ASSET_TYPES) }.padding(vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(TrackitIcons.Plus, null, tint = Ink.wealth, modifier = Modifier.size(18.dp))
            Text("Add bonds, property, crypto or your own type", style = T.bodyM, color = Ink.wealth)
        }
        Spacer(Modifier.size(8.dp))
    }
    if (pickTarget) PickerDialog(
        "Emergency fund target", listOf(3, 6, 9, 12), { "$it months of spending" }, { target(it); pickTarget = false }, { pickTarget = false },
    )
}

@Composable
private fun Stat3(label: String, value: String, color: Color, modifier: Modifier) {
    Column(modifier) {
        Text(label, style = T.small, color = Ink.textMuted)
        Text(value, style = T.amountS, color = color, maxLines = 1)
    }
}

@Composable
private fun EmergencyCard(s: WealthState, hidden: Boolean, onClick: () -> Unit) {
    val e = s.view.emergency
    InkCard(onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Icon(TrackitIcons.Shield, null, tint = if (e.covered) Ink.wealth else Ink.spend, modifier = Modifier.size(20.dp))
            Text(
                if (e.monthly.isZero) "Emergency fund" else if (e.covered) "Emergency fund is covered" else "Emergency fund is short",
                style = T.bodyM, color = Ink.text, modifier = Modifier.weight(1f),
            )
            e.months?.let {
                val shown = if (it.toDouble() >= e.targetMonths) "${e.targetMonths}" else it.stripTrailingZeros().toPlainString()
                Text("$shown of ${e.targetMonths} months", style = T.amountS, color = if (e.covered) Ink.wealth else Ink.spend)
            }
        }
        if (e.monthly.isZero) {
            Text("Once a month of spending is in, this shows how long the money you can reach in a day would last.", style = T.label, color = Ink.textSecondary)
        } else {
            Bar(e.fraction, if (e.covered) Ink.wealth else Ink.spend)
            Text(
                if (hidden) "${(e.fraction * 100).toInt()}% of a ${e.targetMonths} month target, from money you marked for emergencies." else "${Rupees.format(e.reachable)} you marked for emergencies and can reach within a day, against a ${Rupees.format(e.target)} target (${e.targetMonths} months of ${Rupees.format(e.monthly)}).",
                style = T.label, color = Ink.textSecondary,
            )
        }
    }
}

// ---------------- asset types (screen 16) ----------------

data class AssetTypesState(val types: List<AssetTypeEntity> = emptyList(), val query: String = "")

class AssetTypesVm(private val repo: Repo) : ViewModel() {
    private val query = MutableStateFlow("")
    val state: StateFlow<AssetTypesState> = combine(repo.observeAssetTypes(), query) { t, q -> AssetTypesState(t, q) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AssetTypesState())

    fun query(q: String) { query.value = q }
    fun addOwn(name: String, group: AssetGroup, done: (Long) -> Unit) = viewModelScope.launch {
        if (name.isBlank()) return@launch
        done(repo.addAssetType(name, group))
    }
}

@Composable
fun AssetTypesRoute(vm: AssetTypesVm, back: () -> Unit, go: (String) -> Unit) {
    val s by vm.state.collectAsStateWithLifecycle()
    var own by remember { mutableStateOf(false) }
    ScreenFrame(top = { app.trackit.ui.component.TopBar("Add to wealth", back) }) {
        app.trackit.ui.component.InkField(s.query, vm::query, "Search, e.g. bonds")
        val q = s.query.trim()
        val shown = s.types.filter { q.isEmpty() || it.name.contains(q, ignoreCase = true) }
        for (g in AssetGroup.entries) {
            val list = shown.filter { it.group == g }.sortedWith(compareBy({ !it.builtin }, { it.name }))
            val withOwn = g == AssetGroup.OTHER && q.isEmpty()
            if (list.isEmpty() && !withOwn) continue
            CapsLabel(Groups.label(g), Modifier.padding(top = 6.dp))
            val cells: List<AssetTypeEntity?> = list + if (withOwn) listOf(null) else emptyList()
            cells.chunked(3).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEach { t ->
                        Tile(if (t == null) "+ Your own type" else t.name, Modifier.weight(1f)) {
                            if (t == null) own = true else go(Routes.assetEdit(type = t.id))
                        }
                    }
                    repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
        if (q.isNotEmpty()) Tile("+ Add “$q” as your own type", Modifier.fillMaxWidth()) { own = true }
    }
    if (own) OwnTypeDialog(s.query.trim(), { n, g -> vm.addOwn(n, g) { id -> own = false; go(Routes.assetEdit(type = id)) } }, { own = false })
}

@Composable
private fun Tile(text: String, modifier: Modifier, onClick: () -> Unit) {
    Box(
        modifier.heightIn(min = 64.dp).clip(RoundedCornerShape(14.dp)).background(Ink.surface).border(BorderStroke(1.dp, Ink.outline), RoundedCornerShape(14.dp))
            .clickable(role = Role.Button, onClick = onClick).padding(horizontal = 8.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) { Text(text, style = T.label, color = Ink.text, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis) }
}

@Composable
private fun OwnTypeDialog(start: String, onSave: (String, AssetGroup) -> Unit, onDismiss: () -> Unit) {
    var name by remember { mutableStateOf(start) }
    var group by remember { mutableStateOf(AssetGroup.OTHER) }
    androidx.compose.ui.window.Dialog(onDismiss) {
        Column(Modifier.clip(RoundedCornerShape(20.dp)).background(Ink.surfaceRaised).padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Your own type", style = T.titleS, color = Ink.text)
            app.trackit.ui.component.InkField(name, { name = it }, "Name, e.g. Art or a friend's business")
            Text("Counts under", style = T.label, color = Ink.textSecondary)
            app.trackit.ui.component.ChipFlow {
                AssetGroup.entries.forEach { g -> app.trackit.ui.component.Chip(Groups.label(g), g == group, { group = g }) }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                app.trackit.ui.component.SecondaryButton("Cancel", onDismiss, Modifier.weight(1f))
                PrimaryButton("Add type", { onSave(name, group) }, Modifier.weight(1f), enabled = name.isNotBlank())
            }
        }
    }
}

