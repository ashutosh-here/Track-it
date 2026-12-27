package app.trackit.ui.screen

import app.trackit.core.wealth.WorthLine
import app.trackit.core.model.AccountKind
import app.trackit.data.overPlacesNow
import app.trackit.data.isCard
import app.trackit.data.cashId
import app.trackit.data.cashBalance
import app.trackit.data.setBalance
import app.trackit.data.saveAccount
import app.trackit.data.lastSmsBalance
import app.trackit.data.observeSnapshots
import app.trackit.ui.component.IconBtn
import app.trackit.ui.component.*
import app.trackit.ui.theme.AppIcons
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.sp

import app.trackit.data.monthlyBase
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import app.trackit.core.insights.PartKind
import app.trackit.core.insights.PartSource
import app.trackit.core.wealth.GrowthView
import app.trackit.data.HideState
import app.trackit.data.observeHide
import app.trackit.data.toggleEye
import app.trackit.data.setHide
import app.trackit.data.netWorthParts
import app.trackit.data.emergencyMoney
import app.trackit.data.growth
import app.trackit.ui.component.EyeButton
import app.trackit.ui.component.HeaderButton
import app.trackit.ui.component.HideSheet
import app.trackit.ui.component.BankBadge
import app.trackit.ui.component.bankColor
import app.trackit.ui.component.moneyText
import app.trackit.ui.component.Fmt
import androidx.compose.ui.platform.testTag
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.mapLatest

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.trackit.core.format.Rupees
import app.trackit.core.model.Money
import app.trackit.core.model.TxnType
import app.trackit.core.period.Period
import app.trackit.core.recurring.Recurrence
import app.trackit.core.wealth.HoldingInfo
import app.trackit.core.wealth.WealthView
import app.trackit.data.AssetGroup
import app.trackit.data.AssetTypeEntity
import app.trackit.data.HoldingEntity
import app.trackit.data.RecurringKind
import app.trackit.data.Repo
import app.trackit.data.setSalary
import app.trackit.data.salaryAccount
import app.trackit.data.salaryItem
import app.trackit.data.bankBalanceNow
import app.trackit.data.cardDueNow
import app.trackit.data.cashBalanceNow
import app.trackit.data.ledger
import app.trackit.data.ledgerView
import app.trackit.data.firstDayMillis
import app.trackit.data.holdingTypeNames
import app.trackit.data.ledgerNowMs
import app.trackit.data.backfillHistory
import app.trackit.data.recordSnapshot
import app.trackit.data.goals
import app.trackit.data.observeGoalSteps
import app.trackit.data.observeGoals
import app.trackit.data.wealthItems
import app.trackit.data.Settings
import app.trackit.ui.component.Amount
import app.trackit.ui.component.BottomBar
import app.trackit.ui.component.CapsLabel
import app.trackit.ui.component.Dot
import app.trackit.ui.component.EmptyNote
import app.trackit.ui.component.InkCard
import app.trackit.ui.component.PeriodChips
import app.trackit.ui.component.PickerDialog
import app.trackit.ui.component.PrimaryButton
import app.trackit.ui.component.RoundIconButton
import app.trackit.ui.component.ScreenFrame
import app.trackit.ui.component.SplitBar
import app.trackit.ui.component.Bar
import app.trackit.ui.component.Tab
import app.trackit.ui.theme.Ink
import app.trackit.ui.theme.T
import app.trackit.ui.theme.TrackitIcons
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Display labels for asset groups, shared by the wealth screens (WL-2, WL-6). */
object Groups {
    fun label(g: AssetGroup) = when (g) {
        AssetGroup.MARKET -> "Market"
        AssetGroup.DEPOSITS -> "Cash and deposits"
        AssetGroup.RETIREMENT -> "Retirement"
        AssetGroup.OTHER -> "Other"
    }

    fun color(label: String): Color = when (label) {
        "Market" -> Ink.wealth
        "Cash and deposits" -> Ink.cashBar
        "Retirement" -> Ink.spend
        else -> Ink.warning
    }

    fun infos(holdings: List<HoldingEntity>, types: List<AssetTypeEntity>): List<HoldingInfo> {
        val t = types.associateBy { it.id }
        return holdings.filter { !it.archived }.map { h ->
            val type = t[h.assetTypeId]
            HoldingInfo(h.id, h.name, type?.name ?: "Other", type?.let { label(it.group) } ?: "Other", h.reachable, Money(h.investedPaise))
        }
    }

    private val monthYear = DateTimeFormatter.ofPattern("MMM yyyy", Locale.ENGLISH)
    private val monthOnly = DateTimeFormatter.ofPattern("MMMM", Locale.ENGLISH)
    /** "April", or "April 2025" when it is not this year. */
    fun monthName(d: LocalDate, today: LocalDate): String =
        if (d.year == today.year) d.format(monthOnly) else d.format(DateTimeFormatter.ofPattern("MMMM yyyy", Locale.ENGLISH))
    fun monthYear(d: LocalDate): String = d.format(monthYear)
}

/** One bank account or the Cash wallet on Wealth (R3-24). */
data class BankRow(
    val id: Long, val name: String, val bank: String, val amount: Money?, val sub: String,
    val emergency: Boolean, val cash: Boolean, val counted: Boolean,
)

/** One investment type on Wealth, with its holdings (R3-14, R3-24). */
data class TypeRow(val type: String, val amount: Money, val share: Int, val count: Int, val holdings: List<HoldingRow>, val pct: String = "$share%")
data class HoldingRow(val id: Long, val name: String, val note: String, val amount: Money, val emergency: Boolean)

