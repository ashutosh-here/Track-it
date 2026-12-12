package app.trackit.ui.screen

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.trackit.core.model.AccountKind
import app.trackit.data.AccountEntity
import app.trackit.data.AccountUse
import app.trackit.data.Repo
import app.trackit.data.accountCounts
import app.trackit.data.accountLastSeen
import app.trackit.data.accountUse
import app.trackit.data.deleteAccount
import app.trackit.data.importedCounts
import app.trackit.data.isCard
import app.trackit.data.likelySame
import app.trackit.data.markNotSame
import app.trackit.data.mergeInto
import app.trackit.data.notSamePairs
import app.trackit.data.pairKey
import app.trackit.data.saveAccount
import app.trackit.data.shown
import app.trackit.ui.component.*
import app.trackit.ui.theme.AppIcons
import app.trackit.ui.theme.Ink
import app.trackit.ui.theme.T
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate

/** A possible duplicate (R3-8): [other] may be the same account as [main]. */
data class DupPair(val main: AccountEntity, val other: AccountEntity, val otherCount: Int, val allImported: Boolean)

data class AccountsState(
    val accounts: List<AccountEntity>,
    val counts: Map<Long, Int>,
    val seen: Map<Long, LocalDate>,
    val dups: List<DupPair>,
    val today: LocalDate,
)

/** Settings › Accounts (R3-21, R3-22, R3-23, R3-45): grouped accounts, possible duplicates, add. */
@OptIn(ExperimentalCoroutinesApi::class)
class AccountsVm(val repo: Repo) : ViewModel() {
    val state: StateFlow<AccountsState?> = combine(repo.observeAccounts(), repo.observeSettings()) { a, s -> a to s }.mapLatest { (all, settings) ->
        val counts = repo.accountCounts()
        val imported = repo.importedCounts()
        val skip = notSamePairs(settings)
        val dups = repo.likelySame().filter { (a, b) -> pairKey(a.id, b.id) !in skip }.map { (a, b) ->
            val n = counts[b.id] ?: 0
            DupPair(a, b, n, n > 0 && (imported[b.id] ?: 0) == n)
        }
        AccountsState(all.filter { !it.archived }, counts, repo.accountLastSeen(), dups, repo.today())
    }.flowOn(kotlinx.coroutines.Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun notSame(p: DupPair) = viewModelScope.launch { repo.markNotSame(p.main.id, p.other.id) }
    fun add(name: String, kind: AccountKind, last4: String?) = viewModelScope.launch {
        repo.saveAccount(AccountEntity(name = name, bank = name, kind = kind, last4 = last4))
    }
}

/** "SBI 6630" for a name read from SMS; for an alias, the full original name, shown only here (R3-23). */
private fun original(a: AccountEntity): String? = a.origName?.let { o -> if (a.last4 != null && !o.contains(a.last4)) "$o ${a.last4}" else o }

private fun kindWord(k: AccountKind) = when (k.shown()) {
    AccountKind.CREDIT_CARD -> "Credit card"
    AccountKind.WALLET -> "Wallet"
    AccountKind.CASH -> "Cash"
    else -> "Bank account"
}

@Composable
fun AccountsRoute(vm: AccountsVm, go: (String) -> Unit, back: () -> Unit) {
    val s by vm.state.collectAsStateWithLifecycle()
    var adding by remember { mutableStateOf(false) }
    var merging by remember { mutableStateOf<DupPair?>(null) }
    ScreenFrame(top = { Bar3("Accounts", back, over = "Settings") { IconBtn("plus", "Add an account", { adding = true }) } }) {
        val st = s ?: return@ScreenFrame
        st.dups.firstOrNull()?.let { d ->
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).border(BorderStroke(1.dp, Ink.tint(Ink.warning, 0.5f)), RoundedCornerShape(20.dp))
                    .padding(16.dp).testTag("dup_card"),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Icon(AppIcons.get("info"), null, tint = Ink.warning, modifier = Modifier.size(20.dp))
                    val n = st.dups.size
                    Text(if (n == 1) "1 might be a duplicate" else "$n might be duplicates", style = T.bodyM, color = Ink.text)
                }
                val tx = if (d.otherCount == 1) "1 transaction" else "${d.otherCount} transactions"
                Text(
                    "${Lookups.accountName(d.other)} has $tx" + (if (d.allImported) ", all from the import" else "") + ". It may be your ${Lookups.accountName(d.main)}.",
                    style = T.label, color = Ink.textSecondary,
                )
                ButtonPair("Not the same", { vm.notSame(d) }, "Merge", { merging = d })
            }
        }
        val dupOf = st.dups.associate { it.other.id to it.main }
        val groups = listOf(
            "Bank accounts" to st.accounts.filter { it.kind.shown() == AccountKind.BANK },
            "Credit cards" to st.accounts.filter { it.kind.isCard() },
            "Wallets and cash" to st.accounts.filter { it.kind == AccountKind.WALLET || it.kind == AccountKind.CASH },
        )
        for ((title, list) in groups) {
            if (list.isEmpty()) continue
            Caption(title)
            RowsCard(Modifier.testTag("accounts_" + title.substringBefore(' ').lowercase())) {
                RowsOf(list.sortedByDescending { st.counts[it.id] ?: 0 }) { a ->
                    val n = st.counts[a.id] ?: 0
                    val txt = if (n == 1) "1 transaction" else "%,d transactions".format(n)
                    val dup = dupOf[a.id]
                    val sub = when {
                        a.kind == AccountKind.CASH -> "Wallet you set by hand"
                        dup != null -> "Maybe the same as ${Lookups.accountName(dup)} · $n"
                        original(a) != null -> "${original(a)} · $txt"
                        else -> txt + (st.seen[a.id]?.let { " · seen ${Fmt.short(it)}" } ?: "")
                    }
                    Row3(
                        Lookups.accountName(a), sub, subColor = if (dup != null) Ink.warning else Ink.textMuted,
                        lead = { AccountBadge(a) }, onClick = { go(Routes.accountEdit(a.id)) },
                    ) { Chev() }
                }
            }
        }
        Spacer(Modifier.height(16.dp))
    }
    if (adding) AddAccountDialog({ adding = false }) { n, k, d -> vm.add(n, k, d); adding = false }
    merging?.let { d -> AccountMergeSheet(vm.repo, d.other, preselect = d.main.id, onDone = { merging = null }, onDismiss = { merging = null }) }
}

