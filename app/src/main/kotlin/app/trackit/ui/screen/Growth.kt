package app.trackit.ui.screen

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.trackit.core.format.Rupees
import app.trackit.core.model.Money
import app.trackit.core.model.TxnType
import app.trackit.core.plan.PlanMath
import app.trackit.core.report.MonthReport
import app.trackit.core.report.ReportItem
import app.trackit.core.wealth.GrowthView
import app.trackit.data.Repo
import app.trackit.ui.component.Amount
import app.trackit.ui.component.Bar
import app.trackit.ui.component.CapsLabel
import app.trackit.ui.component.Chip
import app.trackit.ui.component.Divider
import app.trackit.ui.component.Dot
import app.trackit.ui.component.EmptyNote
import app.trackit.ui.component.Fmt
import app.trackit.ui.component.InkCard
import app.trackit.ui.component.PlainIconButton
import app.trackit.ui.component.ScreenFrame
import app.trackit.ui.component.TopBar
import app.trackit.ui.theme.Ink
import app.trackit.ui.theme.T
import app.trackit.ui.theme.TrackitIcons
import app.trackit.ui.theme.colorOf
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import java.time.LocalDate
import java.time.YearMonth

// ---------------- growth (screen 18, WL-7) ----------------

enum class GrowthWindow(val label: String, val months: Long?) { M6("6M", 6), Y1("1Y", 12), Y3("3Y", 36), ALL("All", null) }

data class GrowthState(val window: GrowthWindow, val from: LocalDate, val to: LocalDate, val view: GrowthView, val empty: Boolean)

class GrowthVm(repo: Repo) : ViewModel() {
    private val clock = repo.clock
    private val window = MutableStateFlow(GrowthWindow.Y1)

    val state: StateFlow<GrowthState?> = combine(window, repo.observeHoldings(), repo.observeAssetTypes(), repo.observeHoldingValues()) { w, h, t, v ->
        val today = clock.today()
        val first = v.minOfOrNull { it.date }?.let(LocalDate::parse) ?: today
        val from = w.months?.let { today.minusMonths(it) } ?: first
        GrowthState(w, from, today, GrowthView.of(Groups.infos(h, t), WealthScreenMath.points(v), from, today), h.isEmpty())
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun window(w: GrowthWindow) { window.value = w }
}

@Composable
fun GrowthRoute(vm: GrowthVm, back: () -> Unit) {
    val s by vm.state.collectAsStateWithLifecycle()
    s?.let { GrowthScreen(it, vm::window, back) }
}

private fun signed(m: Money) = (if (m.isNegative) "−" else "+") + Rupees.format(if (m.isNegative) -m else m)

@Composable
fun GrowthScreen(s: GrowthState, window: (GrowthWindow) -> Unit, back: () -> Unit) {
    val sp = s.view.split
    ScreenFrame(top = { TopBar("Growth", back) }) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            GrowthWindow.entries.forEach { w -> Chip(w.label, w == s.window, { window(w) }) }
        }
        if (s.empty) {
            EmptyNote("Add something you own to see how it grows.")
            return@ScreenFrame
        }
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Amount(sp.end, T.amountXL)
            val change = sp.end - sp.start
            val span = if (s.window == GrowthWindow.ALL) "since ${Groups.monthYear(s.from)}" else "in ${windowWords(s.window)}"
            Text("${signed(change)} $span", style = T.label, color = if (change.isNegative) Ink.spend else Ink.wealth)
        }
        InkCard {
            GrowthChart(s.view, Modifier.fillMaxWidth().height(180.dp))
            Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                Text(Groups.monthYear(s.from), style = T.small, color = Ink.textMuted)
                Text("Today", style = T.small, color = Ink.textMuted)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Legend("Worth", dashed = false)
                Legend("Money you put in", dashed = true)
            }
        }
        InkCard {
            SplitLine("Start of the period", Rupees.format(sp.start), Ink.text)
            Divider()
            SplitLine("Money you put in", signed(sp.putIn), Ink.text)
            Divider()
            SplitLine("Market growth", signed(sp.market), if (sp.market.isNegative) Ink.spend else Ink.wealth)
            Divider()
            SplitLine("Worth today", Rupees.format(sp.end), Ink.text)
        }
        if (s.view.byType.isNotEmpty()) {
            CapsLabel("${windowWords(s.window).replaceFirstChar { it.uppercase() }}, by type", Modifier.padding(top = 4.dp))
            for ((type, pct) in s.view.byType) Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(type, style = T.body, color = Ink.text, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text((if (pct >= 0) "+" else "−") + "${kotlin.math.abs(pct)}%", style = T.amountS, color = if (pct < 0) Ink.spend else Ink.wealth)
            }
            Text("Growth from the market only, after taking out the money you put in.", style = T.small, color = Ink.textMuted)
        }
    }
}

