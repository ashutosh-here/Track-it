package app.trackit.ui.screen

import android.Manifest
import android.content.Context
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.trackit.core.model.CategoryKind
import app.trackit.core.model.Money
import app.trackit.core.model.TxnType
import app.trackit.core.sms.BankDirectory
import app.trackit.data.Bus
import app.trackit.data.CategoryEntity
import app.trackit.data.Repo
import app.trackit.data.ReviewChoice
import app.trackit.data.Settings
import app.trackit.data.SmsInbox
import app.trackit.data.SmsRecordEntity
import app.trackit.data.TagEntity
import app.trackit.sms.SmsAccess
import app.trackit.sms.SmsCatchUpWorker
import app.trackit.ui.component.BottomActions
import app.trackit.ui.component.CapsLabel
import app.trackit.ui.component.Chip
import app.trackit.ui.component.ChipFlow
import app.trackit.ui.component.Dot
import app.trackit.ui.component.EmptyNote
import app.trackit.ui.component.Fmt
import app.trackit.ui.component.InkCard
import app.trackit.ui.component.LetterAvatar
import app.trackit.ui.component.LinkButton
import app.trackit.ui.component.PickerDialog
import app.trackit.ui.component.PrimaryButton
import app.trackit.ui.component.ScreenFrame
import app.trackit.ui.component.SecondaryButton
import app.trackit.ui.component.TextAction
import app.trackit.ui.component.ToggleRow
import app.trackit.ui.component.TopBar
import app.trackit.ui.theme.Ink
import app.trackit.ui.theme.T
import app.trackit.ui.theme.TrackitIcons
import app.trackit.ui.theme.colorOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.YearMonth

// ---------------- Choosing senders (ON-2, SM-1) ----------------

data class SendersState(
    val granted: Boolean = false,
    val scanning: Boolean = false,
    val found: List<Pair<String, Int>> = emptyList(),
    val others: List<Pair<String, Int>> = emptyList(),
    val chosen: Set<String> = emptySet(),
    val autoConfirm: Boolean = false,
    val loaded: Boolean = false,
)

class SendersVm(private val repo: Repo, private val inbox: SmsInbox) : ViewModel() {
    private val _s = MutableStateFlow(SendersState())
    val state: StateFlow<SendersState> = _s

    init {
        viewModelScope.launch {
            val saved = repo.setting(Settings.SMS_SENDERS)?.split(',')?.filter { it.isNotBlank() }?.toSet()
            _s.update { it.copy(chosen = saved ?: emptySet(), autoConfirm = repo.setting(Settings.SMS_AUTO_CONFIRM) == "1", loaded = true) }
        }
    }

    /** Looks through the last six months of messages for banks (ON-2). */
    fun scan(ctx: Context) {
        if (!SmsAccess.granted(ctx)) { _s.update { it.copy(granted = false) }; return }
        _s.update { it.copy(granted = true, scanning = true) }
        viewModelScope.launch {
            val since = repo.clock.millis(repo.today().minusMonths(6).atStartOfDay())
            val msgs = withContext(Dispatchers.IO) { SmsAccess.readInbox(ctx, since).map { it.sender to it.body } }
            val found = withContext(Dispatchers.Default) { inbox.banksIn(msgs) }
            val others = withContext(Dispatchers.Default) { inbox.othersIn(msgs) }
            _s.update { s -> s.copy(scanning = false, found = found, others = others, chosen = if (s.chosen.isEmpty()) found.map { it.first }.toSet() else s.chosen) }
        }
    }

    fun toggle(key: String) = _s.update { it.copy(chosen = if (key in it.chosen) it.chosen - key else it.chosen + key) }
    fun setAuto(on: Boolean) = _s.update { it.copy(autoConfirm = on) }

    fun save(ctx: Context, onboarding: Boolean, done: () -> Unit) {
        val s = _s.value
        viewModelScope.launch {
            repo.putSetting(Settings.SMS_SENDERS, s.chosen.joinToString(","))
            repo.putSetting(Settings.SMS_ENABLED, if (s.chosen.isEmpty()) "0" else "1")
            repo.putSetting(Settings.SMS_AUTO_CONFIRM, if (s.autoConfirm) "1" else "0")
            if (repo.setting(Settings.SMS_SCAN_FROM) == null) {
                // Older history comes from the Axio import; SMS start with this month.
                repo.putSetting(Settings.SMS_SCAN_FROM, repo.clock.monthStart(YearMonth.from(repo.today())).toString())
            }
            if (s.chosen.isNotEmpty()) SmsCatchUpWorker.runNow(ctx)
            done()
        }
    }
}