/** The bank letter for a bank account, a card icon for a card, the cash icon for cash. */
@Composable
fun AccountBadge(a: AccountEntity, size: androidx.compose.ui.unit.Dp = 36.dp) = when {
    a.kind == AccountKind.CASH -> Tile("cash", Ink.cashBar, size)
    a.kind == AccountKind.WALLET -> Tile("wallet", bankColor(a.bank), size)
    a.kind.isCard() -> Tile("card", bankColor(a.bank), size)
    else -> BankBadge(a.bank, bankColor(a.bank), size)
}

// ---------------- edit (design 19) ----------------

@Composable
fun AccountEditRoute(repo: Repo, id: Long, back: () -> Unit) {
    val scope = rememberCoroutineScope()
    val accounts by repo.observeAccounts().collectAsStateWithLifecycle(null)
    val a = accounts?.firstOrNull { it.id == id }
    if (accounts != null && a == null) { LaunchedEffect(Unit) { back() }; return }
    if (a == null) return
    val isCash = a.kind == AccountKind.CASH
    var name by remember(id) { mutableStateOf(a.name) }
    var kind by remember(id) { mutableStateOf(a.kind.shown()) }
    var last4 by remember(id) { mutableStateOf(a.last4 ?: "") }
    var counted by remember(id) { mutableStateOf(a.includeInNetWorth) }
    var emergency by remember(id) { mutableStateOf(a.emergency) }
    var merging by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    val kinds = listOf(AccountKind.BANK, AccountKind.CREDIT_CARD, AccountKind.WALLET)
    ScreenFrame(top = { Bar3("Edit account", back) }, bottom = {
        BottomActions {
            PrimaryButton("Save", {
                scope.launch {
                    // A debit card or UPI handle keeps its own kind when Bank stays picked; both spend from the bank account.
                    val k = if (kind == a.kind.shown()) a.kind else kind
                    repo.saveAccount(a.id, name, k, last4, counted, emergency && !k.isCard())
                    back()
                }
            }, Modifier.testTag("save"))
        }
    }) {
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Ink.surface).padding(16.dp).testTag("original_name"), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(if (a.origName != null) "Original name, from SMS" else "Name from SMS or the import", style = T.small, color = Ink.textMuted)
            Text(original(a) ?: Lookups.accountName(a.copy(origName = null)), style = T.bodyM, color = Ink.text, maxLines = 2)
            Text("Only shown here. Everywhere else you see the name below.", style = T.small, color = Ink.textMuted)
        }
        Text("Name shown in the app", style = T.label, color = Ink.textSecondary)
        InkField(name, { name = it }, "Name, e.g. Salary account", Modifier.testTag("alias"))
        if (!isCash) {
            Text("Kind", style = T.label, color = Ink.textSecondary)
            Segmented(listOf("Bank", "Card", "Wallet"), kinds.indexOf(kind).coerceAtLeast(0), { kind = kinds[it] }, Modifier.testTag("kind"))
            Text(
                when (kind) {
                    AccountKind.CREDIT_CARD -> "Money paid into a credit card is a bill payment or a refund, never income."
                    AccountKind.WALLET -> "A prepaid wallet. Money moved in from a bank is a transfer, not a spend."
                    else -> "Debit card and UPI spends come out of this account. Card bills paid from here are moves, not spends."
                },
                style = T.label, color = Ink.textSecondary,
            )
            Text("Last 4 digits", style = T.label, color = Ink.textSecondary)
            InkField(last4, { v -> last4 = v.filter { it.isDigit() }.take(4) }, "e.g. 4417", keyboard = androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.Number))
        }
        RowsCard {
            ToggleRow3("Count in net worth", if (kind == AccountKind.CREDIT_CARD) "Card dues are taken off" else null, counted, { counted = it }, icon = "trend", tint = Ink.wealth)
            Hairline()
            val card = kind == AccountKind.CREDIT_CARD
            ToggleRow3("Emergency money", "Only for bank accounts and cash", emergency && !card, { if (!card) emergency = it }, icon = "shield", tint = if (card) Ink.textMuted else Ink.warning)
        }
        if (!isCash) {
            Row3("Merge into another account", null, lead = { Icon(AppIcons.get("merge"), null, tint = Ink.text, modifier = Modifier.size(22.dp)) }, onClick = { merging = true })
            Row(
                Modifier.fillMaxWidth().heightIn(min = 52.dp).clip(RoundedCornerShape(12.dp)).clickable(role = Role.Button) { deleting = true }.testTag("delete_account"),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Icon(AppIcons.get("trash"), null, tint = Ink.spend, modifier = Modifier.size(22.dp))
                Text("Delete account", style = T.bodyM, color = Ink.spend)
            }
        }
    }
    if (merging) AccountMergeSheet(repo, a, null, onDone = { merging = false; back() }, onDismiss = { merging = false })
    if (deleting) AccountDeleteSheet(repo, a, onDone = { deleting = false; back() }, onDismiss = { deleting = false })
}

