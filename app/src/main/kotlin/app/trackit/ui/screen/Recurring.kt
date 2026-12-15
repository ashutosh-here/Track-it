package app.trackit.ui.screen

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDefaults
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.trackit.core.model.CategoryKind
import app.trackit.core.model.Money
import app.trackit.core.recurring.Recurrence
import app.trackit.core.recurring.Every
import app.trackit.data.AccountEntity
import app.trackit.data.Bus
import app.trackit.data.CategoryEntity
import app.trackit.data.HoldingEntity
import app.trackit.data.RecurringEntity
import app.trackit.data.RecurringKind
import app.trackit.data.Repo
import app.trackit.data.skips
import app.trackit.data.TagEntity
import app.trackit.ui.component.BottomActions
import app.trackit.ui.component.CapsLabel
import app.trackit.ui.component.Chip
import app.trackit.ui.component.ChipFlow
import app.trackit.ui.component.ConfirmDialog
import app.trackit.ui.component.Divider
import app.trackit.ui.component.EmptyNote
import app.trackit.ui.component.FieldRow
import app.trackit.ui.component.Fmt
import app.trackit.ui.component.IndianGrouping
import app.trackit.ui.component.InkCard
import app.trackit.ui.component.InkField
import app.trackit.ui.component.LetterAvatar
import app.trackit.ui.component.LinkButton
import app.trackit.ui.component.PickerDialog
import app.trackit.ui.component.PrimaryButton
import app.trackit.ui.component.RoundIconButton
import app.trackit.ui.component.ScreenFrame
import app.trackit.ui.component.Segmented
import app.trackit.ui.component.SplitBar
import app.trackit.ui.component.TextAction
import app.trackit.ui.component.ToggleRow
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
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.Month
import java.time.YearMonth
import java.time.ZoneOffset
import java.time.format.TextStyle
import java.time.temporal.ChronoUnit
import java.util.Locale

// ---------------- List (RC-5) ----------------

data class RecurringRow(
    val id: Long,
    val name: String,
    val kind: RecurringKind,
    val amount: Money,
    val detail: String,
    val dueSoonDays: Int?,
    val paused: Boolean,
)

data class RecurringState(
    val rows: List<RecurringRow> = emptyList(),
    val bills: Money = Money.ZERO,
    val subs: Money = Money.ZERO,
    val invest: Money = Money.ZERO,
    val income: Money = Money.ZERO,
    val filter: Int = 0,
    val loaded: Boolean = false,
)

object RecurringText {
    fun schedule(r: RecurringEntity): String = describe(r.unit, r.step, r.everyMonths, r.dayOfMonth, LocalDate.parse(r.startDate), r.timeMinutes)

