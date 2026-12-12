package app.trackit.ui.screen

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.trackit.core.format.Rupees
import app.trackit.core.insights.NetWorth
import app.trackit.core.insights.NetWorthPart
import app.trackit.core.insights.PartKind
import app.trackit.core.insights.PartSource
import app.trackit.core.model.Money
import app.trackit.data.HideState
import app.trackit.data.Repo
import app.trackit.data.netWorthParts
import app.trackit.data.observeHide
import app.trackit.data.recordSnapshot
import app.trackit.data.setBalance
import app.trackit.ui.component.BankBadge
import app.trackit.ui.component.CategoryIcon
import app.trackit.ui.component.Fmt
import app.trackit.ui.component.InkCard
import app.trackit.ui.component.InkField
import app.trackit.ui.component.PrimaryButton
import app.trackit.ui.component.RoundIconButton
import app.trackit.ui.component.ScreenFrame
import app.trackit.ui.component.bankColor
import app.trackit.ui.component.moneyText
import app.trackit.ui.theme.Ink
import app.trackit.ui.theme.T
import app.trackit.ui.theme.TrackitIcons
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate

data class NetWorthState(val parts: List<NetWorthPart>, val today: LocalDate, val hide: HideState) {
    val total: Money get() = NetWorth.total(parts)
}

