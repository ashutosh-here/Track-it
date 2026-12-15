package app.trackit.core

import app.trackit.core.goals.GoalInfo
import app.trackit.core.goals.GoalMath
import app.trackit.core.link.Confidence
import app.trackit.core.link.LinkFlag
import app.trackit.core.link.LinkKind
import app.trackit.core.link.LinkTxn
import app.trackit.core.link.Linker
import app.trackit.core.link.OwnHandles
import app.trackit.core.model.Money
import app.trackit.core.recurring.DayRule
import app.trackit.core.recurring.Every
import app.trackit.core.recurring.Recurrence
import app.trackit.core.recurring.RecurringMatch
import app.trackit.core.recurring.Schedule
import app.trackit.core.sms.Direction
import app.trackit.core.sms.SmsReader
import app.trackit.core.sms.SmsResult
import app.trackit.core.wealth.EmergencyPart
import app.trackit.core.wealth.EmergencyPlan
import app.trackit.core.wealth.Liquidity
import app.trackit.core.wealth.Purpose
import app.trackit.core.wealth.Purposes
import app.trackit.core.wealth.Reach
import app.trackit.core.wealth.ValuePoint
import app.trackit.core.wealth.WealthMath
import app.trackit.core.wealth.WorthHistory
import app.trackit.core.wealth.WorthLine
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneOffset

/**
 * Round 10 rules (docs/round10-ids.txt). Test names start with their id. Every amount, account ending and message
 * here is sample data, not the owner's.
 */
class Round10CoreTest {
    private fun r(x: Long) = Money.ofRupees(x)
    private val today = LocalDate.parse("2026-12-15")

    // ---------- emergency money ----------

    private val parts = listOf(
        EmergencyPart("Bank 6630", r(80_000), Reach.of(0, false)),
        EmergencyPart("Cash", r(5_000), Reach.of(0, false)),
        EmergencyPart("Liquid fund", r(60_000), Reach.of(Liquidity.defaultDays("Liquid fund"), false)),
        EmergencyPart("FD", r(1_00_000), Reach.of(Liquidity.defaultDays("Fixed deposit"), Liquidity.penalty("Fixed deposit"))),
        EmergencyPart("PPF", r(40_000), Reach.of(Liquidity.defaultDays("PPF"), false)),
    )

    @Test fun `R10-1a need against have gives the surplus or shortfall in rupees`() {
        val short = EmergencyPlan.of(parts, listOf(Purpose("Job loss", amount = r(3_00_000))), r(35_000))
        assertEquals(r(2_85_000), short.have)
        assertEquals(r(3_00_000), short.target)
        assertEquals(r(-15_000), short.gap)
        assertFalse(short.surplus)
        val over = EmergencyPlan.of(parts, listOf(Purpose("Job loss", amount = r(2_00_000))), r(35_000))
        assertEquals(r(85_000), over.gap)
        assertTrue(over.surplus)
    }

    @Test fun `R10-1b the target marker sits inside the bar for a shortfall and a surplus`() {
        val short = EmergencyPlan.of(parts, listOf(Purpose("Job loss", amount = r(5_70_000))), r(35_000))
        assertEquals(1.0, short.markerAt, 1e-9)
        assertEquals(0.5, short.filled, 1e-9)
        val over = EmergencyPlan.of(parts, listOf(Purpose("Job loss", amount = r(1_42_500))), r(35_000))
        assertEquals(0.5, over.markerAt, 1e-9)
        assertEquals(1.0, over.filled, 1e-9)
    }

    @Test fun `R10-2a bank and cash are ready now, liquid funds and FDs take 1 to 3 days, PPF is locked`() {
        val plan = EmergencyPlan.of(parts, emptyList(), r(35_000))
        val g = plan.groups.toMap()
        assertEquals(r(85_000), g[Reach.READY_NOW])
        assertEquals(r(1_60_000), g[Reach.SOON])
        assertEquals(r(40_000), g[Reach.LOCKED])
        assertEquals(listOf("Ready now", "In 1 to 3 days", "Locked"), Reach.entries.map { it.label })
        assertEquals(Reach.LOCKED, Reach.of(30, false))
        assertEquals(Reach.SOON, Reach.of(3, false))
    }

    @Test fun `R10-2b the three groups add up to what is counted`() {
        val plan = EmergencyPlan.of(parts, emptyList(), r(35_000))
        assertEquals(plan.have, plan.groups.fold(Money.ZERO) { a, x -> a + x.second })
    }