    /** "Every month on the 5th, 10:00 AM", "Every 2 weeks on Monday", "Every day" (R3-13). */
    fun describe(unit: String, step: Int, everyMonths: Int, dayOfMonth: Int, start: LocalDate, timeMinutes: Int?): String {
        // R10-16: "the 30th", "the last working day".
        val day = app.trackit.core.recurring.DayRule.phrase(dayOfMonth).removePrefix("the ")
        val base = when (unit) {
            "DAY" -> if (step == 1) "Every day" else "Every $step days"
            "WEEK" -> (if (step == 1) "Every week" else "Every $step weeks") + " on " + start.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.ENGLISH)
            "YEAR" -> (if (step == 1) "Every year" else "Every $step years") + " on the $day of " + Month.from(start).getDisplayName(TextStyle.FULL, Locale.ENGLISH)
            else -> when (everyMonths) {
                1 -> "Every month on the $day"
                12 -> "Every year on the $day of ${Month.from(start).getDisplayName(TextStyle.FULL, Locale.ENGLISH)}"
                else -> "Every $everyMonths months on the $day"
            }
        }
        return if (timeMinutes == null) base else base + ", " + app.trackit.ui.component.Fmt.time(java.time.LocalDateTime.of(start, java.time.LocalTime.of(timeMinutes / 60, timeMinutes % 60)))
    }

    fun rise(r: RecurringEntity): String? = Repo.riseOf(r)?.let { "rises ${Money(it.percentBp.toLong()).toBigDecimal().stripTrailingZeros().toPlainString()}% in ${it.month.getDisplayName(TextStyle.SHORT, Locale.ENGLISH)}" }

    fun row(r: RecurringEntity, accounts: List<AccountEntity>, today: LocalDate, skips: List<app.trackit.core.recurring.SkipWindow> = emptyList()): RecurringRow {
        val s = Repo.scheduleOf(r)
        // R11-9c: the next date skips any dates he paused.
        val next = if (skips.isEmpty()) Recurrence.nextDue(s, today.minusDays(1))
            else app.trackit.core.recurring.SkipWindows.without(skips, Recurrence.dueDates(s, today, today.plusYears(5))).firstOrNull()
        val amount = Recurrence.amountOn(Money(r.amountPaise), s.start, Repo.riseOf(r), next ?: today)
        val acc = accounts.firstOrNull { it.id == r.accountId }?.let(Lookups::accountName)
        val parts = buildList {
            add(if (r.unit == "MONTH" && r.everyMonths == 1 && r.timeMinutes == null) app.trackit.core.recurring.DayRule.phrase(r.dayOfMonth).removePrefix("the ") else schedule(r).replaceFirstChar { it.lowercase() })
            acc?.let(::add)
            rise(r)?.let(::add)
            skips.firstOrNull { today in it }?.let { w -> add("skipping until " + w.end.format(java.time.format.DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH))) }
            if (r.paused) add("paused") else if (next == null) add("ended")
        }
        val soon = next?.let { ChronoUnit.DAYS.between(today, it).toInt() }?.takeIf { !r.paused && it in 0..7 }
        return RecurringRow(r.id, r.name, r.kind, amount, parts.joinToString(" · "), soon, r.paused)
    }
}

class RecurringVm(private val repo: Repo) : ViewModel() {
    private val filter = MutableStateFlow(0)
    val state: StateFlow<RecurringState> = combine(repo.observeRecurring(), repo.observeAccounts(), filter) { rules, accounts, f ->
        val today = repo.today()
        val month = YearMonth.from(today)
        val rs = rules.map { it.rule }
        fun total(k: RecurringKind): Money {
            var t = Money.ZERO
            for (r in rs) {
                if (r.paused || r.kind != k) continue
                val s = Repo.scheduleOf(r)
                for (d in Recurrence.dueInMonth(s, month)) t += Recurrence.amountOn(Money(r.amountPaise), s.start, Repo.riseOf(r), d)
            }
            return t
        }
        RecurringState(
            rows = rs.map { RecurringText.row(it, accounts, today, repo.skips(app.trackit.core.recurring.SkipWindows.keyFor(it.id))) },
            bills = total(RecurringKind.BILL), subs = total(RecurringKind.SUBSCRIPTION),
            invest = total(RecurringKind.INVESTMENT), income = total(RecurringKind.INCOME),
            filter = f, loaded = true,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), RecurringState())

    fun setFilter(i: Int) { filter.value = i }
}

@Composable
fun RecurringRoute(vm: RecurringVm, back: () -> Unit, go: (String) -> Unit) {
    val s by vm.state.collectAsStateWithLifecycle()
    RecurringScreen(s, vm::setFilter, back, go)
}

private val kindOrder = listOf(RecurringKind.BILL, RecurringKind.SUBSCRIPTION, RecurringKind.INVESTMENT, RecurringKind.INCOME, RecurringKind.TRANSFER)

fun RecurringKind.title() = when (this) {
    RecurringKind.BILL -> "Bills"; RecurringKind.SUBSCRIPTION -> "Subscriptions"; RecurringKind.INVESTMENT -> "Investments"; RecurringKind.INCOME -> "Income"; RecurringKind.TRANSFER -> "Transfers"
}

fun RecurringKind.color() = when (this) {
    RecurringKind.BILL -> androidx.compose.ui.graphics.Color(0xFFB79CF2)
    RecurringKind.SUBSCRIPTION -> androidx.compose.ui.graphics.Color(0xFF8FB4F2)
    RecurringKind.INVESTMENT -> Ink.wealth
    RecurringKind.INCOME -> Ink.wealth
    RecurringKind.TRANSFER -> Ink.textSecondary
}

