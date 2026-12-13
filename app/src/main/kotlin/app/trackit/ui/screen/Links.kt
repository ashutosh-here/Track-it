package app.trackit.ui.screen

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.trackit.core.categorise.MatchKind
import app.trackit.core.format.Rupees
import app.trackit.core.model.AccountKind
import app.trackit.core.model.Money
import app.trackit.core.model.TxnType
import app.trackit.data.AccountEntity
import app.trackit.data.Bus
import app.trackit.data.Repo
import app.trackit.data.Settings
import app.trackit.data.SmsInbox
import app.trackit.data.saveOwnerName
import app.trackit.ui.component.CapsLabel
import app.trackit.ui.component.Divider
import app.trackit.ui.component.EmptyNote
import app.trackit.ui.component.InkCard
import app.trackit.ui.component.InkField
import app.trackit.ui.component.PrimaryButton
import app.trackit.ui.component.ScreenFrame
import app.trackit.ui.component.SecondaryButton
import app.trackit.ui.component.Segmented
import app.trackit.ui.component.ToggleRow
import app.trackit.ui.component.TopBar
import app.trackit.ui.theme.Ink
import app.trackit.ui.theme.T
import app.trackit.ui.theme.TrackitIcons
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import androidx.compose.ui.semantics.Role
import androidx.compose.material3.Icon
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.clickable

data class LinkQuestion(val smsId: Long, val amount: Money, val from: String, val to: String, val note: String)
data class IncomeSource(val category: String, val line: String)
data class OwnAccount(val a: AccountEntity, val label: String, val line: String)

data class LinksState(val questions: List<LinkQuestion>, val income: List<IncomeSource>, val accounts: List<OwnAccount>, val owner: String? = null)

/** Income, transfers and card bills (SM-8, SM-11, SM-12, SM-13). */
class LinksVm(private val repo: Repo, private val inbox: SmsInbox, private val bus: Bus) : ViewModel() {
    val state: StateFlow<LinksState?> = combine(inbox.observePending(), repo.observeRules(), repo.observeAccounts(), repo.observeCategories(), repo.observeSettings()) { pending, rules, accs, cats, set ->
        val byId = accs.associateBy { it.id }
        val catName = cats.associate { it.id to it.name }
        fun name(id: Long?) = id?.let { byId[it] }?.let(Lookups::accountName)
        LinksState(
            questions = pending.filter { it.linkType != null && !it.linkSure }.map { r ->
                val mine = inbox.accountOf(r)
                val out = r.type == TxnType.EXPENSE
                val a = name(mine) ?: r.bank ?: "one account"
                val b = name(r.suggestedTransferAccountId) ?: "another account"
                LinkQuestion(r.id, Money(r.amountPaise ?: 0), if (out) a else b, if (out) b else a, "The other side came from a different name, so I am not sure.")
            },
            income = rules.filter { it.matchKind == MatchKind.SOURCE.name }.mapNotNull { r ->
                val who = r.matchKey.substringBeforeLast('|')
                val acc = name(r.matchKey.substringAfterLast('|').toLongOrNull()) ?: return@mapNotNull null
                IncomeSource(catName[r.categoryId] ?: "Income", "From ${inbox.pretty(who.uppercase())} into $acc · seen ${r.uses} ${if (r.uses == 1) "time" else "times"}")
            },
            accounts = accs.filter { !it.archived && it.kind != AccountKind.CASH }.map { a ->
                OwnAccount(a, Lookups.accountName(a), when (a.kind) {
                    AccountKind.CREDIT_CARD -> "Credit card · bills paid to it are not spends"
                    AccountKind.WALLET -> "Wallet"
                    else -> "Savings" + (a.vpa?.let { " · $it" } ?: " · add your UPI ID")
                })
            },
            owner = set[Settings.OWNER_NAME],
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun answer(id: Long, yes: Boolean) = viewModelScope.launch {
        inbox.answer(id, yes)
        bus.say(if (yes) "Saved as a transfer." else "Kept as two separate entries.")
    }

    fun setOwner(name: String) = viewModelScope.launch {
        repo.saveOwnerName(name)
        bus.say(if (name.isBlank()) "Name removed." else "Saved. Money from your own accounts is now a transfer, not income.")
    }

    fun setVpa(a: AccountEntity, vpa: String) = viewModelScope.launch {
        repo.saveAccount(a.copy(vpa = vpa.trim().lowercase().ifBlank { null }))
    }
}

@Composable
fun LinksRoute(vm: LinksVm, back: () -> Unit) {
    val s by vm.state.collectAsStateWithLifecycle()
    var edit by remember { mutableStateOf<AccountEntity?>(null) }
    var editOwner by remember { mutableStateOf(false) }
    val st = s ?: return
    ScreenFrame(top = { TopBar("Income and transfers", back) }) {
        for (q in st.questions) InkCard(padding = PaddingValues(16.dp)) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Is this a transfer between your accounts?", style = T.bodyM, color = Ink.text)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("${Rupees.format(q.amount)} out of ${q.from}", style = T.body, color = Ink.textSecondary)
                        Text("and into ${q.to}", style = T.body, color = Ink.textSecondary)
                    }
                    Text(Rupees.format(q.amount), style = T.amount, color = Ink.text)
                }
                Text(q.note, style = T.label, color = Ink.textMuted)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    SecondaryButton("No, keep separate", { vm.answer(q.smsId, false) }, Modifier.weight(1f))
                    PrimaryButton("Yes, it's a transfer", { vm.answer(q.smsId, true) }, Modifier.weight(1f))
                }
            }
        }
        // Money from the owner's own accounts and deposits paying out are transfers in, not income (R4-1).
        CapsLabel("Your name, as your bank shows it")
        Group(listOf(Triple(st.owner ?: "Add your name", "Money sent from your own accounts is not counted as income", { editOwner = true })))
        CapsLabel("Recognised income")
        if (st.income.isEmpty()) EmptyNote("Pick a category for a credit once, like Salary, and later credits from the same sender into the same account get it too.")
        else Group(st.income.map { Triple(it.category, it.line, null as (() -> Unit)?) })
        CapsLabel("Your accounts, so transfers between them are not counted")
        Group(st.accounts.map { o -> Triple(o.label, o.line, if (o.a.kind == AccountKind.BANK) ({ edit = o.a }) else null) })
        Text("Your answers teach the app, the same way it learns categories.", style = T.label, color = Ink.textMuted)
        Spacer(Modifier.height(16.dp))
    }
    if (editOwner) {
        var v by remember { mutableStateOf(st.owner ?: "") }
        AlertDialog(
            onDismissRequest = { editOwner = false },
            containerColor = Ink.surfaceRaised,
            title = { Text("Your name", style = T.bar, color = Ink.text) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("As it shows on your bank account. Credits from your own accounts and deposits paying out then count as transfers, not income.", style = T.label, color = Ink.textSecondary)
                    InkField(v, { v = it }, "Full name", Modifier.testTag("owner_name"))
                }
            },
            confirmButton = { TextButton({ vm.setOwner(v); editOwner = false }, Modifier.testTag("owner_save")) { Text("Save", color = Ink.wealth) } },
            dismissButton = { TextButton({ editOwner = false }) { Text("Cancel", color = Ink.textSecondary) } },
        )
    }
    edit?.let { a ->
        var v by remember(a.id) { mutableStateOf(a.vpa ?: "") }
        AlertDialog(
            onDismissRequest = { edit = null },
            containerColor = Ink.surfaceRaised,
            title = { Text("UPI ID for ${Lookups.accountName(a)}", style = T.bar, color = Ink.text) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Payments to this UPI ID from your other accounts count as transfers.", style = T.label, color = Ink.textSecondary)
                    InkField(v, { v = it }, "name@bank")
                }
            },
            confirmButton = { TextButton({ vm.setVpa(a, v); edit = null }) { Text("Save", color = Ink.wealth) } },
            dismissButton = { TextButton({ edit = null }) { Text("Cancel", color = Ink.textSecondary) } },
        )
    }
}