@Composable
fun SendersRoute(vm: SendersVm, onboarding: Boolean, back: () -> Unit, next: () -> Unit) {
    val s by vm.state.collectAsStateWithLifecycle()
    val ctx = LocalContext.current
    val notify = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { vm.save(ctx, onboarding, next) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { vm.scan(ctx) }
    LaunchedEffect(Unit) { if (SmsAccess.granted(ctx)) vm.scan(ctx) }
    var all by remember { mutableStateOf(false) }
    val finish = {
        if (Build.VERSION.SDK_INT >= 33 && s.chosen.isNotEmpty()) notify.launch(Manifest.permission.POST_NOTIFICATIONS) else vm.save(ctx, onboarding, next)
    }
    ScreenFrame(
        top = { if (onboarding) StepHeader(1, back) else TopBar("Bank SMS", back) },
        bottom = {
            BottomActions {
                when {
                    !s.granted -> { PrimaryButton("Allow SMS access", { ask.launch(SmsAccess.permissions) }); if (onboarding) LinkButton("Skip, I will add things by hand", next) }
                    else -> {
                        PrimaryButton(
                            when (s.chosen.size) { 0 -> if (onboarding) "Continue without SMS" else "Save"; 1 -> "Continue with 1 bank"; else -> "Continue with ${s.chosen.size} banks" }.let { if (!onboarding && s.chosen.isNotEmpty()) "Save" else it },
                            finish,
                        )
                        if (onboarding) LinkButton("Skip, I will add things by hand", next)
                    }
                }
            }
        },
    ) {
        if (onboarding) Text("Pick up transactions from your bank SMS", style = T.display, color = Ink.text)
        Text("Works with every major Indian bank and card. Only messages from the senders you choose are read, on this phone.", style = T.body, color = Ink.textSecondary)
        ChipFlow { for (k in listOf("Bank accounts", "Credit cards", "Debit cards", "UPI", "Wallets", "Auto-debits", "Subscriptions")) Text(k, style = T.label, color = Ink.textSecondary, modifier = Modifier.clip(RoundedCornerShape(12.dp)).border(1.dp, Ink.outline, RoundedCornerShape(12.dp)).padding(horizontal = 12.dp, vertical = 7.dp)) }
        if (s.granted) {
            CapsLabel(if (s.scanning) "Looking through your messages…" else "Found in your messages", Modifier.padding(top = 8.dp))
            if (!s.scanning && s.found.isEmpty()) EmptyNote("No bank messages found yet. Pick your banks below.")
            val keys = (s.found.map { it.first } + s.chosen.filter { c -> s.found.none { it.first == c } && s.others.none { it.first == c } }).distinct()
            keys.chunked(2).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    for (k in row) BankTile(k, s.found.firstOrNull { it.first == k }?.second, k in s.chosen, Modifier.weight(1f)) { vm.toggle(k) }
                    if (row.size == 1) Spacer(Modifier.weight(1f))
                }
            }
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).border(1.dp, Ink.outlineStrong, RoundedCornerShape(16.dp))
                    .clickable(role = Role.Button) { all = true }.padding(16.dp),
                horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(TrackitIcons.Search, null, tint = Ink.textSecondary, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(10.dp))
                Text("All banks, cards and wallets", style = T.body, color = Ink.textSecondary)
            }
            if (s.others.isNotEmpty()) {
                var showOthers by remember { mutableStateOf(false) }
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(role = Role.Button) { showOthers = !showOthers }.padding(vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("Other senders (${s.others.size})", style = T.bodyM, color = Ink.text)
                        Text("Not banks, like shops, apps or brokers. Off unless you pick one.", style = T.small, color = Ink.textMuted)
                    }
                    Text(if (showOthers) "Hide" else "Show", style = T.labelM, color = Ink.wealth)
                }
                if (showOthers) s.others.chunked(2).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        for ((k, n) in row) BankTile(k, n, k in s.chosen, Modifier.weight(1f)) { vm.toggle(k) }
                        if (row.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            }
            if (!onboarding) ToggleRow("Confirm known payees by themselves", "Skips review when the category is already learned", s.autoConfirm, vm::setAuto)
        }
        Spacer(Modifier.height(12.dp))
    }
    if (all) {
        val names = BankDirectory.all.map { it.short }.sorted()
        PickerDialog("Add a bank", names, { (if (it in s.chosen) "✓  " else "") + it }, { vm.toggle(it) ; all = false }, { all = false })
    }
}

