package app.trackit.ui.screen

import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.graphics.Color
import app.trackit.ui.component.*
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDefaults
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TimePickerDefaults
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.draw.drawBehind
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import app.trackit.ui.theme.AppIcons
import app.trackit.ui.component.CategoryIcon
import app.trackit.ui.component.BankBadge
import app.trackit.ui.component.bankColor
import app.trackit.data.categoryUsage
import app.trackit.data.goalOfSpend
import app.trackit.data.linkSpend
import app.trackit.data.unlinkSpend
import app.trackit.data.lastAccount
import app.trackit.data.incomeAccount
import app.trackit.data.isBankAccount
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.trackit.core.model.AccountKind
import app.trackit.core.model.CategoryKind
import app.trackit.core.model.Money
import app.trackit.core.model.TxnSource
import app.trackit.core.model.TxnType
import app.trackit.data.AccountEntity
import app.trackit.data.Bus
import app.trackit.data.CategoryEntity
import app.trackit.data.RecurringEntity
import app.trackit.data.RecurringKind
import app.trackit.data.Repo
import app.trackit.data.TagEntity
import app.trackit.data.TxnDraft
import app.trackit.ui.component.BottomActions
import app.trackit.ui.component.CapsLabel
import app.trackit.ui.component.Chip
import app.trackit.ui.component.ChipFlow
import app.trackit.ui.component.ConfirmDialog
import app.trackit.ui.component.Divider
import app.trackit.ui.component.FieldRow
import app.trackit.ui.component.Fmt
import app.trackit.ui.component.IndianGrouping
import app.trackit.ui.component.InkCard
import app.trackit.ui.component.InkField
import app.trackit.ui.component.PickerDialog
import app.trackit.ui.component.PrimaryButton
import app.trackit.ui.component.ScreenFrame
import app.trackit.ui.component.SecondaryButton
import app.trackit.ui.component.Segmented
import app.trackit.ui.component.TextAction
import app.trackit.ui.component.ToggleRow
import app.trackit.ui.component.TopBar
import app.trackit.ui.theme.Ink
import app.trackit.ui.theme.T
import app.trackit.ui.theme.TrackitIcons
import app.trackit.ui.theme.colorOf
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneOffset

data class AddForm(
    val id: Long = 0,
    val type: TxnType = TxnType.EXPENSE,
    val amount: String = "",
    val payee: String = "",
    val categoryId: Long? = null,
    val tagIds: Set<Long> = emptySet(),
    val at: LocalDateTime,
    val accountId: Long? = null,
    val toAccountId: Long? = null,
    val note: String = "",
    val countsInCap: Boolean = true,
    val repeat: Boolean = false,
    /** How it repeats when [repeat] is on (R3-13). */
    val rep: RepeatSpec? = null,
    val source: TxnSource = TxnSource.MANUAL,
    val recurringId: Long? = null,
    val recurringDue: String? = null,
    val smsId: Long? = null,
    val importKey: String? = null,
    /** True once the user picked a category or tags themselves, so auto-fill leaves them alone (AC-4). */
    val userPicked: Boolean = false,
    val auto: Boolean = false,
    val loaded: Boolean = true,
)

data class AddState(
    val form: AddForm,
    val categories: List<CategoryEntity>,
    val tags: List<TagEntity>,
    val suggestedTagIds: Set<Long>,
    val accounts: List<AccountEntity>,
    val today: LocalDate,
    val error: String? = null,
    /** Category ids, most used first (R2-21). */
    val usage: List<Long> = emptyList(),
) {
    val isEdit get() = form.id != 0L
    val amount: Money? get() = Money.parsePositive(form.amount)
    /** Paid from is required (R2-9); a transfer needs both ends. A missing category becomes Miscellaneous. */
    val canSave: Boolean get() = amount != null && form.accountId != null && (!form.type.isMove || (form.toAccountId != null && form.toAccountId != form.accountId))

    /** Nine squares and More (R3-10): the picked category first, then the most used. */
    val tiles: List<CategoryEntity> get() {
        val byId = categories.associateBy { it.id }
        val kind = if (form.type == TxnType.INCOME) CategoryKind.INCOME else CategoryKind.SPEND
        val ordered = (listOfNotNull(form.categoryId) + usage + categories.map { it.id }).distinct().mapNotNull { byId[it] }.filter { !it.archived && it.kind == kind }
        return ordered.take(9)
    }

    /** A transfer to a credit card is the card's bill being paid (R3-2). */
    val toCard: Boolean get() = form.type.isMove && accounts.firstOrNull { it.id == form.toAccountId }?.kind == AccountKind.CREDIT_CARD
}

/** Add and Edit (TX-2, TX-3, TX-4, CT-6, AC-4). */
class AddVm(private val repo: Repo, private val bus: Bus, type: String, id: Long, repeat: Boolean) : ViewModel() {
    private val clock = repo.clock
    private val form = MutableStateFlow(
        AddForm(type = runCatching { TxnType.valueOf(type) }.getOrDefault(TxnType.EXPENSE), at = clock.now().withSecond(0).withNano(0), repeat = repeat, loaded = id == 0L,
            rep = if (repeat) RepeatSpec(on = true, start = clock.today()) else null),
    )
    private val error = MutableStateFlow<String?>(null)
    private val usage = MutableStateFlow<List<Long>>(emptyList())
    val done = MutableStateFlow(false)
    private var suggestJob: Job? = null
    /** R5-8: payees seen before, most used first. */
    val payees = MutableStateFlow<List<app.trackit.data.PayeeCount>>(emptyList())

