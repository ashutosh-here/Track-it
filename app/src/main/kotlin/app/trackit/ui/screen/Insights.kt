package app.trackit.ui.screen

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.trackit.core.format.Rupees
import app.trackit.core.insights.CategoryTrend
import app.trackit.core.insights.FixedCosts
import app.trackit.core.insights.InsightView
import app.trackit.core.model.Money
import app.trackit.data.CategoryEntity
import app.trackit.data.Repo
import app.trackit.data.fixedCosts
import app.trackit.data.insights
import app.trackit.ui.component.BottomBar
import app.trackit.ui.component.CategoryIcon
import app.trackit.ui.component.EmptyNote
import app.trackit.ui.component.InkCard
import app.trackit.ui.component.ScreenFrame
import app.trackit.ui.component.SplitBar
import app.trackit.ui.component.Tab
import app.trackit.ui.theme.AppIcons
import app.trackit.ui.theme.Ink
import app.trackit.ui.theme.T
import app.trackit.ui.theme.colorOf
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn

data class InsightsState(val view: InsightView, val fixed: FixedCosts, val cats: Map<Long, CategoryEntity>)

/** Insights, which replaced Plan (R2-29): ideas, fixed costs, each category month by month, what is going up. */
@OptIn(ExperimentalCoroutinesApi::class)
class InsightsVm(private val repo: Repo) : ViewModel() {
    val state: StateFlow<InsightsState?> = combine(repo.db.txns().observeCount(), repo.observeCategories(), repo.observeRecurring()) { _, c, _ -> c }
        .mapLatest { cats -> InsightsState(repo.insights(), repo.fixedCosts(), cats.associateBy { it.id }) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
}

@Composable
fun InsightsRoute(vm: InsightsVm, go: (String) -> Unit, tab: (Tab) -> Unit) {
    val s by vm.state.collectAsStateWithLifecycle()
    InsightsScreen(s, tab)
}

@Composable
fun InsightsScreen(s: InsightsState?, tab: (Tab) -> Unit) {
    ScreenFrame(bottom = { BottomBar(Tab.INSIGHTS, tab) }) {
        Column(Modifier.padding(top = 16.dp)) {
            Text("Last 6 months", style = T.label, color = Ink.textSecondary)
            Text("Insights", style = T.title, color = Ink.text)
        }
        if (s == null) return@ScreenFrame
        fun look(id: Long?): Pair<String, Color> = id?.let { s.cats[it] }?.let { (it.icon.ifBlank { "dots" }) to colorOf(it.color) } ?: ("dots" to Ink.textSecondary)
        if (s.view.trends.isEmpty() && s.fixed.total.paise == 0L) {
            EmptyNote("Insights show once a month of spends is in.")
            return@ScreenFrame
        }
        if (s.view.ideas.isNotEmpty()) InkCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Ideas", style = T.bar, color = Ink.text, modifier = Modifier.weight(1f))
                Text("from your numbers", style = T.label, color = Ink.textMuted)
            }
            for ((i, idea) in s.view.ideas.withIndex()) Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 4.dp)) {
                val (ic, col) = when (i) { 0 -> look(s.view.goingUp.firstOrNull()?.categoryId ?: s.view.trends.firstOrNull()?.categoryId); else -> ("bulb" to Ink.spend) }
                CategoryIcon(ic, col, 44.dp, round = true)
                Spacer(Modifier.width(14.dp))
                Text(idea, style = T.body, color = Ink.text, modifier = Modifier.weight(1f))
            }
        }
        if (s.fixed.total.paise > 0) InkCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Fixed every month", style = T.bar, color = Ink.text, modifier = Modifier.weight(1f))
                Text(Rupees.format(s.fixed.total), style = T.amountM, color = Ink.text)
            }
            val parts = s.fixed.byCategory.entries.sortedByDescending { it.value.paise }
            SplitBar(parts.map { (id, m) -> m.paise.toDouble() / s.fixed.total.paise to look(id).second }, Modifier.fillMaxWidth(), height = 10.dp)
            for ((id, m) in parts) Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 2.dp)) {
                val (ic, col) = look(id)
                CategoryIcon(ic, col, 36.dp)
                Spacer(Modifier.width(14.dp))
                Text(id?.let { s.cats[it]?.name } ?: "Other", style = T.body, color = Ink.text, modifier = Modifier.weight(1f))
                Text(Rupees.format(m), style = T.amount, color = Ink.text)
            }
        }
        if (s.view.trends.isNotEmpty()) InkCard {
            val months = s.view.trends.first().months
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Per category, each month", style = T.bar, color = Ink.text, modifier = Modifier.weight(1f))
                Text("${short(months.first().first)} to ${short(months.last().first)}", style = T.label, color = Ink.textMuted)
            }
            for (t in s.view.trends.take(8)) TrendRow(t, look(t.categoryId))
        }
        if (s.view.goingUp.isNotEmpty()) InkCard {
            Text("Going up", style = T.bar, color = Ink.text)
            for (t in s.view.goingUp) Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 4.dp)) {
                val (ic, col) = look(t.categoryId)
                CategoryIcon(ic, col, 44.dp)
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(t.name, style = T.bodyM, color = Ink.text)
                    Text("+${Rupees.format(t.change)} a month since ${java.time.format.DateTimeFormatter.ofPattern("MMMM", java.util.Locale.ENGLISH).format(t.months[t.months.size - 2].first)}", style = T.label, color = Ink.textSecondary)
                }
                Icon(AppIcons.get("trend"), null, tint = Ink.spend, modifier = Modifier.size(20.dp))
            }
        }
        Spacer(Modifier.height(8.dp))
    }
}

private fun short(m: java.time.YearMonth) = java.time.format.DateTimeFormatter.ofPattern("MMM", java.util.Locale.ENGLISH).format(m)

private fun kShort(m: Money): String {
    val r = m.paise / 100.0
    return if (r >= 1000) "₹" + String.format(java.util.Locale.ENGLISH, "%.1fk", r / 1000) else Rupees.format(m)
}

@Composable
private fun TrendRow(t: CategoryTrend, look: Pair<String, Color>) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        CategoryIcon(look.first, look.second, 44.dp)
        Spacer(Modifier.width(14.dp))
        Text(t.name, style = T.body, color = Ink.text, modifier = Modifier.weight(1f), maxLines = 1)
        val max = t.months.maxOf { it.second.paise }.coerceAtLeast(1)
        Canvas(Modifier.width(100.dp).height(44.dp)) {
            val n = t.months.size
            val gap = 4.dp.toPx()
            val w = (size.width - gap * (n - 1)) / n
            for ((i, p) in t.months.withIndex()) {
                val h = (p.second.paise.toFloat() / max) * size.height
                val c = if (i == n - 1) look.second else look.second.copy(alpha = 0.45f)
                drawRoundRect(c, Offset(i * (w + gap), size.height - h.coerceAtLeast(3f)), Size(w, h.coerceAtLeast(3f)), CornerRadius(3f))
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(horizontalAlignment = Alignment.End, modifier = Modifier.width(76.dp)) {
            Text(kShort(t.latest), style = T.amount, color = Ink.text)
            val pc = t.changePercent
            Text(
                if (pc == null) "new" else (if (pc > 0) "+" else if (pc < 0) "−" else "") + "${kotlin.math.abs(pc)}% vs ${short(t.months[t.months.size - 2].first)}",
                style = T.small, color = if ((pc ?: 0) > 0) Ink.spend else if ((pc ?: 0) < 0) Ink.wealth else Ink.textMuted,
            )
        }
    }
}