@Composable
fun RecurringScreen(s: RecurringState, setFilter: (Int) -> Unit, back: () -> Unit, go: (String) -> Unit) {
    ScreenFrame(top = { TopBar("Repeats monthly", back) { RoundIconButton(TrackitIcons.Plus, "Add a repeating item", { go(Routes.recurringEdit()) }); Spacer(Modifier.width(12.dp)) } }) {
        val out = s.bills + s.subs + s.invest
        InkCard {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Goes out on its own this month", style = T.body, color = Ink.textSecondary)
                Text(app.trackit.core.format.Rupees.format(out), style = T.hero, color = Ink.text)
                val total = out.paise.toDouble().coerceAtLeast(1.0)
                SplitBar(listOf((s.bills + s.subs).paise / total to Ink.spend, s.invest.paise / total to Ink.wealth))
                Row {
                    Text("Bills and subscriptions ${app.trackit.core.format.Rupees.format(s.bills + s.subs)}", style = T.label, color = Ink.textSecondary, modifier = Modifier.weight(1f))
                    Text("Investing ${app.trackit.core.format.Rupees.format(s.invest)}", style = T.label, color = Ink.textSecondary)
                }
                if (s.income.paise > 0) Text("Comes in: ${app.trackit.core.format.Rupees.format(s.income)}", style = T.label, color = Ink.wealth)
            }
        }
        val filters = listOf("All") + kindOrder.map { it.title() }
        ChipFlow { filters.forEachIndexed { i, f -> Chip(f, s.filter == i, { setFilter(i) }) } }
        if (s.loaded && s.rows.isEmpty()) EmptyNote("Add rent, subscriptions, SIPs or salary here and they will be posted on their day.")
        for (k in kindOrder) {
            if (s.filter != 0 && kindOrder[s.filter - 1] != k) continue
            val rows = s.rows.filter { it.kind == k }
            if (rows.isEmpty()) continue
            Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                CapsLabel(k.title(), Modifier.weight(1f))
                val t = rows.filter { !it.paused }.fold(Money.ZERO) { a, r -> a + r.amount }
                Text(app.trackit.core.format.Rupees.format(t), style = T.amountS, color = Ink.textMuted)
            }
            for (r in rows) RecurringItemRow(r) { go(Routes.recurringEdit(id = r.id)) }
        }
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun RecurringItemRow(r: RecurringRow, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable(role = Role.Button, onClick = onClick).padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        LetterAvatar(r.name, r.kind.color())
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(r.name, style = T.bodyM, color = if (r.paused) Ink.textMuted else Ink.text)
                r.dueSoonDays?.let {
                    Spacer(Modifier.width(8.dp))
                    Text(if (it == 0) "today" else if (it == 1) "tomorrow" else "in $it days", style = T.small, color = Ink.warning)
                }
            }
            Text(r.detail, style = T.label, color = Ink.textMuted)
        }
        Text(
            app.trackit.core.format.Rupees.format(r.amount), style = T.amount,
            color = when { r.paused -> Ink.textMuted; r.kind == RecurringKind.INVESTMENT || r.kind == RecurringKind.INCOME -> Ink.wealth; else -> Ink.text },
        )
    }
}

// ---------------- Edit (RC-1, RC-6) ----------------

