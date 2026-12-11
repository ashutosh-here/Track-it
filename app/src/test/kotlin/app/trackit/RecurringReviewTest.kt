package app.trackit

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import app.trackit.core.model.Money
import app.trackit.data.Clock
import app.trackit.data.RecurringEntity
import app.trackit.data.RecurringKind
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

/** RC-2: an item set to wait for a look shows in Review on its day, and posting or skipping clears it. Sample figures. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class RecurringReviewTest {
    private val zone = ZoneId.of("Asia/Kolkata")
    private var now = at("2026-12-11T12:00")
    private lateinit var c: AppContainer

    private fun at(s: String) = LocalDateTime.parse(s).atZone(zone).toInstant().toEpochMilli()

    @Before fun setUp() = runBlocking {
        c = AppContainer(ApplicationProvider.getApplicationContext(), null, Clock(zone) { now })
        c.repo.seedIfEmpty()
    }

    @Test fun waitingItemShowsOnItsDayAndPostingOrSkippingClearsIt() = runBlocking {
        c.repo.saveRecurring(RecurringEntity(name = "Sample gym", kind = RecurringKind.BILL, amountPaise = 1_500_00, dayOfMonth = 10, startDate = "2026-11-01", autoPost = false), emptyList())
        c.repo.saveRecurring(RecurringEntity(name = "Sample rent", kind = RecurringKind.BILL, amountPaise = 20_000_00, dayOfMonth = 5, startDate = "2026-11-01"), emptyList())
        assertEquals(0, c.repo.postDueRecurring().let { n -> c.db.txns().allWithTags().count { it.txn.payee == "Sample gym" } })
        val due = c.repo.observeDueToReview().first()
        assertEquals(listOf(LocalDate.parse("2026-11-10"), LocalDate.parse("2026-12-10")), due.map { it.due })
        assertTrue(due.all { it.name == "Sample gym" && it.amount == Money(1_500_00) })

        assertTrue(c.repo.postDue(due[1].recurringId, due[1].due))
        c.repo.skipDue(due[0].recurringId, due[0].due)
        assertEquals(emptyList<Any>(), c.repo.observeDueToReview().first())
        assertEquals(1, c.db.txns().allWithTags().count { it.txn.payee == "Sample gym" })
    }
}