    init {
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) { payees.value = runCatching { repo.db.txns().payeeCounts() }.getOrDefault(emptyList()) }
        viewModelScope.launch {
            usage.value = repo.categoryUsage()
            // New items start on the account used last (R2-9).
            if (id == 0L) repo.lastAccount()?.let { last -> form.update { if (it.accountId == null) it.copy(accountId = last) else it } }
            if (id == 0L && form.value.type == TxnType.INCOME) incomeInto()
        }
        if (id != 0L) viewModelScope.launch {
            val t = repo.txn(id)
            if (t == null) { done.value = true; return@launch }
            val e = t.txn
            form.value = AddForm(
                id = e.id, type = e.type, amount = Money(e.amountPaise).toBigDecimal().stripTrailingZeros().toPlainString(),
                payee = e.payee, categoryId = e.categoryId, tagIds = t.tags.map { it.id }.toSet(), at = clock.dateTime(e.atMillis),
                accountId = e.accountId, toAccountId = e.toAccountId, note = e.note, countsInCap = e.countsInCap || e.type != TxnType.EXPENSE,
                source = e.source, recurringId = e.recurringId, recurringDue = e.recurringDue, smsId = e.smsId, importKey = e.importKey,
                userPicked = true, auto = e.autoCategorised,
            )
        }
        // Something made earlier, from Settings or a screen that has closed, is not for this new form.
        bus.created.value = null
        viewModelScope.launch {
            bus.created.collect { c ->
                if (c == null) return@collect
                when (c.kind) {
                    "category" -> form.update { it.copy(categoryId = c.id, userPicked = true, auto = false) }
                    "tag" -> form.update { it.copy(tagIds = it.tagIds + c.id, userPicked = true, auto = false) }
                    "account" -> form.update { it.copy(accountId = c.id) }
                }
                bus.created.value = null
            }
        }
    }

    val state: StateFlow<AddState?> = combine(
        form, repo.observeCategories(), repo.observeTags(), combine(repo.observeTagSuggestions(), repo.observeAccounts(), usage) { s, a, u -> Triple(s, a, u) }, error,
    ) { f, cats, tags, (sugg, accounts, use), err ->
        if (!f.loaded) return@combine null
        val kind = if (f.type == TxnType.INCOME) CategoryKind.INCOME else CategoryKind.SPEND
        // Income has its own categories (R3-11); spends never show income ones.
        val suggested = sugg.filter { it.categoryId == f.categoryId }.map { it.tagId }.toSet()
        val orderedTags = tags.sortedWith(compareByDescending<TagEntity> { it.id in suggested })
        AddState(f, cats.filter { it.kind == kind || it.id == f.categoryId }, orderedTags, suggested, accounts, clock.today(), err, use)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun setType(t: TxnType) {
        form.update {
            val keepCat = !t.isMove && ((t == TxnType.INCOME) == (it.type == TxnType.INCOME))
            it.copy(type = t, categoryId = if (keepCat) it.categoryId else null, countsInCap = t == TxnType.EXPENSE, toAccountId = if (t.isMove) it.toAccountId else null)
        }
        if (t == TxnType.INCOME && form.value.id == 0L) viewModelScope.launch { incomeInto() }
    }

    /** R7-23: income goes into a bank by default. A card or wallet left over from a spend is swapped for the bank that took the latest income. */
    private suspend fun incomeInto() {
        val f = form.value
        if (f.type != TxnType.INCOME || repo.isBankAccount(f.accountId)) return
        val bank = repo.incomeAccount() ?: return
        form.update { if (it.type == TxnType.INCOME && it.accountId == f.accountId) it.copy(accountId = bank) else it }
    }
    fun swap() = form.update { it.copy(accountId = it.toAccountId, toAccountId = it.accountId) }
    fun setRep(r: RepeatSpec) = form.update { it.copy(rep = r, repeat = r.on) }
    fun setAmount(a: String) = form.update { it.copy(amount = IndianGrouping.clean(a)) }
    fun clear() = form.update { AddForm(type = it.type, at = clock.now().withSecond(0).withNano(0), accountId = it.accountId) }
    fun setNote(n: String) = form.update { it.copy(note = n) }
    fun setAt(t: LocalDateTime) = form.update { it.copy(at = t) }
    fun setAccount(id: Long?) = form.update { it.copy(accountId = id) }
    fun setToAccount(id: Long?) = form.update { it.copy(toAccountId = id) }
    fun setCounts(b: Boolean) = form.update { it.copy(countsInCap = b) }

    /** R10-18: the bank messages this entry was made from (both sides of a transfer when there are two). */
    suspend fun messages(): List<app.trackit.data.SmsRecordEntity> = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        val id = form.value.id
        if (id == 0L) emptyList() else {
            val t = repo.db.txns().get(id)
            (listOfNotNull(t?.smsId?.let { repo.db.sms().get(it) }) + repo.db.sms().forTxn(id)).distinctBy { it.id }.sortedBy { it.receivedAt }
        }
    }
    fun setRepeat(b: Boolean) = form.update { it.copy(repeat = b) }
    fun pickCategory(id: Long) = form.update { it.copy(categoryId = if (it.categoryId == id) null else id, userPicked = true, auto = false) }
    fun chooseCategory(id: Long) = form.update { it.copy(categoryId = id, userPicked = true, auto = false) }
    fun toggleTag(id: Long) = form.update { it.copy(tagIds = if (id in it.tagIds) it.tagIds - id else it.tagIds + id, userPicked = true, auto = false) }

    /** Typing a known payee fills category and tags, unless the user picked them (AC-4). */
    fun setPayee(p: String) {
        form.update { it.copy(payee = p) }
        if (form.value.userPicked || form.value.type == TxnType.TRANSFER) return
        suggestJob?.cancel()
        suggestJob = viewModelScope.launch {
            delay(300)
            val s = repo.suggest(p)
            val cat = s?.let { repo.category(it.categoryId) }
            form.update { f ->
                val fits = cat != null && ((cat.kind == CategoryKind.INCOME) == (f.type == TxnType.INCOME))
                when {
                    f.userPicked || f.payee != p -> f
                    s != null && fits -> f.copy(categoryId = s.categoryId, tagIds = s.tagIds, auto = true)
                    f.auto -> f.copy(categoryId = null, tagIds = emptySet(), auto = false)
                    else -> f
                }
            }
        }
    }

    fun addAccount(name: String, kind: AccountKind, last4: String?) { viewModelScope.launch {
        val id = repo.saveAccount(AccountEntity(name = name.trim(), bank = name.trim(), kind = kind, last4 = last4?.takeIf { it.length == 4 }))
        form.update { it.copy(accountId = id) }
    } }

    fun save() { viewModelScope.launch {
        val f = form.value
        val amount = Money.parsePositive(f.amount) ?: run { error.value = "Enter an amount above zero."; return@launch }
        if (f.accountId == null) { error.value = if (f.type == TxnType.INCOME) "Pick the account it came into." else "Pick where it was paid from."; return@launch }
        if (f.type.isMove && f.toAccountId == null) { error.value = "Pick the account it went to."; return@launch }
        if (f.type.isMove && f.toAccountId == f.accountId) { error.value = "From and To are the same account."; return@launch }
        val accounts = repo.db.let { db -> kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { db.accounts().all() } }
        // Money into a credit card is its bill being paid (R3-2).
        val type = if (f.type == TxnType.TRANSFER && accounts.firstOrNull { it.id == f.toAccountId }?.kind == AccountKind.CREDIT_CARD) TxnType.CARD_PAYMENT
            else if (f.type == TxnType.CARD_PAYMENT && accounts.firstOrNull { it.id == f.toAccountId }?.kind != AccountKind.CREDIT_CARD) TxnType.TRANSFER else f.type
        var recurringId = f.recurringId
        var due = f.recurringDue
        val r = f.rep
        if (f.repeat && r != null && r.on && recurringId == null) {
            val kind = when (type) { TxnType.INCOME -> RecurringKind.INCOME; TxnType.TRANSFER, TxnType.CARD_PAYMENT -> RecurringKind.TRANSFER; else -> RecurringKind.BILL }
            recurringId = repo.saveRecurring(
                RecurringEntity(
                    name = f.payee.ifBlank { if (type.isMove) "Transfer" else "Repeating item" }, kind = kind, amountPaise = amount.paise,
                    categoryId = if (type.isMove) null else f.categoryId,
                    accountId = f.accountId, toAccountId = if (type.isMove) f.toAccountId else null,
                    dayOfMonth = r.start.dayOfMonth, startDate = r.start.toString(), note = f.note,
                    everyMonths = r.everyMonths, unit = r.unit.name, step = r.step, timeMinutes = r.minutes,
                    endDate = if (r.endMode == 1) r.endDate?.toString() else null, maxCount = if (r.endMode == 2) r.count else null,
                    matchText = app.trackit.core.categorise.PayeeKeys.normaliseName(f.payee) ?: "",
                ),
                f.tagIds,
            )
            // This one counts as the first time only when it falls on the first date.
            due = if (r.start == f.at.toLocalDate()) r.start.toString() else null
            if (due == null) recurringId = null
        }
        repo.saveTxn(
            TxnDraft(
                id = f.id, type = type, amount = amount, at = f.at, payee = f.payee, accountId = f.accountId,
                toAccountId = if (type.isMove) f.toAccountId else null,
                categoryId = if (type.isMove) null else f.categoryId, tagIds = if (type.isMove) emptySet() else f.tagIds, note = f.note,
                countsInCap = type == TxnType.EXPENSE && f.countsInCap,
                source = f.source, recurringId = recurringId, recurringDue = due, smsId = f.smsId, importKey = f.importKey,
                autoCategorised = f.auto,
            ),
        )
        done.value = true
    } }

    fun delete() { viewModelScope.launch {
        val gone = repo.deleteTxn(form.value.id)
        if (gone != null) bus.say("Transaction deleted") { repo.restoreTxn(gone) }
        done.value = true
    } }

    // R13-4b: a saved spend can count toward a goal. Linking marks the goal Used; unlinking puts the spend back in the plan.
    private val txnId = id
    val goalOf = MutableStateFlow<app.trackit.data.GoalEntity?>(null)
    val goalChoices = MutableStateFlow<List<app.trackit.data.GoalEntity>>(emptyList())
    init {
        if (txnId != 0L) viewModelScope.launch {
            goalOf.value = repo.goalOfSpend(txnId)
            goalChoices.value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { repo.db.goals().all() }
        }
    }
    fun linkGoal(goalId: Long?) { viewModelScope.launch {
        repo.unlinkSpend(txnId)
        if (goalId != null) repo.linkSpend(txnId, goalId)?.let { bus.say(it) }
        goalOf.value = repo.goalOfSpend(txnId)
    } }
}

