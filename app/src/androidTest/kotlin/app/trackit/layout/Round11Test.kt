package app.trackit.layout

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
import app.trackit.core.ledger.Why
import app.trackit.core.model.AccountKind
import app.trackit.core.model.Money
import app.trackit.core.model.TxnSource
import app.trackit.core.model.TxnType
import app.trackit.core.recurring.DayRule
import app.trackit.core.recurring.SkipWindows
import app.trackit.core.wealth.Liquidity
import app.trackit.data.AccountEntity
import app.trackit.data.AssetGroup
import app.trackit.data.GoalEntity
import app.trackit.data.HoldingEntity
import app.trackit.data.RecurringEntity
import app.trackit.data.RecurringKind
import app.trackit.data.Settings
import app.trackit.data.TxnDraft
import app.trackit.data.addGoal
import app.trackit.data.addSkip
import app.trackit.data.bankBalanceNow
import app.trackit.data.cashId
import app.trackit.data.firstDayMillis
import app.trackit.data.goalAlertOn
import app.trackit.data.goals
import app.trackit.data.holdingTypeNames
import app.trackit.data.ledger
import app.trackit.data.ledgerNowMs
import app.trackit.data.ledgerView
import app.trackit.data.netWorthParts
import app.trackit.data.postDueGoals
import app.trackit.data.salaryAccount
import app.trackit.data.salaryItem
import app.trackit.data.setBalance
import app.trackit.data.setGoalAlert
import app.trackit.data.setSalary
import app.trackit.data.skips
import app.trackit.data.wealthItems
import app.trackit.sms.Notifier
import app.trackit.ui.nav.TrackitNav
import app.trackit.ui.screen.Routes
import app.trackit.ui.screen.TypeColourMap
import app.trackit.ui.screen.holdingColor
import app.trackit.ui.screen.holdingIcon
import app.trackit.ui.theme.TrackitTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.math.BigDecimal
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.random.Random

/**
 * Round 11 on the phone (docs/CHANGELOG.md, round 11). Every id in docs/round11-ids.txt gets at least one PASS line
 * here; tools/r7_gate.py --round 11 --need device fails the build when one is missing or failed.
 * Only made-up data and made-up bank messages (samples) are used, spread over many months.
 */
