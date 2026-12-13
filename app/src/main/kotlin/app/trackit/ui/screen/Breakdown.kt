package app.trackit.ui.screen

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.trackit.core.format.Rupees
import app.trackit.core.model.Money
import app.trackit.core.period.BreakItem
import app.trackit.core.period.BreakRow
import app.trackit.core.period.Breakdown
import app.trackit.core.period.Period
import app.trackit.data.Repo
import app.trackit.ui.component.Amount
import app.trackit.ui.component.Bar
import app.trackit.ui.component.Dot
import app.trackit.ui.component.EmptyNote
import app.trackit.ui.component.PeriodChips
import app.trackit.ui.component.ScreenFrame
import app.trackit.ui.component.Segmented
import app.trackit.ui.component.TopBar
import app.trackit.ui.theme.Ink
import app.trackit.ui.theme.T
import app.trackit.ui.theme.colorOf
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import java.time.LocalDate

data class BreakLine(val name: String, val color: Color, val amount: Money, val count: Int, val share: Double)

data class BreakdownState(
    val period: Period,
    val today: LocalDate,
    val b: Breakdown,
    val months: List<Pair<String, Money>>,
    val categories: List<BreakLine>,
    val tags: List<BreakLine>,
    val accounts: List<BreakLine>,
)

/** TX-9: totals, month bars and the split by category, tag and account for a period. */
@OptIn(ExperimentalCoroutinesApi::class)
class BreakdownVm(private val repo: Repo, start: Period) : ViewModel() {
    private val clock = repo.clock
    private val period = MutableStateFlow(start)
    private val lookups = combine(repo.observeCategories(), repo.observeTags(), repo.observeAccounts()) { c, t, a -> Lookups.of(c, t, a) }
    private val txns = period.flatMapLatest { val r = it.range(clock.today()); repo.observeRange(r.from, r.to) }

    val state: StateFlow<BreakdownState?> = combine(period, txns, lookups) { p, list, lk ->
        val today = clock.today()
        val range = p.range(today)
        val items = list.map { t ->
            BreakItem(clock.dateTime(t.txn.atMillis).toLocalDate(), t.txn.type, Money(t.txn.amountPaise), t.txn.categoryId, t.tags.map { it.id }.toSet(), t.txn.accountId, t.txn.toAccountId)
        }
        val b = Breakdown.of(items, range)
        fun lines(rows: List<BreakRow>, name: (Long?) -> Pair<String, Color>) = rows.filter { it.amount.paise > 0 }.map { r ->
            val (n, c) = name(r.key); BreakLine(n, c, r.amount, r.count, r.share)
        }
        BreakdownState(
            p, today, b,
            b.byMonth.map { (m, v) -> m.month.name.take(3).lowercase().replaceFirstChar { it.uppercase() } to v },
            lines(b.byCategory) { k -> k?.let { lk.categories[it] }?.let { it.name to colorOf(it.color) } ?: ("No category" to Ink.textMuted) },
            lines(b.byTag) { k -> k?.let { lk.tags[it] }?.let { it.name to colorOf(it.color) } ?: ("No tag" to Ink.textMuted) },
            lines(b.byAccount) { k -> k?.let { lk.accounts[it] }?.let { Lookups.accountName(it) to Ink.cashBar } ?: ("No account" to Ink.textMuted) },
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun period(p: Period) { period.value = p }
}

@Composable
fun BreakdownRoute(vm: BreakdownVm, back: () -> Unit) {
    val s by vm.state.collectAsStateWithLifecycle()
    s?.let { BreakdownScreen(it, vm::period, back) }
}

@Composable
fun BreakdownScreen(s: BreakdownState, period: (Period) -> Unit, back: () -> Unit) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    ScreenFrame(top = { TopBar("Where it went", back) }) {
        PeriodChips(s.period, s.today, period)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Stat("Spent", s.b.spent, Ink.spend, Modifier.weight(1f))
            Stat("Came in", s.b.cameIn, Ink.wealth, Modifier.weight(1f))
            Stat("Avg a month", s.b.perMonthAverage, Ink.text, Modifier.weight(1f))
        }
        if (s.months.size > 1) MonthBars(s.months)
        Segmented(listOf("Categories", "Tags", "Accounts"), tab, { tab = it })
        val lines = when (tab) { 0 -> s.categories; 1 -> s.tags; else -> s.accounts }
        if (lines.isEmpty()) EmptyNote("No spending in this period.")
        for (l in lines) Line(l)
        Text(
            "Transfers between your own accounts and card bill payments are left out" +
                (if (s.b.moved.paise > 0) ", ${Rupees.format(s.b.moved)} in this period." else "."),
            style = T.label, color = Ink.textMuted,
        )
    }
}

@Composable
private fun Stat(label: String, m: Money, color: Color, modifier: Modifier) {
    Column(modifier.clip(RoundedCornerShape(16.dp)).background(Ink.surface).padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label, style = T.label, color = Ink.textSecondary, maxLines = 1)
        Amount(m, T.amountS, color)
    }
}

@Composable
private fun MonthBars(months: List<Pair<String, Money>>) {
    val max = months.maxOf { it.second.paise }.coerceAtLeast(1)
    Row(Modifier.fillMaxWidth().height(120.dp).clip(RoundedCornerShape(16.dp)).background(Ink.surface).padding(12.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.Bottom) {
        for ((label, m) in months) {
            Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.Bottom, horizontalAlignment = Alignment.CenterHorizontally) {
                val f = (m.paise.coerceAtLeast(0).toFloat() / max).coerceIn(0.03f, 1f)
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.BottomCenter) {
                    Box(Modifier.fillMaxWidth().fillMaxHeight(f).clip(RoundedCornerShape(6.dp)).background(Ink.spend.copy(alpha = 0.8f)))
                }
                Text(label, style = T.small, color = Ink.textMuted, modifier = Modifier.padding(top = 4.dp))
            }
        }
    }
}

@Composable
private fun Line(l: BreakLine) {
    Column(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Dot(l.color, 10.dp)
            Column(Modifier.weight(1f)) {
                Text(l.name, style = T.bodyM, color = Ink.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("${l.count} ${if (l.count == 1) "payment" else "payments"} · ${(l.share * 100).toInt()}%", style = T.label, color = Ink.textMuted)
            }
            Amount(l.amount, T.amountS)
        }
        Bar(l.share, l.color)
    }
}
