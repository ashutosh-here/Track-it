package app.trackit.ui.screen

import app.trackit.ui.component.*
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.background
import androidx.compose.ui.text.style.TextOverflow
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
import androidx.compose.ui.semantics.Role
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
data class SpendLine(val kind: String, val id: Long, val name: String, val icon: String, val color: Color, val amount: Money, val budget: Money?, val fixed: Boolean, val bank: String? = null, val count: Int = 0)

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
                    c?.budgetPaise?.takeIf { c.budgetMode == BudgetMode.AMOUNT || c.budgetMode == BudgetMode.FIXED }?.let { Money(it * months) }, c?.budgetMode == BudgetMode.FIXED, count = l.count { it.txn.type == TxnType.EXPENSE })
            }
            SpendView.TAGS -> spends.flatMap { t -> t.tags.map { it to t } }.groupBy { it.first.id }.mapNotNull { (id, l) ->
                val tag = l.first().first
                val amt = net(l.map { it.second }); if (amt.paise <= 0) return@mapNotNull null
                SpendLine("tag", id, tag.name, "tag", colorOf(tag.color), amt, null, false, count = l.count { it.second.txn.type == TxnType.EXPENSE })
            }
            SpendView.ACCOUNTS -> spends.groupBy { it.txn.accountId }.mapNotNull { (id, l) ->
                val a = id?.let { lk.accounts[it] }
                val amt = net(l); if (amt.paise <= 0) return@mapNotNull null
                SpendLine("acct", id ?: 0, a?.let(Lookups::accountName) ?: "No account", if (a?.kind == app.trackit.core.model.AccountKind.CASH) "cash" else "bank",
                    a?.let { bankColor(it.bank) } ?: Ink.textSecondary, amt, null, false, bank = a?.takeIf { it.kind != app.trackit.core.model.AccountKind.CASH }?.bank, count = l.count { it.txn.type == TxnType.EXPENSE })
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

@Composable
fun SpendsRoute(vm: SpendsVm, go: (String) -> Unit, tab: (Tab) -> Unit) {
    val s by vm.state.collectAsStateWithLifecycle()
    val h by vm.hide.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var sheet by remember { mutableStateOf(false) }
    var periods by remember { mutableStateOf(false) }
    s?.let { SpendsScreen(it, h, go, tab, vm::view, onEye = { scope.launch { vm.repo.toggleEye() } }, onHideSettings = { sheet = true }, onPeriod = { periods = true }) }
    if (sheet) HideSheet(h, { w, sp, t -> scope.launch { vm.repo.setHide(w, sp, t) } }) { sheet = false }
    if (periods && s != null) PeriodSheet("Show spends for", s!!.period, s!!.today, { vm.period(it); periods = false }, { periods = false })
}

/** Spends, round 3 (R3-27, R3-32): one ring with three numbers under it, underline tabs, compact rows. */
@Composable
fun SpendsScreen(
    s: SpendsState, h: HideState, go: (String) -> Unit, tab: (Tab) -> Unit, view: (SpendView) -> Unit,
    onEye: () -> Unit = {}, onHideSettings: () -> Unit = {}, onPeriod: () -> Unit = {},
) {
    var showAll by remember { mutableStateOf(false) }
    val hidden = h.hideSpends
    MainFrame(Tab.SPENDS, tab, onAdd = { go(Routes.add()) }, top = {
        Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp, top = 8.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(if (s.period == Period.ThisMonth) Fmt.month(YearMonth.from(s.today)) else s.period.range(s.today).label(), style = T.small, color = Ink.textMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                FitText("Spends", T.titleS.copy(fontFamily = T.bar.fontFamily, fontSize = 24.sp, lineHeight = 29.sp), tag = "title")
            }
            IconBtn("search", "Search", { go(Routes.search()) })
            IconBtn("cal", "Pick period", onPeriod, Modifier.testTag("period_button"))
            EyeButton(h.on, onEye, onHideSettings)
            GearBtn { go(Routes.SETTINGS) }
        }
    }) {
        val b = s.budget
        RowsCard {
            Column(Modifier.fillMaxWidth().padding(vertical = 12.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
                androidx.compose.foundation.layout.Box(Modifier.testTag("total-Spent")) {
                    BudgetRing(
                        if (s.ringIsBudget) b.fraction else if (s.spent.paise > 0) 1.0 else 0.0,
                        if (hidden && s.ringIsBudget) "${b.percentSpent}%" else moneyText(s.spent, hidden), "spent",
                        size = 156.dp, topStyle = T.amountL,
                    )
                }
                Row(Modifier.fillMaxWidth().height(androidx.compose.foundation.layout.IntrinsicSize.Min).testTag("spend-stats"), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f).testTag("total-Came in")) { Stat3("Came in", moneyText(b.cameIn, hidden), Ink.wealth, Modifier.fillMaxWidth()) }
                    VLine()
                    if (s.ringIsBudget) {
                        val left = b.left!!
                        Stat3("Left", if (hidden) "${b.percentLeft}%" else Rupees.format(left), if (left.isNegative) Ink.warning else Ink.text, Modifier.weight(1f))
                        VLine()
                        Stat3("Per day", if (hidden) b.percentPerDay else Rupees.format(b.perDay ?: Money.ZERO), Ink.text, Modifier.weight(1f))
                    } else {
                        val days = s.period.range(s.today).let { java.time.temporal.ChronoUnit.DAYS.between(it.from, it.to) + 1 }.coerceAtLeast(1)
                        Stat3("Spent a day", moneyText(Money(s.spent.paise / days), hidden), Ink.text, Modifier.weight(1f))
                        VLine()
                        Stat3("Transactions", s.count.toString(), Ink.text, Modifier.weight(1f))
                    }
                }
                if (s.moved.paise > 0) Text("${moneyText(s.moved, hidden)} moved between your accounts, not counted", style = T.small, color = Ink.textMuted, textAlign = TextAlign.Center)
            }
        }
        UnderlineTabs(SpendView.entries.map { it.label }, SpendView.entries.indexOf(s.view), { view(SpendView.entries[it]) })
        if (s.view == SpendView.TRANSFERS) {
            if (s.transfers.isEmpty()) EmptyNote("No transfers or card bills in this period.")
            else RowsCard { RowsOf(s.transfers.take(30)) { r -> TxnRow3(r) { go(Routes.edit(r.id)) } } }
        } else if (s.lines.isEmpty()) EmptyNote("Nothing spent in this period yet.")
        else RowsCard {
            RowsOf(s.lines.take(12)) { l -> BreakRow3(l, hidden, s.spent) { go(Routes.drill(l.kind, l.id, s.period)) } }
            if (s.lines.size > 12) Text("${s.lines.size - 12} more", style = T.small, color = Ink.textMuted, modifier = Modifier.padding(vertical = 8.dp))
        }
        Caption(if (showAll) "All transactions" else if (s.recent.any { it.label == "Today" || it.label == "Yesterday" }) "Today and yesterday" else "Latest",
            if (s.count > 0) (if (showAll) "Fewer" else "All ${s.count}") else null) { showAll = !showAll }
        val groups = if (showAll) s.all else s.recent
        if (groups.isEmpty()) EmptyNote("Nothing in this period yet.")
        for (d in groups) Column {
            if (showAll || groups.size > 1) Row(Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 4.dp)) {
                Text(d.label, style = T.small, color = Ink.textMuted, modifier = Modifier.weight(1f))
                if (d.total.paise > 0) Text(moneyText(d.total, h.hideTxns), style = T.small, color = Ink.textMuted)
            }
            RowsCard { RowsOf(d.rows) { r -> TxnRow3(r) { go(Routes.edit(r.id)) } } }
        }
    }
}

