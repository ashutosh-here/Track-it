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
import app.trackit.core.insights.Analysis
import app.trackit.core.insights.SpendItem
import app.trackit.core.insights.MonthSummary
import app.trackit.core.model.Money
import app.trackit.core.period.Period
import app.trackit.data.CategoryEntity
import app.trackit.data.HideState
import app.trackit.data.RecurringKind
import app.trackit.data.Repo
import app.trackit.data.fixedCosts
import app.trackit.data.monthlyBase
import app.trackit.data.investmentIds
import app.trackit.data.salaryItems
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
    /** R5-9: each month's categories, biggest first, for the month picked on the bars. */
    val monthCats: Map<YearMonth, List<Pair<Long?, Long>>> = emptyMap(),
    val pace: Analysis.Pace? = null,
    val trendMonth: YearMonth = YearMonth.from(today),
    val trends: List<Analysis.Trend> = emptyList(),
    val week: List<Analysis.DayStat> = emptyList(),
    val split: Analysis.WeekSplit? = null,
    val parts: List<Analysis.PartStat> = emptyList(),
    val untimed: Int = 0,
    val together: List<Analysis.Together> = emptyList(),
)

/** Insights (R3-27, design 14): spent each month with average, saved and budget; where the money goes; top payees. */
@OptIn(ExperimentalCoroutinesApi::class)
class InsightsVm(val repo: Repo) : ViewModel() {
    private val period = repo.memory.insightsPeriod
    val hide: StateFlow<HideState> = repo.observeHide().stateIn(viewModelScope, SharingStarted.Eagerly, HideState(false, true, true, false))

