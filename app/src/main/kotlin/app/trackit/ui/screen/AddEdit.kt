package app.trackit.ui.screen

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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
) {
    val isEdit get() = form.id != 0L
    val amount: Money? get() = Money.parsePositive(form.amount)
    val canSave: Boolean get() = amount != null && (form.type == TxnType.TRANSFER || form.categoryId != null)
}

/** Add and Edit (TX-2, TX-3, TX-4, CT-6, AC-4). */
class AddVm(private val repo: Repo, private val bus: Bus, type: String, id: Long, repeat: Boolean) : ViewModel() {
    private val clock = repo.clock
    private val form = MutableStateFlow(
        AddForm(type = runCatching { TxnType.valueOf(type) }.getOrDefault(TxnType.EXPENSE), at = clock.now().withSecond(0).withNano(0), repeat = repeat, loaded = id == 0L),
    )
    private val error = MutableStateFlow<String?>(null)
    val done = MutableStateFlow(false)
    private var suggestJob: Job? = null

    init {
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
        form, repo.observeCategories(), repo.observeTags(), combine(repo.observeTagSuggestions(), repo.observeAccounts()) { s, a -> s to a }, error,
    ) { f, cats, tags, (sugg, accounts), err ->
        if (!f.loaded) return@combine null
        val kind = if (f.type == TxnType.INCOME) CategoryKind.INCOME else CategoryKind.SPEND
        val suggested = sugg.filter { it.categoryId == f.categoryId }.map { it.tagId }.toSet()
        val orderedTags = tags.sortedWith(compareByDescending<TagEntity> { it.id in suggested })
        AddState(f, cats.filter { it.kind == kind || it.id == f.categoryId }, orderedTags, suggested, accounts, clock.today(), err)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun setType(t: TxnType) = form.update {
        val keepCat = t != TxnType.TRANSFER && ((t == TxnType.INCOME) == (it.type == TxnType.INCOME))
        it.copy(type = t, categoryId = if (keepCat) it.categoryId else null, countsInCap = t == TxnType.EXPENSE)
    }
    fun setAmount(a: String) = form.update { it.copy(amount = IndianGrouping.clean(a)) }
    fun clear() = form.update { AddForm(type = it.type, at = clock.now().withSecond(0).withNano(0)) }
    fun setNote(n: String) = form.update { it.copy(note = n) }
    fun setAt(t: LocalDateTime) = form.update { it.copy(at = t) }
    fun setAccount(id: Long?) = form.update { it.copy(accountId = id) }
    fun setToAccount(id: Long?) = form.update { it.copy(toAccountId = id) }
    fun setCounts(b: Boolean) = form.update { it.copy(countsInCap = b) }
    fun setRepeat(b: Boolean) = form.update { it.copy(repeat = b) }
    fun pickCategory(id: Long) = form.update { it.copy(categoryId = if (it.categoryId == id) null else id, userPicked = true, auto = false) }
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
        if (f.type != TxnType.TRANSFER && f.categoryId == null) { error.value = "Pick a category."; return@launch }
        var recurringId = f.recurringId
        var due = f.recurringDue
        if (f.repeat && recurringId == null) {
            val kind = when (f.type) { TxnType.INCOME -> RecurringKind.INCOME; TxnType.TRANSFER -> RecurringKind.INVESTMENT; else -> RecurringKind.BILL }
            recurringId = repo.saveRecurring(
                RecurringEntity(
                    name = f.payee.ifBlank { "Repeating item" }, kind = kind, amountPaise = amount.paise, categoryId = f.categoryId,
                    accountId = f.accountId, dayOfMonth = f.at.dayOfMonth, startDate = f.at.toLocalDate().toString(), note = f.note,
                    matchText = app.trackit.core.categorise.PayeeKeys.normaliseName(f.payee) ?: "",
                ),
                f.tagIds,
            )
            due = f.at.toLocalDate().toString()
        }
        repo.saveTxn(
            TxnDraft(
                id = f.id, type = f.type, amount = amount, at = f.at, payee = f.payee, accountId = f.accountId,
                toAccountId = if (f.type == TxnType.TRANSFER) f.toAccountId else null,
                categoryId = f.categoryId, tagIds = f.tagIds, note = f.note, countsInCap = f.countsInCap,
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
}

@Composable
fun AddRoute(vm: AddVm, back: () -> Unit, go: (String) -> Unit) {
    val s by vm.state.collectAsStateWithLifecycle()
    val done by vm.done.collectAsStateWithLifecycle()
    if (done) { androidx.compose.runtime.LaunchedEffect(Unit) { back() }; return }
    s?.let { AddScreen(it, vm, back, go) }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddScreen(s: AddState, vm: AddVm, back: () -> Unit, go: (String) -> Unit) {
    val f = s.form
    var pickDate by remember { mutableStateOf(false) }
    var pickTime by remember { mutableStateOf(false) }
    var pickAccount by rememberSaveable { mutableStateOf(0) }
    var addAccount by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    val types = if (f.type == TxnType.REFUND) listOf(TxnType.EXPENSE, TxnType.INCOME, TxnType.TRANSFER, TxnType.REFUND) else listOf(TxnType.EXPENSE, TxnType.INCOME, TxnType.TRANSFER)
    val saveLabel = when {
        s.isEdit -> "Save"
        f.type == TxnType.INCOME -> "Save income"
        f.type == TxnType.TRANSFER -> "Save transfer"
        else -> "Save expense"
    }
    ScreenFrame(
        top = {
            TopBar(if (s.isEdit) "Edit transaction" else "Add", back) {
                if (!s.isEdit) TextAction("Clear", vm::clear)
            }
        },
        bottom = {
            BottomActions {
                if (s.isEdit) Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    SecondaryButton("Delete", { confirmDelete = true }, Modifier.weight(1f))
                    PrimaryButton(saveLabel, vm::save, Modifier.weight(1.4f), enabled = s.canSave)
                } else PrimaryButton(saveLabel, vm::save, enabled = s.canSave)
            }
        },
    ) {
        Segmented(types.map { it.label() }, types.indexOf(f.type).coerceAtLeast(0), { vm.setType(types[it]) })
        Column(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("₹", style = T.amountXL, color = if (f.amount.isEmpty()) Ink.textMuted else Ink.text)
                BasicTextField(
                    value = f.amount, onValueChange = vm::setAmount, singleLine = true,
                    textStyle = T.amountXL.copy(color = Ink.text, textAlign = TextAlign.Start),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    visualTransformation = IndianGrouping,
                    cursorBrush = SolidColor(Ink.wealth),
                    modifier = Modifier.width(androidx.compose.foundation.layout.IntrinsicSize.Min).widthIn(min = 32.dp).semantics { contentDescription = "Amount" },
                    decorationBox = { inner ->
                        androidx.compose.foundation.layout.Box {
                            if (f.amount.isEmpty()) Text("0", style = T.amountXL, color = Ink.textMuted)
                            inner()
                        }
                    },
                )
            }
            BasicTextField(
                value = f.payee, onValueChange = vm::setPayee, singleLine = true,
                textStyle = T.body.copy(color = Ink.textSecondary, textAlign = TextAlign.Center, fontSize = 17.sp),
                cursorBrush = SolidColor(Ink.wealth),
                modifier = Modifier.fillMaxWidth().padding(top = 6.dp).semantics { contentDescription = "Payee" },
                decorationBox = { inner ->
                    androidx.compose.foundation.layout.Box(contentAlignment = Alignment.Center) {
                        if (f.payee.isEmpty()) Text(
                            when (f.type) { TxnType.INCOME -> "Received from, e.g. salary"; TxnType.TRANSFER -> "What for, e.g. to savings"; else -> "Paid to, e.g. D-Mart" },
                            style = T.body.copy(fontSize = 17.sp), color = Ink.textMuted, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth(),
                        )
                        inner()
                    }
                },
            )
        }
        if (f.type != TxnType.TRANSFER) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CapsLabel("Category", Modifier.weight(1f))
                if (f.auto) Text("auto", style = T.small, color = Ink.wealth, modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(Ink.wealthTint).padding(horizontal = 6.dp, vertical = 2.dp))
            }
            ChipFlow {
                for (c in s.categories) Chip(c.name, c.id == f.categoryId, { vm.pickCategory(c.id) }, colorOf(c.color))
                Chip("+ New", false, { go(Routes.newItem("category")) })
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                CapsLabel("Tags", Modifier.weight(1f))
                Text("Pick any number", style = T.small, color = Ink.textMuted)
            }
            ChipFlow {
                for (t in s.tags) Chip(t.name, t.id in f.tagIds, { vm.toggleTag(t.id) }, colorOf(t.color))
                Chip("+ New tag", false, { go(Routes.newItem("tag")) })
            }
        }
        InkCard(padding = androidx.compose.foundation.layout.PaddingValues(0.dp)) {
            Column {
                FieldRow(TrackitIcons.Clock, "When", Fmt.dateTime(f.at, s.today), { pickDate = true })
                Divider(Modifier.padding(horizontal = 16.dp))
                val accLabel = s.accounts.firstOrNull { it.id == f.accountId }?.let(Lookups::accountName) ?: "Choose"
                FieldRow(TrackitIcons.Bank, if (f.type == TxnType.INCOME) "Into" else if (f.type == TxnType.TRANSFER) "From" else "Paid from", accLabel, { pickAccount = 1 },
                    valueColor = if (f.accountId == null) Ink.textMuted else Ink.text)
                if (f.type == TxnType.TRANSFER) {
                    Divider(Modifier.padding(horizontal = 16.dp))
                    val toLabel = s.accounts.firstOrNull { it.id == f.toAccountId }?.let(Lookups::accountName) ?: "Choose"
                    FieldRow(TrackitIcons.Transfer, "To", toLabel, { pickAccount = 2 }, valueColor = if (f.toAccountId == null) Ink.textMuted else Ink.text)
                }
                Divider(Modifier.padding(horizontal = 16.dp))
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.Top) {
                    Icon(TrackitIcons.Note, null, tint = Ink.textMuted, modifier = Modifier.padding(top = 1.dp).width(20.dp))
                    Spacer(Modifier.width(12.dp))
                    Text("Note", style = T.body, color = Ink.textSecondary, modifier = Modifier.width(96.dp))
                    Spacer(Modifier.width(12.dp))
                    BasicTextField(
                        value = f.note, onValueChange = vm::setNote, textStyle = T.body.copy(color = Ink.text), cursorBrush = SolidColor(Ink.wealth),
                        modifier = Modifier.weight(1f).semantics { contentDescription = "Note" },
                        decorationBox = { inner -> androidx.compose.foundation.layout.Box { if (f.note.isEmpty()) Text("Optional", style = T.body, color = Ink.textMuted); inner() } },
                    )
                }
            }
        }
        if (f.type == TxnType.EXPENSE) ToggleRow("Count in my spending cap", "Turn off for one-off costs", f.countsInCap, vm::setCounts)
        if (f.recurringId == null) ToggleRow(
            "Repeat this every month",
            if (f.repeat) "On the ${ordinal(f.at.dayOfMonth)} of each month, posted by itself" else null,
            f.repeat, vm::setRepeat,
        ) else Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 8.dp)) {
            Icon(TrackitIcons.Repeat, null, tint = Ink.textMuted, modifier = Modifier.width(20.dp))
            Spacer(Modifier.width(12.dp))
            Text("Posted by a repeating item", style = T.body, color = Ink.textSecondary, modifier = Modifier.weight(1f))
            TextAction("Open", { go(Routes.recurringEdit(id = f.recurringId)) }, Ink.wealth)
        }
        if (f.source != TxnSource.MANUAL) Text(
            when (f.source) { TxnSource.SMS -> "From a bank SMS"; TxnSource.IMPORT -> "Imported from Axio"; TxnSource.RECURRING -> "Posted automatically"; else -> "" },
            style = T.small, color = Ink.textMuted,
        )
        s.error?.let { Text(it, style = T.label, color = Ink.warning) }
        Spacer(Modifier.height(8.dp))
    }

    if (pickDate) {
        val zone = ZoneOffset.UTC
        val st = rememberDatePickerState(initialSelectedDateMillis = f.at.toLocalDate().atStartOfDay(zone).toInstant().toEpochMilli())
        DatePickerDialog(
            onDismissRequest = { pickDate = false },
            confirmButton = {
                TextButton({
                    st.selectedDateMillis?.let { ms -> vm.setAt(LocalDateTime.of(java.time.Instant.ofEpochMilli(ms).atZone(zone).toLocalDate(), f.at.toLocalTime())) }
                    pickDate = false; pickTime = true
                }) { Text("Next", color = Ink.wealth) }
            },
            dismissButton = { TextButton({ pickDate = false }) { Text("Cancel", color = Ink.textSecondary) } },
            colors = DatePickerDefaults.colors(containerColor = Ink.surfaceRaised),
        ) { DatePicker(st, colors = DatePickerDefaults.colors(containerColor = Ink.surfaceRaised, selectedDayContainerColor = Ink.wealth, selectedDayContentColor = Ink.onWealth, todayDateBorderColor = Ink.wealth, todayContentColor = Ink.wealth)) }
    }
    if (pickTime) {
        val st = rememberTimePickerState(f.at.hour, f.at.minute, is24Hour = false)
        Dialog(onDismissRequest = { pickTime = false }) {
            Column(Modifier.clip(RoundedCornerShape(20.dp)).background(Ink.surfaceRaised).padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("Time", style = T.bar, color = Ink.text, modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp))
                TimePicker(st, colors = TimePickerDefaults.colors(
                    clockDialColor = Ink.surface, selectorColor = Ink.wealth, timeSelectorSelectedContainerColor = Ink.wealthTint,
                    timeSelectorSelectedContentColor = Ink.wealth, periodSelectorSelectedContainerColor = Ink.wealthTint, periodSelectorSelectedContentColor = Ink.wealth,
                ))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton({ pickTime = false }) { Text("Cancel", color = Ink.textSecondary) }
                    TextButton({ vm.setAt(LocalDateTime.of(f.at.toLocalDate(), LocalTime.of(st.hour, st.minute))); pickTime = false }) { Text("Done", color = Ink.wealth) }
                }
            }
        }
    }
    if (pickAccount != 0) {
        val options: List<AccountEntity?> = listOf<AccountEntity?>(null) + s.accounts
        PickerDialog(
            title = if (pickAccount == 2) "To account" else "Account",
            options = options,
            label = { it?.let(Lookups::accountName) ?: "None" },
            onPick = { if (pickAccount == 2) vm.setToAccount(it?.id) else vm.setAccount(it?.id); pickAccount = 0 },
            onDismiss = { pickAccount = 0 },
            extra = {
                Text("+ Add an account", style = T.bodyM, color = Ink.wealth, modifier = Modifier.fillMaxWidth().clickable(role = Role.Button) { pickAccount = 0; addAccount = true }.padding(horizontal = 20.dp, vertical = 14.dp))
            },
        )
    }
    if (addAccount) AddAccountDialog(onDismiss = { addAccount = false }) { n, k, l -> vm.addAccount(n, k, l); addAccount = false }
    if (confirmDelete) ConfirmDialog("Delete this transaction?", "You can undo this for a few seconds.", "Delete", { confirmDelete = false; vm.delete() }, { confirmDelete = false }, danger = true)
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
