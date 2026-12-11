package app.trackit

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import app.trackit.core.model.Money
import app.trackit.core.model.TxnType
import app.trackit.data.AssetGroup
import app.trackit.data.Clock
import app.trackit.data.HoldingEntity
import app.trackit.data.RecurringEntity
import app.trackit.data.RecurringKind
import app.trackit.ui.screen.ReportVm
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDateTime
import java.time.YearMonth
import java.time.ZoneId

/** WL-2, WL-3, WL-4, WL-5 and the report's invested figure (PL-6) on a real Room database. Sample figures only. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class WealthRepoTest {
    private val zone = ZoneId.of("Asia/Kolkata")
    private var now = at("2026-12-11T12:00")
    private lateinit var c: AppContainer

    private fun at(s: String) = LocalDateTime.parse(s).atZone(zone).toInstant().toEpochMilli()
    private fun r(n: Long) = Money(n * 100)

    @Before fun setUp() = runBlocking {
        c = AppContainer(ApplicationProvider.getApplicationContext(), null, Clock(zone) { now })
        c.repo.seedIfEmpty()
    }

    private fun typeId(name: String) = c.db.wealth().types().first { it.name == name }.id

    @Test fun newHoldingStartsWithOneSnapshot() = runBlocking {
        val id = c.repo.saveHolding(HoldingEntity(assetTypeId = typeId("Fixed deposit"), name = "Sample FD", investedPaise = r(50_000).paise), r(51_200))
        val v = c.db.wealth().valuesFor(id).single()
        assertEquals("2026-12-11", v.date)
        assertEquals(r(51_200).paise, v.valuePaise)
        assertEquals(r(50_000).paise, v.addedPaise)
    }

    @Test fun editingOnALaterDayAddsASnapshotWithTheExtraAsPutIn() = runBlocking {
        val id = c.repo.saveHolding(HoldingEntity(assetTypeId = typeId("Gold or silver"), name = "Sample gold", investedPaise = r(20_000).paise), null)
        now = at("2027-01-03T09:00")
        val h = c.db.wealth().holding(id)!!
        c.repo.saveHolding(h.copy(investedPaise = r(25_000).paise), r(27_000))
        val vs = c.db.wealth().valuesFor(id)
        assertEquals(listOf("2026-12-11", "2027-01-03"), vs.map { it.date })
        assertEquals(r(5_000).paise, vs.last().addedPaise)
        assertEquals(r(27_000).paise, vs.last().valuePaise)
    }

    @Test fun sipPostsIntoItsHoldingAndCountsAsInvestedInTheReport() = runBlocking {
        val sip = RecurringEntity(name = "Sample index fund", kind = RecurringKind.INVESTMENT, amountPaise = r(5_000).paise, dayOfMonth = 15, startDate = "2026-12-12")
        val id = c.repo.saveHolding(HoldingEntity(assetTypeId = typeId("Mutual fund or SIP"), name = "Sample index fund", investedPaise = r(60_000).paise), r(66_000), sip)
        now = at("2026-12-16T08:00")
        c.repo.postDueRecurring()
        assertEquals(r(65_000).paise, c.db.wealth().holding(id)!!.investedPaise)
        assertEquals(r(71_000).paise, c.db.wealth().valuesFor(id).last().valuePaise)
        val t = c.db.txns().all().single { it.recurringId != null }
        assertEquals(TxnType.TRANSFER, t.type)
        assertEquals(r(5_000), ReportVm.investedIn(YearMonth.of(2026, 12), c.db.wealth().values()))
    }

    @Test fun deletingAHoldingKeepsItsSipWithNoHolding() = runBlocking {
        val sip = RecurringEntity(name = "Sample fund", kind = RecurringKind.INVESTMENT, amountPaise = r(2_000).paise, dayOfMonth = 20, startDate = "2026-12-12")
        val id = c.repo.saveHolding(HoldingEntity(assetTypeId = typeId("Mutual fund or SIP"), name = "Sample fund", investedPaise = r(10_000).paise), null, sip)
        c.repo.deleteHolding(id)
        assertNull(c.db.wealth().holding(id))
        assertNull(c.db.recurring().all().single().rule.holdingId)
        assertEquals(0, c.db.wealth().valuesFor(id).size)
    }

    @Test fun ownTypeIsAddedOnce() = runBlocking {
        val a = c.repo.addAssetType("Art", AssetGroup.OTHER)
        val b = c.repo.addAssetType("  art ", AssetGroup.OTHER)
        assertEquals(a, b)
    }
}
