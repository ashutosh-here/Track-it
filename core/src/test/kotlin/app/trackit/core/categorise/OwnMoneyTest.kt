package app.trackit.core.categorise

import app.trackit.core.axio.AxioMapper
import app.trackit.core.axio.AxioReader
import app.trackit.core.model.Money
import app.trackit.core.model.TxnType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Round 4 (R4-1): deposits paying out and money from the owner's own accounts are not income. Sample names only. */
class OwnMoneyTest {
    @Test fun depositPayoutsAreMoneyBack() {
        assertTrue(OwnMoney.looksLikeMoneyBack("PRIN AND INT AUTO_REDEEM 000012345"))
        assertTrue(OwnMoney.looksLikeMoneyBack("Maturity RD"))
        assertTrue(OwnMoney.looksLikeMoneyBack("FD CLOSURE PROCEEDS"))
        assertTrue(OwnMoney.looksLikeMoneyBack("Redemption of units"))
        assertFalse(OwnMoney.looksLikeMoneyBack("SALARY FOR NOV"))
        assertFalse(OwnMoney.looksLikeMoneyBack("ACME TECH PVT LTD"))
    }

    @Test fun ownerByUpiIdOrFullName() {
        assertTrue(OwnMoney.fromOwner("riyaverma12@okbank", "Riya Verma"))
        assertTrue(OwnMoney.fromOwner("UPI/RIYA VERMA/1234", "Riya Verma"))
        assertTrue(OwnMoney.fromOwner("NEFT-RIYAVERMA-SBIN", "Riya Verma"))
        assertFalse(OwnMoney.fromOwner("amit.k@okbank", "Riya Verma"))
        assertFalse(OwnMoney.fromOwner("RIYA TRADERS", "Riya Verma"))
        assertFalse(OwnMoney.fromOwner("riyaverma12@okbank", null))
        // A first name shorter than 4 letters is too common to trust from a UPI ID alone.
        assertFalse(OwnMoney.fromOwner("ria99@okbank", "Ria Sen"))
        assertTrue(OwnMoney.fromOwnVpa("from riya.v@ybl", setOf("riya.v@ybl")))
    }

    private val csv = """
        "","axio","EXPENSE","REPORT","","","","","","",""
        "Name","Riya Verma","","","","","","","","",""
        "DATE","TIME","PLACE","AMOUNT","DR/CR","ACCOUNT","EXPENSE","INCOME","CATEGORY","TAGS","NOTE"
        "2026-01-31","09:00 AM","ACME TECH PVT LTD","60,000","CR","HDFC Bank  2207","No","No","SALARY","",""
        "2026-01-05","10:00 AM","PRIN AND INT AUTO_REDEEM 0001","1,50,000","CR","HDFC Bank  2207","No","No","CREDIT","",""
        "2026-01-04","11:00 AM","riyaverma12@okbank","1,00,000","CR","HDFC Bank  2207","No","No","CREDIT","",""
        "2026-12-02","12:00 PM","Maturity RD","1,24,125","CR","HDFC Bank  2207","No","No","INVESTMENT RETURNS","",""
        "2026-01-10","01:00 PM","amit.k@okbank","2,000","CR","HDFC Bank  2207","No","No","CREDIT","",""
    """.trimIndent()

    @Test fun importKeepsOnlyRealIncome() {
        val f = AxioReader.read(csv)
        assertEquals("Riya Verma", f.owner)
        val plan = AxioMapper.plan(f, emptyList())
        val income = plan.txns.filter { it.type == TxnType.INCOME }
        assertEquals(listOf("ACME TECH PVT LTD", "amit.k@okbank"), income.map { it.payee }.sorted())
        assertEquals(Money(6_200_000), Money(income.sumOf { it.amount.paise }))
        val moved = plan.txns.filter { it.type == TxnType.TRANSFER }
        assertEquals(3, moved.size)
        // A credit that stays a move on its own is money into its account.
        moved.forEach { assertNull(it.account); assertEquals("2207", it.toAccount?.last4) }
    }
}