@RunWith(AndroidJUnit4::class)
class Round11Test {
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
            report.appendLine(line); failures += line; Log.e("TrackitR11", line, e)
        }
    }
    private fun show(route: String) {
        rule.runOnUiThread { screen.value = { TrackitNav(c, route) }; generation.intValue++ }
        settle(2_200)
    }
    private fun shot(name: String) {
        ins.waitForIdleSync(); Thread.sleep(300)
        sh("mkdir -p /sdcard/Download/trackit-shots")
        sh("screencap -p /sdcard/Download/trackit-shots/r11-$name.png")
    }

    /** One checked behaviour. The id comes first so the gate can find it: "PASS R11-4a ...". */
    private fun item(id: String, what: String, ok: Boolean, detail: String = "", picture: Boolean = true) {
        current = "$id $what"
        val line = (if (ok) "PASS" else "FAIL") + " $id $what" + if (!ok && detail.isNotEmpty()) " · $detail" else ""
        report.appendLine(line)
        if (ok) Log.i("TrackitR11", line) else { Log.e("TrackitR11", line); failures += line }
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
    /** Opens an account's edit sheet from the wealth detail, or from its row on the Wealth tab. */
    private fun openBank(id: Long, name: String?): Boolean {
        show(Routes.WEALTH_DETAIL); waitTag("wd_share", 8_000)
        if (name != null && tap(tag = "wd_item_$name") && waitTag("bank_sheet", 4_000)) return true
        show(Routes.WEALTH); waitTag("bank_rows", 8_000)
        return tap(tag = "bank_amount_$id") && waitTag("bank_sheet", 4_000)
    }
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
        Log.i("TrackitR11", "$name done: ${failures.size} failed")
        assertTrue("Round 11 items failed:\n" + failures.joinToString("\n"), failures.isEmpty())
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
    /** The day picker on top lists the four special days before the 2nd. */
    private fun specialsFirst(): Pair<Boolean, String> {
        val t = topTexts()
        val at = listOf("first day (1st)", "last day", "first working day", "last working day").map { s -> t.indexOfFirst { it == s } }
        val second = t.indexOfFirst { it == "2nd" }
        val ok = at.all { it >= 0 } && at == at.sorted() && (second < 0 || at.max() < second)
        return ok to t.take(12).joinToString(" | ")
    }

    @Test fun round11Items() {
        val ids = SampleData.seed(c)
        val today = LocalDate.now()
        val types = io { c.db.wealth().types() }
        fun typeNamed(name: String) = types.first { it.name == name }
        val mf = typeNamed("Mutual fund or SIP")
        val nm = tapp.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        sh("pm grant ${tapp.packageName} android.permission.POST_NOTIFICATIONS")
        io {
            c.repo.putSetting(Settings.SMS_ENABLED, "1")
            val on = (c.db.settings().get(Settings.SMS_SENDERS) ?: "").split(',').filter { it.isNotBlank() }.toSet() +
                listOf("VM-HDFCBK-S", "VM-SBIINB-S", "JD-HDFCBK-T").map { c.sms.senderKey(it) }
            c.repo.putSetting(Settings.SMS_SENDERS, on.joinToString(","))
        }
        start()

        // ===================== Wealth detail (R11-1, R11-2, R11-5, R11-13, R11-14) =====================
        val fund = io { c.repo.saveHolding(HoldingEntity(assetTypeId = mf.id, name = "Sample index fund", investedPaise = 80_000_00), Money(80_000_00)) }
        val ultra = io { c.repo.saveHolding(HoldingEntity(assetTypeId = mf.id, name = "Sample ultra short fund", investedPaise = 25_000_00), Money(25_000_00)) }
        val cash = io { c.repo.cashId() }
        io { c.repo.setBalance(cash, Money(2_500_00)) }
        show(Routes.WEALTH_DETAIL); waitTag("wd_share", 8_000)
        item("R11-1", "The wealth detail has no \"Where your net worth comes from\" block",
            count("wd_share") == 1 && count("wd_sources") == 0 && !has("Where your net worth comes from"), seen())

        val items = io { c.repo.wealthItems() }
        val axisItem = items.firstOrNull { !it.holding && it.id == ids.axis }
        val cashItem = items.firstOrNull { !it.holding && it.id == cash }
        val tappedBank = axisItem != null && tap(tag = "wd_item_${axisItem.name}")
        val bankOpen = waitTag("bank_sheet", 6_000) && has(axisItem?.name ?: "?") && !has("Cash in hand now")
        item("R11-2a", "Tapping the Axis row in the wealth detail opens that account's edit sheet", tappedBank && bankOpen, "item=$axisItem · ${seen()}")
        show(Routes.WEALTH_DETAIL); waitTag("wd_share", 8_000)
        val tappedCash = cashItem != null && tap(tag = "wd_item_${cashItem.name}")
        val cashOpen = waitTag("bank_sheet", 6_000) && has("Cash in hand now")
        show(Routes.WEALTH_DETAIL); waitTag("wd_share", 8_000)
        val tappedFund = tap(tag = "wd_item_Sample index fund")
        val fundOpen = waitTag("asset_name", 6_000) && (editText("asset_name") ?: "").contains("Sample index fund")
        item("R11-2b", "The Cash row opens the cash sheet, and a holding row still opens that holding", tappedCash && cashOpen && tappedFund && fundOpen,
            "cash=$tappedCash/$cashOpen fund=$tappedFund/$fundOpen · ${seen()}")

        // R11-5: colours.
        val typeNames = io { c.repo.holdingTypeNames() }
        TypeColourMap.set(typeNames)
        val all = (typeNames + "Bank account" + "Cash").distinct()
        val colours = all.map { holdingColor(it) }
        show(Routes.WEALTH_DETAIL); waitTag("wd_share", 8_000)
        item("R11-5a", "All ${all.size} wealth types have their own colour, no two alike", colours.distinct().size == all.size,
            "same=${all.groupBy { holdingColor(it) }.values.filter { it.size > 1 }}")
        io { c.repo.addAssetType("Sample art", AssetGroup.OTHER) }
        val typeNames2 = io { c.repo.holdingTypeNames() }
        TypeColourMap.set(typeNames2)
        val art = holdingColor("Sample art")
        val others = (typeNames2 + "Bank account" + "Cash").distinct().filter { it != "Sample art" }.map { holdingColor(it) }
        item("R11-5b", "A type added by the owner gets a colour no other type has", art !in others && others.distinct().size == others.size,
            "art=$art", picture = false)

        // R11-13 and R11-14.
        val ultraItem = io { c.repo.wealthItems() }.firstOrNull { it.holding && it.id == ultra }
        show(Routes.WEALTH_DETAIL); waitTag("wd_share", 8_000)
        item("R11-13", "Liquid and ultra short funds are out the next working day, other funds take longer",
            ultraItem?.usualDays == 1 && ultraItem?.days == 1 && Liquidity.defaultDays(mf.name, "Sample liquid fund") == 1 &&
                Liquidity.defaultDays(mf.name, "Sample index fund") > 1 && waitHas("Next working day"), "ultra=$ultraItem · ${seen()}")
        item("R11-14", "Bank accounts have a bank icon, mutual funds keep theirs",
            holdingIcon("Bank account") == "bank" && holdingIcon(mf.name) != "bank" && holdingIcon("Stocks") != "bank", "bank=${holdingIcon("Bank account")} mf=${holdingIcon(mf.name)}", picture = false)

        // ===================== Balances (R11-3) =====================
        show(Routes.WEALTH); waitTag("bank_rows", 8_000)
        val listAxis = amountIn(textOf("bank_amount_${ids.axis}"))
        show(Routes.WEALTH_DETAIL); waitTag("wd_share", 8_000)
        var sheetOpen = openBank(ids.axis, axisItem?.name)
        var sheetAxis: Long? = null
        var sheetRaw: String? = null
        // The sheet fills the balance once its figure is read, which can lag on a busy emulator: wait, and reopen once if it never fills.
        for (attempt in 0..2) {
            val until = System.currentTimeMillis() + 15_000
            while (sheetAxis == null && System.currentTimeMillis() < until) { sheetRaw = editText("bank_balance"); sheetAxis = plainPaise(sheetRaw); if (sheetAxis == null) settle(400) }
            if (sheetAxis != null) break
            rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }; settle(900)
            sheetOpen = openBank(ids.axis, axisItem?.name)
        }
        val axisNow = bal(ids.axis)
        item("R11-3a", "The Axis sheet shows ${rs(axisNow ?: 0)}, the same as the Wealth list", listAxis != null && listAxis == sheetAxis && listAxis == axisNow,
            "open=$sheetOpen list=$listAxis sheet=$sheetAxis raw=$sheetRaw now=$axisNow")
        replace("bank_balance", "150000")
        tap(text = "Save"); settle(1_500)
        val typed = io { c.db.accounts().get(ids.axis) }!!
        spend(1_200_00, ids.axis, LocalDateTime.now().plusSeconds(20), "Sample later shop")
        show(Routes.WEALTH); waitTag("bank_rows", 8_000)
        val after = amountIn(textOf("bank_amount_${ids.axis}"))
        item("R11-3b", "A typed ${rs(1_50_000_00)} is kept as typed by hand, and a later ${rs(1_200_00)} spend comes off it",
            typed.balancePaise == 1_50_000_00L && typed.balanceSource == "HAND" && bal(ids.axis) == 1_48_800_00L && after == 1_48_800_00L,
            "stored=${typed.balancePaise}/${typed.balanceSource} now=${bal(ids.axis)} list=$after")

        // R11-3c: the SBI credit message (with its balance) comes first, HDFC's debit for the same move later.
        val now = System.currentTimeMillis()
        val hdfc = io { c.repo.saveAccount(AccountEntity(name = "Sample HDFC 2468", bank = "HDFC", kind = AccountKind.BANK, last4 = "2468", balancePaise = 50_000_00, balanceAt = now - 9 * 3_600_000L, balanceSource = "SMS")) }
        val sbi = io { c.repo.saveAccount(AccountEntity(name = "Sample SBI 1357", bank = "SBI", kind = AccountKind.BANK, last4 = "1357", balancePaise = 20_000_00, balanceAt = now - 9 * 3_600_000L, balanceSource = "SMS")) }
        val dmy = DateTimeFormatter.ofPattern("dd-MM-yy")
        val sbiDay = DateTimeFormatter.ofPattern("ddMMMyy", Locale.ENGLISH)
        fun dayOf(t: Long) = c.clock.dateTime(t).toLocalDate()
        fun sent(rs: String, day: LocalDate, ref: String) = "Money Sent Rs.$rs From HDFC Bank A/C *2468 To A/C XX1357 On ${day.format(dmy)} Ref $ref Not You? Call 18002586161"
        fun got(rs: String, day: LocalDate, ref: String, avl: String) = "Dear Customer, your A/c X1357 has been credited by Rs.$rs on ${day.format(sbiDay)} transfer from SAMPLE OWNER Ref No $ref. Avl Bal Rs.$avl -SBI"
        val t1 = now - 8 * 3_600_000L
        val t2 = now - 8 * 3_600_000L + 10 * 60_000L
        val gotBody = got("10,000.00", dayOf(t1), "634512349901", "30,000.00")
        io { c.sms.ingest("VM-SBIINB-S", gotBody, t1) }
        io { c.sms.ingest("VM-HDFCBK-S", sent("10000.00", dayOf(t2), "634512349901"), t2) }
        fun movesOf(amount: Long) = io { c.db.txns().all() }.filter { it.amountPaise == amount && (it.accountId in setOf(hdfc, sbi) || it.toAccountId in setOf(hdfc, sbi)) }
        val m1 = movesOf(10_000_00)
        item("R11-3c", "SBI's message already says ${rs(30_000_00)} with the money in, so the later HDFC side does not add it again",
            m1.size == 1 && m1[0].type == TxnType.TRANSFER && bal(sbi) == 30_000_00L && bal(hdfc) == 40_000_00L,
            "moves=${m1.map { "${it.type}/${it.accountId}->${it.toAccountId}" }} sbi=${bal(sbi)} hdfc=${bal(hdfc)}", picture = false)
        // R11-3d: the very same SBI alert sent again hours later.
        io { c.sms.ingest("VM-SBIINB-S", gotBody, now) }
        item("R11-3d", "The same SBI alert sent again later changes neither the balance nor the moves",
            movesOf(10_000_00).size == 1 && bal(sbi) == 30_000_00L && io { c.db.accounts().get(sbi) }!!.balanceAt == t1,
            "moves=${movesOf(10_000_00).size} sbi=${bal(sbi)}", picture = false)
        // R11-3e: a message about two days ago, arriving now, with an older balance.
        val sbiBefore = io { c.db.accounts().get(sbi) }!!
        io { c.sms.ingest("VM-SBIINB-S", got("2,000.00", today.minusDays(2), "634512349902", "12,000.00"), now) }
        val sbiAfter = io { c.db.accounts().get(sbi) }!!
        item("R11-3e", "A message for an older day does not replace the newer SBI balance",
            sbiAfter.balancePaise == sbiBefore.balancePaise && sbiAfter.balanceAt == sbiBefore.balanceAt && bal(sbi) != 12_000_00L,
            "stored=${sbiAfter.balancePaise} now=${bal(sbi)}", picture = false)

        // ===================== Goal reminders and alert (R11-4) =====================
        show(Routes.goalEdit(0)); waitTag("goal_name", 8_000)
        type("goal_name", "Sample camera")
        type("goal_target", "40000")
        val reminders = waitTag("goal_form_reminders")
        if (count("goal_form_remind_day") == 0) tap(tag = "goal_form_remind")
        val dayRow = waitTag("goal_form_remind_day", 3_000)
        tap(tag = "goal_form_remind_day")
        val offered = waitHas("last working day")
        tapLast("last working day"); settle(800)
        val alertRow = count("goal_form_alert") == 1 && has("Alert me when I reach this goal")
        item("R11-4a", "A new goal has a Remind me checkbox, and the day appears once it is ticked", reminders && dayRow && offered, seen())
        tap(tag = "goal_form_alert"); settle(600)
        tap(tag = "goal_save"); settle(1_800)
        val cam = io { c.db.goals().all() }.firstOrNull { it.name == "Sample camera" }
        item("R11-4a", "The goal is saved with the reminder on, on the last working day",
            cam != null && cam.remind && cam.remindDay == DayRule.LAST_WORKING, "goal=$cam", picture = false)
        item("R11-4b", "\"Alert me when I reach this goal\" is its own checkbox, saved off here",
            alertRow && cam != null && !io { c.repo.goalAlertOn(cam.id) }, "row=$alertRow", picture = false)
        val quiet = io { c.repo.addGoal(GoalEntity(name = "Sample quiet goal", targetPaise = 5_000_00), Money(5_000_00)) }
        io { c.repo.setGoalAlert(quiet, false) }
        val loud = io { c.repo.addGoal(GoalEntity(name = "Sample loud goal", targetPaise = 6_000_00), Money(6_000_00)) }
        nm.cancelAll()
        io { Notifier.goals(tapp, c.repo) }
        val loudTold = notified(nm, "Sample loud goal")
        val quietTold = nm.activeNotifications.any { "${it.notification.extras.getCharSequence("android.title")} ${it.notification.extras.getCharSequence("android.text")}".contains("Sample quiet goal") }
        item("R11-4c", "Reaching a goal with the alert off sends nothing; with it on, one notification", loudTold && !quietTold, "loud=$loudTold quiet=$quietTold", picture = false)
        if (cam != null) {
            show(Routes.goalEdit(cam.id)); waitTag("goal_form_alert", 8_000)
            tap(tag = "goal_form_alert"); settle(600)
            tap(tag = "goal_form_remind"); settle(600)
            tap(tag = "goal_save"); settle(1_800)
        }
        val cam2 = cam?.let { io { c.db.goals().get(it.id) } }
        item("R11-4d", "Later, on the goal, the alert is turned on and the reminder off",
            cam2 != null && !cam2.remind && io { c.repo.goalAlertOn(cam2.id) }, "goal=$cam2")

        // ===================== Salary account (R11-6) =====================
        val salaryItemName = io { c.repo.wealthItems() }.firstOrNull { !it.holding && it.id == ids.salary }?.name
        val openA = openBank(ids.salary, salaryItemName) && waitTag("salary_switch", 6_000)
        // The sheet slides up; a tap while it moves can miss the switch, so wait and try once more if needed.
        settle(900)
        tap(tag = "salary_switch")
        var amountShown = waitTag("salary_amount", 3_000)
        if (!amountShown) { settle(900); tap(tag = "salary_switch"); amountShown = waitTag("salary_amount", 3_000) }
        replace("salary_amount", "55000")
        tap(text = "Save"); settle(1_800)
        val markA = io { c.repo.salaryAccount() }
        val openB = openBank(ids.axis, axisItem?.name) && waitTag("salary_switch", 6_000)
        settle(900)
        tap(tag = "salary_switch"); settle(600)
        tap(text = "Save"); settle(1_800)
        val markB = io { c.repo.salaryAccount() }
        val salaryRows = io { c.db.recurring().all() }.map { it.rule }.filter { it.kind == RecurringKind.INCOME && it.name == "Salary" }
        item("R11-6a", "The salary account mark goes on the HDFC salary account, then moves to Axis, with one salary item",
            amountShown && markA == ids.salary && markB == ids.axis && salaryRows.size == 1 && salaryRows[0].accountId == ids.axis,
            "openA=$openA openB=$openB shown=$amountShown a=$markA b=$markB items=${salaryRows.map { "${it.accountId}/${it.amountPaise}" }}")

        // R11-6b and R11-6c: back on the salary account, paid on the last working day, from a month whose last working day is the 30th.
        var ym30 = YearMonth.from(today).minusMonths(1)
        while (DayRule.dateIn(ym30, DayRule.LAST_WORKING).dayOfMonth != 30) ym30 = ym30.minusMonths(1)
        io { c.repo.setSalary(ids.salary, Money(55_000_00), DayRule.LAST_WORKING) }
        val sal = io { c.repo.salaryItem() }!!
        io { c.repo.saveRecurring(sal.copy(startDate = ym30.atDay(1).toString()), emptyList()) }
        val payDay = ym30.atDay(30)
        val salaryMsg = "Credit Alert!\nRs.55000.00 credited to HDFC Bank A/c XX2207 on ${payDay.format(dmy)} from VPA employer@hdfcbank (UPI 434512349903)"
        val salSms = io { c.sms.ingest("JD-HDFCBK-T", salaryMsg, ms(payDay.atTime(10, 0))) }
        io { c.repo.postDueRecurring() }
        val posted = io { c.db.txns().all() }.filter { it.recurringId == sal.id }
        val months = generateSequence(ym30) { it.plusMonths(1) }.takeWhile { !DayRule.dateIn(it, DayRule.LAST_WORKING).isAfter(today) }.toList()
        item("R11-6b", "Salary of ${rs(55_000_00)} posts into the salary account on the last working day, ${months.size} months",
            posted.size == months.size && posted.all { it.accountId == ids.salary && it.amountPaise == 55_000_00L && it.type == TxnType.INCOME } &&
                posted.map { c.clock.dateTime(it.atMillis).toLocalDate() }.sorted() == months.map { DayRule.dateIn(it, DayRule.LAST_WORKING) },
            "posted=${posted.map { "${it.recurringDue}/${it.accountId}" }} months=$months", picture = false)
        val onPayDay = io { c.db.txns().all() }.filter { it.type == TxnType.INCOME && it.amountPaise == 55_000_00L && c.clock.dateTime(it.atMillis).toLocalDate() == payDay }
        val rec = salSms?.let { io { c.db.sms().get(it) } }
        item("R11-6c", "The salary message on $payDay (the last working day) is that month's salary, not a second one",
            onPayDay.size == 1 && (rec?.txnId == onPayDay[0].id || rec?.suggestedRecurringId == sal.id) && onPayDay[0].recurringId == sal.id,
            "onDay=${onPayDay.map { "${it.id}/${it.recurringId}" }} rec=${rec?.status}/${rec?.txnId}/${rec?.suggestedRecurringId}", picture = false)

        // ===================== Overspend (R11-7) =====================
        val sal0 = bal(ids.salary)!!
        val nw0 = netWorth()
        spend(1_234_00, null, LocalDateTime.now(), "Sample no account")
        item("R11-7a", "A spend with no account comes out of the salary account", bal(ids.salary) == sal0 - 1_234_00 && netWorth() == nw0 - 1_234_00,
            "salary $sal0→${bal(ids.salary)} nw $nw0→${netWorth()} mark=${io { c.repo.salaryAccount() }} saved=${io { c.db.txns().all() }.filter { it.payee == "Sample no account" }.map { "${it.accountId}/${it.atMillis}" }} anchors=${io { c.repo.ledger() }.book("a:${ids.salary}")?.anchors?.takeLast(3)}", picture = false)
        val sal1 = bal(ids.salary)!!; val nw1 = netWorth()
        val over = listOf(18_000_00L, 15_500_00L, 11_500_00L)
        over.forEachIndexed { i, a -> spend(a, null, LocalDateTime.now().minusMinutes(1).minusSeconds(i.toLong()), "Sample overspend $i", ids.shop) }
        show(Routes.WEALTH); waitTag("bank_rows", 8_000)
        item("R11-7b", "Spending ${rs(over.sum())} this month, more than the ${rs(35_000_00)} plan, lowers the salary account and net worth by exactly that",
            bal(ids.salary) == sal1 - over.sum() && netWorth() == nw1 - over.sum() && amountIn(textOf("bank_amount_${ids.salary}")) == sal1 - over.sum(),
            "salary $sal1→${bal(ids.salary)} nw $nw1→${netWorth()}")

        // ===================== Card dues (R11-12) =====================
        val nwc = netWorth()
        spend(2_000_00, ids.card, LocalDateTime.now().minusSeconds(30), "Sample card shop")
        val nwc1 = netWorth()
        item("R11-12a", "A ${rs(2_000_00)} card spend not yet paid lowers net worth by ${rs(2_000_00)}", nwc1 == nwc - 2_000_00, "nw $nwc→$nwc1", picture = false)
        move(2_000_00, ids.salary, ids.card, LocalDateTime.now().minusSeconds(10), "Sample card bill")
        item("R11-12b", "Paying that card bill from the salary account leaves net worth the same", netWorth() == nwc1, "nw $nwc1→${netWorth()}", picture = false)

        // ===================== Skips (R11-9) =====================
        val m6 = YearMonth.from(today).minusMonths(6)
        val skipFrom = YearMonth.from(today).minusMonths(4).atDay(1)
        val skipTo = YearMonth.from(today).minusMonths(3).atEndOfMonth()
        fun inSkip(d: LocalDate) = !d.isBefore(skipFrom) && !d.isAfter(skipTo)
        val bill = io { c.repo.saveRecurring(RecurringEntity(name = "Sample gym", kind = RecurringKind.BILL, amountPaise = 700_00, accountId = sbi, dayOfMonth = 3,
            startDate = m6.atDay(1).toString(), autoPost = true), emptyList()) }
        val sipFund = io { c.repo.saveHolding(HoldingEntity(assetTypeId = mf.id, name = "Sample SIP fund", investedPaise = 0), Money(0),
            RecurringEntity(name = "Sample SIP fund", kind = RecurringKind.INVESTMENT, amountPaise = 1_000_00, accountId = sbi, dayOfMonth = 2, startDate = m6.atDay(1).toString(), paidFrom = "BANK")) }
        val epf = io { c.repo.saveHolding(HoldingEntity(assetTypeId = typeNamed("EPF and VPF").id, name = "Sample EPF", investedPaise = 50_000_00), Money(50_000_00),
            RecurringEntity(name = "Sample EPF", kind = RecurringKind.INVESTMENT, amountPaise = 1_800_00, dayOfMonth = 1, startDate = m6.atDay(1).toString(), paidFrom = "SALARY")) }
        val sipRule = io { c.db.recurring().all() }.map { it.rule }.first { it.holdingId == sipFund }
        val epfRule = io { c.db.recurring().all() }.map { it.rule }.first { it.holdingId == epf }
        val goal = io { c.repo.addGoal(GoalEntity(name = "Sample trip pot", targetPaise = 60_000_00, repeatPaise = 1_000_00, unit = "MONTH", dayOfMonth = 1,
            startDate = m6.atDay(1).toString()), Money(0)) }
        // Skips for months 4 and 3 back, on the gym, the SIP, the EPF and the goal, set before any screen opens (opening
        // the app posts what is due).
        io {
            c.repo.addSkip(SkipWindows.keyFor(bill), skipFrom, skipTo)
            c.repo.addSkip(SkipWindows.keyFor(sipRule.id), skipFrom, skipTo)
            c.repo.addSkip(SkipWindows.keyFor(epfRule.id), skipFrom, skipTo)
            c.repo.addSkip(SkipWindows.keyForGoal(goal), skipFrom, skipTo)
        }
        // R11-9a: on screen, on a club fee's edit page: two dates picked on the calendar.
        val club = io { c.repo.saveRecurring(RecurringEntity(name = "Sample club fee", kind = RecurringKind.BILL, amountPaise = 300_00, accountId = sbi, dayOfMonth = 5,
            startDate = YearMonth.from(today).plusMonths(1).atDay(1).toString(), autoPost = false), emptyList()) }
        show(Routes.recurringEdit(club)); waitTag("skip_card", 8_000)
        val card9 = count("skip_card") == 1
        tap(tag = "skip_add"); val pick1 = waitTag("date_pick", 4_000)
        tapLast("OK"); val pick2 = waitTag("date_pick", 4_000) && waitHas("Skip until")
        tapLast("OK"); settle(1_200)
        val uiSkips = io { c.repo.skips(SkipWindows.keyFor(club)) }
        item("R11-9a", "The club fee's page picks a skip start and end on the calendar and saves it",
            card9 && pick1 && pick2 && uiSkips.size == 1 && !uiSkips[0].end.isBefore(uiSkips[0].start) && waitTag("skip_row", 3_000), "skips=$uiSkips · ${seen()}")
        tap(tag = "skip_remove"); settle(1_200)
        val removed = io { c.repo.skips(SkipWindows.keyFor(club)) }.isEmpty() && count("skip_row") == 0
        io { c.repo.postDueRecurring(); c.repo.postDueGoals() }
        val gSteps = io { c.repo.goals() }.first { it.goal.id == goal }.steps.filter { it.kind == "REPEAT" && it.amountPaise > 0 }.map { LocalDate.parse(it.date) }
        show(Routes.goalEdit(goal)); waitTag("goal_name", 8_000)
        item("R11-9b", "The trip pot's set-asides skip months 4 and 3 back, and its edit page has the skip card",
            gSteps.isNotEmpty() && gSteps.none(::inSkip) && gSteps.any { it.isBefore(skipFrom) } && gSteps.any { it.isAfter(skipTo) } && waitTag("skip_card", 4_000),
            "steps=$gSteps")
        val gymDates = io { c.db.txns().all() }.filter { it.recurringId == bill }.map { c.clock.dateTime(it.atMillis).toLocalDate() }
        val postings = io { c.db.wealth().postings() }
        val sipDates = postings.filter { it.holdingId == sipFund }.map { LocalDate.parse(it.due) }
        val epfDates = postings.filter { it.holdingId == epf }.map { LocalDate.parse(it.due) }
        fun resumes(ds: List<LocalDate>) = ds.isNotEmpty() && ds.none(::inSkip) && ds.any { it.isBefore(skipFrom) } && ds.any { it.isAfter(skipTo) }
        item("R11-9c", "A bill, a SIP from a bank and EPF from salary post nothing in the skipped months and start again after",
            resumes(gymDates) && resumes(sipDates) && resumes(epfDates), "gym=$gymDates sip=$sipDates epf=$epfDates", picture = false)
        // A skip that covers today shows on the list as "skipping until".
        io { c.repo.addSkip(SkipWindows.keyFor(bill), today, today.plusDays(30)) }
        show(Routes.RECURRING); settle(1_500)
        val listSays = waitHas("skipping until")
        show(Routes.recurringEdit(bill)); waitTag("skip_row", 8_000)
        val rowShown = count("skip_row") == 2
        item("R11-9d", "The skip shows on the item and can be removed", removed && rowShown && listSays, "removed=$removed row=$rowShown")

        // ===================== Put in, Market and Grew (R11-11) =====================
        val from7 = ms(today.minusMonths(7).withDayOfMonth(1).atStartOfDay())
        val v0 = io { c.repo.ledgerView(from7) }
        val wantPut = io { c.db.wealth().postings() }.filter { !LocalDate.parse(it.due).isBefore(today.minusMonths(7).withDayOfMonth(1)) }.sumOf { it.amountPaise }
        item("R11-11a", "Put in is exactly the ${rs(wantPut)} paid in by instalments, from a bank and from salary",
            wantPut > 0 && v0.sums.putIn == wantPut, "putIn=${v0.sums.putIn} want=$wantPut", picture = false)
        // Entered today at 1,00,000, with the same value typed for ten days ago; then today's value goes up to 1,10,000.
        val started = io { c.repo.saveHolding(HoldingEntity(assetTypeId = mf.id, name = "Sample started fund", investedPaise = 1_00_000_00), Money(1_00_000_00)) }
        io { c.repo.updateWorth(started, Money(1_00_000_00), today.minusDays(10)) }
        val v1 = io { c.repo.ledgerView(from7) }
        io { c.repo.updateWorth(started, Money(1_10_000_00)) }
        val v2 = io { c.repo.ledgerView(from7) }
        item("R11-11b", "A fund entered at ${rs(1_00_000_00)} adds nothing to Put in, Market or Grew; its rise to ${rs(1_10_000_00)} is ${rs(10_000_00)} of Market",
            v1.sums.putIn == v0.sums.putIn && v1.sums.market == v0.sums.market && v1.sums.grew == v0.sums.grew &&
                v2.sums.market == v1.sums.market + 10_000_00 && v2.sums.putIn == v1.sums.putIn && v2.sums.grew == v1.sums.grew + 10_000_00,
            "v0=${v0.sums} v1=${v1.sums} v2=${v2.sums}", picture = false)
        show(Routes.WEALTH); waitTag("ledger_section", 8_000)
        val vNow = io { c.repo.ledgerView(null) }
        val shownGrew = amountIn(textOf("wealth_grew"))
        val shownStart = amountIn(textOf("ledger_start")); val shownEnd = amountIn(textOf("ledger_end"))
        item("R11-11c", "Grew is the change in net worth and equals the ledger total, and on screen it is the ledger's end less its start",
            v2.sums.grew == v2.sums.lines && vNow.sums.grew == vNow.sums.lines && shownGrew != null && shownStart != null && shownEnd != null && shownGrew == shownEnd - shownStart,
            "grew=${textOf("wealth_grew")} start=${textOf("ledger_start")} end=${textOf("ledger_end")} sums=${vNow.sums}")

        // ===================== Day picker (R11-15) =====================
        show(Routes.goalEdit(goal)); waitTag("goal_name", 8_000)
        tap(text = "Every month"); settle(600)
        tap(tag = "goal_day"); waitHas("On which day")
        val (goalOk, goalSeen) = specialsFirst()
        show(Routes.assetEdit(sipFund, mf.id)); waitTag("asset_name", 8_000)
        tap(text = "On day"); waitHas("On which day")
        val (assetOk, assetSeen) = specialsFirst()
        show(Routes.WEALTH_DETAIL); waitTag("wd_share", 8_000)
        // The salary picker shows only on the salary account, so make sure the mark is there before opening it.
        io { c.repo.setSalary(ids.salary, Money(55_000_00), DayRule.LAST_WORKING) }
        openBank(ids.salary, salaryItemName); settle(900)
        val comesOnSeen = waitHas("Comes on", 4_000)
        if (!(tap(text = "Comes on") && waitHas("On which day"))) { settle(900); tap(text = "Comes on"); waitHas("On which day") }
        val (salaryOk, salarySeen0) = specialsFirst()
        val salarySeen = "comesOn=$comesOnSeen mark=${io { c.repo.salaryAccount() }}/${ids.salary} $salarySeen0"
        item("R11-15", "First day, last day, first and last working day come first in the goal, SIP and salary day pickers",
            goalOk && assetOk && salaryOk && DayRule.choices.take(4) == listOf(1, DayRule.LAST_DAY, DayRule.FIRST_WORKING, DayRule.LAST_WORKING),
            "goal=$goalSeen // asset=$assetSeen // salary=$salarySeen")

        // ===================== The ledger (R11-8) =====================
        show(Routes.WEALTH); waitTag("ledger_section", 8_000)
        val view = io { c.repo.ledgerView(null) }
        item("R11-8a", "The Wealth tab ends with a ledger, each line with its reason and account",
            count("ledger_section") == 1 && count("ledger_line") > 0 && (textOf("ledger_line") ?: "").contains("₹") && view.lines.all { it.bookName.isNotBlank() },
            "first=${textOf("ledger_line")}")
        val nwNow = netWorth()
        item("R11-8b", "Its lines add up exactly to the change in net worth, and it ends at today's net worth ${rs(nwNow)}",
            view.sums.lines == view.sums.end - view.sums.start && view.sums.end == nwNow && amountIn(textOf("ledger_end")) == nwNow,
            "sums=${view.sums} end=${textOf("ledger_end")} nw=$nwNow")
        tap(tag = "ledger_line")
        val opened = waitTag("payee_field", 4_000) || count("asset_name") > 0 || count("bank_sheet") > 0
        item("R11-8d", "Tapping a ledger line opens what is behind it", opened, seen())

        // R11-8c: random money in and out on the phone, checked line by line against balances set by hand just before.
        val rnd = Random(11)
        val banks = listOf(ids.salary, ids.axis, ids.rent, hdfc, sbi)
        for (b in banks) io { c.repo.setBalance(b, Money(1_00_000_00L + rnd.nextLong(0, 50_000_00L))) }
        val base = io { c.repo.ledger() }
        val to = io { c.repo.ledgerNowMs() }
        val opening = banks.associateWith { io { c.db.accounts().get(it) }!!.balancePaise!! }
        val want = opening.toMutableMap()
        // R14-1: the card never owes you money; a bill past what is owed brings it back to owing nothing.
        val card0 = base.value(LedgerBuild.accountKey(ids.card), to)
        var cardRun = card0
        var clamped = 0L
        var wantFund = 0L
        var stamp = LocalDateTime.now().plusSeconds(5)
        val opsFrom = c.clock.millis(stamp)
        val ops = mutableListOf<String>()
        val salaryAcct = io { c.repo.salaryAccount() }
        for (i in 0 until 40) {
            stamp = stamp.plusSeconds(1)
            val amt = rnd.nextLong(1, 9_000) * 100 + rnd.nextLong(0, 100)
            when (rnd.nextInt(7)) {
                0 -> { val b = banks.random(rnd); spend(amt, b, stamp); want[b] = want[b]!! - amt; ops += "spend $b $amt" }
                1 -> { val b = banks.random(rnd); income(amt, b, stamp); want[b] = want[b]!! + amt; ops += "in $b $amt" }
                2 -> { val a = banks.random(rnd); val b = (banks - a).random(rnd); move(amt, a, b, stamp); want[a] = want[a]!! - amt; want[b] = want[b]!! + amt; ops += "move $a>$b $amt" }
                3 -> { spend(amt, ids.card, stamp, "Sample card buy"); cardRun -= amt; ops += "card $amt" }
                4 -> {
                    val b = banks.random(rnd); move(amt, b, ids.card, stamp, "Sample card bill"); want[b] = want[b]!! - amt
                    cardRun += amt; if (cardRun > 0) { clamped += cardRun; cardRun = 0 }
                    ops += "bill $b $amt"
                }
                5 -> { spend(amt, null, stamp, "Sample cash-less"); if (salaryAcct != null) want[salaryAcct] = want[salaryAcct]!! - amt; ops += "noacct $amt" }
                else -> { val w = 50_000_00L + rnd.nextLong(0, 40_000_00L); val was = io { c.repo.ledger() }.value(LedgerBuild.holdingKey(fund), to); io { c.repo.updateWorth(fund, Money(w)) }; wantFund += w - was; ops += "fund $w" }
            }
        }
        val after8 = io { c.repo.ledger() }
        val bankOk = banks.all { b -> after8.value(LedgerBuild.accountKey(b), to) == want[b] && bal(b) == want[b] }
        val cardOk = after8.value(LedgerBuild.accountKey(ids.card), to) == cardRun
        val nwOk = after8.netWorth(to) - base.netWorth(to) == (want.values.sum() - opening.values.sum()) + (cardRun - card0) + wantFund
        val fromAll = io { c.repo.firstDayMillis() } - 1
        val lines = after8.lines(fromAll, to)
        val booksOk = after8.keys.all { k -> after8.value(k, to) - after8.value(k, fromAll) == lines.filter { it.book == k }.sumOf { it.paise } }
        val totalOk = after8.netWorth(to) - after8.netWorth(fromAll) == lines.sumOf { it.paise }
        item("R11-8c", "40 random spends, income, moves, card buys, bills and value updates: every balance, the card, net worth and each book's lines agree to the paisa",
            bankOk && cardOk && nwOk && booksOk && totalOk &&
                lines.filter { it.why == Why.ASSUMED && it.atMillis > opsFrom }.sumOf { it.paise } == -clamped,
            "bank=$bankOk card=$cardOk nw=$nwOk books=$booksOk total=$totalOk clamped=$clamped want=$want got=${banks.map { bal(it) }} ops=${ops.take(8)}",
            picture = false)

        // ===================== Backups (R11-16, R11-10), last because they replace everything =====================
        restore(cam?.id, goal, bill)
        finish("r11-report")
    }

    private fun restore(camId: Long?, goal: Long, bill: Long) {
        val sdb = c.db.openHelper.writableDatabase
        fun counts(): Map<String, Int> = DbSnapshot.tables(sdb).associateWith { t -> sdb.query("SELECT COUNT(*) FROM `$t`").use { q -> q.moveToFirst(); q.getInt(0) } }
        val before = counts()
        val settingsBefore = settingsMap()
        val bm = BackupManager(tapp, c)
        val pin = "4826"
        val json = String(DbSnapshot.dump(sdb), Charsets.UTF_8)
        val schema = JSONObject(json).optInt("schema", 6)
        val nwBefore = io { c.repo.ledger() }.netWorth(io { c.repo.ledgerNowMs() })

        // A backup made by this build keeps the salary account, skips and goal alerts.
        val zip = BackupZip.make(json.toByteArray(Charsets.UTF_8), Manifest(BackupZip.APP, "0.1.95", schema, "2026-12-16T09:00", before), pin)
        io { c.db.clearAllTables() }
        val err = runCatching { io { bm.restore(zip, pin) } }.exceptionOrNull()
        val s = settingsMap()
        val r11Keys = listOf(Settings.SALARY_ACCOUNT, Settings.SALARY_ITEM, SkipWindows.keyFor(bill), SkipWindows.keyForGoal(goal)) + listOfNotNull(camId?.let { "goal.alert.$it" })
        val nwAfter = io { c.repo.ledger() }.netWorth(io { c.repo.ledgerNowMs() })
        item("R11-16", "A backup restores the salary account, skips and goal alerts, with every table and net worth the same",
            err == null && r11Keys.all { s[it] != null && s[it] == settingsBefore[it] } && counts().filterKeys { it != "setting" } == before.filterKeys { it != "setting" } && nwAfter == nwBefore,
            "err=$err keys=${r11Keys.map { "$it=${s[it]}" }} nw $nwBefore→$nwAfter", picture = false)

        // A backup from 0.1.94: the same tables, without this round's settings.
        val old = JSONObject(json)
        val rows = old.getJSONObject("tables").getJSONArray("setting")
        val kept = JSONArray()
        for (i in 0 until rows.length()) {
            val r = rows.getJSONObject(i); val k = r.optString("key")
            if (k == Settings.SALARY_ACCOUNT || k == Settings.SALARY_ITEM || k.startsWith("skip.") || k.startsWith("goal.alert.")) continue
            kept.put(r)
        }
        old.getJSONObject("tables").put("setting", kept)
        val oldCounts = before + ("setting" to kept.length())
        val zip94 = BackupZip.make(old.toString().toByteArray(Charsets.UTF_8), Manifest(BackupZip.APP, "0.1.94", schema, "2026-12-15T21:00", oldCounts), pin)
        io { c.db.clearAllTables() }
        val err94 = runCatching { io { bm.restore(zip94, pin) } }.exceptionOrNull()
        val c94 = counts()
        item("R11-16", "A 0.1.94 backup restores into this build with everything kept",
            // R14-1g: restoring a backup without the round 14 mark adds that one setting.
            err94 == null && oldCounts.all { (t, n) -> (c94[t] ?: -1) - (if (t == "setting" && settingsMap().containsKey(Settings.R14_CARDS_ON) &&
                (0 until kept.length()).none { kept.getJSONObject(it).optString("key") == Settings.R14_CARDS_ON }) 1 else 0) == n } &&
                io { c.repo.salaryAccount() } == null, "err=$err94 counts=$c94", picture = false)

        // R11-10: after that restore, a big holding entered today does not make the chart jump.
        val today = LocalDate.now()
        val to = io { c.repo.ledgerNowMs() }
        val yesterday = ms(today.atStartOfDay()) - 1
        val l0 = io { c.repo.ledger() }
        val step0 = l0.netWorth(to) - l0.netWorth(yesterday)
        val mfId = io { c.db.wealth().types() }.first { it.name == "Mutual fund or SIP" }.id
        io { c.repo.saveHolding(HoldingEntity(assetTypeId = mfId, name = "Sample fund entered today", investedPaise = 4_00_000_00), Money(4_00_000_00)) }
        val l1 = io { c.repo.ledger() }
        val step1 = l1.netWorth(to) - l1.netWorth(yesterday)
        val month0 = l1.netWorth(ms(today.minusMonths(1).atStartOfDay())) - l0.netWorth(ms(today.minusMonths(1).atStartOfDay()))
        show(Routes.WEALTH); waitTag("worth_chart", 8_000)
        item("R11-10", "After a 0.1.94 restore, ${rs(4_00_000_00)} entered today leaves the chart's last step at ${rs(step0)}",
            step1 == step0 && month0 == 4_00_000_00L && count("worth_chart") > 0, "step $step0→$step1 month=$month0")
    }
}
