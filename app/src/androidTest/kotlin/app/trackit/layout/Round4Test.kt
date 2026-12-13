package app.trackit.layout

import android.os.ParcelFileDescriptor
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.trackit.TrackitApp
import app.trackit.core.format.Rupees
import app.trackit.core.model.AccountKind
import app.trackit.core.model.Money
import app.trackit.core.model.TxnSource
import app.trackit.core.model.TxnType
import app.trackit.data.AccountEntity
import app.trackit.data.SmsRecordEntity
import app.trackit.data.SmsStatus
import app.trackit.data.TxnDraft
import app.trackit.data.TxnEntity
import app.trackit.data.backfillHistory
import app.trackit.data.cleanUpIncome
import app.trackit.data.saveOwnerName
import app.trackit.ui.component.Tags
import app.trackit.ui.nav.TrackitNav
import app.trackit.ui.screen.Routes
import app.trackit.ui.theme.TrackitTheme
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Round 4 on the phone, bug by bug (docs/CHANGELOG.md, round 4). Each item gets PASS or FAIL in the log under TrackitR4
 * and in r4-report.txt, with a screenshot named after it. Data is the made-up [SampleData] plus a made-up owner,
 * "Riya Verma", whose own money and deposit payouts must not count as income.
 */
@RunWith(AndroidJUnit4::class)
class Round4Test {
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

    private fun settle(ms: Long = 1_200) {
        runCatching { rule.waitForIdle(); Thread.sleep(ms); rule.waitForIdle() }.onFailure { e ->
            val where = e.stackTrace.filter { it.className.startsWith("app.trackit") || it.className.startsWith("androidx.navigation") }.take(12).joinToString(" < ") { "${it.className.substringAfterLast('.')}.${it.methodName}:${it.lineNumber}" }
            val line = "FAIL error after \"$current\": ${e.javaClass.simpleName}: ${e.message?.take(160)} at $where"
            report.appendLine(line); failures += line; Log.e("TrackitR4", line, e)
        }
    }

    private fun show(route: String) {
        rule.runOnUiThread { screen.value = { TrackitNav(c, route) }; generation.intValue++ }
        settle(2_200)
    }

    private fun shot(name: String) {
        ins.waitForIdleSync(); Thread.sleep(300)
        sh("mkdir -p /sdcard/Download/trackit-shots")
        sh("screencap -p /sdcard/Download/trackit-shots/r4-$name.png")
    }

