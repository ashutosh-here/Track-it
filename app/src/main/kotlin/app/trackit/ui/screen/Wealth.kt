package app.trackit.ui.screen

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

data class WealthState(
    val period: Period,
    val today: LocalDate,
    val view: WealthView,
    val notes: Map<Long, String>,
    val hasHoldings: Boolean,
)

/** WL-6, WL-9: net worth over a period, allocation, the emergency fund and every holding. */
@OptIn(ExperimentalCoroutinesApi::class)
class WealthVm(private val repo: Repo) : ViewModel() {
    private val clock = repo.clock
    private val period = MutableStateFlow<Period>(Period.LastMonths(12))
    private val spend = repo.observeRange(clock.today().withDayOfMonth(1).minusMonths(3), clock.today())

    val state: StateFlow<WealthState?> = combine(
        period,
        combine(repo.observeHoldings(), repo.observeAssetTypes(), repo.observeHoldingValues()) { h, t, v -> Triple(h, t, v) },
        repo.observeAccounts(),
        combine(repo.observeSettings(), repo.observeRecurring(), spend) { s, r, sp -> Triple(s, r, sp) },
    ) { p, (holdings, types, values), accounts, (settings, rec, spendTxns) ->
        val today = clock.today()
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
        val essential = settings[Settings.ESSENTIAL_MONTHLY]?.toLongOrNull()?.let(::Money) ?: WealthView.averageMonthlySpend(byMonth, today)
        val months = settings[Settings.EMERGENCY_MONTHS]?.toIntOrNull() ?: 6
        val view = WealthView.of(infos, WealthScreenMath.points(values), p.range(today), balances, balances, essential, months)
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
        WealthState(p, today, view, notes, infos.isNotEmpty())
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun period(p: Period) { period.value = p }
    fun target(months: Int) = viewModelScope.launch { repo.putSetting(Settings.EMERGENCY_MONTHS, months.toString()) }
}

@Composable
fun WealthRoute(vm: WealthVm, go: (String) -> Unit, tab: (Tab) -> Unit) {
    val s by vm.state.collectAsStateWithLifecycle()
    s?.let { WealthScreen(it, vm::period, { m -> vm.target(m) }, go, tab) }
}

@Composable
fun WealthScreen(s: WealthState, period: (Period) -> Unit, target: (Int) -> Unit, go: (String) -> Unit, tab: (Tab) -> Unit) {
    var pickTarget by remember { mutableStateOf(false) }
    val v = s.view
    ScreenFrame(bottom = { BottomBar(Tab.WEALTH, tab) }) {
        Row(Modifier.fillMaxWidth().padding(top = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Wealth", style = T.title, color = Ink.text, modifier = Modifier.weight(1f))
            RoundIconButton(TrackitIcons.Plus, "Add to wealth", { go(Routes.ASSET_TYPES) })
        }
        if (!s.hasHoldings && v.balances.isZero) {
            EmptyNote("Add your funds, deposits, PF, gold or anything else you own to see your net worth grow.")
            PrimaryButton("Add what you own", { go(Routes.ASSET_TYPES) })
            return@ScreenFrame
        }
        PeriodChips(s.period, s.today, period, showRange = false)
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Net worth", style = T.label, color = Ink.textSecondary)
            Amount(v.end, T.amountXL)
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            val up = !v.change.isNegative
            val since = "${v.range.from.minusDays(1).dayOfMonth} ${Groups.monthYear(v.range.from.minusDays(1))}"
            Row(Modifier.weight(1f), verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(if (up) TrackitIcons.ArrowUp else TrackitIcons.ArrowDown, null, tint = if (up) Ink.wealth else Ink.spend, modifier = Modifier.size(16.dp).padding(top = 2.dp))
                Text(
                    "${Rupees.format(if (up) v.change else -v.change)} ${if (up) "up" else "down"} in ${s.period.label().lowercase()}, from ${Rupees.format(v.start)} on $since",
                    style = T.label, color = if (up) Ink.wealth else Ink.spend,
                )
            }
            Row(
                Modifier.clip(RoundedCornerShape(14.dp)).background(Ink.surfaceRaised).clickable(role = Role.Button) { go(Routes.GROWTH) }
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(TrackitIcons.Trend, null, tint = Ink.text, modifier = Modifier.size(18.dp))
                Text("Growth", style = T.bodyM, color = Ink.text)
            }
        }
        if (v.groups.isNotEmpty()) InkCard {
            SplitBar(v.groups.map { it.value.paise.toDouble() to Groups.color(it.group) }, height = 10.dp)
            v.groups.chunked(2).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    row.forEach { g ->
                        Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Dot(Groups.color(g.group), 10.dp)
                            Text(g.group, style = T.label, color = Ink.textSecondary, modifier = Modifier.weight(1f))
                            Text("${g.share}%", style = T.amountS, color = Ink.text)
                        }
                    }
                    if (row.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }
        EmergencyCard(s, onClick = { pickTarget = true })
        CapsLabel("Everything you own", Modifier.padding(top = 4.dp))
        for (l in v.lines) {
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(role = Role.Button) { go(Routes.assetEdit(l.info.id)) }.padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(l.info.name, style = T.body, color = Ink.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(s.notes[l.info.id] ?: l.info.type, style = T.small, color = Ink.textMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Column(horizontalAlignment = Alignment.End) {
                    Amount(l.end, T.amount)
                    val c = l.change
                    Text(
                        (if (c.isNegative) "−" + Rupees.format(-c) else "+" + Rupees.format(c)) + " · ${l.share}%",
                        style = T.amountS, color = if (c.isNegative) Ink.spend else Ink.wealth,
                    )
                }
            }
        }
        if (!v.balances.isZero) Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Bank balances", style = T.body, color = Ink.text)
                Text("Accounts you count in net worth", style = T.small, color = Ink.textMuted)
            }
            Amount(v.balances, T.amount)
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
private fun EmergencyCard(s: WealthState, onClick: () -> Unit) {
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
                "${Rupees.format(e.reachable)} you can reach within a day, against a ${Rupees.format(e.target)} target (${e.targetMonths} months of ${Rupees.format(e.monthly)}).",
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

