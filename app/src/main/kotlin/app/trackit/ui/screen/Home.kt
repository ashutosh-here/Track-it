package app.trackit.ui.screen

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.sp
import app.trackit.data.observeToCheck
import app.trackit.data.observeAlreadyImported
import app.trackit.ui.component.*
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
import app.trackit.data.planPaise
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
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.YearMonth

/** One line of a Home list: a repeating item with its next date and the account it is paid from (R2-28). */
data class RepeatLine(val id: Long, val name: String, val icon: String, val color: Color, val sub: String, val amount: Money, val next: LocalDate? = null)

data class HomeState(
    val today: LocalDate,
    val greeting: String,
    val netWorth: Money?,
    val growth: SnapshotGrowth,
    val budget: BudgetView,
    /** Messages and due items to check, counted as Review counts them (R3-9). */
    val toCheck: Int,
    /** Messages that were already in the Axio import (R3-7). */
    val alreadyImported: Int,
    val repeats: List<RepeatLine>,
    val recent: List<TxnRowData>,
    /** Round 4 (R4-9): where this month's money went, biggest first, at most four parts. */
    val spendMix: List<Slice> = emptyList(),
    /** What net worth is made of: banks and cash, then each kind of investment. */
    val worthMix: List<Slice> = emptyList(),
    val cardDues: Money? = null,
    /** False until an investment is added: net worth is then banks and cash only and says so. */
    val hasHoldings: Boolean = false,
    /** Net worth at each of the last 12 month ends that are known, oldest first, for the small line. */
    val spark: List<Long> = emptyList(),
    /** Fixed budget categories (Rent) with no repeating item yet, offered as "Set date" (R4-9). */
    val fixedNoDate: List<RepeatLine> = emptyList(),
)

/** One part of a bar: a name, its colour and its amount. */
data class Slice(val name: String, val color: Color, val paise: Long)

