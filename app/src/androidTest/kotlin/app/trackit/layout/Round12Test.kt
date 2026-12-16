package app.trackit.layout

import android.app.NotificationManager
import android.os.ParcelFileDescriptor
import android.os.PowerManager
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.work.WorkManager
import app.trackit.TrackitApp
import app.trackit.core.model.AccountKind
import app.trackit.core.model.TxnType
import app.trackit.core.sms.Instrument
import app.trackit.core.sms.ParsedSms
import app.trackit.core.sms.SmsReader
import app.trackit.core.sms.SmsResult
import app.trackit.data.Settings
import app.trackit.data.SmsInbox
import app.trackit.data.SmsRecordEntity
import app.trackit.data.SmsStatus
import app.trackit.e2e.Modem
import app.trackit.sms.SmsCatchUpWorker
import app.trackit.ui.nav.TrackitNav
import app.trackit.ui.screen.Routes
import app.trackit.ui.theme.TrackitTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/**
 * Round 12 on the phone (docs/round12-ids.txt): a bank message is never lost because the app wasn't reading when it
 * arrived. The alert is the owner's HDFC card UPI message word for word with its line breaks, with sample card
 * digits, UPI handles and references. tools/r7_gate.py --round 12 fails the build when an id has no passing check.
 */
@RunWith(AndroidJUnit4::class)
class Round12Test {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val tapp = ApplicationProvider.getApplicationContext<TrackitApp>()
    private val c get() = tapp.container
    private val ins = InstrumentationRegistry.getInstrumentation()
    private val screen = mutableStateOf<(@Composable () -> Unit)?>(null)
    private val generation = mutableIntStateOf(0)
    private val report = StringBuilder()
    private val failures = mutableListOf<String>()
    private var current = "start"

