package app.trackit.layout

import android.app.NotificationManager
import android.content.Intent
import android.os.ParcelFileDescriptor
import android.provider.Telephony
import android.util.Log
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.trackit.Pdu
import app.trackit.TrackitApp
import app.trackit.core.model.AccountKind
import app.trackit.core.model.TxnType
import app.trackit.data.RecurringEntity
import app.trackit.data.RecurringKind
import app.trackit.data.Settings
import app.trackit.data.SmsStatus
import app.trackit.sms.SmsReceiver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/**
 * Round 8 on the phone (docs/round8-ids.txt): card AutoPay and e-mandate alerts. The first message is the owner's
 * HDFC Netflix AutoPay alert word for word, with sample card digits and mandate id. tools/r7_gate.py --round 8 fails
 * the build when an id has no passing check here.
 */
@RunWith(AndroidJUnit4::class)
class Round8Test {
    private val tapp = ApplicationProvider.getApplicationContext<TrackitApp>()
    private val c get() = tapp.container
    private val ins = InstrumentationRegistry.getInstrumentation()
    private val report = StringBuilder()
    private val failures = mutableListOf<String>()

    private fun sh(cmd: String): String {
        val pfd = ins.uiAutomation.executeShellCommand(cmd)
        return ParcelFileDescriptor.AutoCloseInputStream(pfd).bufferedReader().use { it.readText() }
    }
    private fun item(id: String, what: String, ok: Boolean, detail: String = "") {
        val line = (if (ok) "PASS" else "FAIL") + " $id $what" + if (!ok && detail.isNotEmpty()) " · $detail" else ""
        report.appendLine(line)
        if (ok) Log.i("TrackitR8", line) else { Log.e("TrackitR8", line); failures += line }
    }
    private fun <T> io(block: suspend () -> T): T = runBlocking(Dispatchers.IO) { block() }

    private val dmy = DateTimeFormatter.ofPattern("dd/MM/yyyy")
    private fun autopay(payee: String, amount: String, day: LocalDate, card: String = "4417") =
        "AutoPay (E-mandate) Success! For $payee Txn Amt:INR$amount Dt:${day.format(dmy)} Via:HDFC Bank CC $card " +
            "Mandate ID: SAMPLE01 For queries/block+reissue, Call 18002586161/SMS BLOCK CC $card to 7308080808"

    private fun live(amount: Long) = io { c.db.sms().all() }.filter { it.amountPaise == amount && it.status != SmsStatus.IGNORED }
    private fun txns(amount: Long) = io { c.db.txns().all() }.filter { it.amountPaise == amount }

