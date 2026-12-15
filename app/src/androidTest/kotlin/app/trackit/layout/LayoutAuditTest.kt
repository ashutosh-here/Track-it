package app.trackit.layout

import app.trackit.data.saveRestoreNeeds
import app.trackit.data.clearRestoreNeeds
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
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.text.TextLayoutResult
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.trackit.TrackitApp
import app.trackit.core.model.AccountKind
import app.trackit.core.model.Money
import app.trackit.core.model.TxnSource
import app.trackit.core.model.TxnType
import app.trackit.core.plan.MonthPlan
import app.trackit.data.AccountEntity
import app.trackit.data.HoldingEntity
import app.trackit.data.RecurringEntity
import app.trackit.data.RecurringKind
import app.trackit.data.Settings
import app.trackit.data.TagEntity
import app.trackit.data.TxnDraft
import app.trackit.data.backfillHistory
import app.trackit.data.addGoal
import app.trackit.data.recordSnapshot
import app.trackit.data.setBalance
import app.trackit.ui.component.Tags
import app.trackit.ui.nav.TrackitNav
import app.trackit.ui.screen.Routes
import app.trackit.ui.theme.TrackitTheme
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.time.LocalDate
import java.time.LocalTime
import kotlin.math.abs

/**
 * The round 3 layout check (R3-1, R3-3, R3-4, R3-10, R3-32), run once per screen size and font size. CI sets the
 * size with `wm density` and the font with `font_scale`, then passes the name as the `cfg` argument.
 *
 * On every screen and sheet it fails when: a button's label takes two lines or spills out of the button; any text is
 * cut off without an ellipsis or runs outside the thing you tap; a hero number takes two lines; a shape meant to be
 * square is not; the underline tabs are cut off; a word is split across two lines. All data is made-up sample data.
 */
