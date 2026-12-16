package app.trackit.layout

import app.trackit.data.ledger
import app.trackit.data.ledgerNowMs
import android.app.NotificationManager
import android.content.Context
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.trackit.TrackitApp
import app.trackit.backup.BackupManager
import app.trackit.backup.DbSnapshot
import app.trackit.core.backup.BackupZip
import app.trackit.core.backup.Manifest
import app.trackit.core.format.Rupees
import app.trackit.core.model.AccountKind
import app.trackit.core.model.Money
import app.trackit.core.model.TxnSource
import app.trackit.core.model.TxnType
import app.trackit.core.recurring.DayRule
import app.trackit.core.wealth.Purpose
import app.trackit.core.wealth.Purposes
import app.trackit.core.wealth.Reach
import app.trackit.data.AccountEntity
import app.trackit.data.GoalEntity
import app.trackit.data.HoldingEntity
import app.trackit.data.RecurringEntity
import app.trackit.data.RecurringKind
import app.trackit.data.Settings
import app.trackit.data.addToGoal
import app.trackit.data.TxnDraft
import app.trackit.data.addGoal
import app.trackit.data.backfillHistory
import app.trackit.data.bankBalanceNow
import app.trackit.data.deleteGoal
import app.trackit.data.emergencyHistory
import app.trackit.data.emergencyPlan
import app.trackit.data.emergencySources
import app.trackit.data.goals
import app.trackit.data.netWorthParts
import app.trackit.data.postDueGoals
import app.trackit.data.purposeTarget
import app.trackit.data.purposesOf
import app.trackit.data.recordSnapshot
import app.trackit.data.setEmergency
import app.trackit.data.setPurposes
import app.trackit.data.takeGoalReminders
import app.trackit.data.wealthItems
import app.trackit.sms.Notifier
import app.trackit.ui.nav.TrackitNav
import app.trackit.ui.screen.OLDER_SMS
import app.trackit.ui.screen.Routes
import app.trackit.ui.theme.TrackitTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.math.BigDecimal
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs

/**
 * Round 10 on the phone (docs/CHANGELOG.md, round 10). Every id in docs/round10-ids.txt gets at least one PASS line
 * here; tools/r7_gate.py --round 10 --need device fails the build when one is missing or failed.
 * Only made-up data and made-up bank messages (samples) are used, spread over many months.
 */