// ---------------- merge and delete sheets (designs 20, 21) ----------------

/** Where an account's transactions can go: same side first (cards with cards), same bank first. */
private fun targets(a: AccountEntity, all: List<AccountEntity>): List<AccountEntity> {
    val others = all.filter { it.id != a.id && !it.archived && it.kind != AccountKind.CASH }
    val same = others.filter { it.kind.isCard() == a.kind.isCard() }
    return (same.ifEmpty { others }).sortedWith(compareBy({ !it.bank.equals(a.bank, true) }, { Lookups.accountName(it) }))
}

private fun targetSub(a: AccountEntity, t: AccountEntity): String {
    val sameBank = t.bank.equals(a.bank, true) && t.kind.isCard() == a.kind.isCard()
    val orig = original(t)
    return listOfNotNull(orig, if (sameBank) "same bank and kind" else if (orig == null) kindWord(t.kind) else null).joinToString(" · ")
}

private fun useText(u: AccountUse) = buildAnnotatedString {
    fun bold(s: String) { pushStyle(SpanStyle(fontWeight = FontWeight.SemiBold, color = Ink.text)); append(s); pop() }
    bold(if (u.txns == 1) "1 transaction" else "${u.txns} transactions")
    if (u.repeats > 0) { append(" and "); bold(if (u.repeats == 1) "1 repeating item" else "${u.repeats} repeating items") }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AccountMergeSheet(repo: Repo, a: AccountEntity, preselect: Long?, onDone: () -> Unit, onDismiss: () -> Unit) {
    val scope = rememberCoroutineScope()
    val all by repo.observeAccounts().collectAsStateWithLifecycle(emptyList())
    val list = targets(a, all)
    var pick by remember(a.id) { mutableStateOf(preselect) }
    var use by remember(a.id) { mutableStateOf<AccountUse?>(null) }
    LaunchedEffect(a.id) { use = repo.accountUse(a.id) }
    val chosen = list.firstOrNull { it.id == (pick ?: list.firstOrNull()?.id) }
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = Ink.surface, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.padding(start = 20.dp, end = 20.dp, bottom = 24.dp).verticalScroll(rememberScrollState()).testTag("merge_sheet"), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Merge ${Lookups.accountName(a)} into…", style = T.titleS, color = Ink.text, maxLines = 2)
            if (list.isEmpty()) Text("There is no other account to merge into.", style = T.label, color = Ink.textSecondary)
            for (t in list) Choice(Lookups.accountName(t), targetSub(a, t), t.id == chosen?.id) { pick = t.id }
            if (chosen != null) use?.let { u ->
                Text(
                    buildAnnotatedString {
                        append("Moves "); append(useText(u)); append(" and the balance history. New SMS for ${Lookups.accountName(a)} will go to ${Lookups.accountName(chosen)} from now on.")
                    },
                    style = T.label, color = Ink.textSecondary,
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Ink.surfaceRaised).padding(14.dp),
                )
            }
            Spacer(Modifier.height(4.dp))
            ButtonPair("Cancel", onDismiss, "Merge", { chosen?.let { c -> scope.launch { repo.mergeInto(a.id, c.id); onDone() } } })
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AccountDeleteSheet(repo: Repo, a: AccountEntity, onDone: () -> Unit, onDismiss: () -> Unit) {
    val scope = rememberCoroutineScope()
    val all by repo.observeAccounts().collectAsStateWithLifecycle(emptyList())
    val list = targets(a, all)
    var pick by remember(a.id) { mutableStateOf<Long?>(null) }
    var none by remember(a.id) { mutableStateOf(false) }
    var sure by remember(a.id) { mutableStateOf(false) }
    var use by remember(a.id) { mutableStateOf<AccountUse?>(null) }
    LaunchedEffect(a.id) { use = repo.accountUse(a.id) }
    val u = use ?: return
    val empty = u.txns == 0 && u.repeats == 0
    val chosen = if (none) null else list.firstOrNull { it.id == (pick ?: list.firstOrNull()?.id) }
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = Ink.surface, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.padding(start = 20.dp, end = 20.dp, bottom = 24.dp).verticalScroll(rememberScrollState()).testTag("delete_sheet"), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Delete ${Lookups.accountName(a)}?", style = T.titleS, color = Ink.text, maxLines = 2)
            if (empty) Text("It has no transactions or repeating items.", style = T.label, color = Ink.textSecondary)
            else {
                Text(buildAnnotatedString { append("It has "); append(useText(u)); append(". Move them, and its balance history, to:") }, style = T.body, color = Ink.textSecondary)
                for (t in list) Choice(Lookups.accountName(t), targetSub(a, t), !none && t.id == chosen?.id) { pick = t.id; none = false }
                Choice("Delete them too", "Asks once more before deleting", none || list.isEmpty()) { none = true }
            }
            Spacer(Modifier.height(4.dp))
            val moving = !empty && chosen != null
            ButtonPair(
                "Cancel", onDismiss, if (moving) "Move and delete" else "Delete",
                {
                    if (moving) scope.launch { repo.deleteAccount(a.id, chosen!!.id); onDone() }
                    else if (empty) scope.launch { repo.deleteAccount(a.id, null); onDone() }
                    else sure = true
                },
                firstColor = if (moving) Ink.wealth else Ink.spend,
            )
        }
    }
    if (sure) ConfirmDialog(
        "Delete ${Lookups.accountName(a)} and its transactions?",
        "${u.txns} transactions are deleted for good. Repeating items stay, without an account.", "Delete",
        { sure = false; scope.launch { repo.deleteAccount(a.id, null); onDone() } }, { sure = false }, danger = true,
    )
}

@Composable
private fun Choice(title: String, sub: String?, on: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).clip(RoundedCornerShape(12.dp)).clickable(role = Role.RadioButton, onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(on, onClick, colors = RadioButtonDefaults.colors(selectedColor = Ink.wealth, unselectedColor = Ink.textMuted))
        Spacer(Modifier.width(8.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = T.body, color = Ink.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (!sub.isNullOrBlank()) Text(sub, style = T.small, color = Ink.textMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}