    private fun sh(cmd: String): String {
        val pfd = ins.uiAutomation.executeShellCommand(cmd)
        return ParcelFileDescriptor.AutoCloseInputStream(pfd).bufferedReader().use { it.readText() }
    }
    private fun <T> io(block: suspend () -> T): T = runBlocking(Dispatchers.IO) { block() }
    private fun settle(ms: Long = 1_200) {
        runCatching { rule.waitForIdle(); Thread.sleep(ms); rule.waitForIdle() }.onFailure { e ->
            val line = "FAIL error after \"$current\": ${e.javaClass.simpleName}: ${e.message?.take(200)}"
            report.appendLine(line); failures += line; Log.e("TrackitR12", line, e)
        }
    }
    private fun show(route: String) {
        rule.runOnUiThread { screen.value = { TrackitNav(c, route) }; generation.intValue++ }
        settle(2_200)
    }
    private fun shot(name: String) {
        ins.waitForIdleSync(); Thread.sleep(300)
        sh("mkdir -p /sdcard/Download/trackit-shots")
        sh("screencap -p /sdcard/Download/trackit-shots/r12-$name.png")
    }
    private fun item(id: String, what: String, ok: Boolean, detail: String = "", picture: Boolean = false) {
        current = "$id $what"
        val line = (if (ok) "PASS" else "FAIL") + " $id $what" + if (!ok && detail.isNotEmpty()) " · $detail" else ""
        report.appendLine(line)
        if (ok) Log.i("TrackitR12", line) else { Log.e("TrackitR12", line); failures += line }
        if (picture) shot(id.lowercase() + "-" + what.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-').take(40))
    }
    private fun walkTexts(n: SemanticsNode, out: MutableList<String>) {
        n.config.getOrNull(SemanticsProperties.Text)?.forEach { out += it.text }
        n.config.getOrNull(SemanticsProperties.ContentDescription)?.forEach { out += it }
        n.children.forEach { walkTexts(it, out) }
    }
    private fun texts(): List<String> {
        val out = mutableListOf<String>()
        rule.onAllNodes(isRoot(), useUnmergedTree = true).fetchSemanticsNodes().forEach { walkTexts(it, out) }
        return out
    }
    private fun has(s: String) = texts().any { s in it }
    private fun waitHas(s: String, ms: Long = 8_000): Boolean {
        val end = System.currentTimeMillis() + ms
        // The section looks again every few seconds; waiting for idle lets the test clock run its timer.
        while (System.currentTimeMillis() < end) { runCatching { rule.waitForIdle() }; if (has(s)) return true; Thread.sleep(250) }
        return has(s)
    }
    private fun count(tag: String) = rule.onAllNodes(hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNodes().size
    private fun waitTag(tag: String, ms: Long = 8_000): Boolean {
        val end = System.currentTimeMillis() + ms
        while (System.currentTimeMillis() < end) { if (count(tag) > 0) return true; Thread.sleep(250) }
        return count(tag) > 0
    }
    private fun scrollTo(tag: String) = runCatching { rule.onAllNodes(hasTestTag(tag), useUnmergedTree = true)[0].performScrollTo(); settle(500) }
    private fun tap(tag: String): Boolean = runCatching {
        val nodes = rule.onAllNodes(hasTestTag(tag), useUnmergedTree = true)
        if (nodes.fetchSemanticsNodes().isEmpty()) return false
        nodes[0].apply { runCatching { performScrollTo() } }.performClick(); settle(900); true
    }.getOrDefault(false)
    private fun seen() = texts().distinct().take(50).joinToString(" | ")

    private val dm = DateTimeFormatter.ofPattern("dd-MM")
    /** His alert as his phone shows it, one part per line; only the card digits, handle and reference are samples. */
    private fun his(rupees: String, handle: String, ref: String, day: LocalDate) = listOf(
        "Txn Rs.$rupees", "On HDFC Bank Card 4417", "At *$handle", "by UPI $ref", "On ${day.format(dm)}",
        "Not You?", "Call 18002586161/SMS BLOCK", "CC 4417 to 7308080808",
    ).joinToString("\n")

    private fun live(paise: Long) = io { c.db.sms().all() }.filter { it.amountPaise == paise && it.status != SmsStatus.IGNORED }
    /** The phone's own messages app stores a message a few seconds after it arrives; wait for it before a catch-up reads the inbox. */
    private fun inInbox(ref: String, ms: Long = 60_000): Boolean {
        val end = System.currentTimeMillis() + ms
        while (System.currentTimeMillis() < end) {
            if (app.trackit.sms.SmsAccess.readInbox(tapp, System.currentTimeMillis() - 24 * 3_600_000L).any { it.body.contains(ref) }) return true
            Thread.sleep(500)
        }
        return false
    }
    private fun waitLive(paise: Long, ms: Long = 45_000): SmsRecordEntity? {
        val end = System.currentTimeMillis() + ms
        while (System.currentTimeMillis() < end) { live(paise).firstOrNull()?.let { return it }; Thread.sleep(400) }
        return live(paise).firstOrNull()
    }
    private fun notified(nm: NotificationManager, vararg bits: String): Boolean {
        for (i in 0 until 50) {
            if (nm.activeNotifications.any { n -> val x = n.notification.extras; "${x.getCharSequence("android.title")} ${x.getCharSequence("android.text")} ${x.getCharSequence("android.bigText")}".let { s -> bits.all { s.contains(it, true) } } }) return true
            Thread.sleep(200)
        }
        return false
    }
    private fun logLines() = io { c.sms.readLog() }
    private fun parsed(body: String, day: LocalDate): ParsedSms? = (SmsReader.read("VM-HDFCBK-S", body, day) as? SmsResult.Parsed)?.sms
    private fun reading(on: Boolean) = io { c.repo.putSetting(Settings.SMS_ENABLED, if (on) "1" else "0") }

    @Test fun round12Items() {
        rule.runOnUiThread { rule.activity.enableEdgeToEdge() }
        rule.setContent { TrackitTheme { Box(Modifier.fillMaxSize().background(Color(0xFF1A1714))) { key(generation.intValue) { screen.value?.invoke() } } } }
        rule.waitForIdle()
        SampleData.seed(c)
        val today = LocalDate.now()
        val pkg = tapp.packageName
        for (p in listOf("RECEIVE_SMS", "READ_SMS", "POST_NOTIFICATIONS")) sh("pm grant $pkg android.permission.$p")
        io {
            val on = (c.db.settings().get(Settings.SMS_SENDERS) ?: "").split(',').filter { it.isNotBlank() }.toSet() + c.sms.senderKey("VM-HDFCBK-S")
            c.repo.putSetting(Settings.SMS_SENDERS, on.joinToString(","))
        }
        reading(true)
        val nm = tapp.getSystemService(NotificationManager::class.java)

        // ===== R12-1a/b: the reader on his exact wording =====
        val body80 = his("80.00", "5150@ptybl", "790542180001", today)
        val p = parsed(body80, today)
        item("R12-1a", "His alert with its line breaks is an ₹80 spend on HDFC credit card 4417 to the UPI handle, dated today",
            p != null && p.amount.paise == 80_00L && p.instrument == Instrument.CREDIT_CARD && p.last4 == "4417" &&
                p.payee?.contains("5150@ptybl") == true && p.date == today && !p.guessed, "p=$p")
        val crlf = parsed(body80.replace("\n", "\r\n"), today)
        val flat = parsed(body80.replace("\n", " "), today)
        val y = today.minusDays(1)
        val p45 = parsed(his("45.00", "1289@ybl", "671546330001", y), y)
        item("R12-1b", "The same alert with Windows line breaks, on one line, and the ₹45 one read the same",
            crlf?.amount?.paise == 80_00L && crlf.last4 == "4417" && flat?.amount?.paise == 80_00L && flat.last4 == "4417" &&
                p45?.amount?.paise == 45_00L && p45.instrument == Instrument.CREDIT_CARD && p45.date == y, "crlf=$crlf flat=$flat p45=$p45")

        // ===== R12-1c: the real path, through the phone's modem, line breaks and all =====
        nm.cancelAll()
        Modem.send("VM-HDFCBK-S", body80, System.currentTimeMillis(), 31)
        val rec = waitLive(80_00)
        item("R12-1c", "Sent through the modem, it is caught as it arrives: ₹80 spend on HDFC card 4417, payee the UPI handle",
            rec != null && rec.type == TxnType.EXPENSE && rec.instrument == "CREDIT_CARD" && rec.last4 == "4417" && rec.bank == "HDFC" &&
                rec.payee?.contains("5150@ptybl", true) == true, "rec=$rec log=${logLines()}")
        item("R12-1c", "A notification shows for it", notified(nm, "80"),
            nm.activeNotifications.joinToString { "${it.notification.extras.getCharSequence("android.title")}" })
        val tid = rec?.let { io { c.sms.confirmSuggested(it.id) } }
        val t = io { c.db.txns().all() }.firstOrNull { it.id == tid }
        val acct = t?.accountId?.let { a -> io { c.db.accounts().all() }.firstOrNull { it.id == a } }
        item("R12-1c", "Confirmed, it sits on the HDFC card 4417 account and counts as spending",
            t != null && t.type == TxnType.EXPENSE && acct?.kind == AccountKind.CREDIT_CARD && acct.last4 == "4417" && t.countsInCap, "txn=$t acct=$acct")
        val first = logLines().firstOrNull()
        item("R12-3c", "The reading log has it: HDFC, its time, added",
            first != null && first.bank == "HDFC" && first.outcome == SmsInbox.Outcome.ADDED && kotlin.math.abs(first.atMillis - System.currentTimeMillis()) < 10 * 60_000L, "log=${logLines()}")

        // ===== R12-2c: the regular check is hourly =====
        val infos = WorkManager.getInstance(tapp).getWorkInfosForUniqueWork("sms-catch-up").get()
        item("R12-2c", "The regular check of the inbox runs every hour",
            infos.any { it.tags.contains(SmsCatchUpWorker.PERIOD_TAG) && it.periodicityInfo?.repeatIntervalMillis == 3_600_000L },
            "work=${infos.map { "${it.state}/${it.tags}/${it.periodicityInfo?.repeatIntervalMillis}" }}")

        // ===== R12-2b: a message missed while newer ones were read is still found by the regular check =====
        reading(false)
        Modem.send("VM-HDFCBK-S", his("82.00", "5152@ptybl", "790542180003", today), System.currentTimeMillis(), 33)
        Thread.sleep(8_000)
        val missed82 = live(82_00).isEmpty() && logLines().firstOrNull()?.outcome == SmsInbox.Outcome.READING_OFF
        item("R12-3c", "A message that arrives while reading is off is logged as such, and adds nothing", missed82, "log=${logLines()} recs=${live(82_00)}")
        val in82 = inInbox("790542180003")
        reading(true)
        // A newer message already read: the old check only looked back 2 days from it.
        val later = System.currentTimeMillis() + 5 * 24 * 3_600_000L
        val fake = io { c.db.sms().insert(SmsRecordEntity(sender = "HDFCBK", body = "", bodyHash = "r12-later-$later", receivedAt = later, status = SmsStatus.IGNORED, bank = null, type = null, amountPaise = null, last4 = null, instrument = null, payee = null, ref = null, balancePaise = null)) }
        SmsCatchUpWorker.runNow(tapp, quiet = false)
        val r82 = waitLive(82_00)
        item("R12-2b", "The regular check still finds it when a newer message was already read (looks back 3 days)",
            r82 != null && r82.last4 == "4417" && r82.instrument == "CREDIT_CARD", "rec=$r82 inInbox=$in82")
        io { c.db.sms().deleteRecord(fake) }

        // ===== R12-3a/b/d: the health check in Bank SMS =====
        val pm = tapp.getSystemService(PowerManager::class.java)
        sh("dumpsys deviceidle whitelist -$pkg")
        Thread.sleep(500)
        show(Routes.SMS_SENDERS)
        scrollTo("sms_health")
        val shown = waitTag("sms_health") && waitTag("sms_health_access") && count("sms_health_banks") > 0 && count("sms_health_battery") > 0 && count("sms_health_notify") > 0
        item("R12-3a", "Bank SMS shows SMS access, banks read, battery and notifications", shown, seen(), picture = true)
        item("R12-3a", "Each says what it is now: SMS allowed, banks picked, notifications on",
            has("Allowed") && texts().any { Regex("\\d+ picked").containsMatchIn(it) } && has("Notifications"), seen())
        val optimised = !pm.isIgnoringBatteryOptimizations(pkg)
        scrollTo("sms_health_battery")
        item("R12-3b", "With the battery optimised, it says the phone may stop reading and offers Track-it's settings",
            optimised && waitHas("Optimised") && has("may stop Track-it") && count("sms_health_settings") > 0, "optimised=$optimised ${seen()}", picture = true)
        sh("dumpsys deviceidle whitelist +$pkg")
        val freed = pm.isIgnoringBatteryOptimizations(pkg)
        // The section looks again every 4 seconds; the test clock only moves when told to.
        rule.mainClock.advanceTimeBy(5_000)
        settle(1_500)
        rule.mainClock.advanceTimeBy(5_000)
        settle(1_500)
        item("R12-3b", "Once set to unrestricted, it says so and the warning goes",
            freed && waitHas("Unrestricted", 15_000) && !has("may stop Track-it"), "freed=$freed ${seen()}", picture = true)
        scrollTo("sms_log_line")
        item("R12-3c", "Last bank messages lists HDFC with time and outcome",
            waitTag("sms_log_line") && has("HDFC") && (has("added") || has("reading bank SMS is off")), seen(), picture = true)
        val stored = io { c.db.settings().get(Settings.SMS_LOG) }.orEmpty()
        item("R12-3c", "The log keeps no words of any message",
            stored.isNotEmpty() && listOf("ptybl", "Txn", "BLOCK", "UPI", "Rs.").none { stored.contains(it, true) }, "log=$stored")
        io { c.db.settings().put(app.trackit.data.SettingEntity(Settings.SMS_LAST_SCAN, "0")) }
        reading(false)
        Modem.send("VM-HDFCBK-S", his("83.00", "5153@ptybl", "790542180004", today), System.currentTimeMillis(), 34)
        Thread.sleep(8_000)
        val in83 = inInbox("790542180004")
        reading(true)
        scrollTo("sms_check_now")
        val tapped = tap("sms_check_now")
        val r83 = waitLive(83_00)
        val scanned = io { c.sms.lastScanned() } ?: 0L
        item("R12-3d", "Check recent messages now finds a message the app missed and records when it last looked",
            tapped && r83 != null && System.currentTimeMillis() - scanned < 5 * 60_000L, "tapped=$tapped rec=$r83 scanned=$scanned inInbox=$in83")
        settle(4_500)
        scrollTo("sms_health_last")
        item("R12-3d", "It shows when messages were last checked", waitHas("Messages last checked"), seen(), picture = true)
        sh("dumpsys deviceidle whitelist -$pkg")

        // ===== R12-2d: found again, it adds nothing =====
        val before = live(80_00).size to io { c.db.txns().all() }.count { it.amountPaise == 80_00L }
        SmsCatchUpWorker.checkWeek(tapp)
        Thread.sleep(12_000)
        val after = live(80_00).size to io { c.db.txns().all() }.count { it.amountPaise == 80_00L }
        item("R12-2d", "Checking the week again adds nothing for a message already read", before == after && after.first == 1, "before=$before after=$after")

        // ===== R12-2a: opening the app finds a message it missed, with a notification =====
        reading(false)
        Modem.send("VM-HDFCBK-S", his("81.00", "5151@ptybl", "790542180002", today), System.currentTimeMillis(), 32)
        Thread.sleep(8_000)
        val notYet = live(81_00).isEmpty()
        val in81 = inInbox("790542180002")
        reading(true)
        io { c.db.settings().put(app.trackit.data.SettingEntity(Settings.SMS_LAST_SCAN, "0")) }
        nm.cancelAll()
        sh("am start -W -n $pkg/app.trackit.MainActivity")
        val r81 = waitLive(81_00)
        item("R12-2a", "A message the app did not read when it arrived is found when the app is opened",
            notYet && r81 != null && r81.last4 == "4417" && r81.payee?.contains("5151@ptybl", true) == true, "notYet=$notYet rec=$r81 inInbox=$in81")
        item("R12-2a", "It shows a notification", notified(nm, "81"),
            nm.activeNotifications.joinToString { "${it.notification.extras.getCharSequence("android.title")}" })
        sh("input keyevent KEYCODE_BACK")
        Thread.sleep(1_000)

        val out = File(tapp.getExternalFilesDir(null), "r12-report.txt")
        out.writeText(report.toString())
        sh("mkdir -p /sdcard/Download/trackit-shots")
        sh("cp ${out.absolutePath} /sdcard/Download/trackit-shots/r12-report.txt")
        Log.i("TrackitR12", "r12-report done: ${failures.size} failed")
        assertTrue("Round 12 items failed:\n" + failures.joinToString("\n"), failures.isEmpty())
    }
}