    @Test fun round8Items() {
        SampleData.seed(c)
        val today = LocalDate.now()
        val now = System.currentTimeMillis()
        io {
            c.repo.putSetting(Settings.SMS_ENABLED, "1")
            val on = (c.db.settings().get(Settings.SMS_SENDERS) ?: "").split(',').filter { it.isNotBlank() }.toSet() + c.sms.senderKey("JM-HDFCBK-S")
            c.repo.putSetting(Settings.SMS_SENDERS, on.joinToString(","))
        }

        // ===== R8-3: the message as Android hands it over (two parts, as a long SMS arrives) shows a notification =====
        sh("pm grant ${tapp.packageName} android.permission.POST_NOTIFICATIONS")
        val nm = tapp.getSystemService(NotificationManager::class.java)
        nm.cancelAll()
        val music = autopay("SAMPLE MUSIC", "119.00", LocalDate.parse("2026-12-11"))
        val cut = music.indexOf(" Mandate ID")
        val intent = Intent(Telephony.Sms.Intents.SMS_RECEIVED_ACTION)
            .putExtra("pdus", arrayOf<Any>(Pdu.deliver("JM-HDFCBK-S", music.substring(0, cut)), Pdu.deliver("JM-HDFCBK-S", music.substring(cut))))
            .putExtra("format", "3gpp")
        SmsReceiver().onReceive(tapp, intent)
        var rec = live(119_00).firstOrNull()
        for (i in 0 until 50) { if (rec != null) break; Thread.sleep(200); rec = live(119_00).firstOrNull() }
        item("R8-3", "The AutoPay alert arriving on the phone is read as a ₹119 spend at Sample Music",
            rec != null && rec.type == TxnType.EXPENSE && rec.payee == "Sample Music", "rec=$rec")
        var shown = false
        for (i in 0 until 40) {
            shown = nm.activeNotifications.any { n -> val x = n.notification.extras; "${x.getCharSequence("android.title")} ${x.getCharSequence("android.text")}".let { "119" in it && it.contains("Sample Music", true) } }
            if (shown) break
            Thread.sleep(200)
        }
        item("R8-3", "A notification shows for it, as for any other spend", shown,
            nm.activeNotifications.joinToString { "${it.notification.extras.getCharSequence("android.title")}" })

        // ===== R8-1 and R8-2: his HDFC Netflix AutoPay alert =====
        val netflix = autopay("NETFLIX", "649.00", today)
        val id = io { c.sms.ingest("JM-HDFCBK-S", netflix, now - 60_000) }
        val r = live(649_00)
        item("R8-1", "His HDFC AutoPay Success message becomes one spend: ₹649 at Netflix, dated today",
            id != null && r.size == 1 && r[0].type == TxnType.EXPENSE && r[0].payee == "Netflix", "id=$id recs=${r.map { "${it.type}/${it.payee}/${it.status}" }}")
        item("R8-2", "It is read as HDFC credit card ending 4417", r.firstOrNull()?.let { it.instrument == "CREDIT_CARD" && it.last4 == "4417" && it.bank == "HDFC" } == true,
            "rec=${r.firstOrNull()}")
        val tid = io { c.sms.confirmSuggested(r.first().id) }
        val t = io { c.db.txns().all() }.firstOrNull { it.id == tid }
        val acct = t?.accountId?.let { a -> io { c.db.accounts().all() }.firstOrNull { it.id == a } }
        item("R8-2", "Confirmed, the spend sits on the HDFC card 4417 account and counts as spending",
            t != null && t.type == TxnType.EXPENSE && acct?.kind == AccountKind.CREDIT_CARD && acct.last4 == "4417" && c.clock.dateTime(t.atMillis).toLocalDate() == today,
            "txn=$t acct=$acct")
        val before = io { c.db.sms().all() }.size
        io { c.sms.ingest("JM-HDFCBK-S", netflix.replace("Success!", "Failed!"), now - 50_000) }
        io { c.sms.ingest("JM-HDFCBK-S", "AutoPay (E-mandate) Alert! INR649.00 will be debited on ${today.plusDays(1).format(dmy)} for NETFLIX via HDFC Bank CC 4417.", now - 40_000) }
        io { c.sms.ingest("JM-HDFCBK-S", "E-mandate for NETFLIX successfully registered on HDFC Bank CC 4417. Max Amt Rs 15000.", now - 30_000) }
        item("R8-1", "Failed, upcoming and set-up mandate messages add nothing", live(649_00).size == 1 && txns(649_00).size == 1 && io { c.db.sms().all() }.size == before + 3,
            "live=${live(649_00).size} txns=${txns(649_00).size}")

        // ===== R8-4: old alerts sent again =====
        val txBefore = txns(649_00).size
        io { c.sms.ingest("JM-HDFCBK-S", netflix, now + 26 * 3_600_000L) }
        item("R8-4", "The same alert sent again a day later adds nothing", live(649_00).size == 1 && txns(649_00).size == txBefore,
            "live=${live(649_00).size} txns=${txns(649_00).size}")
        val past = today.minusDays(20)
        val pastAt = c.clock.millis(past.atTime(9, 30))
        io { c.sms.ingest("JM-HDFCBK-S", autopay("SAMPLE NEWS", "99.00", past), pastAt) }
        val shortCopy = "AutoPay (E-mandate) Success! For SAMPLE NEWS Txn Amt:INR99.00 Dt:${past.format(dmy)} Via:HDFC Bank CC 4417"
        io { c.sms.ingest("JM-HDFCBK-S", shortCopy, now - 20_000) }
        item("R8-4", "An alert dated 20 days back, sent again today in other words, matches the one read then and adds nothing",
            live(99_00).size == 1, "recs=${live(99_00).map { "${it.receivedAt}/${it.payee}" }}")
        io { c.sms.ingest("JM-HDFCBK-S", autopay("SAMPLE CAFE", "60.00", today), now - 15_000) }
        io { c.sms.ingest("JM-HDFCBK-S", autopay("SAMPLE CAFE", "60.00", today), now - 10_000 + 120_000) }
        item("R8-4", "Two real payments of the same amount minutes apart are both kept", live(60_00).size == 2, "recs=${live(60_00).size}")

        // ===== R8-5: AutoPay links to a repeating subscription, never counted twice =====
        val card = acct?.id
        // Posted first by the app on its day, then the bank's alert arrives.
        val stream = io { c.repo.saveRecurring(RecurringEntity(name = "Sample Stream", kind = RecurringKind.SUBSCRIPTION, amountPaise = 349_00, accountId = card, dayOfMonth = today.dayOfMonth, startDate = today.toString(), matchText = "sample stream"), emptyList()) }
        io { c.repo.postDueRecurring() }
        io { c.sms.ingest("JM-HDFCBK-S", autopay("SAMPLE STREAM", "349.00", today), now - 5_000) }
        io { c.repo.postDueRecurring() }
        val st = txns(349_00)
        item("R8-5", "Subscription posted first, then its AutoPay alert: one ₹349 spend, linked to the subscription",
            st.size == 1 && st[0].recurringId == stream && st[0].smsId != null, "txns=${st.map { "${it.type}/${it.recurringId}/${it.smsId}/${it.source}" }}")
        // The alert first, then the app's own posting run.
        val cloud = io { c.repo.saveRecurring(RecurringEntity(name = "Sample Cloud", kind = RecurringKind.SUBSCRIPTION, amountPaise = 199_00, accountId = card, dayOfMonth = today.dayOfMonth, startDate = today.toString(), matchText = "sample cloud"), emptyList()) }
        io { c.sms.ingest("JM-HDFCBK-S", autopay("SAMPLE CLOUD", "199.00", today), now - 3_000) }
        io { c.repo.postDueRecurring() }
        io { c.repo.postDueRecurring() }
        val cl = txns(199_00)
        item("R8-5", "AutoPay alert first, then the posting run: still one ₹199 spend, linked to the subscription",
            cl.size == 1 && cl[0].recurringId == cloud && cl[0].type == TxnType.EXPENSE, "txns=${cl.map { "${it.type}/${it.recurringId}/${it.smsId}/${it.source}" }}")
        // The alert sent again the next day still adds nothing.
        io { c.sms.ingest("JM-HDFCBK-S", autopay("SAMPLE CLOUD", "199.00", today), now + 26 * 3_600_000L) }
        item("R8-5", "A re-sent copy of a subscription's alert adds no second spend", txns(199_00).size == 1, "txns=${txns(199_00).size}")

        val out = File(tapp.getExternalFilesDir(null), "r8-report.txt")
        out.writeText(report.toString())
        sh("mkdir -p /sdcard/Download/trackit-shots")
        sh("cp ${out.absolutePath} /sdcard/Download/trackit-shots/r8-report.txt")
        Log.i("TrackitR8", "r8-report done: ${failures.size} failed")
        assertTrue("Round 8 items failed:\n" + failures.joinToString("\n"), failures.isEmpty())
    }
}
