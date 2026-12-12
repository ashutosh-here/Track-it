package app.trackit.ui.screen

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.trackit.core.format.Rupees
import app.trackit.core.model.BudgetMode
import app.trackit.core.model.Money
import app.trackit.core.model.TxnType
import app.trackit.core.period.Period
import app.trackit.core.plan.PlanMath
import app.trackit.data.HideState
import app.trackit.data.Repo
import app.trackit.data.TxnWithTags
import app.trackit.data.observeHide
import app.trackit.data.search
import app.trackit.data.setHide
import app.trackit.data.toggleEye
import app.trackit.ui.component.Bar
import app.trackit.ui.component.BottomBar
import app.trackit.ui.component.BudgetRing
import app.trackit.ui.component.CategoryIcon
import app.trackit.ui.component.Chip
import app.trackit.ui.component.EmptyNote
import app.trackit.ui.component.EyeButton
import app.trackit.ui.component.Fmt
import app.trackit.ui.component.HeaderButton
import app.trackit.ui.component.HideSheet
import app.trackit.ui.component.InkCard
import app.trackit.ui.component.InkField
import app.trackit.ui.component.PeriodChips
import app.trackit.ui.component.RoundIconButton
import app.trackit.ui.component.ScreenFrame
import app.trackit.ui.component.Tab
import app.trackit.ui.component.TxnRow
import app.trackit.ui.component.TxnRowData
import app.trackit.ui.component.bankColor
import app.trackit.ui.component.BankBadge
import app.trackit.ui.component.moneyText
import app.trackit.ui.theme.AppIcons
import app.trackit.ui.theme.Ink
import app.trackit.ui.theme.T
import app.trackit.ui.theme.TrackitIcons
import app.trackit.ui.theme.colorOf
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.YearMonth

data class DayGroup(val label: String, val total: Money, val rows: List<TxnRowData>)

/** What the chips under the ring show (R2-26). Transfers were "Moves" (R2-24). */
enum class SpendView(val label: String) { CATEGORIES("Categories"), TAGS("Tags"), ACCOUNTS("Accounts"), TRANSFERS("Transfers") }

/** One line of the breakdown card: a category, tag or account with what was spent there. */
data class SpendLine(val kind: String, val id: Long, val name: String, val icon: String, val color: Color, val amount: Money, val budget: Money?, val fixed: Boolean, val bank: String? = null)

data class SpendsState(
    val period: Period,
    val today: LocalDate,
    val budget: BudgetView,
    /** Spends less refunds in the period, counted or not in the budget. */
    val spent: Money,
    val ringIsBudget: Boolean,
    val view: SpendView,
    val lines: List<SpendLine>,
    val transfers: List<TxnRowData>,
    val moved: Money,
    val recent: List<DayGroup>,
    val all: List<DayGroup>,
    val count: Int,
)

/** Spends (TX-6, R2-26): this month first, a budget ring, chips that drill down, then the newest transactions. */
@OptIn(ExperimentalCoroutinesApi::class)
class SpendsVm(val repo: Repo) : ViewModel() {
    private val clock = repo.clock
    private data class Ui(val period: Period = Period.ThisMonth, val view: SpendView = SpendView.CATEGORIES)
    private val ui = MutableStateFlow(Ui())
    val hide: StateFlow<HideState> = repo.observeHide().stateIn(viewModelScope, SharingStarted.Eagerly, HideState(false, true, true, false))

    private val lookups = combine(repo.observeCategories(), repo.observeTags(), repo.observeAccounts()) { c, t, a -> Lookups.of(c, t, a) }
    private val txns = ui.flatMapLatest { val r = it.period.range(clock.today()); repo.observeRange(r.from, r.to) }

