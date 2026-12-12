package app.trackit.ui.screen

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.background
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.trackit.core.format.Rupees
import app.trackit.core.insights.MoneyItem
import app.trackit.core.insights.MonthSummary
import app.trackit.core.model.Money
import app.trackit.core.period.Period
import app.trackit.data.CategoryEntity
import app.trackit.data.HideState
import app.trackit.data.RecurringKind
import app.trackit.data.Repo
import app.trackit.data.fixedCosts
import app.trackit.data.monthlyBase
import app.trackit.data.observeHide
import app.trackit.data.setHide
import app.trackit.data.toggleEye
import app.trackit.ui.component.*
import app.trackit.ui.theme.Ink
import app.trackit.ui.theme.T
import app.trackit.ui.theme.colorOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

/** One line of "Where the money goes" (R3-27). */
data class GoesLine(val key: String, val title: String, val sub: String, val amount: Money, val per: String, val icon: String, val color: androidx.compose.ui.graphics.Color)

data class InsightsState(
    val period: Period,
    val today: LocalDate,
    val summary: MonthSummary,
    val budget: Money,
    val goes: List<GoesLine>,
    val cats: Map<Long, CategoryEntity>,
)

/** Insights (R3-27, design 14): spent each month with average, saved and budget; where the money goes; top payees. */
@OptIn(ExperimentalCoroutinesApi::class)
class InsightsVm(val repo: Repo) : ViewModel() {
    private val period = MutableStateFlow<Period>(Period.LastMonths(6))
    val hide: StateFlow<HideState> = repo.observeHide().stateIn(viewModelScope, SharingStarted.Eagerly, HideState(false, true, true, false))

