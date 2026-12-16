package app.trackit.ui.screen

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings as AndroidSettings
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.background
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import app.trackit.container
import app.trackit.data.SmsInbox
import app.trackit.sms.SmsAccess
import app.trackit.sms.SmsCatchUpWorker
import app.trackit.ui.component.CapsLabel
import app.trackit.ui.component.SecondaryButton
import app.trackit.ui.theme.Ink
import app.trackit.ui.theme.T
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** R12-3: what the phone lets Track-it do with bank messages, and what became of the last few. */
data class SmsHealth(
    val smsAllowed: Boolean,
    val reading: Boolean,
    val banks: Int,
    val notificationsOn: Boolean,
    val batteryFree: Boolean,
    val lastScan: Long?,
    val log: List<SmsInbox.LogLine>,
) {
    /** The checks that can stop messages being caught, in the order worth fixing. */
    val problems: List<String> get() = buildList {
        if (!smsAllowed) add("SMS access is off, so no bank message can be read.")
        if (!reading || banks == 0) add("No bank is picked, so messages are not read.")
        if (!batteryFree) add("Battery is set to optimised. The phone may stop Track-it from reading a message when it arrives.")
        if (!notificationsOn) add("Notifications are off, so a caught spend shows no alert.")
    }

    companion object {
        suspend fun read(ctx: Context): SmsHealth = withContext(Dispatchers.IO) {
            val inbox = ctx.container.sms
            val on = inbox.enabledBanks()
            val pm = ctx.getSystemService(Context.POWER_SERVICE) as PowerManager
            SmsHealth(
                smsAllowed = SmsAccess.granted(ctx),
                reading = on != null,
                banks = on?.size ?: 0,
                notificationsOn = NotificationManagerCompat.from(ctx).areNotificationsEnabled(),
                batteryFree = pm.isIgnoringBatteryOptimizations(ctx.packageName),
                lastScan = inbox.lastScanned(),
                log = inbox.readLog(),
            )
        }

        private val fmt = DateTimeFormatter.ofPattern("d MMM, h:mm a", Locale.ENGLISH)
        fun time(millis: Long): String = Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).format(fmt).replace("AM", "am").replace("PM", "pm")
    }
}

@Composable
fun SmsHealthSection(modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    var tick by remember { mutableIntStateOf(0) }
    var h by remember { mutableStateOf<SmsHealth?>(null) }
    var checking by remember { mutableStateOf(false) }
    // Coming back from the phone's settings: look again at once.
    val owner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    androidx.compose.runtime.DisposableEffect(owner) {
        val obs = androidx.lifecycle.LifecycleEventObserver { _, e -> if (e == androidx.lifecycle.Lifecycle.Event.ON_RESUME) tick++ }
        owner.lifecycle.addObserver(obs)
        onDispose { owner.lifecycle.removeObserver(obs) }
    }
    LaunchedEffect(tick) {
        h = SmsHealth.read(ctx)
        // Coming back from the phone's settings changes these, so look again now and then.
        delay(4_000); tick++
    }
    val s = h ?: return
    Column(modifier.fillMaxWidth().testTag("sms_health"), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        CapsLabel("Is it reading your messages?", Modifier.padding(top = 8.dp))
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).border(1.dp, Ink.outline, RoundedCornerShape(16.dp)).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Check("SMS access", s.smsAllowed, if (s.smsAllowed) "Allowed" else "Off", "sms_health_access")
            Check("Banks read", s.reading && s.banks > 0, if (s.reading && s.banks > 0) "${s.banks} picked" else "None", "sms_health_banks")
            Check("Battery", s.batteryFree, if (s.batteryFree) "Unrestricted" else "Optimised", "sms_health_battery")
            Check("Notifications", s.notificationsOn, if (s.notificationsOn) "On" else "Off", "sms_health_notify")
            if (s.problems.isNotEmpty()) {
                Text(s.problems.first(), style = T.small, color = Ink.warning, modifier = Modifier.testTag("sms_health_problem"))
                SecondaryButton("Open Track-it's phone settings", {
                    ctx.startActivity(Intent(AndroidSettings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + ctx.packageName)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }, Modifier.fillMaxWidth().testTag("sms_health_settings"))
            }
            Text(
                s.lastScan?.let { "Messages last checked ${SmsHealth.time(it)}" } ?: "Messages not checked yet",
                style = T.small, color = Ink.textMuted, modifier = Modifier.testTag("sms_health_last"),
            )
            SecondaryButton(if (checking) "Checking the last 7 days…" else "Check recent messages now", {
                checking = true
                SmsCatchUpWorker.checkWeek(ctx)
            }, Modifier.fillMaxWidth().testTag("sms_check_now"))
        }
        if (s.log.isNotEmpty()) {
            CapsLabel("Last bank messages", Modifier.padding(top = 4.dp))
            for (l in s.log.take(6)) Row(Modifier.fillMaxWidth().testTag("sms_log_line"), verticalAlignment = Alignment.CenterVertically) {
                Text(l.bank, style = T.label, color = Ink.text, modifier = Modifier.width(64.dp))
                Text(SmsHealth.time(l.atMillis), style = T.label, color = Ink.textSecondary, modifier = Modifier.weight(1f))
                Text(l.outcome.text, style = T.label, color = if (l.outcome == SmsInbox.Outcome.ADDED) Ink.wealth else Ink.textMuted)
            }
        }
    }
}

@Composable
private fun Check(label: String, ok: Boolean, value: String, tag: String) {
    Row(Modifier.fillMaxWidth().testTag(tag), verticalAlignment = Alignment.CenterVertically) {
        Spacer(Modifier.size(8.dp).clip(CircleShape).background(if (ok) Ink.wealth else Ink.warning))
        Spacer(Modifier.width(10.dp))
        Text(label, style = T.body, color = Ink.text, modifier = Modifier.weight(1f))
        Text(value, style = T.label, color = if (ok) Ink.textSecondary else Ink.warning)
    }
}
