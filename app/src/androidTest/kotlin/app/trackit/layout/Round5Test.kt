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
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.documentfile.provider.DocumentFile
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.work.WorkInfo
import androidx.work.WorkManager
import app.trackit.TrackitApp
import app.trackit.backup.BackupFolder
import app.trackit.backup.BackupManager
import app.trackit.core.backup.BackupException
import app.trackit.core.backup.DailyBackups
import app.trackit.core.format.Rupees
import app.trackit.core.model.Money
import app.trackit.core.model.TxnSource
import app.trackit.core.model.TxnType
import app.trackit.core.moves.MoveItem
import app.trackit.core.moves.Moves
import app.trackit.data.Settings
import app.trackit.data.TxnEntity
import app.trackit.ui.nav.TrackitNav
import app.trackit.ui.screen.Routes
import app.trackit.ui.theme.TrackitTheme
import app.trackit.work.BackupWorker
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream
import java.io.File
import java.time.LocalDate
import java.time.YearMonth
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Round 5 on the phone (docs/CHANGELOG.md, round 5). Each item gets PASS or FAIL under TrackitR5 and in r5-report.txt.
 * Only made-up data is used. The backup round trip runs twice: once here on the same phone after wiping it, and once
 * on a truly fresh install ([freshInstallRestore], run by the workflow after the app is uninstalled and installed again).
 */
@RunWith(AndroidJUnit4::class)
class Round5Test {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val tapp = ApplicationProvider.getApplicationContext<TrackitApp>()
    private val c get() = tapp.container
    private val ins = InstrumentationRegistry.getInstrumentation()
    private val screen = mutableStateOf<(@Composable () -> Unit)?>(null)
    private val generation = mutableIntStateOf(0)
    private val report = StringBuilder()
    private val failures = mutableListOf<String>()
    private var current = "start"
    private val pin = "2580"
    private val outDir = "/sdcard/Download/trackit-r5"

    private fun sh(cmd: String): String {
        val pfd = ins.uiAutomation.executeShellCommand(cmd)
        return ParcelFileDescriptor.AutoCloseInputStream(pfd).bufferedReader().use { it.readText() }
    }
    private fun shBytes(cmd: String): ByteArray {
        val pfd = ins.uiAutomation.executeShellCommand(cmd)
        return ParcelFileDescriptor.AutoCloseInputStream(pfd).use { it.readBytes() }
    }

    private fun settle(ms: Long = 1_200) {
        runCatching { rule.waitForIdle(); Thread.sleep(ms); rule.waitForIdle() }.onFailure { e ->
            val line = "FAIL error after \"$current\": ${e.javaClass.simpleName}: ${e.message?.take(200)}"
            report.appendLine(line); failures += line; Log.e("TrackitR5", line, e)
        }
    }

    private fun show(route: String) {
        rule.runOnUiThread { screen.value = { TrackitNav(c, route) }; generation.intValue++ }
        settle(2_200)
    }

    private fun shot(name: String) {
        ins.waitForIdleSync(); Thread.sleep(300)
        sh("mkdir -p /sdcard/Download/trackit-shots")
        sh("screencap -p /sdcard/Download/trackit-shots/r5-$name.png")
    }