    val state: StateFlow<SpendsState?> = combine(ui, txns, lookups, repo.observePlans()) { u, t, lk, plans ->
        val today = clock.today()
        val isMonth = u.period == Period.ThisMonth || (u.period is Period.Month && (u.period as Period.Month).month == YearMonth.from(today))
        val month = YearMonth.from(today)
        val cap = if (isMonth) PlanMath.planFor(month, plans)?.cap else null
        val range = u.period.range(today)
        val b = BudgetView.of(cap, t.map { it.txn }, if (isMonth) month else YearMonth.from(range.to), today)
        build(u.period, u.view, t, lk, b, isMonth && cap != null)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private fun build(period: Period, view: SpendView, txns: List<TxnWithTags>, lk: Lookups, b: BudgetView, ringIsBudget: Boolean): SpendsState {
        val today = clock.today()
        val months = period.range(today).months.size
        fun net(l: List<TxnWithTags>) = Money(l.sumOf { if (it.txn.type == TxnType.EXPENSE) it.txn.amountPaise else if (it.txn.type == TxnType.REFUND) -it.txn.amountPaise else 0L })
        val spends = txns.filter { it.txn.type == TxnType.EXPENSE || it.txn.type == TxnType.REFUND }
        val lines = when (view) {
            SpendView.CATEGORIES -> spends.groupBy { it.txn.categoryId }.mapNotNull { (id, l) ->
                val c = id?.let { lk.categories[it] }
                val amt = net(l); if (amt.paise <= 0) return@mapNotNull null
                SpendLine("cat", id ?: 0, c?.name ?: "Miscellaneous", c?.icon?.ifBlank { null } ?: "dots", c?.let { colorOf(it.color) } ?: Ink.textSecondary, amt,
                    c?.budgetPaise?.takeIf { c.budgetMode == BudgetMode.AMOUNT || c.budgetMode == BudgetMode.FIXED }?.let { Money(it * months) }, c?.budgetMode == BudgetMode.FIXED)
            }
            SpendView.TAGS -> spends.flatMap { t -> t.tags.map { it to t } }.groupBy { it.first.id }.mapNotNull { (id, l) ->
                val tag = l.first().first
                val amt = net(l.map { it.second }); if (amt.paise <= 0) return@mapNotNull null
                SpendLine("tag", id, "#" + tag.name, "tag", colorOf(tag.color), amt, null, false)
            }
            SpendView.ACCOUNTS -> spends.groupBy { it.txn.accountId }.mapNotNull { (id, l) ->
                val a = id?.let { lk.accounts[it] }
                val amt = net(l); if (amt.paise <= 0) return@mapNotNull null
                SpendLine("acct", id ?: 0, a?.let(Lookups::accountName) ?: "No account", if (a?.kind == app.trackit.core.model.AccountKind.CASH) "cash" else "bank",
                    a?.let { bankColor(it.bank) } ?: Ink.textSecondary, amt, null, false, bank = a?.takeIf { it.kind != app.trackit.core.model.AccountKind.CASH }?.bank)
            }
            SpendView.TRANSFERS -> emptyList()
        }.sortedByDescending { it.amount.paise }
        val moves = txns.filter { it.txn.type.isMove }
        val dayGroups = txns.groupBy { clock.dateTime(it.txn.atMillis).toLocalDate() }.toSortedMap(compareByDescending<LocalDate> { it }).map { (d, l) ->
            DayGroup(Fmt.dayLabel(d, today), net(l), l.sortedByDescending { it.txn.atMillis }.map { lk.row(it, clock, showTime = d == today) })
        }
        val recentRows = txns.filter { !clock.dateTime(it.txn.atMillis).toLocalDate().isBefore(today.minusDays(1)) }
        val recent = if (recentRows.isNotEmpty()) dayGroups.take(2).filter { it.label == "Today" || it.label == "Yesterday" } else dayGroups.take(1)
        return SpendsState(
            period, today, b, net(spends), ringIsBudget, view, lines,
            moves.sortedByDescending { it.txn.atMillis }.map { lk.row(it, clock, showTime = true) }, Money(moves.sumOf { it.txn.amountPaise }),
            recent, dayGroups, txns.size,
        )
    }

    fun period(p: Period) = ui.update { it.copy(period = p) }
    fun view(v: SpendView) = ui.update { it.copy(view = v) }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SpendsRoute(vm: SpendsVm, go: (String) -> Unit, tab: (Tab) -> Unit) {
    val s by vm.state.collectAsStateWithLifecycle()
    val h by vm.hide.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var sheet by remember { mutableStateOf(false) }
    var periods by remember { mutableStateOf(false) }
    s?.let { SpendsScreen(it, h, go, tab, vm::view, onEye = { scope.launch { vm.repo.toggleEye() } }, onHideSettings = { sheet = true }, onPeriod = { periods = true }) }
    if (sheet) HideSheet(h, { w, sp, t -> scope.launch { vm.repo.setHide(w, sp, t) } }) { sheet = false }
    if (periods && s != null) ModalBottomSheet(onDismissRequest = { periods = false }, containerColor = Ink.surface) {
        Column(Modifier.padding(start = 24.dp, end = 24.dp, bottom = 28.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Show spends for", style = T.titleS, color = Ink.text)
            PeriodChips(s!!.period, s!!.today, { vm.period(it); periods = false })
            val today = s!!.today
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (i in 1..6) {
                    val m = YearMonth.from(today).minusMonths(i.toLong())
                    Chip(Fmt.month(m), s!!.period == Period.Month(m), { vm.period(Period.Month(m)); periods = false })
                }
            }
        }
    }
}

@Composable
fun SpendsScreen(
    s: SpendsState, h: HideState, go: (String) -> Unit, tab: (Tab) -> Unit, view: (SpendView) -> Unit,
    onEye: () -> Unit = {}, onHideSettings: () -> Unit = {}, onPeriod: () -> Unit = {},
) {
    var showAll by remember { mutableStateOf(false) }
    val hidden = h.hideSpends
    ScreenFrame(bottom = { BottomBar(Tab.SPENDS, tab) }) {
        Row(Modifier.fillMaxWidth().padding(top = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(if (s.period == Period.ThisMonth) Fmt.month(YearMonth.from(s.today)) else s.period.range(s.today).label(), style = T.label, color = Ink.textSecondary)
                Text("Spends", style = T.title, color = Ink.text)
            }
            HeaderButton("search", "Search") { go(Routes.SEARCH) }
            Spacer(Modifier.width(10.dp))
            HeaderButton("cal", "Pick period") { onPeriod() }
            Spacer(Modifier.width(10.dp))
            EyeButton(h.on, onEye, onHideSettings)
        }
        InkCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                val b = s.budget
                androidx.compose.foundation.layout.Box(Modifier.testTag("total-Spent")) {
                    BudgetRing(
                        if (s.ringIsBudget) b.fraction else if (s.spent.paise > 0) 1.0 else 0.0,
                        if (hidden && s.ringIsBudget) "${b.percentSpent}%" else moneyText(s.spent, hidden), "spent",
                        size = 150.dp, topStyle = if (hidden && s.ringIsBudget) T.amountL else T.amountM,
                    )
                }
                Spacer(Modifier.width(22.dp))
                Column(verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.testTag("spend-stats")) {
                    if (s.ringIsBudget) {
                        val left = b.left!!
                        Stat("Left of ${moneyText(b.cap!!, hidden)}", if (hidden) "${b.percentLeft}%" else Rupees.format(left), if (left.isNegative) Ink.warning else Ink.wealth)
                        Stat("Per day left", if (hidden) b.percentPerDay else Rupees.format(b.perDay ?: Money.ZERO), Ink.text)
                    }
                    Column(Modifier.testTag("total-Came in")) { Stat("Came in", moneyText(b.cameIn, hidden), Ink.text) }
                    if (!s.ringIsBudget) Stat("Moved, not counted", moneyText(s.moved, hidden), Ink.textSecondary)
                }
            }
        }
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (v in SpendView.entries) Chip(v.label, v == s.view, { view(v) })
        }
        if (s.view == SpendView.TRANSFERS) InkCard {
            Text(
                if (s.transfers.isEmpty()) "No transfers or card bills in this period."
                else "${s.transfers.size} transfers and card bills, ${moneyText(s.moved, hidden)}, left out of spends.",
                style = T.label, color = Ink.textSecondary,
            )
            for (r in s.transfers.take(30)) TxnRow(r) { go(Routes.edit(r.id)) }
        } else if (s.lines.isEmpty()) EmptyNote("Nothing spent in this period yet.")
        else InkCard {
            for (l in s.lines.take(12)) BreakRow(l, hidden, s.spent) { go(Routes.drill(l.kind, l.id, s.period)) }
            if (s.lines.size > 12) Text("${s.lines.size - 12} more", style = T.label, color = Ink.textMuted)
        }
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(if (showAll) "All transactions" else if (s.recent.any { it.label == "Today" || it.label == "Yesterday" }) "Today and yesterday" else "Latest", style = T.bar, color = Ink.text, modifier = Modifier.weight(1f))
            if (s.count > 0) Text(if (showAll) "Fewer" else "All ${s.count}", style = T.labelM.copy(fontSize = T.body.fontSize), color = Ink.wealth,
                modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(role = Role.Button) { showAll = !showAll }.padding(8.dp))
        }
        val groups = if (showAll) s.all else s.recent
        if (groups.isEmpty()) EmptyNote("Nothing in this period yet. Tap + on Home to add a spend.")
        for (d in groups) Column {
            if (showAll || groups.size > 1) Row(Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 2.dp)) {
                Text(d.label, style = T.label, color = Ink.textMuted, modifier = Modifier.weight(1f))
                if (d.total.paise > 0) Text(moneyText(d.total, h.hideTxns), style = T.amountS, color = Ink.textMuted)
            }
            for (r in d.rows) TxnRow(r) { go(Routes.edit(r.id)) }
        }
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
fun BreakRow(l: SpendLine, hidden: Boolean, total: Money, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(role = Role.Button, onClickLabel = "Open ${l.name}", onClick = onClick).padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        if (l.bank != null) BankBadge(l.bank, l.color, 48.dp) else CategoryIcon(l.icon, l.color, 48.dp)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(l.name, style = T.bodyM.copy(fontSize = T.bar.fontSize), color = Ink.text, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                val pct = if (total.paise > 0) (l.amount.paise * 100 / total.paise) else 0
                Text(if (hidden) "$pct%" else Rupees.format(l.amount), style = T.amountM, color = Ink.text)
            }
            val frac = when {
                l.budget != null && l.budget.paise > 0 -> l.amount.paise.toDouble() / l.budget.paise
                total.paise > 0 -> l.amount.paise.toDouble() / total.paise
                else -> 0.0
            }
            Bar(frac.coerceIn(0.0, 1.0), if (frac > 1 && !l.fixed && l.budget != null) Ink.warning else l.color)
            Text(
                when {
                    l.fixed -> "Fixed"
                    l.budget != null -> if (hidden) "${(frac * 100).toInt()}% of budget" else "of ${Rupees.format(l.budget)}"
                    else -> "${if (total.paise > 0) l.amount.paise * 100 / total.paise else 0}% of spends"
                },
                style = T.label, color = Ink.textMuted,
            )
        }
        Spacer(Modifier.width(8.dp))
        Icon(AppIcons.get("chev"), null, tint = Ink.textMuted, modifier = Modifier.size(18.dp))
    }
}

