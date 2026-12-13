package app.trackit.layout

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
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.trackit.TrackitApp
import app.trackit.core.balance.BalanceChecks
import app.trackit.core.format.Rupees
import app.trackit.core.model.AccountKind
import app.trackit.core.model.CategoryKind
import app.trackit.core.model.Money
import app.trackit.core.model.TxnSource
import app.trackit.core.model.TxnType
import app.trackit.core.period.Period
import app.trackit.data.AccountEntity
import app.trackit.data.TxnEntity
import app.trackit.data.balanceCheckFor
import app.trackit.data.markBalanceAsk
import app.trackit.ui.component.Tags
import app.trackit.ui.nav.TrackitNav
import app.trackit.ui.screen.BalanceIntents
import app.trackit.ui.screen.Routes
import app.trackit.ui.theme.TrackitTheme
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.time.LocalDate
import java.time.YearMonth

/**
 * Round 6 on the phone (docs/CHANGELOG.md, round 6). Each item gets PASS or FAIL under TrackitR6 and in r6-report.txt.
 * Only made-up data is used, spread over eight months, so month bars before the period's start are tested too.
 */
@RunWith(AndroidJUnit4::class)
class Round6Test {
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
            report.appendLine(line); failures += line; Log.e("TrackitR6", line, e)
        }
    }

    private fun show(route: String) {
        rule.runOnUiThread { screen.value = { TrackitNav(c, route) }; generation.intValue++ }
        settle(2_200)
    }

    private fun shot(name: String) {
        ins.waitForIdleSync(); Thread.sleep(300)
        sh("mkdir -p /sdcard/Download/trackit-shots")
        sh("screencap -p /sdcard/Download/trackit-shots/r6-$name.png")
    }

    private fun item(id: String, what: String, ok: Boolean, detail: String = "") {
        current = "$id $what"
        val line = (if (ok) "PASS" else "FAIL") + " $id $what" + if (!ok && detail.isNotEmpty()) " · $detail" else ""
        report.appendLine(line)
        if (ok) Log.i("TrackitR6", line) else { Log.e("TrackitR6", line); failures += line }
        shot(id.lowercase().replace(' ', '-') + "-" + what.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-').take(40))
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

    private fun tagStarts(prefix: String) = SemanticsMatcher("tag starts with $prefix") { n ->
        n.config.getOrNull(SemanticsProperties.TestTag)?.startsWith(prefix) == true
    }

    /** Taps the [index]th child of the chart tagged [chart] whose tag starts with [prefix] (bar_ or hbar_). */
    private fun tapIn(chart: String, prefix: String, index: Int = 0): Boolean = runCatching {
        val nodes = rule.onAllNodes(tagStarts(prefix) and hasAnyAncestor(hasTestTag(chart)), useUnmergedTree = true)
        val n = nodes.fetchSemanticsNodes().size
        if (n == 0) return false
        nodes[index.coerceIn(0, n - 1)].apply { runCatching { performScrollTo() } }.performClick(); settle(900); true
    }.getOrDefault(false)

    private fun countIn(chart: String, prefix: String) =
        rule.onAllNodes(tagStarts(prefix) and hasAnyAncestor(hasTestTag(chart)), useUnmergedTree = true).fetchSemanticsNodes().size

    private fun scrollTo(tag: String) = runCatching { rule.onAllNodes(hasTestTag(tag), useUnmergedTree = true)[0].performScrollTo(); settle(400) }

    private fun pickPeriod(label: String) {
        tap(tag = "period_button"); tap(text = label); tap(text = "Apply"); settle(800)
    }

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
        Log.i("TrackitR6", "$name done: ${failures.size} failed")
        assertTrue("Round 6 items failed:\n" + failures.joinToString("\n"), failures.isEmpty())
    }


    @Test fun round6Items() {
        val ids = SampleData.seed(c)
        val today = LocalDate.now()
        val cur = YearMonth.from(today)
        val cats = runBlocking { c.db.categories().all() }
        fun catId(n: String) = cats.first { it.name == n && it.kind == CategoryKind.SPEND }.id
        val travel = catId("Travel")
        val health = catId("Health")
        val rentCat = cats.firstOrNull { it.name == "Rent" && it.kind == CategoryKind.SPEND }?.id
        // A subscription paid once in each of the three months before, and not yet this month (R6-2).
        runBlocking {
            val now = System.currentTimeMillis()
            for (m in 1L..3L) {
                val d = cur.minusMonths(m).atDay(5)
                c.db.txns().insert(TxnEntity(type = TxnType.EXPENSE, amountPaise = 1_500_00, atMillis = c.clock.millis(d.atTime(7, 30)), payee = "Gym", accountId = ids.card, categoryId = health, countsInCap = true, source = TxnSource.IMPORT, createdAt = now, updatedAt = now))
            }
        }
        start()
        val txAll = runBlocking { c.db.txns().all() }
        fun inMonth(cat: Long, m: YearMonth) = txAll.filter { (it.categoryId ?: 0L) == cat && !it.type.isMove && YearMonth.from(c.clock.dateTime(it.atMillis)) == m }
        fun net(l: List<TxnEntity>) = l.sumOf { when (it.type) { TxnType.EXPENSE -> it.amountPaise; TxnType.REFUND -> -it.amountPaise; else -> 0L } }

        // ---- R6-1: his own path. Spends ring → Month by month → last month → Travel → an earlier month's bar ----
        show(Routes.months(cur.minusMonths(1)))
        waitTag("months_card")
        tap(text = "Travel")
        val opened = waitTag("drill_bars")
        val early = cur.minusMonths(5)
        tap(tag = "bar_$early")
        val e = inMonth(travel, early)
        val tot = textOf("drill_total").orEmpty()
        item("R6-1", "Travel, an earlier month's bar from the month view lists that month", opened && e.isNotEmpty() && tot == rs(net(e)) && waitHas(if (e.size == 1) "1 spend" else "${e.size} spends", 3_000) && count("drill_rows") > 0,
            "opened=$opened bar=$early expected=${rs(net(e))}/${e.size} shown=$tot · ${seen()}")

        // ---- R6-1: every bar of three categories, from a one-month period, matches the database ----
        for ((name, cat) in listOf("Food and dining" to ids.food, "Shopping" to ids.shop, "Travel" to travel)) {
            show(Routes.drill("cat", cat, Period.Month(cur.minusMonths(1))))
            waitTag("drill_bars")
            val bad = mutableListOf<String>()
            var checked = 0
            for (k in 6L downTo 1L) {
                val m = cur.minusMonths(k)
                if (count("bar_$m") == 0) { bad += "$m no bar"; continue }
                tap(tag = "bar_$m")
                val l = inMonth(cat, m)
                val shownTotal = textOf("drill_total").orEmpty()
                val words = if (l.size == 1) "1 spend" else "${l.size} spends"
                val rowsOk = if (l.isEmpty()) has("Nothing here in this period.") else count("drill_rows") > 0
                if (shownTotal != rs(net(l)) || !has(words) || !rowsOk) bad += "$m bar=${rs(net(l))}/${l.size} shown=$shownTotal rows=$rowsOk"
                if (l.isNotEmpty()) checked++
            }
            item("R6-1", "$name: each of 6 month bars lists that month, total equals the bar", bad.isEmpty() && checked >= 5, "checked=$checked ${bad.joinToString("; ")}")
        }

        // ---- R6-2: Insights holds this month against the usual without stretching it ----
        show(Routes.INSIGHTS)
        waitTag("ins_trends", 8_000)
        val rentLine = rentCat?.let { textOf("hbar_$it") }.orEmpty()
        item("R6-2", "Rent paid on the 1st is not shown as up", rentCat != null && rentLine.isNotEmpty() && !rentLine.contains("Up "), "rent=$rentLine")
        val gymLine = textOf("hbar_$health").orEmpty()
        item("R6-2", "A subscription not paid yet says so, not down 100%", gymLine.contains("Not paid yet"), "health=$gymLine")
        val paceText = textOf("ins_pace").orEmpty()
        val projected = Regex("ends near ₹([0-9,]+)").find(paceText)?.groupValues?.get(1)?.replace(",", "")?.toLongOrNull()?.times(100)
        val startMs = c.clock.millis(cur.atDay(1).atStartOfDay())
        val spentNow = txAll.filter { it.atMillis >= startMs && !it.type.isMove }.sumOf { when (it.type) { TxnType.EXPENSE -> it.amountPaise; TxnType.REFUND -> -it.amountPaise; else -> 0L } }
        val naive = if (today.dayOfMonth < cur.lengthOfMonth()) spentNow * cur.lengthOfMonth() / today.dayOfMonth else spentNow
        item("R6-2", "Month end is not this month stretched", projected != null && (today.dayOfMonth == cur.lengthOfMonth() || projected < naive), "pace=$paceText naive=${rs(naive)}")

        // ---- R6-3: the + button steps aside while scrolling down and never covers the last line ----
        val scroller = SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)
        val atTop = count(Tags.FAB) > 0
        runCatching { rule.onAllNodes(scroller, useUnmergedTree = true)[0].performTouchInput { swipeUp(startY = bottom * 0.7f, endY = bottom * 0.45f) } }
        settle(900)
        val hidden = count(Tags.FAB) == 0
        var guard = 0
        while (guard++ < 25) {
            val r = rule.onAllNodes(scroller, useUnmergedTree = true).fetchSemanticsNodes().firstOrNull()?.config?.getOrNull(SemanticsProperties.VerticalScrollAxisRange) ?: break
            if (r.value() >= r.maxValue() - 1f) break
            runCatching { rule.onAllNodes(scroller, useUnmergedTree = true)[0].performTouchInput { swipeUp() } }
            settle(500)
        }
        settle(900)
        val fab = rule.onAllNodes(hasTestTag(Tags.FAB), useUnmergedTree = true).fetchSemanticsNodes().firstOrNull()
        val covered = fab?.let { f ->
            val fb = f.boundsInWindow
            val hits = mutableListOf<String>()
            fun walk(n: SemanticsNode) {
                val t = n.config.getOrNull(SemanticsProperties.Text)
                if (t != null && n.id != f.id) { val b = n.boundsInWindow; if (b.width > 0 && b.height > 0 && b.overlaps(fb)) hits += t.joinToString(" ").take(40) }
                n.children.forEach(::walk)
            }
            rule.onAllNodes(isRoot(), useUnmergedTree = true).fetchSemanticsNodes().forEach(::walk)
            hits
        }
        item("R6-3", "Insights: + shows at the top, hides while scrolling down", atTop && hidden, "top=$atTop hiddenAfterScroll=$hidden")
        item("R6-3", "Insights: at the end the + is back and covers no text", fab != null && covered.isNullOrEmpty(), "fab=${fab != null} covered=$covered")

        // ---- R6-4: ask the bank for the balance ----
        val sbiCheck = BalanceChecks.forBank("SBI")
        val sms = sbiCheck?.let { BalanceIntents.of(it) }
        item("R6-4", "SBI opens Messages with BAL filled in", sms != null && sms.action == Intent.ACTION_SENDTO && sms.data?.scheme == "smsto" && sms.data?.schemeSpecificPart == "+919223766666" && sms.getStringExtra("sms_body") == "BAL", "intent=$sms body=${sms?.getStringExtra("sms_body")}")
        val dial = BalanceChecks.forBank("KOTAK")?.let { BalanceIntents.of(it) }
        item("R6-4", "Kotak opens the dialer with its missed-call number", dial != null && dial.action == Intent.ACTION_DIAL && dial.data?.schemeSpecificPart == "18002707300", "intent=$dial")

        val (union, sbi2) = runBlocking {
            c.repo.saveAccount(AccountEntity(name = "Union 5120", bank = "UNION", kind = AccountKind.BANK, last4 = "5120", balancePaise = null)) to
                c.repo.saveAccount(AccountEntity(name = "SBI 4401", bank = "SBI", kind = AccountKind.BANK, last4 = "4401", balancePaise = null))
        }
        show(Routes.WEALTH)
        waitTag("balance_ask_${ids.sbi}")
        item("R6-4", "Savings accounts have the ask button, cards don't", count("balance_ask_${ids.sbi}") > 0 && count("balance_ask_${ids.rent}") > 0 && count("balance_ask_${ids.card}") == 0, seen())
        settle(1_500)
        tap(tag = "balance_ask_${ids.sbi}")
        if (!waitTag("balance_sheet", 3_000)) { scrollTo("balance_ask_${ids.sbi}"); tap(tag = "balance_ask_${ids.sbi}") }
        val sheet = waitTag("balance_sheet") && waitTag("balance_how")
        val how = textOf("balance_how").orEmpty()
        item("R6-4", "SBI sheet says what is sent and to which number", sheet && "\"BAL\"" in how && "+919223766666" in how && has("registered with SBI"), "how=$how · ${seen()}")
        show(Routes.WEALTH)
        waitTag("balance_ask_$union")
        tap(tag = "balance_ask_$union")
        val setup = waitTag("balance_setup")
        val fields = rule.onAllNodes(hasSetTextAction() and hasAnyAncestor(hasTestTag("balance_sheet")), useUnmergedTree = true)
        runCatching { fields[0].performTextInput("1800 0000 111"); fields[1].performTextInput("BALANCE") }
        settle(600)
        tap(text = "Save")
        val saved = runBlocking { c.repo.balanceCheckFor(union) }
        item("R6-4", "Union Bank: no number is made up, he types it once and it is kept", setup && saved.first?.number == "18000000111" && saved.first?.text == "BALANCE" && saved.second, "setup=$setup saved=${saved.first?.encode()} own=${saved.second}")

        // The bank's reply updates the right account.
        val cardBefore = runBlocking { c.db.accounts().all().first { it.id == ids.card }.balancePaise }
        runBlocking {
            c.repo.markBalanceAsk(sbi2)
            val asked = System.currentTimeMillis()
            c.sms.ingest("VM-SBIINB", "Dear Customer, your A/c balance is Rs 1,234.00 as on ${today}. -SBI", asked + 5_000)
            c.sms.ingest("VM-SBIINB", "Dear Customer, Available balance in A/c XX6630 as on $today is Rs 8,500.25. -SBI", asked + 10_000)
        }
        val accts = runBlocking { c.db.accounts().all() }
        val b1 = accts.first { it.id == ids.sbi }.balancePaise
        val b2 = accts.first { it.id == sbi2 }.balancePaise
        item("R6-4", "A reply with the last digits updates that account", b1 == 8_500_25L, "sbi6630=$b1")
        item("R6-4", "A reply with no digits updates the account just asked about", b2 == 1_234_00L, "sbi4401=$b2")
        item("R6-4", "A card's balance is untouched", accts.first { it.id == ids.card }.balancePaise == cardBefore, "card=${accts.first { it.id == ids.card }.balancePaise} was=$cardBefore")
        show(Routes.WEALTH); waitTag("net-worth")
        item("R6-4", "Wealth shows the new SBI balance", waitHas(rs(8_500_25L)), seen())

        finish("r6-report")
    }
}