    private fun item(id: String, what: String, ok: Boolean, detail: String = "") {
        current = "$id $what"
        val line = (if (ok) "PASS" else "FAIL") + " $id $what" + if (!ok && detail.isNotEmpty()) " · $detail" else ""
        report.appendLine(line)
        if (ok) Log.i("TrackitR5", line) else { Log.e("TrackitR5", line); failures += line }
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

    /** What a backup must bring back: every table's row count, money totals, and every setting except this phone's own backup ones. */
    private fun fingerprint(): Map<String, String> = runBlocking {
        val db = c.db.openHelper.writableDatabase
        val out = sortedMapOf<String, String>()
        val tables = db.query("SELECT name FROM sqlite_master WHERE type = 'table' AND name NOT LIKE 'sqlite_%' AND name NOT IN ('android_metadata', 'room_master_table') ORDER BY name").use { cur ->
            buildList { while (cur.moveToNext()) add(cur.getString(0)) }
        }
        // This phone's own backup settings (time, folder, status) stay as they were on a restore, so they are not compared.
        for (t in tables) out["rows.$t"] = db.query(if (t == "setting") "SELECT COUNT(*) FROM `setting` WHERE `key` NOT LIKE 'backup\\_%' ESCAPE '\\' AND `key` <> 'r14_cards_on'" else "SELECT COUNT(*) FROM `$t`").use { it.moveToFirst(); it.getLong(0).toString() }
        out["sum.txns"] = db.query("SELECT COALESCE(SUM(amountPaise), 0) || '/' || COUNT(DISTINCT payee) FROM txn").use { it.moveToFirst(); it.getString(0) }
        // R14-1g: a restore of a backup without the round 14 mark adds it; the mark is the update's own, not the owner's.
        c.db.settings().all().filter { !it.key.startsWith("backup_") && it.key != app.trackit.data.Settings.R14_CARDS_ON }.forEach { out["set.${it.key}"] = it.value.replace("\n", "\\n").replace("\t", "\\t") }
        out
    }

    private fun diff(a: Map<String, String>, b: Map<String, String>): String =
        (a.keys + b.keys).toSortedSet().filter { a[it] != b[it] }.take(12).joinToString("; ") { "$it ${a[it]}→${b[it]}" }

    /** The three screen figures compared before and after a restore. */
    private fun screenFigures(): Map<String, String> {
        val out = sortedMapOf<String, String>()
        show(Routes.SPENDS); waitHas("Came in"); pickPeriod("All time")
        out["spends.spent"] = textOf("total-Spent").orEmpty()
        out["spends.camein"] = textOf("total-Came in").orEmpty()
        show(Routes.WEALTH); waitTag("net-worth")
        out["wealth.networth"] = textOf("net-worth").orEmpty()
        return out
    }

    /** About 16 months of everyday spending at the scale of a real phone: roughly 2,400 more rows at all times of day. */
    private fun bulkSeed(ids: SampleData.Ids) = runBlocking {
        val cats = c.db.categories().all().filter { it.kind == app.trackit.core.model.CategoryKind.SPEND }
        val payees = listOf("Sample Grocer", "Corner Cafe", "City Metro", "Fuel Station", "Pharmacy Plus", "Book Nook", "Fresh Mart", "Cinema Hall", "Bakery Lane", "Auto Rides", "Water Supply", "Gift Shop")
        val now = System.currentTimeMillis()
        val today = LocalDate.now()
        val rows = ArrayList<TxnEntity>()
        var n = 0
        for (d in 0L until 480L) {
            val day = today.minusDays(d)
            for (k in 0 until 5) {
                n++
                val at = day.atTime((7 + (n * 5) % 16), (n * 7) % 60)
                if (at.isAfter(java.time.LocalDateTime.now())) continue
                rows += TxnEntity(type = TxnType.EXPENSE, amountPaise = (40 + (n * 37) % 900) * 100L, atMillis = c.clock.millis(at),
                    payee = payees[n % payees.size], accountId = if (n % 3 == 0) ids.card else ids.icici, categoryId = cats[n % cats.size].id,
                    source = TxnSource.IMPORT, createdAt = now, updatedAt = now)
            }
        }
        c.db.runInTransaction { rows.forEach { c.db.txns().insert(it) } }
        rows.size
    }

    private fun clearVaultPin() {
        tapp.getSharedPreferences("trackit_vault", android.content.Context.MODE_PRIVATE).edit().remove("backup_pin").commit()
    }

    /** Zips a folder the way a person does on a computer: every file under it, with its path. */
    private fun zipFolder(dir: File): ByteArray {
        val bos = ByteArrayOutputStream()
        ZipOutputStream(bos).use { z ->
            dir.walkTopDown().filter { it.isFile }.forEach { f ->
                z.putNextEntry(ZipEntry(dir.name + "/" + f.relativeTo(dir).path)); z.write(f.readBytes()); z.closeEntry()
            }
        }
        return bos.toByteArray()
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
        Log.i("TrackitR5", "$name done: ${failures.size} failed")
        assertTrue("Round 5 items failed:\n" + failures.joinToString("\n"), failures.isEmpty())
    }

    @Test fun round5Items() {
        val ids = SampleData.seed(c)
        val today = LocalDate.now()
        val month = YearMonth.from(today)
        start()

        // ---- R5-3: a move seen from both accounts counts once; salary not in yet; left of the budget ----
        runBlocking {
            val now = System.currentTimeMillis()
            val at = c.clock.millis(today.atTime(8, 15).let { if (it.isAfter(java.time.LocalDateTime.now())) java.time.LocalDateTime.now().minusMinutes(10) else it })
            c.db.txns().insert(TxnEntity(type = TxnType.TRANSFER, amountPaise = 50_000_00, atMillis = at, payee = "To SBI", accountId = ids.axis, toAccountId = null, categoryId = null, countsInCap = false, source = TxnSource.IMPORT, createdAt = now, updatedAt = now))
            c.db.txns().insert(TxnEntity(type = TxnType.TRANSFER, amountPaise = 50_000_00, atMillis = at + 60_000, payee = "From Axis", accountId = null, toAccountId = ids.sbi, categoryId = null, countsInCap = false, source = TxnSource.IMPORT, createdAt = now, updatedAt = now))
            // Salary not in yet this month.
            val start = c.clock.millis(today.withDayOfMonth(1).atStartOfDay())
            c.db.txns().all().filter { it.type == TxnType.INCOME && it.atMillis >= start }.forEach { c.db.txns().delete(it.id) }
        }
        val txAll = runBlocking { c.db.txns().all() }
        val startMs = c.clock.millis(today.withDayOfMonth(1).atStartOfDay())
        val moves = txAll.filter { it.atMillis >= startMs && it.type.isMove }
        val once = Moves.summarise(moves.map { MoveItem(it.id, c.clock.dateTime(it.atMillis).toLocalDate(), it.type, Money(it.amountPaise), it.accountId, it.toAccountId) }).total.paise
        val naive = moves.sumOf { it.amountPaise }
        show(Routes.SPENDS); waitHas("Came in"); pickPeriod("This month")
        val movedLine = textOf("moved_line").orEmpty()
        item("R5-3", "Moved total counts a two-sided move once", once < naive && rs(once) in movedLine && rs(naive) !in movedLine, "once=${rs(once)} naive=${rs(naive)} shown=$movedLine")
        item("R5-3", "Salary not in yet is said in words", waitTag("salary_pending") && has("Salary not in yet"), seen())
        item("R5-3", "Left is against the monthly budget", textOf("left_of").orEmpty().contains("35"), "left_of=${textOf("left_of")}")
        tap(tag = "moved_line")
        item("R5-3", "Tapping the moved line shows what it is made of", waitTag("moves_split"), seen())

        // ---- R5-2: the ring opens month by month; a month can be picked ----
        show(Routes.SPENDS); waitHas("Came in")
        tap(tag = "total-Spent")
        val monthsOpen = waitTag("months_card") && waitTag("months_bars")
        val bars = countIn("months_bars", "bar_")
        val prev = month.minusMonths(1).toString()
        val before = textOf("months_total").orEmpty()
        tap(tag = "bar_$prev")
        val after = textOf("months_total").orEmpty()
        val prevSpent = txAll.filter { YearMonth.from(c.clock.dateTime(it.atMillis)) == month.minusMonths(1) }.let { l ->
            l.filter { it.type == TxnType.EXPENSE }.sumOf { it.amountPaise } - l.filter { it.type == TxnType.REFUND }.sumOf { it.amountPaise } }
        item("R5-2", "Spends ring opens month by month with a bar per month", monthsOpen && bars >= 6, "open=$monthsOpen bars=$bars · ${seen()}")
        item("R5-2", "Tapping last month's bar shows last month", after != before && rs(prevSpent).substringBefore('.') in after, "before=$before after=$after expected=${rs(prevSpent)}")
        tap(text = "Transactions")
        item("R5-2", "The picked month lists its transactions", waitTag("months_rows"), seen())

        // ---- R5-1: category bars can be tapped and show amounts ----
        show(Routes.SPENDS); waitHas("Came in"); pickPeriod("All time")
        show(Routes.drill("cat", ids.food, app.trackit.core.period.Period.AllTime))
        val drillBars = waitTag("drill_bars") && countIn("drill_bars", "bar_") >= 3
        val total0 = textOf("drill_total").orEmpty()
        tapIn("drill_bars", "bar_", 1)
        val picked = waitTag("picked_line", 3_000)
        val total1 = textOf("drill_total").orEmpty()
        item("R5-1", "Category bars are tappable and show that month", drillBars && picked && total0 != total1 && has("Showing "), "bars=$drillBars picked=$picked $total0 → $total1")
        tap(tag = "picked_clear")
        item("R5-1", "Clear goes back to the whole period", textOf("drill_total") == total0, "now=${textOf("drill_total")} was=$total0")

        // ---- R5-9: payee suggestions while typing; R5-11: trading hint ----
        show(Routes.add())
        waitTag("payee_field")
        runCatching { rule.onAllNodes(hasTestTag("payee_field"), useUnmergedTree = true)[0].performTextInput("Swi") }
        settle(900)
        val sugg = waitTag("payee_suggestions", 3_000) && has("Swiggy")
        tap(tag = "payee_suggestion")
        item("R5-9", "Typing a payee suggests ones used before, one tap fills it", sugg && textOf("payee_field") == "Swiggy" && count("payee_suggestions") == 0, "sugg=$sugg field=${textOf("payee_field")}")
        show(Routes.add())
        waitTag("payee_field")
        runCatching { rule.onAllNodes(hasTestTag("payee_field"), useUnmergedTree = true)[0].performTextInput("Trading") }
        settle(900)
        val hint = waitTag("invest_hint", 3_000)
        tap(tag = "make_transfer")
        item("R5-11", "Money to a trading account offers to be a transfer", hint && count("invest_hint") == 0, "hint=$hint · ${seen()}")

        // ---- R5-10: Insights, every chart tappable ----
        show(Routes.INSIGHTS)
        pickPeriod("Last 6 months")
        val sections = listOf("spent_each_month", "ins_budget", "ins_trends", "ins_week", "ins_daypart", "top_payees")
        val missing = sections.filter { scrollTo(it); !waitTag(it, 3_000) }
        item("R5-10", "Insights has months, budget pace, trends, weekdays, time of day and payees", missing.isEmpty(), "missing=$missing")
        scrollTo("ins_months")
        val m1 = tapIn("ins_months", "bar_", 2) && waitTag("picked_line", 3_000) && waitTag("ins_month_cats", 3_000)
        item("R5-10", "Tapping a month shows its spend and categories", m1, seen())
        scrollTo("ins_week_bars")
        val w1 = tapIn("ins_week_bars", "bar_", 5) && waitHas("spends on", 3_000)
        item("R5-10", "Tapping a weekday shows its total", w1, seen())
        scrollTo("ins_daypart_bars")
        val d1 = tapIn("ins_daypart_bars", "hbar_", 0) && waitHas("top payees", 3_000)
        item("R5-10", "Tapping a time of day shows its top payees", d1, seen())
        item("R5-10", "Budget pace says where the month is heading", (textOf("ins_pace") ?: "").isNotBlank(), "pace=${textOf("ins_pace")}")
        scrollTo("ins_payees")
        val p1 = tapIn("ins_payees", "hbar_", 0) && waitTag("search_total", 4_000)
        item("R5-10", "Tapping a top payee opens its spends", p1, seen())

        // ---- R5-6: PIN with an eye, mismatch said in words ----
        show(Routes.BACKUP)
        waitTag("pin_open")
        tap(tag = "pin_open")
        waitTag("pin_dialog")
        runCatching { rule.onAllNodes(hasTestTag("pin_1"), useUnmergedTree = true)[0].performTextInput("2580") }
        runCatching { rule.onAllNodes(hasTestTag("pin_2"), useUnmergedTree = true)[0].performTextInput("2581") }
        settle(400)
        val hidden = textOf("pin_1").orEmpty()
        tap(tag = "pin_1_eye")
        val shown = textOf("pin_1").orEmpty()
        item("R5-6", "The PIN eye shows what was typed", "2580" !in hidden && shown.contains("2580"), "hidden=$hidden shown=$shown")
        tap(tag = "pin_save")
        item("R5-6", "Two different PINs are refused in words", waitTag("pin_problem", 3_000) && has("not the same"), seen())
        // Start again with the same digits twice.
        tap(text = "Cancel")
        tap(tag = "pin_open"); waitTag("pin_dialog")
        runCatching { rule.onAllNodes(hasTestTag("pin_1"), useUnmergedTree = true)[0].performTextInput(pin) }
        runCatching { rule.onAllNodes(hasTestTag("pin_2"), useUnmergedTree = true)[0].performTextInput(pin) }
        tap(tag = "pin_save")
        val bm = BackupManager(tapp, c)
        item("R5-6", "The same PIN twice is saved", count("pin_dialog") == 0 && bm.hasPin && c.vault.backupPin() == pin && textOf("pin_state") == "PIN set", "dialog=${count("pin_dialog")} has=${bm.hasPin} state=${textOf("pin_state")}")

        // ---- R5-5: Drive without Google setup says so and stays off ----
        val saysSetup = has("one-time Google setup") && !has("Choose")
        // Asking Google straight away, not through the screen, so a sign-in window cannot cover the test.
        val outcome = runCatching { kotlinx.coroutines.runBlocking(kotlinx.coroutines.Dispatchers.IO) { app.trackit.backup.DriveAuth.authorize(tapp) } }
        val words = outcome.exceptionOrNull()?.let { app.trackit.backup.DriveAuth.words(it) }
        val driveOk = saysSetup && (words == app.trackit.backup.DriveAuth.SETUP_NEEDED || words?.startsWith("No internet") == true || outcome.getOrNull() is app.trackit.backup.DriveAuth.Outcome.NeedsUser)
        item("R5-5", "Drive says it needs the one-time Google setup instead of Choose", driveOk, "says=$saysSetup outcome=${outcome.getOrNull() ?: outcome.exceptionOrNull()} words=$words")

        // ---- R5-7: the daily backup is planned at the chosen time, with catch-up and a network rule for Drive ----
        runBlocking {
            c.repo.putSetting(Settings.BACKUP_ON, "1")
            c.repo.putSetting(Settings.BACKUP_TIME, "21:30")
            c.repo.putSetting(Settings.BACKUP_TO_FOLDER, "1")
            // The daily job is only planned when there is somewhere to put the backup.
            c.repo.putSetting(Settings.BACKUP_FOLDER, android.net.Uri.fromFile(File(tapp.filesDir, "picked-folder")).toString())
            BackupWorker.schedule(tapp)
        }
        val wm = WorkManager.getInstance(tapp)
        val daily = wm.getWorkInfosForUniqueWork(BackupWorker.NAME).get().firstOrNull { it.state == WorkInfo.State.ENQUEUED }
        val delayOk = daily?.let { val due = it.nextScheduleTimeMillis; val want = BackupWorker.delayUntil(java.time.LocalDateTime.now(), java.time.LocalTime.of(21, 30)).toMillis(); kotlin.math.abs(due - System.currentTimeMillis() - want) < 10 * 60_000 } == true
        item("R5-7", "Daily backup is planned for the chosen time", daily != null && delayOk, "work=${daily?.state} next=${daily?.nextScheduleTimeMillis}")
        runBlocking {
            c.repo.putSetting(Settings.BACKUP_FOLDER, android.net.Uri.fromFile(File(tapp.filesDir, "picked-folder")).toString())
            c.repo.putSetting(Settings.BACKUP_LAST_OK, (System.currentTimeMillis() - 2 * 86_400_000L).toString())
            BackupWorker.catchUp(tapp)
        }
        val catch = wm.getWorkInfosForUniqueWork(BackupWorker.CATCH_UP).get()
        item("R5-7", "A missed day is caught up straight away", catch.isNotEmpty(), "catch=${catch.map { it.state }}")
        // Stop the real jobs so they do not run during the rest of the test.
        wm.cancelUniqueWork(BackupWorker.CATCH_UP).result.get(); wm.cancelUniqueWork(BackupWorker.NAME).result.get()
        runBlocking { c.repo.putSetting(Settings.BACKUP_ON, "0"); c.repo.putSetting(Settings.BACKUP_LAST_ERROR, null) }

        // ---- R5-4..R5-8: full backup to a folder, at real scale, then zip the folder and restore after wiping ----
        val extra = bulkSeed(ids)
        runBlocking {
            c.repo.putSetting(Settings.HIDE_WEALTH, "1")
            c.repo.putSetting(Settings.HIDE_TXNS, "1")
        }
        val rootDir = File(tapp.filesDir, "picked-folder").apply { deleteRecursively(); mkdirs() }
        val folder = BackupFolder(tapp, DocumentFile.fromFile(rootDir))
        val size = runBlocking { bm.backUpToFolder(folder) }
        val expectedPath = DailyBackups.path(today)
        val file = File(rootDir, expectedPath)
        val readme = File(rootDir, "${DailyBackups.ROOT}/README.txt")
        item("R5-4", "Backup goes to Track-it/backups/YYYY/MM/track-it-YYYY-MM-DD.zip", file.isFile && file.length() == size && readme.isFile && runBlocking { c.repo.setting(Settings.BACKUP_PATH) } == expectedPath,
            "files=${rootDir.walkTopDown().filter { it.isFile }.map { it.relativeTo(rootDir).path }.toList()}")
        val locked = runCatching { app.trackit.core.backup.BackupZip.open(file.readBytes(), null, 999) }.exceptionOrNull()
        item("R5-4", "The daily file is locked: opening without the PIN is refused", (locked as? BackupException)?.reason == BackupException.Reason.NEEDS_PIN, "got=$locked")
        // Older days for the keep rule: 45 days back, plus the middle of two older months.
        val old = listOf(today.minusDays(10), today.minusDays(40), today.minusMonths(3).withDayOfMonth(10), today.minusMonths(3).withDayOfMonth(20))
        old.forEach { folder.put(it, file.readBytes()) }
        val pruned = folder.prune(today)
        val kept = folder.list().map { it.day }
        val keepOk = today in kept && today.minusDays(10) in kept && today.minusDays(40) in kept &&
            today.minusMonths(3).withDayOfMonth(20) in kept && today.minusMonths(3).withDayOfMonth(10) !in kept
        item("R5-4", "Keeps 30 days, then the last backup of each month", keepOk && pruned >= 1, "kept=$kept pruned=$pruned")

        val beforeData = fingerprint()
        val beforeScreens = screenFigures()
        val folderZip = zipFolder(File(rootDir, DailyBackups.ROOT))
        // Wipe as a new phone would be: no data, no PIN.
        runBlocking { c.db.clearAllTables(); c.repo.memory.reset(); c.repo.seedIfEmpty() }
        clearVaultPin()
        val wrong = runCatching { runBlocking { bm.restore(folderZip, "1111") } }.exceptionOrNull()
        val none = runCatching { runBlocking { bm.restore(folderZip, null) } }.exceptionOrNull()
        val stillEmpty = runBlocking { c.db.txns().all().isEmpty() }
        item("R5-8", "Wrong or missing PIN is refused and changes nothing",
            (wrong as? BackupException)?.reason == BackupException.Reason.WRONG_PIN && (none as? BackupException)?.reason == BackupException.Reason.NEEDS_PIN && stillEmpty, "wrong=$wrong none=$none empty=$stillEmpty")
        val t0 = System.currentTimeMillis()
        val manifest = runBlocking { bm.restore(folderZip, pin) }
        val took = System.currentTimeMillis() - t0
        val afterData = fingerprint()
        item("R5-8", "Restoring the zipped folder brings every table back the same (${beforeData["rows.txn"]} transactions, ${extra} added for scale)",
            beforeData == afterData, diff(beforeData, afterData))
        item("R5-8", "The manifest counts match what was restored", manifest.counts["txn"]?.toString() == afterData["rows.txn"], "manifest=${manifest.counts["txn"]} rows=${afterData["rows.txn"]}")
        item("R5-8", "Restore takes the backup's PIN on a phone that had none", c.vault.backupPin() == pin, "")
        val afterScreens = screenFigures()
        item("R5-8", "Spends and Wealth show the same figures after restoring (${took / 1000}s)", beforeScreens == afterScreens && beforeScreens.values.all { it.isNotBlank() }, "before=$beforeScreens after=$afterScreens")

        // Leave the zipped folder and what it must restore to, for the fresh-install run.
        val local = File(tapp.getExternalFilesDir(null), "r5").apply { deleteRecursively(); mkdirs() }
        File(local, "folder.zip").writeBytes(folderZip)
        File(local, "expected.txt").writeText((beforeData + beforeScreens).entries.joinToString("\n") { "${it.key}\t${it.value}" })
        sh("rm -rf $outDir"); sh("mkdir -p $outDir")
        sh("cp ${local.absolutePath}/folder.zip $outDir/folder.zip")
        sh("cp ${local.absolutePath}/expected.txt $outDir/expected.txt")
        item("R5-8", "Backup left for the fresh-install restore", sh("ls -l $outDir").contains("folder.zip"), sh("ls -l $outDir"))
        finish("r5-report")
    }

    /** Runs only when the workflow asks for it, right after the app was uninstalled and installed again. */
    @Test fun freshInstallRestore() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("freshRestore") == "1")
        start()
        val zip = shBytes("cat $outDir/folder.zip")
        val expected = sh("cat $outDir/expected.txt").lines().filter { '\t' in it }.associate { it.substringBefore('\t') to it.substringAfter('\t') }
        val fresh = runBlocking { c.db.txns().all().isEmpty() } && !c.vault.hasBackupPin
        item("R5-8", "This is a fresh install: no transactions and no PIN", fresh && zip.size > 1000 && expected.isNotEmpty(), "zip=${zip.size} expected=${expected.size}")
        val bm = BackupManager(tapp, c)
        val wrong = runCatching { runBlocking { bm.restore(zip, "0000") } }.exceptionOrNull()
        item("R5-8", "Fresh phone: a wrong PIN is refused", (wrong as? BackupException)?.reason == BackupException.Reason.WRONG_PIN, "got=$wrong")
        runBlocking { bm.restore(zip, pin) }
        val data = fingerprint()
        val dataExpected = expected.filterKeys { !it.startsWith("spends.") && !it.startsWith("wealth.") }
        item("R5-8", "Fresh phone: every table, total and setting matches the old phone (${data["rows.txn"]} transactions)", data == dataExpected, diff(dataExpected, data))
        val screens = screenFigures()
        item("R5-8", "Fresh phone: Spends and Wealth show the same figures", screens == expected.filterKeys { it.startsWith("spends.") || it.startsWith("wealth.") }, "screens=$screens")
        show(Routes.BACKUP); waitTag("pin_state")
        item("R5-8", "Fresh phone: the backup PIN came with the restore", textOf("pin_state") == "PIN set", "state=${textOf("pin_state")}")
        finish("r5-fresh-report")
    }
}