@Composable
fun AddRoute(vm: AddVm, back: () -> Unit, go: (String) -> Unit) {
    val s by vm.state.collectAsStateWithLifecycle()
    val done by vm.done.collectAsStateWithLifecycle()
    if (done) { androidx.compose.runtime.LaunchedEffect(Unit) { back() }; return }
    s?.let { AddScreen(it, vm, back, go) }
}

/** Add and Edit, round 3 (R3-9, R3-10, R3-13, R3-40, R3-46): date beside the account, square icons, one-line rows. */
@Composable
fun AddScreen(s: AddState, vm: AddVm, back: () -> Unit, go: (String) -> Unit) {
    val f = s.form
    var pickDate by remember { mutableStateOf(false) }
    var pickTime by remember { mutableStateOf(false) }
    var pickAccount by rememberSaveable { mutableStateOf(0) }
    var addAccount by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var pickGoal by remember { mutableStateOf(false) }
    var pickCategory by remember { mutableStateOf(false) }
    var editNote by remember { mutableStateOf(false) }
    var repeatSheet by remember { mutableStateOf(false) }
    val move = f.type.isMove
    val types = if (f.type == TxnType.REFUND) listOf(TxnType.EXPENSE, TxnType.INCOME, TxnType.TRANSFER, TxnType.REFUND) else listOf(TxnType.EXPENSE, TxnType.INCOME, TxnType.TRANSFER)
    val shownType = if (f.type == TxnType.CARD_PAYMENT) TxnType.TRANSFER else f.type
    val saveLabel = when {
        s.isEdit -> "Save"
        f.type == TxnType.INCOME -> "Save income"
        move -> "Save transfer"
        else -> "Save expense"
    }
    ScreenFrame(
        top = {
            Bar3(if (s.isEdit) "Edit" else "Add", back) {
                if (!s.isEdit) TextAction("Clear", vm::clear)
            }
        },
        bottom = {
            BottomActions {
                if (s.isEdit) ButtonPair("Delete", { confirmDelete = true }, saveLabel, vm::save)
                else PrimaryButton(saveLabel, vm::save, enabled = s.canSave)
            }
        },
    ) {
        Segmented(types.map { it.label() }, types.indexOf(shownType).coerceAtLeast(0), { vm.setType(types[it]) })
        AmountField(f.amount, vm::setAmount, when { move -> Color(0xFF7FA7F5); f.type == TxnType.INCOME -> Ink.wealth; else -> Ink.text })
        if (!move) {
            Text(if (f.type == TxnType.INCOME) "From" else "Payee", style = T.body, color = Ink.textSecondary)
            val known by vm.payees.collectAsStateWithLifecycle()
            var typing by remember { mutableStateOf(false) }
            BasicTextField(
                value = f.payee, onValueChange = { typing = true; vm.setPayee(it) }, singleLine = true,
                textStyle = T.body.copy(color = Ink.text, fontSize = 17.sp),
                cursorBrush = SolidColor(Ink.wealth),
                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp).clip(RoundedCornerShape(16.dp)).background(Ink.surface)
                    .border(1.dp, Ink.outline, RoundedCornerShape(16.dp)).padding(horizontal = 16.dp, vertical = 15.dp).semantics { contentDescription = "Payee" }.testTag("payee_field"),
                decorationBox = { inner ->
                    androidx.compose.foundation.layout.Box {
                        if (f.payee.isEmpty()) Text(if (f.type == TxnType.INCOME) "e.g. salary" else "e.g. D-Mart", style = T.body.copy(fontSize = 17.sp), color = Ink.textMuted)
                        inner()
                    }
                },
            )
            // R5-8: payees used before that match what is typed, most used first; one tap fills it.
            val matches = remember(f.payee, known) { if (typing) PayeeMatch.find(f.payee, known) else emptyList() }
            if (matches.isNotEmpty()) RowsCard(Modifier.testTag("payee_suggestions")) {
                RowsOf(matches) { m ->
                    Row(
                        Modifier.fillMaxWidth().clickable(role = androidx.compose.ui.semantics.Role.Button) { typing = false; vm.setPayee(m.name) }
                            .padding(vertical = 12.dp).testTag("payee_suggestion"),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(m.name, style = T.body, color = Ink.text, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                        Text(if (m.n == 1) "used once" else "used ${m.n} times", style = T.small, color = Ink.textMuted)
                    }
                }
            }
            // Account and date side by side (R3-40, item 29).
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                HalfField(if (f.type == TxnType.INCOME) "Into" else "Paid from", s.accounts.firstOrNull { it.id == f.accountId }?.let(Lookups::accountName) ?: "Choose",
                    accountIcon(s.accounts.firstOrNull { it.id == f.accountId }), Modifier.weight(1f), missing = f.accountId == null) { pickAccount = 1 }
                HalfField("When", Fmt.dateTime(f.at, s.today), { Tile("clock", Ink.textSecondary) }, Modifier.weight(1f)) { pickDate = true }
            }
            Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Category", style = T.body, color = Ink.textSecondary, modifier = Modifier.weight(1f))
                if (f.auto) Text("auto", style = T.small, color = Ink.wealth, modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(Ink.wealthTint).padding(horizontal = 6.dp, vertical = 2.dp))
                else Text("most used", style = T.small, color = Ink.textMuted)
            }
            CategoryGrid(s.tiles, f.categoryId, onPick = vm::pickCategory, onMore = { pickCategory = true })
            // R5: money sent to a trading or investment account is not spending; offer to make it a transfer.
            val catName = s.categories.firstOrNull { it.id == f.categoryId }?.name.orEmpty()
            if (f.type == TxnType.EXPENSE && InvestHint.looksLikeInvesting(f.payee, catName)) RowsCard(Modifier.testTag("invest_hint")) {
                Column(Modifier.padding(vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Money moved into your trading or investment account isn't spending, so it shouldn't count against your budget.", style = T.label, color = Ink.textSecondary)
                    SmallButton("Make it a transfer", { vm.setType(TxnType.TRANSFER) }, primary = true, modifier = Modifier.testTag("make_transfer"))
                }
            }
            Text("Tags", style = T.body, color = Ink.textSecondary)
            ChipFlow {
                for (t in s.tags) Chip(t.name, t.id in f.tagIds, { vm.toggleTag(t.id) }, colorOf(t.color))
                Chip("New tag", false, { go(Routes.newItem("tag")) }, leading = TrackitIcons.Plus)
            }
        } else {
            WideField("From", s.accounts.firstOrNull { it.id == f.accountId }?.let(Lookups::accountName) ?: "Choose", accountIcon(s.accounts.firstOrNull { it.id == f.accountId })) { pickAccount = 1 }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) { IconBtn("swap", "Swap from and to", vm::swap) }
            WideField("To", s.accounts.firstOrNull { it.id == f.toAccountId }?.let(Lookups::accountName) ?: "Choose", accountIcon(s.accounts.firstOrNull { it.id == f.toAccountId })) { pickAccount = 2 }
            if (s.toCard) Text("Paying a credit card counts as a bill payment. Not spending, not income.", style = T.body, color = Ink.textSecondary)
            WideField("When", Fmt.dateTime(f.at, s.today), { Tile("clock", Ink.textSecondary) }) { pickDate = true }
        }
        RowsCard {
            Row3(f.note.ifBlank { "Add a note" }, if (f.note.isBlank()) null else "Note", lead = { Icon(TrackitIcons.Note, null, tint = Ink.textSecondary, modifier = Modifier.size(22.dp)) }, onClick = { editNote = true }) { Chev() }
            if (f.recurringId == null || f.rep != null) {
                Hairline()
                val r = f.rep
                Row3(if (r != null && r.on) r.text() else "Doesn't repeat", "Repeat", lead = { Icon(TrackitIcons.Repeat, null, tint = Ink.textSecondary, modifier = Modifier.size(22.dp)) }, onClick = { repeatSheet = true }) { Chev() }
            } else {
                Hairline()
                Row3("Posted by a repeating item", "Open it to change how it repeats", lead = { Icon(TrackitIcons.Repeat, null, tint = Ink.textSecondary, modifier = Modifier.size(22.dp)) }, onClick = { go(Routes.recurringEdit(id = f.recurringId)) }) { Chev() }
            }
            // Only a spend can count in the budget (R3, owner's note): income and transfers never show it.
            if (f.type == TxnType.EXPENSE) {
                Hairline()
                ToggleRow3("Count in my budget", "Turn off for one-off costs", f.countsInCap, vm::setCounts)
            }
            // R13-4b: counts toward a goal, so what the goal set aside is kept out of the monthly plan.
            if (f.type == TxnType.EXPENSE && s.isEdit) {
                val linked by vm.goalOf.collectAsStateWithLifecycle()
                Hairline()
                Box(Modifier.testTag("txn_goal")) {
                    Row3(
                        "Counts toward a goal", linked?.name ?: "No",
                        lead = { Tile("gift", Ink.wealth) }, onClick = { pickGoal = true },
                    ) { Chev() }
                }
            }
        }
        if (f.source == TxnSource.SMS) {
            // R10-18: the words of the bank message this came from, with its sender and time.
            var msgs by remember { mutableStateOf<List<app.trackit.data.SmsRecordEntity>?>(null) }
            val scope = androidx.compose.runtime.rememberCoroutineScope()
            Text(
                "From a bank SMS · see the message", style = T.labelM, color = Ink.wealth,
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable(role = Role.Button) { scope.launch { msgs = vm.messages() } }
                    .padding(vertical = 10.dp).testTag("txn_sms_link"),
            )
            msgs?.let { list -> SmsWordsDialog(list) { msgs = null } }
        } else if (f.source != TxnSource.MANUAL) Text(
            when (f.source) { TxnSource.IMPORT -> "Imported from Axio"; TxnSource.RECURRING -> "Posted automatically"; else -> "" },
            style = T.small, color = Ink.textMuted,
        )
        s.error?.let { Text(it, style = T.label, color = Ink.warning) }
        Spacer(Modifier.height(8.dp))
    }

    if (pickDate) DatePick(f.at.toLocalDate(), { d -> vm.setAt(LocalDateTime.of(d, f.at.toLocalTime())); pickDate = false; pickTime = true }, { pickDate = false }, title = "Date")
    if (pickTime) TimePick(f.at.toLocalTime(), { t -> vm.setAt(LocalDateTime.of(f.at.toLocalDate(), t)); pickTime = false }, { pickTime = false })
    if (pickAccount != 0) {
        val options: List<AccountEntity?> = s.accounts.filter { it.id != (if (pickAccount == 2) f.accountId else f.toAccountId) }
        PickerDialog(
            title = when { pickAccount == 2 -> "To"; move -> "From"; f.type == TxnType.INCOME -> "Into"; else -> "Paid from" },
            options = options,
            label = { it?.let(Lookups::accountName) ?: "None" },
            onPick = { if (pickAccount == 2) vm.setToAccount(it?.id) else vm.setAccount(it?.id); pickAccount = 0 },
            onDismiss = { pickAccount = 0 },
            extra = {
                Text("+ Add an account", style = T.bodyM, color = Ink.wealth, modifier = Modifier.fillMaxWidth().clickable(role = Role.Button) { pickAccount = 0; addAccount = true }.padding(horizontal = 20.dp, vertical = 14.dp))
            },
        )
    }
    if (pickCategory) CategoryPicker(s.categories.filter { !it.archived && (it.kind == CategoryKind.INCOME) == (f.type == TxnType.INCOME) }, f.categoryId, onPick = { vm.chooseCategory(it); pickCategory = false },
        onNew = { pickCategory = false; go(Routes.newItem(if (f.type == TxnType.INCOME) "income" else "category")) }, onDismiss = { pickCategory = false })
    if (addAccount) AddAccountDialog(onDismiss = { addAccount = false }) { n, k, l -> vm.addAccount(n, k, l); addAccount = false }
    if (editNote) TextDialog("Note", f.note, "Optional", { vm.setNote(it); editNote = false }) { editNote = false }
    if (repeatSheet) RepeatSheet(f.rep ?: RepeatSpec(start = f.at.toLocalDate(), time = f.at.toLocalTime().withSecond(0).withNano(0)), vm::setRep) { repeatSheet = false }
    if (pickGoal) {
        val goals by vm.goalChoices.collectAsStateWithLifecycle()
        PickerDialog(
            "Counts toward which goal", listOf<app.trackit.data.GoalEntity?>(null) + goals,
            { g -> g?.let { it.name + if (it.usedAt == null) " (marks it as used)" else "" } ?: "No goal" },
            { g -> vm.linkGoal(g?.id); pickGoal = false }, { pickGoal = false },
        )
    }
    if (confirmDelete) ConfirmDialog("Delete this transaction?", "You can undo this for a few seconds.", "Delete", { confirmDelete = false; vm.delete() }, { confirmDelete = false }, danger = true)
}

