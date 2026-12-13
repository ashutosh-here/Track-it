package app.trackit.layout

import app.trackit.AppContainer
import app.trackit.core.model.AccountKind
import app.trackit.core.model.CategoryKind
import app.trackit.core.model.Money
import app.trackit.core.model.TxnSource
import app.trackit.core.model.TxnType
import app.trackit.core.plan.MonthPlan
import app.trackit.data.AccountEntity
import app.trackit.data.HoldingEntity
import app.trackit.data.RecurringEntity
import app.trackit.data.RecurringKind
import app.trackit.data.Settings
import app.trackit.data.SmsRecordEntity
import app.trackit.data.SmsStatus
import app.trackit.data.TagEntity
import app.trackit.data.TxnDraft
import app.trackit.data.backfillHistory
import app.trackit.data.recordSnapshot
import app.trackit.data.relinkImported
import app.trackit.data.setBalance
import kotlinx.coroutines.runBlocking
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Made-up sample data for the device checks: eight months of imported spends and salary, eight accounts (two of them
 * the same HDFC card under two numbers' worth of names), holdings of eight types, and a few bank SMS waiting to be
 * checked. No real names, numbers or balances.
 */
object SampleData {
    data class Ids(val salary: Long, val rent: Long, val sbi: Long, val axis: Long, val card: Long, val icici: Long, val dupCard: Long, val au: Long, val food: Long, val shop: Long)

    fun seed(c: AppContainer, withSms: Boolean = true): Ids = runBlocking {
        val today = LocalDate.now()
        c.db.clearAllTables()
        c.repo.memory.reset()
        c.repo.seedIfEmpty()
        c.repo.putSetting(Settings.ONBOARDED, "1")
        c.repo.putSetting(Settings.ESSENTIAL_MONTHLY, "3500000")
        c.repo.savePlan(MonthPlan(YearMonth.from(today), Money(1_20_000_00), Money(35_000_00), 50, 30, 20))
        val now = System.currentTimeMillis()
        suspend fun acct(name: String, bank: String, kind: AccountKind, last4: String?, bal: Long?, orig: String? = null) =
            c.repo.saveAccount(AccountEntity(name = name, bank = bank, kind = kind, last4 = last4, balancePaise = bal, balanceAt = bal?.let { now }, balanceSource = bal?.let { "SMS" }, origName = orig))
        val salary = acct("Salary account", "HDFC", AccountKind.BANK, "2207", 2_31_500_00, "HDFC Bank 2207")
        val rent = acct("Rent account", "KOTAK", AccountKind.BANK, "1188", 1_20_000_00, "Kotak Bank 1188")
        val sbi = acct("SBI 6630", "SBI", AccountKind.BANK, "6630", null)
        val axis = acct("Axis 3310", "AXIS", AccountKind.BANK, "3310", 48_250_00)
        val card = acct("Everyday card", "HDFC", AccountKind.CREDIT_CARD, "4417", null, "HDFC Card 4417")
        val icici = acct("ICICI Card 9021", "ICICI", AccountKind.CREDIT_CARD, "9021", null)
        val dup = acct("HDFC Card 7731", "HDFC", AccountKind.CREDIT_CARD, "7731", null)
        val au = acct("AU Card 5562", "AU", AccountKind.CREDIT_CARD, "5562", null)
        val cats = c.db.categories().all()
        fun cat(n: String) = cats.firstOrNull { it.name == n && it.kind == CategoryKind.SPEND }?.id ?: cats.first { it.kind == CategoryKind.SPEND }.id
        val food = cat("Food and dining"); val shop = cat("Shopping"); val bills = cat("Bills"); val travel = cat("Travel")
        val income = cats.firstOrNull { it.kind == CategoryKind.INCOME }?.id
        val tagTrip = c.repo.saveTag(TagEntity(name = "goa-trip", color = 0xFF7FA7F5), emptyList())
        val tagWork = c.repo.saveTag(TagEntity(name = "work", color = 0xFFE9B45A), emptyList())
        val payees = listOf("Swiggy" to food, "Zomato" to food, "Third Wave Coffee" to food, "Amazon" to shop, "Myntra" to shop, "Electricity board" to bills, "Uber" to travel, "IRCTC" to travel)
        for (m in 0L..7L) {
            val base = today.minusMonths(m)
            for ((i, p) in payees.withIndex()) {
                val d = base.withDayOfMonth(1 + (i * 3) % 27).let { if (it.isAfter(today)) today else it }
                c.repo.saveTxn(TxnDraft(type = TxnType.EXPENSE, amount = Money((300 + i * 410 + m * 37) * 100), at = d.atTime(LocalTime.of(12 + i % 8, 10)),
                    payee = p.first, accountId = if (i % 2 == 0) card else icici, categoryId = p.second,
                    tagIds = if (i == 6) setOf(tagTrip) else if (i == 3) setOf(tagWork) else emptySet(), note = "", countsInCap = true, source = TxnSource.IMPORT))
            }
            val pay = base.withDayOfMonth(1).let { if (it.isAfter(today)) today else it }
            c.repo.saveTxn(TxnDraft(type = TxnType.INCOME, amount = Money(85_000_00), at = pay.atTime(9, 0), payee = "Sample Employer Pvt Ltd", accountId = salary, categoryId = income, tagIds = emptySet(), note = "", countsInCap = false, source = TxnSource.IMPORT))
            c.repo.saveTxn(TxnDraft(type = TxnType.EXPENSE, amount = Money(22_000_00), at = pay.atTime(10, 0), payee = "Rent", accountId = rent, categoryId = cats.firstOrNull { it.name == "Rent" }?.id ?: bills, tagIds = emptySet(), note = "", countsInCap = true, source = TxnSource.IMPORT))
            c.repo.saveTxn(TxnDraft(type = TxnType.TRANSFER, amount = Money(30_000_00), at = pay.atTime(11, 0), payee = "Transfer", accountId = salary, toAccountId = rent, categoryId = null, tagIds = emptySet(), note = "", countsInCap = false, source = TxnSource.IMPORT))
        }
        // Two spends on the duplicate card, so merging has something to move.
        for (k in 1..2) c.repo.saveTxn(TxnDraft(type = TxnType.EXPENSE, amount = Money(k * 999_00L), at = today.minusDays(k.toLong()).atTime(15, 0), payee = "Croma", accountId = dup, categoryId = shop, tagIds = emptySet(), note = "", countsInCap = true, source = TxnSource.IMPORT))
        // One imported spend that a bank SMS below repeats (R3-7).
        c.repo.saveTxn(TxnDraft(type = TxnType.EXPENSE, amount = Money(777_00), at = today.minusDays(1).atTime(18, 0), payee = "Sample Store", accountId = card, categoryId = shop, tagIds = emptySet(), note = "", countsInCap = true, source = TxnSource.IMPORT))
        // A long payee name, to check rows shorten it with an ellipsis.
        c.repo.saveTxn(TxnDraft(type = TxnType.EXPENSE, amount = Money(1_23_456_00), at = today.atTime(13, 42), payee = "A very long sample merchant name that will not fit on one line", accountId = card, categoryId = shop, tagIds = setOf(tagWork), note = "", countsInCap = true))
        c.repo.setBalance(card, Money(18_240_00))
        var k = 1L
        for (t in c.db.wealth().types().take(8)) {
            c.repo.saveHolding(HoldingEntity(assetTypeId = t.id, name = "Sample ${t.name}", investedPaise = k * 25_000_00, reachable = k % 3 == 0L), Money(k * 27_500_00))
            k++
        }
        c.repo.saveRecurring(RecurringEntity(name = "Gym", kind = RecurringKind.SUBSCRIPTION, amountPaise = 1_500_00, categoryId = cat("Health"), dayOfMonth = 5, startDate = today.minusMonths(3).withDayOfMonth(5).toString(), autoPost = false), emptyList())
        if (withSms) {
            val senders = listOf("VM-HDFCBK", "AD-ICICIB", "VM-SBIINB").map { c.sms.senderKey(it) }
            c.repo.putSetting(Settings.SMS_ENABLED, "1")
            c.repo.putSetting(Settings.SMS_SENDERS, senders.joinToString(","))
            val iso = today.toString()
            val y = today.minusDays(1)
            val ddMMyy = today.format(DateTimeFormatter.ofPattern("dd-MM-yy"))
            val ddMMMyy = today.format(DateTimeFormatter.ofPattern("dd-MMM-yy", Locale.ENGLISH))
            val t0 = System.currentTimeMillis()
            c.sms.ingest("VM-HDFCBK", "Spent Rs.1,299 On HDFC Bank Card 4417 At MYNTRA On $iso:10:15:00.Not You? Call 18002323232", t0 - 60_000)
            c.sms.ingest("VM-HDFCBK", "Spent Rs.777 On HDFC Bank Card 4417 At SAMPLE STORE On $y:18:02:11.Not You? Call 18002323232", c.clock.millis(y.atTime(18, 2)))
            c.sms.ingest("VM-HDFCBK", "Rs 299.00 refunded to your HDFC Bank Card 4417 by AMAZON on $ddMMyy", t0 - 50_000)
            c.sms.ingest("VM-HDFCBK", "Payment of Rs 5,000.00 has been received on your HDFC Bank Credit Card XX4417 on $ddMMyy. Thank you.", t0 - 40_000)
            c.sms.ingest("AD-ICICIB", "INR 2,499.00 spent using ICICI Bank Card XX9021 on $ddMMMyy on Amazon. Avl Limit: INR 1,23,456.00. If not you, call 1800 2662", t0 - 30_000)
            c.sms.ingest("VM-HDFCBK", "Update! INR 85,000.00 deposited in HDFC Bank A/c XX2207 on ${ddMMMyy.uppercase()} for NEFT Cr-SAMPLE EMPLOYER PVT LTD-SALARY. Avl bal INR 2,31,500.00", t0 - 20_000)
        }
        // Month-end balances from bank SMS, so the Wealth chart has known points (R3-42, R4-3).
        for (m in 1L..7L) {
            val end = YearMonth.from(today.minusMonths(m)).atEndOfMonth()
            val at = c.clock.millis(end.atTime(20, 0))
            fun bal(bank: String, last4: String, paise: Long) = c.db.sms().insert(SmsRecordEntity(
                sender = "VM-SAMPLE", body = "Sample balance $bank $last4 $end", bodyHash = "sample-$bank-$last4-$end", receivedAt = at,
                status = SmsStatus.DISMISSED, bank = bank, type = null, amountPaise = null, last4 = last4, instrument = "BANK", payee = null, ref = null, balancePaise = paise,
            ))
            bal("HDFC", "2207", (1_80_000_00L + (7 - m) * 7_000_00L))
            bal("KOTAK", "1188", (90_000_00L + (7 - m) * 4_000_00L))
        }
        c.repo.recordSnapshot()
        c.repo.backfillHistory()
        c.repo.relinkImported()
        Ids(salary, rent, sbi, axis, card, icici, dup, au, food, shop)
    }
}