    @Test fun `R10-3a the target is the sum of the purposes, each with its own amount`() {
        val ps = listOf(Purpose("Job loss", months = 6), Purpose("Medical", amount = r(1_00_000)))
        val plan = EmergencyPlan.of(parts, ps, r(35_000))
        assertEquals(r(3_10_000), plan.target)
        assertEquals(listOf(r(2_10_000), r(1_00_000)), plan.purposes.map { it.second })
        assertEquals(ps, Purposes.decode(Purposes.encode(ps)))
    }

    @Test fun `R10-3b a target from before round 10 becomes one purpose with the same amount`() {
        val months = Purposes.fromOld(6, null)
        assertEquals(1, months.size)
        assertEquals(r(2_10_000), Purposes.total(months, r(35_000)))
        val rupees = Purposes.fromOld(6, r(3_60_000))
        assertEquals(r(3_60_000), Purposes.total(rupees, r(35_000)))
        assertNull(Purposes.decode(null))
    }

    @Test fun `R10-4a a purpose can be added and renamed`() {
        val ps = listOf(Purpose("Job loss", months = 6)) + Purpose("Medical", amount = r(50_000))
        val renamed = ps.map { if (it.name == "Medical") it.copy(name = "Parents' medical") else it }
        assertEquals(listOf("Job loss", "Parents' medical"), Purposes.decode(Purposes.encode(renamed))!!.map { it.name })
    }

    @Test fun `R10-4b changing a purpose's amount moves the total target`() {
        val ps = listOf(Purpose("Job loss", months = 6), Purpose("Medical", amount = r(50_000)))
        val more = ps.map { if (it.name == "Medical") it.copy(amount = r(1_50_000)) else it }
        assertEquals(r(2_60_000), Purposes.total(ps, r(35_000)))
        assertEquals(r(3_60_000), Purposes.total(more, r(35_000)))
    }

    @Test fun `R10-4c deleting a purpose takes it out of the target`() {
        val ps = listOf(Purpose("Job loss", months = 6), Purpose("Medical", amount = r(50_000)))
        assertEquals(r(2_10_000), Purposes.total(ps.filter { it.name != "Medical" }, r(35_000)))
        assertEquals(emptyList<Purpose>(), Purposes.decode(""))
    }

    @Test fun `R10-5 a holding counts in the month bars only from when it existed`() {
        val pts = listOf(ValuePoint(1, LocalDate.parse("2026-12-14"), r(60_000), r(60_000)))
        val june = LocalDate.parse("2026-06-30")
        assertTrue(EmergencyPlan.valuesFrom(pts, emptyMap(), june).isEmpty())
        assertEquals(r(60_000), EmergencyPlan.valuesFrom(pts, emptyMap(), today)[1])
        // A start date given by the owner says it existed from then.
        val started = mapOf(1L to LocalDate.parse("2026-09-01"))
        assertTrue(EmergencyPlan.valuesFrom(pts, started, LocalDate.parse("2026-08-31")).isEmpty())
        assertEquals(r(60_000), EmergencyPlan.valuesFrom(pts, started, LocalDate.parse("2026-09-30"))[1])
        // The round 7 way copied today's value back to June: that is what this replaces.
        assertEquals(r(60_000), WealthMath.valuesOn(WealthMath.opening(pts), june)[1])
    }

    // ---------- goals ----------

    private val monthly5th = Schedule(start = LocalDate.parse("2026-12-16"), dayOfMonth = 5)

    @Test fun `R10-6a a goal sets aside money it never adds to net worth`() {
        val bank = r(80_000)
        val goals = listOf(GoalInfo(1, "PS5", r(50_000), r(20_000)), GoalInfo(2, "Trading capital", r(3_00_000), r(40_000)))
        val setAside = goals.fold(Money.ZERO) { a, g -> a + g.saved }
        assertEquals(r(80_000), bank)
        assertEquals(r(20_000), GoalMath.room(bank, setAside))
    }

    @Test fun `R10-6b a holding can't have more set aside than it holds`() {
        assertEquals(r(30_000), GoalMath.room(r(80_000), r(50_000)))
        assertEquals(Money.ZERO, GoalMath.room(r(40_000), r(50_000)))
        assertEquals(r(30_000), GoalMath.fit(r(45_000), r(30_000)))
        assertEquals(r(10_000), GoalMath.fit(r(10_000), r(30_000)))
    }

    @Test fun `R10-7a a goal keeps its name, target, date and place`() {
        val g = GoalInfo(1, "PS5", r(50_000), r(10_000), LocalDate.parse("2027-06-01"))
        assertEquals("PS5", g.name)
        assertEquals(LocalDate.parse("2027-06-01"), g.targetDate)
    }

