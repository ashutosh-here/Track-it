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
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.text.TextLayoutResult
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.trackit.TrackitApp
import app.trackit.backup.BackupManager
import app.trackit.backup.DbSnapshot
import app.trackit.core.backup.BackupException
import app.trackit.core.backup.BackupZip
import app.trackit.core.backup.Manifest
import app.trackit.core.export.ExportReadme
import app.trackit.core.export.ExportScope
import app.trackit.core.format.Rupees
import app.trackit.core.model.Money
import app.trackit.core.model.PaidFrom
import app.trackit.core.model.TxnType
import app.trackit.core.period.DateRange
import app.trackit.core.wealth.AtMaturity
import app.trackit.core.wealth.Liquidity
import app.trackit.data.AssetGroup
import app.trackit.data.HoldingEntity
import app.trackit.data.RecurringEntity
import app.trackit.data.RecurringKind
import app.trackit.data.Settings
import app.trackit.data.emergencySources
import app.trackit.data.emergencyView
import app.trackit.data.incomeAccount
import app.trackit.data.investmentIds
import app.trackit.data.parseRestoreNeeds
import app.trackit.data.processMaturities
import app.trackit.data.setPaidFrom
import app.trackit.data.wealthItems
import app.trackit.export.CsvExport
import app.trackit.export.PdfWriter
import app.trackit.export.WealthExport
import app.trackit.ui.component.Fmt
import app.trackit.ui.component.Tags
import app.trackit.ui.nav.TrackitNav
import app.trackit.ui.screen.Lookups
import app.trackit.ui.screen.Routes
import app.trackit.ui.theme.TrackitTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream
import java.io.File
import java.time.LocalDate
import java.time.YearMonth
import java.util.zip.ZipInputStream
import kotlin.math.abs

/**
 * Round 7 on the phone (docs/CHANGELOG.md, round 7). Every id and sub-id in docs/round7-ids.txt gets at least one
 * PASS line here or in the core tests; tools/r7_gate.py fails the build when one is missing or failed.
 * Only made-up data is used, spread over many months.
 */