data class WealthState(
    val period: Period?,
    val today: LocalDate,
    val from: LocalDate,
    val view: WealthView,
    val hasHoldings: Boolean,
    val netWorth: Money,
    val line: WorthLine,
    val banks: List<BankRow>,
    val types: List<TypeRow>,
    val growthPct: String?,
    val budgetBase: Boolean,
    /** R7-9: how many items still need details after a restore. */
    val restoreNeeds: Int = 0,
    /** R10-10: every goal, for the Goals section. */
    val goals: List<app.trackit.data.GoalView> = emptyList(),
    /** R11-8: every change in the period, newest first, adding up to Grew. */
    val ledger: app.trackit.data.LedgerView? = null,
    /** R13-1f: places that hold less than is set aside in them. */
    val over: List<app.trackit.data.OverPlace> = emptyList(),
    /** R14-1: credit cards and what is owed on each, taken off net worth. */
    val cards: List<BankRow> = emptyList(),
    /** R14-2: the day every account's balance was known, when that is inside the period. */
    val historyFrom: LocalDate? = null,
)

/** Wealth (R3-24, R3-25, R3-31): net worth with its history, bank accounts and cash, investments by type, emergency money. */
@OptIn(ExperimentalCoroutinesApi::class)
class WealthVm(val repo: Repo) : ViewModel() {
    private val clock = repo.clock
    private val period = repo.memory.wealthPeriod
    private val spend = repo.observeRange(clock.today().withDayOfMonth(1).minusMonths(3), clock.today())
    val hide: StateFlow<HideState> = repo.observeHide().stateIn(viewModelScope, SharingStarted.Eagerly, HideState(false, true, true, false))