data class RecurringForm(
    val id: Long = 0,
    val name: String = "",
    val kind: RecurringKind = RecurringKind.BILL,
    val amount: String = "",
    val categoryId: Long? = null,
    val tagIds: Set<Long> = emptySet(),
    val accountId: Long? = null,
    val holdingId: Long? = null,
    val day: Int = 1,
    val everyMonths: Int = 1,
    val endDate: LocalDate? = null,
    val maxCount: Int? = null,
    val rise: Boolean = false,
    val risePct: String = "10",
    val riseMonth: Int = 1,
    val autoPost: Boolean = true,
    val paused: Boolean = false,
    val original: RecurringEntity? = null,
    val posted: Int = 0,
    /** Round 3 (R3-13): any unit, a first date and a time, and transfers between accounts. */
    val unit: Every = Every.MONTH,
    val step: Int = 1,
    val start: LocalDate = LocalDate.now(),
    val time: java.time.LocalTime? = null,
    val toAccountId: Long? = null,
) {
    val money: Money? get() = Money.parsePositive(amount)
    val spec: RepeatSpec get() = RepeatSpec(
        on = true, unit = unit, step = step, custom = unit != Every.YEAR && step > 1, start = start,
        time = time ?: java.time.LocalTime.of(9, 0), endMode = when { endDate != null -> 1; maxCount != null -> 2; else -> 0 }, endDate = endDate, count = maxCount,
    )
    fun withSpec(r: RepeatSpec) = copy(
        unit = r.unit, step = r.step, start = r.start, day = r.start.dayOfMonth, time = r.time,
        everyMonths = when (r.unit) { Every.MONTH -> r.step; Every.YEAR -> 12 * r.step; else -> 1 },
        endDate = if (r.endMode == 1) r.endDate else null, maxCount = if (r.endMode == 2) r.count else null,
    )
    val text: String get() = RecurringText.describe(unit.name, step, everyMonths, day, start, time?.let { it.hour * 60 + it.minute })
}

data class RecurringEditState(
    val form: RecurringForm = RecurringForm(),
    val categories: List<CategoryEntity> = emptyList(),
    val tags: List<TagEntity> = emptyList(),
    val accounts: List<AccountEntity> = emptyList(),
    val holdings: List<HoldingEntity> = emptyList(),
    val today: LocalDate = LocalDate.now(),
    val done: Boolean = false,
    val error: String? = null,
) {
    val canSave get() = form.name.isNotBlank() && form.money != null && when (form.kind) {
        RecurringKind.INVESTMENT -> true
        RecurringKind.TRANSFER -> form.accountId != null && form.toAccountId != null && form.accountId != form.toAccountId
        else -> form.categoryId != null
    }
    /** What the amount becomes at the next rise, for the toggle's subtitle. */
    val nextRise: Pair<Money, LocalDate>? get() {
        val m = form.money ?: return null
        if (!form.rise) return null
        val pct = form.risePct.toBigDecimalOrNull() ?: return null
        var d = today.withDayOfMonth(1).withMonth(form.riseMonth)
        if (!d.isAfter(today)) d = d.plusYears(1)
        return m.percentBp(10_000 + pct.movePointRight(2).toInt()) to d
    }
}

class RecurringEditVm(val repo: Repo, private val bus: Bus, id: Long, fromTxn: Long, fromCat: Long = 0) : ViewModel() {
    private val form = MutableStateFlow(RecurringForm())
    private val extra = MutableStateFlow<Pair<Boolean, String?>>(false to null)
    private val holdings = MutableStateFlow<List<HoldingEntity>>(emptyList())
    private var linkTxn: Pair<Long, LocalDate>? = null