@Composable
private fun BankTile(name: String, count: Int?, on: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    Row(
        modifier.heightIn(min = 56.dp).clip(shape).background(if (on) Ink.wealthTint else Ink.bg)
            .border(1.dp, if (on) Ink.wealth else Ink.outline, shape).clickable(role = Role.Checkbox, onClick = onClick).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(name, style = T.bodyM, color = if (on) Ink.text else Ink.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            count?.let { Text(if (it == 1) "1 message" else "$it messages", style = T.small, color = Ink.textMuted) }
        }
        if (on) Icon(TrackitIcons.Check, null, tint = Ink.wealth, modifier = Modifier.size(18.dp))
    }
}

// ---------------- Review queue (SM-6) ----------------

data class ReviewItem(
    val rec: SmsRecordEntity,
    val type: TxnType,
    val categoryId: Long?,
    val tagIds: Set<Long>,
    val accountLabel: String,
    val transferLabel: String?,
    val recurringName: String?,
    val subscription: Boolean,
    /** "Is this a move between your accounts?" (SM-12). */
    val question: Boolean = false,
    /** The other message of a possible transfer, shown with this one (R2-23). */
    val pairBody: String? = null,
    val pairLabel: String? = null,
)

data class ReviewState(
    val items: List<ReviewItem> = emptyList(),
    val categories: List<CategoryEntity> = emptyList(),
    val tags: List<TagEntity> = emptyList(),
    val loaded: Boolean = false,
    /** Repeating items set to wait for a look (RC-2). */
    val due: List<app.trackit.data.DueItem> = emptyList(),
)

class ReviewVm(private val repo: Repo, private val inbox: SmsInbox, private val bus: Bus) : ViewModel() {
    /** Changes made on the screen before confirming, by SMS id. */
    private val edits = MutableStateFlow<Map<Long, Pair<Long?, Set<Long>>>>(emptyMap())