@RunWith(AndroidJUnit4::class)
class LayoutAuditTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val tapp = ApplicationProvider.getApplicationContext<TrackitApp>()
    private val c get() = tapp.container
    private val ins = InstrumentationRegistry.getInstrumentation()
    private val cfg: String? = InstrumentationRegistry.getArguments().getString("cfg")
    private val today = LocalDate.now()
    private val problems = mutableListOf<String>()
    private val report = StringBuilder()
    private var shotN = 0
    private val screen = mutableStateOf<(@Composable () -> Unit)?>(null)
    private val generation = mutableIntStateOf(0)

    private fun sh(cmd: String): String {
        val pfd = ins.uiAutomation.executeShellCommand(cmd)
        return ParcelFileDescriptor.AutoCloseInputStream(pfd).bufferedReader().use { it.readText() }
    }

    private fun settle(ms: Long = 1_500) { rule.waitForIdle(); Thread.sleep(ms); rule.waitForIdle() }

    private fun show(route: String) {
        rule.runOnUiThread { screen.value = { TrackitNav(c, route) }; generation.intValue++ }
        settle(2_200)
    }

    private fun shot(name: String) {
        ins.waitForIdleSync(); Thread.sleep(300)
        sh("mkdir -p /sdcard/Download/trackit-shots")
        shotN++
        sh("screencap -p /sdcard/Download/trackit-shots/layout-$cfg-%02d-%s.png".format(shotN, name))
    }

    private fun tap(tag: String? = null, text: String? = null, desc: String? = null): Boolean = runCatching {
        val m = when { tag != null -> hasTestTag(tag); desc != null -> hasContentDescription(desc); else -> hasText(text!!) }
        val nodes = rule.onAllNodes(m, useUnmergedTree = true)
        if (nodes.fetchSemanticsNodes().isEmpty()) return false
        nodes[0].apply { runCatching { performScrollTo() } }.performClick(); settle(1_000); true
    }.getOrDefault(false)

    private fun back() { runCatching { ins.uiAutomation.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK) }; settle(900) }

    // ---------- the checks ----------

    private fun layoutOf(n: SemanticsNode): TextLayoutResult? {
        val a = n.config.getOrNull(SemanticsActions.GetTextLayoutResult) ?: return null
        val out = mutableListOf<TextLayoutResult>()
        return if (a.action?.invoke(out) == true) out.firstOrNull() else null
    }

    /** The node's own size and place, not cut by a scrolling list or the screen edge. */
    private fun real(n: SemanticsNode): Rect = Rect(n.positionInRoot, androidx.compose.ui.geometry.Size(n.size.width.toFloat(), n.size.height.toFloat()))
    private fun Rect.inside(o: Rect, slack: Float = 2f) = left >= o.left - slack && right <= o.right + slack && top >= o.top - slack && bottom <= o.bottom + slack

    private fun textOf(n: SemanticsNode) = n.config.getOrNull(SemanticsProperties.Text)?.joinToString(" ") { it.text } ?: ""
    private fun tagOf(n: SemanticsNode) = n.config.getOrNull(SemanticsProperties.TestTag)

    /** Walks every window's tree and records each problem found on [where]. */
    /** How many texts are on screen now, across windows. */
    private fun textCount(): Int = rule.onAllNodes(isRoot(), useUnmergedTree = true).fetchSemanticsNodes().sumOf { r ->
        fun count(n: SemanticsNode): Int = (if (n.config.getOrNull(SemanticsProperties.Text) != null) 1 else 0) + n.children.sumOf { count(it) }
        count(r)
    }

    /** Waits until the screen has loaded: some text, and the same count twice in a row. */
    private fun waitLoaded() {
        var last = -1
        val end = System.currentTimeMillis() + 15_000
        while (System.currentTimeMillis() < end) {
            rule.waitForIdle()
            val n = textCount()
            if (n > 3 && n == last) return
            last = n
            Thread.sleep(700)
        }
    }

    private fun audit(where: String) {
        waitLoaded()
        val found = mutableListOf<String>()
        var texts = 0; var squares = 0; var buttons = 0
        val roots = rule.onAllNodes(isRoot(), useUnmergedTree = true).fetchSemanticsNodes()
        for (root in roots) {
            val rootW = root.boundsInRoot.width
            fun walk(n: SemanticsNode, tappable: SemanticsNode?, scrollsSideways: Boolean, inButton: Boolean, inTabs: Boolean) {
                val tag = tagOf(n)
                val clickable = n.config.getOrNull(SemanticsActions.OnClick) != null
                val sideways = scrollsSideways || n.config.getOrNull(SemanticsProperties.HorizontalScrollAxisRange) != null
                val l = layoutOf(n)
                if (l != null) {
                    texts++
                    val t = textOf(n).take(40)
                    val b = real(n)
                    val lastEllipsis = l.lineCount > 0 && l.isLineEllipsized(l.lineCount - 1)
                    val isButtonLabel = tag == Tags.BUTTON || inButton
                    if (isButtonLabel) buttons++
                    if (isButtonLabel && l.lineCount > 1) found += "button label on ${l.lineCount} lines: \"$t\""
                    val widest = (0 until l.lineCount).maxOfOrNull { l.getLineRight(it) - l.getLineLeft(it) } ?: 0f
                    if (isButtonLabel && !lastEllipsis && widest > b.width + 3) found += "button label does not fit: \"$t\""
                    // A line that starts inside a word: "Subscriptio / ns".
                    val raw = l.layoutInput.text.text
                    for (li in 1 until l.lineCount) {
                        val st = l.getLineStart(li)
                        if (st in 1 until raw.length && raw[st - 1].isLetterOrDigit() && raw[st].isLetterOrDigit()) { found += "word split across lines: \"$t\""; break }
                    }
                    if (tag == Tags.HERO && l.lineCount > 1) found += "number on ${l.lineCount} lines: \"$t\""
                    if (inTabs && (l.lineCount > 1 || widest > b.width + 3 || (tappable != null && !b.inside(real(tappable))))) found += "tab cut off: \"$t\""
                    // Compared with the node's real size: the layout a semantics query returns can be
                    // rebuilt with other limits, so its own overflow flags are not reliable.
                    val tallest = if (l.lineCount > 0) l.getLineBottom(l.lineCount - 1) else 0f
                    if (b.width > 0 && widest > b.width + 3 && !lastEllipsis) found += "text wider than its space: \"$t\" (${widest.toInt()} in ${b.width.toInt()} px)"
                    if (b.height > 0 && tallest > b.height + 3 && !lastEllipsis) found += "text cut off at the bottom: \"$t\""
                    if (tappable != null && b.width > 0 && !b.inside(real(tappable))) found += "text runs outside what you tap: \"$t\""
                    if (!sideways && b.width > 0 && (b.right > rootW + 2 || b.left < -2)) found += "text runs off the screen: \"$t\""
                }
                if (tag == Tags.SQUARE) {
                    squares++
                    val b = real(n)
                    if (b.width > 0 && abs(b.width - b.height) > 2f) found += "shape not square: ${b.width.toInt()}x${b.height.toInt()} px"
                }
                for (ch in n.children) walk(ch, if (clickable) n else tappable, sideways, inButton || tag == Tags.BUTTON, inTabs || tag == Tags.TABS)
            }
            walk(root, null, false, false, false)
        }
        val unique = found.distinct()
        problems += unique.map { "[$cfg] $where: $it" }
        val line = (if (unique.isEmpty()) "PASS" else "FAIL") + " $where · $texts texts, $buttons button labels, $squares squares" +
            unique.joinToString("") { "\n    - $it" }
        report.appendLine(line)
        Log.i("TrackitLayout", "[$cfg] $line")
        shot(where)
    }

    // ---------- the run ----------

    @Test fun everyScreen() {
        assumeTrue("Runs only with a cfg argument, set by CI for each size", cfg != null)
        val dm = tapp.resources.displayMetrics
        report.appendLine("Layout check $cfg: ${(dm.widthPixels / dm.density).toInt()} dp wide, font ${tapp.resources.configuration.fontScale}")
        SampleData.seed(c)
        rule.runOnUiThread { rule.activity.enableEdgeToEdge() }
        rule.setContent {
            TrackitTheme { Box(Modifier.fillMaxSize().background(Color(0xFF1A1714))) { key(generation.intValue) { screen.value?.invoke() } } }
        }
        rule.waitForIdle()
        val cardId = runBlocking { c.db.accounts().all().first { it.last4 == "4417" }.id }
        val bankId = runBlocking { c.db.accounts().all().first { it.last4 == "2207" }.id }
        val food = runBlocking { c.db.categories().all().first { it.name == "Food and dining" }.id }

        show(Routes.HOME); audit("01-home")
        if (tap(tag = Tags.GEAR)) { back() }
        show(Routes.add("EXPENSE")); audit("02-add-expense")
        if (tap(text = "More")) { audit("07-category-sheet"); back() }
        if (tap(text = "Doesn't repeat")) { audit("04-repeat"); back() }
        show(Routes.add("INCOME")); audit("03-add-income")
        show(Routes.add("TRANSFER")); audit("22-add-transfer")
        show(Routes.REVIEW); audit("05-review")
        show(Routes.SPENDS); audit("08-spends")
        if (tap(tag = "period_button")) { audit("09-period"); back() }
        for (t in listOf("Tags", "Accounts", "Transfers")) if (tap(text = t)) audit("08-spends-" + t.lowercase())
        show(Routes.drill("cat", food, app.trackit.core.period.Period.ThisMonth)); audit("13-category-detail")
        if (tap(text = "Payees")) audit("13-category-payees")
        show(Routes.newItem("cat")); audit("11-new-category")
        if (tap(tag = "custom_colour") || tap(desc = "Your own colour")) { audit("12-colour-picker"); back() }
        show(Routes.INSIGHTS); audit("14-insights")
        show(Routes.WEALTH); audit("15-wealth")
        if (tap(tag = "bank_rows") || tap(text = "Salary account")) { audit("16-bank-sheet"); back() }
        show(Routes.ASSET_TYPES); audit("17-add-wealth")
        show(Routes.ACCOUNTS); audit("18-accounts")
        show(Routes.accountEdit(cardId)); audit("19-account-edit")
        if (tap(text = "Merge into another account")) { audit("20-account-merge"); back() }
        show(Routes.accountEdit(bankId))
        if (tap(tag = "delete_account")) { audit("21-account-delete"); back() }
        show(Routes.SETTINGS); audit("23-settings")
        if (tap(text = "Hide amounts")) { audit("24-hide"); back() }
        show(Routes.search("Swiggy")); audit("25-search")
        show(Routes.NET_WORTH); audit("26-net-worth")
        // Round 7 screens (R7-1 to R7-22).
        show(Routes.WEALTH_DETAIL); audit("27-wealth-detail")
        show(Routes.EMERGENCY); audit("28-emergency")
        // Round 10 screens: emergency purposes, goals list, one goal, the goal form.
        if (tap(text = "Add a purpose")) { audit("28-emergency-purpose"); back() }
        val goalId = runBlocking {
            val bank = c.db.accounts().all().first { it.last4 == "2207" }.id
            c.repo.addGoal(app.trackit.data.GoalEntity(name = "Sample console", targetPaise = 50_000_00, sourceId = bank, repeatPaise = 5_000_00, dayOfMonth = 42,
                startDate = java.time.LocalDate.now().minusMonths(2).toString(), targetDate = java.time.LocalDate.now().plusMonths(6).toString()), Money(12_000_00))
        }
        show(Routes.WEALTH); audit("15-wealth-goals")
        show(Routes.GOALS); audit("32-goals")
        show(Routes.goal(goalId)); audit("33-goal")
        if (tap(tag = "goal_add")) { audit("33-goal-add"); back() }
        show(Routes.goalEdit(goalId)); audit("34-goal-form")
        show(Routes.goalEdit()); audit("34-goal-new")
        val fdType = runBlocking { c.db.wealth().types().first { it.name == "Fixed deposit" }.id }
        show(Routes.assetEdit(type = fdType)); audit("29-asset-form")
        if (tap(text = "Repeating")) audit("29-asset-form-repeating")
        runBlocking {
            c.repo.saveRestoreNeeds(listOf(app.trackit.core.restore.RestoreIssue("txn", "Sample Store 1", "categoryId 9 was not in the backup, cleared")), 4)
        }
        show(Routes.RESTORE_NEEDS); audit("30-needs-details")
        runBlocking { c.repo.clearRestoreNeeds() }
        show(Routes.EXPORT_PDF); audit("31-export")
        if (tap(text = "Both")) audit("31-export-both")
        show(Routes.RECURRING); audit("recurring")
        show(Routes.CATEGORIES); audit("categories")

        val out = File(tapp.getExternalFilesDir(null), "layout-$cfg.txt")
        out.writeText(report.toString())
        sh("mkdir -p /sdcard/Download/trackit-shots")
        sh("cp ${out.absolutePath} /sdcard/Download/trackit-shots/layout-$cfg.txt")
        Log.i("TrackitLayout", "[$cfg] done: ${problems.size} problems")
        assertTrue("Layout problems at $cfg:\n" + problems.joinToString("\n"), problems.isEmpty())
    }
}