@Composable
private fun AmountField(value: String, onChange: (String) -> Unit, color: Color) {
    Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
        Text("₹", style = T.amountL, color = Ink.textMuted)
        Spacer(Modifier.width(4.dp))
        BasicTextField(
            value = value, onValueChange = onChange, singleLine = true,
            textStyle = T.amountXL.copy(color = color, textAlign = TextAlign.Start, fontSize = 52.sp, lineHeight = 58.sp),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            visualTransformation = IndianGrouping,
            cursorBrush = SolidColor(Ink.wealth),
            modifier = Modifier.width(androidx.compose.foundation.layout.IntrinsicSize.Min).widthIn(min = 32.dp, max = 300.dp).semantics { contentDescription = "Amount" }.testTag(Tags.HERO),
            decorationBox = { inner ->
                androidx.compose.foundation.layout.Box {
                    if (value.isEmpty()) Text("0", style = T.amountXL.copy(fontSize = 52.sp, lineHeight = 58.sp), color = Ink.textMuted)
                    inner()
                }
            },
        )
    }
}

private fun accountIcon(a: AccountEntity?): @Composable () -> Unit = {
    when {
        a == null -> Tile("bank", Ink.textMuted)
        a.kind == AccountKind.CASH -> Tile("cash", Ink.spend)
        a.kind == AccountKind.CREDIT_CARD -> Tile("card", bankColor(a.bank))
        else -> BankBadge(a.bank, bankColor(a.bank), 36.dp)
    }
}

