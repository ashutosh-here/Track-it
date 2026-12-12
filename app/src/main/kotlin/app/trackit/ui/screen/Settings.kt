package app.trackit.ui.screen

import app.trackit.data.sureMerges
import app.trackit.ui.component.PickerDialog
import app.trackit.data.mergeAccounts
import app.trackit.data.setBalance
import kotlinx.coroutines.flow.mapLatest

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
    /** Each rule with the words shown for it: what it matches, and how and to which category. */
    data class Shown(val rule: PayeeRuleEntity, val title: String, val detail: String)
    val rules = MutableStateFlow<List<Shown>?>(null)
    init { load() }
    private fun load() {
        viewModelScope.launch {
            val cats = repo.categories().associateBy { it.id }
            val accs = repo.accounts().associateBy { it.id }
            rules.value = repo.learnedRules().sortedByDescending { it.updatedAt }.map { r ->
                val cat = cats[r.categoryId]?.name ?: "Deleted category"
                when (r.matchKind) {
                    "VPA" -> Shown(r, r.matchKey, "UPI ID → $cat")
                    "NAME" -> Shown(r, titleCase(r.matchKey), "Name → $cat")
                    "SOURCE" -> {
                        val who = titleCase(r.matchKey.substringBeforeLast('|'))
                        val acc = r.matchKey.substringAfterLast('|').toLongOrNull()?.let { accs[it] }?.let(Lookups::accountName)
                        Shown(r, if (acc != null) "$who into $acc" else who, "Income from this sender → $cat")
                    }
                    else -> Shown(r, wording(r.matchKey), "Messages worded like this → $cat")
                }
            }
        }
    }

    private fun titleCase(s: String) = s.split(' ').joinToString(" ") { w -> w.replaceFirstChar { it.uppercaseChar() } }

    /** A message template reads better with its blanks as "…" and the bank's footer cut off. */
    private fun wording(t: String): String {
        val words = t.split(' ').map { if (it == "#" || it == "*" || it.matches(Regex("""[#*]+"""))) "…" else it }
        val joined = words.fold(mutableListOf<String>()) { a, w -> if (w == "…" && a.lastOrNull() == "…") a else a.apply { add(w) } }
            .joinToString(" ").substringBefore(" not you").substringBefore(" call ").trim().trimEnd('…', ' ')
        return "“" + joined.replaceFirstChar { it.uppercaseChar() }.take(70) + "…”"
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
                list.forEachIndexed { i, (r, title, detail) ->
                    if (i > 0) Divider(Modifier.padding(horizontal = 16.dp))
                    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(title, style = T.bodyM, color = Ink.text, maxLines = 2)
                            Text(detail, style = T.small, color = Ink.textMuted)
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

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class AccountsVm(private val repo: Repo) : ViewModel() {
    val accounts = repo.observeAccounts().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    /** Accounts that are surely the same: same bank, same kind, same last four digits (R2-3). */
    val merges = repo.observeAccounts().mapLatest { repo.sureMerges() }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    fun save(a: AccountEntity) { viewModelScope.launch { repo.saveAccount(a) } }
    fun balance(a: AccountEntity, m: app.trackit.core.model.Money?) { viewModelScope.launch { repo.setBalance(a.id, m) } }
    fun mergeAll() { viewModelScope.launch { for (g in merges.value) repo.mergeAccounts(g.first().id, g.drop(1).map { it.id }) } }
    fun merge(keep: AccountEntity, other: AccountEntity) { viewModelScope.launch { repo.mergeAccounts(keep.id, listOf(other.id)) } }
    fun add(name: String, kind: AccountKind, last4: String?) { viewModelScope.launch { repo.saveAccount(AccountEntity(name = name, bank = name, kind = kind, last4 = last4)) } }
}

@Composable
fun AccountsRoute(vm: AccountsVm, back: () -> Unit) {
    val list by vm.accounts.collectAsStateWithLifecycle()
    var adding by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    ScreenFrame(top = { TopBar("Accounts and cards", back) { PlainIconButton(TrackitIcons.Plus, "Add an account", { adding = true }) } }) {
        Text("Accounts are made for you from SMS and imports. Rename them, set a balance, or choose which count in net worth.", style = T.label, color = Ink.textSecondary)
        val l = list ?: return@ScreenFrame
        val merges by vm.merges.collectAsStateWithLifecycle()
        if (merges.isNotEmpty()) InkCard {
            Text("${merges.sumOf { it.size - 1 }} accounts look like the same one", style = T.bodyM, color = Ink.text)
            for (g in merges) Text(g.joinToString(" and ") { Lookups.accountName(it) }, style = T.label, color = Ink.textSecondary)
            app.trackit.ui.component.PrimaryButton("Merge them", vm::mergeAll)
        }
        if (l.isEmpty()) EmptyNote("No accounts yet.")
        for (a in l) AccountCard(a, l, vm::save, { m -> vm.balance(a, m) }, { other -> vm.merge(other, a) })
        Spacer(Modifier.height(16.dp))
    }
    if (adding) AddAccountDialog({ adding = false }) { n, k, d -> vm.add(n, k, d); adding = false }
}

@Composable
private fun AccountCard(a: AccountEntity, all: List<AccountEntity>, save: (AccountEntity) -> Unit, balance: (app.trackit.core.model.Money?) -> Unit, mergeInto: (AccountEntity) -> Unit) {
    var merging by androidx.compose.runtime.remember(a.id) { androidx.compose.runtime.mutableStateOf(false) }
    var name by androidx.compose.runtime.remember(a.id) { androidx.compose.runtime.mutableStateOf(a.name) }
    var bal by androidx.compose.runtime.remember(a.id) { androidx.compose.runtime.mutableStateOf(a.balancePaise?.let { app.trackit.core.model.Money(it).toBigDecimal().stripTrailingZeros().toPlainString() } ?: "") }
    InkCard {
        CapsLabel(a.kind.label() + (a.last4?.let { " ·$it" } ?: ""))
        InkField(name, { name = it; if (it.isNotBlank()) save(a.copy(name = it.trim())) }, "Name")
        InkField(bal, { v ->
            bal = app.trackit.ui.component.IndianGrouping.clean(v)
            balance(app.trackit.core.model.Money.parse(bal))
        }, if (a.kind == AccountKind.CREDIT_CARD) "Amount owed (optional)" else "Balance (optional)",
            keyboard = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Decimal))
        ToggleRow("Count in net worth", null, a.includeInNetWorth, { save(a.copy(includeInNetWorth = it)) })
        if (a.kind != AccountKind.CREDIT_CARD) ToggleRow("Emergency money", "Counts toward your emergency fund", a.emergency, { save(a.copy(emergency = it)) })
        ToggleRow("Archived", null, a.archived, { save(a.copy(archived = it)) })
        val others = all.filter { it.id != a.id && it.kind != AccountKind.CASH && a.kind != AccountKind.CASH }
        if (others.isNotEmpty()) app.trackit.ui.component.TextAction("Merge into another account", { merging = true }, Ink.wealth)
    }
    if (merging) PickerDialog("Merge ${Lookups.accountName(a)} into", all.filter { it.id != a.id && it.kind != AccountKind.CASH }, { Lookups.accountName(it) }, { mergeInto(it); merging = false }, { merging = false })
}