    val state: StateFlow<ReviewState> = combine(inbox.observePending(), repo.observeCategories(), repo.observeTags(), repo.observeAccounts(), combine(repo.observeRecurring(), edits, repo.observeDueToReview()) { r, e, d -> Triple(r, e, d) }) { pending, cats, tags, accs, (rec, ed, due) ->
        ReviewState(
            items = pending.filter { r -> r.id !in pending.mapNotNull { q -> q.pairSmsId.takeIf { q.linkType != null && !q.linkSure } }.toSet() }.map { r ->
                val acc = accs.firstOrNull { a -> r.last4 != null && a.last4 == r.last4 && a.bank.equals(r.bank, true) } ?: accs.firstOrNull { a -> r.last4 == null && a.bank.equals(r.bank, true) }
                val to = r.suggestedTransferAccountId?.let { id -> accs.firstOrNull { it.id == id } }
                val e = ed[r.id]
                ReviewItem(
                    rec = r,
                    type = r.type ?: TxnType.EXPENSE,
                    categoryId = e?.first ?: r.suggestedCategoryId,
                    tagIds = e?.second ?: inbox.suggestedTags(r),
                    accountLabel = acc?.let(Lookups::accountName) ?: listOfNotNull(r.bank, r.last4?.let { "··$it" }).joinToString(" "),
                    transferLabel = to?.let(Lookups::accountName),
                    recurringName = r.suggestedRecurringId?.let { id -> rec.firstOrNull { it.rule.id == id }?.rule?.name },
                    subscription = r.instrument == "AUTO_DEBIT" && r.suggestedRecurringId == null,
                    question = r.linkType != null && !r.linkSure,
                    pairBody = r.pairSmsId?.let { pid -> pending.firstOrNull { it.id == pid }?.body },
                    pairLabel = r.pairSmsId?.let { pid -> pending.firstOrNull { it.id == pid } }?.let { q -> listOfNotNull(q.bank, q.last4).joinToString(" ") },
                )
            },
            categories = cats.filter { !it.archived }, tags = tags, loaded = true, due = due,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ReviewState())

    fun setCategory(id: Long, cat: Long?) = edits.update { it + (id to (cat to (it[id]?.second ?: state.value.items.firstOrNull { i -> i.rec.id == id }?.tagIds ?: emptySet()))) }

    fun confirm(i: ReviewItem, asTransfer: Boolean = false) {
        viewModelScope.launch {
            inbox.confirm(i.rec.id, ReviewChoice(
                type = if (asTransfer) TxnType.TRANSFER else i.type,
                categoryId = i.categoryId, tagIds = i.tagIds, payee = i.rec.payee ?: "",
                toAccountId = if (asTransfer) i.rec.suggestedTransferAccountId else null,
            ))
        }
    }

    /** Confirms, then opens a new repeating item made from it (RC-7). */
    fun trackMonthly(i: ReviewItem, go: (String) -> Unit) {
        viewModelScope.launch {
            val tid = inbox.confirm(i.rec.id, ReviewChoice(i.type, i.categoryId, i.tagIds, i.rec.payee ?: "")) ?: return@launch
            go(Routes.recurringEdit(fromTxn = tid))
        }
    }

    fun answer(i: ReviewItem, yes: Boolean) {
        viewModelScope.launch {
            inbox.answer(i.rec.id, yes)
            bus.say(if (yes) "Saved as a transfer. I'll remember these accounts." else "Kept apart. I won't ask about these accounts again.")
        }
    }

    fun postDue(d: app.trackit.data.DueItem) {
        viewModelScope.launch { if (repo.postDue(d.recurringId, d.due)) bus.say("${d.name} posted") }
    }

    fun skipDue(d: app.trackit.data.DueItem) {
        viewModelScope.launch { repo.skipDue(d.recurringId, d.due); bus.say("Skipped ${d.name} for this time") }
    }

    fun dismiss(i: ReviewItem) {
        viewModelScope.launch {
            inbox.dismiss(i.rec.id)
            bus.say("Removed from review") { inbox.restore(i.rec.id) }
        }
    }

    fun confirmAll() {
        viewModelScope.launch {
            val n = inbox.confirmAll()
            bus.say(if (n == 1) "1 transaction confirmed" else "$n transactions confirmed")
        }
    }
}

@Composable
fun ReviewRoute(vm: ReviewVm, back: () -> Unit, go: (String) -> Unit) {
    val s by vm.state.collectAsStateWithLifecycle()
    var pick by remember { mutableStateOf<ReviewItem?>(null) }
    ScreenFrame(top = { TopBar("", back) { if (s.items.size > 1) TextAction("Confirm all", vm::confirmAll, Ink.wealth) } }) {
        val n = s.items.size + s.due.size
        Text(when (n) { 0 -> "All checked"; 1 -> "1 new transaction"; else -> "$n new transactions" }, style = T.display, color = Ink.text)
        Text(if (n == 0) "Nothing to check. New bank SMS show up here." else if (s.items.isEmpty()) "Repeating items waiting for a look." else "From your bank SMS. Confirm or fix each.", style = T.body, color = Ink.textSecondary)
        for (d in s.due) DueCard(d, { vm.postDue(d) }, { vm.skipDue(d) })
        for (i in s.items) ReviewCard(i, s.categories, s, { pick = i }, { vm.confirm(i) }, { vm.confirm(i, asTransfer = true) }, { vm.trackMonthly(i, go) }, { vm.dismiss(i) }, { yes -> vm.answer(i, yes) })
        Spacer(Modifier.height(16.dp))
    }
    pick?.let { i ->
        val kind = if (i.type == TxnType.INCOME || i.type == TxnType.REFUND) CategoryKind.INCOME else CategoryKind.SPEND
        val options = s.categories.filter { it.kind == kind || i.type == TxnType.REFUND }
        PickerDialog("Category", options, { it.name }, { c -> vm.setCategory(i.rec.id, c.id); pick = null }, { pick = null })
    }
}

@Composable
private fun DueCard(d: app.trackit.data.DueItem, post: () -> Unit, skip: () -> Unit) {
    val today = java.time.LocalDate.now()
    InkCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(d.name, style = T.bodyM, color = Ink.text)
                Text("Repeating · due ${Fmt.date(d.due, today).let { if (it == "Today" || it == "Yesterday") it.lowercase() else it }}", style = T.small, color = Ink.textMuted)
            }
            Text(app.trackit.core.format.Rupees.format(d.amount), style = T.amountS, color = if (d.kind == app.trackit.data.RecurringKind.INCOME) Ink.wealth else Ink.text)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            SecondaryButton("Skip this time", skip, Modifier.weight(1f))
            PrimaryButton("Post it", post, Modifier.weight(1f))
        }
    }
}