/** Half-width field with a label over its value, as "Paid from" and "When" on Add (R3-40). */
@Composable
private fun HalfField(label: String, value: String, icon: @Composable () -> Unit, modifier: Modifier, missing: Boolean = false, onClick: () -> Unit) {
    Row(
        modifier.heightIn(min = 60.dp).clip(RoundedCornerShape(16.dp)).background(Ink.surface).border(1.dp, if (missing) Ink.spend else Ink.outline, RoundedCornerShape(16.dp))
            .clickable(role = Role.Button, onClick = onClick).padding(horizontal = 12.dp, vertical = 10.dp).semantics { contentDescription = "$label: $value" },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        icon()
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(label, style = T.small, color = Ink.textMuted, maxLines = 1)
            Text(value, style = T.bodyM, color = if (missing) Ink.textMuted else Ink.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun WideField(label: String, value: String, icon: @Composable () -> Unit, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 60.dp).clip(RoundedCornerShape(16.dp)).background(Ink.surface).border(1.dp, Ink.outline, RoundedCornerShape(16.dp))
            .clickable(role = Role.Button, onClick = onClick).padding(horizontal = 14.dp, vertical = 10.dp).semantics { contentDescription = "$label: $value" },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        icon()
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(label, style = T.small, color = Ink.textMuted, maxLines = 1)
            Text(value, style = T.bodyM, color = Ink.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Icon(AppIcons.get("chevd"), null, tint = Ink.textSecondary, modifier = Modifier.size(20.dp))
    }
}

/** A switch row inside a [RowsCard]. */
@Composable
fun ToggleRow3(title: String, sub: String?, checked: Boolean, onChange: (Boolean) -> Unit, icon: String = "pie", tint: Color = Ink.textSecondary) {
    Row3(title, sub, lead = { Icon(AppIcons.get(icon), null, tint = tint, modifier = Modifier.size(22.dp)) }, onClick = { onChange(!checked) }) {
        androidx.compose.material3.Switch(
            checked, onChange,
            colors = androidx.compose.material3.SwitchDefaults.colors(checkedThumbColor = Ink.onWealth, checkedTrackColor = Ink.wealth, uncheckedThumbColor = Ink.textMuted, uncheckedTrackColor = Ink.surfaceRaised, uncheckedBorderColor = Ink.outline),
        )
    }
}

/** Five small squares to a row (R3-10): icon square, name under it on one line. The last cell is More. */
@Composable
fun CategoryGrid(tiles: List<CategoryEntity>, selected: Long?, onPick: (Long) -> Unit, onMore: (() -> Unit)?, columns: Int = 5) {
    val cells: List<CategoryEntity?> = tiles + if (onMore != null) listOf(null) else emptyList()
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        for (rowItems in cells.chunked(columns)) Row(Modifier.fillMaxWidth()) {
            for (c in rowItems) {
                if (c == null) SquareCell("More", "dots", Ink.textSecondary, false, Modifier.weight(1f), dashed = true) { onMore?.invoke() }
                else SquareCell(c.name, c.icon, colorOf(c.color), c.id == selected, Modifier.weight(1f)) { onPick(c.id) }
            }
            repeat(columns - rowItems.size) { Spacer(Modifier.weight(1f)) }
        }
    }
}

@Composable
fun SquareCell(name: String, icon: String, color: Color, selected: Boolean, modifier: Modifier = Modifier, dashed: Boolean = false, onClick: () -> Unit) {
    Column(
        modifier.clip(RoundedCornerShape(12.dp)).clickable(role = Role.RadioButton, onClick = onClick)
            .semantics { this.selected = selected; contentDescription = name }.padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        val shape = RoundedCornerShape(14.dp)
        androidx.compose.foundation.layout.Box(
            Modifier.size(48.dp).testTag(Tags.SQUARE).clip(shape)
                .background(if (dashed) Color.Transparent else Ink.tint(color, 0.18f))
                .then(if (dashed) Modifier.dashedBorder(Ink.outlineStrong, 14.dp) else if (selected) Modifier.border(2.dp, color, shape) else Modifier),
            contentAlignment = Alignment.Center,
        ) { Icon(AppIcons.get(icon.ifBlank { "dots" }), null, tint = color, modifier = Modifier.size(22.dp)) }
        // Up to two centred lines, like the Add to wealth grid, so "Investment income" reads whole.
        app.trackit.ui.component.GridLabel(name, (if (selected) T.labelM else T.small).copy(textAlign = TextAlign.Center, fontSize = 13.sp, lineHeight = 16.sp),
            if (selected) Ink.text else Ink.textSecondary, Modifier.fillMaxWidth().padding(horizontal = 2.dp))
    }
}

/** One text field in a small dialog, for a note or a name. */
@Composable
fun TextDialog(title: String, value: String, placeholder: String, onSave: (String) -> Unit, onDismiss: () -> Unit) {
    var v by remember { mutableStateOf(value) }
    Dialog(onDismissRequest = onDismiss) {
        Column(Modifier.clip(RoundedCornerShape(22.dp)).background(Ink.surface).padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text(title, style = T.bodyM.copy(fontSize = 19.sp), color = Ink.text)
            InkField(v, { v = it }, placeholder, singleLine = false)
            ButtonPair("Cancel", onDismiss, "Save", { onSave(v.trim()) })
        }
    }
}

@Composable
fun AddAccountDialog(onDismiss: () -> Unit, onAdd: (String, AccountKind, String?) -> Unit) {
    var name by remember { mutableStateOf("") }
    var last4 by remember { mutableStateOf("") }
    var kind by remember { mutableStateOf(AccountKind.BANK) }
    val kinds = listOf(AccountKind.BANK, AccountKind.CREDIT_CARD, AccountKind.DEBIT_CARD, AccountKind.WALLET, AccountKind.CASH)
    Dialog(onDismissRequest = onDismiss) {
        Column(Modifier.clip(RoundedCornerShape(20.dp)).background(Ink.surfaceRaised).padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("New account", style = T.bar, color = Ink.text)
            InkField(name, { name = it }, "Name, e.g. HDFC Bank")
            InkField(last4, { v -> last4 = v.filter { it.isDigit() }.take(4) }, "Last 4 digits (optional)", keyboard = KeyboardOptions(keyboardType = KeyboardType.Number))
            ChipFlow { for (k in kinds) Chip(k.label(), k == kind, { kind = k }) }
            PrimaryButton("Add account", { onAdd(name, kind, last4.ifBlank { null }) }, enabled = name.isNotBlank())
        }
    }
}

fun TxnType.label() = when (this) { TxnType.EXPENSE -> "Expense"; TxnType.INCOME -> "Income"; TxnType.TRANSFER -> "Transfer"; TxnType.REFUND -> "Refund"; TxnType.CARD_PAYMENT -> "Card payment" }
fun AccountKind.label() = when (this) {
    AccountKind.BANK -> "Bank account"; AccountKind.CREDIT_CARD -> "Credit card"; AccountKind.DEBIT_CARD -> "Debit card"
    AccountKind.WALLET -> "Wallet"; AccountKind.CASH -> "Cash"; AccountKind.UPI -> "UPI"
}
fun ordinal(n: Int): String = n.toString() + when { n % 100 in 11..13 -> "th"; n % 10 == 1 -> "st"; n % 10 == 2 -> "nd"; n % 10 == 3 -> "rd"; else -> "th" }

/** The required account field on Add (R2-9). */
@Composable
fun AccountField(label: String, a: AccountEntity?, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Ink.surface).border(1.dp, Ink.outline, RoundedCornerShape(18.dp))
            .clickable(role = Role.Button, onClickLabel = "Choose account", onClick = onClick).padding(horizontal = 16.dp, vertical = 14.dp)
            .semantics { contentDescription = "$label: " + (a?.let(Lookups::accountName) ?: "required, not chosen") },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (a == null) CategoryIcon("bank", Ink.textMuted, 44.dp, round = true)
        else if (a.kind == AccountKind.CASH) CategoryIcon("cash", Ink.spend, 44.dp, round = true)
        else BankBadge(a.bank, bankColor(a.bank), 44.dp)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Row {
                Text(label, style = T.label.copy(fontSize = T.body.fontSize), color = Ink.textSecondary)
                Text(" required", style = T.label.copy(fontSize = T.body.fontSize), color = Ink.spend)
            }
            Text(a?.let(Lookups::accountName) ?: "Choose", style = T.bodyM.copy(fontSize = 18.sp), color = if (a == null) Ink.textMuted else Ink.text)
        }
        Icon(AppIcons.get("chevd"), null, tint = Ink.textSecondary, modifier = Modifier.size(20.dp))
    }
}