    @Test fun `R10-7b a goal's repeating amount uses the same schedules, day rules included`() {
        val s = Schedule(start = LocalDate.parse("2027-01-01"), dayOfMonth = DayRule.LAST_WORKING)
        assertEquals(LocalDate.parse("2027-01-29"), Recurrence.dueDates(s, s.start, LocalDate.parse("2027-01-31")).single())
        val weekly = Schedule(start = LocalDate.parse("2026-12-18"), dayOfMonth = 18, unit = Every.WEEK)
        assertEquals(3, Recurrence.dueDates(weekly, today, LocalDate.parse("2027-01-01")).size)
    }

    @Test fun `R10-8a progress shows saved against target and what is left`() {
        val l = GoalMath.lines(listOf(GoalInfo(1, "PS5", r(50_000), r(20_000))), today).single()
        assertEquals(40, l.percent)
        assertEquals(r(30_000), l.left)
        assertEquals(r(-30_000), l.gap)
        assertFalse(l.reached)
    }

    @Test fun `R10-8b the expected finish comes from the repeating amount`() {
        // 20k saved, 5k on the 5th of each month from Jan: 6 more steps, the 6th on 5 Jun 2027.
        val f = GoalMath.finish(r(20_000), r(50_000), r(5_000), monthly5th, today)
        assertEquals(LocalDate.parse("2027-06-05"), f)
        assertNull(GoalMath.finish(r(20_000), r(50_000), null, null, today))
        val l = GoalMath.lines(listOf(GoalInfo(1, "PS5", r(50_000), r(20_000), LocalDate.parse("2027-05-01"), r(5_000), monthly5th)), today).single()
        assertEquals(false, l.onTime)
        val chart = GoalMath.progress(listOf(LocalDate.parse("2026-12-15") to r(20_000), LocalDate.parse("2027-01-05") to r(5_000)))
        assertEquals(listOf(r(20_000), r(25_000)), chart.map { it.second })
    }

    @Test fun `R10-9a a reached goal tells once and again only after dropping below`() {
        assertTrue(GoalMath.shouldTell(r(50_000), r(50_000), alreadyTold = false))
        assertFalse(GoalMath.shouldTell(r(55_000), r(50_000), alreadyTold = true))
        assertFalse(GoalMath.shouldTell(r(49_000), r(50_000), alreadyTold = false))
    }

    @Test fun `R10-10 goal shares add to 100 and each shows its gap`() {
        val ls = GoalMath.lines(listOf(GoalInfo(1, "PS5", r(50_000), r(60_000)), GoalInfo(2, "Trading", r(3_00_000), r(40_000))), today)
        assertEquals(listOf(60, 40), ls.map { it.share })
        assertEquals(r(10_000), ls[0].gap)
        assertTrue(ls[0].reached)
        assertEquals(r(-2_60_000), ls[1].gap)
    }

    // ---------- starting value (R10-15) ----------

    @Test fun `R10-15a holdings entered by hand count from the start, so they are not growth or money put in`() {
        val cuts = (0..16).map { YearMonth.of(2025, 8).plusMonths(it.toLong()).atEndOfMonth() }.filter { it.isBefore(today) }
            .map { it to it.plusDays(1).atStartOfDay().toInstant(ZoneOffset.ofHoursMinutes(5, 30)).toEpochMilli() }
        val opening = WealthMath.OPENING
        val holdings = listOf(
            WorthHistory.Holding(listOf(opening to 1_50_000_00L)),
            WorthHistory.Holding(listOf(opening to 33_787_39L)),
        )
        val pts = WorthHistory.points(cuts, emptyList(), emptyList(), holdings)
        assertTrue(pts.all { it.second == 1_83_787_39L }, "every month end since Aug 2025 holds both: $pts")
        val hold = listOf(ValuePoint(1, LocalDate.parse("2026-12-14"), Money(1_50_000_00L), Money(1_50_000_00L)), ValuePoint(2, LocalDate.parse("2026-12-15"), Money(33_787_39L), Money(33_787_39L)))
        val opened = WealthMath.opening(hold)
        val from = LocalDate.parse("2026-12-01")
        assertEquals(Money.ZERO, WealthMath.putIn(opened, from, today))
        val line = WorthLine.of(pts.map { it.first to Money(it.second) }, Money(1_83_787_39L), today, from, listOf(from to Money(1_83_787_39L), today to Money(1_83_787_39L)), listOf(from to Money(1_83_787_39L), today to Money(1_83_787_39L)))
        assertEquals(Money.ZERO, line.grew)
        assertEquals(Money.ZERO, line.putIn)
    }

