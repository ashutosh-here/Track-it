package app.trackit

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import app.trackit.core.model.AccountKind
import app.trackit.core.model.TxnType
import app.trackit.data.Clock
import app.trackit.data.NoteKind
import app.trackit.data.ReviewChoice
import app.trackit.data.Settings
import app.trackit.data.SmsStatus
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDateTime
import java.time.ZoneId

/** SM-8, SM-11, SM-12, SM-13, SM-14 on a real Room database. All messages are made-up samples. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class SmsLinkingTest {
    private val zone = ZoneId.of("Asia/Kolkata")
    private lateinit var c: AppContainer

    private fun at(s: String) = LocalDateTime.parse(s).atZone(zone).toInstant().toEpochMilli()

    private val sbiCardBill = "VM-SBIINB" to "Rs 24,310.00 debited from A/c XX3301 on 09-12-26 towards HDFC Bank Credit Card XX7788. Avl Bal Rs 41,200.00"
    private val hdfcCardPaid = "AD-HDFCBK" to "Payment of Rs 24,310.00 has been received on your HDFC Bank Credit Card XX7788 on 09-12-26. Thank you."
    private val hdfcSelf = "AD-HDFCBK" to "Rs.12,000.00 debited from A/c XX4410 on 05-12-26 to A/c XX6620 (self transfer) IMPS Ref 434599990001"
    private val kotakOwn = "VM-KOTAKB" to "Rs.12,000.00 credited to A/c XX6620 on 05-12-26 by NEFT from own HDFC A/c XX4410. Avl Bal Rs.80,000.00"
    private val cardSpend = "VM-HDFCBK" to "Spent Rs.2,150 On HDFC Bank Card 7788 At CROMA On 2026-12-06:18:02:11.Not You? Call 18002323232"
    private fun toRamesh(d: String) = "AD-HDFCBK-S" to "Sent Rs.5000.00\nFrom HDFC Bank A/C *4410\nTo RAMESH K\nOn $d\nRef 4345123400${d.take(2)}"
    private fun fromSita(d: String) = "VM-AXISBK" to "INR 5000.00 credited\nA/c no. XX4567\n$d, 10:15:22 IST\nUPI/P2A/43451234${d.take(2)}75/SITA M\n- Axis Bank"
    private fun salary(amount: String, date: String) = "AX-HDFCBK" to "Update! INR $amount deposited in HDFC Bank A/c XX1234 on $date for NEFT Cr-CITI0000001-ACME TECHNOLOGIES PVT LTD-SALARY. Avl bal INR 1,23,456.78"

    @Before fun setUp() = runBlocking {
        c = AppContainer(ApplicationProvider.getApplicationContext(), null, Clock(zone) { at("2026-12-11T12:00") })
        c.repo.seedIfEmpty()
        val banks = listOf("VM-SBIINB", "AD-HDFCBK", "VM-KOTAKB", "VM-AXISBK").map { c.sms.senderKey(it) }
        c.repo.putSetting(Settings.SMS_ENABLED, "1")
        c.repo.putSetting(Settings.SMS_SENDERS, banks.joinToString(","))
    }

    private fun ingest(m: Pair<String, String>, time: String) = runBlocking { c.sms.ingest(m.first, m.second, at(time)) }
    private fun txns() = c.db.txns().all()
    private fun sms() = c.db.sms().all()
    private fun account(id: Long?) = id?.let { c.db.accounts().get(it) }

    @Test fun cardBillDebitAndCardCreditBecomeOneCardPayment() {
        ingest(sbiCardBill, "2026-12-09T10:00")
        ingest(hdfcCardPaid, "2026-12-09T10:04")
        val t = txns().single()
        assertEquals(TxnType.CARD_PAYMENT, t.type)
        assertNull(t.categoryId)
        assertEquals("SBI", account(t.accountId)!!.bank)
        assertEquals(AccountKind.CREDIT_CARD, account(t.toAccountId)!!.kind)
        assertTrue(sms().none { it.status == SmsStatus.PENDING })
    }

    @Test fun cardCreditFirstThenDebitStillOneCardPayment() {
        ingest(hdfcCardPaid, "2026-12-09T10:00")
        ingest(sbiCardBill, "2026-12-09T10:30")
        val t = txns().single()
        assertEquals(TxnType.CARD_PAYMENT, t.type)
        assertNotNull(t.accountId); assertNotNull(t.toAccountId)
    }

    @Test fun cardPurchaseIsStillASpend() {
        ingest(cardSpend, "2026-12-06T18:02")
        val r = sms().single()
        assertEquals(SmsStatus.PENDING, r.status)
        assertEquals(TxnType.EXPENSE, r.type)
        assertNull(r.linkType)
    }

    @Test fun selfTransferBecomesOneTransferAndNotAnExpense() {
        ingest(hdfcSelf, "2026-12-05T10:00")
        ingest(kotakOwn, "2026-12-05T10:06")
        val t = txns().single()
        assertEquals(TxnType.TRANSFER, t.type)
        assertEquals("HDFC", account(t.accountId)!!.bank)
        assertEquals("6620", account(t.toAccountId)!!.last4)
        assertTrue(sms().none { it.status == SmsStatus.PENDING })
    }

    @Test fun secondSideOfAMoveUpdatesTheFirstNotification() = runBlocking {
        val first = ingest(hdfcSelf, "2026-12-05T10:00")!!
        val second = ingest(kotakOwn, "2026-12-05T10:06")!!
        val shown = c.sms.toNotify(second).single()
        val n = c.sms.describe(shown)!!
        assertEquals(NoteKind.TRANSFER, n.kind)
        assertEquals("Kotak Bank ·6620", n.toAccount)
        assertTrue(shown == first || shown == second)
        assertEquals(setOf(first, second), c.sms.joinedWith(second).toSet())
    }

    @Test fun strangerPairIsOnlyAQuestionAndNoIsRemembered() = runBlocking {
        ingest(toRamesh("06/12/26"), "2026-12-06T10:00")
        val credit = ingest(fromSita("06-12-26"), "2026-12-06T10:15")!!
        val q = c.db.sms().get(credit)!!
        assertEquals(TxnType.TRANSFER, q.linkType)
        assertTrue(!q.linkSure)
        assertTrue(txns().isEmpty())
        assertEquals(NoteKind.QUESTION, c.sms.describe(credit)!!.kind)

        c.sms.answer(credit, false)
        assertNull(c.db.sms().get(credit)!!.linkType)
        assertEquals(2, c.db.sms().pending().size)

        ingest(toRamesh("07/12/26"), "2026-12-07T10:00")
        val again = ingest(fromSita("07-12-26"), "2026-12-07T10:10")!!
        assertNull("a remembered no is not asked again", c.db.sms().get(again)!!.linkType)
    }

    @Test fun answeringYesJoinsThePair() = runBlocking {
        ingest(toRamesh("06/12/26"), "2026-12-06T10:00")
        val credit = ingest(fromSita("06-12-26"), "2026-12-06T10:15")!!
        c.sms.answer(credit, true)
        assertEquals(TxnType.TRANSFER, txns().single().type)
        assertTrue(c.db.sms().pending().isEmpty())
    }

    @Test fun notACardBillSplitsItBackAndIsRemembered() = runBlocking {
        val id = ingest(sbiCardBill, "2026-12-09T10:00")!!
        ingest(hdfcCardPaid, "2026-12-09T10:04")
        assertEquals(NoteKind.CARD_PAYMENT, c.sms.describe(id)!!.kind)
        assertTrue(c.sms.unlink(id))
        assertTrue(txns().isEmpty())
        assertEquals(2, c.db.sms().pending().size)
        assertNull(c.db.sms().get(id)!!.linkType)
    }

    @Test fun aFirstSalaryCreditIsSuggestedAsSalary() = runBlocking {
        val id = ingest(salary("85,000.00", "01-DEC-26"), "2026-12-01T09:00")!!
        val r = c.db.sms().get(id)!!
        assertEquals("Salary", r.suggestedCategoryId?.let { c.db.categories().get(it)?.name })
        assertEquals("still waits for a look the first time", SmsStatus.PENDING, r.status)
    }

    @Test fun salaryIsRecognisedBySenderAndAccountWhateverTheAmount() = runBlocking {
        val first = ingest(salary("85,000.00", "01-DEC-26"), "2026-12-01T09:00")!!
        val salaryCat = c.db.categories().all().first { it.name == "Salary" }
        c.sms.confirm(first, ReviewChoice(TxnType.INCOME, salaryCat.id, emptySet(), c.db.sms().get(first)!!.payee!!))
        val next = ingest(salary("86,500.00", "01-JAN-27"), "2027-01-01T09:00")!!
        val r = c.db.sms().get(next)!!
        assertEquals("taken as before without asking", SmsStatus.CONFIRMED, r.status)
        val t = c.db.txns().get(r.txnId!!)!!
        assertEquals(TxnType.INCOME, t.type)
        assertEquals(salaryCat.id, t.categoryId)
        assertEquals(86_500_00L, t.amountPaise)
    }

    @Test fun notificationWordsFollowTheKind() = runBlocking {
        val id = ingest(sbiCardBill, "2026-12-09T10:00")!!
        ingest(hdfcCardPaid, "2026-12-09T10:04")
        val l = app.trackit.sms.Notifier.lines(c.sms.describe(id)!!)
        assertTrue(l.title, l.title.startsWith("₹24,310") && l.title.endsWith("bill paid"))
        assertTrue(l.text, l.text.contains("not counted as a spend"))
        assertEquals(listOf("Not a card bill", "Looks right"), l.actions.map { it.first })

        val spend = ingest(cardSpend, "2026-12-06T18:02")!!
        val s = app.trackit.sms.Notifier.lines(c.sms.describe(spend)!!)
        assertEquals("₹2,150 at Croma", s.title)
        assertEquals(listOf("Change category", "Looks right"), s.actions.map { it.first })
        assertTrue(app.trackit.sms.Notifier.wanted(NoteKind.SPEND, true, "SPENDS"))
        assertTrue(!app.trackit.sms.Notifier.wanted(NoteKind.CARD_PAYMENT, true, "SPENDS"))
        assertTrue(!app.trackit.sms.Notifier.wanted(NoteKind.SPEND, false, null))
    }

    @Test fun spendNotificationShowsTheMonthAgainstTheCap() = runBlocking {
        c.repo.savePlan(app.trackit.core.plan.MonthPlan(java.time.YearMonth.of(2026, 12), app.trackit.core.model.Money(100_000_00), app.trackit.core.model.Money(35_000_00), 30, 50, 20))
        val spend = ingest(cardSpend, "2026-12-06T18:02")!!
        val l = app.trackit.sms.Notifier.lines(c.sms.describe(spend)!!, c.repo.freeToSpendNow())
        assertEquals("₹32,850 left to spend this month of ₹35,000", l.capLine)
        val pay = ingest(salary("1,20,000.00", "01-12-26"), "2026-12-01T10:00")!!
        assertNull(app.trackit.sms.Notifier.lines(c.sms.describe(pay)!!, c.repo.freeToSpendNow()).capLine)
    }
}