private fun windowWords(w: GrowthWindow) = when (w) {
    GrowthWindow.M6 -> "6 months"; GrowthWindow.Y1 -> "a year"; GrowthWindow.Y3 -> "3 years"; GrowthWindow.ALL -> "all time"
}

@Composable
private fun SplitLine(label: String, value: String, color: androidx.compose.ui.graphics.Color) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = T.body, color = Ink.textSecondary, modifier = Modifier.weight(1f))
        Text(value, style = T.amount, color = color)
    }
}

@Composable
internal fun Legend(text: String, dashed: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Canvas(Modifier.width(18.dp).height(8.dp)) {
            drawLine(
                if (dashed) Ink.textSecondary else Ink.wealth, Offset(0f, size.height / 2), Offset(size.width, size.height / 2), 2.dp.toPx(),
                pathEffect = if (dashed) PathEffect.dashPathEffect(floatArrayOf(6f, 5f)) else null, cap = StrokeCap.Round,
            )
        }
        Text(text, style = T.small, color = Ink.textSecondary)
    }
}

@Composable
internal fun GrowthChart(v: GrowthView, modifier: Modifier) {
    val worth = v.worth.map { it.second.paise.toDouble() }
    val put = v.putInLine.map { it.second.paise.toDouble() }
    val all = worth + put
    val desc = "Worth went from ${v.worth.firstOrNull()?.second?.let(Rupees::format) ?: "nothing"} to ${v.worth.lastOrNull()?.second?.let(Rupees::format) ?: "nothing"}"
    Canvas(modifier.semantics { contentDescription = desc }) {
        if (worth.size < 2) return@Canvas
        val lo = (all.minOrNull() ?: 0.0) * 0.96
        val hi = (all.maxOrNull() ?: 1.0) * 1.02
        val span = (hi - lo).takeIf { it > 0 } ?: 1.0
        fun x(i: Int, n: Int) = size.width * i / (n - 1).coerceAtLeast(1)
        fun y(v: Double) = (size.height - (v - lo) / span * size.height).toFloat()
        val line = Path().apply { worth.forEachIndexed { i, w -> if (i == 0) moveTo(x(i, worth.size), y(w)) else lineTo(x(i, worth.size), y(w)) } }
        val fill = Path().apply { addPath(line); lineTo(size.width, size.height); lineTo(0f, size.height); close() }
        drawPath(fill, Brush.verticalGradient(listOf(Ink.wealth.copy(alpha = 0.28f), Ink.wealth.copy(alpha = 0f))))
        drawPath(line, Ink.wealth, style = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round))
        if (put.size >= 2) {
            val p = Path().apply { put.forEachIndexed { i, w -> if (i == 0) moveTo(x(i, put.size), y(w)) else lineTo(x(i, put.size), y(w)) } }
            drawPath(p, Ink.textSecondary, style = Stroke(1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f))))
        }
    }
}

// ---------------- monthly report (screen 19, PL-6) ----------------

data class CategoryShare(val name: String, val color: androidx.compose.ui.graphics.Color, val amount: Money)

data class ReportState(val report: MonthReport, val categories: List<CategoryShare>, val hasData: Boolean)

class ReportVm(repo: Repo, val month: YearMonth) : ViewModel() {
    private val clock = repo.clock

