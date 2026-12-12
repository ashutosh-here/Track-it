package app.trackit.core.axio

import app.trackit.core.model.AccountKind
import app.trackit.core.model.TxnType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** R2-4, R2-10, R2-11, R2-13 on an export shaped like a real one. */
class AxioImporterTest {
    private val file = AxioReader.read(javaClass.getResource("/messy/axio-sample.csv")!!.readText())
    private val plan = AxioMapper.plan(file, listOf("Rent", "Groceries", "Salary", "Miscellaneous"))
    private fun at(day: String) = plan.txns.filter { it.at.toLocalDate().toString() == day }

    @Test fun incomeByCategory() {
        // INCOME is "No" on every row, as in real exports; the category decides.
        assertEquals(TxnType.INCOME, at("2026-07-30").single().type)
        assertEquals(TxnType.INCOME, at("2026-07-31").single().type) // CREDIT
        assertEquals(TxnType.TRANSFER, at("2026-08-02").single().type) // ACCOUNT TRANSFER
        assertEquals(TxnType.REFUND, at("2026-08-03").single().type) // REFUND
        assertEquals(TxnType.INCOME, at("2026-08-04").single().type) // INVESTMENT RETURNS
        assertEquals(TxnType.REFUND, at("2026-08-05").single().type) // a credit in a spending category
        // The card bill: bank debit and card credit join into one payment, counted nowhere.
        val bill = at("2026-07-25")
        assertEquals(1, bill.size)
        assertEquals(TxnType.CARD_PAYMENT, bill.single().type)
        assertEquals("4417", bill.single().toAccount?.last4)
        assertEquals(0, plan.txns.count { it.type == TxnType.INCOME && it.at.toLocalDate().toString() == "2026-08-02" })
    }

    @Test fun placeholderPlace() {
        val cash = at("2026-06-12").single()
        assertEquals("Sabzi market", cash.payee)
        assertTrue(cash.payeeIsPlaceholder)
        assertEquals("", cash.note)
        val maid = at("2026-07-14").single()
        assertEquals("Maid", maid.payee) // no note: the category name
        assertEquals("Ro recharge", at("2026-07-16").single().payee)
        assertEquals("Electricity", at("2026-08-06").single().payee) // "E"
        assertFalse(plan.txns.any { it.payee.equals("CASH SPENT", true) || it.payee == "UPI" })
    }

    @Test fun cashSpendsGoToCash() {
        val c = at("2026-07-15").single()
        assertEquals(AccountKind.CASH, c.account?.kind)
        assertEquals(TxnType.EXPENSE, c.type)
        assertTrue(c.countsInCap)
    }

    @Test fun unknownAccountsAreNotBanks() {
        val swiggy = at("2026-07-21").single()
        assertNotNull(swiggy.account)
        assertFalse(swiggy.account!!.known)
        assertEquals("Swiggy Money", swiggy.account!!.label)
        assertEquals(1, plan.accounts.count { !it.known })
        // Masked card digits stay unknown digits, not a new number.
        assertNull(at("2026-08-07").single().account?.last4)
    }

    @Test fun categoryPlan() {
        assertEquals(listOf("Maid", "Ro recharge", "Food and drinks", "AI", "Investment returns", "Electricity", "Subscriptions"), plan.preview.newCategories)
    }
}
