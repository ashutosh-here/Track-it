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
import androidx.compose.runtime.saveable.rememberSaveable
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
import app.trackit.data.investmentIds
import app.trackit.data.salaryItems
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
    /** Moves in the period, each counted once (R5-3). */
    val moves: app.trackit.core.moves.MoveSummary,
    /** This month, and less than a quarter of the planned take-home has come in yet (R5-3). */
    val salaryPending: Boolean = false,
    val recent: List<DayGroup>,
    val all: List<DayGroup>,
    val count: Int,
    /** R7-6: what came in, what was spent, what was invested from the banks and cut from salary, and what is left. */
    val flow: app.trackit.core.insights.MoneyFlow? = null,
)

/** Spends (TX-6, R2-26): this month first, a budget ring, chips that drill down, then the newest transactions. */
@OptIn(ExperimentalCoroutinesApi::class)
class SpendsVm(val repo: Repo) : ViewModel() {
    private val clock = repo.clock
    private data class Ui(val period: Period = Period.ThisMonth, val view: SpendView = SpendView.CATEGORIES)
    private val ui = MutableStateFlow(Ui(repo.memory.spendsPeriod.value, runCatching { SpendView.valueOf(repo.memory.spendsView.value) }.getOrDefault(SpendView.CATEGORIES)))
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
        val planned = if (isMonth) PlanMath.planFor(month, plans)?.income else null
        // R7-6: money put into wealth from a bank comes off what is left; money cut from salary never reached a bank.
        val invest = repo.investmentIds()
        val items = t.map {
            app.trackit.core.insights.MoneyItem(
                clock.dateTime(it.txn.atMillis).toLocalDate(), Money(it.txn.amountPaise), it.txn.type,
                invest = if (it.txn.recurringId != null && it.txn.recurringId in invest) app.trackit.core.model.PaidFrom.BANK else null,
            )
        } + repo.salaryItems(range.from, range.to)
        build(u.period, u.view, t, lk, b, isMonth && cap != null, invest).copy(
            salaryPending = planned != null && planned.paise > 0 && b.cameIn.paise < planned.paise / 4,
            flow = app.trackit.core.insights.MoneyFlow.of(items).takeIf { it.invested.paise > 0 },
        )
    }.flowOn(kotlinx.coroutines.Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private fun build(period: Period, view: SpendView, txns: List<TxnWithTags>, lk: Lookups, b: BudgetView, ringIsBudget: Boolean, invest: Set<Long> = emptySet()): SpendsState {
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
        // R7-6: an investment from a bank is investing, not a move between own accounts.
        val moves = txns.filter { it.txn.type.isMove && (it.txn.recurringId == null || it.txn.recurringId !in invest) }
        val dayGroups = txns.groupBy { clock.dateTime(it.txn.atMillis).toLocalDate() }.toSortedMap(compareByDescending<LocalDate> { it }).map { (d, l) ->
            DayGroup(Fmt.dayLabel(d, today), net(l), l.sortedByDescending { it.txn.atMillis }.map { lk.row(it, clock, showTime = d == today) })
        }
        val recentRows = txns.filter { !clock.dateTime(it.txn.atMillis).toLocalDate().isBefore(today.minusDays(1)) }
        val recent = if (recentRows.isNotEmpty()) dayGroups.take(2).filter { it.label == "Today" || it.label == "Yesterday" } else dayGroups.take(1)
        return SpendsState(
            period, today, b, net(spends), ringIsBudget, view, lines,
            moves.sortedByDescending { it.txn.atMillis }.map { lk.row(it, clock, showTime = true) },
            app.trackit.core.moves.Moves.summarise(moves.map {
                app.trackit.core.moves.MoveItem(it.txn.id, clock.dateTime(it.txn.atMillis).toLocalDate(), it.txn.type, Money(it.txn.amountPaise), it.txn.accountId, it.txn.toAccountId)
            }),
            recent = recent, all = dayGroups, count = txns.size,
        )
    }

    fun period(p: Period) { repo.memory.spendsPeriod.value = p; ui.update { it.copy(period = p) } }
    fun view(v: SpendView) { repo.memory.spendsView.value = v.name; ui.update { it.copy(view = v) } }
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
                // Round 4: the whole date line shows; All time reads "Since 31 Aug 2025", and a long range shrinks to fit.
                FitText(headerPeriod(s.period, s.today), T.small, Ink.textMuted, Modifier.fillMaxWidth(), tag = "period_line")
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
                // R5-2: the ring opens every month side by side.
                val ringMonth = (s.period as? Period.Month)?.month ?: YearMonth.from(s.today)
                androidx.compose.foundation.layout.Box(Modifier.testTag("total-Spent").clickable(role = Role.Button, onClickLabel = "Month by month") { go(Routes.months(ringMonth)) }) {
                    BudgetRing(
                        if (s.ringIsBudget) b.fraction else if (s.spent.paise > 0) 1.0 else 0.0,
                        if (hidden && s.ringIsBudget) "${b.percentSpent}%" else moneyText(s.spent, hidden), "spent",
                        size = 156.dp, topStyle = T.amountL,
                    )
                }
                Row(Modifier.fillMaxWidth().height(androidx.compose.foundation.layout.IntrinsicSize.Min).testTag("spend-stats"), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f).testTag("total-Came in"), horizontalAlignment = Alignment.CenterHorizontally) {
                        Stat3("Came in", moneyText(b.cameIn, hidden), Ink.wealth, Modifier.fillMaxWidth())
                        // R5-3: a bare ₹10 in the middle of the month reads as wrong; say the salary has not come yet.
                        if (s.salaryPending) Text("Salary not in yet", style = T.small, color = Ink.textMuted, maxLines = 1, modifier = Modifier.testTag("salary_pending"))
                    }
                    VLine()
                    if (s.ringIsBudget) {
                        val left = b.left!!
                        Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                            Stat3("Left", if (hidden) "${b.percentLeft}%" else Rupees.format(left), if (left.isNegative) Ink.warning else Ink.text, Modifier.fillMaxWidth())
                            // R5-3: say what Left is measured against.
                            Text("of ${if (hidden) "budget" else Rupees.compact(b.cap!!)}", style = T.small, color = Ink.textMuted, maxLines = 1, modifier = Modifier.testTag("left_of"))
                        }
                        VLine()
                        Stat3("Per day", if (hidden) b.percentPerDay else Rupees.format(b.perDay ?: Money.ZERO), Ink.text, Modifier.weight(1f))
                    } else {
                        val days = s.period.range(s.today).let { java.time.temporal.ChronoUnit.DAYS.between(it.from, it.to) + 1 }.coerceAtLeast(1)
                        Stat3("Spent a day", moneyText(Money(s.spent.paise / days), hidden), Ink.text, Modifier.weight(1f))
                        VLine()
                        Stat3("Transactions", s.count.toString(), Ink.text, Modifier.weight(1f))
                    }
                }
                s.flow?.let { f ->
                    // R7-6: after spending and investing, what of the money that came in is left.
                    Text(
                        if (hidden) "Investing is counted: ${f.leftPct?.let { "$it%" } ?: "—"} of what came in is left."
                        else "${Rupees.format(f.investedFromBanks)} invested from your banks" +
                            (if (f.cutFromSalary.paise > 0) " and ${Rupees.format(f.cutFromSalary)} cut from salary" else "") +
                            ". Came in ${Rupees.format(f.cameIn)} − spent ${Rupees.format(f.spent)} − invested ${Rupees.format(f.investedFromBanks)} = ${Rupees.format(f.left)} left.",
                        style = T.small, color = Ink.textSecondary, textAlign = TextAlign.Center, modifier = Modifier.testTag("flow_line"),
                    )
                }
                if (s.moves.total.paise > 0) Text(
                    "${moneyText(s.moves.total, hidden)} moved between your own accounts. Not spending or income.",
                    style = T.small, color = Ink.textMuted, textAlign = TextAlign.Center,
                    modifier = Modifier.clickable { view(SpendView.TRANSFERS) }.testTag("moved_line"),
                )
            }
        }
        UnderlineTabs(SpendView.entries.map { it.label }, SpendView.entries.indexOf(s.view), { view(SpendView.entries[it]) })
        if (s.view == SpendView.TRANSFERS) {
            if (s.transfers.isEmpty()) EmptyNote("No transfers or card bills in this period.")
            else {
                MovesSplit(s.moves, hidden)
                RowsCard { RowsOf(s.transfers.take(30)) { r -> TxnRow3(r) { go(Routes.edit(r.id)) } } }
            }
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

/** R5-3: what the moved total is made of, each move counted once, in plain words. */
@Composable
private fun MovesSplit(m: app.trackit.core.moves.MoveSummary, hidden: Boolean) {
    RowsCard {
        Column(Modifier.fillMaxWidth().padding(vertical = 10.dp).testTag("moves_split"), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("None of this is spending or income. Each move is counted once, even when both banks sent a message.", style = T.small, color = Ink.textMuted)
            for ((label, v) in listOf("Card bills paid" to m.cardBills, "Between your own accounts" to m.betweenBanks, "Into your accounts from deposits or investments" to m.intoAccounts)) {
                if (v.paise == 0L) continue
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(label, style = T.label, color = Ink.textSecondary, modifier = Modifier.weight(1f))
                    Text(moneyText(v, hidden), style = T.amountS, color = Ink.text, maxLines = 1)
                }
            }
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

data class DrillGroup(val key: String, val name: String, val count: Int, val total: Money, val color: Color)
data class DrillState(
    val kind: String, val id: Long, val title: String, val icon: String, val color: Color, val bank: String?,
    val period: Period, val today: LocalDate, val total: Money, val average: Money?,
    val bars: List<Pair<YearMonth, Money>>, val rows: List<TxnRowData>, val payees: List<DrillGroup>, val tags: List<DrillGroup>,
    /** R5-1: the month whose bar was tapped; the total and lists then show only that month. */
    val picked: YearMonth? = null,
)

/** One category, tag or account (design 13): total for the period, six months of bars, and its spends, payees and tags. */
class DrillVm(repo: Repo, val kind: String, val id: Long, start: Period) : ViewModel() {
    private val clock = repo.clock
    val period = MutableStateFlow(start)
    /** R5-1: a tapped month bar. */
    val picked = MutableStateFlow<YearMonth?>(null)
    @OptIn(ExperimentalCoroutinesApi::class)
    val state: StateFlow<DrillState?> = period.flatMapLatest { p ->
        val today = clock.today()
        val r = p.range(today)
        val barsTo = YearMonth.from(r.to)
        // R5-1: one bar for every month of the period (at least six, at most 24), so a year shows all its months.
        val span = java.time.temporal.ChronoUnit.MONTHS.between(YearMonth.from(r.from), barsTo).toInt().coerceIn(5, 23)
        val barsFrom = barsTo.minusMonths(span.toLong())
        val from = minOf(r.from, barsFrom.atDay(1))
        combine(repo.observeRange(from, r.to), combine(repo.observeCategories(), repo.observeTags(), repo.observeAccounts()) { c, t, a -> Lookups.of(c, t, a) }, picked) { txns, lk, pk ->
            build(p, today, r.from, barsFrom, barsTo, txns, lk, pk)
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun pick(m: YearMonth?) { picked.value = if (picked.value == m) null else m }

    private fun mine(t: TxnWithTags): Boolean = when (kind) {
        "cat" -> !t.txn.type.isMove && (t.txn.categoryId ?: 0L) == id
        "tag" -> t.tags.any { it.id == id } && !t.txn.type.isMove
        "acct" -> (t.txn.accountId ?: 0L) == id && (t.txn.type == TxnType.EXPENSE || t.txn.type == TxnType.REFUND)
        else -> false
    }

    private fun build(p: Period, today: LocalDate, start: LocalDate, barsFrom: YearMonth, barsTo: YearMonth, txns: List<TxnWithTags>, lk: Lookups, pk: YearMonth? = null): DrillState {
        val all = txns.filter(::mine)
        val income = kind == "cat" && all.isNotEmpty() && all.all { it.txn.type == TxnType.INCOME }
        fun net(l: List<TxnWithTags>) = Money(l.sumOf {
            when (it.txn.type) {
                TxnType.EXPENSE -> it.txn.amountPaise
                TxnType.REFUND -> -it.txn.amountPaise
                TxnType.INCOME -> if (income) it.txn.amountPaise else 0L
                else -> 0L
            }
        })
        val startMs = clock.millis(start.atStartOfDay())
        // R6-1: a tapped bar shows that whole month, even when the bar sits before the period's start
        // (the bars always reach back at least six months). Before, the period start still applied, so an
        // earlier month's bar listed nothing and showed ₹0.
        val inPeriod = all.filter { if (pk == null) it.txn.atMillis >= startMs else YearMonth.from(clock.dateTime(it.txn.atMillis)) == pk }.sortedByDescending { it.txn.atMillis }
        val byMonth = all.groupBy { YearMonth.from(clock.dateTime(it.txn.atMillis)) }
        val bars = generateSequence(barsFrom) { it.plusMonths(1) }.takeWhile { it <= barsTo }.map { m -> m to net(byMonth[m].orEmpty()) }.toList()
        val cur = YearMonth.from(today)
        val full = bars.filter { it.first != cur && byMonth.keys.any { k -> k <= it.first } }
        val average = if (full.isEmpty()) null else Money(full.sumOf { it.second.paise } / full.size)
        val (title, icon, color, bank) = when (kind) {
            "cat" -> lk.categories[id].let { c -> Quad(c?.name ?: "Miscellaneous", c?.icon?.ifBlank { null } ?: "dots", c?.let { colorOf(it.color) } ?: Ink.textSecondary, null) }
            "tag" -> lk.tags[id].let { t -> Quad("#" + (t?.name ?: "tag"), "tag", t?.let { colorOf(it.color) } ?: Ink.textSecondary, null) }
            else -> lk.accounts[id].let { a -> Quad(a?.let(Lookups::accountName) ?: "No account", "bank", a?.let { bankColor(it.bank) } ?: Ink.textSecondary, a?.bank) }
        }
        val payees = inPeriod.groupBy { app.trackit.core.categorise.PayeeKeys.normaliseName(it.txn.payee)?.ifBlank { null } ?: it.txn.payee.ifBlank { "Unknown" } }
            .map { (k, l) -> DrillGroup(k, l.first().txn.payee.ifBlank { "Unknown" }, l.size, net(l), color) }
            .sortedByDescending { it.total.paise }
        val tags = inPeriod.flatMap { t -> t.tags.map { it to t } }.groupBy { it.first.id }
            .map { (tid, l) -> DrillGroup(tid.toString(), "#" + l.first().first.name, l.size, net(l.map { it.second }), colorOf(l.first().first.color)) }
            .sortedByDescending { it.total.paise }
        return DrillState(kind, id, title, icon, color, bank, p, today, net(inPeriod), average, bars, inPeriod.map { lk.row(it, clock, showTime = true) }, payees, tags, pk)
    }
}

private data class Quad<A, B, C, D>(val a: A, val b: B, val c: C, val d: D)
private operator fun <A, B, C, D> Quad<A, B, C, D>.component1() = a
private operator fun <A, B, C, D> Quad<A, B, C, D>.component2() = b
private operator fun <A, B, C, D> Quad<A, B, C, D>.component3() = c
private operator fun <A, B, C, D> Quad<A, B, C, D>.component4() = d

@Composable
fun DrillRoute(vm: DrillVm, go: (String) -> Unit, back: () -> Unit, tab: (Tab) -> Unit) {
    val s by vm.state.collectAsStateWithLifecycle()
    val h = app.trackit.ui.component.LocalHide.current
    var periods by remember { mutableStateOf(false) }
    var view by rememberSaveable { mutableStateOf(0) }
    val st = s ?: return
    val over = when (st.kind) { "cat" -> "Category"; "tag" -> "Tag"; else -> "Account" }
    MainFrame(Tab.SPENDS, tab, onAdd = { go(Routes.add()) }, top = {
        Bar3(st.title, back, over) {
            when (st.kind) {
                "cat" -> IconBtn("edit", "Edit category", { go(Routes.newItem("cat", st.id)) }, Modifier.testTag("drill_edit"))
                "tag" -> IconBtn("edit", "Edit tag", { go(Routes.newItem("tag", st.id)) }, Modifier.testTag("drill_edit"))
                else -> IconBtn("edit", "Edit account", { go(Routes.accountEdit(st.id)) }, Modifier.testTag("drill_edit"))
            }
            IconBtn("cal", "Change period", { periods = true }, Modifier.testTag("period_button"))
        }
    }) {
        RowsCard(Modifier.testTag("drill_card")) {
            Column(Modifier.padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (st.bank != null) BankBadge(st.bank, st.color, 44.dp) else Tile(st.icon, st.color, 44.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(st.picked?.let { Fmt.month(it) } ?: periodWords(st.period, st.today), style = T.label, color = Ink.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        FitText(moneyText(st.total, h.hideSpends), T.amountL, tag = "drill_total")
                    }
                    if (st.average != null) Column(horizontalAlignment = Alignment.End) {
                        Text("Average", style = T.small, color = Ink.textMuted, maxLines = 1)
                        Text(moneyText(st.average, h.hideSpends), style = T.amountS, color = Ink.text, maxLines = 1)
                    }
                }
                Spacer(Modifier.height(14.dp))
                // R5-1: every bar shows its amount and can be tapped to see that month.
                TapBars(
                    st.bars.map { (m, v) -> TapBar(m.month.name.take(3).lowercase().replaceFirstChar { it.uppercase() } + if (st.bars.first().first.year != st.bars.last().first.year && m.monthValue == 1) " ${m.year % 100}" else "", v, m.toString()) },
                    st.picked?.toString(), { b -> vm.pick(YearMonth.parse(b.key)) }, h.hideSpends, color = st.color, tag = "drill_bars",
                )
                if (st.picked != null) {
                    Spacer(Modifier.height(10.dp))
                    PickedLine("Showing ${Fmt.month(st.picked)} only", moneyText(st.total, h.hideSpends), onClear = { vm.pick(null) })
                }
            }
        }
        UnderlineTabs(listOf("Spends", "Payees", "Tags"), view, { view = it }, Modifier.testTag(Tags.TABS))
        when (view) {
            0 -> {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(countWords(st.rows.size, "spend"), style = T.labelM, color = Ink.textSecondary, modifier = Modifier.weight(1f))
                    Text("newest first", style = T.small, color = Ink.textMuted)
                }
                if (st.rows.isEmpty()) EmptyNote("Nothing here in this period.")
                else RowsCard(Modifier.testTag("drill_rows")) { RowsOf(st.rows.take(200)) { r -> TxnRow3(r) { go(Routes.edit(r.id)) } } }
            }
            else -> {
                val list = if (view == 1) st.payees else st.tags
                Text(countWords(list.size, if (view == 1) "payee" else "tag") + ", biggest first", style = T.labelM, color = Ink.textSecondary)
                if (list.isEmpty()) EmptyNote(if (view == 1) "Nothing here in this period." else "No tags on these spends.")
                else RowsCard {
                    RowsOf(list) { g ->
                        Row3(
                            g.name, countWords(g.count, "spend"),
                            lead = { if (view == 1) LetterAvatar(g.name, Ink.textSecondary, 36.dp) else Tile("tag", g.color) },
                            onClick = { go(if (view == 1) Routes.search(g.name) else Routes.drill("tag", g.key.toLong(), st.period)) },
                            trailing = { Text(moneyText(g.total, h.hideSpends), style = T.amount, color = Ink.text, maxLines = 1) },
                        )
                    }
                }
            }
        }
    }
    if (periods) PeriodSheet("Show $over".lowercase().replaceFirstChar { it.uppercase() } + " for", st.period, st.today, { vm.period.value = it; periods = false }, { periods = false })
}

private fun countWords(n: Int, word: String) = if (n == 1) "1 $word" else "$n ${word}s"

private fun periodWords(p: Period, today: LocalDate): String = when (p) {
    Period.ThisMonth -> today.month.getDisplayName(java.time.format.TextStyle.FULL, java.util.Locale.ENGLISH) + " so far"
    else -> headerPeriod(p, today)
}

/** The line above a screen title (round 4): this month by name, All time as "Since 31 Aug 2025", other ranges in full. */
fun headerPeriod(p: Period, today: LocalDate): String = when (p) {
    Period.ThisMonth -> Fmt.month(YearMonth.from(today))
    Period.AllTime -> p.range(today).from.let { "Since ${it.dayOfMonth} ${it.month.name.take(3).lowercase().replaceFirstChar { c -> c.uppercase() }} ${it.year}" }
    else -> p.range(today).label()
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