    val state: StateFlow<InsightsState?> = period.flatMapLatest { p ->
        val today = repo.today()
        val r = p.range(today)
        val trendMonth = YearMonth.from(if (r.to.isAfter(today)) today else r.to)
        val from = minOf(r.from, trendMonth.minusMonths(3).atDay(1))
        combine(repo.observeRange(from, r.to), repo.observeCategories(), repo.observeRecurring(), repo.observeSettings()) { t, c, rec, s -> InsQuad(t, c, rec, s) }
            .mapLatest { (allTxns, cats, rec, settings) ->
                // R6-2: costs paid once a month are never stretched: Fixed budget categories, categories of repeating
                // bills and subscriptions, and anything a repeating item posted.
                val fixedCatIds = cats.filter { it.budgetMode == app.trackit.core.model.BudgetMode.FIXED }.map { it.id }.toSet() +
                    rec.map { it.rule }.filter { !it.paused && (it.kind == RecurringKind.BILL || it.kind == RecurringKind.SUBSCRIPTION) }.mapNotNull { it.categoryId }
                val spendItems = allTxns.mapNotNull {
                    val sign = when (it.txn.type) { app.trackit.core.model.TxnType.EXPENSE -> 1; app.trackit.core.model.TxnType.REFUND -> -1; else -> 0 }
                    if (sign == 0) null else SpendItem(
                        repo.clock.dateTime(it.txn.atMillis), sign * it.txn.amountPaise, it.txn.payee, it.txn.categoryId,
                        fixed = it.txn.recurringId != null || (it.txn.categoryId != null && it.txn.categoryId in fixedCatIds),
                    )
                }
                val inPeriod = spendItems.filter { !it.at.toLocalDate().isBefore(r.from) && !it.at.toLocalDate().isAfter(r.to) }
                val txns = allTxns.filter { val d = repo.clock.dateTime(it.txn.atMillis).toLocalDate(); !d.isBefore(r.from) && !d.isAfter(r.to) }
                // R7-6: money put into wealth from a bank counts as invested, money cut from salary too, but only the first comes off what is left.
                val investIds = repo.investmentIds()
                val items = txns.map {
                    MoneyItem(
                        repo.clock.dateTime(it.txn.atMillis).toLocalDate(), Money(it.txn.amountPaise), it.txn.type, it.txn.payee, it.txn.categoryId,
                        invest = if (it.txn.recurringId != null && it.txn.recurringId in investIds) app.trackit.core.model.PaidFrom.BANK else null,
                    )
                } + repo.salaryItems(r.from, r.to)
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
                val monthCats = inPeriod.groupBy { YearMonth.from(it.at) }.mapValues { (_, l) ->
                    l.groupBy { it.categoryId }.map { (k, v) -> k to v.sumOf { it.paise } }.filter { it.second > 0 }.sortedByDescending { it.second }
                }
                val week = Analysis.byWeekday(inPeriod, r.from, if (r.to.isAfter(today)) today else r.to)
                val cur = YearMonth.from(today)
                val pace = if (budget.paise > 0 && !r.to.isBefore(today) && !r.from.isAfter(today)) Analysis.pace(spendItems, cur, today, budget.paise) else null
                InsightsState(
                    p, today, sum, budget, goes, byId, monthCats, pace, trendMonth,
                    Analysis.trends(spendItems, trendMonth, dayOfMonth = if (trendMonth == cur) today.dayOfMonth else null).take(8),
                    week, Analysis.weekSplit(week), Analysis.byDayPart(inPeriod), Analysis.untimed(inPeriod), Analysis.together(inPeriod),
                )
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
    /** Whole rupees, for averages and analysis figures. */
    fun r(paise: Long) = moneyText(Money(Math.round(paise / 100.0) * 100), hidden)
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
        val cur = YearMonth.from(st.today)
        fun catName(id: Long?) = id?.let { st.cats[it]?.name } ?: "No category"
        fun catColor(id: Long?) = id?.let { st.cats[it] }?.let { colorOf(it.color) } ?: Ink.textSecondary
        fun drill(id: Long?, m: YearMonth) = go(Routes.drill("cat", id ?: 0L, Period.Month(m)))

        // ---- Spent each month: tap a month for its categories (R5-9) ----
        var pickedMonth by remember(st.period) { mutableStateOf<String?>(null) }
        RowsCard(Modifier.testTag("spent_each_month")) {
            Column(Modifier.fillMaxWidth().padding(vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Text("Spent each month", style = T.label, color = Ink.textSecondary)
                val bars = sum.bars.takeLast(24).map { (m, v) -> TapBar(mon.format(m), v, m.toString(), faint = m == cur) }
                TapBars(bars, pickedMonth, { b -> pickedMonth = if (pickedMonth == b.key) null else b.key }, hidden, Ink.warning,
                    line = st.budget.takeIf { !it.isZero }, tag = "ins_months")
                val pm = pickedMonth?.let { YearMonth.parse(it) }
                if (pm != null) {
                    val total = sum.bars.firstOrNull { it.first == pm }?.second ?: Money.ZERO
                    val vs = if (st.budget.isZero) null else (st.budget - total).let { d -> if (d.isNegative) "${m(-d)} over the ${m(st.budget)} budget" else "${m(d)} under the ${m(st.budget)} budget" }
                    PickedLine(java.time.format.DateTimeFormatter.ofPattern("MMMM yyyy", Locale.ENGLISH).format(pm), m(total), vs) { pickedMonth = null }
                    HBars(
                        (st.monthCats[pm] ?: emptyList()).take(6).map { (id, v) -> HBar(catName(id), Money(v), null, catColor(id), (id ?: 0L).toString()) },
                        hidden, onTap = { b -> drill(b.key.toLong().takeIf { it != 0L }, pm) }, tag = "ins_month_cats",
                    )
                    app.trackit.ui.component.LinkButton("Open ${mon.format(pm)} in full", { go(Routes.months(pm)) })
                }
                Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), verticalAlignment = Alignment.CenterVertically) {
                    Stat3("Average", m(sum.average), Ink.text, Modifier.weight(1f))
                    VLine2()
                    Stat3("Invested", if (sum.flow.invested.isZero) "—" else m(sum.flow.invested), Ink.wealth, Modifier.weight(1f).testTag("ins_invested"))
                    VLine2()
                    Stat3("Left", sum.savedPct?.let { "$it%" } ?: "—", if ((sum.savedPct ?: 0) < 0) Ink.spend else Ink.wealth, Modifier.weight(1f).testTag("ins_left"))
                }
                if (sum.flow.cameIn.paise > 0) Text(
                    if (hidden) "Left is what came in, less spending and investing from your banks."
                    else "Came in ${Rupees.format(sum.flow.cameIn)} − spent ${Rupees.format(sum.flow.spent)} − invested from banks ${Rupees.format(sum.flow.investedFromBanks)} = ${Rupees.format(sum.flow.left)} left" +
                        (if (sum.flow.cutFromSalary.paise > 0) ". ${Rupees.format(sum.flow.cutFromSalary)} more was cut from salary before take-home." else "."),
                    style = T.small, color = Ink.textMuted, modifier = Modifier.testTag("ins_flow"),
                )
            }
        }

        // ---- This month against the budget ----
        st.pace?.let { pc ->
            Caption("This month against your budget")
            RowsCard(Modifier.testTag("ins_budget")) {
                Column(Modifier.fillMaxWidth().padding(vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text(r(pc.spent), style = T.amount, color = Ink.text, modifier = Modifier.weight(1f))
                        Text("of ${r(pc.budget)}", style = T.small, color = Ink.textMuted)
                    }
                    PaceBar(pc)
                    val left = Money(pc.left)
                    Text(
                        (if (left.isNegative) "${m(-left)} over the budget. " else "${m(left)} left, about ${r(pc.perDayLeft)} a day. ") +
                            "Day ${pc.day} of ${pc.daysInMonth}. Going by your usual months, it ends near ${r(pc.projected)}.",
                        style = T.small, color = if (pc.ahead) Ink.warning else Ink.textSecondary, modifier = Modifier.testTag("ins_pace"),
                    )
                }
            }
        }

        // ---- Categories against their usual month ----
        if (st.trends.isNotEmpty()) {
            Caption("${java.time.format.DateTimeFormatter.ofPattern("MMMM", Locale.ENGLISH).format(st.trendMonth)} against the usual month")
            RowsCard(Modifier.testTag("ins_trends")) {
                Column(Modifier.fillMaxWidth().padding(vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    HBars(st.trends.map { t ->
                        val ch = t.changePct
                        // R6-2: nothing is stretched. A day-to-day spend is held against what it usually costs by
                        // this day; a fixed cost against its usual month once paid.
                        val byDay = t.byDay?.let { d -> if (t.fixed) "" else " by the ${ordinal(d)}" } ?: ""
                        val sub = when {
                            t.usual <= 0 -> "New this month"
                            t.byDay != null && t.fixed && t.now == 0L -> "Not paid yet · usually ${r(t.usual)}"
                            t.byDay != null && t.now == 0L && ch == null -> "Nothing yet · usually ${r(t.usual)} a month"
                            ch == null -> "Usually ${r(t.usual)} a month"
                            ch >= 10 -> "Up $ch% on the usual ${r(t.compareTo ?: t.usual)}$byDay"
                            ch <= -10 -> "Down ${-ch}% on the usual ${r(t.compareTo ?: t.usual)}$byDay"
                            else -> "About the usual ${r(t.compareTo ?: t.usual)}$byDay"
                        }
                        HBar(catName(t.categoryId), Money(t.now), sub, if ((ch ?: 0) >= 10 || t.usual <= 0) Ink.warning else catColor(t.categoryId), (t.categoryId ?: 0L).toString())
                    }, hidden, onTap = { b -> drill(b.key.toLong().takeIf { it != 0L }, st.trendMonth) }, tag = "ins_trend_bars")
                    Text(
                        "Usual is the average of the 3 months before" +
                            (if (st.trendMonth == cur) ", up to the same day for day-to-day spends. Rent, bills and subscriptions count once." else ".") +
                            " Tap a category to see its spends.",
                        style = T.small, color = Ink.textMuted,
                    )
                }
            }
        }

        // ---- Weekdays and weekends ----
        st.split?.takeIf { st.week.any { it.total > 0 } }?.let { sp ->
            var pickedDay by remember(st.period) { mutableStateOf<String?>(null) }
            Caption("Weekdays and weekends")
            RowsCard(Modifier.testTag("ins_week")) {
                Column(Modifier.fillMaxWidth().padding(vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), verticalAlignment = Alignment.CenterVertically) {
                        Stat3("Weekday", r(sp.weekdayPerDay) + "/day", Ink.text, Modifier.weight(1f))
                        VLine2()
                        Stat3("Weekend", r(sp.weekendPerDay) + "/day", Ink.text, Modifier.weight(1f))
                    }
                    sp.weekendMorePct?.let { pct ->
                        Text(if (pct >= 0) "A weekend day costs $pct% more than a weekday." else "A weekend day costs ${-pct}% less than a weekday.", style = T.small, color = Ink.textSecondary, modifier = Modifier.testTag("ins_week_line"))
                    }
                    TapBars(st.week.map { d -> TapBar(d.day.getDisplayName(java.time.format.TextStyle.SHORT, Locale.ENGLISH), Money(d.perDay), d.day.name) },
                        pickedDay, { b -> pickedDay = if (pickedDay == b.key) null else b.key }, hidden, Ink.spend, height = 120.dp, tag = "ins_week_bars")
                    pickedDay?.let { k ->
                        val d = st.week.first { it.day.name == k }
                        val name = d.day.getDisplayName(java.time.format.TextStyle.FULL, Locale.ENGLISH)
                        PickedLine("${name}s: ${d.count} spends on ${d.days} days", r(d.total),
                            "About ${r(d.perDay)} a ${name.lowercase(Locale.ENGLISH).replaceFirstChar { it.uppercase() }}" + (d.topCategory?.let { ", mostly ${catName(it)}" } ?: "")) { pickedDay = null }
                    }
                }
            }
        }

        // ---- Time of day ----
        if (st.parts.any { it.total > 0 }) {
            var pickedPart by remember(st.period) { mutableStateOf<String?>(null) }
            Caption("Time of day")
            RowsCard(Modifier.testTag("ins_daypart")) {
                Column(Modifier.fillMaxWidth().padding(vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    HBars(st.parts.map { pt -> HBar(pt.part.label, Money(pt.total), "${pt.sharePct}% · ${pt.count} spends · ${pt.part.hours}", Ink.spend, pt.part.name) },
                        hidden, onTap = { b -> pickedPart = if (pickedPart == b.key) null else b.key }, selected = pickedPart, tag = "ins_daypart_bars")
                    pickedPart?.let { k ->
                        val pt = st.parts.first { it.part.name == k }
                        PickedLine("${pt.part.label}: top payees", r(pt.total),
                            pt.topPayees.joinToString(", ") { (n, v) -> "$n ${r(v)}" }.ifBlank { "No spends" }) { pickedPart = null }
                    }
                    if (st.untimed > 0) Text("${st.untimed} imported spends have no time of day and are left out here.", style = T.small, color = Ink.textMuted)
                }
            }
        }

        // ---- How categories relate ----
        if (st.together.isNotEmpty()) {
            Caption("Often on the same day")
            RowsCard(Modifier.testTag("ins_together")) {
                RowsOf(st.together) { t ->
                    Row3(
                        "${catName(t.a)} and ${catName(t.b)}",
                        "Together on ${t.days} of the ${t.ofDays} days with ${if (t.ofDays == t.days) "either" else "the rarer one"}",
                        lead = { Tile(st.cats[t.a]?.icon?.ifBlank { "dots" } ?: "dots", catColor(t.a)) },
                        onClick = { go(Routes.drill("cat", t.a, st.period)) },
                    ) { Text("${t.days} days", style = T.amountS, color = Ink.text, maxLines = 1) }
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
            Caption("Top payees", if (sum.payees.size > 5) (if (allPayees) "Fewer" else "All") else null, onLink = { allPayees = !allPayees })
            RowsCard(Modifier.testTag("top_payees")) {
                Column(Modifier.fillMaxWidth().padding(vertical = 14.dp)) {
                    HBars(sum.payees.take(if (allPayees) 15 else 5).map { p ->
                        HBar(p.name, p.total, if (p.count == 1) "1 spend" else "${p.count} spends", p.categoryId?.let { catColor(it) } ?: Ink.spend, p.name)
                    }, hidden, onTap = { b -> go(Routes.search(b.key)) }, tag = "ins_payees")
                }
            }
        }
    }
}

/** This month's spend against the budget, with a mark where an even pace would be today (R5-9). */
@Composable
private fun PaceBar(p: Analysis.Pace) {
    val frac = if (p.budget <= 0) 0f else (p.spent.toFloat() / p.budget).coerceIn(0f, 1f)
    val mark = if (p.budget <= 0) 0f else (p.expectedByNow.toFloat() / p.budget).coerceIn(0f, 1f)
    Canvas(Modifier.fillMaxWidth().height(14.dp).semantics { contentDescription = "Spent ${(frac * 100).toInt()}% of the budget, day ${p.day} of ${p.daysInMonth}" }) {
        val r = CornerRadius(size.height / 2)
        drawRoundRect(Ink.surfaceRaised, cornerRadius = r)
        drawRoundRect(if (p.ahead) Ink.warning else Ink.wealth, size = Size(size.width * frac, size.height), cornerRadius = r)
        val x = size.width * mark
        drawRect(Ink.text, Offset(x - 1.dp.toPx(), -2.dp.toPx()), Size(2.dp.toPx(), size.height + 4.dp.toPx()))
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

