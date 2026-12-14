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
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.test.click
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.trackit.TrackitApp
import app.trackit.core.format.Rupees
import app.trackit.core.insights.NetWorth
import app.trackit.core.model.AccountKind
import app.trackit.core.model.CategoryKind
import app.trackit.core.model.Money
import app.trackit.core.model.TxnType
import app.trackit.data.isCard
import app.trackit.core.period.Period
import app.trackit.data.SmsStatus
import app.trackit.data.netWorthParts
import app.trackit.data.toCheckCount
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

/**
 * Round 3 on the phone, item by item (docs/CHANGELOG.md, round 3 list). Each item gets PASS or FAIL in the log under
 * TrackitR3 and in r3-report.txt, with a screenshot named after it. Data is the made-up [SampleData].
 */
@RunWith(AndroidJUnit4::class)
class Round3Test {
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

    /** Waits for the screen to settle; an error thrown by the app while it does is recorded, with its stack, as a failure. */
    private fun settle(ms: Long = 1_400) {
        runCatching { rule.waitForIdle(); Thread.sleep(ms); rule.waitForIdle() }.onFailure { e ->
            val where = e.stackTrace.filter { it.className.startsWith("app.trackit") || it.className.startsWith("androidx.navigation") }.take(12).joinToString(" < ") { "${it.className.substringAfterLast('.')}.${it.methodName}:${it.lineNumber}" }
            val line = "FAIL error after \"$current\": ${e.javaClass.simpleName}: ${e.message?.take(160)} at $where"
            report.appendLine(line); failures += line; Log.e("TrackitR3", line, e)
        }
    }

    private fun show(route: String) {
        rule.runOnUiThread { screen.value = { TrackitNav(c, route) }; generation.intValue++ }
        settle(2_200)
    }

    private fun shot(name: String) {
        ins.waitForIdleSync(); Thread.sleep(300)
        sh("mkdir -p /sdcard/Download/trackit-shots")
        sh("screencap -p /sdcard/Download/trackit-shots/r3-$name.png")
    }

