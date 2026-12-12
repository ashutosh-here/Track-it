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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.trackit.core.format.Rupees
import app.trackit.core.insights.NetWorth
import app.trackit.core.insights.PartKind
import app.trackit.core.insights.SnapshotGrowth
import app.trackit.core.model.Money
import app.trackit.core.model.TxnType
import app.trackit.core.plan.FreeToSpend
import app.trackit.core.plan.PlanMath
import app.trackit.core.plan.SpendItem
import app.trackit.data.HideState
import app.trackit.data.RecurringKind
import app.trackit.data.Repo
import app.trackit.data.UpcomingRepeat
import app.trackit.data.growth
import app.trackit.data.netWorthParts
import app.trackit.data.observeHide
import app.trackit.data.setHide
import app.trackit.data.toggleEye
import app.trackit.data.upcomingRepeats
import app.trackit.ui.component.Amount
import app.trackit.ui.component.Bar
import app.trackit.ui.component.BottomBar
import app.trackit.ui.component.BudgetRing
import app.trackit.ui.component.CategoryIcon
import app.trackit.ui.component.EyeButton
import app.trackit.ui.component.Fmt
import app.trackit.ui.component.HeaderButton
import app.trackit.ui.component.HideSheet
import app.trackit.ui.component.InkCard
import app.trackit.ui.component.LocalHide
import app.trackit.ui.component.ScreenFrame
import app.trackit.ui.component.Tab
import app.trackit.ui.component.moneyText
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
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.YearMonth

/** One line of a Home list: a repeating item with its next date and the account it is paid from (R2-28). */
data class RepeatLine(val id: Long, val name: String, val icon: String, val color: Color, val sub: String, val amount: Money)

data class RepeatGroup(val title: String, val monthly: Money, val lines: List<RepeatLine>)