@RunWith(AndroidJUnit4::class)
class Round10Test {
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
            report.appendLine(line); failures += line; Log.e("TrackitR10", line, e)
        }
    }
    private fun show(route: String) {
        rule.runOnUiThread { screen.value = { TrackitNav(c, route) }; generation.intValue++ }
        settle(2_200)
    }
    private fun shot(name: String) {
        ins.waitForIdleSync(); Thread.sleep(300)
        sh("mkdir -p /sdcard/Download/trackit-shots")
        sh("screencap -p /sdcard/Download/trackit-shots/r10-$name.png")
    }

    /** One checked behaviour. The id comes first so the gate can find it: "PASS R10-4a ...". */
    private fun item(id: String, what: String, ok: Boolean, detail: String = "", picture: Boolean = true) {
        current = "$id $what"
        val line = (if (ok) "PASS" else "FAIL") + " $id $what" + if (!ok && detail.isNotEmpty()) " · $detail" else ""
        report.appendLine(line)
        if (ok) Log.i("TrackitR10", line) else { Log.e("TrackitR10", line); failures += line }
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
    private fun descOf(tag: String): String = runCatching {
        rule.onAllNodes(hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNodes().firstOrNull()
            ?.config?.getOrNull(SemanticsProperties.ContentDescription)?.joinToString(" ").orEmpty()
    }.getOrDefault("")
    private fun tap(tag: String? = null, text: String? = null): Boolean = runCatching {
        val m = if (tag != null) hasTestTag(tag) else hasText(text!!)
        val nodes = rule.onAllNodes(m, useUnmergedTree = true)
        if (nodes.fetchSemanticsNodes().isEmpty()) return false
        nodes[0].apply { runCatching { performScrollTo() } }.performClick(); settle(900); true
    }.getOrDefault(false)
    private fun type(tag: String, value: String): Boolean = runCatching {
        rule.onAllNodes(hasSetTextAction() and (hasTestTag(tag) or hasAnyAncestor(hasTestTag(tag))), useUnmergedTree = true)[0].performTextInput(value); settle(500); true
    }.getOrElse { runCatching { rule.onAllNodes(hasTestTag(tag), useUnmergedTree = true)[0].performTextInput(value); settle(500); true }.getOrDefault(false) }
    private fun replace(tag: String, value: String): Boolean = runCatching {
        rule.onAllNodes(hasSetTextAction() and (hasTestTag(tag) or hasAnyAncestor(hasTestTag(tag))), useUnmergedTree = true)[0].performTextReplacement(value); settle(500); true
    }.getOrDefault(false)
    /** Taps a point of a tagged box, given as fractions of its width and height. */
    private fun tapAt(tag: String, fx: Float, fy: Float): Boolean = runCatching {
        val n = rule.onAllNodes(hasTestTag(tag), useUnmergedTree = true)
        if (n.fetchSemanticsNodes().isEmpty()) return false
        n[0].apply { runCatching { performScrollTo() } }.performTouchInput { click(Offset(width * fx, height * fy)) }
        settle(900); true
    }.getOrDefault(false)

    private fun rs(paise: Long) = Rupees.format(Money(paise))
    /** The first rupee amount in a text, signed, in paise: "+₹1,234.50" is 123450. */
    private fun amountIn(s: String?): Long? {
        val m = Regex("([+−-]?)₹([0-9,]+(?:\\.[0-9]+)?)").find(s ?: return null) ?: return null
        val v = BigDecimal(m.groupValues[2].replace(",", "")).movePointRight(2).toLong()
        return if (m.groupValues[1] == "−" || m.groupValues[1] == "-") -v else v
    }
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
        Log.i("TrackitR10", "$name done: ${failures.size} failed")
        assertTrue("Round 10 items failed:\n" + failures.joinToString("\n"), failures.isEmpty())
    }
    private fun <T> io(block: suspend () -> T): T = runBlocking(Dispatchers.IO) { block() }
    private fun settingsMap() = io { c.db.settings().all() }.associate { it.key to it.value }
    private fun netWorth(): Long = io { c.repo.netWorthParts() }.sumOf { it.signed.paise }
    private fun notified(nm: NotificationManager, vararg bits: String): Boolean {
        val end = System.currentTimeMillis() + 4_000
        while (System.currentTimeMillis() < end) {
            if (nm.activeNotifications.any { n -> val x = n.notification.extras; "${x.getCharSequence("android.title")} ${x.getCharSequence("android.text")}".let { s -> bits.all { s.contains(it, true) } } }) return true
            Thread.sleep(200)
        }
        return false
    }

    @Test fun round10Items() {
        val ids = SampleData.seed(c)
        val today = LocalDate.now()
        val now = System.currentTimeMillis()
        val types = io { c.db.wealth().types() }
        fun typeNamed(name: String) = types.first { it.name == name }
        val nm = tapp.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        sh("pm grant ${tapp.packageName} android.permission.POST_NOTIFICATIONS")
        start()

        // ===================== Emergency money (R10-1 to R10-5) =====================
        // Start clean: nothing counted, then a bank (ready now), a liquid fund and an FD (1 to 3 days), and EPF (locked).
        io { c.repo.emergencySources() }.forEach { io { c.repo.setEmergency(it.holding, it.id, false, null) } }
        val liquid = io { c.repo.saveHolding(HoldingEntity(assetTypeId = typeNamed("Mutual fund or SIP").id, name = "Sample liquid fund", investedPaise = 40_000_00, liquidityDays = 1), Money(40_000_00)) }
        val fd = io { c.repo.saveHolding(HoldingEntity(assetTypeId = typeNamed("Fixed deposit").id, name = "Sample FD", investedPaise = 60_000_00), Money(60_000_00)) }
        val epf = io { c.repo.saveHolding(HoldingEntity(assetTypeId = typeNamed("EPF and VPF").id, name = "Sample EPF", investedPaise = 30_000_00), Money(30_000_00)) }
        io { c.repo.setEmergency(false, ids.axis, true, null) }
        for (h in listOf(liquid, fd, epf)) io { c.repo.setEmergency(true, h, true, null) }
        io { c.repo.putSetting(Settings.ESSENTIAL_MONTHLY, (30_000_00L).toString()) }
        // Two purposes: job loss as 6 months of spending, medical as an amount.
        io { c.repo.setPurposes(listOf(Purpose("Job loss", months = 6), Purpose("Medical", amount = Money(50_000_00)))) }
        val plan = io { c.repo.emergencyPlan() }
        val axisNow = io { c.db.accounts().get(ids.axis)!!.let { c.repo.bankBalanceNow(it) } }!!.paise
        val have = axisNow + 40_000_00 + 60_000_00 + 30_000_00
        val target = 6 * 30_000_00L + 50_000_00
        show(Routes.EMERGENCY); waitTag("em_gap", 8_000)
        val gapText = textOf("em_gap").orEmpty()
        val wantGap = have - target
        item("R10-1a", "Emergency shows ${rs(have)} counted against ${rs(target)} needed, with the gap in rupees",
            plan.have.paise == have && plan.target.paise == target && gapText.contains(rs(abs(wantGap))) &&
                gapText.contains(if (wantGap >= 0) "more than you need" else "short of what you need") && (textOf("em_total") ?: "").contains(rs(have)),
            "plan=${plan.have}/${plan.target} gap=$gapText")
        val marker = descOf("em_needbar")
        item("R10-1b", "The bar marks the target, and a shortfall reads as short",
            count("em_needbar") == 1 && abs(plan.markerAt - target.toDouble() / maxOf(have, target)) < 0.001 && marker.isNotBlank(), "marker=${plan.markerAt} desc=$marker")
        // A larger purpose turns the surplus into a shortfall, and the words follow.
        io { c.repo.setPurposes(listOf(Purpose("Job loss", months = 6), Purpose("Medical", amount = Money(50_000_00)), Purpose("Big one", amount = Money(have)))) }
        show(Routes.EMERGENCY); waitTag("em_gap", 8_000)
        val short = textOf("em_gap").orEmpty()
        val plan2 = io { c.repo.emergencyPlan() }
        item("R10-1b", "With more needed than counted it says how much short, and the marker moves past the fill",
            !plan2.surplus && short.contains("short of what you need") && short.contains(rs(plan2.target.paise - have)) && plan2.markerAt > plan2.filled, "text=$short")
        io { c.repo.setPurposes(listOf(Purpose("Job loss", months = 6), Purpose("Medical", amount = Money(50_000_00)))) }

        // R10-2: three groups by how soon.
        show(Routes.EMERGENCY); waitTag("em_reach", 8_000)
        val g = plan.groups.toMap()
        item("R10-2a", "Ready now holds the bank, In 1 to 3 days the liquid fund and FD, Locked the EPF",
            g[Reach.READY_NOW]?.paise == axisNow && g[Reach.SOON]?.paise == 1_00_000_00L && g[Reach.LOCKED]?.paise == 30_000_00L &&
                listOf("Ready now", "In 1 to 3 days", "Locked").all { has(it) }, "groups=$g")
        tap(tag = "em_reach_SOON")
        item("R10-2a", "Opening In 1 to 3 days lists the liquid fund and the FD", waitHas("Sample liquid fund") && has("Sample FD"), seen())
        item("R10-2b", "The three groups add up to the counted total",
            plan.groups.sumOf { it.second.paise } == plan.have.paise && (textOf("em_reach_READY_NOW") ?: "").contains(rs(axisNow)), "groups=${plan.groups}")

        // R10-3: the target split by purpose.
        val ps = plan.purposes
        item("R10-3a", "Job loss ${rs(6 * 30_000_00L)} and Medical ${rs(50_000_00)} each have their amount, and the target is their sum",
            ps.size == 2 && ps[0].second.paise == 6 * 30_000_00L && ps[1].second.paise == 50_000_00L && plan.target.paise == target &&
                (textOf("em_purpose_0") ?: "").contains("Job loss") && (textOf("em_purpose_1") ?: "").contains(rs(50_000_00)) && has(rs(target)),
            "purposes=$ps")
        // R10-3b: a target from before round 10 becomes one purpose with the same amount.
        val old = mapOf(Settings.EMERGENCY_TARGET to (3_60_000_00L).toString(), Settings.EMERGENCY_MONTHS to "6")
        val oldPs = purposesOf(old)
        val oldMonths = purposesOf(mapOf(Settings.EMERGENCY_MONTHS to "4"))
        item("R10-3b", "An old ₹3,60,000 target becomes one purpose of ₹3,60,000, and an old 4 months becomes one purpose of 4 months",
            oldPs.size == 1 && Purposes.total(oldPs, Money(30_000_00)).paise == 3_60_000_00L &&
                oldMonths.size == 1 && Purposes.total(oldMonths, Money(30_000_00)).paise == 1_20_000_00L && purposeTarget(old, Money(30_000_00)) == null,
            "old=$oldPs months=$oldMonths", picture = false)

        // R10-4: add, rename, re-amount and delete a purpose on screen.
        show(Routes.EMERGENCY); waitTag("em_purposes", 8_000)
        tap(text = "Add a purpose")
        val dlg = waitTag("em_purpose_dialog")
        type("em_purpose_name", "Sample repairs")
        tap(text = "Amount in ₹")
        type("em_purpose_amount", "25000")
        tap(tag = "em_purpose_save"); settle(1_200)
        var now3 = purposesOf(settingsMap())
        val added = now3.size == 3 && now3[2].name == "Sample repairs" && now3[2].amount?.paise == 25_000_00L
        tap(tag = "em_purpose_2"); waitTag("em_purpose_dialog")
        replace("em_purpose_name", "Sample home repairs")
        tap(tag = "em_purpose_save"); settle(1_200)
        now3 = purposesOf(settingsMap())
        item("R10-4a", "A purpose is added on screen and renamed", dlg && added && now3.size == 3 && now3[2].name == "Sample home repairs" && waitHas("Sample home repairs"),
            "purposes=$now3")
        tap(tag = "em_purpose_2"); waitTag("em_purpose_dialog")
        replace("em_purpose_amount", "40000")
        tap(tag = "em_purpose_save"); settle(1_200)
        val p4 = io { c.repo.emergencyPlan() }
        item("R10-4b", "Its amount changes to ${rs(40_000_00)} and the total target follows",
            purposesOf(settingsMap()).getOrNull(2)?.amount?.paise == 40_000_00L && p4.target.paise == target + 40_000_00 && has(rs(target + 40_000_00)),
            "target=${p4.target}")
        tap(tag = "em_purpose_2"); waitTag("em_purpose_dialog")
        tap(tag = "em_purpose_delete"); settle(1_200)
        val p5 = io { c.repo.emergencyPlan() }
        item("R10-4c", "Deleting it takes it out and the total target follows",
            purposesOf(settingsMap()).size == 2 && p5.target.paise == target && !has("Sample home repairs"), "purposes=${purposesOf(settingsMap())}")

        // R10-5: a holding counts in the month bars only from when it existed.
        io { c.repo.emergencySources() }.forEach { io { c.repo.setEmergency(it.holding, it.id, false, null) } }
        val began = today.minusMonths(3).withDayOfMonth(10)
        val late = io { c.repo.saveHolding(HoldingEntity(assetTypeId = typeNamed("Mutual fund or SIP").id, name = "Sample late fund", investedPaise = 70_000_00, startDate = began.toString()), Money(70_000_00)) }
        io { c.repo.setEmergency(true, late, true, null) }
        val hist = io { c.repo.emergencyHistory(12) }
        val beforeStart = hist.filter { it.first.isBefore(began) }
        val afterStart = hist.filter { !it.first.isBefore(began) }
        item("R10-5", "Month bars show nothing before the fund began (${beforeStart.size} months) and its value from then (${afterStart.size})",
            beforeStart.isNotEmpty() && beforeStart.all { it.second.isZero } && afterStart.isNotEmpty() && afterStart.all { it.second.paise == 70_000_00L },
            "hist=${hist.map { "${it.first}:${it.second.paise}" }}", picture = false)
        show(Routes.EMERGENCY); waitTag("em_history", 8_000)
        item("R10-5", "The month-by-month card shows on the screen", count("em_history") > 0, seen())

        // ===================== Goals (R10-6 to R10-11) =====================
        val axis = io { c.db.accounts().get(ids.axis) }!!
        val axisBal = io { c.repo.bankBalanceNow(axis) }!!.paise
        val nw0 = netWorth()
        val g1 = io { c.repo.addGoal(GoalEntity(name = "Sample console", targetPaise = 50_000_00, sourceId = ids.axis, targetDate = today.plusMonths(8).toString()), Money(axisBal - 10_000_00)) }
        val nw1 = netWorth()
        item("R10-6a", "A goal in the Axis account sets aside ${rs(axisBal - 10_000_00)} and net worth stays ${rs(nw0)}",
            nw1 == nw0 && io { c.repo.goals() }.first { it.id == g1 }.saved.paise == axisBal - 10_000_00 && io { c.db.accounts().get(ids.axis) }!!.balancePaise == axis.balancePaise,
            "nw $nw0→$nw1", picture = false)
        val g2 = io { c.repo.addGoal(GoalEntity(name = "Sample trading money", targetPaise = 3_00_000_00, sourceId = ids.axis), Money(50_000_00)) }
        val gs = io { c.repo.goals() }
        val v2 = gs.first { it.id == g2 }
        item("R10-6b", "A second goal in the same account gets only the ${rs(10_000_00)} still free, never more than the account holds",
            v2.saved.paise == 10_000_00L && gs.filter { it.goal.sourceId == ids.axis }.sumOf { it.saved.paise } == axisBal && v2.room?.paise == 0L && netWorth() == nw0,
            "saved=${v2.saved} room=${v2.room}", picture = false)
        io { c.repo.addToGoal(g2, Money(5_000_00)) }
        item("R10-6b", "Adding more where nothing is free adds nothing", io { c.repo.goals() }.first { it.id == g2 }.saved.paise == 10_000_00L, picture = false)
        io { c.repo.deleteGoal(g2) }

        // R10-7: name, target, date, where it sits, and a repeating amount on the usual schedule.
        val started = today.minusMonths(3).withDayOfMonth(1)
        val g3 = io { c.repo.addGoal(GoalEntity(name = "Sample bike", targetPaise = 1_00_000_00, targetDate = today.plusMonths(10).toString(), repeatPaise = 5_000_00,
            unit = "MONTH", dayOfMonth = DayRule.FIRST_WORKING, startDate = started.toString(), remindDay = 5), Money(20_000_00)) }
        val g4 = io { c.repo.addGoal(GoalEntity(name = "Sample weekly pot", targetPaise = 30_000_00, repeatPaise = 500_00, unit = "WEEK", step = 1, startDate = today.minusWeeks(4).toString()), Money(0)) }
        val posted = io { c.repo.postDueGoals() }
        val again = io { c.repo.postDueGoals() }
        val all = io { c.repo.goals() }
        val v3 = all.first { it.id == g3 }; val v4 = all.first { it.id == g4 }
        item("R10-7a", "A goal keeps its name, target, date and place",
            all.first { it.id == g1 }.let { it.goal.name == "Sample console" && it.goal.targetPaise == 50_000_00L && it.goal.targetDate == today.plusMonths(8).toString() && it.place?.id == ids.axis && it.place?.name?.isNotBlank() == true },
            picture = false)
        val monthlySteps = v3.steps.count { it.kind == "REPEAT" && it.amountPaise > 0 }
        val weeklySteps = v4.steps.count { it.kind == "REPEAT" && it.amountPaise > 0 }
        item("R10-7b", "Monthly on the first working day ($monthlySteps) and weekly ($weeklySteps) amounts are set aside once each",
            again == 0 && monthlySteps in 3..4 && weeklySteps in 4..5 &&
                v3.steps.filter { it.kind == "REPEAT" }.all { s -> val d = LocalDate.parse(s.date); d == DayRule.dateIn(YearMonth.from(d), DayRule.FIRST_WORKING) },
            "monthly=$monthlySteps weekly=$weeklySteps posted=$posted again=$again", picture = false)

        // R10-8: progress on the goal's own screen.
        show(Routes.goal(g3)); waitTag("goal_top", 8_000)
        val savedNow = v3.saved.paise
        item("R10-8a", "The goal shows ${rs(savedNow)} saved of ${rs(1_00_000_00)}, ${v3.line.percent}%, and what is left",
            (textOf("goal_saved") ?: "").contains(rs(savedNow)) && (textOf("goal_target_line") ?: "").contains("${v3.line.percent}%") &&
                (textOf("goal_left") ?: "").contains(rs(1_00_000_00L - savedNow)) && v3.line.left.paise == 1_00_000_00L - savedNow, seen())
        item("R10-8b", "It shows when it should be reached at ${rs(5_000_00)} a month, and a progress chart",
            v3.line.finish != null && count("goal_finish") > 0 && (textOf("goal_finish") ?: "").isNotBlank() && count("goal_bars") > 0, "finish=${v3.line.finish} · ${seen()}")

        // R10-9a: reached is told once.
        val g5 = io { c.repo.addGoal(GoalEntity(name = "Sample gift", targetPaise = 8_000_00), Money(8_000_00)) }
        nm.cancelAll()
        io { Notifier.goals(tapp, c.repo) }
        val told = notified(nm, "Goal reached", "Sample gift")
        nm.cancelAll()
        io { Notifier.goals(tapp, c.repo) }
        Thread.sleep(800)
        val twice = nm.activeNotifications.any { "${it.notification.extras.getCharSequence("android.title")}".contains("Sample gift") }
        item("R10-9a", "Reaching a goal shows one notification, not again on the next check", told && !twice, "told=$told twice=$twice", picture = false)

        // R10-9b: reminders changed and turned off on the goal.
        show(Routes.goal(g3)); waitTag("goal_remind", 8_000)
        tap(tag = "goal_remind_day")
        val offers = waitHas("last working day")
        tap(text = "last working day"); settle(1_000)
        val dayNow = io { c.db.goals().get(g3) }?.remindDay
        tap(tag = "goal_remind"); settle(1_000)
        val off = io { c.db.goals().get(g3) }?.remind == false && (textOf("goal_remind_line") ?: "").contains("Off")
        val noneWhenOff = io { c.repo.takeGoalReminders() }.none { it.id == g3 }
        tap(tag = "goal_remind"); settle(1_000)
        item("R10-9b", "The reminder day changes to the last working day, and the reminder can be turned off and on",
            offers && dayNow == DayRule.LAST_WORKING && off && noneWhenOff && io { c.db.goals().get(g3) }?.remind == true, "day=$dayNow off=$off · ${seen()}")

        // R10-10: Goals on Wealth.
        show(Routes.WEALTH); waitTag("wealth_goals", 8_000)
        val sub = textOf("goal_sub_$g1").orEmpty()
        val v1 = io { c.repo.goals() }.first { it.id == g1 }
        item("R10-10", "Wealth has a Goals section with each goal, its share and what is left",
            count("wealth_goals") == 1 && count("goal_row_$g1") == 1 && count("goal_row_$g3") == 1 && sub.contains("${v1.line.percent}%") && sub.contains("to go"), "sub=$sub")
        show(Routes.GOALS); waitTag("goals_donut", 8_000)
        item("R10-10", "The Goals screen shows all goals together, with their shares",
            count("goals_donut") == 1 && descOf("goals_donut").contains("Sample console") && count("goal_row_$g5") == 1 && count("goal_row_$g3") == 1,
            "donut=${descOf("goals_donut")}")

        // R10-11a: edit everything on screen.
        show(Routes.goalEdit(g3)); waitTag("goal_name", 8_000)
        replace("goal_name", "Sample new bike")
        replace("goal_target", "120000")
        replace("goal_repeat", "6000")
        tap(text = "Every month"); settle(600)
        tap(tag = "goal_form_remind"); settle(500)
        tap(tag = "goal_save"); settle(1_500)
        val e3 = io { c.db.goals().get(g3) }
        item("R10-11a", "Name, target, repeating amount and reminder are all saved from the form",
            e3 != null && e3.name == "Sample new bike" && e3.targetPaise == 1_20_000_00L && e3.repeatPaise == 6_000_00L && !e3.remind, "goal=$e3")
        // Where it sits: the console goal moves from the Axis account to no one account.
        show(Routes.goalEdit(g1)); waitTag("goal_place", 8_000)
        tap(tag = "goal_place"); waitHas("Not tied to one account")
        tap(text = "Not tied to one account"); settle(800)
        tap(tag = "goal_save"); settle(1_500)
        val e1 = io { c.db.goals().get(g1) }
        item("R10-11a", "Where the money sits can be changed", e1 != null && e1.sourceId == null && e1.name == "Sample console", "goal=$e1")
        // R10-11b: delete leaves the money where it is.
        val balsBefore = io { c.db.accounts().all() }.associate { it.id to it.balancePaise }
        val nwBefore = netWorth()
        show(Routes.goal(g1)); waitTag("goal_delete", 8_000)
        tap(tag = "goal_delete"); waitHas("The money stays where it is")
        tap(text = "Delete"); settle(1_500)
        item("R10-11b", "Deleting a goal removes it and its steps; every balance and net worth stay the same",
            io { c.db.goals().get(g1) } == null && io { c.db.goals().stepsOf(g1) }.isEmpty() &&
                io { c.db.accounts().all() }.associate { it.id to it.balancePaise } == balsBefore && netWorth() == nwBefore, "nw $nwBefore→${netWorth()}")

        // ===================== Wealth screens (R10-12 to R10-15) =====================
        show(Routes.WEALTH); waitTag("net_worth_sources", 8_000)
        tap(tag = "net_worth_sources")
        item("R10-12", "The arrow above the net worth chart opens the Wealth detail screen", waitTag("wd_share", 8_000) && count("wd_donut") == 1, seen())

        // R10-13: the pie.
        val desc = descOf("wd_donut")
        val firstShare = Regex("([\\d.]+)%").find(desc)?.groupValues?.get(1)?.toDoubleOrNull() ?: 0.0
        val ang = Math.toRadians(firstShare * 3.6 / 2)
        val rFrac = 0.40f
        val fx = 0.5f + (rFrac * kotlin.math.sin(ang)).toFloat(); val fy = 0.5f - (rFrac * kotlin.math.cos(ang)).toFloat()
        tapAt("wd_donut", fx, fy)
        val picked = count("wd_picked_type") == 1 && (textOf("wd_base") ?: "").contains("Tap the slice again")
        tapAt("wd_donut", fx, fy)
        val cleared = count("wd_picked_type") == 0 && (textOf("wd_base") ?: "").contains("Shares are of all your wealth")
        item("R10-13a", "Tapping a slice picks it, and tapping it again clears the pick", firstShare > 0 && picked && cleared, "desc=$desc picked=$picked cleared=$cleared")
        tapAt("wd_donut", fx, fy)
        val picked2 = count("wd_picked_type") == 1
        tapAt("wd_donut", 0.5f, 0.5f)
        val clearedMiddle = count("wd_picked_type") == 0
        tapAt("wd_donut", fx, fy)
        tapAt("wd_donut", 0.97f, 0.03f)
        val clearedOutside = count("wd_picked_type") == 0
        item("R10-13b", "Tapping off the ring, in the middle or outside it, clears the pick", picked2 && clearedMiddle && clearedOutside,
            "picked=$picked2 middle=$clearedMiddle outside=$clearedOutside")

        // R10-14: one base on the list and the detail, and both say so.
        val items = io { c.repo.wealthItems() }
        val base = items.sumOf { it.value.paise }
        val fdShare = app.trackit.core.format.Share.text(items.filter { it.type == "Fixed deposit" }.sumOf { it.value.paise }, base).removeSuffix("%")
        val detail = textOf("wd_type_Fixed deposit").orEmpty()
        val baseSays = (textOf("wd_base") ?: "").contains("all your wealth")
        show(Routes.WEALTH); waitTag("investment_rows", 8_000)
        val list = texts().filter { "%" in it }
        item("R10-14", "Fixed deposits are $fdShare% of all wealth on both the list and the detail, and both say the base",
            detail.contains("$fdShare%") && list.any { it.contains("$fdShare%") } && has("% of all wealth") && baseSays, "detail=$detail list=$list")

        // R10-15: holdings entered today are their starting value. History from Aug 2025.
        io {
            c.repo.saveTxn(TxnDraft(type = TxnType.EXPENSE, amount = Money(450_00), at = LocalDate.of(2025, 8, 6).atTime(12, 0), payee = "Sample old shop",
                accountId = ids.salary, categoryId = ids.shop, tagIds = emptySet(), note = "", countsInCap = true, source = TxnSource.IMPORT))
            c.repo.recordSnapshot(); c.repo.backfillHistory()
        }
        fun lastBefore() = io { c.db.snapshots().all() }.lastOrNull { LocalDate.parse(it.date).isBefore(today) }?.paise ?: 0L
        val jump0 = netWorth() - lastBefore()
        show(Routes.WEALTH); waitTag("wealth_grew", 8_000)
        val grew0 = amountIn(textOf("wealth_grew")); val put0 = amountIn(textOf("wealth_putin"))
        val big = 5_00_000_00L
        io {
            c.repo.saveHolding(HoldingEntity(assetTypeId = typeNamed("Mutual fund or SIP").id, name = "Sample index fund entered today", investedPaise = big), Money(big))
            c.repo.recordSnapshot(); c.repo.backfillHistory()
        }
        val jump1 = netWorth() - lastBefore()
        show(Routes.WEALTH); waitTag("wealth_grew", 8_000)
        val grew1 = amountIn(textOf("wealth_grew")); val put1 = amountIn(textOf("wealth_putin"))
        item("R10-15a", "Entering ${rs(big)} today changes neither Grew nor Put in (${textOf("wealth_grew")}, ${textOf("wealth_putin")})",
            grew0 != null && grew1 != null && put0 != null && put1 != null && abs(grew1 - grew0) < 100_00 && abs(put1 - put0) < 100_00,
            "grew $grew0→$grew1 put $put0→$put1")
        val firstSnap = io { c.db.snapshots().all() }.firstOrNull()?.date
        // Round 11: the last step is whatever really changed since the last point (the ledger's lines), never the new holding.
        val todayMoved = io {
            val l = c.repo.ledger()
            val lastDay = c.db.snapshots().all().lastOrNull { LocalDate.parse(it.date).isBefore(today) }?.let { LocalDate.parse(it.date) } ?: today.minusDays(1)
            app.trackit.core.ledger.LedgerSums.of(l, c.clock.millis(lastDay.plusDays(1).atStartOfDay()) - 1, c.repo.ledgerNowMs()).lines
        }
        item("R10-15b", "History starts by Aug 2025 and the chart's last step does not jump by the new holding",
            firstSnap != null && !LocalDate.parse(firstSnap).isAfter(LocalDate.of(2025, 8, 31)) && abs(jump1 - jump0) < 100_00 && abs(jump1 - todayMoved) < 100,
            "first=$firstSnap jump $jump0→$jump1 today's lines $todayMoved")

        // ===================== Day picker (R10-16) =====================
        show(Routes.goalEdit(g3)); waitTag("goal_repeat", 8_000)
        tap(text = "Every month"); settle(600)
        tap(tag = "goal_day"); waitHas("On which day")
        val dayLabels = listOf("29th", "30th", "31st (or the last day of shorter months)")
        item("R10-16a", "The day picker offers the 29th, 30th and 31st, and the 31st is the last day in Feb and Apr",
            dayLabels.all { has(it) } && DayRule.dateIn(YearMonth.of(2027, 2), 31) == LocalDate.of(2027, 2, 28) && DayRule.dateIn(YearMonth.of(2027, 4), 31) == LocalDate.of(2027, 4, 30), seen())
        item("R10-16b", "It offers the first and the last day of the month",
            has("first day (1st)") && has("last day") && DayRule.dateIn(YearMonth.of(2028, 2), DayRule.LAST_DAY) == LocalDate.of(2028, 2, 29) && DayRule.dateIn(YearMonth.of(2027, 5), 1) == LocalDate.of(2027, 5, 1), seen())
        // May 2027 ends on a Monday? No: 31 May 2027 is a Monday; Jan 2027 ends on a Sunday, so its last working day is Fri 29 Jan.
        item("R10-16c", "It offers the first and last working day, skipping weekends",
            has("first working day") && has("last working day") && DayRule.dateIn(YearMonth.of(2027, 1), DayRule.LAST_WORKING) == LocalDate.of(2027, 1, 29) &&
                DayRule.dateIn(YearMonth.of(2027, 5), DayRule.FIRST_WORKING) == LocalDate.of(2027, 5, 3), seen())
        tap(text = "last working day"); settle(800)
        tap(tag = "goal_save"); settle(1_200)
        item("R10-16c", "Picking the last working day saves it", io { c.db.goals().get(g3) }?.dayOfMonth == DayRule.LAST_WORKING, picture = false)

        // SMS: the senders used by the samples below.
        io {
            c.repo.putSetting(Settings.SMS_ENABLED, "1")
            val on = (c.db.settings().get(Settings.SMS_SENDERS) ?: "").split(',').filter { it.isNotBlank() }.toSet() +
                listOf("VM-HDFCBK-S", "VM-SBIINB-S", "JD-HDFCBK-T").map { c.sms.senderKey(it) }
            c.repo.putSetting(Settings.SMS_SENDERS, on.joinToString(","))
        }
        // R10-16d: a salary on the 30th, set to come on the last working day.
        var ym = YearMonth.from(today).minusMonths(1)
        while (DayRule.dateIn(ym, DayRule.LAST_WORKING).dayOfMonth != 30) ym = ym.minusMonths(1)
        val payDay = ym.atDay(30)
        val salaryRule = io { c.repo.saveRecurring(RecurringEntity(name = "Sample salary", kind = RecurringKind.INCOME, amountPaise = 55_000_00, accountId = ids.salary,
            dayOfMonth = DayRule.LAST_WORKING, startDate = ym.minusMonths(2).atDay(1).toString(), autoPost = false, matchText = "employer"), emptyList()) }
        val salaryMsg = "Credit Alert!\nRs.55000.00 credited to HDFC Bank A/c XX2207 on ${payDay.format(DateTimeFormatter.ofPattern("dd-MM-yy"))} from VPA employer@hdfcbank (UPI 434512345680)"
        val salSms = io { c.sms.ingest("JD-HDFCBK-T", salaryMsg, c.clock.millis(payDay.atTime(10, 0))) }
        val salRec = salSms?.let { io { c.db.sms().get(it) } }
        val salTxn = io { c.db.txns().all() }.firstOrNull { it.amountPaise == 55_000_00L && it.recurringId == salaryRule }
        item("R10-16d", "A salary message on $payDay links to the salary set to the last working day",
            salRec != null && (salRec.suggestedRecurringId == salaryRule || salTxn != null), "rec=${salRec?.status}/${salRec?.suggestedRecurringId} txn=${salTxn?.id}", picture = false)

        // ===================== Own-account transfers (R10-17), sample messages =====================
        val dmy = DateTimeFormatter.ofPattern("dd-MM-yy")
        val sbiDay = DateTimeFormatter.ofPattern("ddMMMyy", Locale.ENGLISH)
        val from = io { c.repo.saveAccount(AccountEntity(name = "Sample HDFC 2468", bank = "HDFC", kind = AccountKind.BANK, last4 = "2468", balancePaise = 50_000_00, balanceAt = now - 3 * 3_600_000L, balanceSource = "SMS")) }
        val to = io { c.repo.saveAccount(AccountEntity(name = "Sample SBI 1357", bank = "SBI", kind = AccountKind.BANK, last4 = "1357", balancePaise = 20_000_00, balanceAt = now - 3 * 3_600_000L, balanceSource = "SMS")) }
        fun sent(rs: String, day: LocalDate, ref: String) = "Money Sent Rs.$rs From HDFC Bank A/C *2468 To A/C XX1357 On ${day.format(dmy)} Ref $ref Not You? Call 18002586161"
        fun got(rs: String, day: LocalDate, ref: String) = "Dear Customer, your A/c X1357 has been credited by Rs.$rs on ${day.format(sbiDay)} transfer from SAMPLE OWNER Ref No $ref -SBI"
        fun bal(id: Long) = io { c.db.accounts().get(id)!!.let { c.repo.bankBalanceNow(it) } }?.paise
        fun movesOf(amount: Long) = io { c.db.txns().all() }.filter { it.amountPaise == amount && (it.accountId in setOf(from, to) || it.toAccountId in setOf(from, to)) }
        val sA = io { c.sms.ingest("VM-HDFCBK-S", sent("10000.00", today, "634512345678"), now - 60 * 60_000L) }
        val rA = io { c.sms.ingest("VM-SBIINB-S", got("10,000.00", today, "634512345678"), now - 58 * 60_000L) }
        val mA = movesOf(10_000_00)
        val recsA = listOfNotNull(sA, rA).mapNotNull { io { c.db.sms().get(it) } }
        item("R10-17a", "HDFC's sent and SBI's credited messages are one transfer of ${rs(10_000_00)}, not a spend or income",
            mA.size == 1 && mA[0].type == TxnType.TRANSFER && mA[0].accountId == from && mA[0].toAccountId == to && !mA[0].countsInCap &&
                recsA.size == 2 && recsA.all { it.txnId == mA[0].id }, "moves=${mA.map { "${it.type}/${it.accountId}->${it.toAccountId}" }} recs=${recsA.map { "${it.status}/${it.txnId}" }}", picture = false)
        item("R10-17a", "Both balances moved: HDFC ${rs(40_000_00)}, SBI ${rs(30_000_00)}", bal(from) == 40_000_00L && bal(to) == 30_000_00L,
            "hdfc=${bal(from)} sbi=${bal(to)}", picture = false)
        // Late: the credit arrives 26 hours after the debit.
        val lateDay = today.minusDays(2)
        val lateAt = c.clock.millis(lateDay.atTime(9, 0))
        io { c.sms.ingest("VM-HDFCBK-S", sent("7000.00", lateDay, "634512345690"), lateAt) }
        io { c.sms.ingest("VM-SBIINB-S", got("7,000.00", lateDay.plusDays(1), "634512345690"), lateAt + 26 * 3_600_000L) }
        val mB = movesOf(7_000_00)
        item("R10-17b", "The SBI message arriving 26 hours later joins the same transfer",
            mB.size == 1 && mB[0].type == TxnType.TRANSFER && mB[0].toAccountId == to && io { c.db.sms().forTxn(mB[0].id) }.size == 2,
            "moves=${mB.map { "${it.type}/${it.accountId}->${it.toAccountId}" }}", picture = false)
        // Missing: only the HDFC message.
        val hdfcBefore = bal(from)!!; val sbiBefore = bal(to)!!
        io { c.sms.ingest("VM-HDFCBK-S", sent("3000.00", today, "634512345691"), now - 30 * 60_000L) }
        val mC = movesOf(3_000_00)
        item("R10-17c", "With the SBI message missing it is still a transfer to SBI 1357 that moves both balances and waits for the other side",
            mC.size == 1 && mC[0].type == TxnType.TRANSFER && mC[0].toAccountId == to && bal(from) == hdfcBefore - 3_000_00 && bal(to) == sbiBefore + 3_000_00 &&
                io { c.db.txns().all() }.none { it.amountPaise == 3_000_00L && (it.type == TxnType.EXPENSE || it.type == TxnType.INCOME) },
            "moves=${mC.map { "${it.type}/${it.toAccountId}" }} hdfc=${bal(from)} sbi=${bal(to)}", picture = false)
        val sC2 = io { c.sms.ingest("VM-SBIINB-S", got("3,000.00", today, "634512345691"), now - 20 * 60_000L) }
        item("R10-17c", "When it does come it joins, and nothing is counted twice",
            movesOf(3_000_00).size == 1 && sC2?.let { io { c.db.sms().get(it) } }?.txnId == mC[0].id && bal(to) == sbiBefore + 3_000_00, "sbi=${bal(to)}", picture = false)

        // ===================== The original message (R10-18) =====================
        show(Routes.edit(mA[0].id)); waitTag("txn_sms_link", 8_000)
        tap(tag = "txn_sms_link"); waitTag("sms_words", 6_000)
        val bodies = rule.onAllNodes(hasTestTag("sms_words_body"), useUnmergedTree = true).fetchSemanticsNodes().size
        item("R10-18a", "The transfer opens both bank messages, with sender and time",
            bodies == 2 && has("Money Sent Rs.10000.00") && has("has been credited by Rs.10,000.00") && count("sms_words_from") == 2, seen())
        tap(tag = "sms_words_close")
        val spendMsg = "Spent Rs.1,297.00 On HDFC Bank Card 4417 At SAMPLE STORE On ${today}:18:41:00"
        val spendRec = io { c.sms.ingest("VM-HDFCBK-S", spendMsg, now - 10 * 60_000L) }
        val spendTxn = spendRec?.let { io { c.db.sms().get(it) }?.txnId ?: io { c.sms.confirmSuggested(it) } }
        if (spendTxn != null) { show(Routes.edit(spendTxn)); waitTag("txn_sms_link", 8_000); tap(tag = "txn_sms_link"); waitTag("sms_words", 6_000) }
        val spendShown = spendTxn != null && has("SAMPLE STORE On") && count("sms_words_from") == 1
        tap(tag = "sms_words_close")
        val incomeTxn = salRec?.txnId ?: salSms?.let { io { c.sms.confirmSuggested(it) } }
        if (incomeTxn != null) { show(Routes.edit(incomeTxn)); waitTag("txn_sms_link", 8_000); tap(tag = "txn_sms_link"); waitTag("sms_words", 6_000) }
        val incomeShown = incomeTxn != null && has("credited to HDFC Bank A/c XX2207")
        tap(tag = "sms_words_close")
        item("R10-18a", "A spend and the salary each open their own message", spendShown && incomeShown, "spend=$spendTxn income=$incomeTxn")
        val oldTxn = io { c.repo.saveTxn(TxnDraft(type = TxnType.EXPENSE, amount = Money(333_00), at = today.minusDays(20).atTime(13, 0), payee = "Sample old message",
            accountId = ids.card, categoryId = ids.shop, tagIds = emptySet(), note = "", countsInCap = true, source = TxnSource.SMS)) }
        show(Routes.edit(oldTxn)); waitTag("txn_sms_link", 8_000)
        tap(tag = "txn_sms_link"); waitTag("sms_words", 6_000)
        item("R10-18b", "An entry from an older version says the message text was not saved",
            count("sms_words_missing") == 1 && has(OLDER_SMS) && count("sms_words_body") == 0, seen())
        tap(tag = "sms_words_close")

        // ===================== Backup and restore (R10-11c), last because it replaces everything =====================
        restore()
        finish("r10-report")
    }

    private fun restore() {
        val sdb = c.db.openHelper.writableDatabase
        fun counts(): Map<String, Int> = DbSnapshot.tables(sdb).associateWith { t -> sdb.query("SELECT COUNT(*) FROM `$t`").use { q -> q.moveToFirst(); q.getInt(0) } }
        val goalsBefore = io { c.db.goals().all() }.map { it.name }.sorted()
        val stepsBefore = io { c.db.goals().steps() }.sumOf { it.amountPaise }
        val purposesBefore = purposesOf(settingsMap())
        val before = counts()
        val bm = BackupManager(tapp, c)
        val pin = "4826"
        val json = String(DbSnapshot.dump(sdb), Charsets.UTF_8)
        val schema = JSONObject(json).optInt("schema", 6)
        val zip = BackupZip.make(json.toByteArray(Charsets.UTF_8), Manifest(BackupZip.APP, "0.1.94", schema, "2026-12-15T21:00", before), pin)
        io { c.db.clearAllTables() }
        val err = runCatching { io { bm.restore(zip, pin) } }.exceptionOrNull()
        item("R10-11c", "Goals, their progress and the emergency purposes come back from a backup",
            err == null && io { c.db.goals().all() }.map { it.name }.sorted() == goalsBefore && io { c.db.goals().steps() }.sumOf { it.amountPaise } == stepsBefore &&
                purposesOf(settingsMap()) == purposesBefore && goalsBefore.isNotEmpty(), "err=$err goals=${io { c.db.goals().all() }.map { it.name }}", picture = false)

        // A backup from 0.1.93: schema 5, no goal tables.
        val old = JSONObject(json)
        old.put("schema", 5)
        // 0.1.93 had none of the goal tables, including the ones added in round 13.
        val goalTables = setOf("goal", "goal_step", "goal_source", "goal_line", "goal_spend")
        old.getJSONObject("tables").apply { goalTables.forEach { remove(it) } }
        val oldCounts = before.filterKeys { it !in goalTables }
        val oldZip = BackupZip.make(old.toString().toByteArray(Charsets.UTF_8), Manifest(BackupZip.APP, "0.1.93", 5, "2026-12-15T10:00", oldCounts), pin)
        io { c.db.clearAllTables() }
        val err2 = runCatching { io { bm.restore(oldZip, pin) } }.exceptionOrNull()
        val after = counts()
        item("R10-11c", "A 0.1.93 backup without goals restores everything else, with no goals",
            err2 == null && io { c.db.goals().all() }.isEmpty() && oldCounts.all { (t, n) -> t == "setting" || after[t] == n }, "err=$err2 after=$after", picture = false)
    }
}