    val state: StateFlow<WealthState?> = combine(
        period,
        combine(repo.observeHoldings(), repo.observeAssetTypes(), repo.observeHoldingValues()) { h, t, v -> Triple(h, t, v) },
        repo.observeAccounts(),
        combine(repo.observeSettings(), repo.observeRecurring(), spend, repo.observeGoals(), repo.observeGoalSteps()) { s, r, sp, _, _ -> Triple(s, r, sp) },
        repo.observeSnapshots(),
    ) { p, hv, accounts, srs, snaps -> Quad5(p, hv, accounts, srs, snaps) }.mapLatest { (p, hv, accounts, srs, snaps) ->
        val (holdings, types, values) = hv
        val (settings, rec, spendTxns) = srs
        val today = clock.today()
        val firstValue = values.minOfOrNull { it.date }?.let(LocalDate::parse)
        val first = listOfNotNull(firstValue, snaps.minOfOrNull { it.first }).minOrNull() ?: today.minusMonths(1)
        val range = p?.range(today) ?: app.trackit.core.period.DateRange(first.minusDays(1), today)
        val infos = Groups.infos(holdings, types)
        val balances = WealthScreenMath.balances(accounts)
        val byMonth = HashMap<YearMonth, Money>()
        for (t in spendTxns) {
            val m = YearMonth.from(clock.dateTime(t.txn.atMillis))
            val a = Money(t.txn.amountPaise)
            when (t.txn.type) {
                TxnType.EXPENSE -> byMonth[m] = (byMonth[m] ?: Money.ZERO) + a
                TxnType.REFUND -> byMonth[m] = (byMonth[m] ?: Money.ZERO) - a
                else -> Unit
            }
        }
        val average = WealthView.averageMonthlySpend(byMonth, today)
        // R3-21: the target is built on the budget the owner set, not on an average.
        val essential = withContext(Dispatchers.IO) { repo.monthlyBase(settings, today, average) }
        val months = settings[Settings.EMERGENCY_MONTHS]?.toIntOrNull() ?: 6
        val base = WealthView.of(infos, WealthScreenMath.points(values), range, balances, balances, essential, months)
        // R10-3: the target is the sum of the purposes when there are any.
        val target = app.trackit.data.purposeTarget(settings, essential) ?: settings[Settings.EMERGENCY_TARGET]?.toLongOrNull()?.takeIf { it > 0 }?.let(::Money)
        val view = base.copy(emergency = base.emergency.copy(reachable = repo.emergencyMoney() ?: Money.ZERO, targetAmount = target))
        val sips = rec.map { it.rule }.filter { it.kind == RecurringKind.INVESTMENT && it.holdingId != null && !it.paused }.groupBy { it.holdingId!! }
        val typeOf = types.associateBy { it.id }
        val notes = holdings.associate { h ->
            val parts = mutableListOf<String>()
            sips[h.id]?.let { l ->
                val per = l.fold(Money.ZERO) { a, r -> a + Recurrence.amountOn(Money(r.amountPaise), Repo.scheduleOf(r).start, Repo.riseOf(r), today) }
                parts += "${Rupees.format(per)} a month"
            }
            h.maturityDate?.let { runCatching { LocalDate.parse(it) }.getOrNull() }?.let { parts += (if (it.isBefore(today)) "matured " else "matures ") + Groups.monthYear(it) }
            if (h.reachable) parts += "emergency"
            h.id to parts.joinToString(" · ").ifBlank { typeOf[h.assetTypeId]?.name ?: "Other" }
        }
        val parts = repo.netWorthParts()
        val amountOf = parts.filter { it.ref != null && (it.kind == PartKind.ACCOUNT || it.kind == PartKind.CASH) }.associate { it.ref!! to it }
        val cashId = withContext(Dispatchers.IO) { repo.cashId() }
        val banks = accounts.filter { !it.archived && !it.kind.isCard() && it.kind != AccountKind.WALLET }.map { a ->
            val part = amountOf[a.id]
            val amount = part?.amount ?: if (a.id == cashId) null else a.balancePaise?.let(::Money)
            val src = when {
                amount == null -> "No balance yet · tap to set"
                a.id == cashId -> "by hand"
                a.balanceSource == "HAND" -> "by hand"
                else -> "from SMS" + (a.balanceAt?.let { ", " + Fmt.short(clock.dateTime(it).toLocalDate()) } ?: "")
            }
            BankRow(a.id, Lookups.accountName(a), if (a.id == cashId) "Cash" else a.bank, amount, src + if (!a.includeInNetWorth) " · not counted" else "", a.emergency, a.id == cashId, a.includeInNetWorth)
        }.sortedWith(compareBy<BankRow> { it.cash }.thenByDescending { it.amount?.paise ?: -1L })
        // R14-1: each card with what is owed on it now: typed by hand, or worked out from its spends, refunds and bills.
        val dueOf = parts.filter { it.ref != null && it.kind == PartKind.CARD_DUE }.associateBy { it.ref!! }
        val cards = accounts.filter { !it.archived && it.kind == AccountKind.CREDIT_CARD }.map { a ->
            val part = dueOf[a.id]
            val src = when {
                !a.includeInNetWorth -> "not counted in net worth"
                part?.source == PartSource.HAND -> "typed by you" + (part.asOf?.let { ", " + Fmt.short(it) } ?: "")
                part?.amount == null -> "tap to set what you owe"
                else -> "from your spends and bills"
            }
            BankRow(a.id, Lookups.accountName(a), a.bank, part?.amount, src, false, false, a.includeInNetWorth)
        }.sortedByDescending { it.amount?.paise ?: -1L }
        // R10-14: one base for every share, here and on the detail screen: all wealth (bank, cash and investments).
        val wItems = repo.wealthItems()
        TypeColourMap.set(wItems.map { it.type } + repo.holdingTypeNames())
        val totalHold = Money(wItems.sumOf { it.value.paise })
        val typeRows = view.lines.groupBy { it.info.type }.map { (t, l) ->
            val amt = l.fold(Money.ZERO) { a, x -> a + x.end }
            TypeRow(
                t, amt, if (totalHold.paise > 0) Math.round(amt.paise * 100.0 / totalHold.paise).toInt() else 0, l.size,
                l.sortedByDescending { it.end.paise }.map { HoldingRow(it.info.id, it.info.name, notes[it.info.id] ?: t, it.end, it.info.reachable) },
                app.trackit.core.format.Share.text(amt.paise, totalHold.paise),
            )
        }.sortedByDescending { it.amount.paise }
        // R11-3, R11-10, R11-11: the total, the chart and Grew, Put in and Market all come from the one ledger.
        val ledger = repo.ledger()
        val nowMs = repo.ledgerNowMs()
        val netWorth = Money(ledger.netWorth(nowMs))
        val asked = (p?.range(today)?.from ?: withContext(Dispatchers.IO) { clock.dateTime(repo.firstDayMillis()).toLocalDate() }).minusDays(1)
        // R14-2: net worth can't be told before every account's balance was known, so the period starts there.
        val knownMs = ledger.knownFrom()?.takeIf { it < nowMs }
        val knownDay = knownMs?.let { clock.dateTime(it).toLocalDate() }
        // R14-2: the period stays as asked, so recorded investment history keeps counting; before an account's first
        // known balance it stays at that balance, and the app says from when bank balances are known.
        val startDay = asked
        val historyFrom = if (knownDay != null && knownDay.isAfter(asked.plusDays(1))) knownDay else null
        val dayEnd = { d: LocalDate -> clock.millis(d.plusDays(1).atStartOfDay()) - 1 }
        val startMs = dayEnd(startDay)
        val line = app.trackit.core.ledger.LedgerChart.line(
            ledger, startDay, startMs, app.trackit.core.ledger.LedgerChart.days(startDay, today).map { it to dayEnd(it) }, today, nowMs,
        )
        val ledgerView = repo.ledgerView(startMs, ledger)
        val pct = line.worth.firstOrNull()?.second?.takeIf { it.paise > 0 }?.let { s0 ->
            val x = (netWorth.paise - s0.paise) * 100.0 / s0.paise
            (if (x < 0) "−" else "+") + String.format(Locale.ENGLISH, "%.1f%%", kotlin.math.abs(x))
        }
        val budgetBase = settings[Settings.ESSENTIAL_MONTHLY] != null || essential != average
        WealthState(p, today, line.from ?: range.from, view, infos.isNotEmpty(), netWorth, line, banks, typeRows, pct, budgetBase,
            app.trackit.data.parseRestoreNeeds(settings[Settings.RESTORE_NEEDS]).count { it.kind != "info" }, repo.goals(), ledgerView,
            withContext(Dispatchers.IO) { repo.overPlacesNow() }, cards, historyFrom)
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun period(p: Period?) { period.value = p }
}

private data class Quad5<A, B, C, D, E>(val a: A, val b: B, val c: C, val d: D, val e: E)

@Composable
fun WealthRoute(vm: WealthVm, go: (String) -> Unit, tab: (Tab) -> Unit) {
    val s by vm.state.collectAsStateWithLifecycle()
    val h by vm.hide.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var sheet by remember { mutableStateOf(false) }
    var periods by remember { mutableStateOf(false) }
    var bank by remember { mutableStateOf<Long?>(null) }
    s?.let { WealthScreen(it, h, go, tab, onEye = { scope.launch { vm.repo.toggleEye() } }, onHideSettings = { sheet = true }, onPeriod = { periods = true }, onBank = { id -> bank = id }) }
    if (sheet) HideSheet(h, { w, sp, t -> scope.launch { vm.repo.setHide(w, sp, t) } }) { sheet = false }
    if (periods && s != null) PeriodSheet(
        "Show wealth for", s!!.period ?: Period.AllTime, s!!.today,
        onApply = { p -> vm.period(if (p == Period.AllTime) null else p); periods = false },
        onDismiss = { periods = false },
    )
    bank?.let { id -> BankSheet(vm.repo, id, go, onDone = { bank = null }) }
}

@Composable
fun WealthScreen(
    s: WealthState, h: HideState, go: (String) -> Unit, tab: (Tab) -> Unit,
    onEye: () -> Unit = {}, onHideSettings: () -> Unit = {}, onPeriod: () -> Unit = {}, onBank: (Long) -> Unit = {},
) {
    var open by remember { mutableStateOf<String?>(null) }
    val v = s.view
    val hidden = h.hideWealth
    fun m(x: Money) = moneyText(x, hidden)
    fun signed(x: Money) = if (hidden) "••••" else (if (x.isNegative) "−" + Rupees.format(-x) else "+" + Rupees.format(x))
    val periodText = s.period?.label() ?: "All time"
    MainFrame(Tab.WEALTH, tab, onAdd = { go(Routes.add()) }, top = {
        Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp, top = 8.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(periodText, style = T.small, color = Ink.textMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                FitText("Wealth", T.titleS.copy(fontFamily = T.bar.fontFamily, fontSize = 24.sp, lineHeight = 29.sp), tag = "title")
            }
            IconBtn("cal", "Pick period", onPeriod, Modifier.testTag("period_button"))
            EyeButton(h.on, onEye, onHideSettings)
            IconBtn("plus", "Add to wealth", { go(Routes.ASSET_TYPES) }, Modifier.testTag("add_wealth"))
            GearBtn { go(Routes.SETTINGS) }
        }
    }) {
        if (!s.hasHoldings && s.banks.all { it.amount == null } && s.line.worth.isEmpty()) {
            EmptyNote("Add your funds, deposits, PF, gold or anything else you own to see your net worth grow.")
            PrimaryButton("Add what you own", { go(Routes.ASSET_TYPES) })
            return@MainFrame
        }
        val l = s.line
        // R4-3: without investments the figure is banks and cash only, so it says so and shows no Put in or Market.
        val partial = !s.hasHoldings
        val known = l.worth.size >= 2
        RowsCard {
            Column(Modifier.fillMaxWidth().padding(vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "Net worth · " + periodText.lowercase() + if (partial) " · not complete" else "",
                        style = T.label, color = Ink.textSecondary, modifier = Modifier.weight(1f).testTag("net_worth_label"), maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                    IconBtn("arrowr", "See every type of your wealth", { go(Routes.WEALTH_DETAIL) }, Modifier.testTag("net_worth_sources"), bg = Ink.surfaceRaised)
                }
                FitText(if (hidden) (s.growthPct ?: "••••") else Rupees.format(s.netWorth), T.amountXL, Ink.text, Modifier.fillMaxWidth().testTag("net-worth"))
                if (hidden) Text(if (s.growthPct != null) "growth in this period" else "growth shows after a few weeks", style = T.label, color = Ink.textMuted)
                if (partial) {
                    val text = androidx.compose.ui.text.buildAnnotatedString {
                        append("Bank accounts and cash only.")
                        if (known && !hidden) {
                            append(" ")
                            pushStyle(androidx.compose.ui.text.SpanStyle(color = if (l.grew.isNegative) Ink.spend else Ink.wealth)); append(signed(l.grew)); pop()
                            append(" since ${Groups.monthName(l.worth.first().first, s.today)}, from the balances in your bank SMS.")
                        }
                    }
                    Text(text, style = T.body, color = Ink.textSecondary, modifier = Modifier.testTag("partial_line"))
                } else Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), verticalAlignment = Alignment.CenterVertically) {
                    // R3-42: no data shows "–", never ₹0.
                    Stat3("Grew", if (known) signed(l.grew) else "–", if (l.grew.isNegative) Ink.spend else Ink.wealth, Modifier.weight(1f).testTag("wealth_grew"))
                    VLine()
                    Stat3("Put in", if (!known) "–" else if (hidden) "••••" else (if (l.putIn.isNegative) "−" + Rupees.format(-l.putIn) else Rupees.format(l.putIn)), Ink.text, Modifier.weight(1f).testTag("wealth_putin"))
                    VLine()
                    Stat3("Market", if (known) signed(l.market) else "–", if (l.market.isNegative) Ink.spend else Ink.wealth, Modifier.weight(1f))
                }
                if (known) {
                    WorthChart(l, Modifier.fillMaxWidth().height(140.dp).clickable(role = Role.Button) { go(Routes.WEALTH_DETAIL) }.testTag("worth_chart"))
                    if (!partial) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Legend("Worth", false); Legend("Put in", true)
                        Text(
                            "${Groups.monthYear(l.worth.first().first)} to ${Groups.monthYear(s.today)}", style = T.small, color = Ink.textMuted,
                            modifier = Modifier.weight(1f), textAlign = TextAlign.End, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                    }
                } else Text("Your chart starts once 2 months of balances are known.", style = T.label, color = Ink.textMuted)
                s.historyFrom?.let { d ->
                    Text(
                        "Bank balances are known from ${Fmt.date(d, s.today).let { if (d == s.today || d == s.today.minusDays(1)) it.lowercase() else it }}. Before that, each account shows its first known balance, so older spends and income aren't in Grew. They are still in Spends.",
                        style = T.label, color = Ink.textMuted, modifier = Modifier.testTag("history_from"),
                    )
                }
                Text(
                    "See every type, its share and how quickly you can take it out", style = T.labelM, color = Ink.wealth,
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable(role = Role.Button) { go(Routes.WEALTH_DETAIL) }
                        .padding(vertical = 8.dp).testTag("wealth_detail_link"),
                )
            }
        }
        if (partial) AddElsewhereCard { go(Routes.ASSET_TYPES) }
        if (s.banks.isNotEmpty()) {
            Caption("Bank accounts and cash", "tap to edit", onLink = { s.banks.firstOrNull()?.let { onBank(it.id) } })
            RowsCard(Modifier.testTag("bank_rows")) {
                RowsOf(s.banks) { b ->
                    Row3(
                        b.name, null,
                        lead = { if (b.cash) Tile("cash", Ink.cashBar) else BankBadge(b.bank, bankColor(b.bank), 36.dp) },
                        onClick = { onBank(b.id) },
                        subRich = subLine(b.sub, b.emergency),
                    ) {
                        Text(b.amount?.let(::m) ?: "—", style = T.amount, color = if (b.counted) Ink.text else Ink.textMuted, maxLines = 1, modifier = Modifier.testTag("bank_amount_${b.id}"))
                        Spacer(Modifier.width(4.dp)); Chev()
                    }
                }
            }
        }
        if (s.cards.isNotEmpty()) {
            Caption("Credit cards · what you owe", "tap to edit", onLink = { s.cards.firstOrNull()?.let { onBank(it.id) } })
            RowsCard(Modifier.testTag("card_rows")) {
                RowsOf(s.cards) { b ->
                    Row3(
                        b.name, b.sub,
                        lead = { BankBadge(b.bank, bankColor(b.bank), 36.dp) },
                        onClick = { onBank(b.id) },
                    ) {
                        Text(
                            b.amount?.let { if (it.paise > 0) "−" + m(it) else m(it) } ?: "—", style = T.amount,
                            color = if (!b.counted) Ink.textMuted else if ((b.amount?.paise ?: 0L) > 0) Ink.spend else Ink.text,
                            maxLines = 1, modifier = Modifier.testTag("card_amount_${b.id}"),
                        )
                        Spacer(Modifier.width(4.dp)); Chev()
                    }
                }
            }
        }
        if (s.types.isNotEmpty()) {
            Caption("Investments · % of all wealth")
            RowsCard(Modifier.testTag("investment_rows")) {
                RowsOf(s.types) { t ->
                    Row3(
                        t.type, (if (t.count > 1) "${t.count} ${plural(t.type, t.count)} · " else "") + t.pct,
                        lead = { Tile(holdingIcon(t.type), holdingColor(t.type)) },
                        onClick = { if (t.holdings.size == 1) go(Routes.assetEdit(t.holdings[0].id)) else open = if (open == t.type) null else t.type },
                    ) {
                        Text(m(t.amount), style = T.amount, color = Ink.text, maxLines = 1)
                        if (t.holdings.size > 1) { Spacer(Modifier.width(4.dp)); Icon(AppIcons.get(if (open == t.type) "chevd" else "chev"), null, tint = Ink.textMuted, modifier = Modifier.size(18.dp)) }
                    }
                    if (open == t.type) Column(Modifier.padding(start = 48.dp)) {
                        for (x in t.holdings) {
                            Hairline()
                            Row3(x.name, x.note, onClick = { go(Routes.assetEdit(x.id)) }) {
                                Text(m(x.amount), style = T.amountS, color = Ink.text, maxLines = 1)
                                Spacer(Modifier.width(4.dp)); Chev()
                            }
                        }
                    }
                }
            }
        }
        // R7-13: the card opens the detail of what counts as emergency money.
        EmergencyCard(s, hidden, onClick = { go(Routes.EMERGENCY) })
        GoalsSection(s.goals, hidden, go, s.over)
        if (s.restoreNeeds > 0) RowsCard(Modifier.testTag("wealth_restore_needs")) {
            Row3("${s.restoreNeeds} ${if (s.restoreNeeds == 1) "item needs" else "items need"} details", "From your restored backup", onClick = { go(Routes.RESTORE_NEEDS) }) { Chev() }
        }
        s.ledger?.let { lv ->
            LedgerSection(lv, hidden, periodText) { l ->
                when {
                    l.txnId != null -> go(Routes.edit(l.txnId!!))
                    l.holdingId != null -> go(Routes.assetEdit(l.holdingId!!))
                    l.accountId != null -> onBank(l.accountId!!)
                }
            }
        }
    }
}