data class HomeState(
    val today: LocalDate,
    val greeting: String,
    val netWorth: Money?,
    val growth: SnapshotGrowth,
    val netWorthNote: String,
    val budget: BudgetView,
    val pendingSms: Int,
    val groups: List<RepeatGroup>,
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

@OptIn(ExperimentalCoroutinesApi::class)
class HomeVm(val repo: Repo) : ViewModel() {
    private val clock = repo.clock
    private val month = YearMonth.from(clock.today())

    val hide: StateFlow<HideState> = repo.observeHide().stateIn(viewModelScope, SharingStarted.Eagerly, HideState(false, true, true, false))

    val state: StateFlow<HomeState?> = combine(
        repo.observeMonth(month), repo.observePlans(), repo.observeRecurring(), repo.db.sms().observePendingCount(),
        combine(repo.observeAccounts(), repo.observeCategories(), repo.db.wealth().observeValues()) { a, c, _ -> a to c },
    ) { monthTxns, plans, _, pending, (accounts, cats) -> Triple(monthTxns, plans, pending) to (accounts to cats) }
        .mapLatest { (t, ac) ->
            val (monthTxns, plans, pending) = t
            val (accounts, cats) = ac
            val today = clock.today()
            val parts = repo.netWorthParts()
            val known = parts.filter { it.amount != null }
            val nw = if (known.isEmpty()) null else NetWorth.total(parts)
            val acc = known.count { it.kind == PartKind.ACCOUNT }
            val inv = known.count { it.kind == PartKind.HOLDING }
            val hasCash = known.any { it.kind == PartKind.CASH && it.amount!!.paise != 0L }
            val note = listOfNotNull(
                acc.takeIf { it > 0 }?.let { "$it ${if (it == 1) "account" else "accounts"}" },
                "cash".takeIf { hasCash },
                inv.takeIf { it > 0 }?.let { "$it ${if (it == 1) "investment" else "investments"}" },
            ).let { l -> if (l.size <= 1) l.joinToString() else l.dropLast(1).joinToString(", ") + " and " + l.last() }
            val cap = PlanMath.planFor(month, plans)?.cap
            val budget = BudgetView.of(cap, monthTxns.map { it.txn }, month, today)
            val catMap = cats.associateBy { it.id }
            val accMap = accounts.associateBy { it.id }
            fun line(u: UpcomingRepeat, fallbackIcon: String, fallback: Color): RepeatLine {
                val cat = u.categoryId?.let { catMap[it] }
                val date = u.next?.let { (if (u.kind == RecurringKind.BILL && cat?.budgetMode != app.trackit.core.model.BudgetMode.FIXED) "Around " else "Next ") + Fmt.short(it) } ?: "Ended"
                val sub = listOfNotNull(date, u.accountId?.let { accMap[it] }?.let(Lookups::accountName)).joinToString(" · ")
                return RepeatLine(u.id, u.name, cat?.icon?.ifBlank { null } ?: fallbackIcon, cat?.let { colorOf(it.color) } ?: fallback, sub, u.amount)
            }
            val ups = repo.upcomingRepeats().filter { it.next != null }
            fun monthly(l: List<UpcomingRepeat>) = Money(l.sumOf { Math.round(it.amount.paise * it.perMonth) })
            val subs = ups.filter { it.kind == RecurringKind.SUBSCRIPTION }
            val invs = ups.filter { it.kind == RecurringKind.INVESTMENT }
            val bills = ups.filter { it.kind == RecurringKind.BILL }
            val groups = listOf(
                RepeatGroup("Subscriptions", monthly(subs), subs.map { line(it, "repeat", Color(0xFF7FA7F5)) }),
                RepeatGroup("Monthly investments", monthly(invs), invs.map { line(it, "trend", Ink.wealth) }),
                RepeatGroup("Other repeating spends", monthly(bills), bills.map { line(it, "receipt", Ink.spend) }),
            ).filter { it.lines.isNotEmpty() }
            val hour = clock.now().hour
            HomeState(
                today = today,
                greeting = when (hour) { in 5..11 -> "Good morning"; in 12..16 -> "Good afternoon"; else -> "Good evening" },
                netWorth = nw, growth = repo.growth(183), netWorthNote = note,
                budget = budget, pendingSms = pending, groups = groups,
            )
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
}

@Composable
fun HomeRoute(vm: HomeVm, go: (String) -> Unit, tab: (Tab) -> Unit) {
    val s by vm.state.collectAsStateWithLifecycle()
    val h by vm.hide.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var sheet by remember { mutableStateOf(false) }
    s?.let { HomeScreen(it, h, go, tab, onEye = { scope.launch { vm.repo.toggleEye() } }, onHideSettings = { sheet = true }) }
    if (sheet) HideSheet(h, { w, sp, t -> scope.launch { vm.repo.setHide(w, sp, t) } }) { sheet = false }
}

@Composable
fun HomeScreen(s: HomeState, h: HideState, go: (String) -> Unit, tab: (Tab) -> Unit, onEye: () -> Unit = {}, onHideSettings: () -> Unit = {}) {
    ScreenFrame(bottom = { BottomBar(Tab.HOME, tab) }) {
        Row(Modifier.fillMaxWidth().padding(top = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(Fmt.weekday(s.today).replace(",", ", ").replace(",  ", ", "), style = T.label, color = Ink.textSecondary)
                Text(s.greeting, style = T.title, color = Ink.text)
            }
            EyeButton(h.on, onEye, onHideSettings)
            Spacer(Modifier.width(10.dp))
            HeaderButton("plus", "Add a transaction") { go(Routes.add()) }
        }
        NetWorthCard(s, h.hideWealth) { go(Routes.NET_WORTH) }
        BudgetCard(s.budget, h.hideSpends, Fmt.monthName(YearMonth.from(s.today)), onDetails = { go(Routes.PLAN) })
        if (s.pendingSms > 0) {
            Row(
                Modifier.fillMaxWidth().heightIn(min = 56.dp).clip(RoundedCornerShape(22.dp)).background(Ink.wealthTint)
                    .clickable(role = Role.Button) { go(Routes.REVIEW) }.padding(horizontal = 18.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(AppIcons.get("msg"), null, tint = Ink.wealth, modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(14.dp))
                Text("${s.pendingSms} new from SMS to check", style = T.bodyM.copy(fontSize = T.bar.fontSize), color = Ink.text, modifier = Modifier.weight(1f))
                Icon(AppIcons.get("chev"), null, tint = Ink.wealth, modifier = Modifier.size(18.dp))
            }
        }
        for (g in s.groups) RepeatCard(g, h.hideSpends) { go(Routes.RECURRING) }
        if (s.groups.isEmpty()) InkCard(onClick = { go(Routes.RECURRING) }) {
            Text("Repeating spends", style = T.label, color = Ink.textSecondary)
            Text("Add rent, subscriptions and SIPs once, and they show here with their next date.", style = T.body, color = Ink.text)
        }
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun NetWorthCard(s: HomeState, hidden: Boolean, onClick: () -> Unit) {
    InkCard(onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Net worth", style = T.label.copy(fontSize = T.body.fontSize), color = Ink.textSecondary, modifier = Modifier.weight(1f))
            Icon(AppIcons.get("chev"), null, tint = Ink.textMuted, modifier = Modifier.size(18.dp))
        }
        if (s.netWorth == null) {
            Text("Add a balance or what you own to see it here.", style = T.body, color = Ink.text)
            return@InkCard
        }
        val g = s.growth
        Row(verticalAlignment = Alignment.Bottom) {
            if (hidden) {
                Text(g.percentText() ?: "Hidden", style = T.hero, color = if (g.enough) Ink.wealth else Ink.text)
                Spacer(Modifier.width(8.dp))
                Text(if (g.enough) "in ${g.windowText()}" else "growth shows after a few weeks", style = T.label.copy(fontSize = T.body.fontSize), color = Ink.textSecondary, modifier = Modifier.padding(bottom = 6.dp))
            } else {
                Amount(s.netWorth, T.hero)
                Spacer(Modifier.width(8.dp))
                val ch = g.change
                Text(
                    if (g.enough && ch != null) (if (ch.isNegative) "−" else "+") + Rupees.format(Money(kotlin.math.abs(ch.paise))) + " in ${g.windowText()}" else "Growth shows after a few weeks",
                    style = T.label.copy(fontSize = T.body.fontSize), color = if (g.enough && ch?.isNegative == true) Ink.warning else if (g.enough) Ink.wealth else Ink.textMuted,
                    modifier = Modifier.padding(bottom = 6.dp),
                )
            }
        }
        if (s.netWorthNote.isNotBlank()) Text(s.netWorthNote, style = T.label.copy(fontSize = T.body.fontSize), color = Ink.textSecondary)
    }
}

/** The month's budget: ring, left, per day, days left (R2-28). Hidden spends show percent (R2-25). */
@Composable
fun BudgetCard(b: BudgetView, hidden: Boolean, monthName: String, onDetails: () -> Unit) {
    InkCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("$monthName budget", style = T.label.copy(fontSize = T.body.fontSize), color = Ink.textSecondary, modifier = Modifier.weight(1f))
            Text(if (b.cap == null) "Set budget" else "Details", style = T.labelM.copy(fontSize = T.body.fontSize), color = Ink.wealth,
                modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(role = Role.Button, onClick = onDetails).padding(6.dp))
        }
        if (b.cap == null) {
            Text("Spent ${moneyText(b.spent, hidden)} so far. Set a monthly budget to see what is left each day.", style = T.body, color = Ink.text)
            return@InkCard
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            BudgetRing(
                b.fraction,
                if (hidden) "${b.percentSpent}%" else Rupees.format(b.spent),
                if (hidden) "spent" else "of ${Rupees.format(b.cap)}",
                size = 156.dp, topStyle = if (hidden) T.amountL else T.amountM,
            )
            Spacer(Modifier.width(24.dp))
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                val left = b.left!!
                Stat("Left", if (hidden) "${b.percentLeft}%" else Rupees.format(left), if (left.isNegative) Ink.warning else Ink.wealth)
                Stat("Per day", if (hidden) b.percentPerDay else Rupees.format(b.perDay ?: Money.ZERO), Ink.text)
                Stat("Days left", b.daysLeft.toString(), Ink.text)
            }
        }
    }
}

@Composable
fun Stat(label: String, value: String, color: Color) {
    Column {
        Text(label, style = T.label, color = Ink.textSecondary)
        Text(value, style = T.amountM, color = color)
    }
}

@Composable
private fun RepeatCard(g: RepeatGroup, hidden: Boolean, onClick: () -> Unit) {
    InkCard(onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(g.title, style = T.label.copy(fontSize = T.body.fontSize), color = Ink.textSecondary, modifier = Modifier.weight(1f))
            Text(moneyText(g.monthly, hidden) + " / month", style = T.amount, color = Ink.textSecondary)
        }
        for (l in g.lines.take(5)) Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            CategoryIcon(l.icon, l.color, 44.dp)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(l.name, style = T.bodyM.copy(fontSize = T.bar.fontSize), color = Ink.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(l.sub, style = T.label, color = Ink.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Text(moneyText(l.amount, hidden), style = T.amount, color = Ink.text)
        }
        if (g.lines.size > 5) Text("${g.lines.size - 5} more", style = T.label, color = Ink.textMuted)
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
