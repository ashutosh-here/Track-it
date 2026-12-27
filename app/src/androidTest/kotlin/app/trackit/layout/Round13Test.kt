package app.trackit.layout

import android.app.NotificationManager
import android.content.Context
import android.content.Intent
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
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.trackit.TrackitApp
import app.trackit.backup.BackupManager
import app.trackit.backup.DbSnapshot
import app.trackit.core.backup.BackupZip
import app.trackit.core.backup.Manifest
import app.trackit.core.format.Rupees
import app.trackit.core.ledger.LedgerBuild
import app.trackit.core.model.Money
import app.trackit.core.model.TxnSource
import app.trackit.core.model.TxnType
import app.trackit.data.GoalEntity
import app.trackit.data.GoalLineEntity
import app.trackit.data.HoldingEntity
import app.trackit.data.Settings
import app.trackit.data.SourcePlan
import app.trackit.data.TxnDraft
import app.trackit.data.addGoal
import app.trackit.data.addSkip
import app.trackit.data.addToGoalAt
import app.trackit.data.bankBalanceNow
import app.trackit.data.deleteGoal
import app.trackit.data.emergencyMoney
import app.trackit.data.emergencySources
import app.trackit.data.emergencySourcesNow
import app.trackit.data.goalOfSpend
import app.trackit.data.goals
import app.trackit.data.goalsNow
import app.trackit.data.ledger
import app.trackit.data.ledgerNowMs
import app.trackit.data.lineSkipKey
import app.trackit.data.linkSpend
import app.trackit.data.lowerGoalAt
import app.trackit.data.markGoalUsed
import app.trackit.data.netWorthParts
import app.trackit.data.overPlaces
import app.trackit.data.overPlacesNow
import app.trackit.data.placeBookNow
import app.trackit.data.placeKey
import app.trackit.data.planPaise
import app.trackit.data.postDueGoals
import app.trackit.data.saveGoalFull
import app.trackit.data.setEmergency
import app.trackit.data.setExpectedReturn
import app.trackit.data.setSalary
import app.trackit.data.spendsForGoal
import app.trackit.data.unlinkSpend
import app.trackit.sms.NotificationActionReceiver
import app.trackit.sms.Notifier
import app.trackit.ui.nav.TrackitNav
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
import java.time.LocalDateTime
import java.time.ZoneId
import kotlin.random.Random

/**
 * Round 13 on the phone (docs/CHANGELOG.md, round 13). Every id in docs/round13-ids.txt gets at least one PASS line
 * here; tools/r7_gate.py --round 13 --need device fails the build when one is missing or failed.
 * Only made-up data and made-up bank messages (samples) are used.
 */
