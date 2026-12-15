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
import app.trackit.data.backfillHistory
import app.trackit.data.netWorthParts
import app.trackit.data.observeHide
import app.trackit.data.recordSnapshot
import app.trackit.data.setBalance
import app.trackit.ui.component.*
import androidx.compose.ui.platform.testTag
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

    fun set(id: Long, m: Money?) = viewModelScope.launch { repo.setBalance(id, m); repo.recordSnapshot(); runCatching { repo.backfillHistory() } }
}

@Composable
fun NetWorthRoute(vm: NetWorthVm, go: (String) -> Unit, back: () -> Unit) {
    val s by vm.state.collectAsStateWithLifecycle()
    var editing by remember { mutableStateOf<NetWorthPart?>(null) }
    s?.let { NetWorthScreen(it, back, onSet = { p -> if (p.kind == PartKind.HOLDING) go(Routes.assetEdit(id = p.ref ?: 0)) else editing = p }, onGroup = { go(Routes.WEALTH) }) }
    editing?.let { p ->
        BalanceDialog(p, onDismiss = { editing = null }) { m -> p.ref?.let { vm.set(it, m) }; editing = null }
    }
}

private fun sourceLine(p: NetWorthPart): String {
    val kind = when (p.kind) { PartKind.CARD_DUE -> "Card"; PartKind.CASH -> "Cash"; else -> "Bank" }
    val date = p.asOf?.let { ", " + Fmt.short(it) } ?: ""
    return when (p.source) {
        PartSource.SMS -> "$kind · SMS$date"
        PartSource.HAND -> "$kind · set by you$date"
        PartSource.HOLDING -> "Value you added$date"
        PartSource.COMPUTED -> "Cash · set by you, less cash spends"
        PartSource.NONE -> if (p.kind == PartKind.CARD_DUE) "No dues known yet · tap to set" else "No balance yet · tap to set"
    }
}

/** One line of the page: a single account, or all holdings of one type together. */
private data class NwLine(val key: String, val name: String, val sub: String, val amount: Money?, val due: Boolean, val part: NetWorthPart?, val group: String?, val bank: String?, val cash: Boolean)

private fun lines(parts: List<NetWorthPart>): Pair<List<NwLine>, List<NwLine>> {
    val known = parts.filter { it.amount != null }
    val counted = buildList {
        for (p in known.filter { it.kind != PartKind.HOLDING && it.kind != PartKind.CARD_DUE })
            add(NwLine("p${p.ref}${p.name}", if (p.kind == PartKind.CASH) "Cash wallet" else p.name, sourceLine(p), p.amount, false, p, null, p.bank.ifBlank { p.name }, p.kind == PartKind.CASH))
        for ((g, l) in known.filter { it.kind == PartKind.HOLDING }.groupBy { it.group.ifBlank { "Other" } }) {
            val sub = if (l.size == 1) (l[0].name.takeIf { it != g } ?: "Value you added") + (l[0].asOf?.let { " · " + Fmt.short(it) } ?: "") else "${l.size} holdings · values you added"
            add(NwLine("g$g", g, sub, NetWorth.total(l), false, if (l.size == 1) l[0] else null, g, null, false))
        }
        for (p in known.filter { it.kind == PartKind.CARD_DUE })
            add(NwLine("d${p.ref}${p.name}", p.name + " dues", sourceLine(p), p.amount, true, p, null, p.bank.ifBlank { p.name }, false))
    }.sortedWith(compareBy<NwLine> { it.due }.thenByDescending { it.amount?.paise ?: 0L })
    val missing = parts.filter { it.amount == null }.map { p -> NwLine("m${p.ref}${p.name}", if (p.kind == PartKind.CASH) "Cash wallet" else p.name, sourceLine(p), null, p.kind == PartKind.CARD_DUE, p, null, p.bank.ifBlank { p.name }, p.kind == PartKind.CASH) }
    return counted to missing
}

@Composable
fun NetWorthScreen(s: NetWorthState, back: () -> Unit, onSet: (NetWorthPart) -> Unit, onGroup: (String) -> Unit = {}) {
    val hidden = s.hide.hideWealth
    val (counted, missing) = lines(s.parts)
    ScreenFrame(top = { Bar3("Net worth", back, "Where the number comes from") }) {
        RowsCard(Modifier.testTag("net_worth_card")) {
            Column(Modifier.padding(16.dp)) {
                FitText(moneyText(s.total, hidden), T.amountXL, tag = "net_worth_total")
                Spacer(Modifier.height(6.dp))
                Text("Everything you own, minus card dues. Each line says where its number came from.", style = T.label, color = Ink.textSecondary)
            }
        }
        if (counted.isNotEmpty()) {
            Caption("Counted")
            RowsCard(Modifier.testTag("counted_rows")) { RowsOf(counted) { l -> NwRow(l, hidden, onSet, onGroup) } }
        }
        if (missing.isNotEmpty()) {
            Caption("Not counted yet")
            RowsCard(Modifier.testTag("missing_rows")) { RowsOf(missing) { l -> NwRow(l, hidden, onSet, onGroup) } }
        }
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun NwRow(l: NwLine, hidden: Boolean, onSet: (NetWorthPart) -> Unit, onGroup: (String) -> Unit) {
    Row3(
        l.name, l.sub,
        lead = {
            when {
                l.cash -> Tile("cash", Ink.spend)
                l.group != null -> Tile(holdingIcon(l.group), holdingColor(l.group))
                l.due -> Tile("card", bankColor(l.bank ?: ""))
                else -> BankBadge(l.bank ?: l.name, bankColor(l.bank ?: ""), 36.dp)
            }
        },
        onClick = { if (l.part != null) onSet(l.part) else if (l.group != null) onGroup(l.group) },
        trailing = {
            if (l.amount == null) Chev()
            else Text(
                moneyText(l.amount, hidden, if (l.due) "−" else ""), style = T.amount, color = if (l.due) Ink.spend else Ink.text, maxLines = 1,
            )
        },
    )
}

/** The icon for an asset type (R3-14): the built-in types each have their own; others are matched by words in the name. */
fun holdingIcon(type: String): String = type.lowercase().let { t ->
    when {
        t == "stocks" || "share" in t || "equit" in t || "etf" in t -> "chart"
        // R11-14: a bank account has a bank, never the rising line mutual funds use.
        "bank" in t -> "bank"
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

/**
 * R11-5: the colour of each wealth type, one no other type has. The screens set the full list of types here before
 * they draw, so the pie, its legend, the bars and the list always agree.
 */
object TypeColourMap {
    @Volatile var map: Map<String, Int> = emptyMap()
        private set

    fun set(types: Collection<String>) { map = app.trackit.core.wealth.TypeColours.assign(types + listOf("Bank account", "Cash")) }
}

fun holdingColor(type: String): androidx.compose.ui.graphics.Color {
    val pal = app.trackit.core.wealth.TypeColours.palette
    val i = TypeColourMap.map[type] ?: app.trackit.core.wealth.TypeColours.assign(TypeColourMap.map.keys + type)[type] ?: 0
    return androidx.compose.ui.graphics.Color(pal[i % pal.size])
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