    val state: StateFlow<InsightsState?> = period.flatMapLatest { p ->
        val today = repo.today()
        val r = p.range(today)
        combine(repo.observeRange(r.from, r.to), repo.observeCategories(), repo.observeRecurring(), repo.observeSettings()) { t, c, rec, s -> InsQuad(t, c, rec, s) }
            .mapLatest { (txns, cats, rec, settings) ->
                val items = txns.map { MoneyItem(repo.clock.dateTime(it.txn.atMillis).toLocalDate(), Money(it.txn.amountPaise), it.txn.type, it.txn.payee, it.txn.categoryId) }
                val sum = MonthSummary.of(items, r.from, today)
                val byId = cats.associateBy { it.id }
                val fixed = repo.fixedCosts()
                val budget = withContext(Dispatchers.IO) { repo.monthlyBase(settings, today, Money.ZERO) }
                val rules = rec.map { it.rule }.filter { !it.paused }
                fun monthly(k: RecurringKind) = rules.filter { it.kind == k }.fold(Money.ZERO) { a, x -> a + Money(Math.round(x.amountPaise * Repo.scheduleOf(x).perMonth())) }
                fun names(k: RecurringKind) = rules.filter { it.kind == k }.sortedByDescending { it.amountPaise }.map { it.name }.distinct()
                val subs = monthly(RecurringKind.SUBSCRIPTION)
                val inv = monthly(RecurringKind.INVESTMENT)
                // Fixed costs hold every repeating bill and subscription; subscriptions get their own line, so they are taken out here.
                val fixedOnly = (fixed.total - subs).let { if (it.isNegative) Money.ZERO else it }
                val fixedNames = fixed.byCategory.entries.sortedByDescending { it.value.paise }.mapNotNull { e -> e.key?.let { byId[it]?.name } }
                    .let { l -> (l + names(RecurringKind.BILL)).distinct() }
                val fixedCats = fixed.byCategory.keys.filterNotNull().toSet()
                val other = (sum.average - fixedOnly - subs).let { if (it.isNegative) Money.ZERO else it }
                val otherNames = items.filter { it.type == app.trackit.core.model.TxnType.EXPENSE && it.categoryId != null && it.categoryId !in fixedCats }
                    .groupBy { it.categoryId }.mapValues { (_, l) -> l.sumOf { it.amount.paise } }.entries.sortedByDescending { it.value }
                    .mapNotNull { byId[it.key]?.name }
                fun list(l: List<String>, none: String) = if (l.isEmpty()) none else l.take(3).joinToString(", ")
                val goes = buildList {
                    if (fixedOnly.paise > 0) add(GoesLine("fixed", "Fixed costs", list(fixedNames, "Rent and bills"), fixedOnly, "every month", "lock", Ink.warning))
                    if (subs.paise > 0) add(GoesLine("subs", "Subscriptions", list(names(RecurringKind.SUBSCRIPTION), ""), subs, "a month", "repeat", androidx.compose.ui.graphics.Color(0xFF6FD3B8)))
                    if (inv.paise > 0) add(GoesLine("inv", "Investments", list(names(RecurringKind.INVESTMENT), ""), inv, "a month", "trend", Ink.wealth))
                    if (other.paise > 0) add(GoesLine("other", "Everything else", list(otherNames, ""), other, "a month", "pie", Ink.spend))
                }
                InsightsState(p, today, sum, budget, goes, byId)
            }
    }.flowOn(kotlinx.coroutines.Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun period(p: Period) { period.value = p }
}

private data class InsQuad<A, B, C, D>(val a: A, val b: B, val c: C, val d: D)

@Composable
fun InsightsRoute(vm: InsightsVm, go: (String) -> Unit, tab: (Tab) -> Unit) {
    val s by vm.state.collectAsStateWithLifecycle()
    val h by vm.hide.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var sheet by remember { mutableStateOf(false) }
    var periods by remember { mutableStateOf(false) }
    InsightsScreen(s, h, go, tab, onEye = { scope.launch { vm.repo.toggleEye() } }, onHideSettings = { sheet = true }, onPeriod = { periods = true })
    if (sheet) HideSheet(h, { w, sp, t -> scope.launch { vm.repo.setHide(w, sp, t) } }) { sheet = false }
    if (periods && s != null) PeriodSheet("Show insights for", s!!.period, s!!.today, onApply = { vm.period(it); periods = false }, onDismiss = { periods = false })
}

private val mon = DateTimeFormatter.ofPattern("MMM", Locale.ENGLISH)

@Composable
fun InsightsScreen(
    s: InsightsState?, h: HideState, go: (String) -> Unit, tab: (Tab) -> Unit,
    onEye: () -> Unit = {}, onHideSettings: () -> Unit = {}, onPeriod: () -> Unit = {},
) {
    var allPayees by remember { mutableStateOf(false) }
    val hidden = h.hideSpends
    fun m(x: Money) = moneyText(x, hidden)
    MainFrame(Tab.INSIGHTS, tab, onAdd = { go(Routes.add()) }, top = {
        Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp, top = 8.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(s?.let { it.period.sheetLabel() } ?: "", style = T.small, color = Ink.textMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                FitText("Insights", T.titleS.copy(fontFamily = T.bar.fontFamily, fontSize = 24.sp, lineHeight = 29.sp), tag = "title")
            }
            IconBtn("cal", "Pick period", onPeriod, Modifier.testTag("period_button"))
            EyeButton(h.on, onEye, onHideSettings)
            GearBtn { go(Routes.SETTINGS) }
        }
    }) {
        val st = s ?: return@MainFrame
        val sum = st.summary
        if (sum.bars.all { it.second.isZero } && st.goes.isEmpty()) {
            EmptyNote("Insights show once some spends are in.")
            return@MainFrame
        }
        RowsCard(Modifier.testTag("spent_each_month")) {
            Column(Modifier.fillMaxWidth().padding(vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Text("Spent each month", style = T.label, color = Ink.textSecondary)
                MonthBars(sum.bars.takeLast(12), st.budget, YearMonth.from(st.today), Modifier.fillMaxWidth().height(150.dp))
                Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), verticalAlignment = Alignment.CenterVertically) {
                    Stat3("Average", m(sum.average), Ink.text, Modifier.weight(1f))
                    VLine2()
                    Stat3("Saved", sum.savedPct?.let { "$it%" } ?: "—", if ((sum.savedPct ?: 0) < 0) Ink.spend else Ink.wealth, Modifier.weight(1f))
                    VLine2()
                    Stat3("Budget", if (st.budget.isZero) "Not set" else m(st.budget), Ink.text, Modifier.weight(1f))
                }
            }
        }
        if (st.goes.isNotEmpty()) {
            Caption("Where the money goes")
            RowsCard(Modifier.testTag("where_money_goes")) {
                RowsOf(st.goes) { g ->
                    Row3(g.title, g.sub, lead = { Tile(g.icon, g.color) }, onClick = {
                        go(when (g.key) { "inv" -> Routes.WEALTH; "other" -> Routes.SPENDS; else -> Routes.RECURRING })
                    }) {
                        Column(horizontalAlignment = Alignment.End) {
                            Text(m(g.amount), style = T.amount, color = Ink.text, maxLines = 1)
                            Text(g.per, style = T.small, color = Ink.textMuted, maxLines = 1)
                        }
                    }
                }
            }
        }
        if (sum.payees.isNotEmpty()) {
            Caption("Top payees", if (sum.payees.size > 3) (if (allPayees) "Fewer" else "All") else null, onLink = { allPayees = !allPayees })
            RowsCard(Modifier.testTag("top_payees")) {
                RowsOf(sum.payees.take(if (allPayees) 15 else 3)) { p ->
                    val c = p.categoryId?.let { st.cats[it] }
                    Row3(
                        p.name, if (p.count == 1) "1 spend" else "${p.count} spends",
                        lead = { if (c != null) Tile(c.icon.ifBlank { "dots" }, colorOf(c.color)) else LetterAvatar(p.name, Ink.textSecondary, 36.dp) },
                        onClick = { go(Routes.search(p.name)) },
                    ) { Text(m(p.total), style = T.amount, color = Ink.text, maxLines = 1) }
                }
            }
        }
    }
}