fun Modifier.dashedBorder(color: androidx.compose.ui.graphics.Color, radius: androidx.compose.ui.unit.Dp): Modifier = drawBehind {
    val stroke = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.5.dp.toPx(), pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(8.dp.toPx(), 6.dp.toPx())))
    drawRoundRect(color, cornerRadius = androidx.compose.ui.geometry.CornerRadius(radius.toPx()), style = stroke)
}

/** All categories as a searchable grid of small squares (R2-20, R3-4, R3-13), with tags under it when given. */
@Composable
fun CategoryPicker(cats: List<CategoryEntity>, selected: Long?, onPick: (Long) -> Unit, onNew: () -> Unit, onDismiss: () -> Unit) =
    CategorySheet(cats, selected, onPick, onNew, onDismiss)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CategorySheet(
    cats: List<CategoryEntity>, selected: Long?, onPick: (Long) -> Unit, onNew: () -> Unit, onDismiss: () -> Unit,
    tags: List<TagEntity> = emptyList(), tagIds: Set<Long> = emptySet(), onTag: (Long) -> Unit = {}, onNewTag: (() -> Unit)? = null,
) {
    var q by remember { mutableStateOf("") }
    androidx.compose.material3.ModalBottomSheet(
        onDismissRequest = onDismiss, containerColor = Ink.surface,
        sheetState = androidx.compose.material3.rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 24.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Category", style = T.titleS, color = Ink.text, modifier = Modifier.weight(1f))
                IconBtn("x", "Close", onDismiss, bg = Color.Transparent)
            }
            SearchField(q, { q = it }, "Search categories")
            val shown = cats.filter { q.isBlank() || it.name.contains(q.trim(), ignoreCase = true) }
            val cells = shown.map<CategoryEntity, CategoryEntity?> { it } + listOf(null)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                for (rowItems in cells.chunked(5)) Row(Modifier.fillMaxWidth()) {
                    for (c in rowItems) {
                        if (c == null) SquareCell("New", "plus", Ink.wealth, false, Modifier.weight(1f), dashed = true, onClick = onNew)
                        else SquareCell(c.name, c.icon, colorOf(c.color), c.id == selected, Modifier.weight(1f)) { onPick(c.id) }
                    }
                    repeat(5 - rowItems.size) { Spacer(Modifier.weight(1f)) }
                }
            }
            if (onNewTag != null) {
                Text("Tags", style = T.body, color = Ink.textSecondary)
                ChipFlow {
                    for (t in tags) Chip(t.name, t.id in tagIds, { onTag(t.id) }, colorOf(t.color))
                    Chip("New tag", false, onNewTag, leading = TrackitIcons.Plus)
                }
                PrimaryButton("Done", onDismiss)
            }
        }
    }
}