    val state: StateFlow<RecurringEditState> = combine(
        form, repo.observeCategories(), repo.observeTags(), repo.observeAccounts(), combine(holdings, extra) { h, e -> h to e },
    ) { f, cats, tags, accs, he ->
        val kind = if (f.kind == RecurringKind.INCOME) CategoryKind.INCOME else CategoryKind.SPEND
        RecurringEditState(f, cats.filter { it.kind == kind && !it.archived }, tags, accs.filter { !it.archived }, he.first, repo.today(), he.second.first, he.second.second)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), RecurringEditState())

    init {
        viewModelScope.launch {
            holdings.value = repo.holdings()
            if (id != 0L) load(id) else if (fromTxn != 0L) fromTxn(fromTxn)
            else {
                // Round 4: "Set date" on a Fixed category (Rent) starts a monthly bill with that category, name and amount.
                val cat = if (fromCat != 0L) kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { repo.db.categories().get(fromCat) } else null
                form.update {
                    it.copy(day = repo.today().dayOfMonth, start = repo.today()).let { f ->
                        if (cat == null) f else f.copy(name = cat.name, categoryId = cat.id, kind = RecurringKind.BILL,
                            amount = cat.budgetPaise?.let { b -> Money(b).toBigDecimal().stripTrailingZeros().toPlainString() } ?: f.amount)
                    }
                }
            }
        }
        bus.created.value = null  // made earlier, not for this form
        viewModelScope.launch {
            bus.created.collect { c ->
                if (c == null) return@collect
                when (c.kind) {
                    "category" -> form.update { it.copy(categoryId = c.id) }
                    "tag" -> form.update { it.copy(tagIds = it.tagIds + c.id) }
                }
                bus.created.value = null
            }
        }
    }

    private suspend fun load(id: Long) {
        val rw = repo.recurring(id) ?: return
        val r = rw.rule
        val s = Repo.scheduleOf(r)
        val today = repo.today()
        val now = Recurrence.amountOn(Money(r.amountPaise), s.start, Repo.riseOf(r), today)
        form.value = RecurringForm(
            id = r.id, name = r.name, kind = r.kind, amount = now.toBigDecimal().stripTrailingZeros().toPlainString(),
            categoryId = r.categoryId, tagIds = rw.tags.map { it.id }.toSet(), accountId = r.accountId, holdingId = r.holdingId,
            day = r.dayOfMonth, everyMonths = r.everyMonths, endDate = r.endDate?.let(LocalDate::parse), maxCount = r.maxCount,
            rise = r.riseBp != null && r.riseBp > 0, risePct = r.riseBp?.let { Money(it.toLong()).toBigDecimal().stripTrailingZeros().toPlainString() } ?: "10",
            riseMonth = r.riseMonth ?: 1, autoPost = r.autoPost, paused = r.paused, original = r, posted = repo.postedCount(r.id, r.startDate),
            unit = runCatching { Every.valueOf(r.unit) }.getOrDefault(Every.MONTH), step = r.step.coerceAtLeast(1),
            start = Recurrence.nextDue(s, today.minusDays(1)) ?: LocalDate.parse(r.startDate),
            time = r.timeMinutes?.let { java.time.LocalTime.of(it / 60, it % 60) }, toAccountId = r.toAccountId,
        )
    }

    private suspend fun fromTxn(id: Long) {
        val t = repo.txn(id)?.txn ?: return
        val at = repo.dateTime(t.atMillis)
        if (t.recurringId == null) linkTxn = t.id to at.toLocalDate()
        form.value = RecurringForm(
            name = t.payee, kind = if (t.type == app.trackit.core.model.TxnType.INCOME) RecurringKind.INCOME else RecurringKind.BILL,
            amount = Money(t.amountPaise).toBigDecimal().stripTrailingZeros().toPlainString(), categoryId = t.categoryId,
            accountId = t.accountId, day = at.dayOfMonth, start = at.toLocalDate(),
            toAccountId = t.toAccountId,
        ).let { if (t.type.isMove) it.copy(kind = RecurringKind.TRANSFER, categoryId = null) else it }
    }

    fun update(f: (RecurringForm) -> RecurringForm) = form.update(f)
    fun setAmount(s: String) = form.update { it.copy(amount = IndianGrouping.clean(s)) }
    fun toggleTag(id: Long) = form.update { it.copy(tagIds = if (id in it.tagIds) it.tagIds - id else it.tagIds + id) }

    fun save() {
        val f = form.value
        val m = f.money ?: return
        viewModelScope.launch {
            val today = repo.today()
            val o = f.original
            val pct = if (f.rise) f.risePct.toBigDecimalOrNull()?.movePointRight(2)?.toInt()?.takeIf { it > 0 } else null
            // Edits apply to future postings only (RC-6): the schedule restarts today with today's amount.
            val e = RecurringEntity(
                id = f.id, name = f.name.trim(), kind = f.kind, amountPaise = m.paise,
                categoryId = if (f.kind == RecurringKind.INVESTMENT || f.kind == RecurringKind.TRANSFER) null else f.categoryId,
                accountId = f.accountId, holdingId = if (f.kind == RecurringKind.INVESTMENT) f.holdingId else null,
                everyMonths = f.everyMonths, dayOfMonth = f.day,
                startDate = if (o != null && o.unit == f.unit.name && o.step == f.step && o.everyMonths == f.everyMonths && Money(o.amountPaise) == m && o.riseBp == pct && o.riseMonth == (if (pct != null) f.riseMonth else null) && o.dayOfMonth == f.day) o.startDate
                    else (if (f.start.isBefore(today) && (f.unit == Every.MONTH || f.unit == Every.YEAR)) today else f.start).toString(),
                unit = f.unit.name, step = f.step, timeMinutes = f.time?.let { it.hour * 60 + it.minute },
                toAccountId = if (f.kind == RecurringKind.TRANSFER) f.toAccountId else null,
                endDate = f.endDate?.toString(),
                maxCount = f.maxCount?.let { if (o != null) (it - f.posted).coerceAtLeast(0) else it },
                riseBp = pct, riseMonth = if (pct != null) f.riseMonth else null,
                autoPost = f.autoPost, paused = f.paused, note = o?.note ?: "",
                matchText = f.name.trim().lowercase(),
            )
            // Keep the original count when the schedule did not restart.
            var fixed = if (o != null && e.startDate == o.startDate) e.copy(maxCount = f.maxCount) else e
            // Made from an existing transaction: that transaction is the first payment.
            val link = linkTxn?.takeIf { o == null && it.second == f.start }
            if (link != null) fixed = fixed.copy(startDate = link.second.toString())
            val rid = repo.saveRecurring(fixed, f.tagIds)
            if (link != null) repo.linkToRecurring(link.first, rid, link.second)
            repo.postDueRecurring()
            bus.say(if (f.id == 0L) "Repeating ${f.name.trim()} added" else "Saved")
            extra.value = true to null
        }
    }

    /** Ends the item today (RC-6). */
    fun stop() {
        val o = form.value.original ?: return
        viewModelScope.launch {
            repo.saveRecurring(o.copy(endDate = repo.today().toString()), form.value.tagIds)
            bus.say("${o.name} stopped. Past entries stay.")
            extra.value = true to null
        }
    }

    fun delete() {
        val o = form.value.original ?: return
        viewModelScope.launch {
            repo.deleteRecurring(o.id)
            bus.say("${o.name} deleted")
            extra.value = true to null
        }
    }
}

