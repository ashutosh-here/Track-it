package app.trackit.ui.screen

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.trackit.core.format.Rupees
import app.trackit.core.model.Money
import app.trackit.core.model.TxnType
import app.trackit.data.Repo
import app.trackit.data.TxnWithTags
import app.trackit.ui.component.Amount
import app.trackit.ui.component.BottomBar
import app.trackit.ui.component.Chip
import app.trackit.ui.component.EmptyNote
import app.trackit.ui.component.Fmt
import app.trackit.ui.component.InkField
import app.trackit.ui.component.PlainIconButton
import app.trackit.ui.component.RoundIconButton
import app.trackit.ui.component.ScreenFrame
import app.trackit.ui.component.Tab
import app.trackit.ui.component.TxnRow
import app.trackit.ui.component.TxnRowData
import app.trackit.ui.theme.Ink
import app.trackit.ui.theme.T
import app.trackit.ui.theme.TrackitIcons
import app.trackit.ui.theme.colorOf
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import java.time.LocalDate
import java.time.YearMonth

sealed interface SpendFilter {
    data object All : SpendFilter
    data class OfType(val type: TxnType) : SpendFilter
    data class OfTag(val tagId: Long) : SpendFilter
}

data class DayGroup(val label: String, val total: Money, val rows: List<TxnRowData>)

data class SpendsState(
    val month: YearMonth,
    val canGoForward: Boolean,
    val spent: Money,
    val cameIn: Money,
    val filters: List<Triple<SpendFilter, String, Color?>>,
    val filter: SpendFilter,
    val searching: Boolean,
    val query: String,
    val days: List<DayGroup>,
)

/** TX-6: a month at a time, filters, search, grouped by day. */
@OptIn(ExperimentalCoroutinesApi::class)
class SpendsVm(private val repo: Repo) : ViewModel() {
    private val clock = repo.clock
    private data class Ui(val month: YearMonth, val filter: SpendFilter = SpendFilter.All, val searching: Boolean = false, val query: String = "")
    private val ui = MutableStateFlow(Ui(YearMonth.from(clock.today())))

    private val lookups = combine(repo.observeCategories(), repo.observeTags(), repo.observeAccounts()) { c, t, a -> Lookups.of(c, t, a) }
    private val monthTxns = ui.flatMapLatest { repo.observeMonth(it.month) }