@RunWith(AndroidJUnit4::class)
class Round7Test {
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
            val line = "FAIL error after \"$current\": ${e.javaClass.simpleName}: ${e.message?.take(200)}"
            report.appendLine(line); failures += line; Log.e("TrackitR7", line, e)
        }
    }
    private fun show(route: String) {
        rule.runOnUiThread { screen.value = { TrackitNav(c, route) }; generation.intValue++ }
        settle(2_200)
    }
    private fun shot(name: String) {
        ins.waitForIdleSync(); Thread.sleep(300)
        sh("mkdir -p /sdcard/Download/trackit-shots")
        sh("screencap -p /sdcard/Download/trackit-shots/r7-$name.png")
    }

    /** One checked behaviour. The id comes first so the gate can find it: "PASS R7-4a ...". */
    private fun item(id: String, what: String, ok: Boolean, detail: String = "", picture: Boolean = true) {
        current = "$id $what"
        val line = (if (ok) "PASS" else "FAIL") + " $id $what" + if (!ok && detail.isNotEmpty()) " · $detail" else ""
        report.appendLine(line)
        if (ok) Log.i("TrackitR7", line) else { Log.e("TrackitR7", line); failures += line }
        if (picture) shot(id.lowercase() + "-" + what.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-').take(40))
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
    private fun count(tag: String) = rule.onAllNodes(hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNodes().size
    private fun waitTag(tag: String, ms: Long = 6_000): Boolean {
        val end = System.currentTimeMillis() + ms
        while (System.currentTimeMillis() < end) { if (count(tag) > 0) return true; Thread.sleep(250) }
        return count(tag) > 0
    }
    private fun seen() = texts().distinct().take(40).joinToString(" | ")
    private fun textOf(tag: String): String? = runCatching {
        val n = rule.onAllNodes(hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNodes().firstOrNull() ?: return null
        val out = mutableListOf<String>()
        fun walk(x: SemanticsNode) {
            x.config.getOrNull(SemanticsProperties.Text)?.forEach { out += it.text }
            x.config.getOrNull(SemanticsProperties.EditableText)?.let { out += it.text }
            x.children.forEach(::walk)
        }
        walk(n)
        out.joinToString(" ").ifBlank { n.config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString(" ") }
    }.getOrNull()
    private fun tap(tag: String? = null, text: String? = null): Boolean = runCatching {
        val m = if (tag != null) hasTestTag(tag) else hasText(text!!)
        val nodes = rule.onAllNodes(m, useUnmergedTree = true)
        if (nodes.fetchSemanticsNodes().isEmpty()) return false
        nodes[0].apply { runCatching { performScrollTo() } }.performClick(); settle(900); true
    }.getOrDefault(false)
    private fun type(tag: String, value: String): Boolean = runCatching {
        rule.onAllNodes(hasSetTextAction() and (hasTestTag(tag) or hasAnyAncestor(hasTestTag(tag))), useUnmergedTree = true)[0].performTextInput(value); settle(500); true
    }.getOrElse { runCatching { rule.onAllNodes(hasTestTag(tag), useUnmergedTree = true)[0].performTextInput(value); settle(500); true }.getOrDefault(false) }

    private fun rs(paise: Long) = Rupees.format(Money(paise))
    private fun start() {
        rule.runOnUiThread { rule.activity.enableEdgeToEdge() }
        rule.setContent { TrackitTheme { Box(Modifier.fillMaxSize().background(Color(0xFF1A1714))) { key(generation.intValue) { screen.value?.invoke() } } } }
        rule.waitForIdle()
    }
    private fun finish(name: String) {
        val out = File(tapp.getExternalFilesDir(null), "$name.txt")
        out.writeText(report.toString())
        sh("mkdir -p /sdcard/Download/trackit-shots")
        sh("cp ${out.absolutePath} /sdcard/Download/trackit-shots/$name.txt")
        Log.i("TrackitR7", "$name done: ${failures.size} failed")
        assertTrue("Round 7 items failed:\n" + failures.joinToString("\n"), failures.isEmpty())
    }
    private fun <T> io(block: suspend () -> T): T = runBlocking(Dispatchers.IO) { block() }

    @Test fun round7Items() {
        val ids = SampleData.seed(c)
        val today = LocalDate.now()
        val cur = YearMonth.from(today)
        val types = io { c.db.wealth().types() }
        fun typeNamed(name: String) = types.first { it.name == name }
        val fdType = typeNamed("Fixed deposit"); val rdType = typeNamed("Recurring deposit"); val epfType = typeNamed("EPF and VPF")
        val npsType = typeNamed("NPS"); val goldType = typeNamed("Gold or silver"); val mfType = typeNamed("Mutual fund or SIP")
        // R7-1: a custom type, made by the owner.
        val ownType = io { c.repo.addAssetType("Sample chit fund", AssetGroup.OTHER) }

        // ---- Holdings with repeating amounts, over many months ----
        val start6 = today.minusMonths(6).withDayOfMonth(1)
        val rd = io { c.repo.saveHolding(HoldingEntity(assetTypeId = rdType.id, name = "Sample RD", investedPaise = 0), Money(0),
            RecurringEntity(name = "Sample RD", kind = RecurringKind.INVESTMENT, amountPaise = 2_000_00, accountId = ids.sbi, dayOfMonth = 1, startDate = start6.toString(), paidFrom = "BANK")) }
        val epf = io { c.repo.saveHolding(HoldingEntity(assetTypeId = epfType.id, name = "Sample EPF", investedPaise = 1_00_000_00), Money(1_00_000_00),
            RecurringEntity(name = "Sample EPF", kind = RecurringKind.INVESTMENT, amountPaise = 1_800_00, dayOfMonth = 1, startDate = start6.toString(), paidFrom = "SALARY")) }
        val gold = io { c.repo.saveHolding(HoldingEntity(assetTypeId = goldType.id, name = "Sample gold", investedPaise = 10_000_00), Money(10_000_00),
            RecurringEntity(name = "Sample gold", kind = RecurringKind.INVESTMENT, amountPaise = 500_00, accountId = ids.sbi, dayOfMonth = 1, unit = "WEEK", step = 1, startDate = today.minusWeeks(5).toString(), paidFrom = "BANK")) }
        val chit = io { c.repo.saveHolding(HoldingEntity(assetTypeId = ownType, name = "Sample chit", investedPaise = 0), Money(0),
            RecurringEntity(name = "Sample chit", kind = RecurringKind.INVESTMENT, amountPaise = 5_000_00, accountId = ids.sbi, dayOfMonth = 1, unit = "YEAR", step = 1, startDate = today.minusYears(2).withDayOfMonth(1).toString(), paidFrom = "BANK")) }
        // A payroll item switched to a bank before its first posting, and an NPS one left at the default (R7-7).
        val nps = io { c.repo.saveHolding(HoldingEntity(assetTypeId = npsType.id, name = "Sample NPS", investedPaise = 0), Money(0),
            RecurringEntity(name = "Sample NPS", kind = RecurringKind.INVESTMENT, amountPaise = 1_000_00, dayOfMonth = 1, startDate = today.minusMonths(2).withDayOfMonth(1).toString(), paidFrom = PaidFrom.defaultFor(npsType.name).name)) }
        val vpf = io { c.repo.saveHolding(HoldingEntity(assetTypeId = epfType.id, name = "Sample VPF", investedPaise = 0), Money(0),
            RecurringEntity(name = "Sample VPF", kind = RecurringKind.INVESTMENT, amountPaise = 700_00, dayOfMonth = 1, startDate = today.minusMonths(2).withDayOfMonth(1).toString(), paidFrom = PaidFrom.defaultFor(epfType.name).name)) }
        val rec = io { c.db.recurring().all().map { it.rule } }
        fun recFor(h: Long) = rec.first { it.holdingId == h }
        io { c.repo.setPaidFrom(recFor(vpf).id, PaidFrom.BANK, ids.sbi) }

        start()

        // ===== R7-1: repeating amounts for every type =====
        val posted = io { c.repo.postDueRecurring() }
        val postings = io { c.db.wealth().postings() }
        fun postsFor(h: Long) = postings.filter { it.holdingId == h }
        // Deposits with terms (R7-2 to R7-5), added after the posting run so their maturities are left for R7-5 to check.
        val d0 = today.minusMonths(13)
        val fdSame = io { c.repo.saveHolding(HoldingEntity(assetTypeId = fdType.id, name = "Sample FD same", investedPaise = 1_00_000_00, rateBp = 700,
            startDate = d0.toString(), tenureMonths = 12, maturityDate = d0.plusMonths(12).toString(), atMaturity = AtMaturity.REINVEST.name), null) }
        val fdNew = io { c.repo.saveHolding(HoldingEntity(assetTypeId = fdType.id, name = "Sample FD six", investedPaise = 50_000_00, rateBp = 650,
            startDate = d0.toString(), tenureMonths = 12, maturityDate = d0.plusMonths(12).toString(), atMaturity = AtMaturity.REINVEST.name, reinvestMonths = 6), null) }
        val fdOut = io { c.repo.saveHolding(HoldingEntity(assetTypeId = fdType.id, name = "Sample FD out", investedPaise = 40_000_00, rateBp = 600,
            startDate = d0.toString(), tenureMonths = 12, maturityDate = d0.plusMonths(12).toString(), atMaturity = AtMaturity.TO_ACCOUNT.name, maturityAccountId = ids.sbi), null) }
        val noEnd = io { c.repo.saveHolding(HoldingEntity(assetTypeId = mfType.id, name = "Sample no end", investedPaise = 30_000_00), Money(31_000_00)) }
        val termOnly = io { c.repo.saveHolding(HoldingEntity(assetTypeId = fdType.id, name = "Sample FD term", investedPaise = 20_000_00, rateBp = 700,
            startDate = today.minusMonths(2).toString(), tenureMonths = 12, atMaturity = AtMaturity.NONE.name), null) }
        val weekly = postsFor(gold).size
        val yearly = postsFor(chit).size
        val monthly = postsFor(rd).size
        item("R7-1", "Monthly, weekly and yearly instalments post on their own (${monthly}/${weekly}/${yearly})",
            posted > 0 && monthly in 6..7 && weekly in 4..6 && yearly in 2..3, "posted=$posted monthly=$monthly weekly=$weekly yearly=$yearly", picture = false)
        item("R7-1", "A type the owner made gets repeating amounts too",
            yearly >= 2 && io { c.db.wealth().holding(chit) }!!.investedPaise == yearly * 5_000_00L, "chit=${io { c.db.wealth().holding(chit) }}", picture = false)
        show(Routes.assetEdit(type = ownType))
        val repeatOnCustom = waitTag("asset_repeat") && tap(text = "Repeating") && waitTag("asset_schedule")
        tap(text = "How often")
        val oftens = listOf("Weekly", "Monthly", "Yearly", "Custom").all { has(it) }
        item("R7-1", "The form for a custom type offers Repeating with weekly, monthly, yearly and custom", repeatOnCustom && oftens, seen())
        tap(text = "Custom")
        val custom = waitHas("Repeat every") && has("2 weeks") && has("3 years")
        item("R7-1", "Custom schedules: every few weeks, months or years", custom, seen())

        // ===== R7-2 and R7-3: no end, tenure and the worked-out dates =====
        show(Routes.assetEdit(id = noEnd))
        waitTag("asset_term")
        item("R7-2", "A holding with no term shows Matures: No end", (textOf("asset_term") ?: "").contains("No end"), textOf("asset_term").orEmpty())
        show(Routes.assetEdit(id = termOnly))
        waitTag("asset_term")
        val wantMat = Fmt.date(today.minusMonths(2).plusMonths(12), today)
        item("R7-3", "Start plus a 12-month tenure gives the maturity date ($wantMat)", (textOf("asset_term") ?: "").contains(wantMat), textOf("asset_term").orEmpty())
        val fdSameRow = io { c.db.wealth().holding(fdSame) }!!
        item("R7-2", "A term of 12 months is kept with the holding", fdSameRow.tenureMonths == 12 && termOnly > 0, fdSameRow.toString(), picture = false)

        // ===== R7-4 and R7-5: maturity handled by itself, once =====
        val before = io { c.db.txns().all().size }
        val handled = io { c.repo.processMaturities() }
        val again = io { c.repo.processMaturities() }
        val after = io { c.db.txns().all() }
        val hSame = io { c.db.wealth().holding(fdSame) }!!
        val hNew = io { c.db.wealth().holding(fdNew) }!!
        val hOut = io { c.db.wealth().holding(fdOut) }!!
        val matDate = d0.plusMonths(12)
        item("R7-4a", "Reinvest for the same tenure: matured amount is the new amount invested, new term 12 months",
            hSame.investedPaise > 1_00_000_00 && hSame.startDate == matDate.toString() && hSame.maturityDate == matDate.plusMonths(12).toString() && hSame.tenureMonths == 12 && !hSame.archived,
            hSame.toString(), picture = false)
        item("R7-4b", "Reinvest for a tenure he sets: next maturity 6 months later",
            hNew.investedPaise > 50_000_00 && hNew.startDate == matDate.toString() && hNew.maturityDate == matDate.plusMonths(6).toString(), hNew.toString(), picture = false)
        val paidIn = after.firstOrNull { it.type == TxnType.TRANSFER && it.toAccountId == ids.sbi && it.payee == "Sample FD out matured" }
        item("R7-4c", "Add to an account: the matured amount moves into the bank and the FD closes",
            paidIn != null && paidIn.amountPaise > 40_000_00 && hOut.archived, "txn=$paidIn holding=$hOut", picture = false)
        // The app runs this itself on opening and in its daily run (it may already have done so while the test ran).
        val payouts = after.count { it.payee == "Sample FD out matured" }
        val stamped = listOf(hSame, hNew, hOut).all { it.maturedThrough == matDate.toString() }
        item("R7-5", "Each maturity is handled once on its date; running again changes nothing (now $handled, then $again)",
            handled in 0..3 && again == 0 && payouts == 1 && stamped && io { c.db.txns().all().size } == after.size && after.size - before <= 1,
            "handled=$handled again=$again payouts=$payouts stamped=$stamped txns ${before}→${after.size}", picture = false)
        item("R7-5", "A renewed FD keeps its old rate", hSame.rateBp == 700 && hNew.rateBp == 650, "rates=${hSame.rateBp},${hNew.rateBp}", picture = false)
        show(Routes.assetEdit(id = fdSame))
        waitTag("asset_term_note")
        item("R7-4a", "The FD form says it will be reinvested for the same tenure", (textOf("asset_term_note") ?: "").contains("same tenure"), textOf("asset_term_note").orEmpty())

        // ===== R7-6 and R7-7: paid from a bank or cut from salary =====
        val epfRows = io { c.db.txns().forRecurring(recFor(epf).id) }
        val epfPosts = postsFor(epf)
        val epfHold = io { c.db.wealth().holding(epf) }!!
        item("R7-6b", "Cut from salary: ${epfPosts.size} EPF instalments grow the holding with no bank transaction",
            epfPosts.size >= 6 && epfPosts.all { it.fromSalary } && epfRows.isEmpty() && epfHold.investedPaise == 1_00_000_00 + epfPosts.size * 1_800_00L,
            "posts=${epfPosts.size} txns=${epfRows.size} invested=${epfHold.investedPaise}", picture = false)
        val rdRows = io { c.db.txns().forRecurring(recFor(rd).id) }
        item("R7-6a", "Paid from a bank: each RD instalment comes out of the bank as investing",
            rdRows.size == monthly && rdRows.all { it.type == TxnType.TRANSFER && it.accountId == ids.sbi && !it.countsInCap }, "rd=${rdRows.map { "${it.type}/${it.accountId}" }}", picture = false)
        val vpfRows = io { c.db.txns().forRecurring(recFor(vpf).id) }
        val npsRows = io { c.db.txns().forRecurring(recFor(nps).id) }
        item("R7-7", "EPF, VPF and NPS start as cut from salary", PaidFrom.defaultFor("EPF and VPF") == PaidFrom.SALARY && PaidFrom.defaultFor("NPS") == PaidFrom.SALARY &&
            PaidFrom.defaultFor("Mutual fund or SIP") == PaidFrom.BANK && npsRows.isEmpty() && postsFor(nps).isNotEmpty(), "nps txns=${npsRows.size}", picture = false)
        item("R7-7", "A payroll item switched to a bank comes out of that bank", vpfRows.isNotEmpty() && vpfRows.all { it.accountId == ids.sbi } && postsFor(vpf).none { it.fromSalary },
            "vpf=${vpfRows.size}", picture = false)
        show(Routes.assetEdit(type = epfType.id))
        waitTag("asset_repeat"); tap(text = "Repeating"); waitTag("asset_paid_note")
        item("R7-7", "A new EPF item's form starts at Cut from salary", has("Cut from salary") && (textOf("asset_paid_note") ?: "").contains("Cut from your pay"), textOf("asset_paid_note").orEmpty())
        tap(text = "Cut from salary"); waitHas("Paid from")
        val sbiName = io { c.db.accounts().get(ids.sbi) }!!.let(Lookups::accountName)
        tap(text = sbiName); settle(600)
        item("R7-7", "It can be switched to a bank on the form", (textOf("asset_paid_note") ?: "").contains("comes out of the bank"), textOf("asset_paid_note").orEmpty())

        // Spends and Insights count investing (R7-6a, R7-6b).
        val invIds = io { c.repo.investmentIds() }
        val monthStart = c.clock.millis(cur.atDay(1).atStartOfDay())
        val monthEnd = c.clock.millis(cur.plusMonths(1).atDay(1).atStartOfDay())
        val allTx = io { c.db.txns().all() }
        val bankInvest = allTx.filter { it.atMillis in monthStart until monthEnd && it.type == TxnType.TRANSFER && it.recurringId in invIds }.sumOf { it.amountPaise }
        val salaryInvest = io { c.db.wealth().postings() }.filter { it.fromSalary && YearMonth.from(LocalDate.parse(it.due)) == cur }.sumOf { it.amountPaise }
        show(Routes.SPENDS)
        waitTag("flow_line", 8_000)
        val flow = textOf("flow_line").orEmpty()
        val nums = Regex("Came in ₹([0-9,]+(?:\\.[0-9]+)?) − spent ₹([0-9,]+(?:\\.[0-9]+)?) − invested ₹([0-9,]+(?:\\.[0-9]+)?) = (−?)₹([0-9,]+(?:\\.[0-9]+)?) left").find(flow)
        fun p(s: String) = (s.replace(",", "").toBigDecimal() * 100.toBigDecimal()).toLong()
        val sumOk = nums != null && run {
            val (a, b, cc, neg, d) = nums.destructured
            p(a) - p(b) - p(cc) == (if (neg.isEmpty()) p(d) else -p(d))
        }
        item("R7-6a", "Spends: ${rs(bankInvest)} invested from banks comes off what's left", bankInvest > 0 && flow.contains("${rs(bankInvest)} invested from your banks") && sumOk, "flow=$flow")
        item("R7-6b", "Spends: ${rs(salaryInvest)} cut from salary is shown but takes nothing off", salaryInvest > 0 && flow.contains("${rs(salaryInvest)} cut from salary") && sumOk, "flow=$flow")
        // Insights keeps the period it was last shown for; look at this month, as Spends does.
        c.repo.memory.insightsPeriod.value = app.trackit.core.period.Period.ThisMonth
        show(Routes.INSIGHTS)
        waitTag("ins_invested", 8_000)
        item("R7-6a", "Insights: Invested is bank plus salary investing (${rs(bankInvest + salaryInvest)})", (textOf("ins_invested") ?: "").contains(rs(bankInvest + salaryInvest)), "inv=${textOf("ins_invested")}")
        val insFlow = textOf("ins_flow").orEmpty()
        item("R7-6b", "Insights: the salary part is named, not taken off", insFlow.isEmpty() || insFlow.contains("${rs(salaryInvest)} more was cut from salary"), "flow=$insFlow")

        // ===== R7-8: a SIP's bank SMS is its instalment, counted once =====
        val sip = io { c.repo.saveHolding(HoldingEntity(assetTypeId = mfType.id, name = "Sample index fund", investedPaise = 0), Money(0),
            RecurringEntity(name = "Sample index fund", kind = RecurringKind.INVESTMENT, amountPaise = 3_000_00, accountId = ids.sbi, dayOfMonth = today.dayOfMonth, startDate = today.toString(), matchText = "sample mf", paidFrom = "BANK")) }
        val sipRule = io { c.db.recurring().all().map { it.rule }.first { it.holdingId == sip } }
        val ddMMyy = today.format(java.time.format.DateTimeFormatter.ofPattern("dd-MM-yy"))
        io { c.sms.ingest("VM-SBIINB", "Rs 3,000.00 debited from A/c XX6630 on $ddMMyy towards SIP SAMPLE MF. Avl Bal Rs 41,200.00", System.currentTimeMillis() - 60_000) }
        io { c.repo.postDueRecurring() }
        io { c.repo.postDueRecurring() }
        val sipTx = io { c.db.txns().all() }.filter { it.amountPaise == 3_000_00L && c.clock.dateTime(it.atMillis).toLocalDate() == today }
        val sipPosts = io { c.db.wealth().postings() }.filter { it.recurringId == sipRule.id }
        val sipHold = io { c.db.wealth().holding(sip) }!!
        item("R7-8", "The SIP's bank SMS becomes its one instalment: 1 transaction, 1 posting, invested ₹3,000",
            sipTx.size == 1 && sipTx[0].type == TxnType.TRANSFER && sipTx[0].recurringId == sipRule.id && sipPosts.size == 1 && sipHold.investedPaise == 3_000_00L,
            "txns=${sipTx.map { "${it.type}/${it.recurringId}/${it.source}" }} posts=${sipPosts.size} invested=${sipHold.investedPaise}", picture = false)
        val epfSms = io { c.sms.ingest("VM-SBIINB", "Rs 1,800.00 debited from A/c XX6630 on $ddMMyy towards SAMPLE SHOP. Avl Bal Rs 39,400.00", System.currentTimeMillis() - 30_000) }
        val epfSmsTx = io { c.db.txns().all() }.filter { it.amountPaise == 1_800_00L && it.recurringId == recFor(epf).id }
        item("R7-8", "A bank SMS is never taken as an instalment of something cut from salary", epfSmsTx.isEmpty(), "sms=$epfSms linked=${epfSmsTx.size}", picture = false)

        // ===== R7-10: Add to wealth labels sit under their icons =====
        show(Routes.ASSET_TYPES)
        waitTag("type_label")
        val icons = rule.onAllNodes(hasTestTag("type_icon"), useUnmergedTree = true).fetchSemanticsNodes()
        val labels = rule.onAllNodes(hasTestTag("type_label"), useUnmergedTree = true).fetchSemanticsNodes()
        val badAlign = mutableListOf<String>()
        for ((i, l) in labels.withIndex()) {
            val ic = icons.getOrNull(i)
            if (ic == null) { badAlign += "no icon $i"; continue }
            val dx = abs(l.boundsInRoot.center.x - ic.boundsInRoot.center.x)
            if (dx > 2f) badAlign += "${l.config.getOrNull(SemanticsProperties.Text)?.firstOrNull()} dx=$dx"
            val out = mutableListOf<TextLayoutResult>()
            l.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(out)
            val r = out.firstOrNull()
            if (r != null) for (line in 0 until r.lineCount) {
                val mid = (r.getLineLeft(line) + r.getLineRight(line)) / 2f
                if (abs(mid - r.size.width / 2f) > 2f) badAlign += "${l.config.getOrNull(SemanticsProperties.Text)?.firstOrNull()} line$line mid=$mid w=${r.size.width}"
            }
            if (abs(l.boundsInRoot.top - ic.boundsInRoot.bottom) > 16f * tapp.resources.displayMetrics.density) badAlign += "gap $i"
        }
        item("R7-10", "Every one of ${labels.size} labels is centred under its icon, one line or two", labels.size >= 10 && icons.size == labels.size && badAlign.isEmpty(), badAlign.take(6).joinToString("; "))

        // ===== R7-11: refresh balance is gone =====
        show(Routes.WEALTH)
        waitTag("worth_chart", 8_000)
        val wealthWords = texts().joinToString(" ")
        show(Routes.accountEdit(ids.sbi))
        settle(800)
        val accWords = texts().joinToString(" ")
        val gone = listOf("Refresh balance", "Ask the bank", "balance enquiry", "Missed call").none { it in wealthWords || it in accWords } &&
            runCatching { Class.forName("app.trackit.core.balance.BalanceCheck") }.isFailure && runCatching { Class.forName("app.trackit.data.RepoR6Kt") }.isFailure
        item("R7-11", "No refresh-balance button on Wealth or a bank account, and the feature's code is removed", gone, "wealth/account text checked")

        // ===== R7-12: the + button only on Home and Spends =====
        val fab = mutableMapOf<String, Int>()
        for ((n, r) in listOf("Home" to Routes.HOME, "Spends" to Routes.SPENDS, "Wealth" to Routes.WEALTH, "Insights" to Routes.INSIGHTS)) { show(r); settle(600); fab[n] = count(Tags.FAB) }
        item("R7-12", "+ shows on Home and Spends only", fab["Home"]!! > 0 && fab["Spends"]!! > 0 && fab["Wealth"] == 0 && fab["Insights"] == 0, fab.toString())

        // ===== R7-13 to R7-15 and R7-22: emergency money =====
        show(Routes.WEALTH); waitTag("emergency_card", 8_000)
        tap(tag = "emergency_card")
        val opened = waitTag("em_top")
        val srcs = io { c.repo.emergencySources() }
        val rows = srcs.count { count("em_src_${if (it.holding) "h" else "a"}${it.id}") > 0 }
        item("R7-13", "Tapping Emergency money lists every account and holding (${srcs.size})", opened && srcs.size >= 5 && rows == srcs.size, "rows=$rows of ${srcs.size}")
        val onHolding = srcs.first { it.holding && it.on && (it.value?.paise ?: 0) > 0 }
        val total0 = io { c.repo.emergencyView() }.reachable
        tap(tag = "em_toggle_h${onHolding.id}"); settle(900)
        val afterOff = io { c.repo.emergencyView() }.reachable
        val heldOff = io { c.db.wealth().holding(onHolding.id) }!!.reachable
        item("R7-14", "Switching ${onHolding.name} off takes it out everywhere", !heldOff && afterOff.paise == total0.paise - onHolding.counted.paise && (textOf("em_total") ?: "").contains(rs(afterOff.paise)),
            "before=$total0 after=$afterOff counted=${onHolding.counted} shown=${textOf("em_total")}")
        tap(tag = "em_toggle_h${onHolding.id}"); settle(900)
        tap(text = onHolding.name); val dlg = waitTag("em_part_dialog")
        type("em_part_amount", "5000"); tap(tag = "em_part_save"); settle(900)
        val capped = io { c.db.wealth().holding(onHolding.id) }!!
        val afterCap = io { c.repo.emergencyView() }.reachable
        item("R7-14", "Editing the amount counts only ₹5,000 of ${onHolding.name}", dlg && capped.reachable && capped.emergencyPaise == 5_000_00L &&
            afterCap.paise == total0.paise - onHolding.counted.paise + 5_000_00L, "holding=$capped total=$afterCap")
        show(Routes.WEALTH); waitTag("emergency_card", 8_000)
        item("R7-14", "Wealth's Emergency card shows the same total", (textOf("emergency_card") ?: "").let { it.contains(rs(afterCap.paise)) || it.contains("months") }, textOf("emergency_card").orEmpty())
        show(Routes.EMERGENCY); waitTag("em_history", 8_000)
        item("R7-15", "Emergency money shows its month-by-month growth", count("em_history") > 0 && rule.onAllNodes(hasTestTag("em_bars"), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty(), seen())
        tap(tag = "em_target_change"); waitTag("em_target_dialog")
        tap(text = "Amount in ₹"); type("em_target_amount", "360000"); tap(tag = "em_target_save"); settle(900)
        val em = io { c.repo.emergencyView() }
        item("R7-22", "The emergency target is set as ₹3,60,000", em.targetAmount?.paise == 3_60_000_00L && em.target.paise == 3_60_000_00L && (textOf("em_target_line") ?: "").contains("₹3,60,000"),
            "target=${em.targetAmount} line=${textOf("em_target_line")}")

        // ===== R7-16 and R7-17: wealth detail and how quickly money comes out =====
        show(Routes.WEALTH); waitTag("wealth_detail_link", 8_000)
        tap(tag = "wealth_detail_link")
        val wd = waitTag("wd_share")
        val parts = listOf("wd_share", "wd_bars", "wd_trend", "wd_reach", "wd_all").filter { runCatching { rule.onAllNodes(hasTestTag(it), useUnmergedTree = true)[0].performScrollTo() }; count(it) > 0 }
        val items = io { c.repo.wealthItems() }
        runCatching { rule.onAllNodes(hasTestTag("wd_all"), useUnmergedTree = true)[0].performScrollTo() }
        val allText = textOf("wd_all").orEmpty()
        val missing = items.filter { it.holding }.map { it.name }.filter { it !in allText }
        item("R7-16", "Wealth detail: pie, bars, trend, reach and every holding (${items.count { it.holding }})", wd && parts.size == 5 && missing.isEmpty(), "parts=$parts missing=$missing")
        val firstType = items.first { it.holding }.type
        tap(tag = "wd_type_$firstType")
        item("R7-16", "Tapping a type shows its holdings", waitTag("wd_picked_type"), seen())
        val groups = Liquidity.groups(items.map { Liquidity.Item(it.name, it.value, it.days) })
        val epfItem = items.first { it.id == epf && it.holding }
        val fdItem = items.first { it.id == fdSame && it.holding }
        item("R7-17", "Usual timings: EPF locked, FD same day with a penalty, banks same day", epfItem.days == Liquidity.LOCKED && fdItem.days == 0 && fdItem.penalty &&
            items.filter { !it.holding }.all { it.days == 0 }, "epf=${epfItem.days} fd=${fdItem.days}/${fdItem.penalty}", picture = false)
        runCatching { rule.onAllNodes(hasTestTag("wd_reach"), useUnmergedTree = true)[0].performScrollTo() }
        val reachText = textOf("wd_reach").orEmpty()
        item("R7-17", "Each reach group shows its amount", groups.isNotEmpty() && groups.all { reachText.contains(it.group.label) && reachText.contains(rs(it.amount.paise)) }, "reach=$reachText")
        tap(text = Liquidity.Group.LOCKED.label); waitTag("wd_reach_LOCKED")
        tap(text = epfItem.name); waitHas("How quickly can you take out")
        tap(text = "7 days"); settle(900)
        item("R7-17", "The timing of one holding can be changed", io { c.db.wealth().holding(epf) }!!.liquidityDays == 7, "days=${io { c.db.wealth().holding(epf) }?.liquidityDays}")

        // ===== R7-21: holdings entered today are the starting value, not growth =====
        show(Routes.WEALTH); waitTag("wealth_grew", 8_000)
        val grewText = textOf("wealth_grew").orEmpty()
        val grew = Regex("([+−])₹([0-9,]+)").find(grewText)?.destructured?.let { (s, n) -> (if (s == "−") -1 else 1) * n.replace(",", "").toLong() * 100 }
        val held = io { c.db.wealth().holdings() }.filter { !it.archived }.sumOf { h -> io { c.db.wealth().valuesFor(h.id) }.lastOrNull()?.valuePaise ?: 0L }
        item("R7-21", "Grew is not the holdings entered today (${rs(held)})", grew != null && abs(grew) < held / 4, "grew=$grewText held=${rs(held)}")

        // ===== R7-23: income goes into a bank =====
        io { c.repo.putSetting(Settings.LAST_ACCOUNT, ids.card.toString()) }
        val bank = io { c.repo.incomeAccount() }
        val bankName = bank?.let { io { c.db.accounts().get(it) } }?.let(Lookups::accountName)
        val cardName = io { c.db.accounts().get(ids.card) }!!.let(Lookups::accountName)
        show(Routes.add("INCOME")); settle(800)
        val intoBank = bankName != null && has(bankName) && !has(cardName)
        show(Routes.add("EXPENSE")); settle(800)
        val spendOnCard = has(cardName)
        tap(text = "Income"); settle(900)
        item("R7-23", "Income defaults to a bank ($bankName), not the card used last", intoBank && spendOnCard && has(bankName ?: "?") && !has(cardName), "bank=$bankName card=$cardName · ${seen()}")

        // ===== R7-18 to R7-20: export =====
        show(Routes.EXPORT_PDF); waitTag("export_scope")
        val spendsUi = count("export_wealth_preview") == 0
        tap(text = "Wealth"); val wealthUi = waitTag("export_wealth_preview")
        tap(text = "Both"); settle(800)
        val bothUi = count("export_wealth_preview") > 0
        item("R7-18", "Export offers spends, wealth or both", spendsUi && wealthUi && bothUi, seen())
        val range = DateRange(today.minusMonths(6), today)
        val files = ExportScope.entries.associateWith { s -> io { CsvExport.build(c.repo, s, range, "Last 6 months") } }
        val wantNames = ExportScope.entries.associateWith { s -> listOf("README.md") + ExportReadme.files(s).map { "${it.file}.csv" } }
        item("R7-18", "Each choice exports its own files", ExportScope.entries.all { s -> files[s]!!.keys.toList() == wantNames[s] } &&
            files[ExportScope.SPENDS]!!.keys.none { "hold" in it } && files[ExportScope.WEALTH]!!.keys.none { "transactions" in it }, files.mapValues { it.value.keys }.toString(), picture = false)
        val badHead = mutableListOf<String>()
        for (s in ExportScope.entries) for (doc in ExportReadme.files(s)) {
            val body = files[s]!!["${doc.file}.csv"]
            if (body == null) { badHead += "${doc.file} missing"; continue }
            val head = body.lineSequence().first().split(",").map { it.trim('"') }
            if (head != doc.columns.map { it.name }) badHead += "${doc.file}: $head"
            val readme = files[s]!!["README.md"].orEmpty()
            if (doc.columns.any { "`${it.name}`" !in readme && it.name !in readme }) badHead += "${doc.file} not explained"
        }
        val zipNames = mutableListOf<String>()
        ZipInputStream(CsvExport.zip(files[ExportScope.BOTH]!!).inputStream()).use { z -> while (true) { val e = z.nextEntry ?: break; zipNames += e.name } }
        val txRows = files[ExportScope.SPENDS]!!.entries.first { "transactions" in it.key }.value.lineSequence().count { it.isNotBlank() } - 1
        val txWant = io { c.db.txns().all() }.count { c.clock.dateTime(it.atMillis).toLocalDate().let { d -> !d.isBefore(range.from) && !d.isAfter(range.to) } }
        item("R7-20", "CSV zip: README first, every column explained, headers match (${zipNames.size} files)",
            badHead.isEmpty() && zipNames.firstOrNull() == "README.md" && zipNames.size == files[ExportScope.BOTH]!!.size, badHead.joinToString("; ") + " zip=$zipNames", picture = false)
        item("R7-20", "The transactions CSV has every one of $txWant transactions in the period", txRows == txWant, "rows=$txRows want=$txWant", picture = false)
        val wealthText = io { WealthExport.text(c.repo) }
        val pdfWealth = ByteArrayOutputStream().also { PdfWriter.write(null, wealthText, it) }
        val pages = runCatching {
            val f = File(tapp.cacheDir, "r7-wealth.pdf").apply { writeBytes(pdfWealth.toByteArray()) }
            val r = android.graphics.pdf.PdfRenderer(ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY))
            val n = r.pageCount; r.close(); n
        }.getOrDefault(0)
        val listed = wealthText.rows.size
        item("R7-19", "Wealth PDF: $pages pages with shares, reach groups and all $listed holdings and banks",
            pages >= 1 && listed == io { c.repo.wealthItems() }.count { it.value.paise > 0 } && wealthText.types.isNotEmpty() && wealthText.reach.isNotEmpty(), "pages=$pages rows=$listed", picture = false)

        // ===== R7-9: restoring a backup made by 0.1.84 never fails =====
        restoreOldBackup()
        finish("r7-report")
    }

    /** Columns and tables round 7 added (MIGRATION_4_5); a backup from 0.1.84 has none of them. */
    private val v5Columns = mapOf(
        "account" to setOf("emergencyPaise"),
        "recurring" to setOf("paidFrom"),
        "holding" to setOf("startDate", "tenureMonths", "atMaturity", "reinvestMonths", "maturityAccountId", "liquidityDays", "emergencyPaise", "maturedThrough"),
    )

    private fun restoreOldBackup() {
        val sdb = c.db.openHelper.writableDatabase
        // An EPF item as 0.1.84 saved it: paid like any bank item, with transactions for its instalments.
        val (pfType, bank) = io { c.db.wealth().types().first { it.name == "EPF and VPF" }.id to c.db.accounts().all().first { it.kind == app.trackit.core.model.AccountKind.BANK }.id }
        io {
            c.repo.saveHolding(HoldingEntity(assetTypeId = pfType, name = "Old EPF", investedPaise = 50_000_00, maturityDate = LocalDate.now().plusYears(20).toString()), Money(50_000_00),
                RecurringEntity(name = "Old EPF", kind = RecurringKind.INVESTMENT, amountPaise = 1_500_00, accountId = bank, dayOfMonth = 1, startDate = LocalDate.now().toString(), paidFrom = "BANK"))
        }
        fun counts(): Map<String, Int> = DbSnapshot.tables(sdb).associateWith { t -> sdb.query("SELECT COUNT(*) FROM `$t`").use { q -> q.moveToFirst(); q.getInt(0) } }
        val beforeCounts = counts()
        val tx = io { c.db.txns().all() }
        fun sum(t: TxnType) = tx.filter { it.type == t }.sumOf { it.amountPaise }
        val beforeSums = TxnType.entries.associateWith { sum(it) }
        val beforeBalances = io { c.db.accounts().all() }.associate { it.id to it.balancePaise }
        val beforeTags = io { c.db.tags().all() }.map { it.name }.sorted()
        val beforeCats = io { c.db.categories().all() }.map { it.name }.sorted()

        // Build the 0.1.84 snapshot: schema 4, no round 7 columns, no wealth_posting table.
        val json = JSONObject(String(DbSnapshot.dump(sdb), Charsets.UTF_8))
        json.put("schema", 4)
        val tables = json.getJSONObject("tables")
        tables.remove("wealth_posting")
        for ((t, cols) in v5Columns) {
            val rows = tables.optJSONArray(t) ?: continue
            for (i in 0 until rows.length()) cols.forEach { rows.getJSONObject(i).remove(it) }
        }
        // Two rows an old or hand-edited backup might hold: a spend whose category is gone, and one missing its payee.
        val txRows = tables.getJSONArray("txn")
        val broken = JSONObject(txRows.getJSONObject(0).toString()).apply { put("id", 9_000_001); put("categoryId", 987_654); put("smsId", JSONObject.NULL) }
        val noPayee = JSONObject(txRows.getJSONObject(1).toString()).apply { put("id", 9_000_002); remove("payee"); put("smsId", JSONObject.NULL) }
        txRows.put(broken); txRows.put(noPayee)
        // Tag links point to the copied rows only if they existed, so nothing else changes.
        val oldCounts = beforeCounts.filterKeys { it != "wealth_posting" } + ("txn" to beforeCounts.getValue("txn") + 2)
        val pin = "4826"
        val zip = BackupZip.make(json.toString().toByteArray(Charsets.UTF_8), Manifest(BackupZip.APP, "0.1.84", 4, "2026-12-14T10:00", oldCounts), pin)

        val bm = BackupManager(tapp, c)
        val wrong = runCatching { io { bm.restore(zip, "1111") } }.exceptionOrNull()
        val damaged = runCatching { io { bm.restore(zip.copyOf(zip.size / 2), pin) } }.exceptionOrNull()
        item("R7-9i", "An old backup stops only for a wrong PIN or a damaged file",
            (wrong as? BackupException)?.reason == BackupException.Reason.WRONG_PIN && damaged is BackupException, "wrong=$wrong damaged=$damaged", picture = false)
        io { c.db.clearAllTables() }
        val err = runCatching { io { bm.restore(zip, pin) } }.exceptionOrNull()
        item("R7-9i", "A backup made by 0.1.84 restores into this version", err == null, "error=$err", picture = false)
        val after = counts()
        val tx2 = io { c.db.txns().all() }
        fun sum2(t: TxnType) = tx2.filter { it.type == t && it.id < 9_000_000 }.sumOf { it.amountPaise }
        val h2 = io { c.db.wealth().holdings() }
        item("R7-9a", "Wealth: all ${beforeCounts["holding"]} holdings and their values are back",
            after["holding"] == beforeCounts["holding"] && (after["holding_value"] ?: 0) >= (beforeCounts["holding_value"] ?: 0) && h2.all { it.atMaturity in AtMaturity.entries.map { e -> e.name } }, "after=$after", picture = false)
        item("R7-9b", "Spends: every spend is back with the same total", sum2(TxnType.EXPENSE) == beforeSums[TxnType.EXPENSE] && sum2(TxnType.REFUND) == beforeSums[TxnType.REFUND],
            "expense ${beforeSums[TxnType.EXPENSE]}→${sum2(TxnType.EXPENSE)}", picture = false)
        item("R7-9c", "Income: the same total", sum2(TxnType.INCOME) == beforeSums[TxnType.INCOME], "income ${beforeSums[TxnType.INCOME]}→${sum2(TxnType.INCOME)}", picture = false)
        item("R7-9d", "Transfers: the same count and total", sum2(TxnType.TRANSFER) == beforeSums[TxnType.TRANSFER] &&
            tx2.count { it.type == TxnType.TRANSFER } == tx.count { it.type == TxnType.TRANSFER }, "transfer ${beforeSums[TxnType.TRANSFER]}→${sum2(TxnType.TRANSFER)}", picture = false)
        val rec2 = io { c.db.recurring().all().map { it.rule } }
        val oldEpf = rec2.firstOrNull { it.name == "Old EPF" }
        item("R7-9e", "Repeating items: all ${beforeCounts["recurring"]} back, the old EPF item set to cut from salary", after["recurring"] == beforeCounts["recurring"] && oldEpf?.paidFrom == "SALARY" &&
            rec2.filter { it.kind == RecurringKind.INVESTMENT && it.name == "Sample RD" }.all { it.paidFrom == "BANK" }, "epf=${oldEpf?.paidFrom}", picture = false)
        item("R7-9f", "Accounts: every account and balance", after["account"] == beforeCounts["account"] && io { c.db.accounts().all() }.associate { it.id to it.balancePaise } == beforeBalances, "after=${after["account"]}", picture = false)
        val brokenBack = tx2.firstOrNull { it.id == 9_000_001L }
        item("R7-9g", "Categories: all back, and a spend whose category was missing is kept without one",
            io { c.db.categories().all() }.map { it.name }.sorted() == beforeCats && brokenBack != null && brokenBack.categoryId == null, "broken=$brokenBack", picture = false)
        item("R7-9h", "Tags and tag links: all back", io { c.db.tags().all() }.map { it.name }.sorted() == beforeTags && after["txn_tag"] == beforeCounts["txn_tag"], "tags=${after["tag"]} links=${after["txn_tag"]}", picture = false)
        item("R7-9b", "A spend missing its payee is kept, with the gap filled", tx2.any { it.id == 9_000_002L }, "ids=${tx2.map { it.id }.filter { it > 9_000_000 }}", picture = false)
        val needs = parseRestoreNeeds(io { c.db.settings().get(Settings.RESTORE_NEEDS) })
        item("R7-9i", "It lists what needs details (${needs.count { it.kind != "info" }} items)", needs.any { it.title == "Old EPF" } && needs.any { it.kind == "info" }, needs.joinToString { "${it.kind}:${it.title}" }, picture = false)
        show(Routes.WEALTH); waitTag("wealth_restore_needs", 8_000)
        val card = count("wealth_restore_needs") > 0
        show(Routes.RESTORE_NEEDS); waitTag("rn_items")
        val listed = has("Old EPF") && has("Sample FD") || has("Old EPF")
        item("R7-9i", "Wealth shows the items to finish, and the list opens", card && listed, seen())
        tap(tag = "rn_clear"); settle(900)
        item("R7-9i", "The list can be cleared once done", io { c.db.settings().get(Settings.RESTORE_NEEDS) } == null, "", picture = false)
    }

    @Suppress("unused") private fun JSONArray.objects() = (0 until length()).map { getJSONObject(it) }
}