/** Wealth without investments (R4-3): what to add for the real net worth. */
@Composable
private fun AddElsewhereCard(onAdd: () -> Unit) {
    InkCard(Modifier.testTag("add_elsewhere"), padding = PaddingValues(16.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Icon(AppIcons.get("info"), null, tint = Ink.warning, modifier = Modifier.size(20.dp))
                Text("Add what you hold elsewhere", style = T.bodyM, color = Ink.text)
            }
            Text(
                "Until they are added, this is not your full net worth, and the split between money you put in and market gains is not shown.",
                style = T.body, color = Ink.textSecondary,
            )
            app.trackit.ui.component.ChipFlow {
                for ((label, icon) in listOf("Mutual funds" to "trend", "FD" to "lock", "EPF" to "shield", "PPF" to "wallet", "NPS" to "chart")) {
                    Row(
                        Modifier.clip(RoundedCornerShape(50)).border(1.dp, Ink.outline, RoundedCornerShape(50)).clickable(role = Role.Button, onClick = onAdd)
                            .heightIn(min = 40.dp).padding(horizontal = 14.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(AppIcons.get(icon), null, tint = Ink.textSecondary, modifier = Modifier.size(16.dp))
                        Text(label, style = T.body, color = Ink.text, maxLines = 1)
                    }
                }
            }
            PrimaryButton("Add to wealth", onAdd, Modifier.testTag("add_to_wealth"))
        }
    }
}