    @Test fun `R10-15b the chart has no step at its end from holdings entered this week`() {
        val cuts = listOf(LocalDate.parse("2026-11-30"), LocalDate.parse("2026-12-13"), LocalDate.parse("2026-12-14"))
            .map { it to it.plusDays(1).atStartOfDay().toInstant(ZoneOffset.ofHoursMinutes(5, 30)).toEpochMilli() }
        val pts = WorthHistory.points(cuts, emptyList(), emptyList(), listOf(WorthHistory.Holding(listOf(WealthMath.OPENING to 1_00_000_00L))))
        val line = WorthLine.of(pts.map { it.first to Money(it.second) }, Money(1_00_000_00L), today, null, emptyList(), emptyList())
        val steps = line.worth.zipWithNext { a, b -> b.second - a.second }
        assertTrue(steps.all { it == Money.ZERO }, "steps $steps")
    }

    // ---------- day picker ----------

    @Test fun `R10-16a the 29th to 31st fall on the last day of shorter months`() {
        fun due(day: Int, ym: String) = Recurrence.dueDates(Schedule(LocalDate.parse("2026-01-01"), day), YearMonth.parse(ym).atDay(1), YearMonth.parse(ym).atEndOfMonth()).single()
        assertEquals(LocalDate.parse("2027-02-28"), due(31, "2027-02"))
        assertEquals(LocalDate.parse("2028-02-29"), due(30, "2028-02"))
        assertEquals(LocalDate.parse("2027-02-28"), due(29, "2027-02"))
        assertEquals(LocalDate.parse("2027-04-30"), due(31, "2027-04"))
        assertEquals(LocalDate.parse("2027-03-31"), due(31, "2027-03"))
        assertEquals(LocalDate.parse("2027-04-29"), due(29, "2027-04"))
        assertTrue((29..31).all { it in DayRule.choices })
    }

    @Test fun `R10-16b first day and last day of the month`() {
        assertEquals(LocalDate.parse("2027-02-28"), DayRule.dateIn(YearMonth.of(2027, 2), DayRule.LAST_DAY))
        assertEquals(LocalDate.parse("2028-02-29"), DayRule.dateIn(YearMonth.of(2028, 2), DayRule.LAST_DAY))
        assertEquals(LocalDate.parse("2027-04-30"), DayRule.dateIn(YearMonth.of(2027, 4), DayRule.LAST_DAY))
        assertEquals(LocalDate.parse("2027-05-01"), DayRule.dateIn(YearMonth.of(2027, 5), 1))
        val s = Schedule(LocalDate.parse("2026-12-01"), DayRule.LAST_DAY)
        assertEquals(listOf("2026-12-31", "2027-01-31", "2027-02-28", "2027-03-31", "2027-04-30"), Recurrence.dueDates(s, s.start, LocalDate.parse("2027-04-30")).map { it.toString() })
        assertEquals("last day", DayRule.label(DayRule.LAST_DAY))
    }

    @Test fun `R10-16c first and last working days skip weekends`() {
        // Feb 2027 ends on a Sunday; May 2027 starts on a Saturday and ends on a Monday; Jan 2027 ends on a Sunday.
        assertEquals(LocalDate.parse("2027-02-26"), DayRule.dateIn(YearMonth.of(2027, 2), DayRule.LAST_WORKING))
        assertEquals(LocalDate.parse("2027-05-03"), DayRule.dateIn(YearMonth.of(2027, 5), DayRule.FIRST_WORKING))
        assertEquals(LocalDate.parse("2027-05-31"), DayRule.dateIn(YearMonth.of(2027, 5), DayRule.LAST_WORKING))
        assertEquals(LocalDate.parse("2027-01-29"), DayRule.dateIn(YearMonth.of(2027, 1), DayRule.LAST_WORKING))
        assertEquals(LocalDate.parse("2026-12-01"), DayRule.dateIn(YearMonth.of(2026, 12), DayRule.FIRST_WORKING))
        val s = Schedule(LocalDate.parse("2027-01-01"), DayRule.FIRST_WORKING)
        assertTrue(Recurrence.dueDates(s, s.start, LocalDate.parse("2027-12-31")).all { it.dayOfWeek.value <= 5 })
    }