/** R5-8: which known payees fit what is typed. Starts-with first, then a word that starts with it, then anywhere. */
object PayeeMatch {
    private fun norm(s: String) = s.lowercase().filter { it.isLetterOrDigit() }
    fun find(typed: String, known: List<app.trackit.data.PayeeCount>, max: Int = 5): List<app.trackit.data.PayeeCount> {
        val q = norm(typed)
        if (q.isEmpty()) return emptyList()
        val ranked = known.mapNotNull { p ->
            val n = norm(p.name)
            if (n == q) return@mapNotNull null
            val words = p.name.lowercase().split(' ', '-', '_', '.', '@', '/').map(::norm)
            val rank = when { n.startsWith(q) -> 0; words.any { it.startsWith(q) } -> 1; n.contains(q) -> 2; else -> return@mapNotNull null }
            Triple(rank, p.n, p)
        }
        return ranked.sortedWith(compareBy<Triple<Int, Int, app.trackit.data.PayeeCount>> { it.first }.thenByDescending { it.second }).take(max).map { it.third }
    }
}

/** R5: words in a payee or category that point to money going into investments rather than being spent. */
object InvestHint {
    private val words = Regex("(?i)\\b(trad(e|ing)|demat|zerodha|kite|groww|upstox|angel ?one|dhan|stocks?|shares|mutual ?funds?|sip|invest(ment|ing)?|broker(age)?|ppf|nps|smallcase|coin)\\b")
    fun looksLikeInvesting(payee: String, category: String): Boolean = words.containsMatchIn(payee) || words.containsMatchIn(category)
}