    val state: StateFlow<ReportState?> = combine(repo.observeMonth(month), repo.observePlans(), repo.observeHoldingValues(), repo.observeCategories()) { txns, plans, values, cats ->
        val items = txns.map { ReportItem(clock.dateTime(it.txn.atMillis).toLocalDate(), Money(it.txn.amountPaise), it.txn.type, it.txn.categoryId) }
        val invested = investedIn(month, values)
        val plan = PlanMath.planFor(month, plans)
        val r = MonthReport.of(month, items, invested, plan?.cap, plan?.income)
        val byId = cats.associateBy { it.id }
        val shares = r.topCategories.map { (id, m) ->
            val c = id?.let(byId::get)
            CategoryShare(c?.name ?: "No category", c?.let { colorOf(it.color) } ?: Ink.textMuted, m)
        }
        ReportState(r, shares, txns.isNotEmpty() || !invested.isZero)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    companion object {
        /** Money added to holdings in [month], leaving out each holding's opening snapshot (that is its past, not this month). */
        fun investedIn(month: YearMonth, values: List<app.trackit.data.HoldingValueEntity>): Money =
            values.groupBy { it.holdingId }.values.fold(Money.ZERO) { acc, vs ->
                vs.sortedBy { it.date }.drop(1).filter { YearMonth.from(LocalDate.parse(it.date)) == month }
                    .fold(acc) { a, v -> a + Money(v.addedPaise) }
            }
    }
}

@Composable
fun ReportRoute(vm: ReportVm, back: () -> Unit, go: (String) -> Unit) {
    val s by vm.state.collectAsStateWithLifecycle()
    s?.let { ReportScreen(it, back, go) }
}

@Composable
fun ReportScreen(s: ReportState, back: () -> Unit, go: (String) -> Unit) {
    val r = s.report
    ScreenFrame(top = { TopBar(Fmt.month(r.month), back) { PlainIconButton(TrackitIcons.Download, "Export as PDF", { go(Routes.EXPORT_PDF) }) } }) {
        if (!s.hasData) {
            EmptyNote("Nothing was recorded in ${Fmt.month(r.month)}.")
            return@ScreenFrame
        }
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(if (r.income.isZero) "Your month" else "You kept ${r.keptPct}% of your pay", style = T.display, color = Ink.text)
            if (!r.income.isZero) Text(
                "${Rupees.format(r.kept)} of ${Rupees.format(r.income)} went into investments or stayed in the bank." +
                    if (r.fromSavings.isZero) "" else " You also invested ${Rupees.format(r.fromSavings)} from money you already had.",
                style = T.body, color = Ink.textSecondary,
            )
        }
        InkCard {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                ReportStat("Invested", r.invested, r.investedPct, Ink.wealth, Modifier.weight(1f), r.income.isZero)
                ReportStat("Spent", r.spent, r.spentPct, Ink.spend, Modifier.weight(1f), r.income.isZero)
                ReportStat("Left over", r.leftOver, r.leftPct, Ink.cashBar, Modifier.weight(1f), r.income.isZero)
            }
        }
        CapsLabel("Spent by week", Modifier.padding(top = 4.dp))
        InkCard {
            val top = (r.weeks.maxOfOrNull { it.paise } ?: 0L).coerceAtLeast(1L)
            Row(Modifier.fillMaxWidth().height(120.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.Bottom) {
                r.weeks.forEachIndexed { i, w ->
                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(Rupees.compact(w), style = T.small, color = Ink.textSecondary, maxLines = 1)
                        Spacer(Modifier.size(4.dp))
                        Box(
                            Modifier.fillMaxWidth().height((80.0 * w.paise / top).coerceAtLeast(2.0).dp)
                                .clip(RoundedCornerShape(6.dp)).background(Ink.spend),
                        )
                        Spacer(Modifier.size(4.dp))
                        Text(r.weekLabels.getOrElse(i) { "" }, style = T.small, color = Ink.textMuted, maxLines = 1)
                    }
                }
            }
            r.underCap?.let { u ->
                Text(
                    if (u.isNegative) "${Rupees.format(-u)} over your ${Rupees.format(r.cap!!)} cap" else "${Rupees.format(u)} under your ${Rupees.format(r.cap!!)} cap",
                    style = T.label, color = if (u.isNegative) Ink.warning else Ink.wealth,
                )
            }
        }
        if (s.categories.isNotEmpty()) {
            CapsLabel("Top categories", Modifier.padding(top = 4.dp))
            val top = s.categories.maxOf { it.amount.paise }.coerceAtLeast(1L)
            for (c in s.categories) Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Dot(c.color, 10.dp)
                Text(c.name, style = T.body, color = Ink.text, modifier = Modifier.width(110.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Bar(c.amount.paise.toDouble() / top, c.color, Modifier.weight(1f))
                Amount(c.amount, T.amountS)
            }
        }
        Spacer(Modifier.size(8.dp))
    }
}

@Composable
private fun ReportStat(label: String, m: Money, pct: Int, color: androidx.compose.ui.graphics.Color, modifier: Modifier, noIncome: Boolean) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Dot(color, 8.dp)
            Text(label, style = T.label, color = Ink.textSecondary, maxLines = 1)
        }
        Amount(m, T.amountM)
        if (!noIncome) Text("$pct%", style = T.amountS, color = color)
    }
}