@Composable
private fun Group(rows: List<Triple<String, String, (() -> Unit)?>>) {
    InkCard(padding = PaddingValues(0.dp)) {
        Column {
            rows.forEachIndexed { i, (title, line, click) ->
                if (i > 0) Divider(Modifier.padding(horizontal = 16.dp))
                // Two lines, name over detail, so long account names and notes never run into each other.
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 56.dp)
                        .then(if (click != null) Modifier.clickable(role = Role.Button, onClick = click) else Modifier)
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(title, style = T.body, color = Ink.text)
                        Text(line, style = T.label, color = Ink.textMuted)
                    }
                    if (click != null) Icon(TrackitIcons.ChevronRight, null, tint = Ink.textMuted, modifier = Modifier.size(18.dp))
                }
            }
        }
    }
}

/** Notification settings (SM-15). */
class NotifyVm(private val repo: Repo) : ViewModel() {
    val state: StateFlow<Pair<Boolean, Boolean>?> = repo.observeSettings().map { s ->
        (s[Settings.NOTIFY_TXN] != "0") to (s[Settings.NOTIFY_SCOPE] == "SPENDS")
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun on(v: Boolean) = viewModelScope.launch { repo.putSetting(Settings.NOTIFY_TXN, if (v) "1" else "0") }
    fun spendsOnly(v: Boolean) = viewModelScope.launch { repo.putSetting(Settings.NOTIFY_SCOPE, if (v) "SPENDS" else "ALL") }
}

@Composable
fun NotifyRoute(vm: NotifyVm, back: () -> Unit) {
    val s by vm.state.collectAsStateWithLifecycle()
    val (on, spends) = s ?: return
    ScreenFrame(top = { TopBar("Notifications", back) }) {
        ToggleRow("A notification for each transaction", "Shows what was picked, so you can fix it", on, vm::on)
        if (on) Segmented(listOf("All transactions", "Spends only"), if (spends) 1 else 0, { vm.spendsOnly(it == 1) })
        Text("Questions about a move between your accounts are always shown.", style = T.label, color = Ink.textMuted)
    }
}