/** R10-18: the full words of the bank message(s) an entry was made from. */
@Composable
fun SmsWordsDialog(list: List<app.trackit.data.SmsRecordEntity>, onDismiss: () -> Unit) {
    val fmt = java.time.format.DateTimeFormatter.ofPattern("d MMM yyyy, h:mm a", java.util.Locale.ENGLISH)
    androidx.compose.ui.window.Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier.clip(RoundedCornerShape(20.dp)).background(Ink.surfaceRaised).padding(20.dp).testTag("sms_words"),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(if (list.size > 1) "The bank messages" else "The bank message", style = T.titleS, color = Ink.text)
            if (list.isEmpty()) Text(OLDER_SMS, style = T.body, color = Ink.textSecondary, modifier = Modifier.testTag("sms_words_missing"))
            for (m in list) {
                val at = java.time.Instant.ofEpochMilli(m.receivedAt).atZone(java.time.ZoneId.systemDefault()).toLocalDateTime()
                Text(m.sender + " · " + at.format(fmt), style = T.label, color = Ink.textSecondary, modifier = Modifier.testTag("sms_words_from"))
                if (m.body.isBlank()) Text(OLDER_SMS, style = T.body, color = Ink.textSecondary, modifier = Modifier.testTag("sms_words_missing"))
                else androidx.compose.foundation.text.selection.SelectionContainer {
                    Text(m.body, style = T.body, color = Ink.text, modifier = Modifier.clip(RoundedCornerShape(12.dp)).background(Ink.surface).padding(12.dp).testTag("sms_words_body"))
                }
            }
            PrimaryButton("Close", onDismiss, Modifier.fillMaxWidth().testTag("sms_words_close"))
        }
    }
}

const val OLDER_SMS = "Message text not saved (added by an older version)."