private fun plural(type: String, n: Int): String = type.lowercase().let { t ->
    when {
        "mutual" in t -> "funds"
        "deposit" in t -> "deposits"
        "stock" in t -> "stocks"
        "bond" in t -> "bonds"
        else -> "items"
    }
}

/** The sub-line under a bank row, with "emergency" in green (R3-24). */
private fun subLine(sub: String, emergency: Boolean) = androidx.compose.ui.text.buildAnnotatedString {
    append(sub)
    if (emergency) {
        append(" · ")
        pushStyle(androidx.compose.ui.text.SpanStyle(color = Ink.wealth)); append("emergency"); pop()
    }
}

@Composable
private fun VLine() { Box(Modifier.width(1.dp).fillMaxHeight().padding(vertical = 4.dp).background(Ink.outline)) }

/** Net worth over time against the same line without market gains (R3-31), placed by date. */
@Composable
internal fun WorthChart(l: WorthLine, modifier: Modifier) {
    val desc = "Net worth went from ${Rupees.format(l.worth.first().second)} to ${Rupees.format(l.worth.last().second)}"
    androidx.compose.foundation.Canvas(modifier.semantics { contentDescription = desc }) {
        val all = (l.worth + l.base).map { it.second.paise.toDouble() }
        val hi0 = all.max()
        // A small change must not fill the whole height: a 4% dip drawn from top to bottom reads as a crash.
        // So the scale always covers at least a quarter of the largest value, kept above zero when all values are.
        val minSpan = kotlin.math.abs(hi0) * 0.25
        val lo0 = all.min().let { m -> if (hi0 - m >= minSpan) m else (hi0 - minSpan).let { if (m >= 0 && it < 0) 0.0 else it } }
        val pad = ((hi0 - lo0).takeIf { it > 0 } ?: kotlin.math.abs(hi0).coerceAtLeast(1.0)) * 0.08
        val lo = lo0 - pad; val hi = hi0 + pad
        val d0 = l.worth.first().first.toEpochDay().toDouble()
        val span = (l.worth.last().first.toEpochDay() - d0).coerceAtLeast(1.0)
        fun x(d: LocalDate) = ((d.toEpochDay() - d0) / span * size.width).toFloat()
        fun y(v: Money) = (size.height - (v.paise - lo) / (hi - lo) * size.height).toFloat()
        fun path(pts: List<Pair<LocalDate, Money>>) = androidx.compose.ui.graphics.Path().apply {
            pts.forEachIndexed { i, (d, v) -> if (i == 0) moveTo(x(d), y(v)) else lineTo(x(d), y(v)) }
        }
        val line = path(l.worth)
        val fill = androidx.compose.ui.graphics.Path().apply { addPath(line); lineTo(size.width, size.height); lineTo(0f, size.height); close() }
        drawPath(fill, androidx.compose.ui.graphics.Brush.verticalGradient(listOf(Ink.wealth.copy(alpha = 0.22f), Ink.wealth.copy(alpha = 0f))))
        drawPath(line, Ink.wealth, style = androidx.compose.ui.graphics.drawscope.Stroke(2.5.dp.toPx(), cap = androidx.compose.ui.graphics.StrokeCap.Round))
        if (l.base.zip(l.worth).any { (a, b) -> a.second != b.second }) drawPath(
            path(l.base), Ink.textSecondary,
            style = androidx.compose.ui.graphics.drawscope.Stroke(1.5.dp.toPx(), pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(10f, 8f))),
        )
    }
}