@Composable
fun RecurringEditRoute(vm: RecurringEditVm, back: () -> Unit, go: (String) -> Unit) {
    val s by vm.state.collectAsStateWithLifecycle()
    LaunchedEffect(s.done) { if (s.done) back() }
    RecurringEditScreen(s, vm, back, go)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RecurringEditScreen(s: RecurringEditState, vm: RecurringEditVm, back: () -> Unit, go: (String) -> Unit) {
    val f = s.form
    var picker by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    val isEdit = f.id != 0L
    ScreenFrame(
        top = {
            TopBar(if (isEdit) "Edit repeating" else "New repeating", back) {
                if (isEdit && f.original?.endDate == null) TextAction("Stop", { confirm = "stop" }, Ink.warning)
            }
        },
        bottom = { BottomActions { PrimaryButton("Save", vm::save, enabled = s.canSave); if (isEdit) LinkButton("Delete", { confirm = "delete" }) } },
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            LetterAvatar(f.name.ifBlank { "?" }, f.kind.color(), 52.dp)
            Spacer(Modifier.width(16.dp))
            Column {
                Text(f.name.ifBlank { "New item" }, style = T.title, color = Ink.text)
                Text(
                    (f.money?.let { app.trackit.core.format.Rupees.format(it) } ?: "₹0") + " · " + f.text.replaceFirstChar { it.lowercase() },
                    style = T.body, color = Ink.textSecondary, maxLines = 2,
                )
            }
        }
        InkField(f.name, { n -> vm.update { it.copy(name = n) } }, "Name, e.g. Rent or Netflix")
        val kinds = listOf(RecurringKind.BILL, RecurringKind.SUBSCRIPTION, RecurringKind.INVESTMENT, RecurringKind.INCOME, RecurringKind.TRANSFER)
        ChipFlow {
            listOf("Bill", "Subscription", "Invest", "Income", "Transfer").forEachIndexed { i, l -> Chip(l, f.kind == kinds[i], { vm.update { it.copy(kind = kinds[i], categoryId = null) } }) }
        }
        InkField(f.amount, vm::setAmount, "Amount in ₹", keyboard = KeyboardOptions(keyboardType = KeyboardType.Decimal))
        if (f.kind != RecurringKind.INVESTMENT && f.kind != RecurringKind.TRANSFER) {
            Text("Category", style = T.body, color = Ink.textSecondary)
            val byId = s.categories.associateBy { it.id }
            CategoryGrid((listOfNotNull(f.categoryId) + s.categories.map { it.id }).distinct().mapNotNull { byId[it] }.take(9), f.categoryId, { c -> vm.update { it.copy(categoryId = c) } }, { picker = "category" })
        }
        if (f.kind != RecurringKind.TRANSFER) {
            Text("Tags", style = T.body, color = Ink.textSecondary)
            ChipFlow {
                for (t in s.tags) Chip(t.name, t.id in f.tagIds, { vm.toggleTag(t.id) }, colorOf(t.color))
                Chip("New tag", false, { go(Routes.newItem("tag")) }, leading = TrackitIcons.Plus)
            }
        }
        InkCard(padding = PaddingValues(0.dp)) {
            Column {
                val acc = s.accounts.firstOrNull { it.id == f.accountId }?.let(Lookups::accountName) ?: "Choose"
                FieldRow(TrackitIcons.Bank, when (f.kind) { RecurringKind.INCOME -> "Into"; RecurringKind.TRANSFER -> "From"; else -> "Paid from" }, acc, { picker = "account" }, valueColor = if (f.accountId == null) Ink.textMuted else Ink.text)
                if (f.kind == RecurringKind.TRANSFER) {
                    Divider(Modifier.padding(horizontal = 16.dp))
                    FieldRow(TrackitIcons.Bank, "To", s.accounts.firstOrNull { it.id == f.toAccountId }?.let(Lookups::accountName) ?: "Choose", { picker = "to" }, valueColor = if (f.toAccountId == null) Ink.textMuted else Ink.text)
                }
                if (f.kind == RecurringKind.INVESTMENT) {
                    Divider(Modifier.padding(horizontal = 16.dp))
                    FieldRow(TrackitIcons.Trend, "Adds to", s.holdings.firstOrNull { it.id == f.holdingId }?.name ?: "No holding", { picker = "holding" },
                        valueColor = if (f.holdingId == null) Ink.textMuted else Ink.text)
                }
                Divider(Modifier.padding(horizontal = 16.dp))
                FieldRow(TrackitIcons.Calendar, "Repeats", f.text, { picker = "every" })
                Divider(Modifier.padding(horizontal = 16.dp))
                FieldRow(TrackitIcons.Clock, "Ends", when { f.endDate != null -> Fmt.date(f.endDate, s.today); f.maxCount != null -> "After ${f.maxCount} payments"; else -> "Never" }, { picker = "ends" })
            }
        }
        InkCard(padding = PaddingValues(horizontal = 16.dp, vertical = 4.dp)) {
            Column {
                val months = Month.entries.map { it.getDisplayName(TextStyle.FULL, Locale.ENGLISH) }
                ToggleRow(
                    if (f.rise) "Rise ${f.risePct}% every ${months[f.riseMonth - 1]}" else "Rises every year",
                    s.nextRise?.let { "${app.trackit.core.format.Rupees.format(it.first)} from ${Fmt.date(it.second, s.today)}" } ?: "For rent or a step-up SIP",
                    f.rise, { on -> vm.update { it.copy(rise = on) } },
                )
                if (f.rise) Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(bottom = 10.dp)) {
                    InkField(f.risePct, { p -> vm.update { it.copy(risePct = IndianGrouping.clean(p)) } }, "%", Modifier.weight(1f), keyboard = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                    Text(months[f.riseMonth - 1], style = T.body, color = Ink.text,
                        modifier = Modifier.weight(1.4f).clip(RoundedCornerShape(14.dp)).background(Ink.surfaceRaised).clickable(role = Role.Button) { picker = "riseMonth" }.padding(16.dp))
                }
                Divider()
                ToggleRow("Post it without asking", if (f.autoPost) "Matched to the SMS when it arrives" else "Waits in Review on its day", f.autoPost, { on -> vm.update { it.copy(autoPost = on) } })
                if (isEdit) {
                    Divider()
                    ToggleRow("Paused", "Nothing is posted while paused", f.paused, { on -> vm.update { it.copy(paused = on) } })
                }
            }
        }
        // R11-9a: pause this item for a while, from one date to another.
        if (isEdit) SkipEditor(vm.repo, app.trackit.core.recurring.SkipWindows.keyFor(f.id), s.today, "payments")
        s.error?.let { Text(it, style = T.label, color = Ink.warning) }
        Spacer(Modifier.height(12.dp))
    }

    when (picker) {
        "account" -> PickerDialog("Account", listOf<AccountEntity?>(null) + s.accounts, { it?.let(Lookups::accountName) ?: "None" }, { a -> vm.update { it.copy(accountId = a?.id) }; picker = "" }, { picker = "" })
        "to" -> PickerDialog("To", s.accounts.filter { it.id != f.accountId }, { Lookups.accountName(it) }, { a -> vm.update { it.copy(toAccountId = a.id) }; picker = "" }, { picker = "" })
        "category" -> CategoryPicker(s.categories, f.categoryId, { c -> vm.update { it.copy(categoryId = c) }; picker = "" },
            { picker = ""; go(Routes.newItem(if (f.kind == RecurringKind.INCOME) "income" else "category")) }, { picker = "" })
        "holding" -> PickerDialog("Adds to", listOf<HoldingEntity?>(null) + s.holdings, { it?.name ?: "No holding" }, { h -> vm.update { it.copy(holdingId = h?.id) }; picker = "" }, { picker = "" })
        "every" -> RepeatSheet(f.spec, { r -> vm.update { it.withSpec(r) } }) { picker = "" }
        "day" -> PickerDialog("On which day", app.trackit.core.recurring.DayRule.choices, { app.trackit.core.recurring.DayRule.label(it) }, { d -> vm.update { it.copy(day = d) }; picker = "" }, { picker = "" })
        "riseMonth" -> PickerDialog("Rises in", Month.entries.toList(), { it.getDisplayName(TextStyle.FULL, Locale.ENGLISH) }, { m -> vm.update { it.copy(riseMonth = m.value) }; picker = "" }, { picker = "" })
        "ends" -> PickerDialog("Ends", listOf(0, -1, 3, 6, 12, 24, 36, 60), {
            when (it) { 0 -> "Never"; -1 -> "On a date"; 1 -> "After 1 payment"; else -> "After $it payments" }
        }, { n ->
            when (n) {
                0 -> { vm.update { it.copy(endDate = null, maxCount = null) }; picker = "" }
                -1 -> picker = "endDate"
                else -> { vm.update { it.copy(endDate = null, maxCount = n) }; picker = "" }
            }
        }, { picker = "" })
        "endDate" -> {
            val st = rememberDatePickerState(initialSelectedDateMillis = (f.endDate ?: s.today.plusYears(1)).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli())
            DatePickerDialog(
                onDismissRequest = { picker = "" },
                confirmButton = {
                    TextButton({
                        st.selectedDateMillis?.let { ms -> vm.update { it.copy(endDate = java.time.Instant.ofEpochMilli(ms).atZone(ZoneOffset.UTC).toLocalDate(), maxCount = null) } }
                        picker = ""
                    }) { Text("Done", color = Ink.wealth) }
                },
                dismissButton = { TextButton({ picker = "" }) { Text("Cancel", color = Ink.textSecondary) } },
                colors = DatePickerDefaults.colors(containerColor = Ink.surfaceRaised),
            ) { DatePicker(st, colors = DatePickerDefaults.colors(containerColor = Ink.surfaceRaised, selectedDayContainerColor = Ink.wealth, selectedDayContentColor = Ink.onWealth)) }
        }
    }
    when (confirm) {
        "stop" -> ConfirmDialog("Stop ${f.name}?", "Nothing more is posted after today. Past entries stay.", "Stop", { confirm = ""; vm.stop() }, { confirm = "" }, danger = true)
        "delete" -> ConfirmDialog("Delete ${f.name}?", "Past entries stay in your spends.", "Delete", { confirm = ""; vm.delete() }, { confirm = "" }, danger = true)
    }
}