@Composable
private fun ReviewCard(
    i: ReviewItem, cats: List<CategoryEntity>, s: ReviewState,
    pickCategory: () -> Unit, confirm: () -> Unit, transfer: () -> Unit, track: () -> Unit, dismiss: () -> Unit, answer: (Boolean) -> Unit,
) {
    val r = i.rec
    val credit = i.type == TxnType.INCOME || i.type == TxnType.REFUND
    InkCard(padding = PaddingValues(16.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                LetterAvatar(r.payee ?: "?", if (credit) Ink.wealth else Ink.spend)
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(r.payee ?: "Unknown", style = T.bodyM, color = Ink.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    val what = when {
                        i.recurringName != null -> "${i.recurringName} · ${i.accountLabel}"
                        i.subscription -> "Auto-debit · ${i.accountLabel}"
                        i.type == TxnType.REFUND -> "Refund · ${i.accountLabel}"
                        credit -> "Credit · ${i.accountLabel}"
                        else -> i.accountLabel
                    }
                    Text("$what · ${Fmt.time(r.receivedAt.let { java.time.Instant.ofEpochMilli(it).atZone(java.time.ZoneId.systemDefault()).toLocalDateTime() })}", style = T.label, color = Ink.textMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Text((if (credit) "+" else "") + app.trackit.core.format.Rupees.format(Money(r.amountPaise ?: 0)), style = T.amount, color = if (credit) Ink.wealth else Ink.text)
            }
            SmsBody(r.body, if (i.question) i.accountLabel else null)
            if (i.question && i.pairBody != null) SmsBody(i.pairBody, i.pairLabel ?: i.transferLabel)
            if (i.question) {
                Column(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Ink.surfaceRaised).padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    val other = i.transferLabel?.let { "your $it" } ?: "another account of yours"
                    Text(
                        if (i.type == TxnType.EXPENSE) "The same amount reached $other soon after. Is this a transfer between your accounts?"
                        else "The same amount left $other just before. Is this a transfer between your accounts?",
                        style = T.body, color = Ink.text,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        SecondaryButton("No, keep separate", { answer(false) }, Modifier.weight(1f))
                        PrimaryButton("Yes, it's a transfer", { answer(true) }, Modifier.weight(1f))
                    }
                    Text("Your answer is remembered for these two accounts.", style = T.label, color = Ink.textMuted)
                }
                Row { Spacer(Modifier.weight(1f)); TextAction("Not a transaction", dismiss, Ink.textMuted) }
                return@Column
            }
            if (i.transferLabel != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(TrackitIcons.Transfer, null, tint = Ink.textSecondary, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(10.dp))
                    Text(if (i.type == TxnType.EXPENSE) "Moved to your ${i.transferLabel}" else "Moved from your ${i.transferLabel}", style = T.body, color = Ink.textSecondary, modifier = Modifier.weight(1f))
                    ActionPill("Transfer", TrackitIcons.Check, transfer)
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                val c = cats.firstOrNull { it.id == i.categoryId }
                Row(
                    Modifier.weight(1f).heightIn(min = 48.dp).clip(RoundedCornerShape(14.dp)).border(1.dp, Ink.outlineStrong, RoundedCornerShape(14.dp))
                        .clickable(role = Role.Button, onClick = pickCategory).padding(horizontal = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (c != null) { Dot(colorOf(c.color)); Spacer(Modifier.width(10.dp)) }
                    Text(c?.name ?: "Pick a category", style = T.body, color = if (c == null) Ink.textMuted else Ink.text, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Icon(TrackitIcons.ChevronRight, null, tint = Ink.textMuted, modifier = Modifier.size(16.dp))
                }
                if (i.subscription) ActionPill("Track monthly", TrackitIcons.Repeat, track) else ActionPill("Confirm", TrackitIcons.Check, confirm)
            }
            if (i.tagIds.isNotEmpty()) ChipFlow { for (t in s.tags.filter { it.id in i.tagIds }) app.trackit.ui.component.TagPill(t.name, colorOf(t.color)) }
            Row {
                if (i.subscription) TextAction("Just confirm", confirm, Ink.textSecondary)
                Spacer(Modifier.weight(1f))
                TextAction("Not a transaction", dismiss, Ink.textMuted)
            }
        }
    }
}

/** The bank's message; tap to see all of it (R2-22). */
@Composable
private fun SmsBody(body: String, label: String?) {
    var open by remember { mutableStateOf(false) }
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(Ink.bg)
            .clickable(role = Role.Button, onClickLabel = if (open) "Show less" else "Show the full message") { open = !open }
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (label != null) Text(label, style = T.small, color = Ink.textMuted)
        Text(
            if (open) body.trim() else body.replace(Regex("\\s+"), " "), style = T.mono, color = Ink.textSecondary,
            maxLines = if (open) Int.MAX_VALUE else 2, overflow = TextOverflow.Ellipsis,
        )
        if (!open) Text("Tap to see the full message", style = T.small, color = Ink.textMuted)
    }
}

@Composable
private fun ActionPill(text: String, icon: androidx.compose.ui.graphics.vector.ImageVector, onClick: () -> Unit) {
    Row(
        Modifier.heightIn(min = 48.dp).clip(RoundedCornerShape(14.dp)).background(Ink.wealthTint).clickable(role = Role.Button, onClick = onClick).padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = Ink.wealth, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(text, style = T.bodyM, color = Ink.wealth)
    }
}