// ---------- drill-down (R2-26) ----------

data class MonthGroup(val month: YearMonth, val total: Money, val rows: List<TxnRowData>)
data class DrillState(val title: String, val icon: String, val color: Color, val bank: String?, val period: Period, val today: LocalDate, val total: Money, val months: List<MonthGroup>)

/** One category, tag or account's transactions for the period, grouped by month with a month total. */
class DrillVm(repo: Repo, kind: String, id: Long, period: Period) : ViewModel() {
    private val clock = repo.clock
    private val r = period.range(clock.today())
    val state: StateFlow<DrillState?> = combine(
        repo.observeRange(r.from, r.to), combine(repo.observeCategories(), repo.observeTags(), repo.observeAccounts()) { c, t, a -> Lookups.of(c, t, a) },
    ) { txns, lk ->
        val mine = txns.filter { t ->
            when (kind) {
                "cat" -> !t.txn.type.isMove && (t.txn.categoryId ?: 0L) == id && t.txn.type != TxnType.INCOME
                "tag" -> t.tags.any { it.id == id } && !t.txn.type.isMove
                "acct" -> (t.txn.accountId ?: 0L) == id && (t.txn.type == TxnType.EXPENSE || t.txn.type == TxnType.REFUND)
                else -> false
            }
        }
        fun net(l: List<TxnWithTags>) = Money(l.sumOf { if (it.txn.type == TxnType.REFUND || it.txn.type == TxnType.INCOME) -it.txn.amountPaise else it.txn.amountPaise })
        val (title, icon, color, bank) = when (kind) {
            "cat" -> lk.categories[id].let { c -> Quad(c?.name ?: "Miscellaneous", c?.icon?.ifBlank { null } ?: "dots", c?.let { colorOf(it.color) } ?: Ink.textSecondary, null) }
            "tag" -> lk.tags[id].let { t -> Quad("#" + (t?.name ?: "tag"), "tag", t?.let { colorOf(it.color) } ?: Ink.textSecondary, null) }
            else -> lk.accounts[id].let { a -> Quad(a?.let(Lookups::accountName) ?: "No account", "bank", a?.let { bankColor(it.bank) } ?: Ink.textSecondary, a?.bank) }
        }
        val months = mine.groupBy { YearMonth.from(clock.dateTime(it.txn.atMillis)) }.toSortedMap(compareByDescending { it })
            .map { (m, l) -> MonthGroup(m, net(l), l.sortedByDescending { it.txn.atMillis }.map { lk.row(it, clock, showTime = true) }) }
        DrillState(title, icon, color, bank, period, clock.today(), net(mine), months)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
}

private data class Quad<A, B, C, D>(val a: A, val b: B, val c: C, val d: D)
private operator fun <A, B, C, D> Quad<A, B, C, D>.component1() = a
private operator fun <A, B, C, D> Quad<A, B, C, D>.component2() = b
private operator fun <A, B, C, D> Quad<A, B, C, D>.component3() = c
private operator fun <A, B, C, D> Quad<A, B, C, D>.component4() = d

@Composable
fun DrillRoute(vm: DrillVm, go: (String) -> Unit, back: () -> Unit) {
    val s by vm.state.collectAsStateWithLifecycle()
    val h = app.trackit.ui.component.LocalHide.current
    val st = s ?: return
    ScreenFrame {
        Row(Modifier.fillMaxWidth().padding(top = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            RoundIconButton(TrackitIcons.Back, "Back", back)
            Spacer(Modifier.width(14.dp))
            if (st.bank != null) BankBadge(st.bank, st.color, 44.dp) else CategoryIcon(st.icon, st.color, 44.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(st.period.range(st.today).label(), style = T.label, color = Ink.textSecondary)
                Text(st.title, style = T.titleS, color = Ink.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Text(moneyText(st.total, h.hideSpends), style = T.amountM, color = Ink.text)
        }
        if (st.months.isEmpty()) EmptyNote("Nothing here in this period.")
        val max = st.months.maxOfOrNull { it.total.paise }?.coerceAtLeast(1) ?: 1
        for (m in st.months) InkCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(Fmt.month(m.month), style = T.bar, color = Ink.text, modifier = Modifier.weight(1f))
                Text(moneyText(m.total, h.hideSpends), style = T.amountM, color = Ink.text)
            }
            Bar((m.total.paise.toDouble() / max).coerceIn(0.0, 1.0), st.color)
            for (r in m.rows) TxnRow(r) { go(Routes.edit(r.id)) }
        }
        Spacer(Modifier.height(8.dp))
    }
}

// ---------- search (R2-16) ----------

@OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
class SearchVm(private val repo: Repo) : ViewModel() {
    val query = MutableStateFlow("")
    private val lookups = combine(repo.observeCategories(), repo.observeTags(), repo.observeAccounts()) { c, t, a -> Lookups.of(c, t, a) }
    val results: StateFlow<List<TxnRowData>?> = combine(query.debounce(150), lookups) { q, lk -> q to lk }.mapLatest { (q, lk) ->
        if (q.isBlank()) null else {
            val found = repo.search(q)
            val tags = repo.db.tags().all().associateBy { it.id }
            val links = repo.db.txns().allTxnTags().groupBy { it.txnId }
            found.map { t -> lk.row(TxnWithTags(t, links[t.id].orEmpty().mapNotNull { tags[it.tagId] }), repo.clock, showTime = true) }
        }
    }.flowOn(kotlinx.coroutines.Dispatchers.IO).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
}

@Composable
fun SearchRoute(vm: SearchVm, go: (String) -> Unit, back: () -> Unit) {
    val q by vm.query.collectAsStateWithLifecycle()
    val r by vm.results.collectAsStateWithLifecycle()
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    ScreenFrame {
        Row(Modifier.fillMaxWidth().padding(top = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            RoundIconButton(TrackitIcons.Back, "Back", back)
            Spacer(Modifier.width(12.dp))
            InkField(q, { vm.query.value = it }, "Payee, note, category, tag or amount", Modifier.weight(1f).focusRequester(focus))
        }
        when {
            r == null -> Text("Search every transaction, in all months.", style = T.label, color = Ink.textMuted)
            r!!.isEmpty() -> EmptyNote("Nothing matches.")
            else -> {
                Text("${r!!.size}${if (r!!.size >= 200) "+" else ""} found", style = T.label, color = Ink.textMuted)
                for (row in r!!) TxnRow(row) { go(Routes.edit(row.id)) }
            }
        }
        Spacer(Modifier.height(8.dp))
    }
}
