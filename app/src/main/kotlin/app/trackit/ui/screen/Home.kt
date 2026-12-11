package app.trackit.ui.screen

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.trackit.core.format.Rupees
import app.trackit.core.model.Money
import app.trackit.core.plan.FreeToSpend
import app.trackit.core.plan.PlanMath
import app.trackit.core.plan.SpendItem
import app.trackit.core.model.TxnType
import app.trackit.core.wealth.WealthMath
import app.trackit.data.Repo
import app.trackit.ui.component.Amount
import app.trackit.ui.component.Bar
import app.trackit.ui.component.BottomBar
import app.trackit.ui.component.EmptyNote
import app.trackit.ui.component.Fmt
import app.trackit.ui.component.InkCard
import app.trackit.ui.component.RoundIconButton
import app.trackit.ui.component.ScreenFrame
import app.trackit.ui.component.Sparkline
import app.trackit.ui.component.Tab
import app.trackit.ui.component.TxnRow
import app.trackit.ui.component.TxnRowData
import app.trackit.ui.theme.Ink
import app.trackit.ui.theme.T
import app.trackit.ui.theme.TrackitIcons
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import java.time.LocalDate
import java.time.YearMonth

data class HomeState(
    val today: LocalDate,
    val greeting: String,
    val netWorth: Money?,
    val netWorthChange: Money,
    val netWorthSeries: List<Double>,
    val free: FreeToSpend?,
    val capSet: Boolean,
    val pendingSms: Int,
    val recent: List<TxnRowData>,
)

/** The numbers the Home and Plan screens share: free to spend this month (PL-2, PL-3). */
object MonthMath {
    fun spendItems(txns: List<app.trackit.data.TxnEntity>, clock: app.trackit.data.Clock): List<SpendItem> = txns.map {
        SpendItem(
            date = clock.dateTime(it.atMillis).toLocalDate(), amount = Money(it.amountPaise),
            isRefund = it.type == TxnType.REFUND, countsInCap = it.type == TxnType.EXPENSE && it.countsInCap,
            isRecurringBill = it.recurringId != null && it.type == TxnType.EXPENSE,
            categoryId = it.categoryId,
        )
    }
}

class HomeVm(repo: Repo) : ViewModel() {
    private val clock = repo.clock
    private val month = YearMonth.from(clock.today())

    private val lookups = combine(repo.observeCategories(), repo.observeTags(), repo.observeAccounts()) { c, t, a -> Lookups.of(c, t, a) }
    private val wealth = combine(repo.db.wealth().observeValues(), repo.db.wealth().observeHoldings(), repo.observeAccounts()) { v, h, a -> Triple(v, h, a) }