@Composable
private fun EmergencyCard(s: WealthState, hidden: Boolean, onClick: () -> Unit) {
    val e = s.view.emergency
    val tint = if (e.covered) Ink.wealth else Ink.warning
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Ink.surface).clickable(role = Role.Button, onClick = onClick)
            .padding(16.dp).testTag("emergency_card"),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Icon(AppIcons.get("shield"), null, tint = tint, modifier = Modifier.size(20.dp))
            Text("Emergency money", style = T.bodyM, color = Ink.text, modifier = Modifier.weight(1f), maxLines = 1)
            e.months?.let {
                val shown = if (it.toDouble() >= e.targetMonths) "${e.targetMonths}" else it.stripTrailingZeros().toPlainString()
                Text("$shown of ${e.targetMonths} months", style = T.labelM, color = tint, maxLines = 1)
            }
        }
        if (e.monthly.isZero) {
            Text("Set a monthly budget to see how long the money you marked for emergencies would last.", style = T.label, color = Ink.textSecondary)
        } else {
            Bar(e.fraction, tint, height = 8.dp)
            val basis = if (e.byAmount) "" else if (s.budgetBase) "your ${Rupees.format(e.monthly)} monthly budget" else "your average ${Rupees.format(e.monthly)} a month"
            Text(
                if (hidden) "${(e.fraction * 100).toInt()}% of a ${e.targetMonths} month target, from money you marked for emergencies."
                else if (e.reachable.isZero) "Nothing marked yet. Tap here to choose what counts. Target ${Rupees.format(e.target)}" + (if (e.byAmount) "." else ": ${e.targetMonths} × $basis.")
                else "${Rupees.format(e.reachable)} counted, against ${Rupees.format(e.target)}" + (if (e.byAmount) ". Tap to see what counts." else ": ${e.targetMonths} × $basis."),
                style = T.label, color = Ink.textSecondary,
            )
        }
    }
}

