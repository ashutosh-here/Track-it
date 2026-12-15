package app.trackit.e2e

import android.app.Activity
import android.app.NotificationManager
import android.graphics.Bitmap
import android.graphics.Color as AColor
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import android.service.notification.StatusBarNotification
import android.util.Log
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.activity.enableEdgeToEdge
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.hasScrollToNodeAction
import app.trackit.data.search
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import app.trackit.MainActivity
import app.trackit.TrackitApp
import app.trackit.backup.BackupManager
import app.trackit.core.backup.BackupException
import app.trackit.core.format.Rupees
import app.trackit.core.model.AccountKind
import app.trackit.core.model.Money
import app.trackit.core.model.TxnSource
import app.trackit.core.model.TxnType
import app.trackit.core.period.Period
import app.trackit.core.plan.MonthPlan
import app.trackit.data.AssetGroup
import app.trackit.core.insights.PartKind
import app.trackit.core.insights.PartSource
import app.trackit.data.netWorthParts
import app.trackit.data.emergencyMoney
import app.trackit.data.lastAccount
import app.trackit.data.setHide
import app.trackit.data.HoldingEntity
import app.trackit.data.RecurringEntity
import app.trackit.data.RecurringKind
import app.trackit.data.ReviewChoice
import app.trackit.data.Settings
import app.trackit.data.SmsRecordEntity
import app.trackit.data.SmsStatus
import app.trackit.data.TagEntity
import app.trackit.data.TxnDraft
import app.trackit.data.TxnEntity
import app.trackit.export.CsvExport
import app.trackit.core.period.DateRange
import app.trackit.core.export.ExportReadme
import app.trackit.core.export.ExportScope
import app.trackit.export.PdfWriter
import app.trackit.sms.SmsAccess
import app.trackit.ui.nav.TrackitNav
import app.trackit.ui.screen.ExportVm
import app.trackit.ui.screen.ImportRoute
import app.trackit.ui.screen.ImportVm
import app.trackit.ui.screen.Routes
import app.trackit.ui.theme.TrackitTheme
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.FixMethodOrder
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters
import java.io.File
import java.time.LocalDate
import java.time.LocalTime
import app.trackit.core.moves.MoveItem
import app.trackit.core.moves.Moves
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * The whole app on a real phone, the way a person uses it. Bank SMS go in through the emulator's own modem, so they
 * arrive by radio exactly as from a bank. The screens are driven by taps and typing, and a picture of each state is
 * saved for checking by eye. Every message and amount here is a made-up sample.
 *
 * Checks are soft: each one logs PASS or FAIL under the tag TrackitE2E, and the last test fails if any failed.
 */
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class EndToEndTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val app = ApplicationProvider.getApplicationContext<TrackitApp>()
    private val c get() = app.container
    private val ins = InstrumentationRegistry.getInstrumentation()
    private val device: UiDevice get() = UiDevice.getInstance(ins)
    private val nm get() = app.getSystemService(NotificationManager::class.java)
    private val today get() = LocalDate.now()

    companion object {
        const val TAG = "TrackitE2E"
        val failures = mutableListOf<String>()
        var passes = 0
        var shotN = 0
        val ids = mutableMapOf<String, Long>()
        private val screen = mutableStateOf<(@Composable () -> Unit)?>(null)
        private val generation = mutableIntStateOf(0)
    }

    // ---------- helpers ----------

    private fun check(name: String, ok: Boolean, detail: String = "") {
        if (ok) { passes++; Log.i(TAG, "PASS $name ${detail.take(300)}") }
        else { failures += "$name: $detail"; Log.e(TAG, "FAIL $name ${detail.take(1500)}") }
    }

    private fun note(s: String) = Log.i(TAG, "NOTE $s")

    private fun sh(cmd: String): String {
        val pfd = ins.uiAutomation.executeShellCommand(cmd)
        return ParcelFileDescriptor.AutoCloseInputStream(pfd).bufferedReader().use { it.readText() }
    }

    /**
     * The test's clock drives every Compose screen in the process, MainActivity's too, so a screen opened from a
     * notification only draws while the clock moves. This moves it while we wait for the phone.
     */
    private fun pump(ms: Long = 400) {
        runCatching { rule.mainClock.advanceTimeBy(ms) }
        runCatching { rule.waitForIdle() }
        dismissSystemDialogs()
    }

    /**
     * The slow emulator sometimes shows "Pixel Launcher isn't responding" over the app. It is not
     * ours, and while it shows UiAutomator can't see the app behind it, so press Wait.
     */
    private fun dismissSystemDialogs() {
        runCatching {
            if (device.hasObject(By.textContains("isn't responding"))) {
                Log.i(TAG, "dismissing a system 'isn't responding' dialog")
                (device.findObject(By.text("Wait")) ?: device.findObject(By.textContains("Wait")))?.click()
                Thread.sleep(500)
            }
        }
    }

    /** Waits for [sel] on screen, in any window, moving the Compose clock meanwhile. */
    private fun uiWait(sel: androidx.test.uiautomator.BySelector, timeoutMs: Long): Boolean {
        val end = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < end) {
            pump(200)
            if (device.hasObject(sel)) return true
            Thread.sleep(150)
        }
        return false
    }

    private fun shot(name: String) {
        pump()
        ins.waitForIdleSync()
        Thread.sleep(400)
        sh("mkdir -p /sdcard/Download/trackit-shots")
        shotN++
        sh("screencap -p /sdcard/Download/trackit-shots/e2e-%02d-%s.png".format(shotN, name))
    }

    private fun settle(ms: Long = 1_800) {
        rule.waitForIdle(); Thread.sleep(ms); rule.waitForIdle()
    }

    private fun setScreen(content: @Composable () -> Unit) {
        rule.runOnUiThread { screen.value = content; generation.intValue++ }
        settle()
    }

    private fun show(route: String) = setScreen { TrackitNav(c, route) }

    private fun <T : Any> waitFor(ms: Long = 30_000, f: () -> T?): T? {
        val end = System.currentTimeMillis() + ms
        while (System.currentTimeMillis() < end) {
            runCatching { f() }.getOrNull()?.let { return it }
            Thread.sleep(250)
        }
        return runCatching { f() }.getOrNull()
    }

    private fun exists(text: String, substring: Boolean = false) =
        rule.onAllNodesWithText(text, substring = substring, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    private fun waitText(text: String, substring: Boolean = false, ms: Long = 8_000): Boolean =
        waitFor(ms) { if (exists(text, substring)) true else null } == true

    /** Opens the note row on Add or Edit, types [text] into its dialog and saves it. */
    private fun setNote(text: String) {
        val field = hasSetTextAction() and hasAnyAncestor(isDialog())
        // The dialog can take a moment to appear on a slow virtual phone; tap the row again if it has not.
        for (attempt in 0 until 3) {
            val row = rule.onAllNodes((hasText("Add a note") or hasText("Note")) and hasClickAction())
            if (row.fetchSemanticsNodes().isNotEmpty()) row[0].apply { runCatching { performScrollTo() } }.performClick()
            val end = System.currentTimeMillis() + 4_000
            while (System.currentTimeMillis() < end && rule.onAllNodes(field).fetchSemanticsNodes().isEmpty()) { Thread.sleep(200); rule.waitForIdle() }
            if (rule.onAllNodes(field).fetchSemanticsNodes().isNotEmpty()) break
        }
        rule.onAllNodes(field)[0].performTextReplacement(text)
        rule.onAllNodes(hasText("Save") and hasClickAction() and hasAnyAncestor(isDialog()))[0].performClick()
        settle(600)
    }

    private fun click(text: String, substring: Boolean = false) {
        val n = rule.onAllNodes(hasText(text, substring = substring) and hasClickAction(), useUnmergedTree = false)
        val list = n.fetchSemanticsNodes()
        if (list.isEmpty()) {
            // A chip or row where the text sits inside the clickable parent.
            rule.onAllNodesWithText(text, substring = substring, useUnmergedTree = true)[0].apply { runCatching { performScrollTo() } }.performClick()
        } else {
            n[0].apply { runCatching { performScrollTo() } }.performClick()
        }
        settle(900)
    }

    /** Every piece of text on screen, across windows, for a failure message. */
    private fun visibleTexts(): String = runCatching {
        device.findObjects(By.text(java.util.regex.Pattern.compile(".+"))).mapNotNull { runCatching { it.text }.getOrNull() }.distinct().take(30).joinToString(" | ")
    }.getOrElse { "(could not read: ${it.message})" }

    private fun txns() = c.db.txns().all()
    private fun records() = c.db.sms().all()
    private fun lastSmsId() = records().maxOfOrNull { it.id } ?: 0L
    private fun cat(name: String) = c.db.categories().all().first { it.name == name }.id
    private fun tag(name: String) = c.db.tags().all().first { it.name == name }.id
    private fun rs(paise: Long) = Rupees.format(Money(paise))
    private fun startOf(d: LocalDate) = c.clock.millis(d.atStartOfDay())

    private fun inRange(t: TxnEntity, p: Period): Boolean {
        val r = p.range(today)
        return t.atMillis >= startOf(r.from) && t.atMillis < startOf(r.to.plusDays(1))
    }

    private fun spent(p: Period) = txns().filter { inRange(it, p) }.let { l -> l.filter { it.type == TxnType.EXPENSE }.sumOf { it.amountPaise } - l.filter { it.type == TxnType.REFUND }.sumOf { it.amountPaise } }
    private fun cameIn(p: Period) = txns().filter { inRange(it, p) && it.type == TxnType.INCOME }.sumOf { it.amountPaise }
    // R5-3: a move seen from both accounts counts once, as the app shows it.
    private fun moved(p: Period) = Moves.summarise(txns().filter { inRange(it, p) && it.type.isMove }.map {
        MoveItem(it.id, c.clock.dateTime(it.atMillis).toLocalDate(), it.type, Money(it.amountPaise), it.accountId, it.toAccountId)
    }).total.paise

    private fun notes(): List<StatusBarNotification> = nm.activeNotifications.filter { it.tag == "txn" }
    private fun title(n: StatusBarNotification) = n.notification.extras.getCharSequence("android.title")?.toString().orEmpty()
    private fun text(n: StatusBarNotification) = n.notification.extras.getCharSequence("android.text")?.toString().orEmpty()
    private fun big(n: StatusBarNotification) = n.notification.extras.getCharSequence("android.bigText")?.toString().orEmpty()
    private fun noteFor(smsId: Long) = notes().firstOrNull { it.id == smsId.toInt() }
    private fun allNotes() = notes().joinToString(" | ") { "#${it.id} ${title(it)} / ${text(it)}" }

    private fun press(smsId: Long, label: String): Boolean {
        val n = waitFor(10_000) { noteFor(smsId) } ?: return false
        val a = n.notification.actions?.firstOrNull { it.title.toString() == label } ?: return false
        a.actionIntent.send()
        Thread.sleep(2_500)
        return true
    }

    private fun shade(name: String) {
        sh("cmd statusbar expand-notifications")
        Thread.sleep(2_000)
        shot(name)
        sh("cmd statusbar collapse")
        Thread.sleep(800)
    }

    /** Sends one bank SMS through the modem and waits for the app to record it. */
    private fun sms(sender: String, body: String, ref: Int): SmsRecordEntity? {
        val before = lastSmsId()
        Modem.send(sender, body, System.currentTimeMillis(), ref)
        return waitFor(40_000) { records().filter { it.id > before }.maxByOrNull { it.id } }
            .also { Thread.sleep(1_200) } // let the notification land
            ?.let { c.db.sms().get(it.id) }
    }

    private val ddMMyy get() = today.format(DateTimeFormatter.ofPattern("dd-MM-yy"))
    private val ddMMyySlash get() = today.format(DateTimeFormatter.ofPattern("dd/MM/yy"))
    private val ddMMyyyy get() = today.format(DateTimeFormatter.ofPattern("dd-MM-yyyy"))
    private val ddMMMyy get() = today.format(DateTimeFormatter.ofPattern("dd-MMM-yy", Locale.ENGLISH))
    private val ddMMMyyUpper get() = ddMMMyy.uppercase()
    private val ddMMMyyyyUpper get() = today.format(DateTimeFormatter.ofPattern("dd-MMM-yyyy", Locale.ENGLISH)).uppercase()
    private val compact get() = today.format(DateTimeFormatter.ofPattern("ddMMMyy", Locale.ENGLISH))
    private val iso get() = today.toString()

    private fun swipeUp() {
        val w = device.displayWidth; val h = device.displayHeight
        device.swipe(w / 2, h * 3 / 4, w / 2, h / 4, 30)
        settle(800)
    }

    @Before fun content() {
        screen.value = null
        // Same window setup as MainActivity: edge to edge, and the keyboard resizes the screen.
        rule.runOnUiThread {
            rule.activity.enableEdgeToEdge()
            rule.activity.window.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        }
        rule.setContent {
            TrackitTheme {
                Box(Modifier.fillMaxSize().background(Color(0xFF1A1714))) {
                    key(generation.intValue) { screen.value?.invoke() }
                }
            }
        }
        rule.waitForIdle()
    }

    // ---------- the run ----------

    @Test fun a01_startClean() = runBlocking {
        c.db.clearAllTables()
        nm.cancelAll()
        c.repo.seedIfEmpty()
        val pkg = app.packageName
        for (p in listOf("RECEIVE_SMS", "READ_SMS", "POST_NOTIFICATIONS")) sh("pm grant $pkg android.permission.$p")
        val senders = listOf("AD-HDFCBK", "VM-SBIINB", "AD-ICICIB", "VM-UNIONB", "AD-AUBANK", "VM-KOTAKB", "VM-AXISBK").map { c.sms.senderKey(it) }
        c.repo.putSetting(Settings.SMS_ENABLED, "1")
        c.repo.putSetting(Settings.SMS_SENDERS, senders.joinToString(","))
        c.repo.putSetting(Settings.ONBOARDED, "1")
        c.repo.savePlan(MonthPlan(YearMonth.from(today), Money(1_20_000_00), Money(35_000_00), 50, 30, 20))
        check("sms permissions granted", SmsAccess.granted(app))
        check("seven banks switched on", c.sms.enabledBanks()?.size == senders.toSet().size, "${c.sms.enabledBanks()}")
        val reach = runCatching { java.net.Socket().use { it.connect(java.net.InetSocketAddress("10.0.2.2", 5554), 5_000) }; true }.getOrDefault(false)
        check("emulator modem console reachable from the phone", reach)
        show(Routes.HOME)
        shot("home-empty")
    }

    @Test fun a02_bankSmsThroughTheModem() {
        // 1. HDFC UPI spend.
        val m1 = sms("AD-HDFCBK-S", "Sent Rs.250.00\nFrom HDFC Bank A/C *4410\nTo SWIGGY\nOn $ddMMyySlash\nRef 434512345678\nNot You?\nCall 18002586161/SMS BLOCK UPI to 7308080808", 1)
        check("HDFC UPI spend parsed", m1 != null && m1.type == TxnType.EXPENSE && m1.amountPaise == 250_00L && m1.payee == "Swiggy" && m1.status == SmsStatus.PENDING, "$m1")
        m1?.let { ids["m1"] = it.id }
        val n1 = m1?.let { waitFor(10_000) { noteFor(it.id) } }
        check("HDFC UPI spend notification", n1 != null && title(n1) == "₹250 at Swiggy" && n1.notification.actions?.map { it.title.toString() } == listOf("Change category", "Looks right"), n1?.let { title(it) + " / " + text(it) } ?: allNotes())

        // 2. HDFC credit card spend.
        val m2 = sms("VM-HDFCBK", "Spent Rs.2,150 On HDFC Bank Card 7788 At CROMA On $iso:18:02:11.Not You? Call 18002323232", 2)
        check("HDFC card spend parsed", m2 != null && m2.type == TxnType.EXPENSE && m2.amountPaise == 2_150_00L && m2.instrument == "CREDIT_CARD" && m2.last4 == "7788", "$m2")
        val card = c.db.accounts().all().firstOrNull { it.last4 == "7788" }
        check("HDFC card account made", card?.kind == AccountKind.CREDIT_CARD, "$card")

        // 3. Salary (two parts: longer than one SMS).
        val m3 = sms("AX-HDFCBK", "Update! INR 85,000.00 deposited in HDFC Bank A/c XX4410 on $ddMMMyyUpper for NEFT Cr-CITI0000001-ACME TECHNOLOGIES PVT LTD-SALARY DEC. Avl bal INR 1,23,456.78", 3)
        check("salary credit parsed", m3 != null && m3.type == TxnType.INCOME && m3.amountPaise == 85_000_00L && m3.last4 == "4410", "$m3")
        val salaryCat = m3?.suggestedCategoryId?.let { c.db.categories().get(it)?.name }
        check("salary suggested as Salary", salaryCat == "Salary", "$salaryCat")
        val bal = c.db.accounts().all().firstOrNull { it.last4 == "4410" }?.balancePaise
        check("balance kept from the salary SMS", bal == 1_23_456_78L, "$bal")
        val n3 = m3?.let { waitFor(10_000) { noteFor(it.id) } }
        check("salary notification", n3 != null && title(n3).startsWith("+₹85,000"), n3?.let { title(it) } ?: allNotes())

        // 4. Refund to the card.
        val m4 = sms("BZ-HDFCBK", "Rs 299.00 refunded to your HDFC Bank Card 7788 by AMAZON on $ddMMyy", 4)
        check("refund parsed", m4?.type == TxnType.REFUND && m4.amountPaise == 299_00L, "$m4")
        val n4 = m4?.let { waitFor(10_000) { noteFor(it.id) } }
        check("refund notification", n4 != null && title(n4) == "+₹299 refund from Amazon", n4?.let { title(it) } ?: allNotes())

        // 5 and 6. Own transfer HDFC to Kotak: two messages, one move.
        val m5 = sms("AD-HDFCBK", "Rs.12,000.00 debited from A/c XX4410 on $ddMMyy to A/c XX6620 (self transfer) IMPS Ref 434599990001", 5)
        val m6 = sms("VM-KOTAKB", "Rs.12,000.00 credited to A/c XX6620 on $ddMMyy by NEFT from own HDFC A/c XX4410. Avl Bal Rs.80,000.00", 6)
        val moves12 = txns().filter { it.amountPaise == 12_000_00L }
        check("own transfer is one move, not spend or income", moves12.size == 1 && moves12[0].type == TxnType.TRANSFER && !moves12[0].countsInCap, "$moves12")
        val kotak = c.db.accounts().all().firstOrNull { it.last4 == "6620" }
        val hdfc = c.db.accounts().all().firstOrNull { it.last4 == "4410" }
        check("transfer goes HDFC to Kotak", moves12.singleOrNull()?.accountId == hdfc?.id && moves12.singleOrNull()?.toAccountId == kotak?.id, "$moves12 hdfc=${hdfc?.id} kotak=${kotak?.id}")
        ids["transfer"] = moves12.singleOrNull()?.id ?: 0
        val shownTransfer = waitFor(10_000) { notes().firstOrNull { title(it).startsWith("₹12,000 moved") } }
        check("transfer notification names both accounts", shownTransfer != null && title(shownTransfer) == "₹12,000 moved to Kotak 6620" && text(shownTransfer).contains("not counted"), allNotes())
        check("only one notification for the transfer", notes().count { title(it).contains("12,000") } == 1, allNotes())
        ids["transferNote"] = shownTransfer?.id?.toLong() ?: 0
        check("both transfer messages recorded", m5 != null && m6 != null)

        // 7 and 8. SBI pays the HDFC card bill.
        sms("VM-SBIINB", "Rs 24,310.00 debited from A/c XX3301 on $ddMMyy towards HDFC Bank Credit Card XX7788. Avl Bal Rs 41,200.00", 7)
        sms("AD-HDFCBK", "Payment of Rs 24,310.00 has been received on your HDFC Bank Credit Card XX7788 on $ddMMyy. Thank you.", 8)
        val bills = txns().filter { it.amountPaise == 24_310_00L }
        check("card bill is one card payment", bills.size == 1 && bills[0].type == TxnType.CARD_PAYMENT && !bills[0].countsInCap && bills[0].toAccountId == card?.id, "$bills")
        val billNote = waitFor(10_000) { notes().firstOrNull { title(it).contains("bill paid") } }
        check("card bill notification", billNote != null && title(billNote) == "₹24,310 HDFC Card 7788 bill paid" && billNote.notification.actions?.map { it.title.toString() } == listOf("Not a card bill", "Looks right"), allNotes())
        check("only one notification for the card bill", notes().count { title(it).contains("24,310") } == 1, allNotes())
        ids["billNote"] = billNote?.id?.toLong() ?: 0

        // 9 to 15. Other banks.
        val m9 = sms("VM-SBIUPI", "Dear UPI user A/C X3301 debited by 120.0 on date $compact trf to RAJESH KIRANA Refno 434512345670. If not u? call 1800111109. -SBI", 9)
        check("SBI UPI parsed", m9?.amountPaise == 120_00L && m9.type == TxnType.EXPENSE && m9.payee == "Rajesh Kirana" && m9.bank == "SBI", "$m9")
        val m10 = sms("AD-ICICIB", "ICICI Bank Acct XX123 debited for Rs 450.00 on $ddMMMyy; ZOMATO credited. UPI:434512345672. Call 18002662 for dispute. SMS BLOCK 123 to 9215676766.", 10)
        check("ICICI UPI parsed", m10?.amountPaise == 450_00L && m10.payee == "Zomato" && m10.bank == "ICICI", "$m10")
        m10?.let { ids["m10"] = it.id }
        val m11 = sms("VK-ICICIB", "INR 2,499.00 spent using ICICI Bank Card XX9876 on $ddMMMyy on Amazon. Avl Limit: INR 1,23,456.00. If not you, call 1800 2662/SMS BLOCK 9876 to 9215676766", 11)
        check("ICICI card spend parsed (two-part SMS)", m11?.amountPaise == 2_499_00L && m11.instrument == "CREDIT_CARD" && m11.last4 == "9876", "$m11")
        val m12 = sms("AD-UNIONB", "A/c *1234 Credited for Rs:3000.00 on $ddMMyyyy by UPI from neha@oksbi Avl Bal Rs:15345.67 -Union Bank of India", 12)
        check("Union credit parsed", m12?.amountPaise == 3_000_00L && m12.type == TxnType.INCOME && m12.payee == "neha@oksbi", "$m12")
        val m13 = sms("VM-UNIONB", "Your A/c *1234 is debited Rs 100.00 for UPI to swiggy@icici on $ddMMyyyy. -Union Bank", 13)
        check("Union debit parsed", m13?.amountPaise == 100_00L && m13.type == TxnType.EXPENSE && m13.payee == "swiggy@icici", "$m13")
        val m14 = sms("AD-AUBANK", "Rs 150.00 debited from your AU Bank A/c XX1234 on $ddMMMyyyyUpper via UPI to dmart@paytm. Ref 434512345682", 14)
        check("AU debit parsed", m14?.amountPaise == 150_00L && m14.type == TxnType.EXPENSE && m14.bank == "AU", "$m14")
        val m15 = sms("VM-AUBANK", "Rs 600.00 credited to your AU Bank A/c XX1234 on $ddMMMyyyyUpper via UPI from sita@ybl. Ref 434512345695", 15)
        check("AU credit parsed", m15?.amountPaise == 600_00L && m15.type == TxnType.INCOME, "$m15")

        // 16 and 17. Money out to a person and the same amount into Axis: only a question.
        sms("AD-HDFCBK-S", "Sent Rs.5000.00\nFrom HDFC Bank A/C *4410\nTo RAMESH K\nOn $ddMMyySlash\nRef 434512340011", 16)
        val m17 = sms("VM-AXISBK", "INR 5000.00 credited\nA/c no. XX4567\n$ddMMyy, 10:15:22 IST\nUPI/P2A/434512341175/SITA M\n- Axis Bank", 17)
        check("unsure pair is a question", m17 != null && m17.linkType == TxnType.TRANSFER && !m17.linkSure && txns().none { it.amountPaise == 5_000_00L }, "$m17")
        val q = m17?.let { waitFor(10_000) { noteFor(it.id) } }
        check("question notification", q != null && title(q) == "₹5,000: a move between your accounts?" && q.notification.actions?.map { it.title.toString() } == listOf("No", "Yes, mine"), q?.let { title(it) } ?: allNotes())
        m17?.let { ids["question"] = it.id }

        // 18 and 19. OTP and promotion: nothing to record or show.
        val before = notes().size
        val otp = sms("AD-HDFCBK", "123456 is your OTP for txn of Rs 2,499 at Amazon on HDFC Bank card ending 5678. Valid for 10 mins. Do not share.", 18)
        check("OTP ignored and kept no text", otp?.status == SmsStatus.IGNORED && otp.body.isEmpty(), "$otp")
        val promo = sms("VM-HDFCBK", "Get a pre-approved personal loan of Rs 5,00,000 at 10.5% p.a. Apply now", 19)
        check("promotion ignored", promo?.status == SmsStatus.IGNORED, "$promo")
        check("no notification for OTP or promotion", notes().size == before, allNotes())

        // A bank that is switched off.
        val off = lastSmsId()
        Modem.send("VM-YESBNK", "INR 75.00 debited from A/c XX9999 on $ddMMyy to chai@ybl", System.currentTimeMillis(), 20)
        Thread.sleep(6_000)
        check("bank not picked is left alone", records().none { it.id > off }, "${records().filter { it.id > off }}")

        // Reading the inbox again (the catch-up after a restart) adds nothing new.
        val inbox = SmsAccess.readInbox(app, System.currentTimeMillis() - 60 * 60 * 1000L)
        if (inbox.isEmpty()) note("no SMS app stored the messages, so the inbox re-read had nothing to read")
        else {
            val count = records().size
            val added = runBlocking { inbox.mapNotNull { c.sms.ingest(it.sender, it.body, it.receivedMillis) } }
            check("inbox re-read finds ${inbox.size} messages and adds none", added.isEmpty() && records().size == count, "added=$added count ${records().size} vs $count")
        }

        shade("notifications")
        show(Routes.REVIEW)
        shot("review-after-sms")
        swipeUp()
        shot("review-after-sms-2")
    }

    @Test fun a03_smartCategoryForARepeatPayee() = runBlocking {
        val friends = c.repo.saveTag(TagEntity(name = "Friends", color = 0xFF7FA37A), emptyList())
        val food = cat("Food and dining")
        val m1 = ids["m1"] ?: 0
        c.sms.confirm(m1, ReviewChoice(TxnType.EXPENSE, food, setOf(friends), "Swiggy"))
        val first = c.db.sms().get(m1)?.txnId?.let { c.db.txns().getWithTags(it) }
        check("first Swiggy confirmed with Food and dining and #Friends", first?.txn?.categoryId == food && first.tags.map { it.name } == listOf("Friends"), "$first")

        val again = sms("AD-HDFCBK-S", "Sent Rs.380.00\nFrom HDFC Bank A/C *4410\nTo SWIGGY\nOn $ddMMyySlash\nRef 434512345690\nNot You?\nCall 18002586161/SMS BLOCK UPI to 7308080808", 21)
        check("repeat payee gets the learned category", again?.suggestedCategoryId == food, "$again")
        check("repeat payee gets the learned tag", again != null && c.sms.suggestedTags(again) == setOf(friends), "${again?.suggestedTagIds}")
        val n = again?.let { waitFor(10_000) { noteFor(it.id) } }
        check("notification shows amount, category and tag", n != null && title(n) == "₹380 at Swiggy" && text(n).startsWith("Food and dining · #Friends"), n?.let { title(it) + " / " + text(it) } ?: allNotes())
        check("notification shows the month against the ₹35,000 cap", n != null && (big(n).contains("left to spend this month of ₹35,000") || big(n).contains("over this month's ₹35,000 cap")), n?.let { big(it) } ?: "")
        shade("smart-category-notification")
        check("Looks right pressed", again != null && press(again.id, "Looks right"))
        val saved = again?.let { waitFor(10_000) { c.db.sms().get(it.id)?.takeIf { r -> r.status == SmsStatus.CONFIRMED } } }
        val t = saved?.txnId?.let { c.db.txns().getWithTags(it) }
        check("Looks right saves the suggestion", t?.txn?.categoryId == food && t.tags.map { it.id } == listOf(friends) && t.txn.amountPaise == 380_00L, "$t")
        check("notification gone after Looks right", again != null && noteFor(again.id) == null, allNotes())
    }

    @Test fun a04_notificationButtons() = runBlocking {
        // Looks right on the card bill keeps it as it is.
        val bill = ids["billNote"] ?: 0
        check("Looks right on the card bill", press(bill, "Looks right"))
        check("card bill notification cleared", noteFor(bill) == null, allNotes())
        check("card bill still one card payment", txns().count { it.amountPaise == 24_310_00L && it.type == TxnType.CARD_PAYMENT } == 1)

        // Yes, mine on the question joins the pair.
        val q = ids["question"] ?: 0
        check("Yes, mine pressed", press(q, "Yes, mine"))
        val joined = waitFor(10_000) { txns().firstOrNull { it.amountPaise == 5_000_00L } }
        val axis = c.db.accounts().all().firstOrNull { it.last4 == "4567" }
        check("Yes, mine makes one transfer into Axis", joined?.type == TxnType.TRANSFER && joined.toAccountId == axis?.id && txns().count { it.amountPaise == 5_000_00L } == 1, "$joined")
        check("question notification cleared", noteFor(q) == null, allNotes())

        // Change category opens the app at Review.
        val m10 = ids["m10"] ?: 0
        val n = waitFor(10_000) { noteFor(m10) }
        n?.notification?.actions?.firstOrNull { it.title.toString() == "Change category" }?.actionIntent?.send()
        val main = waitFor(15_000) {
            var a: Activity? = null
            ins.runOnMainSync { a = ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED).firstOrNull { it is MainActivity } }
            a
        }
        check("Change category opens Track-it", main != null)
        val t0 = System.currentTimeMillis()
        val onReview = uiWait(By.textContains(" to check"), 25_000)
        check("it opens on Review", onReview, "after ${System.currentTimeMillis() - t0} ms; on screen: ${visibleTexts()}")
        shot("opened-from-notification")
        ins.runOnMainSync { main?.finish() }
        Thread.sleep(1_500)

        // Not a transfer splits the move back into a spend and an income, and both are shown again.
        val tn = ids["transferNote"] ?: 0
        check("Not a transfer pressed", press(tn, "Not a transfer"))
        val split = waitFor(10_000) { txns().takeIf { l -> l.none { it.amountPaise == 12_000_00L } } }
        check("Not a transfer removes the move", split != null, "${txns().filter { it.amountPaise == 12_000_00L }}")
        val pending12 = records().filter { it.amountPaise == 12_000_00L && it.status == SmsStatus.PENDING }
        check("both sides back in Review", pending12.size == 2 && pending12.map { it.type }.toSet() == setOf(TxnType.EXPENSE, TxnType.INCOME), "$pending12")
        val shown12 = waitFor(8_000) { notes().filter { title(it).contains("12,000") }.takeIf { it.size == 2 } }
        check("both sides notified again", shown12 != null && shown12.none { title(it).contains("moved") }, allNotes())
        shade("after-buttons")
    }

    @Test fun a05_customCategoryTagAndManualAdd() {
        show(Routes.newItem("category"))
        shot("new-category")
        rule.onAllNodes(hasSetTextAction())[0].performTextInput("Pets")
        settle(500)
        click("Create category")
        check("category Pets made from the screen", waitFor(5_000) { c.db.categories().all().firstOrNull { it.name == "Pets" } } != null)

        show(Routes.newItem("tag"))
        rule.onAllNodes(hasSetTextAction())[0].performTextInput("Weekend")
        settle(500)
        shot("new-tag")
        click("Create tag")
        check("tag Weekend made from the screen", waitFor(5_000) { c.db.tags().all().firstOrNull { it.name == "Weekend" } } != null)

        show(Routes.add())
        rule.onNode(hasContentDescription("Amount")).performTextInput("1250")
        rule.onNode(hasContentDescription("Payee")).performTextInput("Vet clinic")
        settle(800)
        val paidFrom = runBlocking { c.repo.lastAccount()?.let { c.db.accounts().get(it)?.name } }
        check("Paid from is filled with the last used account ($paidFrom)", paidFrom != null && exists(paidFrom, substring = true), "$paidFrom")
        click("More")
        settle(500)
        shot("add-category-picker")
        click("Pets")
        settle(500)
        click("Weekend")
        click("Friends")
        setNote("Annual shots")
        settle(500)
        shot("add-filled")
        click("Save expense")
        val t = waitFor(6_000) { txns().firstOrNull { it.payee == "Vet clinic" } }
        val tags = t?.let { c.db.txns().getWithTags(it.id)?.tags?.map { x -> x.name }?.toSet() }
        check("manual add saved", t != null && t.amountPaise == 1_250_00L && t.type == TxnType.EXPENSE && t.source == TxnSource.MANUAL, "$t")
        check("manual add has the category, two tags and the note", t?.categoryId == cat("Pets") && tags == setOf("Weekend", "Friends") && t.note == "Annual shots", "$t $tags")
        ids["vet"] = t?.id ?: 0
        shot("after-add")
    }

    @Test fun a06_edit() {
        val id = ids["vet"] ?: 0
        show(Routes.edit(id))
        shot("edit-open")
        check("edit shows the saved amount", exists("1250") || exists("1,250"))
        rule.onNode(hasContentDescription("Amount")).performTextReplacement("1300")
        setNote("Annual shots, both cats")
        settle(500)
        click("Save")
        val t = waitFor(6_000) { c.db.txns().get(id)?.takeIf { it.amountPaise == 1_300_00L } }
        check("edit saved amount and note", t?.note == "Annual shots, both cats", "$t")
        val tags = c.db.txns().getWithTags(id)?.tags?.map { it.name }?.toSet()
        check("edit kept the tags", tags == setOf("Weekend", "Friends"), "$tags")
    }

    @Test fun a07_repeatingItems() = runBlocking {
        val start = today.minusMonths(3).withDayOfMonth(1)
        val gym = c.repo.saveRecurring(RecurringEntity(name = "Gym", kind = RecurringKind.SUBSCRIPTION, amountPaise = 1_500_00, categoryId = cat("Health"), dayOfMonth = 1, startDate = start.toString(), autoPost = true), emptyList())
        val maid = c.repo.saveRecurring(RecurringEntity(name = "Maid", kind = RecurringKind.BILL, amountPaise = 4_000_00, categoryId = cat("Bills"), dayOfMonth = today.dayOfMonth, startDate = today.withDayOfMonth(1).toString(), autoPost = false), emptyList())
        show(Routes.HOME)
        val gymPosts = waitFor(10_000) { txns().filter { it.recurringId == gym }.takeIf { it.size >= 4 } } ?: txns().filter { it.recurringId == gym }
        check("Gym posted for each month since it started (4)", gymPosts.size == 4 && gymPosts.all { it.amountPaise == 1_500_00L && it.categoryId == cat("Health") }, "${gymPosts.map { c.clock.dateTime(it.atMillis).toLocalDate() }}")
        show(Routes.HOME)
        check("opening again does not post twice", txns().count { it.recurringId == gym } == 4)

        show(Routes.REVIEW)
        val canConfirm = waitText("Confirm all")
        check("Review shows Confirm all", canConfirm)
        if (canConfirm) click("Confirm all")
        Thread.sleep(2_000)
        val left = c.db.sms().pending()
        check("Confirm all confirms every item", left.isEmpty(), "$left")
        check("Maid waits in Review", waitText("Maid") && exists("Post it"))
        shot("review-due")
        click("Post it")
        val m = waitFor(6_000) { txns().firstOrNull { it.recurringId == maid } }
        check("Post it posts Maid", m?.amountPaise == 4_000_00L, "$m")
        show(Routes.RECURRING)
        shot("recurring")
    }

    @Test fun a08_filtersOnSpends() = runBlocking {
        val acct = c.db.accounts().all().firstOrNull { it.last4 == "4410" }?.id
        for ((months, amt) in listOf(2L to 1_000_00L, 4L to 2_000_00L, 9L to 3_000_00L, 14L to 4_000_00L)) {
            c.repo.saveTxn(TxnDraft(type = TxnType.EXPENSE, amount = Money(amt), at = today.minusMonths(months).atTime(LocalTime.NOON), payee = "Sample shop $months", accountId = acct, categoryId = cat("Shopping"), tagIds = emptySet(), note = "", countsInCap = true))
        }
        show(Routes.SPENDS)
        shot("spends-this-month")
        for ((label, p) in listOf("This month" to Period.ThisMonth, "Last 3 months" to Period.LastMonths(3), "Last 6 months" to Period.LastMonths(6), "This year" to Period.ThisYear)) {
            rule.onNode(hasContentDescription("Pick period")).performClick()
            settle(600)
            click(label)
            click("Apply")
            settle(800)
            val s = rs(spent(p) / 100 * 100); val i = rs(cameIn(p))  // the ring shows whole rupees (round 4)
            val okS = waitFor(5_000) { rule.onAllNodes(hasTestTag("total-Spent")).fetchSemanticsNodes().isNotEmpty() && exists(s) }
            check("Spends $label: spent $s", okS == true && hasUnder("total-Spent", s), "screen shows ${textsUnder("total-Spent")}")
            check("Spends $label: came in $i", hasUnder("total-Came in", i), "screen shows ${textsUnder("total-Came in")}")
            shot("spends-${label.replace(' ', '-')}")
        }
        // Search (R2-16) and drill-down (R2-26), typed and read on the screen.
        show(Routes.search())
        settle(600)
        rule.onAllNodes(hasSetTextAction())[0].performTextInput("Vet")
        check("search finds the vet visit by payee", waitText("Vet clinic", ms = 5_000))
        check("search says how many it found", waitText(" results", substring = true, ms = 3_000) || waitText("1 result", substring = true, ms = 1_000))
        shot("search-typed")
        rule.onAllNodes(hasSetTextAction())[0].performTextClearance()
        settle(800)
        // The vet visit was edited from ₹1,250 to ₹1,300 in a06, so search for the amount it has now.
        // (An earlier version searched 1250 and only passed while the old payee results were still on screen.)
        val vetRupees = (runBlocking { c.db.txns().get(ids["vet"] ?: 0) }?.amountPaise ?: 1_300_00L) / 100
        val amountQuery = vetRupees.toString()
        rule.onAllNodes(hasSetTextAction())[0].performTextInput(amountQuery)
        // On a slow emulator the search can take a moment after the text changes, so allow longer than for the payee.
        // The results are a list, newest first: scroll it to the vet visit, since other matches can sit above it.
        var byAmount = waitText("Vet clinic", ms = 6_000)
        if (!byAmount) {
            runCatching { rule.onAllNodes(hasScrollToNodeAction())[0].performScrollToNode(hasText("Vet clinic")) }
            byAmount = waitText("Vet clinic", ms = 4_000)
        }
        val dbHits = runBlocking { c.repo.search(amountQuery) }.take(8).map { "${it.payee}/${it.amountPaise}/${it.atMillis}" }
        val onScreen = rule.onAllNodes(hasText("", substring = true), useUnmergedTree = true).fetchSemanticsNodes()
            .mapNotNull { n -> n.config.getOrElseNullable(androidx.compose.ui.semantics.SemanticsProperties.Text) { null }?.joinToString { it.text } }.take(25)
        check("search finds the vet visit by amount", byAmount && dbHits.any { it.startsWith("Vet clinic/") }, "query=$amountQuery db=$dbHits screen=$onScreen")
        show(Routes.drill("cat", cat("Pets"), Period.ThisMonth))
        check("drill-down by category lists its spends", waitText("Vet clinic", ms = 5_000))
        shot("drill-pets")
        // Custom range: only the month four months back.
        val m4 = YearMonth.from(today.minusMonths(4))
        val custom = Period.custom(m4.atDay(1), m4.atEndOfMonth())!!
        show(Routes.breakdown(custom))
        check("custom range spent ${rs(spent(custom))}", waitText(rs(spent(custom))), "expected ${rs(spent(custom))}")
        shot("breakdown-custom")
        show(Routes.breakdown(Period.ThisMonth))
        val mv = moved(Period.ThisMonth)
        check("this month: moves left out and named", waitText("left out, ${rs(mv)} in this period.", substring = true), "expected ${rs(mv)}")
        check("this month spent excludes moves", waitText(rs(spent(Period.ThisMonth))))
        shot("breakdown-this-month")
        check("spent ignores card bill and transfers", txns().filter { it.type.isMove }.none { it.countsInCap })
    }

    private fun textsOf(n: androidx.compose.ui.semantics.SemanticsNode): List<String> =
        (n.config.getOrElseNullable(androidx.compose.ui.semantics.SemanticsProperties.Text) { null }?.map { it.text } ?: emptyList()) + n.children.flatMap { textsOf(it) }

    private fun textsUnder(tag: String): List<String> = rule.onAllNodes(hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNodes().flatMap { textsOf(it) }

    private fun hasUnder(tag: String, s: String): Boolean {
        val merged = rule.onAllNodes(hasTestTag(tag)).fetchSemanticsNodes()
            .flatMap { it.config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.Text)?.map { t -> t.text } ?: emptyList() }
        return s in merged || s in textsUnder(tag)
    }

    @Test fun a10_wealth() = runBlocking {
        val types = c.db.wealth().types()
        val mf = types.first { it.name == "Mutual fund or SIP" }
        val id = c.repo.saveHolding(HoldingEntity(assetTypeId = mf.id, name = "Sample index fund", investedPaise = 1_00_000_00), Money(1_40_000_00))
        for ((months, v) in listOf(14L to 1_00_000_00L, 8L to 1_10_000_00L, 4L to 1_20_000_00L, 1L to 1_30_000_00L)) c.repo.updateWorth(id, Money(v), today.minusMonths(months))
        c.repo.updateWorth(id, Money(1_40_000_00), today)
        show(Routes.WEALTH)
        shot("wealth-all-time")
        check("Wealth opens on all time", waitText("Net worth · all time"))
        for ((label, up) in listOf("Last 3 months" to 20_000_00L, "Last 6 months" to 30_000_00L, "All time" to 40_000_00L)) {
            rule.onNode(hasContentDescription("Pick period")).performClick()
            settle(600)
            click(label)
            click("Apply")
            val want = "+${rs(up)}"
            // Round 3: Grew is the change in the whole net worth; Market is what the investments gained.
            check("Wealth $label: market $want", waitText(want, ms = 12_000), "expected '$want'; on screen: ${visibleTexts()}")
            shot("wealth-${label.replace(' ', '-')}")
        }
        // Every built-in asset type and one of the user's own.
        val art = c.repo.addAssetType("Art", AssetGroup.OTHER)
        var k = 1L
        for (t in c.db.wealth().types()) {
            if (t.id == mf.id) continue
            c.repo.saveHolding(HoldingEntity(assetTypeId = t.id, name = "Sample ${t.name}", investedPaise = k * 10_000_00, reachable = t.group == AssetGroup.DEPOSITS), Money(k * 10_500_00))
            k++
        }
        val holdings = c.db.wealth().holdings().filter { !it.archived }
        val values = c.db.wealth().values()
        val worth = holdings.sumOf { h -> values.filter { it.holdingId == h.id }.maxByOrNull { it.date }?.valuePaise ?: 0 }
        val accounts = c.db.accounts().all().filter { it.includeInNetWorth && !it.archived && it.balancePaise != null }
        val balances = accounts.sumOf { if (it.kind == AccountKind.CREDIT_CARD) -it.balancePaise!! else it.balancePaise!! }
        check("every asset type has a holding (${c.db.wealth().types().size} types, Art included)", c.db.wealth().types().all { t -> holdings.any { it.assetTypeId == t.id } } && art > 0)
        val parts = c.repo.netWorthParts()
        val partsTotal = parts.sumOf { it.signed.paise }
        check("net worth parts hold every holding (${rs(worth)})", parts.filter { it.kind == PartKind.HOLDING }.sumOf { it.amount?.paise ?: 0 } == worth, "$parts")
        check("no account part without a source", parts.none { it.amount != null && it.source == PartSource.NONE }, "$parts")
        show(Routes.WEALTH)
        check("net worth ${rs(partsTotal)} matches its parts", waitText(rs(partsTotal)), "holdings ${rs(worth)} balances ${rs(balances)}")
        val reach = c.repo.emergencyMoney()?.paise ?: 0L
        val marked = holdings.filter { it.reachable }.sumOf { h -> values.filter { it.holdingId == h.id }.maxByOrNull { it.date }?.valuePaise ?: 0 }
        check("emergency money counts only money marked for it (${rs(reach)})", reach >= marked && waitText("${rs(reach)} counted", substring = true))
        show(Routes.NET_WORTH)
        check("net worth sources screen shows", waitText("Counted"))
        shot("net-worth-sources")
        shot("wealth-all-types")
        swipeUp(); shot("wealth-all-types-2")
        swipeUp(); shot("wealth-all-types-3")
        show(Routes.GROWTH)
        check("growth screen shows", waitText("Growth from the market only", substring = true))
        shot("growth")
        show(Routes.ASSET_TYPES)
        check("asset types list shows Art", waitText("Art"))
        shot("asset-types")
    }

    @Test fun a11_axioImport() = runBlocking {
        val ym = YearMonth.from(today).minusMonths(24)
        fun d(day: Int) = ym.atDay(day).toString()
        val csv = buildString {
            appendLine("\"\",\"axio\",\"EXPENSE\",\"REPORT\",\"\",\"\",\"\",\"\",\"\",\"\",\"\"")
            appendLine("\"Name\",\"Sample User\",\"\",\"\",\"\",\"\",\"\",\"\",\"\",\"\",\"\"")
            appendLine("\"FROM\",\"${d(1)}\",\"TO\",\"${ym.atEndOfMonth()}\"")
            appendLine()
            appendLine("\"DATE\",\"TIME\",\"PLACE\",\"AMOUNT\",\"DR/CR\",\"ACCOUNT\",\"EXPENSE\",\"INCOME\",\"CATEGORY\",\"TAGS\",\"NOTE\"")
            appendLine("\"${d(1)}\",\"09:15 AM\",\"GREEN LEAF APARTMENTS\",\"9,500\",\"DR\",\"Axis Bank  1111\",\"Yes\",\"'-\",\"RENT\",\"#Flat\",\"Rent\"")
            appendLine("\"${d(2)}\",\"01:42 PM\",\"SWIGGY\",\"486.50\",\"DR\",\"HDFC credit 2222\",\"Yes\",\"'-\",\"FOOD & DRINKS\",\"#Friends, #Online\",\"Dinner\"")
            appendLine("\"${d(4)}\",\"10:00 AM\",\"CREDIT CARD BILL PAYMENT\",\"3,134\",\"DR\",\"Axis Bank  1111\",\"No\",\"'-\",\"BILL PAYMENT\",\"\",\"\"")
            appendLine("\"${d(4)}\",\"10:05 AM\",\"CREDIT CARD PAYMENT RECEIVED\",\"3,134\",\"CR\",\"HDFC credit 2222\",\"'-\",\"No\",\"BILL PAYMENT\",\"\",\"\"")
            appendLine("\"${d(6)}\",\"08:00 PM\",\"SELF\",\"15,000\",\"DR\",\"Axis Bank  1111\",\"No\",\"'-\",\"ACCOUNT TRANSFER\",\"\",\"\"")
            appendLine("\"${d(20)}\",\"06:30 PM\",\"SAMPLE EMPLOYER LTD\",\"50,000\",\"CR\",\"HDFC  3333\",\"'-\",\"Yes\",\"SALARY\",\"\",\"\"")
            appendLine("\"${d(21)}\",\"12:00 PM\",\"STEAM\",\"800\",\"CR\",\"HDFC credit 2222\",\"'-\",\"No\",\"REFUND\",\"#Online\",\"\"")
            appendLine("\"${d(23)}\",\"09:00 AM\",\"D MART\",\"1,250.75\",\"DR\",\"Axis Bank  1111\",\"Yes\",\"'-\",\"Groceries\",\"#Flat\",\"\"")
        }
        val vm = ImportVm(c.repo)
        rule.runOnUiThread { vm.read("axio-sample.csv", csv.length.toLong()) { csv } }
        val plan = waitFor(10_000) { vm.state.value.plan }
        check("Axio file read", plan != null, "${vm.state.value.error}")
        check("card bill payment found in the file (1)", plan?.preview?.cardBills == 1, "${plan?.preview}")
        setScreen { ImportRoute(vm, onboarding = false, back = {}, next = {}) }
        shot("import-preview")
        rule.onAllNodes(hasText("transactions", substring = true) and hasClickAction())[0].performClick()
        val res = waitFor(15_000) { vm.state.value.result }
        check("Axio import ran", res != null && res.added > 0, "$res")
        settle(); shot("import-done")
        val month = Period.Month(ym)
        val inMonth = txns().filter { inRange(it, month) }
        val bill = inMonth.filter { it.amountPaise == 3_134_00L }
        check("card bill imported once, as a card payment", bill.size == 1 && bill[0].type == TxnType.CARD_PAYMENT, "$bill")
        check("own transfer imported as a move", inMonth.any { it.amountPaise == 15_000_00L && it.type.isMove }, "$inMonth")
        show(Routes.breakdown(month))
        check("imported month spent ${rs(spent(month))}", waitText(rs(spent(month))))
        check("imported month moves ${rs(moved(month))} left out", waitText("left out, ${rs(moved(month))} in this period.", substring = true))
        shot("breakdown-imported-month")
        // Importing the same file again adds nothing.
        val vm2 = ImportVm(c.repo)
        rule.runOnUiThread { vm2.read("axio-sample.csv", csv.length.toLong()) { csv } }
        waitFor(10_000) { vm2.state.value.plan }
        rule.runOnUiThread { vm2.import() }
        val again = waitFor(15_000) { vm2.state.value.result }
        check("same file again adds nothing", again?.added == 0, "$again")
    }

    @Test fun a12_exportPdfAndCsv() = runBlocking {
        val vm = ExportVm(c.repo, c.bus)
        val st = withTimeout(15_000) { vm.state.filterNotNull().first() }
        val p = Period.ThisMonth
        val totals = st.text.totals.toMap()
        check("statement spent ${rs(spent(p))}", totals["Spent"] == rs(spent(p)), "$totals")
        check("statement came in ${rs(cameIn(p))}", totals["Came in"] == rs(cameIn(p)), "$totals")
        val visible = txns().filter { inRange(it, p) && !it.type.isMove }
        check("statement has a row for each spend and income (${visible.size})", st.text.rows.size == visible.size, "${st.text.rows.size} rows")
        val vet = st.text.rows.firstOrNull { it.payee == "Vet clinic" }
        check("statement row has category, tags, note and amount", vet != null && vet.categoryAndTags.contains("Pets") && vet.categoryAndTags.contains("#Weekend") && vet.note == "Annual shots, both cats" && vet.amount.contains("1,300"), "$vet")
        check("statement leaves out moves", st.text.rows.none { it.payee == "Transfer" || it.payee == "Credit card bill" })
        val f = File(app.cacheDir, "e2e-statement.pdf")
        val pages = f.outputStream().use { PdfWriter.write(st.text, it) }
        check("PDF written", pages >= 1 && f.readBytes().copyOfRange(0, 5).decodeToString() == "%PDF-", "pages $pages")
        val bitmaps = PdfRenderer(ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY)).use { r ->
            check("PDF opens with $pages pages", r.pageCount == pages, "${r.pageCount}")
            (0 until minOf(r.pageCount, 2)).map { i ->
                r.openPage(i).use { pg ->
                    Bitmap.createBitmap(pg.width * 2, pg.height * 2, Bitmap.Config.ARGB_8888).also { b -> b.eraseColor(AColor.WHITE); pg.render(b, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY) }
                }
            }
        }
        val inked = bitmaps.firstOrNull()?.let { b -> (0 until b.height step 8).sumOf { y -> (0 until b.width step 8).count { x -> b.getPixel(x, y) != AColor.WHITE } } } ?: 0
        check("PDF page has printed content", inked > 500, "$inked dark samples")
        for ((i, b) in bitmaps.withIndex()) {
            setScreen { Box(Modifier.fillMaxSize().background(Color.White)) { Image(b.asImageBitmap(), null, Modifier.fillMaxWidth(), contentScale = ContentScale.FillWidth) } }
            shot("pdf-page-${i + 1}")
        }
        show(Routes.EXPORT_PDF)
        shot("export-screen")

        val allTx = txns()
        val firstDay = allTx.minOf { c.clock.dateTime(it.atMillis).toLocalDate() }
        val files = CsvExport.build(c.repo, ExportScope.BOTH, DateRange(minOf(firstDay, today), maxOf(today, allTx.maxOf { c.clock.dateTime(it.atMillis).toLocalDate() })), "All time")
        check("CSV export makes a README and 4 files", files.keys.toList() == listOf("README.md", "transactions.csv", "holdings.csv", "accounts.csv", "repeating.csv"), "${files.keys}")
        val tx = files.entries.firstOrNull { it.key.contains("transactions") }?.value.orEmpty()
        val lines = tx.trim().lines()
        check("CSV header", lines.firstOrNull() == ExportReadme.transactions.columns.joinToString(",") { it.name }, lines.firstOrNull().orEmpty())
        check("CSV has every transaction (${txns().size})", lines.size - 1 == txns().size, "${lines.size - 1} rows")
        check("CSV row for the vet visit", lines.any { it.contains("Vet clinic") && it.contains("Pets") && it.contains("1300") && it.contains("Annual shots, both cats") }, lines.firstOrNull { it.contains("Vet") }.orEmpty())
        check("CSV holdings file lists every holding", files.entries.firstOrNull { it.key.contains("holdings") }?.value?.trim()?.lines()?.size == c.db.wealth().holdings().size + 1)
    }

    @Test fun a13_backupAndRestore() = runBlocking {
        val m = BackupManager(app, c)
        m.setPin("2580")
        val file = m.zip("2580")
        check("backup zip made", file.size > 1_000, "${file.size}")
        val count = txns().size
        val vet = ids["vet"] ?: 0
        c.repo.deleteTxn(vet)
        check("a transaction deleted after the backup", txns().size == count - 1)
        val wrong = runCatching { m.restore(file, "1111") }.exceptionOrNull()
        check("wrong PIN refused", (wrong as? BackupException)?.reason == BackupException.Reason.WRONG_PIN, "$wrong")
        m.restore(file, "2580")
        check("restore with the PIN brings it back", txns().size == count && c.db.txns().get(vet)?.note == "Annual shots, both cats")
        show(Routes.BACKUP)
        shot("backup")
        show(Routes.RESTORE)
        shot("restore")
    }

    @Test fun a14_appLock() {
        sh("locksettings set-pin 1234")
        try {
            runBlocking { c.repo.putSetting(Settings.LOCK_ENABLED, "1") }
            ActivityScenario.launch(MainActivity::class.java).use { sc ->
                Thread.sleep(3_000)
                var secure = false
                sc.onActivity { secure = it.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE != 0 }
                check("locked on open", c.lock.locked.value)
                check("screen hidden from screenshots and recents while locked on", secure)
                // The app asks for the phone's screen lock straight away, so the system prompt may sit over the lock screen.
                val lockShown = uiWait(By.text("Track-it is locked"), 4_000)
                val promptShown = uiWait(By.textContains("Unlock Track-it"), 3_000) || device.hasObject(By.textContains("PIN"))
                check("lock screen or the phone's PIN prompt shows", lockShown || promptShown, "lock screen $lockShown, prompt $promptShown; on screen: ${visibleTexts()}")
                device.findObject(By.text("Unlock"))?.click()
                Thread.sleep(2_500)
                sh("input text 1234"); Thread.sleep(500); sh("input keyevent 66")
                val open = waitFor(10_000) { if (!c.lock.locked.value) true else null }
                check("phone PIN unlocks the app", open == true)
                runBlocking { c.repo.putSetting(Settings.LOCK_ENABLED, "0") }
                Thread.sleep(2_000)
                sc.onActivity { secure = it.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE != 0 }
                check("turning the lock off allows screenshots again", !secure)
                check("home shows once unlocked", uiWait(By.textStartsWith("Good "), 10_000), "on screen: ${visibleTexts()}")
                shot("unlocked-home")
            }
        } finally {
            runBlocking { c.repo.putSetting(Settings.LOCK_ENABLED, "0") }
            sh("locksettings clear --old 1234")
        }
    }

    @Test fun a15_everyScreen() {
        val month = YearMonth.from(today).toString()
        val total = rs(runBlocking { c.repo.netWorthParts() }.sumOf { it.signed.paise })
        show(Routes.HOME)
        check("home net worth $total is the same as its parts", waitText(total, ms = 6_000))
        show(Routes.WEALTH)
        check("wealth net worth $total is the same as home", waitText(total, ms = 6_000))
        val routes = listOf(
            "home" to Routes.HOME, "spends" to Routes.SPENDS, "wealth" to Routes.WEALTH, "plan" to Routes.PLAN,
            "review" to Routes.REVIEW, "categories" to Routes.CATEGORIES, "recurring" to Routes.RECURRING,
            "recurring-new" to Routes.recurringEdit(), "asset-new" to Routes.assetEdit(), "growth" to Routes.GROWTH,
            "report" to Routes.report(month), "settings" to Routes.SETTINGS, "notify" to Routes.NOTIFY,
            "senders" to Routes.SMS_SENDERS, "learned" to Routes.LEARNED, "links" to Routes.LINKS, "accounts" to Routes.ACCOUNTS,
            "import" to Routes.IMPORT, "add-income" to Routes.add("INCOME"), "add-transfer" to Routes.add("TRANSFER"),
            "insights" to Routes.INSIGHTS, "net-worth" to Routes.NET_WORTH, "search" to Routes.search(),
            "drill" to Routes.drill("cat", c.db.categories().all().firstOrNull { it.name == "Shopping" }?.id ?: 0, Period.LastMonths(12)),
        )
        for ((name, r) in routes) {
            show(r)
            shot("screen-$name")
            if (name in setOf("home", "spends", "wealth", "plan", "settings", "report", "categories", "insights")) {
                swipeUp(); shot("screen-$name-2")
            }
        }
    }

    /** R2-25: the eye hides any mix of wealth, spend and transaction amounts, chosen with three checkboxes. */
    @Test fun a16_hideAmounts() {
        val worth = rs(runBlocking { c.repo.netWorthParts() }.sumOf { it.signed.paise })
        val spentNow = rs(spent(Period.ThisMonth) / 100 * 100)  // the ring shows whole rupees (round 4)
        val vet = rs(txns().first { it.payee == "Vet clinic" }.amountPaise)
        fun setting(k: String) = runBlocking { c.repo.observeSettings().first()[k] }
        show(Routes.HOME)
        check("home shows net worth with the eye open", waitText(worth))
        rule.onNode(hasContentDescription("Hide amounts")).performClick()
        check("eye closed: net worth hidden by default", waitFor(4_000) { if (!exists(worth)) true else null } == true)
        shot("home-hidden")
        rule.onNode(hasContentDescription("Show amounts")).performTouchInput { longClick() }
        check("long press on the eye opens what to hide", waitText("It hides what you tick here", substring = true))
        shot("hide-sheet")
        click("Net worth, balances, investments")
        click("Amounts in lists")
        settle(500)
        check("checkboxes saved: wealth off, spends on, transactions on", setting(Settings.HIDE_WEALTH) == "0" && setting(Settings.HIDE_SPENDS) == "1" && setting(Settings.HIDE_TXNS) == "1",
            "${setting(Settings.HIDE_WEALTH)} ${setting(Settings.HIDE_SPENDS)} ${setting(Settings.HIDE_TXNS)}")
        click("Done")
        settle(600)
        check("wealth unticked: net worth shows with the eye closed", waitText(worth))
        show(Routes.SPENDS)
        check("spends ticked: the spent amount is hidden", waitFor(4_000) { if (!exists(spentNow) && exists("%", substring = true)) true else null } == true)
        show(Routes.search())
        rule.onAllNodes(hasSetTextAction())[0].performTextInput("Vet")
        check("transactions ticked: the vet visit's amount is hidden", waitText("Vet clinic", ms = 5_000) && !exists(vet))
        shot("search-hidden")
        runBlocking { c.repo.setHide(false, false, false) }
        c.repo.memory.spendsPeriod.value = Period.ThisMonth  // Spends keeps the last period picked (round 4)
        show(Routes.SPENDS)
        var shown = waitText(spentNow)
        if (!shown) { show(Routes.SPENDS); shown = waitText(spentNow, ms = 10_000) }  // the hide settings reach the screen through a flow
        check("nothing ticked: closing the eye hides nothing", shown, "expected $spentNow; on screen: ${visibleTexts().take(400)}")
        rule.onNode(hasContentDescription("Show amounts")).performClick()
        settle(400)
        check("eye opens again", setting(Settings.HIDE_ON) == "0")
        runBlocking { c.repo.setHide(true, true, false) }
    }

    @Test fun z99_allChecksPassed() {
        Log.i(TAG, "SUMMARY ${passes} passed, ${failures.size} failed")
        failures.forEach { Log.e(TAG, "FAILED $it") }
        assertTrue("End-to-end checks failed:\n" + failures.joinToString("\n"), failures.isEmpty())
    }
}