    val state: StateFlow<SpendsState?> = combine(ui, monthTxns, lookups) { u, txns, lk ->
        build(u.month, u.filter, u.searching, u.query, txns, lk)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private fun build(month: YearMonth, filter: SpendFilter, searching: Boolean, query: String, txns: List<TxnWithTags>, lk: Lookups): SpendsState {
        val today = clock.today()
        val spent = txns.filter { it.txn.type == TxnType.EXPENSE }.sumOf { it.txn.amountPaise } - txns.filter { it.txn.type == TxnType.REFUND }.sumOf { it.txn.amountPaise }
        val came = txns.filter { it.txn.type == TxnType.INCOME }.sumOf { it.txn.amountPaise }
        val usedTags = txns.flatMap { it.tags }.distinctBy { it.id }.sortedBy { it.name.lowercase() }
        val filters = buildList<Triple<SpendFilter, String, Color?>> {
            add(Triple(SpendFilter.All, "All", null))
            add(Triple(SpendFilter.OfType(TxnType.EXPENSE), "Expenses", null))
            add(Triple(SpendFilter.OfType(TxnType.INCOME), "Income", null))
            add(Triple(SpendFilter.OfType(TxnType.TRANSFER), "Transfers", null))
            for (t in usedTags) add(Triple(SpendFilter.OfTag(t.id), t.name, colorOf(t.color)))
        }
        val q = query.trim().lowercase()
        val shown = txns.filter { t ->
            val okFilter = when (filter) {
                SpendFilter.All -> true
                is SpendFilter.OfType -> t.txn.type == filter.type || (filter.type == TxnType.EXPENSE && t.txn.type == TxnType.REFUND)
                is SpendFilter.OfTag -> t.tags.any { it.id == filter.tagId }
            }
            val okQuery = q.isEmpty() || t.txn.payee.lowercase().contains(q) || t.txn.note.lowercase().contains(q) ||
                (t.txn.categoryId?.let { lk.categories[it]?.name?.lowercase()?.contains(q) } == true) ||
                t.tags.any { it.name.lowercase().contains(q) } || Rupees.format(Money(t.txn.amountPaise), symbol = false).replace(",", "").contains(q.replace(",", ""))
            okFilter && okQuery
        }
        val days = shown.groupBy { clock.dateTime(it.txn.atMillis).toLocalDate() }.toSortedMap(compareByDescending<LocalDate> { it }).map { (d, l) ->
            val total = l.sumOf { if (it.txn.type == TxnType.EXPENSE) it.txn.amountPaise else 0L }
            DayGroup(Fmt.dayLabel(d, today), Money(total), l.map { lk.row(it, clock, showTime = false) })
        }
        return SpendsState(month, month < YearMonth.from(today), Money(spent), Money(came), filters, filter, searching, query, days)
    }

    fun prev() = ui.update { it.copy(month = it.month.minusMonths(1)) }
    fun next() = ui.update { if (it.month < YearMonth.from(clock.today())) it.copy(month = it.month.plusMonths(1)) else it }
    fun filter(f: SpendFilter) = ui.update { it.copy(filter = f) }
    fun toggleSearch() = ui.update { it.copy(searching = !it.searching, query = "") }
    fun query(q: String) = ui.update { it.copy(query = q) }
}

@Composable
fun SpendsRoute(vm: SpendsVm, go: (String) -> Unit, tab: (Tab) -> Unit) {
    val s by vm.state.collectAsStateWithLifecycle()
    s?.let { SpendsScreen(it, go, tab, vm::prev, vm::next, vm::filter, vm::toggleSearch, vm::query) }
}

@Composable
fun SpendsScreen(
    s: SpendsState, go: (String) -> Unit, tab: (Tab) -> Unit,
    prev: () -> Unit, next: () -> Unit, filter: (SpendFilter) -> Unit, toggleSearch: () -> Unit, query: (String) -> Unit,
) {
    ScreenFrame(bottom = { BottomBar(Tab.SPENDS, tab) }) {
        Row(Modifier.fillMaxWidth().padding(top = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Spends", style = T.title, color = Ink.text, modifier = Modifier.weight(1f))
            RoundIconButton(if (s.searching) TrackitIcons.Close else TrackitIcons.Search, if (s.searching) "Close search" else "Search", toggleSearch)
            Spacer(Modifier.width(10.dp))
            RoundIconButton(TrackitIcons.Plus, "Add a transaction", { go(Routes.add()) })
        }
        if (s.searching) InkField(s.query, query, "Search payee, note, category, tag or amount")
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            PlainIconButton(TrackitIcons.ChevronLeft, "Previous month", prev)
            Text(Fmt.month(s.month), style = T.bodyM.copy(fontSize = T.bar.fontSize), color = Ink.text, textAlign = TextAlign.Center, modifier = Modifier.weight(1f))
            if (s.canGoForward) PlainIconButton(TrackitIcons.ChevronRight, "Next month", next) else Spacer(Modifier.width(44.dp))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Total("Spent", s.spent, Ink.text, Modifier.weight(1f))
            Total("Came in", s.cameIn, Ink.wealth, Modifier.weight(1f))
        }
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for ((f, label, color) in s.filters) Chip(label, f == s.filter, { filter(f) }, color)
        }
        if (s.days.isEmpty()) EmptyNote(if (s.query.isNotBlank()) "Nothing matches." else "Nothing in ${Fmt.monthName(s.month)} yet.")
        for (d in s.days) {
            Column {
                Row(Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 2.dp)) {
                    Text(d.label, style = T.label, color = Ink.textMuted, modifier = Modifier.weight(1f))
                    if (d.total.paise > 0) Text(Rupees.format(d.total), style = T.amountS, color = Ink.textMuted)
                }
                for (r in d.rows) TxnRow(r) { go(Routes.edit(r.id)) }
            }
        }
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun Total(label: String, m: Money, color: Color, modifier: Modifier) {
    Column(modifier.clip(RoundedCornerShape(16.dp)).background(Ink.surface).padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label, style = T.label, color = Ink.textSecondary)
        Amount(m, T.amountM, color)
    }
}