// ---------------- bank sheet (R3-24, design 16) ----------------

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun BankSheet(repo: Repo, id: Long, go: (String) -> Unit, onDone: () -> Unit) {
    val scope = rememberCoroutineScope()
    val accounts by repo.observeAccounts().collectAsStateWithLifecycle(null)
    val a = accounts?.firstOrNull { it.id == id } ?: return
    val isCash = a.kind == AccountKind.CASH
    var name by remember(id) { mutableStateOf(a.name) }
    var bal by remember(id) { mutableStateOf<String?>(null) }
    var emergency by remember(id) { mutableStateOf(a.emergency) }
    var counted by remember(id) { mutableStateOf(a.includeInNetWorth) }
    var sms by remember(id) { mutableStateOf<Pair<Money, LocalDate>?>(null) }
    var now by remember(id) { mutableStateOf<Money?>(null) }
    var removing by remember(id) { mutableStateOf(false) }
    // R11-6: the salary account, its salary and the day it comes.
    val isCard = a.kind == AccountKind.CREDIT_CARD
    var salaryOn by remember(id) { mutableStateOf(false) }
    var salaryWas by remember(id) { mutableStateOf(false) }
    var salaryAmt by remember(id) { mutableStateOf("") }
    var salaryDay by remember(id) { mutableStateOf(app.trackit.core.recurring.DayRule.LAST_WORKING) }
    var dayPicker by remember(id) { mutableStateOf(false) }
    androidx.compose.runtime.LaunchedEffect(id) {
        // The salary fields are quick to read; they don't wait for the balance, which needs the whole ledger.
        salaryWas = repo.salaryAccount() == id
        salaryOn = salaryWas
        repo.salaryItem()?.let { r ->
            salaryAmt = Money(r.amountPaise).toBigDecimal().stripTrailingZeros().toPlainString()
            salaryDay = r.dayOfMonth
        }
    }
    androidx.compose.runtime.LaunchedEffect(id) {
        sms = repo.lastSmsBalance(id)
        // R11-3a: the balance shown here is the one the list shows: the ledger's figure now.
        now = withContext(Dispatchers.IO) {
            when {
                isCash -> if (a.balanceAt != null) repo.cashBalanceNow() else null
                // R14-1: a card shows what is owed on it now, the figure taken off net worth (the same one as its row).
                isCard -> runCatching { repo.netWorthParts() }.getOrNull()?.firstOrNull { it.kind == PartKind.CARD_DUE && it.ref == a.id }?.amount
                    ?: runCatching { repo.cardDueNow(a.id) }.getOrNull()
                else -> repo.bankBalanceNow(a)
            }
        }
        bal = now?.let { it.toBigDecimal().stripTrailingZeros().toPlainString() } ?: ""
    }
    // Opens fully and scrolls, so Save stays reachable when the salary fields make the sheet tall (R11-6a).
    androidx.compose.material3.ModalBottomSheet(
        onDismissRequest = onDone, containerColor = Ink.surface,
        sheetState = androidx.compose.material3.rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).imePadding()
                .padding(start = 20.dp, end = 20.dp, bottom = 24.dp).testTag("bank_sheet"),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (isCash) Tile("cash", Ink.cashBar, 44.dp) else BankBadge(a.bank, bankColor(a.bank), 44.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    FitText(Lookups.accountName(a.copy(name = name.ifBlank { a.name }, origName = if (name != a.name) a.name else a.origName)), T.titleS, Ink.text, tag = "sheet_title")
                    Text(if (isCash) "Cash in hand" else if (isCard) "Credit card · full name in Settings" else "Bank account · full name in Settings", style = T.small, color = Ink.textMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                IconBtn("x", "Close", onDone)
            }
            if (!isCash) {
                Text("Name shown in the app", style = T.label, color = Ink.textSecondary)
                InkField(name, { name = it }, "Name")
            }
            Text(if (isCash) "Cash in hand now" else if (isCard) "What you owe on this card now" else "Balance", style = T.label, color = Ink.textSecondary)
            InkField(
                bal ?: "", { bal = app.trackit.ui.component.IndianGrouping.clean(it) }, "₹ amount", Modifier.testTag("bank_balance"),
                keyboard = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Decimal),
            )
            if (isCard) Text(
                "Type it from your card's app or statement to correct it. It stands from now, with later spends and bill payments on top.",
                style = T.label, color = Ink.textMuted, modifier = Modifier.testTag("card_due_help"),
            )
            if (!isCard) sms?.let { (m, d) ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Last SMS balance ${Rupees.format(m)} on ${Fmt.short(d)}", style = T.label, color = Ink.textSecondary, modifier = Modifier.weight(1f), maxLines = 2)
                    Text(
                        "Use it", style = T.labelM, color = Ink.wealth,
                        modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(role = Role.Button) { bal = m.toBigDecimal().stripTrailingZeros().toPlainString() }.padding(10.dp),
                    )
                }
            }
            RowsCard {
                if (!isCard) {
                    ToggleRow3("Emergency money", "Counts toward your emergency fund", emergency, { emergency = it }, icon = "shield", tint = Ink.warning)
                    Hairline()
                }
                Box(Modifier.testTag("count_switch")) {
                    ToggleRow3("Count in net worth", if (isCard) "What you owe is taken off your net worth" else null, counted, { counted = it }, icon = "trend", tint = Ink.wealth)
                }
                if (!isCash && !isCard) {
                    Hairline()
                    Box(Modifier.testTag("salary_switch")) {
                        ToggleRow3("Salary account", "Salary comes in here. Spends saved with no account come out of it.", salaryOn, { salaryOn = it }, icon = "brief", tint = Ink.wealth)
                    }
                }
            }
            if (salaryOn && !isCash && !isCard) {
                Text("Salary each month", style = T.label, color = Ink.textSecondary)
                InkField(
                    salaryAmt, { salaryAmt = app.trackit.ui.component.IndianGrouping.clean(it) }, "₹ take-home salary", Modifier.testTag("salary_amount"),
                    keyboard = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Decimal),
                )
                RowsCard {
                    Row3("Comes on", app.trackit.core.recurring.DayRule.label(salaryDay), lead = { Tile("cal", Ink.textSecondary) }, onClick = { dayPicker = true }) { Chev() }
                }
                if (bal.isNullOrBlank()) Text("Set the balance above so spends can come out of this account.", style = T.label, color = Ink.warning)
            }
            val save = {
                scope.launch {
                    repo.saveAccount(a.id, if (isCash) a.name else name, a.kind, a.last4, counted, emergency)
                    val typed = app.trackit.core.model.Money.parse(bal ?: "")
                    var changed = false
                    if ((bal ?: "") != (now?.toBigDecimal()?.stripTrailingZeros()?.toPlainString() ?: "")) {
                        repo.setBalance(a.id, typed)
                        changed = true
                    }
                    if (!isCash && !isCard && (salaryOn || salaryWas)) {
                        if (salaryOn) repo.setSalary(a.id, Money.parse(salaryAmt), salaryDay)
                        else if (salaryWas) repo.setSalary(null, null, null)
                        changed = true
                    }
                    // R10-15: older points take this balance in too, so setting it is not growth.
                    if (changed) runCatching { repo.recordSnapshot(); repo.backfillHistory() }
                    onDone()
                }
                Unit
            }
            if (isCash) PrimaryButton("Save", save)
            else ButtonPair("Remove", { removing = true }, "Save", save)
        }
    }
    if (removing) AccountDeleteSheet(repo, a, onDone = { removing = false; onDone() }, onDismiss = { removing = false })
    if (dayPicker) app.trackit.ui.component.PickerDialog(
        "On which day", app.trackit.core.recurring.DayRule.choices, { app.trackit.core.recurring.DayRule.label(it) },
        { d -> salaryDay = d; dayPicker = false }, { dayPicker = false },
    )
}