@Composable
private fun VLine2() { Box(Modifier.width(1.dp).fillMaxHeight().padding(vertical = 4.dp).background(Ink.outline)) }

/** One bar a month; the month under way is bright, months over budget are tinted (R3-27). */
@Composable
internal fun MonthBars(bars: List<Pair<YearMonth, Money>>, budget: Money, cur: YearMonth, modifier: Modifier) {
    val max = (bars.maxOfOrNull { it.second.paise } ?: 0L).coerceAtLeast(budget.paise).coerceAtLeast(1L)
    Column(modifier.semantics { contentDescription = "Spent each month: " + bars.joinToString { mon.format(it.first) + " " + Rupees.format(it.second) } }) {
        Canvas(Modifier.fillMaxWidth().weight(1f)) {
            val n = bars.size.coerceAtLeast(1)
            val slot = size.width / n
            val w = (slot * 0.42f).coerceAtMost(28.dp.toPx())
            for ((i, b) in bars.withIndex()) {
                val h = (b.second.paise.toFloat() / max * size.height).coerceAtLeast(3f)
                val on = b.first == cur
                val c = if (on) Ink.warning else Ink.warning.copy(alpha = 0.38f)
                drawRoundRect(c, Offset(i * slot + (slot - w) / 2, size.height - h), Size(w, h), CornerRadius(6.dp.toPx()))
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 6.dp)) {
            for (b in bars) Text(
                mon.format(b.first), style = T.small, color = if (b.first == cur) Ink.text else Ink.textMuted, textAlign = TextAlign.Center,
                maxLines = 1, softWrap = false, overflow = TextOverflow.Clip, modifier = Modifier.weight(1f),
            )
        }
    }
}