/** The numbers the Home and Plan screens share: free to spend this month (PL-2, PL-3). */
object MonthMath {
    fun spendItems(txns: List<app.trackit.data.TxnEntity>, clock: app.trackit.data.Clock): List<SpendItem> = txns.map {
        SpendItem(
            // R13-4g: what a used goal paid for is kept out of the plan.
            date = clock.dateTime(it.atMillis).toLocalDate(), amount = Money(if (it.type == TxnType.EXPENSE) it.planPaise else it.amountPaise),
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
        combine(repo.observeMonth(month), repo.observePlans(), repo.observeRecurring(), repo.db.snapshots().observeAll()) { m, p, r, _ -> Triple(m, p, r) },
        combine(repo.observeToCheck(), repo.observeAlreadyImported()) { a, b -> a to b },
        combine(repo.observeAccounts(), repo.observeCategories(), repo.observeTags(), repo.db.wealth().observeValues()) { a, c, t, _ -> Triple(a, c, t) },
        repo.observeRecent(3),
    ) { mp, counts, act, recent -> HomeQuad(mp, counts, act, recent) }
        .mapLatest { (mp, counts, act, recent) ->
            val (monthTxns, plans, rules) = mp
            val (accounts, cats, tags) = act
            val today = clock.today()
            val parts = repo.netWorthParts()
            val nw = if (parts.none { it.amount != null }) null else NetWorth.total(parts)
            val cap = PlanMath.planFor(month, plans)?.cap
            val budget = BudgetView.of(cap, monthTxns.map { it.txn }, month, today)
            val catMap = cats.associateBy { it.id }
            val accMap = accounts.associateBy { it.id }
            fun line(u: UpcomingRepeat): RepeatLine {
                val cat = u.categoryId?.let { catMap[it] }
                val (icon, color) = when (u.kind) {
                    RecurringKind.SUBSCRIPTION -> "repeat" to Color(0xFF7FA7F5)
                    RecurringKind.INVESTMENT -> "trend" to Ink.wealth
                    RecurringKind.INCOME -> "brief" to Ink.wealth
                    RecurringKind.TRANSFER -> "swap" to Ink.textSecondary
                    RecurringKind.BILL -> "receipt" to Ink.spend
                }
                val sub = listOfNotNull(u.next?.let { Fmt.short(it) }, u.accountId?.let { accMap[it] }?.let(Lookups::accountName)).joinToString(" · ")
                return RepeatLine(u.id, u.name, cat?.icon?.ifBlank { null } ?: icon, cat?.let { colorOf(it.color) } ?: color, sub, u.amount, u.next)
            }
            val ups = repo.upcomingRepeats().filter { it.next != null }.sortedBy { it.next }
            val look = Lookups.of(cats, tags, accounts)
            val hour = clock.now().hour
            // Where this month's spending went: spends that count in the budget, less refunds, by category.
            val byCat = HashMap<Long?, Long>()
            for (t in monthTxns.map { it.txn }) when {
                t.type == TxnType.EXPENSE && t.countsInCap -> byCat.merge(t.categoryId, t.planPaise) { a, b -> a + b }
                t.type == TxnType.REFUND -> byCat.merge(t.categoryId, -t.amountPaise) { a, b -> a + b }
            }
            val ranked = byCat.filter { it.value > 0 }.entries.sortedByDescending { it.value }
            val mix = ranked.take(3).map { (id, v) -> val cat = id?.let { catMap[it] }; Slice(cat?.name ?: "Other", cat?.let { colorOf(it.color) } ?: OTHER, v) }.let { top ->
                val rest = ranked.drop(3).sumOf { it.value }
                if (rest > 0) top + Slice("Other", OTHER, rest) else top
            }
            // What net worth is made of.
            val banks = parts.filter { it.kind == PartKind.ACCOUNT || it.kind == PartKind.CASH }.sumOf { it.amount?.paise ?: 0L }
            val held = parts.filter { it.kind == PartKind.HOLDING && it.amount != null }.groupBy { it.group }.mapValues { e -> e.value.sumOf { it.amount!!.paise } }
                .entries.filter { it.value > 0 }.sortedByDescending { it.value }
            val worthMix = buildList {
                if (banks > 0) add(Slice("Banks and cash", BANKS, banks))
                held.take(3).forEachIndexed { i, (g, v) -> add(Slice(g, HELD[i], v)) }
                val rest = held.drop(3).sumOf { it.value }
                if (rest > 0) add(Slice("Other", OTHER, rest))
            }
            val dues = parts.filter { it.kind == PartKind.CARD_DUE }.sumOf { it.amount?.paise ?: 0L }.takeIf { it > 0 }?.let(::Money)
            // R7-21: the spark uses the same opening values as Wealth, so a holding entered today doesn't make it jump.
            val spark = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                val raw = repo.db.snapshots().all().map { java.time.LocalDate.parse(it.date) to Money(it.paise) }
                val firstDay = repo.db.settings().get(app.trackit.data.Settings.FIRST_DAY)?.let { runCatching { java.time.LocalDate.parse(it) }.getOrNull() }
                val pts = WealthScreenMath.points(repo.db.wealth().values())
                app.trackit.core.wealth.WealthMath.withOpenings(raw, maxOf(firstDay ?: repo.clock.today(), repo.clock.today()), pts)
            }.groupBy { it.first.toString().take(7) }.toSortedMap().values.map { it.maxBy { s -> s.first }.second.paise }.takeLast(12)
            val dated = rules.mapNotNull { it.rule.categoryId }.toSet()
            val fixed = cats.filter { !it.archived && it.kind == app.trackit.core.model.CategoryKind.SPEND && it.budgetMode == app.trackit.core.model.BudgetMode.FIXED && it.id !in dated }
                .map { RepeatLine(it.id, it.name, it.icon.ifBlank { "home" }, colorOf(it.color), "Fixed each month", Money(it.budgetPaise ?: 0L)) }
            HomeState(
                today = today,
                greeting = when (hour) { in 5..11 -> "Good morning"; in 12..16 -> "Good afternoon"; else -> "Good evening" },
                netWorth = nw, growth = repo.growth(183),
                budget = budget, toCheck = counts.first, alreadyImported = counts.second,
                repeats = ups.take(3).map(::line),
                recent = recent.map { look.row(it, clock, showTime = true) },
                spendMix = mix, worthMix = worthMix, cardDues = dues, hasHoldings = parts.any { it.kind == PartKind.HOLDING && it.amount != null },
                spark = spark, fixedNoDate = fixed,
            )
        }.flowOn(kotlinx.coroutines.Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
}

private data class HomeQuad<A, B, C, D>(val a: A, val b: B, val c: C, val d: D)

@Composable
fun HomeRoute(vm: HomeVm, go: (String) -> Unit, tab: (Tab) -> Unit) {
    val s by vm.state.collectAsStateWithLifecycle()
    val h by vm.hide.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var sheet by remember { mutableStateOf(false) }
    s?.let { HomeScreen(it, h, go, tab, onEye = { scope.launch { vm.repo.toggleEye() } }, onHideSettings = { sheet = true }) }
    if (sheet) HideSheet(h, { w, sp, t -> scope.launch { vm.repo.setHide(w, sp, t) } }) { sheet = false }
}

/** Home, round 4 (R4-9): two cards, Spends and Net worth, each opening its tab; then what needs checking, what is coming up and recent. */
@Composable
fun HomeScreen(s: HomeState, h: HideState, go: (String) -> Unit, tab: (Tab) -> Unit, onEye: () -> Unit = {}, onHideSettings: () -> Unit = {}) {
    MainFrame(Tab.HOME, tab, onAdd = { go(Routes.add()) }, top = {
        Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp, top = 8.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(Fmt.weekday(s.today).replace(",", ", ").replace(",  ", ", "), style = T.small, color = Ink.textMuted, maxLines = 1)
                FitText(s.greeting, T.titleS.copy(fontFamily = T.bar.fontFamily, fontSize = 24.sp, lineHeight = 29.sp), tag = "greeting")
            }
            EyeButton(h.on, onEye, onHideSettings)
            IconBtn("search", "Search", { go(Routes.search()) })
            GearBtn { go(Routes.SETTINGS) }
        }
    }) {
        SpendsCard4(s.budget, s.spendMix, h.hideSpends, Fmt.monthName(YearMonth.from(s.today)), onOpen = { tab(Tab.SPENDS) }, onSet = { go(Routes.PLAN) })
        WorthCard4(s, h.hideWealth, onOpen = { tab(Tab.WEALTH) }, onAdd = { go(Routes.ASSET_TYPES) })
        if (s.toCheck > 0) {
            Row(
                Modifier.fillMaxWidth().heightIn(min = 56.dp).clip(CardShape).background(Ink.wealthTint)
                    .clickable(role = Role.Button) { go(Routes.REVIEW) }.padding(horizontal = 16.dp, vertical = 12.dp).testTag("sms_banner"),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(AppIcons.get("msg"), null, tint = Ink.wealth, modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text("${s.toCheck} to check", style = T.bodyM, color = Ink.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (s.alreadyImported > 0) Text(if (s.alreadyImported == 1) "1 message was already in your Axio import" else "${s.alreadyImported} messages were already in your Axio import", style = T.small, color = Ink.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Chev()
            }
        }
        Caption("Coming up", "All") { go(Routes.RECURRING) }
        RowsCard {
            if (s.repeats.isEmpty() && s.fixedNoDate.isNotEmpty()) RowsOf(s.fixedNoDate.take(2)) { l ->
                // A Fixed budget (Rent) with no date yet: give it a date instead of a blank "add" row (R4-9).
                Row3(l.name, if (l.amount.paise > 0) "${moneyText(l.amount, h.hideSpends)} each month · no date yet" else "No date yet", lead = { Tile(l.icon, l.color) }, onClick = { go(Routes.recurringEdit(fromCat = l.id)) }) {
                    SmallButton("Set date", { go(Routes.recurringEdit(fromCat = l.id)) })
                }
            }
            else if (s.repeats.isEmpty()) Row3("Add rent, bills and SIPs", "They show here with their next date", lead = { Tile("repeat", Ink.wealth) }, onClick = { go(Routes.RECURRING) }) { Chev() }
            RowsOf(s.repeats) { l ->
                Row3(l.name, l.sub, lead = { Tile(l.icon, l.color) }, onClick = { go(Routes.recurringEdit(l.id)) }) {
                    Text(moneyText(l.amount, h.hideSpends), style = T.amount, color = Ink.text, maxLines = 1)
                }
            }
        }
        Caption("Recent", "All") { go(Routes.SPENDS) }
        RowsCard {
            if (s.recent.isEmpty()) EmptyNote("Nothing yet. Tap + to add your first spend.")
            RowsOf(s.recent) { d -> TxnRow3(d) { go(Routes.edit(d.id)) } }
        }
    }
}

/** A transaction in a compact list (R3-31): 36 dp square icon, payee, one sub-line, signed amount. */
@Composable
fun TxnRow3(d: TxnRowData, onClick: () -> Unit) {
    Row3(d.title, d.subtitle, lead = { Tile(d.icon.ifBlank { "dots" }, d.color) }, onClick = onClick) {
        val (sign, color) = when (d.type) {
            TxnType.INCOME, TxnType.REFUND -> "+" to Ink.wealth
            TxnType.TRANSFER, TxnType.CARD_PAYMENT -> "" to Ink.textSecondary
            TxnType.EXPENSE -> "−" to Ink.text
        }
        Text(moneyText(d.amount, LocalHide.current.hideTxns, sign), style = T.amount, color = color, maxLines = 1)
    }
}

/** The month's spend against the budget (R3-18): one tap opens Spends. Hidden spends show percent (R2-25). */
@Composable
fun BudgetCard3(b: BudgetView, hidden: Boolean, monthName: String, onOpen: () -> Unit, onSet: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().clip(CardShape).background(Ink.surface).clickable(role = Role.Button, onClickLabel = "Open spends", onClick = onOpen)
            .padding(horizontal = 16.dp, vertical = 14.dp).testTag("budget_card"),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("Spent in $monthName", style = T.body, color = Ink.textSecondary, modifier = Modifier.weight(1f))
            Chev()
        }
        if (b.cap == null) {
            Spacer(Modifier.height(8.dp))
            FitText(moneyText(b.spent, hidden), T.hero)
            Spacer(Modifier.height(8.dp))
            SmallButton("Set a monthly budget", onSet)
            return@Column
        }
        Spacer(Modifier.height(8.dp))
        BudgetRing(b.fraction, if (hidden) "${b.percentSpent}%" else Rupees.format(b.spent), if (hidden) "spent" else "of ${Rupees.format(b.cap)}", size = 156.dp, topStyle = T.amountL)
        Spacer(Modifier.height(12.dp))
        val left = b.left!!
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Stat3("Left", if (hidden) "${b.percentLeft}%" else Rupees.format(left), if (left.isNegative) Ink.warning else Ink.wealth, Modifier.weight(1f))
            Box(Modifier.width(1.dp).height(36.dp).background(Ink.outline))
            Stat3("Per day", if (hidden) b.percentPerDay else Rupees.format(b.perDay ?: Money.ZERO), Ink.text, Modifier.weight(1f))
            Box(Modifier.width(1.dp).height(36.dp).background(Ink.outline))
            Stat3("Days left", b.daysLeft.toString(), Ink.text, Modifier.weight(1f))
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