    val state: StateFlow<HomeState?> = combine(
        repo.observeRecent(4), repo.observeMonth(month), lookups,
        combine(repo.observePlans(), repo.observeRecurring(), repo.db.sms().observePending()) { p, r, s -> Triple(p, r, s.size) },
        wealth,
    ) { recent, monthTxns, lk, (plans, rec, pending), (values, holdings, accounts) ->
        val today = clock.today()
        val plan = PlanMath.planFor(month, plans)
        val free = plan?.let {
            val fixed = Repo.fixedBills(rec.map { r -> r.rule }, month)
            val flex = PlanMath.flexibleSpent(MonthMath.spendItems(monthTxns.map { m -> m.txn }, clock), month)
            PlanMath.freeToSpend(it.cap, fixed, flex, today)
        }
        val live = holdings.map { it.id }.toSet()
        val points = WealthScreenMath.points(values.filter { it.holdingId in live })
        val balances = WealthScreenMath.balances(accounts)
        val nw = if (holdings.isEmpty() && balances.isZero) null else WealthMath.netWorthOn(points, today, balances)
        val monthStart = month.atDay(1).minusDays(1)
        val change = if (nw == null) Money.ZERO else nw - WealthMath.netWorthOn(points, monthStart, balances)
        val series = if (nw == null) emptyList() else WealthMath.series(points, today.minusMonths(11), today).map { it.second.paise.toDouble() }
        val hour = clock.now().hour
        HomeState(
            today = today,
            greeting = when (hour) { in 5..11 -> "Good morning"; in 12..16 -> "Good afternoon"; else -> "Good evening" },
            netWorth = nw, netWorthChange = change, netWorthSeries = series,
            free = free, capSet = plan != null, pendingSms = pending,
            recent = recent.map { lk.row(it, clock, showTime = true) },
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
}

@Composable
fun HomeRoute(vm: HomeVm, go: (String) -> Unit, tab: (Tab) -> Unit) {
    val s by vm.state.collectAsStateWithLifecycle()
    s?.let { HomeScreen(it, go, tab) }
}

@Composable
fun HomeScreen(s: HomeState, go: (String) -> Unit, tab: (Tab) -> Unit) {
    ScreenFrame(bottom = { BottomBar(Tab.HOME, tab) }) {
        Row(Modifier.fillMaxWidth().padding(top = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(Fmt.weekday(s.today), style = T.label, color = Ink.textSecondary)
                Text(s.greeting, style = T.titleS.copy(fontSize = T.titleS.fontSize * 1.1f), color = Ink.text)
            }
            RoundIconButton(TrackitIcons.Plus, "Add a transaction", { go(Routes.add()) })
            Spacer(Modifier.width(10.dp))
            RoundIconButton(TrackitIcons.Settings, "Settings", { go(Routes.SETTINGS) })
        }
        if (s.netWorth != null) {
            InkCard(onClick = { tab(Tab.WEALTH) }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Net worth", style = T.label, color = Ink.textSecondary, modifier = Modifier.weight(1f))
                    Icon(TrackitIcons.ChevronRight, null, tint = Ink.textMuted, modifier = Modifier.size(18.dp))
                }
                Amount(s.netWorth, T.hero)
                val up = !s.netWorthChange.isNegative
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Icon(if (up) TrackitIcons.ArrowUp else TrackitIcons.ArrowDown, null, tint = if (up) Ink.wealth else Ink.warning, modifier = Modifier.size(14.dp))
                    Text(Rupees.format(Money(kotlin.math.abs(s.netWorthChange.paise))) + " this month", style = T.label, color = if (up) Ink.wealth else Ink.warning)
                }
                if (s.netWorthSeries.size > 1) Sparkline(s.netWorthSeries, Ink.wealth, Modifier.fillMaxWidth().height(44.dp))
            }
        } else {
            InkCard(onClick = { tab(Tab.WEALTH) }) {
                Text("Net worth", style = T.label, color = Ink.textSecondary)
                Text("Add what you own to see it grow here.", style = T.body, color = Ink.text)
            }
        }
        FreeCard(s.free, s.capSet, s.today, onClick = { tab(Tab.PLAN) })
        if (s.pendingSms > 0) {
            Row(
                Modifier.fillMaxWidth().heightIn(min = 52.dp).clip(RoundedCornerShape(18.dp)).background(Ink.wealthTint)
                    .clickable(role = Role.Button) { go(Routes.REVIEW) }.padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(TrackitIcons.Message, null, tint = Ink.wealth, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(12.dp))
                Text("${s.pendingSms} new from SMS to check", style = T.bodyM, color = Ink.text, modifier = Modifier.weight(1f))
                Icon(TrackitIcons.ChevronRight, null, tint = Ink.wealth, modifier = Modifier.size(18.dp))
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Recent", style = T.bar, color = Ink.text, modifier = Modifier.weight(1f))
            Text("See all", style = T.labelM, color = Ink.wealth, modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(role = Role.Button) { tab(Tab.SPENDS) }.padding(8.dp))
        }
        if (s.recent.isEmpty()) EmptyNote("Nothing yet. Tap + to add your first spend.")
        Column {
            for (r in s.recent) TxnRow(r) { go(Routes.edit(r.id)) }
        }
        Spacer(Modifier.height(8.dp))
    }
}

/** The free-to-spend card shared by Home and Plan (PL-2, PL-3). */
@Composable
fun FreeCard(f: FreeToSpend?, capSet: Boolean, today: LocalDate, onClick: (() -> Unit)?, showFormula: Boolean = false) {
    InkCard(onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Free to spend in ${Fmt.monthName(YearMonth.from(today))}", style = T.label, color = Ink.textSecondary, modifier = Modifier.weight(1f))
            if (f != null) Text("${f.daysLeft} ${if (f.daysLeft == 1) "day" else "days"} left", style = T.small, color = Ink.textMuted)
        }
        if (f == null || !capSet) {
            Text("Set a spending cap in Plan to see what is free to spend.", style = T.body, color = Ink.text)
            return@InkCard
        }
        val over = f.free.isNegative
        Row(verticalAlignment = Alignment.Bottom) {
            Amount(f.free, T.amountL, if (over) Ink.warning else Ink.text)
            Spacer(Modifier.width(8.dp))
            Text("left of ${Rupees.format(f.flexibleRoom)}", style = T.label.copy(fontFamily = T.amount.fontFamily), color = Ink.textSecondary, modifier = Modifier.padding(bottom = 4.dp))
        }
        Bar(f.usedFraction, Ink.spend)
        val text = when {
            showFormula -> "Your ${Rupees.format(f.cap)} cap minus ${Rupees.format(f.fixed)} of fixed bills."
            over -> "You are ${Rupees.format(-f.free)} over this month's cap."
            f.fixed.paise > 0 -> "About ${Rupees.format(f.perDay)} a day. Rent and subscriptions are set aside already."
            else -> "About ${Rupees.format(f.perDay)} a day for the rest of the month."
        }
        Text(text, style = T.label, color = Ink.textSecondary)
    }
}
