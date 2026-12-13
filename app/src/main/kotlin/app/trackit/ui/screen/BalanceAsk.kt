package app.trackit.ui.screen

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.trackit.core.balance.BalanceCheck
import app.trackit.core.model.AccountKind
import app.trackit.data.Repo
import app.trackit.data.balanceCheckFor
import app.trackit.data.markBalanceAsk
import app.trackit.data.setBalanceCheck
import app.trackit.ui.component.BankBadge
import app.trackit.ui.component.ButtonPair
import app.trackit.ui.component.IconBtn
import app.trackit.ui.component.InkField
import app.trackit.ui.component.PrimaryButton
import app.trackit.ui.component.Segmented
import app.trackit.ui.component.bankColor
import app.trackit.ui.theme.Ink
import app.trackit.ui.theme.T
import kotlinx.coroutines.launch

/** R6-4: the Messages app with the bank's number and text, or the dialer with its number. Nothing is sent by the app. */
object BalanceIntents {
    fun of(c: BalanceCheck): Intent = when (c.way) {
        BalanceCheck.Way.SMS -> Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:" + c.number)).putExtra("sms_body", c.text)
        BalanceCheck.Way.CALL -> Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + c.number))
    }

    /** Opens it; false when the phone has no app for it. */
    fun open(ctx: Context, c: BalanceCheck): Boolean = try {
        ctx.startActivity(of(c).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); true
    } catch (e: ActivityNotFoundException) { false }
}

/** True for an account whose balance a bank can send: savings and current accounts, not cards, wallets or cash. */
fun canAskBalance(kind: AccountKind) = kind != AccountKind.CREDIT_CARD && kind != AccountKind.WALLET && kind != AccountKind.CASH

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun BalanceAskSheet(repo: Repo, id: Long, onDone: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val accounts by repo.observeAccounts().collectAsStateWithLifecycle(null)
    val a = accounts?.firstOrNull { it.id == id } ?: return
    var loaded by remember(id) { mutableStateOf(false) }
    var check by remember(id) { mutableStateOf<BalanceCheck?>(null) }
    var own by remember(id) { mutableStateOf(false) }
    var editing by remember(id) { mutableStateOf(false) }
    var way by remember(id) { mutableStateOf(0) }
    var number by remember(id) { mutableStateOf("") }
    var text by remember(id) { mutableStateOf("") }
    var smsOn by remember(id) { mutableStateOf(true) }
    var noApp by remember(id) { mutableStateOf(false) }
    LaunchedEffect(id) {
        val (c, o) = repo.balanceCheckFor(id)
        check = c; own = o; editing = c == null
        way = if (c?.way == BalanceCheck.Way.CALL) 1 else 0
        number = c?.number ?: ""; text = c?.text ?: ""
        smsOn = repo.setting(app.trackit.data.Settings.SMS_ENABLED) == "1" &&
            (repo.setting(app.trackit.data.Settings.SMS_SENDERS) ?: "").split(',').any { it.trim().equals(a.bank, true) }
        loaded = true
    }
    val bank = a.bank.ifBlank { "the bank" }
    androidx.compose.material3.ModalBottomSheet(onDismissRequest = onDone, containerColor = Ink.surface) {
        Column(Modifier.padding(start = 20.dp, end = 20.dp, bottom = 24.dp).testTag("balance_sheet"), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                BankBadge(a.bank, bankColor(a.bank), 44.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("Ask $bank for the balance", style = T.titleS, color = Ink.text, maxLines = 2)
                    Text(Lookups.accountName(a), style = T.small, color = Ink.textMuted, maxLines = 1)
                }
                IconBtn("x", "Close", onDone)
            }
            if (!loaded) return@Column
            val c = check
            if (!editing && c != null) {
                Text(
                    when (c.way) {
                        BalanceCheck.Way.SMS -> "Opens Messages with \"${c.text}\" to ${c.number}. Tap Send there."
                        BalanceCheck.Way.CALL -> "Opens the phone app with ${c.number}. Call it, and $bank sends the balance by SMS."
                    },
                    style = T.body, color = Ink.text, modifier = Modifier.testTag("balance_how"),
                )
                if (c.note.isNotBlank() && !own) Text(c.note, style = T.small, color = Ink.textSecondary)
                Text(
                    "Use the SIM that is registered with $bank. When the reply comes, this balance updates by itself." +
                        if (!own && c.source.isNotBlank()) " Number from ${c.source}." else "",
                    style = T.small, color = Ink.textMuted,
                )
                if (!smsOn) Text("SMS reading is off for $bank, so the reply can't update the balance. Turn it on in Settings, SMS.", style = T.small, color = Ink.warning, modifier = Modifier.testTag("balance_sms_off"))
                if (noApp) Text("No app on this phone can open that. You can still send it yourself.", style = T.small, color = Ink.warning)
                ButtonPair(
                    if (own) "Change" else "Use another number", { editing = true },
                    if (c.way == BalanceCheck.Way.SMS) "Open Messages" else "Open dialer",
                    {
                        scope.launch { repo.markBalanceAsk(id) }
                        if (BalanceIntents.open(ctx, c)) onDone() else noApp = true
                    },
                )
            } else {
                Text(
                    if (check == null) "I couldn't find $bank's balance number on its own website, so it isn't filled in. Type it once from $bank's site or its welcome SMS, and it's kept for this account."
                    else "Type the number and message $bank gives for a balance check.",
                    style = T.small, color = Ink.textSecondary, modifier = Modifier.testTag("balance_setup"),
                )
                Segmented(listOf("Send an SMS", "Call"), way, { way = it })
                InkField(number, { number = it.filter { ch -> ch.isDigit() || ch == '+' || ch == ' ' } }, "Number", keyboard = androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.Phone))
                if (way == 0) InkField(text, { text = it.take(60) }, "Message, e.g. BAL")
                val ok = BalanceCheck.isValidNumber(number) && (way == 1 || text.isNotBlank())
                if (own && app.trackit.core.balance.BalanceChecks.forBank(a.bank) != null) ButtonPair("Use $bank's own", {
                    scope.launch { repo.setBalanceCheck(id, null); val (cc, o) = repo.balanceCheckFor(id); check = cc; own = o; editing = cc == null }
                }, "Save", {
                    if (ok) scope.launch {
                        val n = BalanceCheck(if (way == 0) BalanceCheck.Way.SMS else BalanceCheck.Way.CALL, BalanceCheck.cleanNumber(number), if (way == 0) text.trim() else "")
                        repo.setBalanceCheck(id, n); check = n; own = true; editing = false
                    }
                })
                else PrimaryButton("Save", {
                    scope.launch {
                        val n = BalanceCheck(if (way == 0) BalanceCheck.Way.SMS else BalanceCheck.Way.CALL, BalanceCheck.cleanNumber(number), if (way == 0) text.trim() else "")
                        repo.setBalanceCheck(id, n); check = n; own = true; editing = false
                    }
                }, enabled = ok)
            }
        }
    }
}