/** Where the net worth number comes from (R2-6): each part with its source and date. */
@OptIn(ExperimentalCoroutinesApi::class)
class NetWorthVm(val repo: Repo) : ViewModel() {
    val state: StateFlow<NetWorthState?> = combine(
        repo.observeAccounts(), repo.db.wealth().observeValues(), repo.db.txns().observeCount(), repo.observeHide(),
    ) { _, _, _, h -> h }.mapLatest { h -> NetWorthState(repo.netWorthParts(), repo.clock.today(), h) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun set(id: Long, m: Money?) = viewModelScope.launch { repo.setBalance(id, m); repo.recordSnapshot() }
}

@Composable
fun NetWorthRoute(vm: NetWorthVm, go: (String) -> Unit, back: () -> Unit) {
    val s by vm.state.collectAsStateWithLifecycle()
    var editing by remember { mutableStateOf<NetWorthPart?>(null) }
    s?.let { NetWorthScreen(it, back, onSet = { p -> if (p.kind == PartKind.HOLDING) go(Routes.assetEdit(id = p.ref ?: 0)) else editing = p }) }
    editing?.let { p ->
        BalanceDialog(p, onDismiss = { editing = null }) { m -> p.ref?.let { vm.set(it, m) }; editing = null }
    }
}

private fun sourceLine(p: NetWorthPart, today: LocalDate): String = when (p.source) {
    PartSource.SMS -> "Last SMS balance" + (p.asOf?.let { " · " + Fmt.short(it) } ?: "")
    PartSource.HAND -> (if (p.kind == PartKind.CARD_DUE) "Card dues entered by you" else "Entered by you") + (p.asOf?.let { " · " + Fmt.short(it) } ?: "")
    PartSource.HOLDING -> "Value updated" + (p.asOf?.let { " " + Fmt.short(it) } ?: "")
    PartSource.COMPUTED -> "Set by you, less cash spends"
    PartSource.NONE -> if (p.kind == PartKind.CARD_DUE) "Card dues not entered · adds ₹0" else "No balance yet · adds ₹0"
}

@Composable
fun NetWorthScreen(s: NetWorthState, back: () -> Unit, onSet: (NetWorthPart) -> Unit) {
    val hidden = s.hide.hideWealth
    ScreenFrame {
        Row(Modifier.fillMaxWidth().padding(top = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            RoundIconButton(TrackitIcons.Back, "Back", back)
            Spacer(Modifier.width(14.dp))
            Column {
                Text(if (hidden) "Today" else Rupees.format(s.total) + " today", style = T.label, color = Ink.textSecondary)
                Text("Net worth", style = T.title, color = Ink.text)
            }
        }
        val known = s.parts.filter { it.amount != null }
        val accounts = known.filter { it.kind != PartKind.HOLDING }
        val holdings = known.filter { it.kind == PartKind.HOLDING }
        val missing = s.parts.filter { it.amount == null }
        Group("Accounts and cash", accounts, hidden, s.today, onSet)
        Group("Investments", holdings, hidden, s.today, onSet)
        if (missing.isNotEmpty()) InkCard {
            Text("Not counted yet", style = T.bar, color = Ink.text)
            for (p in missing) PartRow(p, hidden, s.today) {
                Text("Set", style = T.bodyM, color = Ink.text, modifier = Modifier.clip(RoundedCornerShape(14.dp)).border(1.dp, Ink.outlineStrong, RoundedCornerShape(14.dp))
                    .clickable(role = Role.Button, onClickLabel = "Set ${p.name}") { onSet(p) }.padding(horizontal = 18.dp, vertical = 12.dp))
            }
        }
        Text("Growth needs a few weeks of history. Until then the app says so instead of showing ₹0.", style = T.label, color = Ink.textSecondary)
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun Group(title: String, parts: List<NetWorthPart>, hidden: Boolean, today: LocalDate, onSet: (NetWorthPart) -> Unit) {
    if (parts.isEmpty()) return
    InkCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, style = T.bar, color = Ink.text, modifier = Modifier.weight(1f))
            Text(moneyText(NetWorth.total(parts), hidden), style = T.amount, color = Ink.textSecondary)
        }
        for (p in parts) PartRow(p, hidden, today, Modifier.clickable(role = Role.Button, onClickLabel = "Change ${p.name}") { onSet(p) }) {
            Text(moneyText(p.amount!!, hidden, if (p.kind == PartKind.CARD_DUE) "−" else ""), style = T.amountM, color = if (p.kind == PartKind.CARD_DUE) Ink.warning else Ink.text)
        }
    }
}

@Composable
private fun PartRow(p: NetWorthPart, hidden: Boolean, today: LocalDate, modifier: Modifier = Modifier, end: @Composable () -> Unit) {
    Row(modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        when (p.kind) {
            PartKind.CASH -> CategoryIcon("cash", Ink.spend, 48.dp, round = true)
            PartKind.HOLDING -> CategoryIcon(holdingIcon(p.group), holdingColor(p.group), 48.dp, round = true)
            else -> BankBadge(p.bank.ifBlank { p.name }, bankColor(p.bank), 48.dp)
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(if (p.kind == PartKind.CASH) "Cash wallet" else p.name, style = T.bodyM.copy(fontSize = T.bar.fontSize), color = Ink.text, maxLines = 1)
            Text(sourceLine(p, today), style = T.label, color = Ink.textSecondary, maxLines = 1)
        }
        end()
    }
}

/** The icon for an asset type (R3-14): the built-in types each have their own; others are matched by words in the name. */
fun holdingIcon(type: String): String = type.lowercase().let { t ->
    when {
        t == "stocks" || "share" in t || "equit" in t || "etf" in t -> "chart"
        "mutual" in t || "sip" in t -> "trend"
        "sovereign gold" in t -> "gold"
        "government bond" in t -> "doc"
        "bond" in t -> "brief"
        "savings" in t -> "bank"
        "cash" in t -> "cash"
        "fixed" in t || t == "fd" -> "lock"
        "recurring" in t || t == "rd" -> "repeat"
        "post office" in t -> "msg"
        "lent" in t || "loan" in t -> "wallet"
        "epf" in t || "pf" == t || "pension" in t -> "shield"
        "ppf" in t -> "gift"
        "nps" in t || "retire" in t -> "clock"
        "gold" in t || "silver" in t -> "gold"
        "property" in t || "real" in t || "home" in t || "land" in t -> "home"
        "crypto" in t || "bitcoin" in t -> "spark"
        "insurance" in t -> "heart"
        "p2p" in t || "lending" in t -> "people"
        "deposit" in t -> "lock"
        else -> "trend"
    }
}

fun holdingColor(type: String): androidx.compose.ui.graphics.Color = when (holdingIcon(type)) {
    "gold" -> androidx.compose.ui.graphics.Color(0xFFE9C46A)
    "chart", "bank" -> androidx.compose.ui.graphics.Color(0xFF7FA7F5)
    "doc", "lock", "cash", "home" -> androidx.compose.ui.graphics.Color(0xFFE3A869)
    "brief", "clock" -> androidx.compose.ui.graphics.Color(0xFFB79CF2)
    "shield", "repeat" -> androidx.compose.ui.graphics.Color(0xFF6FD3B8)
    "msg", "spark" -> androidx.compose.ui.graphics.Color(0xFFF08A6C)
    "gift", "heart" -> androidx.compose.ui.graphics.Color(0xFFF29CC0)
    "wallet", "people" -> androidx.compose.ui.graphics.Color(0xFFA8D672)
    else -> Ink.wealth
}

@Composable
fun BalanceDialog(p: NetWorthPart, onDismiss: () -> Unit, onSave: (Money?) -> Unit) {
    var text by remember { mutableStateOf(p.amount?.let { (it.paise / 100).toString() } ?: "") }
    Dialog(onDismissRequest = onDismiss) {
        Column(Modifier.clip(RoundedCornerShape(20.dp)).background(Ink.surfaceRaised).padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                when (p.kind) { PartKind.CARD_DUE -> "Card dues on ${p.name}"; PartKind.CASH -> "Cash in hand now"; else -> "Balance of ${p.name}" },
                style = T.bar, color = Ink.text,
            )
            Text(
                when (p.kind) {
                    PartKind.CARD_DUE -> "What you owe on this card today. It is taken off your net worth."
                    PartKind.CASH -> "From now on, cash spends lower it and cash withdrawals raise it."
                    else -> "A new SMS balance replaces this when one comes."
                },
                style = T.label, color = Ink.textSecondary,
            )
            InkField(text, { v -> text = v.filter { it.isDigit() || it == '.' } }, "Amount in ₹", keyboard = KeyboardOptions(keyboardType = KeyboardType.Decimal))
            PrimaryButton("Save", { onSave(Money.parse(text)) }, Modifier.fillMaxWidth(), enabled = text.isEmpty() || Money.parse(text) != null)
        }
    }
}