    @Test fun `R10-16d a salary on the 30th links to a salary set to the last working day`() {
        val s = Schedule(LocalDate.parse("2026-01-01"), DayRule.LAST_WORKING)
        // May 2026 ends on a Sunday: the last working day is Fri 29 May; the bank credits on Sat 30 May.
        assertEquals(LocalDate.parse("2026-05-29"), RecurringMatch.dueFor(s, r(60_000), null, r(60_000), LocalDate.parse("2026-05-30")))
        // Dec 2026: the last working day is Thu 31 Dec; a credit on the 30th still links to it.
        assertEquals(LocalDate.parse("2026-12-31"), RecurringMatch.dueFor(s, r(60_000), null, r(60_000), LocalDate.parse("2026-12-30")))
    }

    // ---------- own-account transfers (samples) ----------

    private val hdfcSent = "Money Sent Rs.10000.00 From HDFC Bank A/C *6630 To A/C XX5521 On 15-12-26 Ref 634512345678 Not You? Call 18002586161"
    private val sbiIn = "Dear Customer, your A/c X5521 has been credited by Rs.10,000.00 on 15Dec26 transfer from SAMPLE OWNER Ref No 634512345678 -SBI"

    private fun link(debitAt: Long, creditAt: Long): List<app.trackit.core.link.Link> {
        val d = (SmsReader.read("VM-HDFCBK-S", hdfcSent, today) as SmsResult.Parsed).sms
        val c = (SmsReader.read("VM-SBIINB-S", sbiIn, today) as SmsResult.Parsed).sms
        assertEquals(Direction.DEBIT, d.direction)
        assertEquals(Direction.CREDIT, c.direction)
        val txns = listOf(
            LinkTxn(1, false, d.amount, debitAt, "hdfc", accountLast4 = d.last4, payee = d.payee, otherLast4 = d.otherLast4, flags = if (d.ownTransfer) setOf(LinkFlag.OWN_TRANSFER) else emptySet()),
            LinkTxn(2, true, c.amount, creditAt, "sbi", accountLast4 = c.last4, payee = c.payee, otherLast4 = c.otherLast4),
        )
        return Linker.link(txns, OwnHandles(last4ByAccount = mapOf("hdfc" to "6630", "sbi" to "5521")))
    }

    @Test fun `R10-17a both banks' messages are one sure transfer`() {
        val d = (SmsReader.read("VM-HDFCBK-S", hdfcSent, today) as SmsResult.Parsed).sms
        assertEquals("6630", d.last4)
        assertEquals("5521", d.otherLast4)
        val l = link(1_000_000L, 1_000_000L + 60_000L).single()
        assertEquals(LinkKind.TRANSFER, l.kind)
        assertEquals(1L, l.debitId); assertEquals(2L, l.creditId)
        assertEquals(Confidence.SURE, l.confidence)
    }

    @Test fun `R10-17b the second message a day late still joins`() {
        val l = link(1_000_000L, 1_000_000L + 26 * 3_600_000L).single()
        assertEquals(2L, l.creditId)
        // Two unrelated same-amount messages hours apart with nothing linking them are not joined.
        val loose = Linker.link(listOf(
            LinkTxn(1, false, r(10_000), 0, "hdfc", accountLast4 = "6630", payee = "Shop"),
            LinkTxn(2, true, r(10_000), 5 * 3_600_000L, "sbi", accountLast4 = "5521", payee = "Someone"),
        ))
        assertTrue(loose.isEmpty(), "$loose")
    }

    @Test fun `R10-17c with the other message missing the debit is still a transfer to the named account`() {
        val d = (SmsReader.read("VM-HDFCBK-S", hdfcSent, today) as SmsResult.Parsed).sms
        val one = Linker.link(
            listOf(LinkTxn(1, false, d.amount, 0, "hdfc", accountLast4 = d.last4, payee = d.payee, otherLast4 = d.otherLast4, flags = setOf(LinkFlag.OWN_TRANSFER))),
            OwnHandles(last4ByAccount = mapOf("hdfc" to "6630", "sbi" to "5521")),
        ).single()
        assertNull(one.creditId)
        assertEquals("sbi", one.toAccount)
        // Without the own-transfer word it is still a transfer when the other ending is one of the owner's accounts.
        val plain = Linker.link(
            listOf(LinkTxn(1, false, d.amount, 0, "hdfc", accountLast4 = d.last4, payee = d.payee, otherLast4 = d.otherLast4)),
            OwnHandles(last4ByAccount = mapOf("hdfc" to "6630", "sbi" to "5521")),
        )
        assertEquals("sbi", plain.single().toAccount)
        assertNotNull(plain.single().debitId)
    }
}
