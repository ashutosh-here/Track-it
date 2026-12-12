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
 * square is not; the underline tabs are cut off. All data is made-up sample data.
 */
@RunWith(AndroidJUnit4::class)
class LayoutAuditTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val app = ApplicationProvider.getApplicationContext<TrackitApp>()
    private val c get() = app.container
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
        nodes[0].performClick(); settle(1_000); true
    }.getOrDefault(false)

    private fun back() { runCatching { ins.uiAutomation.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK) }; settle(900) }

    // ---------- the checks ----------

    private fun layoutOf(n: SemanticsNode): TextLayoutResult? {
        val a = n.config.getOrNull(SemanticsActions.GetTextLayoutResult) ?: return null
        val out = mutableListOf<TextLayoutResult>()
        return if (a.action?.invoke(out) == true) out.firstOrNull() else null
    }

    private fun Rect.inside(o: Rect, slack: Float = 2f) = left >= o.left - slack && right <= o.right + slack && top >= o.top - slack && bottom <= o.bottom + slack

    private fun textOf(n: SemanticsNode) = n.config.getOrNull(SemanticsProperties.Text)?.joinToString(" ") { it.text } ?: ""
    private fun tagOf(n: SemanticsNode) = n.config.getOrNull(SemanticsProperties.TestTag)

    /** Walks every window's tree and records each problem found on [where]. */
    private fun audit(where: String) {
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
                    val b = n.boundsInRoot
                    val lastEllipsis = l.lineCount > 0 && l.isLineEllipsized(l.lineCount - 1)
                    val isButtonLabel = tag == Tags.BUTTON || inButton
                    if (isButtonLabel) buttons++
                    if (isButtonLabel && l.lineCount > 1) found += "button label on ${l.lineCount} lines: \"$t\""
                    if (isButtonLabel && l.hasVisualOverflow) found += "button label does not fit: \"$t\""
                    if (tag == Tags.HERO && l.lineCount > 1) found += "number on ${l.lineCount} lines: \"$t\""
                    if (inTabs && (l.lineCount > 1 || l.hasVisualOverflow)) found += "tab cut off: \"$t\""
                    if (l.didOverflowWidth && !lastEllipsis) found += "text wider than its space: \"$t\""
                    if (l.didOverflowHeight && !lastEllipsis) found += "text cut off at the bottom: \"$t\""
                    if (tappable != null && b.width > 0 && !b.inside(tappable.boundsInRoot)) found += "text runs outside what you tap: \"$t\""
                    if (!sideways && b.width > 0 && (b.right > rootW + 2 || b.left < -2)) found += "text runs off the screen: \"$t\""
                }
                if (tag == Tags.SQUARE) {
                    squares++
                    val b = n.boundsInRoot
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

    // ---------- sample data ----------

    private fun seed() = runBlocking {
        c.db.clearAllTables()
        c.repo.seedIfEmpty()
        c.repo.putSetting(Settings.ONBOARDED, "1")
        c.repo.putSetting(Settings.ESSENTIAL_MONTHLY, "3500000")
        c.repo.savePlan(MonthPlan(java.time.YearMonth.from(today), Money(1_20_000_00), Money(35_000_00), 50, 30, 20))
        val now = System.currentTimeMillis()
        fun acct(name: String, bank: String, kind: AccountKind, last4: String?, bal: Long?, orig: String? = null) = runBlocking {
            c.repo.saveAccount(AccountEntity(name = name, bank = bank, kind = kind, last4 = last4, balancePaise = bal, balanceAt = bal?.let { now }, balanceSource = bal?.let { "SMS" }, origName = orig))
        }
        val salary = acct("Salary account", "HDFC", AccountKind.BANK, "2207", 2_31_500_00, "HDFC Bank 2207")
        val rentAcc = acct("Rent account", "KOTAK", AccountKind.BANK, "1188", 1_20_000_00, "Kotak Bank 1188")
        acct("SBI 6630", "SBI", AccountKind.BANK, "6630", null)
        acct("Axis 3310", "AXIS", AccountKind.BANK, "3310", 48_250_00)
        val card = acct("Everyday card", "HDFC", AccountKind.CREDIT_CARD, "4417", null, "HDFC Card 4417")
        val icici = acct("ICICI Card 9021", "ICICI", AccountKind.CREDIT_CARD, "9021", null)
        acct("HDFC Card 7731", "HDFC", AccountKind.CREDIT_CARD, "7731", null)
        acct("AU Card 5562", "AU", AccountKind.CREDIT_CARD, "5562", null)
        val cats = c.db.categories().all().associateBy { it.name }
        fun cat(n: String) = cats[n]?.id ?: cats.values.first().id
        val food = cat("Food"); val shop = cat("Shopping"); val bills = cat("Bills"); val travel = cat("Travel")
        val tagTrip = c.repo.saveTag(TagEntity(name = "goa-trip", color = 0xFF7FA7F5), emptyList())
        val tagWork = c.repo.saveTag(TagEntity(name = "work", color = 0xFFE9B45A), emptyList())
        val payees = listOf("Swiggy" to food, "Zomato" to food, "Third Wave Coffee" to food, "Amazon" to shop, "Myntra" to shop, "Electricity board" to bills, "Uber" to travel, "IRCTC" to travel)
        val income = c.db.categories().all().firstOrNull { it.kind == app.trackit.core.model.CategoryKind.INCOME }?.id
        for (m in 0L..7L) {
            val base = today.minusMonths(m)
            for ((i, p) in payees.withIndex()) {
                val d = base.withDayOfMonth(1 + (i * 3) % 27).let { if (it.isAfter(today)) today else it }
                c.repo.saveTxn(TxnDraft(type = TxnType.EXPENSE, amount = Money((300 + i * 410 + m * 37) * 100), at = d.atTime(LocalTime.of(12 + i % 8, 10)),
                    payee = p.first, accountId = if (i % 2 == 0) card else icici, categoryId = p.second, tagIds = if (i == 6) setOf(tagTrip) else if (i == 3) setOf(tagWork) else emptySet(),
                    note = "", countsInCap = true, source = TxnSource.IMPORT))
            }
            val pay = base.withDayOfMonth(1).let { if (it.isAfter(today)) today else it }
            c.repo.saveTxn(TxnDraft(type = TxnType.INCOME, amount = Money(85_000_00), at = pay.atTime(9, 0), payee = "Sample Employer Pvt Ltd", accountId = salary, categoryId = income, tagIds = emptySet(), note = "", countsInCap = false, source = TxnSource.IMPORT))
            c.repo.saveTxn(TxnDraft(type = TxnType.EXPENSE, amount = Money(22_000_00), at = pay.atTime(10, 0), payee = "Rent", accountId = rentAcc, categoryId = cat("Rent").takeIf { cats.containsKey("Rent") } ?: bills, tagIds = emptySet(), note = "", countsInCap = true, source = TxnSource.IMPORT))
            c.repo.saveTxn(TxnDraft(type = TxnType.TRANSFER, amount = Money(30_000_00), at = pay.atTime(11, 0), payee = "Transfer", accountId = salary, toAccountId = rentAcc, categoryId = null, tagIds = emptySet(), note = "", countsInCap = false, source = TxnSource.IMPORT))
        }
        // A long payee name, to check rows shorten it with an ellipsis.
        c.repo.saveTxn(TxnDraft(type = TxnType.EXPENSE, amount = Money(1_23_456_00), at = today.atTime(13, 42), payee = "A very long sample merchant name that will not fit on one line", accountId = card, categoryId = shop, tagIds = setOf(tagWork), note = "", countsInCap = true))
        c.repo.saveTxn(TxnDraft(type = TxnType.REFUND, amount = Money(540_00), at = today.atTime(9, 5), payee = "Amazon", accountId = card, categoryId = shop, tagIds = emptySet(), note = "", countsInCap = false))
        c.repo.setBalance(card, Money(18_240_00))
        val types = c.db.wealth().types()
        var k = 1L
        for (t in types.take(8)) {
            c.repo.saveHolding(HoldingEntity(assetTypeId = t.id, name = "Sample ${t.name}", investedPaise = k * 25_000_00, reachable = k % 3 == 0L), Money(k * 27_500_00))
            k++
        }
        c.repo.saveRecurring(RecurringEntity(name = "Gym", kind = RecurringKind.SUBSCRIPTION, amountPaise = 1_500_00, categoryId = cat("Health"), dayOfMonth = 5, startDate = today.minusMonths(3).withDayOfMonth(5).toString(), autoPost = false), emptyList())
        c.repo.recordSnapshot()
        c.repo.backfillHistory()
    }

    // ---------- the run ----------

    @Test fun everyScreen() {
        assumeTrue("Runs only with a cfg argument, set by CI for each size", cfg != null)
        val dm = app.resources.displayMetrics
        report.appendLine("Layout check $cfg: ${(dm.widthPixels / dm.density).toInt()} dp wide, font ${app.resources.configuration.fontScale}")
        seed()
        rule.runOnUiThread { rule.activity.enableEdgeToEdge() }
        rule.setContent {
            TrackitTheme { Box(Modifier.fillMaxSize().background(Color(0xFF1A1714))) { key(generation.intValue) { screen.value?.invoke() } } }
        }
        rule.waitForIdle()
        val cardId = runBlocking { c.db.accounts().all().first { it.last4 == "4417" }.id }
        val bankId = runBlocking { c.db.accounts().all().first { it.last4 == "2207" }.id }
        val food = runBlocking { c.db.categories().all().first { it.name == "Food" }.id }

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
        show(Routes.RECURRING); audit("recurring")
        show(Routes.CATEGORIES); audit("categories")

        val out = File(app.getExternalFilesDir(null), "layout-$cfg.txt")
        out.writeText(report.toString())
        sh("mkdir -p /sdcard/Download/trackit-shots")
        sh("cp ${out.absolutePath} /sdcard/Download/trackit-shots/layout-$cfg.txt")
        Log.i("TrackitLayout", "[$cfg] done: ${problems.size} problems")
        assertTrue("Layout problems at $cfg:\n" + problems.joinToString("\n"), problems.isEmpty())
    }
}
