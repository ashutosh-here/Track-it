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
        assertEquals(TxnType.TRANSFER, t("CREDIT CARD BILL PAYMENT").type)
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
        assertEquals(3, p.transfers)
        assertEquals(1, p.refunds)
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
        assertEquals(AccountRef("HDFC Card", "HDFC", AccountKind.CREDIT_CARD, "2222"), AccountParser.parse("HDFC credit 2222"))
        assertEquals(AccountRef("Axis Bank", "Axis Bank", AccountKind.BANK, "1111"), AccountParser.parse("Axis Bank  1111"))
        assertEquals(AccountKind.CASH, AccountParser.parse("Cash")!!.kind)
        assertNull(AccountParser.parse("  "))
    }

    @Test fun displayNames() {
        assertEquals("Food and drinks", AxioMapper.displayName("FOOD & DRINKS"))
        assertEquals("Ro recharge", AxioMapper.displayName("RO RECHARGE"))
    }
}
