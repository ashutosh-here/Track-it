package app.trackit.core.axio

import app.trackit.core.model.AccountKind
import app.trackit.core.model.CategoryKind
import app.trackit.core.model.Money
import app.trackit.core.model.TxnType
import java.time.LocalDate
import java.time.LocalTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AxioTest {
    private val text = javaClass.getResource("/axio/sample.csv")!!.readText()
    private val file = AxioReader.read(text)
    private fun row(place: String) = file.rows.single { it.place == place }

    @Test fun readsRowsSkipsPreambleFooterAndBadRows() {
        assertEquals(10, file.rows.size)
        assertEquals(1, file.skipped)
        val swiggy = row("SWIGGY")
        assertEquals(Money(48_650), swiggy.amount)
        assertEquals(LocalTime.of(13, 42), swiggy.time)
        assertEquals(listOf("Friends", "Online"), swiggy.tags)
        assertEquals("Dinner, with \"quotes\"", swiggy.note)
        assertEquals(listOf("Flat", "Home"), row("D MART").tags)
    }

    @Test fun rejectsOtherFiles() {
        assertFailsWith<NotAnAxioExport> { AxioReader.read("a,b,c\n1,2,3\n") }
    }

    @Test fun mapsTypesPerIm3() {
        val plan = AxioMapper.plan(file, listOf("Rent", "Food and drinks", "Groceries", "Salary"))
        fun t(place: String) = plan.txns.single { it.payee == place }
        assertEquals(TxnType.EXPENSE, t("SWIGGY").type); assertTrue(t("SWIGGY").countsInCap)
        assertEquals(TxnType.CARD_PAYMENT, t("CREDIT CARD BILL PAYMENT").type)
        assertEquals(TxnType.TRANSFER, t("SELF").type)
        assertEquals(TxnType.EXPENSE, t("GIFT FOR COUSIN").type); assertFalse(t("GIFT FOR COUSIN").countsInCap)
        assertEquals(TxnType.INCOME, t("SAMPLE EMPLOYER LTD").type)
        assertEquals(CategoryKind.INCOME, t("SAMPLE EMPLOYER LTD").categoryKind)
        assertEquals(TxnType.REFUND, t("STEAM").type)
        assertEquals(TxnType.TRANSFER, t("FRIEND").type)
        assertNull(t("SELF").category)
    }

    @Test fun matchesCategoriesIgnoringCaseAndPunctuation() {
        val plan = AxioMapper.plan(file, listOf("Rent", "Food and drinks", "groceries"))
        assertEquals("Food and drinks", plan.txns.single { it.payee == "SWIGGY" }.category)
        assertEquals("groceries", plan.txns.single { it.payee == "D MART" }.category)
        assertEquals(listOf("Shopping", "Salary"), plan.preview.newCategories)
    }

    @Test fun unknownCategoryUsesLearnedChoice() {
        val plan = AxioMapper.plan(file, emptyList()) { payee -> if (payee.contains("rajesh")) "Groceries" else null }
        val r = plan.txns.single { it.payee == "rajesh.kirana@okaxis" }
        assertEquals("Groceries", r.category)
        assertFalse(r.categoryFromSource)
    }

    @Test fun previewCounts() {
        val p = AxioMapper.plan(file, emptyList()).preview
        assertEquals(10, p.total)
        assertEquals(5, p.expenses)
        assertEquals(1, p.income)
        assertEquals(2, p.transfers)
        assertEquals(1, p.refunds)
        assertEquals(1, p.cardBills)
        assertEquals(LocalDate.of(2026, 1, 1), p.first)
        assertEquals(LocalDate.of(2026, 1, 30), p.last)
        assertEquals(listOf("Flat", "Friends", "Online", "Home"), p.tags)
    }

    @Test fun importKeysAreStableAndUnique() {
        val a = AxioMapper.plan(file, emptyList()).txns.map { it.importKey }
        val b = AxioMapper.plan(AxioReader.read(text), emptyList()).txns.map { it.importKey }
        assertEquals(a, b)
        assertEquals(a.size, a.toSet().size)
    }

    @Test fun parsesAccounts() {
        val hdfc = AccountParser.parse("HDFC credit 2222")!!
        assertEquals("HDFC Card 2222", hdfc.label); assertEquals(AccountKind.CREDIT_CARD, hdfc.kind); assertEquals("2222", hdfc.last4)
        val axis = AccountParser.parse("Axis Bank  1111")!!
        assertEquals("Axis 1111", axis.label); assertEquals("Axis", axis.bank); assertEquals(AccountKind.BANK, axis.kind)
        assertEquals(AccountKind.CASH, AccountParser.parse("Cash")!!.kind)
        assertNull(AccountParser.parse("  "))
    }

    @Test fun displayNames() {
        assertEquals("Food and drinks", AxioMapper.displayName("FOOD & DRINKS"))
        assertEquals("Ro recharge", AxioMapper.displayName("RO RECHARGE"))
    }

    private fun csv(vararg rows: String) = "\"DATE\",\"TIME\",\"PLACE\",\"AMOUNT\",\"DR/CR\",\"ACCOUNT\",\"EXPENSE\",\"INCOME\",\"CATEGORY\",\"TAGS\",\"NOTE\"\n" + rows.joinToString("\n")

    @Test fun cardBillLoggedAsSpendIsNotCountedTwice() {
        val f = AxioReader.read(csv(
            "\"2026-02-10\",\"09:00 AM\",\"CRED\",\"24,310\",\"DR\",\"SBI  3301\",\"Yes\",\"'-\",\"BILLS\",\"\",\"\"",
            "\"2026-02-10\",\"09:20 AM\",\"PAYMENT RECEIVED\",\"24,310\",\"CR\",\"HDFC credit 7788\",\"'-\",\"No\",\"OTHERS\",\"\",\"\"",
            "\"2026-02-11\",\"01:00 PM\",\"SWIGGY\",\"400\",\"DR\",\"HDFC credit 7788\",\"Yes\",\"'-\",\"FOOD\",\"\",\"\"",
        ))
        val p = AxioMapper.plan(f, emptyList())
        assertEquals(2, p.txns.size)
        val bill = p.txns.single { it.payee == "CRED" }
        assertEquals(TxnType.CARD_PAYMENT, bill.type)
        assertFalse(bill.countsInCap)
        assertEquals("7788", bill.toAccount?.last4)
        assertEquals(1, p.preview.cardBills)
        assertEquals(1, p.preview.expenses)
    }

    @Test fun ownTransferPairBecomesOneAndStrangersAreOnlyAsked() {
        val f = AxioReader.read(csv(
            "\"2026-03-01\",\"10:00 AM\",\"SELF\",\"12,000\",\"DR\",\"HDFC  4410\",\"No\",\"'-\",\"ACCOUNT TRANSFER\",\"\",\"\"",
            "\"2026-03-01\",\"10:10 AM\",\"NEFT CR\",\"12,000\",\"CR\",\"Kotak Bank  6620\",\"'-\",\"No\",\"TRANSFER\",\"\",\"\"",
            "\"2026-03-05\",\"10:00 AM\",\"RAMESH\",\"5,000\",\"DR\",\"HDFC  4410\",\"Yes\",\"'-\",\"FRIENDS\",\"\",\"\"",
            "\"2026-03-05\",\"10:05 AM\",\"SITA\",\"5,000\",\"CR\",\"Kotak Bank  6620\",\"'-\",\"No\",\"TRANSFER\",\"\",\"\"",
        ))
        val p = AxioMapper.plan(f, emptyList())
        assertEquals(3, p.txns.size)
        val self = p.txns.single { it.payee == "SELF" }
        assertEquals(TxnType.TRANSFER, self.type)
        assertEquals("6620", self.toAccount?.last4)
        assertEquals(1, p.preview.joinedTransfers)
        assertEquals(1, p.questions.size)
        assertEquals(TxnType.EXPENSE, p.txns.single { it.payee == "RAMESH" }.type)
    }

    @Test fun reimportKeysStayTheSameAfterLinking() {
        val a = AxioMapper.plan(file, emptyList()).txns.map { it.importKey }
        val b = AxioMapper.plan(AxioReader.read(text), emptyList()).txns.map { it.importKey }
        assertEquals(a, b)
    }
}