@RunWith(AndroidJUnit4::class)
class Round13Test {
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
            report.appendLine(line); failures += line; Log.e("TrackitR13", line, e)
        }
    }
    private fun show(route: String) {
        rule.runOnUiThread { screen.value = { TrackitNav(c, route) }; generation.intValue++ }
        settle(2_200)
    }
    private fun shot(name: String) {
        ins.waitForIdleSync(); Thread.sleep(300)
        sh("mkdir -p /sdcard/Download/trackit-shots")
        sh("screencap -p /sdcard/Download/trackit-shots/r13-$name.png")
    }

    /** One checked behaviour. The id comes first so the gate can find it: "PASS R11-4a ...". */
    private fun item(id: String, what: String, ok: Boolean, detail: String = "", picture: Boolean = true) {
        current = "$id $what"
        val line = (if (ok) "PASS" else "FAIL") + " $id $what" + if (!ok && detail.isNotEmpty()) " · $detail" else ""
        report.appendLine(line)
        if (ok) Log.i("TrackitR13", line) else { Log.e("TrackitR13", line); failures += line }
        if (picture) shot(id.lowercase() + "-" + what.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-').take(40))
    }

    private fun walkTexts(n: SemanticsNode, out: MutableList<String>) {
        n.config.getOrNull(SemanticsProperties.Text)?.forEach { out += it.text }
        n.config.getOrNull(SemanticsProperties.EditableText)?.let { out += it.text }
        n.config.getOrNull(SemanticsProperties.ContentDescription)?.forEach { out += it }
        n.children.forEach { walkTexts(it, out) }
    }
    private fun texts(): List<String> {
        val out = mutableListOf<String>()
        rule.onAllNodes(isRoot(), useUnmergedTree = true).fetchSemanticsNodes().forEach { walkTexts(it, out) }
        return out
    }
    /** The texts of the top window only, such as an open picker. */
    private fun topTexts(): List<String> {
        val out = mutableListOf<String>()
        rule.onAllNodes(isRoot(), useUnmergedTree = true).fetchSemanticsNodes().lastOrNull()?.let { walkTexts(it, out) }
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
    private fun editText(tag: String): String? = runCatching {
        rule.onAllNodes(hasSetTextAction() and (hasTestTag(tag) or hasAnyAncestor(hasTestTag(tag))), useUnmergedTree = true)
            .fetchSemanticsNodes().firstOrNull()?.config?.getOrNull(SemanticsProperties.EditableText)?.text
    }.getOrNull()
    private fun tap(tag: String? = null, text: String? = null): Boolean = runCatching {
        val m = if (tag != null) hasTestTag(tag) else hasText(text!!)
        val nodes = rule.onAllNodes(m, useUnmergedTree = true)
        if (nodes.fetchSemanticsNodes().isEmpty()) return false
        nodes[0].apply { runCatching { performScrollTo() } }.performClick(); settle(900); true
    }.getOrDefault(false)
    /** Taps the last node with this text, so a picker's option wins over a row behind it. */
    private fun tapLast(text: String): Boolean = runCatching {
        val nodes = rule.onAllNodes(hasText(text), useUnmergedTree = true)
        val n = nodes.fetchSemanticsNodes().size
        if (n == 0) return false
        nodes[n - 1].apply { runCatching { performScrollTo() } }.performClick(); settle(900); true
    }.getOrDefault(false)
    private fun type(tag: String, value: String): Boolean = runCatching {
        rule.onAllNodes(hasSetTextAction() and (hasTestTag(tag) or hasAnyAncestor(hasTestTag(tag))), useUnmergedTree = true)[0].performTextInput(value); settle(500); true
    }.getOrDefault(false)
    private fun replace(tag: String, value: String): Boolean = runCatching {
        rule.onAllNodes(hasSetTextAction() and (hasTestTag(tag) or hasAnyAncestor(hasTestTag(tag))), useUnmergedTree = true)[0].performTextReplacement(value); settle(500); true
    }.getOrDefault(false)
    private fun rs(paise: Long) = Rupees.format(Money(paise))
    /** The first rupee amount in a text, signed, in paise: "+₹1,234.50" is 123450. */
    private fun amountIn(s: String?): Long? {
        val m = Regex("([+−-]?)₹([0-9,]+(?:\\.[0-9]+)?)").find(s ?: return null) ?: return null
        val v = BigDecimal(m.groupValues[2].replace(",", "")).movePointRight(2).toLong()
        return if (m.groupValues[1] == "−" || m.groupValues[1] == "-") -v else v
    }
    /** A plain number typed in a field, in paise: "48250" or "1,50,000.5". */
    private fun plainPaise(s: String?): Long? {
        val m = Regex("[0-9][0-9,]*(?:\\.[0-9]+)?").find(s ?: return null) ?: return null
        return BigDecimal(m.value.replace(",", "")).movePointRight(2).toLong()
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
        Log.i("TrackitR13", "$name done: ${failures.size} failed")
        assertTrue("Round 13 items failed:\n" + failures.joinToString("\n"), failures.isEmpty())
    }
    private fun <T> io(block: suspend () -> T): T = runBlocking(Dispatchers.IO) { block() }
    private fun settingsMap() = io { c.db.settings().all() }.associate { it.key to it.value }
    private fun netWorth(): Long = io { c.repo.netWorthParts() }.sumOf { it.signed.paise }
    private fun bal(id: Long): Long? = io { c.db.accounts().get(id)?.let { c.repo.bankBalanceNow(it) } }?.paise
    private fun ms(t: LocalDateTime) = t.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
    private fun spend(amount: Long, account: Long?, at: LocalDateTime, payee: String = "Sample shop", cat: Long? = null) = io {
        c.repo.saveTxn(TxnDraft(type = TxnType.EXPENSE, amount = Money(amount), at = at, payee = payee, accountId = account, categoryId = cat,
            tagIds = emptySet(), note = "", countsInCap = true, source = TxnSource.MANUAL))
    }
    private fun move(amount: Long, from: Long, to: Long, at: LocalDateTime, payee: String = "Sample move") = io {
        c.repo.saveTxn(TxnDraft(type = TxnType.TRANSFER, amount = Money(amount), at = at, payee = payee, accountId = from, toAccountId = to, categoryId = null,
            tagIds = emptySet(), note = "", countsInCap = false, source = TxnSource.MANUAL))
    }
    private fun income(amount: Long, account: Long, at: LocalDateTime) = io {
        c.repo.saveTxn(TxnDraft(type = TxnType.INCOME, amount = Money(amount), at = at, payee = "Sample income", accountId = account, categoryId = null,
            tagIds = emptySet(), note = "", countsInCap = false, source = TxnSource.MANUAL))
    }
    private fun notified(nm: NotificationManager, vararg bits: String): Boolean {
        val end = System.currentTimeMillis() + 4_000
        while (System.currentTimeMillis() < end) {
            if (nm.activeNotifications.any { n -> val x = n.notification.extras; "${x.getCharSequence("android.title")} ${x.getCharSequence("android.text")}".let { s -> bits.all { s.contains(it, true) } } }) return true
            Thread.sleep(200)
        }
        return false
    }

    /** Taps the last node whose text contains [text], so a picker's option wins over a row behind it. */
    private fun tapSub(text: String): Boolean = runCatching {
        val nodes = rule.onAllNodes(hasText(text, substring = true), useUnmergedTree = true)
        val n = nodes.fetchSemanticsNodes().size
        if (n == 0) return false
        nodes[n - 1].apply { runCatching { performScrollTo() } }.performClick(); settle(900); true
    }.getOrDefault(false)
    /** Taps the node with [text] inside the node tagged [tag], such as one side of a ₹ / % switch. */
    private fun tapIn(tag: String, text: String): Boolean = runCatching {
        val nodes = rule.onAllNodes(hasText(text) and hasAnyAncestor(hasTestTag(tag)), useUnmergedTree = true)
        if (nodes.fetchSemanticsNodes().isEmpty()) return false
        nodes[0].performClick(); settle(700); true
    }.getOrDefault(false)
    private fun backdate(holding: Long, days: Long) {
        val day = LocalDate.now().minusDays(days)
        val at = c.clock.millis(day.atTime(9, 0))
        io {
            val w = c.db.openHelper.writableDatabase
            w.execSQL("UPDATE holding_value SET date = ? WHERE holdingId = ?", arrayOf<Any>(day.toString(), holding))
            w.execSQL("UPDATE holding SET createdAt = ? WHERE id = ?", arrayOf<Any>(at, holding))
        }
        c.db.invalidationTracker.refreshVersionsAsync()
    }
    private fun goal(name: String) = io { c.repo.goals() }.firstOrNull { it.goal.name == name }
    private fun goalById(id: Long) = io { c.repo.goals() }.firstOrNull { it.id == id }
    private fun partAt(id: Long, holding: Boolean, place: Long): Long =
        goalById(id)?.parts?.firstOrNull { it.key == placeKey(holding, place) }?.part?.paise ?: 0L
    private fun valueOf(holding: Long): Long = io { c.repo.ledger() }.value(LedgerBuild.holdingKey(holding), io { c.repo.ledgerNowMs() })
    private fun source(holding: Boolean, id: Long) = io { c.repo.emergencySources() }.firstOrNull { it.holding == holding && it.id == id }
    private fun txn(id: Long) = io { c.db.txns().get(id) }
    /** What this month's spends count in the monthly plan, as the plan reads them. */
    private fun planSpent(): Long {
        val f = io { c.repo.freeToSpendNow() }
        if (f != null) return f.flexibleSpent.paise
        val now = LocalDate.now()
        return io { c.db.txns().all() }.filter {
            it.type == TxnType.EXPENSE && it.countsInCap && it.recurringId == null &&
                java.time.Instant.ofEpochMilli(it.atMillis).atZone(ZoneId.systemDefault()).toLocalDate().let { d -> d.year == now.year && d.month == now.month }
        }.sumOf { it.planPaise }
    }


    @Test fun round13Items() {
        val ids = SampleData.seed(c)
        val today = LocalDate.now()
        val now = System.currentTimeMillis()
        val nm = tapp.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        sh("pm grant ${tapp.packageName} android.permission.POST_NOTIFICATIONS")
        io {
            c.repo.putSetting(Settings.SMS_ENABLED, "1")
            val on = (c.db.settings().get(Settings.SMS_SENDERS) ?: "").split(',').filter { it.isNotBlank() }.toSet() +
                listOf("VM-HDFCBK-S", "VM-SBIINB-S").map { c.sms.senderKey(it) }
            c.repo.putSetting(Settings.SMS_SENDERS, on.joinToString(","))
        }
        val types = io { c.db.wealth().types() }
        val mf = types.first { it.name == "Mutual fund or SIP" }
        val ppfType = types.first { it.name == "PPF" }
        val liquid = io { c.repo.saveHolding(HoldingEntity(assetTypeId = mf.id, name = "Sample liquid fund", investedPaise = 1_50_000_00), Money(1_50_000_00)) }
        val ppf = io { c.repo.saveHolding(HoldingEntity(assetTypeId = ppfType.id, name = "Sample PPF", investedPaise = 2_00_000_00), Money(2_00_000_00)) }
        // Entered 40 days ago, as his real holdings were, so later changes are ledger steps and not the entered value.
        backdate(liquid, 40); backdate(ppf, 40)
        io { c.repo.setSalary(ids.salary, null, null) }
        val capOk = io { c.repo.setEmergency(true, liquid, true, Money(50_000_00)) }
        val emBefore = io { c.repo.emergencySources() }.filter { it.on }.associate { placeKey(it.holding, it.id) to it.counted.paise }
        start()

        // ===================== One goal in three places, made on the screen (R13-1a, 1b, 1c, 1g, 2b) =====================
        show(Routes.goalEdit()); waitTag("goal_name", 8_000)
        type("goal_name", "Sample console")
        type("goal_target", "150000")
        tap(tag = "goal_place"); tapSub("Sample liquid fund")
        waitTag("goal_src_amt_0", 4_000); type("goal_src_amt_0", "100000")
        tap(tag = "goal_src_add"); tapSub("Sample PPF")
        waitTag("goal_src_mode_1", 4_000); tapIn("goal_src_mode_1", "%"); type("goal_src_amt_1", "10")
        tap(tag = "goal_src_add"); tapSub("Salary account")
        waitTag("goal_src_amt_2", 4_000); type("goal_src_amt_2", "10000")
        val noteLiquid = textOf("goal_src_note_0").orEmpty()
        shot("r13-goal-form-three-places")
        tap(tag = "goal_save")
        var gv = goal("Sample console")
        val end = System.currentTimeMillis() + 6_000
        while (gv == null && System.currentTimeMillis() < end) { Thread.sleep(300); gv = goal("Sample console") }
        val gid = gv?.id ?: -1L
        item("R13-1a", "A goal made on the screen sits in three places at once: a fund, the PPF and a bank",
            gv != null && gv.parts.size == 3 && gv.saved.paise == 1_30_000_00L,
            "goal=${gv?.parts?.map { "${it.place.name}=${it.part.paise}" }} saved=${gv?.saved} note=$noteLiquid", picture = false)
        item("R13-1b", "Its part in the fund is a rupee amount: ${rs(1_00_000_00)}",
            partAt(gid, true, liquid) == 1_00_000_00L && gv?.parts?.firstOrNull { it.key == placeKey(true, liquid) }?.percentBp == null,
            "part=${partAt(gid, true, liquid)}", picture = false)
        val ppf20 = partAt(gid, true, ppf)
        io { c.repo.updateWorth(ppf, Money(2_50_000_00)) }
        val ppf25 = partAt(gid, true, ppf)
        item("R13-1c", "Its part in the PPF is 10%: ${rs(20_000_00)}, then ${rs(25_000_00)} once the PPF is worth ${rs(2_50_000_00)}",
            ppf20 == 20_000_00L && ppf25 == 25_000_00L && goalById(gid)?.parts?.firstOrNull { it.key == placeKey(true, ppf) }?.percentBp == 1000,
            "ppf $ppf20 → $ppf25", picture = false)
        val sp = io { c.repo.placeBookNow() }.split(placeKey(true, liquid))
        item("R13-1g", "The ${rs(1_50_000_00)} fund holds ${rs(50_000_00)} emergency money and ${rs(1_00_000_00)} for the goal, nothing free and nothing twice",
            capOk && sp.value.paise == 1_50_000_00L && sp.emergency.paise == 50_000_00L && sp.goals[gid]?.paise == 1_00_000_00L && sp.free.paise == 0L &&
                source(true, liquid)?.counted?.paise == 50_000_00L,
            "split=$sp counted=${source(true, liquid)?.counted}", picture = false)
        val emAfter = io { c.repo.emergencySources() }.filter { it.on }
        val untouched = emAfter.filter { it.goalsHere.paise == 0L }.all { emBefore[placeKey(it.holding, it.id)] == it.counted.paise }
        item("R13-2b", "Emergency money is the same as before for every place no goal shares, and the fund still counts ${rs(50_000_00)}",
            untouched && emBefore[placeKey(true, liquid)] == 50_000_00L && source(true, liquid)?.counted?.paise == 50_000_00L,
            "before=$emBefore after=${emAfter.map { "${it.name}=${it.counted.paise}" }}", picture = false)

        // ===================== Blocked when a place would go past its value (R13-1e) =====================
        show(Routes.goalEdit(gid)); waitTag("goal_src_amt_0", 8_000)
        replace("goal_src_amt_0", "140000")
        val blockNote = textOf("goal_src_note_0").orEmpty()
        shot("r13-1e-blocked")
        tap(tag = "goal_save")
        val repoErr = gv?.goal?.let { g ->
            io { c.repo.saveGoalFull(g, listOf(SourcePlan(true, liquid, null, Money(1_40_000_00)), SourcePlan(true, ppf, 1000, null), SourcePlan(false, ids.salary, null, Money(10_000_00))), null, emptyList()) }.error
        }
        item("R13-1e", "Asking ${rs(1_40_000_00)} of the fund for the goal is blocked: only ${rs(1_00_000_00)} is free, and nothing is saved",
            blockNote.contains("Only ${rs(1_00_000_00)} is free") && repoErr?.contains("Only ${rs(1_00_000_00)} is free") == true && partAt(gid, true, liquid) == 1_00_000_00L,
            "note=$blockNote err=$repoErr part=${partAt(gid, true, liquid)}", picture = false)
        show(Routes.HOME)

        // ===================== Emergency money in the same split (R13-2a, 2c) =====================
        val allOk = io { c.repo.setEmergency(true, liquid, true, null) }
        val allCounted = source(true, liquid)?.counted?.paise
        val allSplit = io { c.repo.placeBookNow() }.split(placeKey(true, liquid))
        io { c.repo.setEmergency(true, liquid, true, Money(50_000_00)) }
        item("R13-2a", "Emergency \"all of it\" in the fund counts only what the goal leaves: ${rs(50_000_00)}, not ${rs(1_50_000_00)}",
            allOk && allCounted == 50_000_00L && allSplit.emergency.paise == 50_000_00L && allSplit.free.paise == 0L,
            "counted=$allCounted split=$allSplit", picture = false)
        val tooMuch = io { c.repo.setEmergency(true, liquid, true, Money(60_000_00)) }
        item("R13-2c", "Setting ${rs(60_000_00)} of the fund as emergency money is refused, since the goal leaves only ${rs(50_000_00)}",
            !tooMuch && source(true, liquid)?.cap?.paise == 50_000_00L, "accepted=$tooMuch cap=${source(true, liquid)?.cap}", picture = false)

        // ===================== The fund falls below what is set aside (R13-1f) =====================
        val nwFall0 = netWorth()
        io { c.repo.updateWorth(liquid, Money(1_20_000_00)) }
        val over = io { c.repo.overPlaces() }.firstOrNull { it.place.holding && it.place.id == liquid }
        val keptPart = partAt(gid, true, liquid)
        show(Routes.WEALTH); val wealthWarn = waitTag("wealth_over", 8_000)
        show(Routes.GOALS); val goalsWarn = waitTag("goals_over", 8_000)
        shot("r13-1f-over")
        val lowerTag = "over_lower_${gid}_${placeKey(true, liquid)}"
        val lowered = tap(tag = lowerTag)
        var after = partAt(gid, true, liquid)
        val endL = System.currentTimeMillis() + 6_000
        while (after != 70_000_00L && System.currentTimeMillis() < endL) { Thread.sleep(300); after = partAt(gid, true, liquid) }
        item("R13-1f", "At ${rs(1_20_000_00)} the fund is ${rs(30_000_00)} short: the app warns on Wealth and Goals, cuts nothing, and Lower takes the goal to ${rs(70_000_00)}",
            over?.split?.over?.paise == 30_000_00L && keptPart == 1_00_000_00L && source(true, liquid)?.cap?.paise == 50_000_00L &&
                wealthWarn && goalsWarn && lowered && after == 70_000_00L && io { c.repo.overPlaces() }.isEmpty() && netWorth() == nwFall0 - 30_000_00L,
            "over=${over?.split} kept=$keptPart warn=$wealthWarn/$goalsWarn lowered=$lowered after=$after", picture = false)
        io { c.repo.updateWorth(liquid, Money(1_50_000_00)) }

        // ===================== Several set-aside lines (R13-3a..3e) =====================
        val lineStart = today.minusMonths(3).withDayOfMonth(1)
        val bikeSave = io {
            c.repo.saveGoalFull(GoalEntity(name = "Sample bike", targetPaise = 1_00_000_00), emptyList(), null, listOf(
                GoalLineEntity(goalId = 0, amountPaise = 5_000_00, unit = "MONTH", step = 1, dayOfMonth = 1, startDate = lineStart.toString(), fromSalary = true, holding = false, sourceId = null),
                GoalLineEntity(goalId = 0, amountPaise = 2_000_00, unit = "MONTH", step = 1, dayOfMonth = 1, startDate = lineStart.toString(), fromSalary = false, holding = true, sourceId = ppf),
            ))
        }
        val bike = bikeSave.id
        val bikeLines = goalById(bike)?.lines.orEmpty()
        item("R13-3a", "A goal saves two set-aside lines", bikeSave.error == null && bikeLines.size == 2, "err=${bikeSave.error} lines=${bikeLines.size}", picture = false)
        val skipMonth = today.minusMonths(1).withDayOfMonth(1)
        val l1 = bikeLines.getOrNull(0); val l2 = bikeLines.getOrNull(1)
        if (l2 != null) io { c.repo.addSkip(lineSkipKey(l2.id), skipMonth, skipMonth.plusDays(3)) }
        val nwPost0 = netWorth()
        io { c.repo.postDueGoals() }
        io { c.repo.postDueGoals() }
        val nwPost1 = netWorth()
        val dues = (0..3).map { lineStart.plusMonths(it.toLong()) }.filter { !it.isAfter(today) }
        val steps = io { c.db.goals().stepsOf(bike) }
        val s1 = steps.filter { it.lineId == l1?.id && it.amountPaise > 0 }
        val s2 = steps.filter { it.lineId == l2?.id && it.amountPaise > 0 }
        val salaryPart = partAt(bike, false, ids.salary)
        val ppfPart = partAt(bike, true, ppf)
        item("R13-3c", "The PPF line skips ${skipMonth.month.name.lowercase()} on its own, while the salary line posts every month",
            s1.size == dues.size && s2.size == dues.size - 1 && s2.none { it.due == skipMonth.toString() } && s1.any { it.due == skipMonth.toString() },
            "dues=${dues.size} salary=${s1.map { it.due }} ppf=${s2.map { it.due }}", picture = false)
        item("R13-3d", "Setting aside moved no money: net worth stays ${rs(nwPost0)}, and the salary account's part is ${rs(5_000_00L * dues.size)}, the PPF's ${rs(2_000_00L * (dues.size - 1))}",
            nwPost0 == nwPost1 && salaryPart == 5_000_00L * dues.size && ppfPart == 2_000_00L * (dues.size - 1),
            "nw $nwPost0→$nwPost1 salary=$salaryPart ppf=$ppfPart", picture = false)
        show(Routes.goalEdit(bike)); waitTag("goal_line_card_1", 8_000)
        val from0 = textOf("goal_line_from_0").orEmpty(); val from1 = textOf("goal_line_from_1").orEmpty()
        val amt1 = editText("goal_line_amt_1").orEmpty()
        val lineSkip = count("gl1_skip_card")
        shot("r13-3b-lines")
        tap(tag = "goal_line_day_1")
        val picker = topTexts()
        item("R13-3b", "Each line shows its own amount, day picker and source: salary for one, the PPF for the other, and its own skip dates",
            from0.contains("Salary") && from1.contains("Sample PPF") && plainPaise(amt1) == 2_000_00L && lineSkip == 1 &&
                picker.any { it.equals("last working day", true) } && picker.any { it.equals("first day (1st)", true) },
            "from0=$from0 from1=$from1 amt1=$amt1 skip=$lineSkip picker=${picker.take(8)}")
        show(Routes.HOME)
        val oldGoal = io {
            c.repo.addGoal(GoalEntity(name = "Sample old goal", targetPaise = 50_000_00, holding = false, sourceId = ids.sbi, repeatPaise = 3_000_00,
                unit = "MONTH", step = 1, dayOfMonth = 28, startDate = today.toString()), Money(8_000_00))
        }
        val ov = goalById(oldGoal)
        item("R13-3e", "A goal in the old shape, one place and one repeating ${rs(3_000_00)}, becomes one line and keeps its ${rs(8_000_00)}",
            ov != null && ov.lines.size == 1 && ov.lines[0].amountPaise == 3_000_00L && ov.lines[0].sourceId == ids.sbi && ov.saved.paise == 8_000_00L &&
                partAt(oldGoal, false, ids.sbi) == 8_000_00L,
            "lines=${ov?.lines} saved=${ov?.saved}", picture = false)

        // ===================== Using a goal (R13-4a, 4b, 4e..4j) =====================
        // Earlier today, whatever time the run starts, so none of these is in the future (a run just after midnight).
        val early = maxOf(today.atStartOfDay().plusMinutes(1), LocalDateTime.now().minusHours(2).withNano(0))
        val at10 = early.plusMinutes(1)
        val big = spend(75_000_00, ids.salary, at10, "Sample console shop")
        val ctrl = spend(30_000_00, ids.salary, early.plusMinutes(2), "Sample console stand")
        spend(500_00, ids.salary, early, "Sample snack")
        val cands = io { c.repo.spendsForGoal(gid) }
        show(Routes.edit(big)); val goalPick = waitTag("txn_goal", 8_000)
        item("R13-4b", "A spend's edit screen has \"Counts toward a goal\"", goalPick && has("Counts toward a goal"), seen())
        val consolePlan = goalById(gid)
        val savedAtUse = consolePlan?.saved?.paise ?: 0L
        val fundBefore = valueOf(liquid); val ppfBefore = valueOf(ppf)
        val salBefore = bal(ids.salary) ?: 0L
        val nwUse0 = netWorth()
        val plan0 = planSpent()
        show(Routes.goal(gid)); waitTag("goal_use", 8_000)
        tap(tag = "goal_use"); waitTag("goal_use_dialog", 6_000)
        val listed = count("goal_use_txn_$big") == 1 && count("goal_use_txn_$ctrl") == 1
        tap(tag = "goal_use_txn_$big"); tap(tag = "goal_use_txn_$ctrl")
        tap(tag = "goal_use_bank"); tapSub("Salary account")
        shot("r13-4a-use-dialog")
        // The sample data also has a ₹1,23,456 spend today, which is closer to the target than ₹75,000.
        val gap = { t: app.trackit.data.TxnEntity -> kotlin.math.abs(t.amountPaise - 1_50_000_00L) }
        val inOrder = cands.zipWithNext().all { (x, y) -> gap(x) <= gap(y) }
        val monthAgo = System.currentTimeMillis() - 31L * 86_400_000L
        item("R13-4a", "Used lists spends from the last 30 days, closest to ${rs(1_50_000_00)} first, and the ${rs(75_000_00)} and ${rs(30_000_00)} spends can both be ticked",
            inOrder && cands.all { it.atMillis >= monthAgo } && cands.indexOfFirst { it.id == big } in 0 until cands.indexOfFirst { it.id == ctrl } && listed,
            "order=${cands.take(5).map { it.amountPaise / 100 }} n=${cands.size} listed=$listed", picture = false)
        tap(tag = "goal_use_save")
        var used = goalById(gid)
        val endU = System.currentTimeMillis() + 8_000
        while (used?.used != true && System.currentTimeMillis() < endU) { Thread.sleep(300); used = goalById(gid) }
        val fundAfter = valueOf(liquid); val ppfAfter = valueOf(ppf)
        val salAfter = bal(ids.salary) ?: 0L
        val nwUse1 = netWorth()
        item("R13-4f", "Used takes ${rs(70_000_00)} out of the fund and ${rs(25_000_00)} out of the PPF into the salary account, and net worth stays ${rs(nwUse0)}",
            used?.used == true && fundBefore - fundAfter == 70_000_00L && ppfBefore - ppfAfter == 25_000_00L && nwUse1 == nwUse0,
            "fund $fundBefore→$fundAfter ppf $ppfBefore→$ppfAfter nw $nwUse0→$nwUse1 saved=$savedAtUse")
        item("R13-4e", "The ${rs(10_000_00)} already in the salary account is not taken off at Used; the bank only gains the ${rs(95_000_00)} brought in",
            salAfter - salBefore == 95_000_00L && savedAtUse == 1_05_000_00L, "salary $salBefore→$salAfter saved=$savedAtUse", picture = false)
        val plan1 = planSpent()
        item("R13-4g", "The two linked spends, ${rs(1_05_000_00)}, leave the monthly plan: it counts ${rs(plan0)} before and ${rs(plan1)} after",
            plan0 - plan1 == 1_05_000_00L && txn(big)?.planPaise == 0L && txn(ctrl)?.planPaise == 0L,
            "plan $plan0→$plan1 covers=${txn(big)?.goalCoverPaise}/${txn(ctrl)?.goalCoverPaise}", picture = false)
        val l = io { c.repo.ledger() }
        val todayMs = c.clock.millis(today.atStartOfDay())
        val fundOut = l.book(LedgerBuild.holdingKey(liquid))?.entries.orEmpty().any { it.atMillis >= todayMs && it.paise == -70_000_00L }
        val ppfOut = l.book(LedgerBuild.holdingKey(ppf))?.entries.orEmpty().any { it.atMillis >= todayMs && it.paise == -25_000_00L }
        val bankIn = l.book(LedgerBuild.accountKey(ids.salary))?.entries.orEmpty().filter { it.atMillis >= todayMs }.map { it.paise }
        show(Routes.WEALTH); waitTag("ledger_reasons", 8_000)
        val reasons = textOf("ledger_reasons").orEmpty()
        val takenOut = reasons.contains("Taken out") || waitHas("Taken out", 4_000)
        shot("r13-4j-ledger")
        item("R13-4j", "The wealth ledger shows each step: ${rs(70_000_00)} and ${rs(25_000_00)} taken out, the same coming into the salary account, then the spends",
            fundOut && ppfOut && bankIn.contains(70_000_00L) && bankIn.contains(25_000_00L) && bankIn.contains(-75_000_00L) && takenOut,
            "fund=$fundOut ppf=$ppfOut bank=$bankIn shown=$takenOut reasons=$reasons", picture = false)
        io { c.repo.unlinkSpend(ctrl) }
        show(Routes.goal(gid)); waitTag("goal_used_line", 8_000)
        val under = textOf("goal_used_line").orEmpty()
        item("R13-4h", "Spending ${rs(75_000_00)} of ${rs(1_05_000_00)}: the ${rs(30_000_00)} left over is free again, and the stand counts in the plan again",
            under.replace(".00", "").contains("₹30,000 left over is free again") && txn(ctrl)?.planPaise == 30_000_00L && io { c.repo.overPlaces() }.isEmpty(), "line=$under")
        val extra = spend(40_000_00, ids.salary, early.plusMinutes(3), "Sample console games")
        io { c.repo.linkSpend(extra, gid) }
        show(Routes.goal(gid)); waitTag("goal_used_line", 8_000)
        val overLine = textOf("goal_used_line").orEmpty()
        val normal = listOf(big, extra).sumOf { txn(it)?.planPaise ?: 0L }
        item("R13-4i", "Spending ${rs(1_15_000_00)} against ${rs(1_05_000_00)}: the other ${rs(10_000_00)} counts as normal spending",
            normal == 10_000_00L && overLine.replace(".00", "").contains("₹10,000 counts as normal spending"), "normal=$normal line=$overLine")

        // ===================== Used, waiting for the spend (R13-4d) =====================
        val gift = io { c.repo.saveGoalFull(GoalEntity(name = "Sample gift", targetPaise = 8_000_00), emptyList(), Money(2_000_00), emptyList()) }.id
        val giftErr = io { c.repo.markGoalUsed(gift, null, emptyList()) }
        show(Routes.goal(gift)); waitTag("goal_used_line", 8_000)
        item("R13-4d", "A goal marked Used with no spend yet says it is waiting for the spend",
            giftErr == null && goalById(gift)?.waiting == true && textOf("goal_used_line").orEmpty().contains("Waiting for the spend"), "err=$giftErr line=${textOf("goal_used_line")}")

        // ===================== "Is this for ...?" and one deduction with the bank SMS (R13-4c, 4k) =====================
        val trip = io { c.repo.saveGoalFull(GoalEntity(name = "Sample trip", targetPaise = 20_000_00), emptyList(), Money(5_000_00), emptyList()) }.id
        val nwTrip0 = netWorth()
        val body = "Spent Rs.19,500.00 On HDFC Bank Card 4417 At SAMPLE GAMES On $today:12:05:00"
        val rec = io { c.sms.ingest("VM-HDFCBK-S", body, now) }
        val tid = rec?.let { io { c.db.sms().get(it) }?.txnId ?: io { c.sms.confirmSuggested(it) } }
        io { Notifier.transactions(tapp, c.sms, settingsMap(), listOfNotNull(rec)) }
        val asked = notified(nm, "Is this for Sample trip")
        val notLinked = tid != null && io { c.repo.goalOfSpend(tid) } == null && goalById(trip)?.used == false
        if (tid != null) tapp.sendBroadcast(Intent(tapp, NotificationActionReceiver::class.java).setAction(NotificationActionReceiver.GOAL_YES)
            .putExtra(NotificationActionReceiver.TXN_ID, tid).putExtra(NotificationActionReceiver.GOAL_ID, trip))
        var linkedTo = tid?.let { io { c.repo.goalOfSpend(it) } }
        val endY = System.currentTimeMillis() + 8_000
        while (linkedTo == null && tid != null && System.currentTimeMillis() < endY) { Thread.sleep(300); linkedTo = io { c.repo.goalOfSpend(tid) } }
        shot("r13-4c-asked")
        item("R13-4c", "A ${rs(19_500_00)} card spend asks \"Is this for Sample trip?\", links nothing by itself, and Yes links it",
            asked && notLinked && linkedTo?.id == trip, "tid=$tid asked=$asked notLinked=$notLinked linked=${linkedTo?.name}", picture = false)
        io { c.sms.ingest("VM-HDFCBK-S", body, now + 90_000L) }
        val copies = io { c.db.txns().all() }.count { it.amountPaise == 19_500_00L && it.type == TxnType.EXPENSE }
        val nwTrip1 = netWorth()
        item("R13-4k", "Using the trip goal lowers net worth by exactly the ${rs(19_500_00)} spend, once, even when the bank SMS comes again",
            nwTrip0 - nwTrip1 == 19_500_00L && copies == 1, "nw $nwTrip0→$nwTrip1 copies=$copies", picture = false)
        item("R13-4i", "The trip had ${rs(5_000_00)} set aside, so ${rs(14_500_00)} of the ${rs(19_500_00)} spend counts as normal spending",
            tid != null && txn(tid)?.planPaise == 14_500_00L, "plan=${tid?.let { txn(it)?.planPaise }}", picture = false)


        // ===================== One decimal in shares (R13-5a, 5b) =====================
        val goldType = types.first { it.name == "Gold or silver" }
        io { c.repo.saveHolding(HoldingEntity(assetTypeId = goldType.id, name = "Sample coin", investedPaise = 100_00), Money(100_00)) }
        show(Routes.WEALTH_DETAIL); waitTag("wd_share", 8_000)
        val all = texts()
        val decimals = all.filter { Regex("\\d+\\.\\d%").containsMatchIn(it) }
        val whole = all.filter { Regex("(^|[^\\d.])\\d+%").containsMatchIn(it) && !it.contains("<0.1%") }
        shot("r13-5-shares")
        item("R13-5a", "The wealth detail shows every share with one decimal", decimals.isNotEmpty() && whole.isEmpty(), "decimals=${decimals.take(6)} whole=${whole.take(6)}", picture = false)
        item("R13-5b", "A ${rs(100_00)} coin among lakhs shows \"<0.1%\", not 0%", all.any { it.contains("<0.1%") } && all.none { it.trim() == "0%" || it.trim() == "0.0%" },
            all.filter { it.contains("%") }.take(10).joinToString(" | "), picture = false)

        // ===================== The Add asset screen, every type (R13-6a, 6c, 7) =====================
        val expectOk = ArrayList<String>(); val termBad = ArrayList<String>(); val rateBad = ArrayList<String>()
        for (t in types) {
            show(Routes.assetEdit(0, t.id)); waitTag("asset_expect", 6_000)
            val tx = texts()
            val label = tx.count { it.equals("Expected return (your estimate)", true) }
            if (count("asset_expect") == 1 && label == 1) expectOk += t.name
            val terms = tx.count { it.equals("Term", true) }
            val takes = tx.count { it.equals("Take out in", true) }
            if (count("asset_term") != 1 || terms != 1 || takes != 1) termBad += "${t.name}: card=${count("asset_term")} term=$terms take=$takes"
            val wantsRate = t.fields.split(',').map { it.trim() }.contains("rate")
            val rate = tx.count { it.equals("Interest rate", true) }
            if (rate != (if (wantsRate) 1 else 0)) rateBad += "${t.name}: rate=$rate"
            if (t.name == "EPF and VPF") shot("r13-7-epf-form")
        }
        item("R13-6a", "All ${types.size} asset types have an optional \"Expected return (your estimate)\"", expectOk.size == types.size,
            "missing=${types.map { it.name } - expectOk.toSet()}", picture = false)
        item("R13-7", "Term and \"Take out in\" show once on the Add asset screen for EPF and VPF and every other type", termBad.isEmpty() && types.any { it.name == "EPF and VPF" },
            termBad.joinToString("; "), picture = false)
        val rateTypes = types.filter { it.fields.contains("rate") }.map { it.name }
        item("R13-6c", "The interest rate field stays on ${rateTypes.joinToString(", ")}", rateBad.isEmpty() &&
            listOf("PPF", "Fixed deposit", "Recurring deposit", "Post office schemes", "P2P lending").all { it in rateTypes }, rateBad.joinToString("; "), picture = false)
        val epf = types.first { it.name == "EPF and VPF" }
        show(Routes.assetEdit(0, epf.id)); waitTag("asset_expect", 6_000)
        replace("asset_worth", "100000"); replace("asset_expect", "8")
        val proj = textOf("asset_expect_note").orEmpty()
        shot("r13-6-expected")
        val nwE0 = netWorth(); val fundE0 = valueOf(liquid)
        io { c.repo.setExpectedReturn(liquid, 900) }
        val stored = io { c.db.wealth().holding(liquid) }?.expectBp
        item("R13-6b", "An expected 9% a year is kept as an estimate: it shows where ${rs(1_00_000_00)} could be in 5 years, and the value and net worth do not move",
            stored == 900 && netWorth() == nwE0 && valueOf(liquid) == fundE0 && proj.contains("in 5 years") && proj.contains("only your estimate"), "note=$proj stored=$stored")

        // ===================== Random use: the parts always add up (R13-1d) =====================
        property(ids.sbi, ids.salary, liquid, ppf, types)

        // ===================== Backups and the update (R13-8a, 8b), last because they replace everything =====================
        restore(ids.sbi, liquid)
        finish("r13-report")
    }

    /** 40 random value changes, set-asides, emergency changes, skips, lowers and one Used, checked after each. */
    private fun property(sbi: Long, salary: Long, liquid: Long, ppf: Long, types: List<app.trackit.data.AssetTypeEntity>) {
        val mf = types.first { it.name == "Mutual fund or SIP" }
        val fund = io { c.repo.saveHolding(HoldingEntity(assetTypeId = mf.id, name = "Sample mixed fund", investedPaise = 2_00_000_00), Money(2_00_000_00)) }
        val start = LocalDate.now().minusMonths(4).withDayOfMonth(1)
        val ga = io {
            c.repo.saveGoalFull(GoalEntity(name = "Sample laptop", targetPaise = 2_00_000_00),
                listOf(SourcePlan(true, fund, null, Money(40_000_00)), SourcePlan(false, sbi, null, Money(10_000_00))), null,
                listOf(GoalLineEntity(goalId = 0, amountPaise = 1_500_00, unit = "MONTH", step = 1, dayOfMonth = 1, startDate = start.toString(), fromSalary = false, holding = false, sourceId = sbi)))
        }.id
        val gb = io {
            c.repo.saveGoalFull(GoalEntity(name = "Sample camera", targetPaise = 1_50_000_00),
                listOf(SourcePlan(true, fund, 2500, null), SourcePlan(true, ppf, null, Money(5_000_00))), null, emptyList())
        }.id
        val places = listOf(true to fund, true to ppf, true to liquid, false to sbi)
        val holdings = listOf(fund, ppf, liquid)
        val rnd = Random(1313)
        val bad = ArrayList<String>()
        var nwWant = netWorth()
        var ops = 0
        for (i in 0 until 40) {
            val (h, id) = places[rnd.nextInt(places.size)]
            val goalId = if (rnd.nextBoolean()) ga else gb
            val what: String
            val r = rnd.nextInt(7)
            when (if (i == 30) 9 else if (i > 30 && r == 3) 5 else r) {
                0 -> {
                    val hid = holdings[rnd.nextInt(holdings.size)]
                    val v = 20_000_00L + rnd.nextLong(0, 2_80_000_00L)
                    val was = io { c.repo.placeBookNow() }.raw[placeKey(true, hid)]?.value?.paise ?: 0L
                    io { c.repo.updateWorth(hid, Money(v)) }
                    nwWant += v - was; what = "worth $hid=$v"
                }
                1 -> { val a = (if (rnd.nextBoolean()) 1 else -1) * (1_000_00L + rnd.nextLong(0, 60_000_00L)); io { c.repo.addToGoalAt(goalId, h, id, Money(a)) }; what = "add $goalId ${placeKey(h, id)} $a" }
                2 -> { val cap = if (rnd.nextBoolean()) null else Money(5_000_00L + rnd.nextLong(0, 1_00_000_00L)); val on = rnd.nextInt(3) != 0
                    io { c.repo.setEmergency(h, id, on, cap) }; what = "emergency ${placeKey(h, id)} $on $cap" }
                3 -> { val bp = 500 + rnd.nextInt(5500); io { c.repo.saveGoalFull(goalById(gb)!!.goal, listOf(SourcePlan(true, fund, bp, null), SourcePlan(true, ppf, null, Money(rnd.nextLong(0, 40_000_00L)))), null, emptyList()) }; what = "camera $bp" }
                4 -> { val d = LocalDate.now().minusMonths(rnd.nextLong(0, 4)).withDayOfMonth(1); goalById(ga)?.lines?.firstOrNull()?.let { ln -> io { c.repo.addSkip(lineSkipKey(ln.id), d, d.plusDays(2)) } }
                    io { c.repo.postDueGoals() }; what = "skip+post $d" }
                5 -> { io { c.repo.postDueGoals() }; what = "post" }
                9 -> {
                    // SBI has no balance set, so it is not offered; the money goes to the salary account.
                    val refused = io { c.repo.markGoalUsed(gb, sbi, emptyList()) }
                    if (refused == null) bad += "#$i Used into SBI, which has no balance, was not refused"
                    io { c.repo.markGoalUsed(gb, salary, emptyList()) }; what = "camera used"
                }
                else -> { io { c.repo.lowerGoalAt(goalId, h, id, Money(rnd.nextLong(1_000_00L, 30_000_00L))) }; what = "lower $goalId ${placeKey(h, id)}" }
            }
            ops++
            val probs = io {
                val book = c.repo.placeBookNow()
                val overKeys = c.repo.overPlacesNow().map { placeKey(it.place.holding, it.place.id) }.toSet()
                val em = c.repo.emergencySourcesNow().associateBy { placeKey(it.holding, it.id) }
                val out = ArrayList<String>()
                for (k in book.raw.keys) {
                    val s = book.split(k)
                    val v = book.raw[k]?.value ?: Money.ZERO
                    if (s.emergency.paise + s.goalTotal.paise + s.free.paise != v.paise) out += "$k parts≠value $s"
                    val known = book.raw[k]?.value != null
                    if (known && s.free.isNegative != (k in overKeys)) out += "$k over flag ${s.free} ${k in overKeys}"
                    if (!known && k in overKeys) out += "$k has no value but is listed as short"
                    val counted = em[k]?.takeIf { it.on }?.counted?.paise ?: 0L
                    if (counted > (v.paise - s.goalTotal.paise).coerceAtLeast(0)) out += "$k emergency $counted counted twice with goals ${s.goalTotal}"
                }
                for (g in c.repo.goalsNow().filter { !it.used }) {
                    val claims = book.claims.values.sumOf { it[g.id]?.paise ?: 0L }
                    if (g.parts.sumOf { it.part.paise } != claims) out += "goal ${g.goal.name} parts ${g.parts.sumOf { it.part.paise }} ≠ $claims"
                }
                out
            }
            val nw = netWorth()
            if (nw != nwWant) bad += "#$i $what: net worth $nw, want $nwWant"
            probs.forEach { bad += "#$i $what: $it" }
        }
        item("R13-1d", "40 random value changes, set-asides, skips, emergency changes, lowers and a Used: every place's parts add up to its value, nothing counts twice, net worth moves only with values",
            bad.isEmpty() && ops == 40 && goalById(gb)?.used == true, bad.take(6).joinToString("; "), picture = false)
    }

    private fun restore(sbi: Long, liquid: Long) {
        // Goals in the round 12 shape: one place each, one repeating amount, steps with no place or line of their own.
        io { c.repo.goals() }.forEach { io { c.repo.deleteGoal(it.id) } }
        io { c.repo.updateWorth(liquid, Money(1_50_000_00)) }
        io { c.repo.setEmergency(true, liquid, true, Money(50_000_00)) }
        val today = LocalDate.now()
        val g1 = io { c.repo.addGoal(GoalEntity(name = "Sample legacy fund goal", targetPaise = 1_00_000_00, holding = true, sourceId = liquid, repeatPaise = 2_000_00,
            unit = "MONTH", step = 1, dayOfMonth = 1, startDate = today.minusMonths(2).withDayOfMonth(1).toString()), Money(30_000_00)) }
        io { c.repo.addGoal(GoalEntity(name = "Sample legacy bank goal", targetPaise = 40_000_00, holding = false, sourceId = sbi), Money(12_000_00)) }
        io { c.repo.addGoal(GoalEntity(name = "Sample legacy loose goal", targetPaise = 20_000_00, holding = false), Money(4_000_00)) }
        io { c.repo.postDueGoals() }
        fun shape() = io { c.repo.goals() }.associate { it.goal.name to (it.saved.paise to it.parts.map { p -> p.key to p.part.paise }.sortedBy { it.first }) }
        val before = shape()
        val emBefore = io { c.repo.emergencyMoney() }?.paise
        val nwBefore = io { c.repo.ledger() }.netWorth(io { c.repo.ledgerNowMs() })
        val g1Steps = io { c.db.goals().stepsOf(g1) }.size

        val sdb = c.db.openHelper.writableDatabase
        val json = JSONObject(String(DbSnapshot.dump(sdb), Charsets.UTF_8))
        val tables = json.getJSONObject("tables")
        listOf("goal_source", "goal_line", "goal_spend").forEach { tables.remove(it) }
        fun drop(t: String, vararg cols: String) {
            val rows = tables.optJSONArray(t) ?: return
            for (i in 0 until rows.length()) rows.optJSONObject(i)?.let { o -> cols.forEach { o.remove(it) } }
        }
        drop("goal", "usedAt", "usedSavedPaise"); drop("goal_step", "holding", "sourceId", "lineId"); drop("txn", "goalCoverPaise"); drop("holding", "expectBp")
        json.put("schema", 6)
        val counts = tables.keys().asSequence().toList().associateWith { tables.getJSONArray(it).length() }
        val pin = "4826"
        val zip = BackupZip.make(json.toString().toByteArray(Charsets.UTF_8), Manifest(BackupZip.APP, "0.1.110", 6, "2026-12-16T20:30", counts), pin)
        io { c.db.clearAllTables() }
        val err = runCatching { io { BackupManager(tapp, c).restore(zip, pin) } }.exceptionOrNull()
        val after = shape()
        val lines = io { c.repo.goals() }.associate { it.goal.name to it.lines.size }
        val emAfter = io { c.repo.emergencyMoney() }?.paise
        val nwAfter = io { c.repo.ledger() }.netWorth(io { c.repo.ledgerNowMs() })
        item("R13-8a", "A 0.1.110 backup restores: each goal keeps what it set aside, sits in its one place in the new split, and its repeating amount is one line",
            err == null && after == before && lines["Sample legacy fund goal"] == 1 && lines["Sample legacy bank goal"] == 0 &&
                after["Sample legacy fund goal"]?.second?.map { it.first } == listOf(placeKey(true, liquid)) && after["Sample legacy loose goal"]?.second?.isEmpty() == true,
            "err=$err before=$before after=$after lines=$lines", picture = false)
        io { c.repo.postDueGoals() }
        val again = shape()
        val g1Id = io { c.repo.goals() }.firstOrNull { it.goal.name == "Sample legacy fund goal" }?.id ?: -1L
        item("R13-8b", "After the move to the new split, emergency money, net worth and every goal are as they were, and the next set-aside run posts nothing twice",
            emAfter == emBefore && nwAfter == nwBefore && again == before && io { c.db.goals().stepsOf(g1Id) }.size == g1Steps,
            "em $emBefore→$emAfter nw $nwBefore→$nwAfter again=$again steps $g1Steps→${io { c.db.goals().stepsOf(g1Id) }.size}", picture = false)
    }
}