@Composable
private fun VLine() = androidx.compose.foundation.layout.Box(Modifier.width(1.dp).height(36.dp).background(Ink.outline))

/** A category, tag or account in one row: square icon, name and count, amount and share (R3-27). */
@Composable
fun BreakRow3(l: SpendLine, hidden: Boolean, total: Money, onClick: () -> Unit) {
    val pct = if (total.paise > 0) (l.amount.paise * 100 / total.paise) else 0
    val sub = buildString {
        append(if (l.count == 1) "1 spend" else "${l.count} spends")
        when {
            l.fixed && l.budget != null -> append(" · Fixed ${moneyText(l.budget, hidden)} a month")
            l.fixed -> append(" · Fixed")
            l.budget != null -> append(" · of ${moneyText(l.budget, hidden)}")
        }
    }
    val over = l.budget != null && !l.fixed && l.amount.paise > l.budget.paise
    Row3(l.name, sub, lead = { if (l.bank != null) BankBadge(l.bank, l.color, 36.dp) else Tile(l.icon, l.color) }, onClick = onClick, subColor = if (over) Ink.warning else Ink.textMuted) {
        Column(horizontalAlignment = Alignment.End) {
            Text(if (hidden) "$pct%" else Rupees.format(l.amount), style = T.amountS, color = Ink.text, maxLines = 1)
            if (!hidden) Text("$pct%", style = T.small, color = Ink.textMuted, maxLines = 1)
        }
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

// ---------- search (R3-49, design 25) ----------

data class SearchState(val rows: List<TxnRowData>, val total: Money, val count: Int, val more: Boolean)

@OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
class SearchVm(private val repo: Repo, start: String = "") : ViewModel() {
    val query = MutableStateFlow(start)
    /** null is every kind; else "spends", "income" or "moves". */
    val kind = MutableStateFlow<String?>(null)
    val period = MutableStateFlow<Period>(Period.AllTime)
    val today: LocalDate get() = repo.today()
    private val lookups = combine(repo.observeCategories(), repo.observeTags(), repo.observeAccounts()) { c, t, a -> Lookups.of(c, t, a) }
    val results: StateFlow<SearchState?> = combine(query.debounce(150), kind, period, lookups) { q, k, p, lk -> listOf(q, k, p, lk) }.mapLatest { (q0, k0, p0, lk0) ->
        val q = q0 as String; val k = k0 as String?; val p = p0 as Period; val lk = lk0 as Lookups
        if (q.isBlank()) null else {
            val r = p.range(repo.today())
            val lo = if (p == Period.AllTime) Long.MIN_VALUE else repo.clock.millis(r.from.atStartOfDay())
            val hi = if (p == Period.AllTime) Long.MAX_VALUE else repo.clock.millis(r.to.plusDays(1).atStartOfDay())
            val found = repo.search(q, 2000).filter { t ->
                t.atMillis in lo until hi && when (k) {
                    "spends" -> t.type == TxnType.EXPENSE || t.type == TxnType.REFUND
                    "income" -> t.type == TxnType.INCOME
                    "moves" -> t.type.isMove
                    else -> true
                }
            }.sortedByDescending { it.atMillis }
            val total = when (k) {
                "income", "moves" -> found.sumOf { it.amountPaise }
                else -> found.sumOf { when (it.type) { TxnType.EXPENSE -> it.amountPaise; TxnType.REFUND -> -it.amountPaise; else -> 0L } }
            }
            val tags = repo.db.tags().all().associateBy { it.id }
            val links = repo.db.txns().allTxnTags().groupBy { it.txnId }
            val shown = found.take(300)
            SearchState(shown.map { t -> lk.row(TxnWithTags(t, links[t.id].orEmpty().mapNotNull { tags[it.tagId] }), repo.clock, showTime = true) }, Money(total), found.size, found.size > shown.size)
        }
    }.flowOn(kotlinx.coroutines.Dispatchers.IO).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
}

@Composable
fun SearchRoute(vm: SearchVm, go: (String) -> Unit, back: () -> Unit) {
    val q by vm.query.collectAsStateWithLifecycle()
    val k by vm.kind.collectAsStateWithLifecycle()
    val p by vm.period.collectAsStateWithLifecycle()
    val r by vm.results.collectAsStateWithLifecycle()
    val h = app.trackit.ui.component.LocalHide.current
    var periods by remember { mutableStateOf(false) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { if (q.isEmpty()) runCatching { focus.requestFocus() } }
    ScreenFrame(top = { Bar3("Search", back) }) {
        SearchField(q, { vm.query.value = it }, "Payee, note, category, tag or amount", fieldModifier = Modifier.focusRequester(focus))
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Chip(p.sheetLabel(), true, { periods = true }, modifier = Modifier.testTag("search_period"))
            for ((key, label) in listOf("spends" to "Spends", "income" to "Income", "moves" to "Transfers")) {
                Chip(label, k == key, { vm.kind.value = if (k == key) null else key })
            }
        }
        val res = r
        when {
            res == null -> Text("Search every transaction, in all months.", style = T.label, color = Ink.textMuted)
            res.count == 0 -> EmptyNote("Nothing matches.")
            else -> {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        (if (res.count == 1) "1 result" else "${res.count} results") + " · " + moneyText(res.total, h.hideTxns) + " in all",
                        style = T.labelM, color = Ink.textSecondary, modifier = Modifier.weight(1f).testTag("search_total"), maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                    Text("newest first", style = T.small, color = Ink.textMuted)
                }
                RowsCard { RowsOf(res.rows) { row -> TxnRow3(row) { go(Routes.edit(row.id)) } } }
                if (res.more) Text("Showing the newest 300. Type more to narrow it down.", style = T.small, color = Ink.textMuted)
            }
        }
        Spacer(Modifier.height(8.dp))
    }
    if (periods) PeriodSheet("Search in", p, vm.today, onApply = { vm.period.value = it; periods = false }, onDismiss = { periods = false })
}