    private fun item(id: String, what: String, ok: Boolean, detail: String = "") {
        current = "$id $what"
        val line = (if (ok) "PASS" else "FAIL") + " $id $what" + if (!ok && detail.isNotEmpty()) " · $detail" else ""
        report.appendLine(line)
        if (ok) Log.i("TrackitR4", line) else { Log.e("TrackitR4", line); failures += line }
        shot(id.lowercase().replace("#", "item").replace(' ', '-') + "-" + what.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-').take(40))
    }

    private fun texts(): List<String> {
        val out = mutableListOf<String>()
        fun walk(n: SemanticsNode) {
            n.config.getOrNull(SemanticsProperties.Text)?.forEach { out += it.text }
            n.config.getOrNull(SemanticsProperties.EditableText)?.let { out += it.text }
            n.config.getOrNull(SemanticsProperties.ContentDescription)?.forEach { out += it }
            n.children.forEach(::walk)
        }
        rule.onAllNodes(isRoot(), useUnmergedTree = true).fetchSemanticsNodes().forEach(::walk)
        return out
    }

    private fun has(s: String) = texts().any { s in it }
    private fun waitHas(s: String, ms: Long = 6_000): Boolean {
        val end = System.currentTimeMillis() + ms
        while (System.currentTimeMillis() < end) { if (has(s)) return true; Thread.sleep(250) }
        return has(s)
    }
    private fun waitTag(tag: String, ms: Long = 6_000): Boolean {
        val end = System.currentTimeMillis() + ms
        while (System.currentTimeMillis() < end) { if (count(tag) > 0) return true; Thread.sleep(250) }
        return count(tag) > 0
    }
    private fun count(tag: String) = rule.onAllNodes(hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNodes().size
    private fun seen() = texts().distinct().take(40).joinToString(" | ")

    /** The text inside the node tagged [tag], or its description. */
    private fun textOf(tag: String): String? = runCatching {
        val n = rule.onAllNodes(hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNodes().firstOrNull() ?: return null
        val out = mutableListOf<String>()
        fun walk(x: SemanticsNode) { x.config.getOrNull(SemanticsProperties.Text)?.forEach { out += it.text }; x.children.forEach(::walk) }
        walk(n)
        out.joinToString(" ").ifBlank { n.config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString(" ") }
    }.getOrNull()

    private fun tap(tag: String? = null, text: String? = null): Boolean = runCatching {
        val m = if (tag != null) hasTestTag(tag) else hasText(text!!)
        val nodes = rule.onAllNodes(m, useUnmergedTree = true)
        if (nodes.fetchSemanticsNodes().isEmpty()) return false
        nodes[0].apply { runCatching { performScrollTo() } }.performClick(); settle(900); true
    }.getOrDefault(false)

    /** Taps a tab in the bottom bar the way a finger does: on the tab itself, not on a title with the same word. */
    private fun tabTap(label: String): Boolean = runCatching {
        val m = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab) and hasText(label)
        val nodes = rule.onAllNodes(m)
        if (nodes.fetchSemanticsNodes().isEmpty()) return false
        nodes[0].performClick(); settle(500); true
    }.getOrDefault(false)

    private fun pickPeriod(label: String) {
        tap(tag = "period_button")
        tap(text = label)
        tap(text = "Apply")
        settle(800)
    }

    private fun rs(paise: Long) = Rupees.format(Money(paise))

    @Test fun round4Items() {
        val ids = SampleData.seed(c)
        val today = LocalDate.now()
        rule.runOnUiThread { rule.activity.enableEdgeToEdge() }
        rule.setContent { TrackitTheme { Box(Modifier.fillMaxSize().background(Color(0xFF1A1714))) { key(generation.intValue) { screen.value?.invoke() } } } }
        rule.waitForIdle()

        // ---- 7. Came in: the owner's own money and deposit payouts are not income, and SMS copies of the import count once ----
        val incomeCat = runBlocking { c.db.categories().all().firstOrNull { it.kind == app.trackit.core.model.CategoryKind.INCOME }?.id }
        val at = today.atTime(9, 30).let { if (it.isAfter(LocalDateTime.now())) LocalDateTime.now().minusMinutes(5) else it }
        runBlocking {
            c.repo.saveTxn(TxnDraft(type = TxnType.INCOME, amount = Money(1_50_000_00), at = at, payee = "FD PRIN AND INT AUTO_REDEEM", accountId = ids.salary, categoryId = incomeCat, tagIds = emptySet(), note = "", countsInCap = false, source = TxnSource.IMPORT))
            c.repo.saveTxn(TxnDraft(type = TxnType.INCOME, amount = Money(70_000_00), at = at, payee = "riyaverma12@okaxis", accountId = ids.salary, categoryId = incomeCat, tagIds = emptySet(), note = "UPI", countsInCap = false, source = TxnSource.IMPORT))
            c.repo.saveTxn(TxnDraft(type = TxnType.INCOME, amount = Money(12_000_00), at = at, payee = "amit.k@okbank", accountId = ids.salary, categoryId = incomeCat, tagIds = emptySet(), note = "Rent share", countsInCap = false, source = TxnSource.IMPORT))
            // The same spend twice: once from the import on the account the export names "HDFC Bank", once from an SMS on the salary account.
            val importAcc = c.repo.saveAccount(AccountEntity(name = "HDFC Bank", bank = "HDFC", kind = AccountKind.BANK, last4 = null))
            c.repo.saveTxn(TxnDraft(type = TxnType.EXPENSE, amount = Money(4_321_00), at = at.minusHours(1), payee = "Sample Pharmacy", accountId = importAcc, categoryId = ids.shop, tagIds = emptySet(), note = "", countsInCap = true, source = TxnSource.IMPORT))
            val smsId = c.db.sms().insert(SmsRecordEntity(
                sender = "VM-HDFCBK", body = "Sample: Rs 4,321 spent from HDFC Bank A/c XX2207 at SAMPLE PHARMACY", bodyHash = "r4-dup", receivedAt = c.clock.millis(at.minusMinutes(55)),
                status = SmsStatus.CONFIRMED, bank = "HDFC", type = TxnType.EXPENSE, amountPaise = 4_321_00, last4 = "2207", instrument = "BANK", payee = "SAMPLE PHARMACY", ref = null, balancePaise = null,
            ))
            val now = System.currentTimeMillis()
            val smsTxn = c.db.txns().insert(TxnEntity(type = TxnType.EXPENSE, amountPaise = 4_321_00, atMillis = c.clock.millis(at.minusMinutes(55)), payee = "Sample Pharmacy", accountId = ids.salary, categoryId = ids.shop, source = TxnSource.SMS, smsId = smsId, createdAt = now, updatedAt = now))
            c.db.sms().update(c.db.sms().get(smsId)!!.copy(txnId = smsTxn))
            c.repo.saveOwnerName("Riya Verma")
            c.repo.cleanUpIncome()
        }
        val tx = runBlocking { c.db.txns().all() }
        val fd = tx.first { it.payee.startsWith("FD PRIN") }
        val own = tx.first { it.payee == "riyaverma12@okaxis" }
        val friend = tx.first { it.payee == "amit.k@okbank" }
        item("R4-1", "Deposit payout and own UPI are transfers in, a friend's money stays income",
            fd.type == TxnType.TRANSFER && fd.toAccountId == ids.salary && fd.accountId == null && own.type == TxnType.TRANSFER && friend.type == TxnType.INCOME,
            "fd=${fd.type} own=${own.type} friend=${friend.type}")
        val pharmacy = tx.filter { it.amountPaise == 4_321_00L }
        item("R4-2", "An SMS copy of an imported spend counts once", pharmacy.size == 1 && pharmacy[0].source == TxnSource.IMPORT && pharmacy[0].smsId != null, "rows=${pharmacy.map { "${it.source} sms=${it.smsId}" }}")
        // A new SMS from the owner's own UPI ID is saved as money in, not income.
        val ddMMMyy = today.format(DateTimeFormatter.ofPattern("dd-MMM-yy", Locale.ENGLISH)).uppercase()
        val ownSms = runBlocking { c.sms.ingest("VM-HDFCBK", "Update! INR 25,000.00 deposited in HDFC Bank A/c XX2207 on $ddMMMyy for UPI Cr-riyaverma12@okaxis-RIYA VERMA. Avl bal INR 3,01,500.00", System.currentTimeMillis() - 5_000) }
        val ownTxn = runBlocking { ownSms?.let { c.db.sms().get(it)?.txnId }?.let { c.db.txns().get(it) } }
        item("R4-1", "An SMS from the owner's own UPI ID is a transfer in", ownTxn?.type == TxnType.TRANSFER && ownTxn.toAccountId == ids.salary, "txn=${ownTxn?.type} to=${ownTxn?.toAccountId}")

        val monthStart = c.clock.millis(today.withDayOfMonth(1).atStartOfDay())
        val cameIn = runBlocking { c.db.txns().all() }.filter { it.type == TxnType.INCOME && it.atMillis >= monthStart }.sumOf { it.amountPaise }
        show(Routes.SPENDS)
        waitHas("Came in")
        pickPeriod("This month")
        val shown = textOf("total-Came in").orEmpty()
        item("R4-1", "Spends this month: came in is salary and real income only", rs(cameIn) in shown && rs(cameIn + 1_50_000_00 + 70_000_00) !in shown, "expected ${rs(cameIn)} · shown $shown")

        // ---- 6, 8. All time shows its start date in full, and the period stays when switching tabs ----
        pickPeriod("All time")
        val line = textOf("period_line").orEmpty()
        item("R4-8", "All time shows its start date", line.startsWith("Since ") && Regex("""\d{4}$""").containsMatchIn(line), "line=$line")
        tabTap("Wealth"); tabTap("Home"); tabTap("Spends")
        item("R4-8", "Spends keeps All time after switching tabs", textOf("period_line").orEmpty().startsWith("Since "), "line=${textOf("period_line")} · ${seen()}")
        pickPeriod("This month")
        tabTap("Wealth")
        pickPeriod("This year")
        tabTap("Insights"); tabTap("Wealth")
        item("R4-8", "Wealth keeps This year after switching tabs", waitHas("This year"), seen())
        pickPeriod("All time")

        // ---- 2. Home is not stuck after Spends and the chart ----
        show(Routes.HOME)
        waitTag("worth_card")
        repeat(5) { tabTap("Spends") }
        tabTap("Home")
        val homeAfterTabs = waitTag("worth_card", 4_000)
        runCatching { rule.onAllNodes(hasTestTag("budget_card"), useUnmergedTree = true)[0].performClick() }
        settle(1_000)
        val onSpends = waitHas("Came in", 4_000)
        repeat(3) { tabTap("Spends") }
        tabTap("Home")
        val homeAgain = waitTag("worth_card", 4_000)
        tabTap("Wealth"); tabTap("Home")
        val homeThird = waitTag("worth_card", 4_000)
        item("R4-4", "Home opens every time after Spends and the chart", homeAfterTabs && onSpends && homeAgain && homeThird, "tabs=$homeAfterTabs spends=$onSpends again=$homeAgain third=$homeThird · ${seen()}")

        // ---- 3. The ring shows whole rupees inside the ring ----
        val ring = textOf("ring_amount").orEmpty()
        item("R4-5", "Ring amount has no paise", ring.isNotBlank() && !Regex("""\.\d""").containsMatchIn(ring), "ring=$ring")

        // ---- 9. Home shows spending and net worth, each opening its tab ----
        val spendsCard = count("budget_card") == 1 && count("spend_mix") == 1 && !has("Per day") && !has("Came in")
        val worthCard = count("worth_card") == 1 && textOf("growth_line").orEmpty().isNotBlank()
        item("R4-9", "Home has a simple Spends card and a Net worth card", spendsCard && worthCard, "spends=$spendsCard worth=$worthCard growth=${textOf("growth_line")} · ${seen()}")
        tap(tag = "worth_card")
        item("R4-9", "Tapping Net worth opens Wealth", waitHas("Bank accounts and cash") || waitHas("Put in"), seen())
        tabTap("Home"); waitTag("worth_card")

        // ---- 5. The gear ----
        item("R4-6", "Settings gear on Home", count(Tags.GEAR) == 1)

        // ---- 4. The monthly plan can be changed from Settings ----
        show(Routes.SETTINGS)
        val planRow = waitHas("Monthly plan") && has("Take-home")
        tap(text = "Monthly plan")
        item("R4-7", "Settings opens the monthly plan to edit", planRow && waitHas("Save plan") && has("Spending cap"), seen())

        // ---- 1. Wealth history only from known balances ----
        val before = runBlocking { c.db.snapshots().all().map { it.date to it.paise } }
        runBlocking {
            // A large made-up credit with no balance line, two months ago: it must not change the past points.
            c.repo.saveTxn(TxnDraft(type = TxnType.INCOME, amount = Money(10_00_000_00), at = today.minusMonths(2).atTime(10, 0), payee = "Sample bonus", accountId = ids.sbi, categoryId = incomeCat, tagIds = emptySet(), note = "", countsInCap = false, source = TxnSource.IMPORT))
            c.repo.backfillHistory()
        }
        val after = runBlocking { c.db.snapshots().all().map { it.date to it.paise } }
        item("R4-3", "Income on an account with no balance never changes past net worth", before.isNotEmpty() && before == after, "before=${before.take(3)} after=${after.take(3)}")
        show(Routes.WEALTH)
        item("R4-3", "Wealth with investments shows Grew, Put in and Market", waitHas("Put in") && has("Market") && count("worth_chart") == 1, seen())
        runBlocking { for (h in c.db.wealth().holdings()) c.db.wealth().updateHolding(h.copy(archived = true)) }
        show(Routes.WEALTH)
        item("R4-9", "Wealth without investments says it is not complete", waitHas("not complete") && has("Bank accounts and cash only") && count("add_elsewhere") == 1 && !has("Put in"), seen())

        show(Routes.HOME)
        waitTag("worth_card")
        item("R4-9", "Home without investments says net worth is not complete", count("investments_missing") == 1 && has("not complete") && textOf("growth_line") == "Bank accounts and cash only", seen())
        runBlocking {
            c.db.recurring().all().forEach { c.db.recurring().delete(it.rule.id) }
            val rent = c.db.categories().all().firstOrNull { it.name == "Rent" }
            if (rent == null) c.db.categories().insert(app.trackit.data.CategoryEntity(name = "Rent", color = 0xFFE8C07A, budgetMode = app.trackit.core.model.BudgetMode.FIXED, budgetPaise = 22_000_00))
            else c.db.categories().update(rent.copy(budgetMode = app.trackit.core.model.BudgetMode.FIXED, budgetPaise = 22_000_00, archived = false))
        }
        show(Routes.HOME)
        waitTag("worth_card")
        item("R4-9", "With no repeating items, Rent offers Set date", has("Set date") && !has("Add rent, bills and SIPs"), seen())
        tap(text = "Set date")
        item("R4-9", "Set date opens a monthly bill for Rent", waitHas("Rent") && (has("Save") || has("Day")), seen())

        val out = File(tapp.getExternalFilesDir(null), "r4-report.txt")
        out.writeText(report.toString())
        sh("cp ${out.absolutePath} /sdcard/Download/trackit-shots/r4-report.txt")
        Log.i("TrackitR4", "done: ${failures.size} failed")
        assertTrue("Round 4 items failed:\n" + failures.joinToString("\n"), failures.isEmpty())
    }
}
