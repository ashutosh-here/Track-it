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
 * Round 9 on the phone (docs/round9-ids.txt): card spends with no debit word, and the Review fallback for new
 * wordings. The first message is the owner's HDFC UPI-on-card alert word for word, with sample card digits; the
 * other messages are samples. tools/r7_gate.py --round 9 fails the build when an id has no passing check here.
 */
@RunWith(AndroidJUnit4::class)
class Round9Test {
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
        if (ok) Log.i("TrackitR9", line) else { Log.e("TrackitR9", line); failures += line }
    }
    private fun <T> io(block: suspend () -> T): T = runBlocking(Dispatchers.IO) { block() }

    private val dm = DateTimeFormatter.ofPattern("dd-MM")
    private val dmy = DateTimeFormatter.ofPattern("dd/MM/yy")
    private fun his(amount: String, day: LocalDate, ref: String = "671546339355") =
        "Txn Rs.$amount On HDFC Bank Card 4417 At *1289@ybl by UPI $ref On ${day.format(dm)} Not You? " +
            "Call 18002586161/ SMS BLOCK CC 4417 to 7308080808"

    private fun live(amount: Long) = io { c.db.sms().all() }.filter { it.amountPaise == amount && it.status != SmsStatus.IGNORED }
    private fun txns(amount: Long) = io { c.db.txns().all() }.filter { it.amountPaise == amount }
    private fun notified(nm: NotificationManager, vararg bits: String): Boolean {
        for (i in 0 until 40) {
            if (nm.activeNotifications.any { n -> val x = n.notification.extras; "${x.getCharSequence("android.title")} ${x.getCharSequence("android.text")} ${x.getCharSequence("android.bigText")}".let { s -> bits.all { s.contains(it, true) } } }) return true
            Thread.sleep(200)
        }
        return false
    }

    @Test fun round9Items() {
        SampleData.seed(c)
        val today = LocalDate.now()
        val now = System.currentTimeMillis()
        io {
            c.repo.putSetting(Settings.SMS_ENABLED, "1")
            val on = (c.db.settings().get(Settings.SMS_SENDERS) ?: "").split(',').filter { it.isNotBlank() }.toSet() +
                listOf("VM-HDFCBK-S", "AD-SBICRD", "AX-AXISBK", "VM-ICICIT").map { c.sms.senderKey(it) }
            c.repo.putSetting(Settings.SMS_SENDERS, on.joinToString(","))
        }
        sh("pm grant ${tapp.packageName} android.permission.POST_NOTIFICATIONS")
        val nm = tapp.getSystemService(NotificationManager::class.java)

        // ===== R9-1: his message as Android hands it over (the PDU carries 11 Dec as its time) =====
        nm.cancelAll()
        val pduDay = LocalDate.parse("2026-12-11")
        val msg = his("45.00", pduDay)
        val intent = Intent(Telephony.Sms.Intents.SMS_RECEIVED_ACTION)
            .putExtra("pdus", arrayOf<Any>(Pdu.deliver("VM-HDFCBK-S", msg))).putExtra("format", "3gpp")
        SmsReceiver().onReceive(tapp, intent)
        var rec = live(45_00).firstOrNull()
        for (i in 0 until 50) { if (rec != null) break; Thread.sleep(200); rec = live(45_00).firstOrNull() }
        item("R9-1", "His HDFC Txn Rs alert arriving on the phone is read as a ₹45 spend on HDFC card 4417",
            rec != null && rec.type == TxnType.EXPENSE && rec.instrument == "CREDIT_CARD" && rec.last4 == "4417" && rec.bank == "HDFC", "rec=$rec")
        item("R9-1", "The payee is the UPI handle, not BLOCK or a phone number",
            rec?.payee?.contains("1289@ybl", true) == true, "payee=${rec?.payee}")
        item("R9-1", "A notification shows for it", notified(nm, "45"),
            nm.activeNotifications.joinToString { "${it.notification.extras.getCharSequence("android.title")}" })
        val tid = rec?.let { io { c.sms.confirmSuggested(it.id) } }
        val t = io { c.db.txns().all() }.firstOrNull { it.id == tid }
        val acct = t?.accountId?.let { a -> io { c.db.accounts().all() }.firstOrNull { it.id == a } }
        item("R9-1", "Confirmed, it sits on the HDFC card 4417 account, dated 11 Dec, and counts as spending",
            t != null && t.type == TxnType.EXPENSE && acct?.kind == AccountKind.CREDIT_CARD && acct.last4 == "4417" &&
                c.clock.dateTime(t.atMillis).toLocalDate() == pduDay && t.countsInCap, "txn=$t acct=$acct")

        // ===== R9-4: sibling formats (samples) =====
        val siblings = listOf(
            Triple("VM-HDFCBK-S", "Sent Rs.251.00 From HDFC Bank A/C *6630 To SAMPLE SHOP On ${today.format(dmy)} Ref 634512345678", 251_00L),
            Triple("VM-HDFCBK-S", "Spent Rs.1,297.00 On HDFC Bank Card 4417 At SAMPLE STORE On ${today}:18:41:00", 1297_00L),
            Triple("AD-SBICRD", "Txn of Rs.321.00 on SBI Credit Card ending 5521 at SAMPLE STORE on ${today.format(dmy)}.", 321_00L),
            Triple("AX-AXISBK", "INR 561.00 spent on Axis Bank Card no. XX5521 at SAMPLE CAFE on ${today.format(dmy)}.", 561_00L),
            Triple("VM-ICICIT", "Txn of INR 89.00 on ICICI Bank Credit Card XX5521 at SAMPLE APP on ${today.format(dmy)} by UPI 634512345679", 89_00L),
        )
        siblings.forEachIndexed { i, (s, b, a) -> io { c.sms.ingest(s, b, now - 100_000 + i * 1_000) } }
        val got = siblings.map { (_, _, a) -> live(a) }
        item("R9-4", "Five sibling formats (samples) each become one spend",
            got.all { it.size == 1 && it[0].type == TxnType.EXPENSE }, "got=${got.map { r -> r.map { "${it.type}/${it.last4}/${it.instrument}" } }}")

        // ===== R9-2: a new wording from a known bank waits in Review, with a notification =====
        io { c.repo.putSetting(Settings.SMS_AUTO_CONFIRM, "1") }
        nm.cancelAll()
        val odd = "Rs.77.00 on HDFC Bank Card 4417 at SAMPLE KIOSK on ${today.format(dmy)}. Not you? Call 18002586161"
        val oddIntent = Intent(Telephony.Sms.Intents.SMS_RECEIVED_ACTION)
            .putExtra("pdus", arrayOf<Any>(Pdu.deliver("VM-HDFCBK-S", odd))).putExtra("format", "3gpp")
        SmsReceiver().onReceive(tapp, oddIntent)
        var g = live(77_00).firstOrNull()
        for (i in 0 until 50) { if (g != null) break; Thread.sleep(200); g = live(77_00).firstOrNull() }
        item("R9-2", "A new HDFC wording with an amount and a card ending lands in Review as a likely spend",
            g != null && g.status == SmsStatus.PENDING && g.type == TxnType.EXPENSE && g.last4 == "4417", "rec=$g")
        item("R9-2", "It is never posted by itself, even with auto-confirm on", txns(77_00).isEmpty(), "txns=${txns(77_00)}")
        item("R9-2", "A notification shows for it", notified(nm, "77"),
            nm.activeNotifications.joinToString { "${it.notification.extras.getCharSequence("android.title")}" })
        io { c.repo.putSetting(Settings.SMS_AUTO_CONFIRM, "0") }

        // ===== R9-3: messages that are not spends add nothing =====
        val before = io { c.db.sms().all() }.count { it.status != SmsStatus.IGNORED }
        val outs = listOf(
            "OTP for txn of Rs.45.00 on HDFC Bank Card 4417 at SAMPLE SHOP is 123456. Do not share it with anyone.",
            "Available balance in HDFC Bank A/c XX6630 on ${today.format(dmy)} is Rs.12,345.00",
            "Your HDFC Bank Card 4417 statement is ready. Total Amt Due Rs.4,500.00, Min Amt Due Rs.225.00",
            "Txn of Rs.46.00 on HDFC Bank Card 4417 at SAMPLE SHOP declined due to incorrect PIN",
            "Rs.649.00 will be debited from HDFC Bank Card 4417 on ${today.plusDays(3).format(dmy)} towards SAMPLE SUBSCRIPTION",
            "Get cashback up to Rs.500 on your HDFC Bank Card 4417. Click here to apply now",
            "You have earned 120 reward points worth Rs.30.00 on HDFC Bank Card 4417",
            "Beneficiary SAMPLE NAME added to HDFC Bank A/c XX6630 for up to Rs.1,00,000.",
        )
        outs.forEachIndexed { i, b -> io { c.sms.ingest("VM-HDFCBK-S", b, now - 50_000 + i * 1_000) } }
        val after = io { c.db.sms().all() }.count { it.status != SmsStatus.IGNORED }
        item("R9-3", "OTP, balance, statement, decline, upcoming debit, promo, rewards and payee-added messages add nothing",
            after == before, "before=$before after=$after")

        // ===== R9-5: re-sent copies and earlier rounds =====
        val tx45 = txns(45_00).size
        io { c.sms.ingest("VM-HDFCBK-S", msg, now + 26 * 3_600_000L) }
        item("R9-5", "His alert sent again a day later adds nothing", live(45_00).size == 1 && txns(45_00).size == tx45,
            "live=${live(45_00).size} txns=${txns(45_00).size}")
        val net = "AutoPay (E-mandate) Success! For NETFLIX Txn Amt:INR649.00 Dt:${today.format(DateTimeFormatter.ofPattern("dd/MM/yyyy"))} Via:HDFC Bank CC 4417 " +
            "Mandate ID: SAMPLE01 For queries/block+reissue, Call 18002586161/SMS BLOCK CC 4417 to 7308080808"
        io { c.sms.ingest("VM-HDFCBK-S", net, now - 5_000) }
        val n = live(649_00)
        item("R9-5", "The round 8 AutoPay alert still reads as ₹649 at Netflix on the card", n.size == 1 && n[0].payee == "Netflix" && n[0].instrument == "CREDIT_CARD",
            "recs=${n.map { "${it.payee}/${it.instrument}/${it.status}" }}")

        // ===== R9-6: one look again, after the update, at messages an older reader skipped =====
        val older = now - 2 * 24 * 3_600_000L
        val skipped = his("44.00", today.minusDays(2), ref = "671546339300")
        fun seen(body: String, at: Long) = io {
            c.db.sms().insert(app.trackit.data.SmsRecordEntity(sender = app.trackit.core.sms.BankDirectory.header("VM-HDFCBK-S"), body = "",
                bodyHash = app.trackit.core.sms.SmsReader.hash("VM-HDFCBK-S", body, at), receivedAt = at, status = SmsStatus.IGNORED,
                bank = null, type = null, amountPaise = null, last4 = null, instrument = null, payee = null, ref = null, balancePaise = null))
        }
        seen(skipped, older)
        io { c.repo.putSetting(Settings.SMS_AUTO_CONFIRM, "1") }
        io { c.repo.putSetting(Settings.SMS_REREAD, "8") }
        item("R9-6", "After the update the app knows it should look again once", io { c.sms.needsReread() })
        val again = io { c.sms.reread("VM-HDFCBK-S", skipped, older) }
        val r44 = live(44_00)
        item("R9-6", "The ₹44 alert skipped by the old reader is read again and waits in Review, not posted",
            again != null && r44.size == 1 && r44[0].status == SmsStatus.PENDING && txns(44_00).isEmpty(), "id=$again recs=${r44.map { "${it.status}/${it.payee}" }} txns=${txns(44_00).size}")
        item("R9-6", "Reading it a second time adds nothing", io { c.sms.reread("VM-HDFCBK-S", skipped, older) } == null && live(44_00).size == 1)
        io { c.repo.putSetting(Settings.SMS_AUTO_CONFIRM, "0") }
        // A record the user dismissed is left exactly as it is.
        val dis = io { c.sms.ingest("VM-HDFCBK-S", his("43.00", today.minusDays(3), ref = "671546339301"), now - 3 * 24 * 3_600_000L) }!!
        io { c.sms.dismiss(dis) }
        val disBody = his("43.00", today.minusDays(3), ref = "671546339301")
        item("R9-6", "A message the user dismissed stays dismissed",
            io { c.sms.reread("VM-HDFCBK-S", disBody, now - 3 * 24 * 3_600_000L) } == null && io { c.db.sms().get(dis) }?.status == SmsStatus.DISMISSED)
        // A re-sent copy found again is still only a copy.
        val copyAt = now + 30 * 3_600_000L
        seen(msg, copyAt)
        item("R9-6", "A re-sent copy looked at again still adds nothing",
            io { c.sms.reread("VM-HDFCBK-S", msg, copyAt) } == null && live(45_00).size == 1 && txns(45_00).size == tx45 && io { c.db.sms().exists(app.trackit.core.sms.SmsReader.hash("VM-HDFCBK-S", msg, copyAt)) } == 1)
        io { c.sms.markReread() }
        item("R9-6", "It looks again only once", !io { c.sms.needsReread() })

        val out = File(tapp.getExternalFilesDir(null), "r9-report.txt")
        out.writeText(report.toString())
        sh("mkdir -p /sdcard/Download/trackit-shots")
        sh("cp ${out.absolutePath} /sdcard/Download/trackit-shots/r9-report.txt")
        Log.i("TrackitR9", "r9-report done: ${failures.size} failed")
        assertTrue("Round 9 items failed:\n" + failures.joinToString("\n"), failures.isEmpty())
    }
}
