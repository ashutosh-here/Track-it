package app.trackit.ui.screen

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.trackit.core.format.Rupees
import app.trackit.core.model.Money
import app.trackit.core.model.TxnType
import app.trackit.core.period.Period
import app.trackit.core.plan.PlanMath
import app.trackit.data.Repo
import app.trackit.data.TxnWithTags
import app.trackit.ui.component.*
import app.trackit.ui.theme.Ink
import app.trackit.ui.theme.T
import app.trackit.ui.theme.colorOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import java.time.LocalDate
import java.time.YearMonth

/** One month in the month-by-month view (R5-2). */
data class MonthDetail(
    val month: YearMonth, val spent: Money, val cameIn: Money, val budget: Money?,
    val categories: List<SpendLine>, val tags: List<SpendLine>, val rows: List<TxnRowData>,
)

data class MonthsState(val today: LocalDate, val bars: List<Pair<YearMonth, Money>>, val picked: MonthDetail, val average: Money)

/** R5-2: tapping the Spends ring opens every month side by side; a tapped month shows its categories, tags and transactions. */
class MonthsVm(private val repo: Repo, start: YearMonth?) : ViewModel() {
    private val clock = repo.clock
    val picked = MutableStateFlow(start ?: YearMonth.from(clock.today()))
    private val lookups = combine(repo.observeCategories(), repo.observeTags(), repo.observeAccounts()) { c, t, a -> Lookups.of(c, t, a) }

    val state: StateFlow<MonthsState?> = combine(
        repo.observeRange(YearMonth.from(clock.today()).minusMonths(23).atDay(1), clock.today()), lookups, repo.observePlans(), picked,
    ) { txns, lk, plans, pk -> build(txns, lk, plans, pk) }
        .flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private fun net(l: List<TxnWithTags>) = Money(l.sumOf { when (it.txn.type) { TxnType.EXPENSE -> it.txn.amountPaise; TxnType.REFUND -> -it.txn.amountPaise; else -> 0L } })

    private fun build(txns: List<TxnWithTags>, lk: Lookups, plans: List<app.trackit.core.plan.MonthPlan>, pk: YearMonth): MonthsState {
        val today = clock.today()
        val cur = YearMonth.from(today)
        val byMonth = txns.groupBy { YearMonth.from(clock.dateTime(it.txn.atMillis)) }
        val first = byMonth.keys.minOrNull() ?: cur
        val from = maxOf(first, cur.minusMonths(23)).let { if (java.time.temporal.ChronoUnit.MONTHS.between(it, cur) < 5) cur.minusMonths(5) else it }
        val months = generateSequence(from) { it.plusMonths(1) }.takeWhile { it <= cur }.toList()
        val bars = months.map { it to net(byMonth[it].orEmpty()) }
        val full = bars.filter { it.first != cur && it.second.paise > 0 }
        val avg = if (full.isEmpty()) Money.ZERO else Money(full.sumOf { it.second.paise } / full.size)
        val inMonth = byMonth[pk].orEmpty()
        val spends = inMonth.filter { it.txn.type == TxnType.EXPENSE || it.txn.type == TxnType.REFUND }
        val cats = spends.groupBy { it.txn.categoryId }.mapNotNull { (id, l) ->
            val c = id?.let { lk.categories[it] }
            val amt = net(l); if (amt.paise <= 0) return@mapNotNull null
            SpendLine("cat", id ?: 0, c?.name ?: "Miscellaneous", c?.icon?.ifBlank { null } ?: "dots", c?.let { colorOf(it.color) } ?: Ink.textSecondary, amt, null, false, count = l.count { it.txn.type == TxnType.EXPENSE })
        }.sortedByDescending { it.amount.paise }
        val tags = spends.flatMap { t -> t.tags.map { it to t } }.groupBy { it.first.id }.mapNotNull { (id, l) ->
            val tag = l.first().first
            val amt = net(l.map { it.second }); if (amt.paise <= 0) return@mapNotNull null
            SpendLine("tag", id, tag.name, "tag", colorOf(tag.color), amt, null, false, count = l.count { it.second.txn.type == TxnType.EXPENSE })
        }.sortedByDescending { it.amount.paise }
        val detail = MonthDetail(
            pk, net(inMonth), Money(inMonth.filter { it.txn.type == TxnType.INCOME }.sumOf { it.txn.amountPaise }),
            PlanMath.planFor(pk, plans)?.cap, cats, tags,
            inMonth.sortedByDescending { it.txn.atMillis }.map { lk.row(it, clock, showTime = false) },
        )
        return MonthsState(today, bars, detail, avg)
    }
}

@Composable
fun MonthsRoute(vm: MonthsVm, go: (String) -> Unit, back: () -> Unit, tab: (Tab) -> Unit) {
    val st by vm.state.collectAsStateWithLifecycle()
    val s = st ?: return
    val h = LocalHide.current
    var view by rememberSaveable { mutableStateOf(0) }
    val d = s.picked
    MainFrame(Tab.SPENDS, tab, onAdd = { go(Routes.add()) }, top = { Bar3("Month by month", back, "Spends") }) {
        RowsCard(Modifier.testTag("months_card")) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.Bottom) {
                    Column(Modifier.weight(1f)) {
                        Text(Fmt.month(d.month), style = T.label, color = Ink.textSecondary)
                        FitText(moneyText(d.spent, h.hideSpends), T.amountL, tag = "months_total")
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text("Monthly average", style = T.small, color = Ink.textMuted, maxLines = 1)
                        Text(moneyText(s.average, h.hideSpends), style = T.amountS, color = Ink.text, maxLines = 1)
                    }
                }
                TapBars(
                    s.bars.map { (m, v) -> TapBar(m.month.name.take(3).lowercase().replaceFirstChar { it.uppercase() } + if (m.monthValue == 1) " ${m.year % 100}" else "", v, m.toString()) },
                    d.month.toString(), { vm.picked.value = YearMonth.parse(it.key) }, h.hideSpends, tag = "months_bars",
                )
                val sub = buildList {
                    add("Came in ${moneyText(d.cameIn, h.hideSpends)}")
                    d.budget?.let { b -> add(if (d.spent.paise <= b.paise) "${moneyText(Money(b.paise - d.spent.paise), h.hideSpends)} under the ${Rupees.compact(b)} budget" else "${moneyText(Money(d.spent.paise - b.paise), h.hideSpends)} over the ${Rupees.compact(b)} budget") }
                }.joinToString(" · ")
                Text(sub, style = T.small, color = Ink.textMuted, modifier = Modifier.testTag("months_sub"))
            }
        }
        UnderlineTabs(listOf("Categories", "Tags", "Transactions"), view, { view = it }, Modifier.testTag(Tags.TABS))
        val p = Period.Month(d.month)
        when (view) {
            0, 1 -> {
                val lines = if (view == 0) d.categories else d.tags
                if (lines.isEmpty()) EmptyNote(if (view == 0) "Nothing spent in ${Fmt.month(d.month)}." else "No tags on spends in ${Fmt.month(d.month)}.")
                else RowsCard { RowsOf(lines) { l -> BreakRow3(l, h.hideSpends, d.spent) { go(Routes.drill(l.kind, l.id, p)) } } }
            }
            else -> {
                if (d.rows.isEmpty()) EmptyNote("Nothing in ${Fmt.month(d.month)}.")
                else RowsCard(Modifier.testTag("months_rows")) { RowsOf(d.rows.take(300)) { r -> TxnRow3(r) { go(Routes.edit(r.id)) } } }
            }
        }
        androidx.compose.foundation.layout.Spacer(Modifier.height(8.dp))
    }
}
