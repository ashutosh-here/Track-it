package app.trackit.ui.screen

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.setValue
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.trackit.core.model.AccountKind
import app.trackit.data.AccountEntity
import app.trackit.data.PayeeRuleEntity
import app.trackit.data.Repo
import app.trackit.ui.component.CapsLabel
import app.trackit.ui.component.Divider
import app.trackit.ui.component.EmptyNote
import app.trackit.ui.component.InkCard
import app.trackit.ui.component.InkField
import app.trackit.ui.component.PlainIconButton
import app.trackit.ui.component.ScreenFrame
import app.trackit.ui.component.Segmented
import app.trackit.ui.component.ToggleRow
import app.trackit.ui.component.TopBar
import app.trackit.ui.theme.Ink
import app.trackit.ui.theme.T
import app.trackit.ui.theme.TrackitIcons
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

// ---------------- Smart categories (AC-3) ----------------

class LearnedVm(private val repo: Repo) : ViewModel() {
    val rules = MutableStateFlow<List<Pair<PayeeRuleEntity, String>>?>(null)
    init { load() }
    private fun load() {
        viewModelScope.launch {
            val cats = repo.categories().associateBy { it.id }
            rules.value = repo.learnedRules().sortedByDescending { it.updatedAt }.map { it to (cats[it.categoryId]?.name ?: "Deleted category") }
        }
    }
    fun forget(r: PayeeRuleEntity) { viewModelScope.launch { repo.forgetRule(r.matchKind, r.matchKey); load() } }
}

@Composable
fun LearnedRoute(vm: LearnedVm, back: () -> Unit) {
    val rules by vm.rules.collectAsStateWithLifecycle()
    ScreenFrame(top = { TopBar("Smart categories", back) }) {
        Text("When you pick a category for a payee, Track-it remembers it and fills it in next time. The latest choice wins. Remove any you don't want.", style = T.label, color = Ink.textSecondary)
        val list = rules ?: return@ScreenFrame
        if (list.isEmpty()) EmptyNote("Nothing learned yet.")
        if (list.isNotEmpty()) InkCard(padding = PaddingValues(0.dp)) {
            Column {
                list.forEachIndexed { i, (r, cat) ->
                    if (i > 0) Divider(Modifier.padding(horizontal = 16.dp))
                    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(if (r.matchKind == "NAME") r.matchKey.split(' ').joinToString(" ") { w -> w.replaceFirstChar { it.uppercaseChar() } } else r.matchKey, style = T.bodyM, color = Ink.text, maxLines = 2)
                            val by = when (r.matchKind) { "VPA" -> "UPI ID"; "NAME" -> "Name"; else -> "Message wording" }
                            Text("$by → $cat", style = T.small, color = Ink.textMuted)
                        }
                        PlainIconButton(TrackitIcons.Close, "Forget ${r.matchKey}", { vm.forget(r) }, Ink.textMuted)
                    }
                }
            }
        }
        Spacer(Modifier.height(16.dp))
    }
}

// ---------------- Accounts (SM-9) ----------------

class AccountsVm(private val repo: Repo) : ViewModel() {
    val accounts = repo.observeAccounts().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    fun save(a: AccountEntity) { viewModelScope.launch { repo.saveAccount(a) } }
    fun add(name: String, kind: AccountKind, last4: String?) { viewModelScope.launch { repo.saveAccount(AccountEntity(name = name, bank = name, kind = kind, last4 = last4)) } }
}

@Composable
fun AccountsRoute(vm: AccountsVm, back: () -> Unit) {
    val list by vm.accounts.collectAsStateWithLifecycle()
    var adding by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    ScreenFrame(top = { TopBar("Accounts and cards", back) { PlainIconButton(TrackitIcons.Plus, "Add an account", { adding = true }) } }) {
        Text("Accounts are made for you from SMS and imports. Rename them, set a balance, or choose which count in net worth.", style = T.label, color = Ink.textSecondary)
        val l = list ?: return@ScreenFrame
        if (l.isEmpty()) EmptyNote("No accounts yet.")
        for (a in l) AccountCard(a, vm::save)
        Spacer(Modifier.height(16.dp))
    }
    if (adding) AddAccountDialog({ adding = false }) { n, k, d -> vm.add(n, k, d); adding = false }
}

@Composable
private fun AccountCard(a: AccountEntity, save: (AccountEntity) -> Unit) {
    var name by androidx.compose.runtime.remember(a.id) { androidx.compose.runtime.mutableStateOf(a.name) }
    var bal by androidx.compose.runtime.remember(a.id) { androidx.compose.runtime.mutableStateOf(a.balancePaise?.let { app.trackit.core.model.Money(it).toBigDecimal().stripTrailingZeros().toPlainString() } ?: "") }
    InkCard {
        CapsLabel(a.kind.label() + (a.last4?.let { " ·$it" } ?: ""))
        InkField(name, { name = it; if (it.isNotBlank()) save(a.copy(name = it.trim())) }, "Name")
        InkField(bal, { v ->
            bal = app.trackit.ui.component.IndianGrouping.clean(v)
            save(a.copy(balancePaise = app.trackit.core.model.Money.parse(bal)?.paise, balanceAt = System.currentTimeMillis()))
        }, if (a.kind == AccountKind.CREDIT_CARD) "Amount owed (optional)" else "Balance (optional)",
            keyboard = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Decimal))
        ToggleRow("Count in net worth", null, a.includeInNetWorth, { save(a.copy(includeInNetWorth = it)) })
        ToggleRow("Archived", null, a.archived, { save(a.copy(archived = it)) })
    }
}