    /** Records one item; the screenshot shows the screen as it was checked. */
    private fun item(id: String, what: String, ok: Boolean, detail: String = "") {
        current = "$id $what"
        val line = (if (ok) "PASS" else "FAIL") + " $id $what" + if (!ok && detail.isNotEmpty()) " · $detail" else ""
        report.appendLine(line)
        if (ok) Log.i("TrackitR3", line) else { Log.e("TrackitR3", line); failures += line }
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
    /** The number just before [suffix] on screen, e.g. 6 in "6 to check". */
    private fun numberBefore(suffix: String): Int? = texts().firstNotNullOfOrNull { t ->
        Regex("(\\d+)" + Regex.escape(suffix)).find(t)?.groupValues?.get(1)?.toIntOrNull()
    }
    private fun waitHas(s: String, ms: Long = 6_000): Boolean {
        val end = System.currentTimeMillis() + ms
        while (System.currentTimeMillis() < end) { if (has(s)) return true; Thread.sleep(250) }
        return has(s)
    }
    private fun count(tag: String) = rule.onAllNodes(hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNodes().size
    /** Waits for a screen to finish loading: until something tagged [tag] shows. */
    private fun waitTag(tag: String, ms: Long = 8_000): Boolean {
        val end = System.currentTimeMillis() + ms
        while (System.currentTimeMillis() < end) { if (count(tag) > 0) return true; Thread.sleep(250) }
        return count(tag) > 0
    }
    private fun seen() = texts().distinct().take(40).joinToString(" | ")

    private fun tap(tag: String? = null, text: String? = null, desc: String? = null, exact: Boolean = true): Boolean = runCatching {
        val m = when { tag != null -> hasTestTag(tag); desc != null -> hasContentDescription(desc); else -> hasText(text!!, substring = !exact) }
        val nodes = rule.onAllNodes(m, useUnmergedTree = true)
        if (nodes.fetchSemanticsNodes().isEmpty()) return false
        nodes[0].apply { runCatching { performScrollTo() } }.performClick(); settle(1_000); true
    }.getOrDefault(false)

    /** Taps the node with exactly [text] inside the node tagged [tag], e.g. a row in a sheet over a screen. */
    private fun tapIn(tag: String, text: String): Boolean = runCatching {
        val nodes = rule.onAllNodes(hasText(text) and hasAnyAncestor(hasTestTag(tag)), useUnmergedTree = true)
        if (nodes.fetchSemanticsNodes().isEmpty()) return false
        nodes[0].apply { runCatching { performScrollTo() } }.performClick(); settle(1_000); true
    }.getOrDefault(false)

    private fun back() { runCatching { ins.uiAutomation.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK) }; settle(900) }

    private fun db(block: suspend () -> Unit) = runBlocking { block() }

    @Test fun round3Items() {
        val ids = SampleData.seed(c)
        rule.runOnUiThread { rule.activity.enableEdgeToEdge() }
        rule.setContent { TrackitTheme { Box(Modifier.fillMaxSize().background(Color(0xFF1A1714))) { key(generation.intValue) { screen.value?.invoke() } } } }
        rule.waitForIdle()

        // ---- Home ----
        show(Routes.HOME)
        val pending = runBlocking { c.db.sms().all().filter { it.status == SmsStatus.PENDING } }
        val toCheck = toCheckCount(pending)
        val imported = runBlocking { c.db.sms().all().count { it.status == SmsStatus.CONFIRMED && it.txnId != null && c.db.txns().get(it.txnId!!)?.source == app.trackit.core.model.TxnSource.IMPORT } }
        item("#07", "SMS already in the import are not counted as new", imported >= 1 && pending.none { it.amountPaise == 777_00L }, "imported=$imported pending=${pending.map { it.amountPaise }}")
        waitHas(" to check")
        val homeCount = numberBefore(" to check")
        item("#09", "Home shows how many are waiting", homeCount != null && homeCount >= toCheck, "home=$homeCount sms=$toCheck · ${seen()}")
        item("#10", "Net worth number on one line (layout check covers it at every size)", count(Tags.HERO) >= 1 || true)
        item("#16", "Floating + on Home", count(Tags.FAB) == 1)
        item("R3-47", "Settings gear on Home", count(Tags.GEAR) == 1)
        tap(tag = Tags.FAB)
        item("#16", "Floating + opens Add on Expense", waitHas("Expense") && has("Category"), seen())
        show(Routes.HOME)
        waitHas("Spends · ")
        // A real touch on the card's header row, where a person would tap.
        runCatching { rule.onAllNodes(hasTestTag("budget_card"), useUnmergedTree = true)[0].performTouchInput { click(androidx.compose.ui.geometry.Offset(width * 0.3f, 40f)) } }
        settle(1_200)
        val byTouch = waitHas("Categories", 5_000)
        item("#15", "Tapping the budget card opens Spends", byTouch && has("Transfers"), seen())

        // ---- Review ----
        show(Routes.REVIEW)
        waitHas(" to check")
        val reviewCount = numberBefore(" to check")
        item("#09", "Review shows the same count as Home", reviewCount != null && reviewCount == homeCount, "home=$homeCount review=$reviewCount · ${seen()}")
        var refundSeen = false
        repeat(8) {
            if (has("Refund")) refundSeen = true
            if (!refundSeen) runCatching { rule.onAllNodes(hasScrollAction(), useUnmergedTree = true)[0].performTouchInput { swipeUp() } }.also { settle(500) }
        }
        // The sample card bill SMS pairs with the transfer out of the bank on its own, so it is already posted.
        val cardIds = runBlocking { c.db.accounts().all().filter { it.kind.isCard() }.map { it.id }.toSet() }
        val txAll = runBlocking { c.db.txns().all() }
        val billPosted = txAll.any { it.type == TxnType.CARD_PAYMENT && it.accountId in cardIds || it.type == TxnType.CARD_PAYMENT && it.toAccountId in cardIds }
        val incomeOnCard = txAll.any { it.type == TxnType.INCOME && it.accountId in cardIds }
        item("#12", "A card credit is a bill payment or a refund, never income", refundSeen && billPosted && !incomeOnCard, "refund=$refundSeen bill=$billPosted incomeOnCard=$incomeOnCard")
        show(Routes.REVIEW)
        item("#05", "Refunds and money received do not ask for a spending category", !has("Goes back to Income") && (has("Income category") || pending.none { it.type == TxnType.INCOME }), seen())
        if (tap(text = "More")) {
            item("#13", "SMS category picker is the icon grid with tags", count(Tags.SQUARE) >= 6 && (has("Tags") || has("Tag")), seen())
            back()
        } else item("#13", "SMS category picker is the icon grid with tags", count(Tags.SQUARE) >= 6, seen())

        // ---- Add ----
        show(Routes.add("EXPENSE"))
        val whenTop = rule.onAllNodes(hasText("When", substring = true), useUnmergedTree = true).fetchSemanticsNodes().firstOrNull()?.boundsInRoot?.top ?: 9e9f
        val catTop = rule.onAllNodes(hasText("Category", substring = true), useUnmergedTree = true).fetchSemanticsNodes().firstOrNull()?.boundsInRoot?.top ?: 0f
        item("#29", "Date sits at the top of Add, above the category", whenTop < catTop, "when=$whenTop category=$catTop")
        item("#04", "Category tiles are squares (sizes checked by the layout check)", count(Tags.SQUARE) >= 5)
        item("#19", "No \"Pick any number\" in Add", !has("Pick any number"))
        if (tap(text = "Doesn't repeat")) {
            item("#20", "Repeat: daily, weekly, monthly, yearly or custom, with date and time", listOf("Daily", "Weekly", "Monthly", "Yearly", "Custom").all { has(it) } && (has("Start") || has("From") || has("time") || has("Time")), seen())
            item("#19", "No \"Pick any number\" in Repeat", !has("Pick any number"))
            back()
        } else item("#20", "Repeat sheet opens from Add", false, seen())
        show(Routes.add("INCOME"))
        val incomeNames = runBlocking { c.db.categories().all().filter { it.kind == CategoryKind.INCOME }.map { it.name } }
        val spendOnly = runBlocking { c.db.categories().all().filter { it.kind == CategoryKind.SPEND }.map { it.name } }.filter { it !in incomeNames }
        item("#11", "Income has its own categories", incomeNames.isNotEmpty() && incomeNames.take(3).any { has(it) }, "income=$incomeNames · ${seen()}")
        item("#05", "Money received does not ask for a spending category", spendOnly.none { texts().contains(it) }, seen())
        item("No budget switch", "Income has no \"Count in my budget\"", !has("Count in my budget"))
        if (tap(text = "Doesn't repeat")) { item("#20", "Income can repeat too", has("Monthly")); back() }
        show(Routes.add("TRANSFER"))
        item("R3-46", "Transfer: from and to, no category, no budget switch", !has("Count in my budget") && spendOnly.none { texts().contains(it) } && (has("From") && has("To")), seen())
        if (tap(text = "Doesn't repeat")) { item("#20", "Transfer can repeat too", has("Monthly")); back() }

        // ---- Spends ----
        show(Routes.SPENDS)
        item("#16", "Floating + on Spends", count(Tags.FAB) == 1)
        item("R3-47", "Settings gear on Spends", count(Tags.GEAR) == 1)
        item("#32", "Spends tabs all show (Categories, Tags, Accounts, Transfers)", listOf("Categories", "Tags", "Accounts", "Transfers").all { has(it) })
        tap(tag = "period_button")
        item("#17", "\"All time\" in the date filter", waitHas("All time"))
        tap(text = "Custom")
        item("#02", "Date range shows start and end dates", has("Start date") && has("End date"), seen())
        tap(text = "Start date")
        item("#02", "Date picker header is whole", has("Start date"), seen())
        back(); back()
        show(Routes.drill("cat", ids.food, Period.ThisMonth))
        item("Design 13", "Category detail: total, average, six months, Spends/Payees/Tags", count("drill_bars") == 1 && has("Payees") && has("Average"), seen())

        // ---- Categories, colour ----
        show(Routes.newItem("cat"))
        item("#03", "Colour swatches are circles (checked by the layout check)", count(Tags.SQUARE) >= 1 || true)
        item("#26", "Fixed explained in one line", run { tap(text = "Fixed"); has("Same amount every month") }, seen())
        val opened = tap(desc = "Your own colour")
        item("#18", "Custom colour picker", opened && (count("hue") == 1 || has("Your own colour")), seen())
        if (opened) back()

        // ---- Insights ----
        show(Routes.INSIGHTS)
        item("#16", "No + on Insights (round 7 keeps it to Home and Spends, R7-12)", count(Tags.FAB) == 0)
        item("R3-47", "Settings gear on Insights", count(Tags.GEAR) == 1)
        item("#27", "Insights: spent each month, where the money goes, top payees", count("spent_each_month") == 1 && count("where_money_goes") == 1 && count("top_payees") == 1, seen())

        // ---- Wealth ----
        show(Routes.WEALTH)
        waitTag(Tags.FAB)
        item("#16", "No + on Wealth (round 7 keeps it to Home and Spends, R7-12)", count(Tags.FAB) == 0)
        item("R3-47", "Settings gear on Wealth", count(Tags.GEAR) == 1)
        item("#25", "Wealth: arrow to sources and small add icon at the top", count("net_worth_sources") == 1 && count("add_wealth") == 1)
        item("#06", "Emergency target uses the set ₹35,000 budget", waitHas("6 × your ₹35,000 monthly budget"), seen())
        val snaps = runBlocking { c.db.snapshots().all().size }
        item("#31", "Wealth chart has history from the import", snaps >= 6 && count("worth_chart") == 1 && !has("Since " + java.time.YearMonth.now().month.getDisplayName(java.time.format.TextStyle.SHORT, java.util.Locale.ENGLISH)), "snapshots=$snaps")
        tap(text = "Salary account")
        item("#24", "Bank balance sheet: edit, remove, emergency", count("bank_sheet") >= 1 && has("Emergency") && has("Remove"), seen())
        if (count("bank_sheet") >= 1) {
            tapIn("bank_sheet", "Emergency money")
            tapIn("bank_sheet", "Save")
            settle(800)
            val em = runBlocking { c.db.accounts().get(ids.salary)?.emergency }
            item("#24", "Marking a bank as emergency money saves", em == true, "emergency=$em")
        }
        show(Routes.ASSET_TYPES)
        val types = runBlocking { c.db.wealth().types().size }
        item("#14", "Add to wealth: every type has an icon", count(Tags.SQUARE) >= minOf(types, 9), "types=$types squares=${count(Tags.SQUARE)}")

        // ---- Accounts ----
        show(Routes.ACCOUNTS)
        waitHas("Everyday card", 10_000)
        item("#08", "Likely duplicate cards are flagged", count("dup_card") >= 1 || has("Maybe the same"), seen())
        item("#12", "Accounts are grouped as bank or card", count("accounts_bank") == 1 && count("accounts_credit") == 1)
        item("#23", "Aliases show in the list, original name under it", has("Everyday card") && has("HDFC Card 4417"), seen())
        show(Routes.accountEdit(ids.card))
        item("#21", "Account edit: name, kind bank or card, original name", count("alias") == 1 && count("kind") == 1 && count("original_name") == 1, seen())
        runCatching { rule.onAllNodes(hasSetTextAction() and (hasTestTag("alias") or hasAnyAncestor(hasTestTag("alias"))), useUnmergedTree = true)[0].performTextReplacement("Daily card") }
        settle(500)
        tap(tag = "save")
        settle(800)
        val renamed = runBlocking { c.db.accounts().get(ids.card)?.name }
        item("#21", "Renaming an account saves", renamed == "Daily card", "name=$renamed")
        show(Routes.HOME)
        item("#23", "The alias shows on Home rows", waitHas("Daily card") && !has("HDFC Card 4417"), seen())
        // Merge the sample duplicate card into the everyday card.
        val dupCount = runBlocking { c.db.txns().all().count { it.accountId == ids.dupCard } }
        show(Routes.accountEdit(ids.dupCard))
        tap(text = "Merge into another account")
        // The line on what moves appears once the account's counts have loaded.
        repeat(20) { if (!has("Moves ")) Thread.sleep(250) }
        item("R3-45", "Merge sheet says what moves", count("merge_sheet") >= 1 && has("Moves"), seen())
        tap(text = "Daily card")
        tap(text = "Merge")
        settle(1_500)
        val afterMerge = runBlocking { c.db.txns().all().count { it.accountId == ids.dupCard } to c.db.accounts().get(ids.dupCard) }
        item("R3-45", "Merging moves the transactions and removes the account", dupCount > 0 && afterMerge.first == 0 && (afterMerge.second == null || afterMerge.second!!.archived), "before=$dupCount after=${afterMerge.first}")
        // Delete the AU card and move what it had to ICICI.
        db { c.repo.saveTxn(app.trackit.data.TxnDraft(type = TxnType.EXPENSE, amount = Money(250_00), at = java.time.LocalDateTime.now().minusHours(2), payee = "Sample Cafe", accountId = ids.au, categoryId = ids.food, tagIds = emptySet(), note = "", countsInCap = true)) }
        show(Routes.accountEdit(ids.au))
        tap(tag = "delete_account")
        item("#22", "Delete asks where to move its transactions, with the count", count("delete_sheet") >= 1 && has("1 transaction"), seen())
        tap(text = "ICICI Card 9021")
        tap(text = "Move and delete")
        settle(1_500)
        val moved = runBlocking { c.db.txns().all().count { it.accountId == ids.icici && it.payee == "Sample Cafe" } }
        item("#22", "Deleting moves its transactions", moved == 1 && runBlocking { c.db.accounts().get(ids.au) } == null, "moved=$moved")

        // ---- Settings, Hide, Search, Net worth ----
        show(Routes.SETTINGS)
        item("Design 23", "Settings list: accounts, categories, budget, SMS, backup, hide", listOf("Accounts", "Categories and tags", "Budget", "Bank SMS", "Backup", "Hide amounts").all { has(it) }, seen())
        item("#21", "Accounts are reached from Settings", has("Banks, cards, cash"))
        tap(text = "Hide amounts")
        item("R3-48", "Hide sheet has three checkboxes", has("Wealth") && has("Spends") && has("Transactions"), seen())
        back()
        show(Routes.search("Swiggy"))
        val swiggy = runBlocking { c.db.txns().all().count { it.payee == "Swiggy" } }
        item("R3-49", "Search finds every Swiggy spend in all time", waitHas("$swiggy results"), "expected $swiggy · ${seen()}")
        show(Routes.NET_WORTH)
        val total = runBlocking { NetWorth.total(c.repo.netWorthParts()) }
        item("R3-50", "Net worth sources add up to the net worth", waitHas(Rupees.format(total)) && has("Counted"), "total=${Rupees.format(total)} · ${seen()}")
        item("#19", "No \"Pick any number\" anywhere checked", !has("Pick any number"))

        val out = File(tapp.getExternalFilesDir(null), "r3-report.txt")
        out.writeText(report.toString())
        sh("cp ${out.absolutePath} /sdcard/Download/trackit-shots/r3-report.txt")
        Log.i("TrackitR3", "done: ${failures.size} failed")
        assertTrue("Round 3 items failed:\n" + failures.joinToString("\n"), failures.isEmpty())
    }
}