// ---------------- asset types (screen 16) ----------------

data class AssetTypesState(val types: List<AssetTypeEntity> = emptyList(), val query: String = "")

class AssetTypesVm(private val repo: Repo) : ViewModel() {
    private val query = MutableStateFlow("")
    val state: StateFlow<AssetTypesState> = combine(repo.observeAssetTypes(), query) { t, q -> AssetTypesState(t, q) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AssetTypesState())

    fun query(q: String) { query.value = q }
    fun addOwn(name: String, group: AssetGroup, done: (Long) -> Unit) = viewModelScope.launch {
        if (name.isBlank()) return@launch
        done(repo.addAssetType(name, group))
    }
}

@Composable
fun AssetTypesRoute(vm: AssetTypesVm, back: () -> Unit, go: (String) -> Unit) {
    val s by vm.state.collectAsStateWithLifecycle()
    var own by remember { mutableStateOf(false) }
    ScreenFrame(top = { Bar3("Add to wealth", back) }) {
        app.trackit.ui.component.SearchField(s.query, vm::query, "Search, e.g. bonds")
        val q = s.query.trim()
        val shown = s.types.filter { q.isEmpty() || it.name.contains(q, ignoreCase = true) }
        for (g in AssetGroup.entries) {
            val list = shown.filter { it.group == g }.sortedWith(compareBy({ !it.builtin }, { it.id }))
            val withOwn = g == AssetGroup.OTHER && q.isEmpty()
            if (list.isEmpty() && !withOwn) continue
            Caption(Groups.label(g))
            RowsCard {
                val cells: List<AssetTypeEntity?> = list + if (withOwn) listOf(null) else emptyList()
                Column(Modifier.padding(vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    cells.chunked(3).forEach { row ->
                        Row(Modifier.fillMaxWidth()) {
                            row.forEach { t ->
                                TypeCell(t?.name ?: "Your own type", if (t == null) "plus" else holdingIcon(t.name), if (t == null) Ink.textSecondary else holdingColor(t.name), t == null, Modifier.weight(1f)) {
                                    if (t == null) own = true else go(Routes.assetEdit(type = t.id))
                                }
                            }
                            repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                }
            }
        }
        if (q.isNotEmpty()) RowsCard {
            Row3("Add “$q” as your own type", null, lead = { Tile("plus", Ink.wealth) }, onClick = { own = true })
        }
    }
    if (own) OwnTypeDialog(s.query.trim(), { n, g -> vm.addOwn(n, g) { id -> own = false; go(Routes.assetEdit(type = id)) } }, { own = false })
}

/** A wealth type: a square icon with its name under it on up to two lines (R3-14). */
@Composable
private fun TypeCell(text: String, icon: String, color: Color, dashed: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Column(
        modifier.clip(RoundedCornerShape(14.dp)).clickable(role = Role.Button, onClick = onClick).padding(vertical = 6.dp, horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(Modifier.testTag("type_icon")) {
        if (dashed) Box(
            Modifier.size(48.dp).testTag(app.trackit.ui.component.Tags.SQUARE)
                .border(BorderStroke(1.dp, Ink.outlineStrong), RoundedCornerShape(14.dp)),
            contentAlignment = Alignment.Center,
        ) { Icon(AppIcons.get(icon), null, tint = color, modifier = Modifier.size(22.dp)) }
        else Tile(icon, color, 48.dp)
        }
        app.trackit.ui.component.GridLabel(text, T.label.copy(textAlign = TextAlign.Center), Ink.text, Modifier.fillMaxWidth(), tag = "type_label")
    }
}

@Composable
private fun OwnTypeDialog(start: String, onSave: (String, AssetGroup) -> Unit, onDismiss: () -> Unit) {
    var name by remember { mutableStateOf(start) }
    var group by remember { mutableStateOf(AssetGroup.OTHER) }
    androidx.compose.ui.window.Dialog(onDismiss) {
        Column(Modifier.clip(RoundedCornerShape(20.dp)).background(Ink.surfaceRaised).padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Your own type", style = T.titleS, color = Ink.text)
            app.trackit.ui.component.InkField(name, { name = it }, "Name, e.g. Art or a friend's business")
            Text("Counts under", style = T.label, color = Ink.textSecondary)
            app.trackit.ui.component.ChipFlow {
                AssetGroup.entries.forEach { g -> app.trackit.ui.component.Chip(Groups.label(g), g == group, { group = g }) }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                app.trackit.ui.component.SecondaryButton("Cancel", onDismiss, Modifier.weight(1f))
                PrimaryButton("Add type", { onSave(name, group) }, Modifier.weight(1f), enabled = name.isNotBlank())
            }
        }
    }
}

