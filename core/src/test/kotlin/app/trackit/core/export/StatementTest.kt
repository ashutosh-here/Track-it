package app.trackit.core.export

import app.trackit.core.model.Money
import app.trackit.core.model.TxnType
import app.trackit.core.period.DateRange
import java.time.LocalDate
import java.time.LocalDateTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class StatementTest {
    private fun line(at: String, type: TxnType, payee: String, cat: String?, catId: Long?, amt: Long, tags: Map<Long, String> = emptyMap(), note: String = "") =
        StatementLine(LocalDateTime.parse(at), type, payee, "HDFC Card ··7788", cat, catId, tags.values.toList(), tags.keys, note, Money(amt * 100))

    private val lines = listOf(
        line("2026-12-11T13:42", TxnType.EXPENSE, "Swiggy", "Food", 1, 389, mapOf(10L to "Friends"), "team lunch"),
        line("2026-12-10T19:05", TxnType.EXPENSE, "Amazon", "Shopping", 2, 1_320, mapOf(11L to "Gift"), "for Riya"),
        line("2026-12-10T20:00", TxnType.REFUND, "Amazon", "Shopping", 2, 320),
        line("2026-12-01T08:30", TxnType.INCOME, "ACME TECH", "Salary", 9, 96_000),
        line("2026-12-09T09:15", TxnType.CARD_PAYMENT, "Credit card bill", null, null, 24_310),
        line("2026-11-30T10:00", TxnType.EXPENSE, "Rent", "Rent", 3, 8_800),
    )
    private val dec = DateRange(LocalDate.parse("2026-12-01"), LocalDate.parse("2026-12-31"))

    @Test fun totalsSummaryAndEveryRowWithDetails() {
        val s = Statement.build(lines, StatementOptions(dec))
        assertEquals(Money(1_389_00), s.spent)
        assertEquals(Money(96_000_00), s.cameIn)
        assertEquals(Money(94_611_00), s.leftOver)
        assertEquals(listOf("Shopping", "Food"), s.categories.map { it.name })
        assertEquals(4, s.lines.size)
        val swiggy = s.lines.first()
        assertEquals("Swiggy", swiggy.payee); assertEquals("team lunch", swiggy.note); assertEquals(listOf("Friends"), swiggy.tags)
        assertTrue(s.lines.none { it.type == TxnType.CARD_PAYMENT })
    }

    @Test fun filtersNarrowRowsAndTotals() {
        val byTag = Statement.build(lines, StatementOptions(dec, tagIds = setOf(11)))
        assertEquals(listOf("Amazon"), byTag.lines.map { it.payee })
        assertEquals(Money(1_320_00), byTag.spent)
        val byCat = Statement.build(lines, StatementOptions(dec, categoryIds = setOf(1), includeIncome = false))
        assertEquals(Money(389_00), byCat.spent)
        assertEquals(Money(0), byCat.cameIn)
    }

    @Test fun movesListedOnlyWhenChosenAndNeverInTotals() {
        val s = Statement.build(lines, StatementOptions(dec, includeMoves = true))
        assertTrue(s.lines.any { it.type == TxnType.CARD_PAYMENT })
        assertEquals(Money(1_389_00), s.spent)
    }

    @Test fun printedTextHasSummaryFirstThenEveryDetail() {
        val t = StatementText.of(Statement.build(lines, StatementOptions(dec, includeMoves = true), listOf("Food")))
        assertEquals("1 to 31 Dec 2026", t.subtitle)
        assertEquals("Only: Food", t.filters)
        assertEquals(listOf("Spent" to "₹1,389", "Came in" to "₹96,000", "Left over" to "₹94,611"), t.totals)
        val swiggy = t.rows.first { it.payee == "Swiggy" }
        assertEquals(PrintRow("11 Dec 2026", "Swiggy", "team lunch", "HDFC Card ··7788", "Food #Friends", "₹389"), swiggy)
        assertEquals("+₹96,000", t.rows.first { it.payee == "ACME TECH" }.amount)
        assertEquals("Card payment", t.rows.first { it.payee == "Credit card bill" }.categoryAndTags)
        assertEquals("Refund · Shopping", t.rows.first { it.amount == "+₹320" }.categoryAndTags)
        assertTrue(t.footer.startsWith("5 transactions"))
    }
}
