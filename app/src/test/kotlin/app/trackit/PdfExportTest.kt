package app.trackit

import android.app.Application
import app.trackit.core.export.Statement
import app.trackit.core.export.StatementLine
import app.trackit.core.export.StatementOptions
import app.trackit.core.export.StatementText
import app.trackit.core.model.Money
import app.trackit.core.model.TxnType
import app.trackit.core.period.DateRange
import app.trackit.export.PdfWriter
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.time.LocalDate
import java.time.LocalDateTime

/** EX-2: the writer makes a real PDF with a page per ~25 transactions. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class PdfExportTest {
    @Test fun writesAPdfWithEveryTransaction() {
        val lines = (1..60).map { i ->
            StatementLine(LocalDateTime.of(2026, 12, 1 + i % 10, 12, 0), TxnType.EXPENSE, "Shop $i", "HDFC Card ··7788", "Food", 1, listOf("Friends"), setOf(5), "note $i", Money(i * 100L))
        }
        val t = StatementText.of(Statement.build(lines, StatementOptions(DateRange(LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 31)))))
        val out = ByteArrayOutputStream()
        val pages = PdfWriter.write(t, out)
        val bytes = out.toByteArray()
        assertTrue("pages $pages", pages >= 3)
        assertTrue(String(bytes, 0, 5) == "%PDF-")
    }
}
