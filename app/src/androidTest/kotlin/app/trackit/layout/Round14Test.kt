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
import app.trackit.data.cardDueNow
import app.trackit.data.firstDayMillis
import app.trackit.data.round14Once
import app.trackit.data.setBalance
import app.trackit.data.TxnEntity
import app.trackit.core.ledger.Why
import app.trackit.core.insights.PartKind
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
 * Round 14 on the phone (docs/CHANGELOG.md, round 14): card dues in net worth and where net worth history starts.
 * Every id in docs/round14-ids.txt gets at least one PASS line here; tools/r7_gate.py --round 14 --need device fails
 * the build when one is missing or failed.
 * Only made-up data and made-up bank messages (samples) are used.
 */
@RunWith(AndroidJUnit4::class)
class Round14Test {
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
            report.appendLine(line); failures += line; Log.e("TrackitR14", line, e)
        }
    }
    private fun show(route: String) {
        rule.runOnUiThread { screen.value = { TrackitNav(c, route) }; generation.intValue++ }
        settle(2_200)
    }
    private fun shot(name: String) {
        ins.waitForIdleSync(); Thread.sleep(300)
        sh("mkdir -p /sdcard/Download/trackit-shots")
        sh("screencap -p /sdcard/Download/trackit-shots/r14-$name.png")
    }

    /** One checked behaviour. The id comes first so the gate can find it: "PASS R11-4a ...". */
    private fun item(id: String, what: String, ok: Boolean, detail: String = "", picture: Boolean = true) {
        current = "$id $what"
        val line = (if (ok) "PASS" else "FAIL") + " $id $what" + if (!ok && detail.isNotEmpty()) " · $detail" else ""
        report.appendLine(line)
        if (ok) Log.i("TrackitR14", line) else { Log.e("TrackitR14", line); failures += line }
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
        Log.i("TrackitR14", "$name done: ${failures.size} failed")
        assertTrue("Round 14 items failed:\n" + failures.joinToString("\n"), failures.isEmpty())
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


    private fun cardRowAmount(id: Long): Long? = amountIn(textOf("card_amount_$id"))
    private fun due(id: Long): Long = io { c.repo.cardDueNow(id) }?.paise ?: -1L
    private fun partDue(id: Long): Long? = io { c.repo.netWorthParts() }.firstOrNull { it.kind == PartKind.CARD_DUE && it.ref == id }?.amount?.paise
    private fun openCard(id: Long): Boolean {
        show(Routes.WEALTH); waitTag("card_rows", 8_000)
        return tap(tag = "card_amount_$id") && waitTag("bank_sheet", 6_000)
    }
    /** The sheet's amount once it has loaded. */
    private fun sheetValue(ms: Long = 10_000): Long? {
        val end = System.currentTimeMillis() + ms
        var v = plainPaise(editText("bank_balance"))
        while (v == null && System.currentTimeMillis() < end) { settle(400); v = plainPaise(editText("bank_balance")) }
        return v
    }
    private fun closeSheet() { rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }; settle(900) }
    private fun tableCounts(): Map<String, Int> {
        val json = JSONObject(String(DbSnapshot.dump(c.db.openHelper.writableDatabase), Charsets.UTF_8)).getJSONObject("tables")
        return json.keys().asSequence().toList().associateWith { json.getJSONArray(it).length() }
    }
    private fun waitDue(id: Long, want: Long, ms: Long = 10_000): Long {
        val end = System.currentTimeMillis() + ms
        var v = due(id)
        while (v != want && System.currentTimeMillis() < end) { Thread.sleep(300); v = due(id) }
        return v
    }

    @Test fun round14Items() {
        val ids = SampleData.seed(c)
        val today = LocalDate.now()
        start()
        val card = ids.card
        // A sample spend later today would come after the steps below on a run just after midnight; move any to a minute ago.
        io { c.db.openHelper.writableDatabase.execSQL("UPDATE txn SET atMillis = ? WHERE atMillis > ?", arrayOf<Any>(System.currentTimeMillis() - 60_000, System.currentTimeMillis())) }
        c.db.invalidationTracker.refreshVersionsAsync()
        // The salary account's balance is set now, after the sample bank messages, so what follows counts on top of it.
        io { c.repo.setBalance(ids.salary, Money(2_00_000_00)) }
        // Each step a second apart, all before the due is typed by hand later on, as it would happen on a phone.
        val noon = LocalDateTime.now().plusSeconds(1).withNano(0)
        fun step(n: Long) = noon.plusSeconds(n)
        // The sample card starts with a due typed when the samples were made; take it off so its dues come from its spends.
        io { c.db.accounts().update(c.db.accounts().get(card)!!.copy(balancePaise = null, balanceAt = null, balanceSource = null)) }

        // ===================== A card owes its spends; paying the bill leaves net worth the same (R14-1a) =====================
        val due0 = due(card)
        val nw0 = netWorth()
        spend(3_000_00, card, step(0), "Sample card shop")
        val due1 = due(card)
        val nw1 = netWorth()
        val billId = move(due1, ids.salary, card, step(1), "Sample card bill")
        val due2 = due(card)
        val nw2 = netWorth()
        item("R14-1a", "A ${rs(3_000_00)} card spend adds ${rs(3_000_00)} to what is owed and takes it off net worth; paying the whole bill from the salary account leaves net worth the same",
            due1 == due0 + 3_000_00L && nw1 == nw0 - 3_000_00L && due2 == 0L && nw2 == nw1, "due $due0→$due1→$due2 nw $nw0→$nw1→$nw2", picture = false)

        // ===================== A bill counted twice never makes the card owe you money (R14-1b) =====================
        val bill = io { c.db.txns().get(billId) }!!
        io { c.db.txns().insert(bill.copy(id = 0, accountId = null, payee = "Sample card bill again", atMillis = bill.atMillis + 500, createdAt = bill.createdAt + 1)) }
        c.db.invalidationTracker.refreshVersionsAsync()
        val due3 = due(card)
        val nw3 = netWorth()
        val extra = io { c.repo.ledger() }.lines(bill.atMillis - 1, io { c.repo.ledgerNowMs() }).filter { it.why == Why.ASSUMED && it.accountId == card }
        item("R14-1b", "The same bill saved a second time with no bank side: the card still owes nothing, net worth is unchanged, and the ledger shows the extra as paying spends never recorded",
            due3 == 0L && nw3 == nw2 && extra.sumOf { it.paise } == -due1 && extra.all { it.label == "Bill paid was more than the spends recorded" },
            "due=$due3 nw $nw2→$nw3 extra=${extra.map { it.paise to it.label }}", picture = false)

        // ===================== Older spends taken as paid don't leave a later bill as credit (R14-1c) =====================
        val oldDay = YearMonthStart.lastMonth(today).minusDays(20)
        spend(20_000_00, card, oldDay.atTime(12, 0), "Sample old card shop")
        val dueOld = due(card)
        val nwOld = netWorth()
        move(20_000_00, ids.salary, card, step(3), "Sample bill for older spends")
        val dueAfter = due(card)
        val nwAfter = netWorth()
        item("R14-1c", "A ${rs(20_000_00)} spend from before last month is taken as paid; its bill paid today leaves the card owing nothing, never a credit, and the ${rs(20_000_00)} leaves net worth with the bank",
            dueOld == 0L && dueAfter == 0L && nwAfter == nwOld - 20_000_00L, "due $dueOld→$dueAfter nw $nwOld→$nwAfter", picture = false)

        // ===================== Wealth lists each card with what is owed (R14-1e) =====================
        spend(1_234_50, card, step(4), "Sample card cafe")
        show(Routes.WEALTH); waitTag("card_rows", 8_000)
        settle(1_500)
        val row = cardRowAmount(card)
        val dueNow = due(card)
        item("R14-1e", "Wealth lists the cards under what you owe; this card shows −${rs(dueNow)}, the same figure taken off net worth",
            count("card_rows") == 1 && row == -dueNow && partDue(card) == dueNow && dueNow == 1_234_50L && has("Credit cards · what you owe"),
            "row=$row due=$dueNow part=${partDue(card)} ${seen()}")

        // ===================== The card's sheet: type the real due, switch counting off and on (R14-1d, R14-1f) =====================
        // The due is typed after every step above.
        while (LocalDateTime.now() <= step(5)) Thread.sleep(200)
        val opened = openCard(card)
        val sheetDue = sheetValue()
        val sheetSeen = textOf("bank_sheet").orEmpty().take(300)
        val help = count("card_due_help") > 0 && count("salary_switch") == 0
        shot("r14-card-sheet")
        replace("bank_balance", "7250")
        val nwBeforeTyped = netWorth()
        tap(text = "Save"); settle(1_500)
        val typedDue = waitDue(card, 7_250_00)
        val typedNw = netWorth()
        spend(1_000_00, card, LocalDateTime.now().plusSeconds(2), "Sample card shop after")
        val laterDue = due(card)
        item("R14-1d", "Typing ${rs(7_250_00)} on the card's sheet makes that the due, and a ${rs(1_000_00)} spend after it adds on top",
            opened && sheetDue == 1_234_50L && typedDue == 7_250_00L && typedNw == nwBeforeTyped - (7_250_00L - 1_234_50L) && laterDue == 8_250_00L &&
                io { c.repo.netWorthParts() }.firstOrNull { it.ref == card }?.source?.name == "HAND",
            "opened=$opened sheet=$sheetDue [$sheetSeen] typed=$typedDue nw $nwBeforeTyped→$typedNw later=$laterDue")
        show(Routes.WEALTH); waitTag("card_rows", 8_000); settle(1_000)
        val rowTyped = cardRowAmount(card)
        val subTyped = has("typed by you")
        openCard(card)
        val nwOn = netWorth()
        tap(tag = "count_switch"); tap(text = "Save"); settle(1_500)
        val nwOff = netWorth()
        show(Routes.WEALTH); waitTag("card_rows", 8_000); settle(1_000)
        val offShown = has("not counted in net worth")
        openCard(card)
        val dueShownOff = sheetValue()
        tap(tag = "count_switch"); tap(text = "Save"); settle(1_500)
        val nwBack = netWorth()
        item("R14-1f", "The card's sheet shows the due with help to correct it, no salary or emergency switches; switching counting off adds the due back to net worth, and on takes it off again",
            help && rowTyped == -8_250_00L && subTyped && nwOff == nwOn + 8_250_00L && offShown && dueShownOff == 8_250_00L && nwBack == nwOn,
            "help=$help row=$rowTyped typedSub=$subTyped nw on=$nwOn off=$nwOff back=$nwBack offShown=$offShown sheetOff=$dueShownOff")

        // ===================== After the update, cards come into net worth once (R14-1g, R14-3a) =====================
        val cards = io { c.db.accounts().all() }.filter { it.kind == app.trackit.core.model.AccountKind.CREDIT_CARD && !it.archived }
        io { cards.forEach { a -> c.db.accounts().update(c.db.accounts().get(a.id)!!.copy(includeInNetWorth = false)) }; c.db.settings().remove(Settings.R14_CARDS_ON) }
        val countsBefore = io { tableCounts() }
        val txnsBefore = io { c.db.txns().all() }
        val settingsBefore = settingsMap()
        val nwOff2 = netWorth()
        val dues = cards.sumOf { maxOf(0L, due(it.id)) }
        val switched = io { c.repo.round14Once() }
        val nwOn2 = netWorth()
        val allOn = io { c.db.accounts().all() }.filter { a -> cards.any { it.id == a.id } }.all { it.includeInNetWorth }
        val countsAfter = io { tableCounts() }
        val settingsAfter = settingsMap()
        io { c.db.accounts().update(c.db.accounts().get(ids.au)!!.copy(includeInNetWorth = false)) }
        val again = io { c.repo.round14Once() }
        val auStays = io { c.db.accounts().get(ids.au) }?.includeInNetWorth == false
        item("R14-1g", "Updating brings ${cards.size} switched-off cards into net worth, taking ${rs(dues)} owed off it; switching one off afterwards stays off",
            switched == cards.size && allOn && nwOn2 == nwOff2 - dues && again == 0 && auStays,
            "switched=$switched allOn=$allOn nw $nwOff2→$nwOn2 dues=$dues again=$again auStays=$auStays", picture = false)
        item("R14-3a", "The update changes nothing else: every table keeps its rows, every transaction is the same, and the only new setting is the update's own mark",
            countsAfter.filterKeys { it != "setting" } == countsBefore.filterKeys { it != "setting" } && io { c.db.txns().all() } == txnsBefore &&
                (settingsAfter - Settings.R14_CARDS_ON) == settingsBefore && settingsAfter.containsKey(Settings.R14_CARDS_ON),
            "counts $countsBefore → $countsAfter settings+=${settingsAfter.keys - settingsBefore.keys}", picture = false)
        io { c.db.accounts().update(c.db.accounts().get(ids.au)!!.copy(includeInNetWorth = true)) }

        // ===================== History before a first balance (R14-2a, R14-2b, R14-2c) =====================
        val old = io { c.repo.saveAccount(app.trackit.data.AccountEntity(name = "Sample old bank 9999", bank = "Sample Bank", kind = app.trackit.core.model.AccountKind.BANK, last4 = "9999")) }
        for (m in 1..6L) {
            income(60_000_00, old, today.minusMonths(m).withDayOfMonth(1).atTime(10, 0))
            move(25_000_00, ids.sbi, old, today.minusMonths(m).withDayOfMonth(3).atTime(10, 0), "Sample money in")
        }
        io { c.repo.setBalance(old, Money(1_80_000_00)) }
        val l = io { c.repo.ledger() }
        val key = LedgerBuild.accountKey(old)
        val sixAgo = c.clock.millis(today.minusMonths(6).atStartOfDay())
        val oldLines = l.lines(sixAgo, c.clock.millis(today.atStartOfDay()) - 1).filter { it.book == key }
        item("R14-2a", "A bank with six months of income and money in before its first balance stays at that balance back then: nothing worked back, no start below zero",
            l.value(key, sixAgo) == 1_80_000_00L && oldLines.isEmpty() && (0..6L).all { l.netWorth(c.clock.millis(today.minusMonths(it).atStartOfDay())) > 0 },
            "then=${l.value(key, sixAgo)} lines=${oldLines.size}", picture = false)
        show(Routes.WEALTH); waitTag("ledger_section", 8_000); settle(1_500)
        val note = textOf("history_from").orEmpty()
        val knownDay = l.knownFrom()?.let { c.clock.dateTime(it).toLocalDate() }
        val start = amountIn(textOf("ledger_start"))
        val firstDay = c.clock.dateTime(io { c.repo.firstDayMillis() }).toLocalDate()
        val wantStart = l.netWorth(c.clock.millis(firstDay.atStartOfDay()) - 1)
        shot("r14-history-from")
        item("R14-2b", "All time says from when bank balances are known (today, for the old bank), and starts from net worth with each account at its first known balance, never below zero",
            knownDay == today && note.startsWith("Bank balances are known from today") && start == wantStart && (start ?: 0L) > 0L,
            "known=$knownDay note=$note start=$start want=$wantStart")
        val grew = amountIn(textOf("wealth_grew"))
        val changes = amountIn(textOf("ledger_changes"))
        val end = amountIn(textOf("ledger_end"))
        item("R14-2c", "Grew is today's net worth less the start, and the ledger's changes add up to it exactly",
            grew != null && grew == changes && end == netWorth() && start != null && end - start == grew, "grew=$grew changes=$changes start=$start end=$end nw=${netWorth()}")

        // ===================== A holding entered later still counts from its entered value (R14-2d) =====================
        val types = io { c.db.wealth().types() }
        val grewBefore = grew
        val nwH0 = netWorth()
        io { c.repo.saveHolding(HoldingEntity(assetTypeId = types.first { it.name == "Mutual fund or SIP" }.id, name = "Sample new fund", investedPaise = 1_00_000_00), Money(1_00_000_00)) }
        show(Routes.WEALTH); waitTag("ledger_section", 8_000); settle(1_500)
        item("R14-2d", "A fund entered today at ${rs(1_00_000_00)} adds it to net worth as its starting value: Grew, Put in and Market stay as they were",
            netWorth() == nwH0 + 1_00_000_00L && amountIn(textOf("wealth_grew")) == grewBefore, "nw $nwH0→${netWorth()} grew $grewBefore→${textOf("wealth_grew")}")

        // ===================== A 0.1.114 backup restores and its cards come in (R14-3b) =====================
        io { cards.forEach { a -> c.db.accounts().update(c.db.accounts().get(a.id)!!.copy(includeInNetWorth = false)) } }
        val sdb = c.db.openHelper.writableDatabase
        val json = JSONObject(String(DbSnapshot.dump(sdb), Charsets.UTF_8))
        val tables = json.getJSONObject("tables")
        // A 0.1.114 backup has no mark that its cards were brought in.
        val st = tables.getJSONArray("setting")
        val kept = org.json.JSONArray()
        for (i in 0 until st.length()) st.getJSONObject(i).let { if (it.optString("key") != Settings.R14_CARDS_ON) kept.put(it) }
        tables.put("setting", kept)
        json.put("schema", 7)
        val counts = tables.keys().asSequence().toList().associateWith { tables.getJSONArray(it).length() }
        val txBefore = io { c.db.txns().all() }.map { it.id to it.amountPaise }.sortedBy { it.first }
        val pin = "4826"
        val zip = BackupZip.make(json.toString().toByteArray(Charsets.UTF_8), Manifest(BackupZip.APP, "0.1.114", 7, "2026-12-26T20:30", counts), pin)
        io { c.db.clearAllTables() }
        val err = runCatching { io { BackupManager(tapp, c).restore(zip, pin) } }.exceptionOrNull()
        val restoredCounts = io { tableCounts() }
        val cardsOn = io { c.db.accounts().all() }.filter { a -> cards.any { it.id == a.id } }.all { it.includeInNetWorth }
        item("R14-3b", "A 0.1.114 backup restores with every table's rows and every transaction, and its cards are brought into net worth as on update",
            err == null && cardsOn && io { c.db.txns().all() }.map { it.id to it.amountPaise }.sortedBy { it.first } == txBefore &&
                restoredCounts.filterKeys { it != "setting" } == counts.filterKeys { it != "setting" } && settingsMap().containsKey(Settings.R14_CARDS_ON),
            "err=$err cardsOn=$cardsOn counts=$counts restored=$restoredCounts", picture = false)

        finish("r14-report")
    }
}

/** The first day of last month, the line before which card spends are taken as paid (R11-12a). */
private object YearMonthStart { fun lastMonth(d: LocalDate): LocalDate = d.withDayOfMonth(1).minusMonths(1) }
