package app.trackit.core.round7

import app.trackit.core.export.ExportReadme
import app.trackit.core.export.ExportScope
import app.trackit.core.insights.MoneyFlow
import app.trackit.core.insights.MoneyItem
import app.trackit.core.insights.MonthSummary
import app.trackit.core.model.Money
import app.trackit.core.model.PaidFrom
import app.trackit.core.model.TxnType
import app.trackit.core.recurring.Every
import app.trackit.core.recurring.InvestDue
import app.trackit.core.recurring.InvestmentLink
import app.trackit.core.recurring.Recurrence
import app.trackit.core.recurring.Schedule
import app.trackit.core.restore.ColInfo
import app.trackit.core.restore.RestoreFix
import app.trackit.core.wealth.AtMaturity
import app.trackit.core.wealth.Emergency
import app.trackit.core.wealth.GrowthView
import app.trackit.core.wealth.HoldingInfo
import app.trackit.core.wealth.Liquidity
import app.trackit.core.wealth.MaturityEvent
import app.trackit.core.wealth.Tenure
import app.trackit.core.wealth.TenurePlan
import app.trackit.core.wealth.ValuePoint
import app.trackit.core.wealth.WealthMath
import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Round 7 core checks. Every test name starts with the item id it proves, so the CI gate (tools/r7_gate.py) can see
 * that each id has a passing test. Sample data only.
 */
class Round7CoreTest {
    private val d = { s: String -> LocalDate.parse(s) }
    private fun rs(r: Long) = Money.ofRupees(r)

    // R7-1: every schedule a wealth item can repeat on.
    @Test fun `R7-1 weekly monthly yearly and custom schedules give the right due dates`() {
        val start = d("2026-01-05")
        assertEquals(4, Recurrence.dueDates(Schedule(start, 5, unit = Every.WEEK), start, d("2026-02-01")).size)
        assertEquals(listOf(d("2026-01-10"), d("2026-02-10"), d("2026-03-10")), Recurrence.dueDates(Schedule(start, 10), start, d("2026-03-31")))
        assertEquals(listOf(d("2026-01-15"), d("2027-01-15")), Recurrence.dueDates(Schedule(start, 15, unit = Every.YEAR), start, d("2027-06-01")))
        assertEquals(listOf(d("2026-01-10"), d("2026-04-10"), d("2026-07-10")), Recurrence.dueDates(Schedule(start, 10, everyMonths = 3), start, d("2026-08-01")))
    }

    @Test fun `R7-2 no end and a set tenure`() {
        val p = TenurePlan(d("2026-01-01"), null, null)
        assertTrue(p.noEnd)
        assertEquals("No end", Tenure.label(null))
        val t = p.withMonths(12)
        assertFalse(t.noEnd)
        assertEquals(d("2027-01-01"), t.maturity)
        assertEquals("1 year", Tenure.label(12)); assertEquals("1 year 6 months", Tenure.label(18)); assertEquals("6 months", Tenure.label(6)); assertEquals("2 years 6 months", Tenure.label(30))
        assertTrue(t.withMonths(null).noEnd)
    }

    @Test fun `R7-3 tenure and maturity give the start, start and tenure give the maturity`() {
        val fromMaturity = TenurePlan(null, null, null).withMaturity(d("2027-03-15")).withMonths(12)
        assertEquals(d("2026-03-15"), fromMaturity.start)
        val monthsFirst = TenurePlan(null, 24, null).withMaturity(d("2028-06-30"))
        assertEquals(d("2026-06-30"), monthsFirst.start)
        val fromStart = TenurePlan(null, null, null).withStart(d("2026-02-01")).withMonths(6)
        assertEquals(d("2026-08-01"), fromStart.maturity)
        val both = TenurePlan(d("2026-01-01"), null, null).withMaturity(d("2027-07-01"))
        assertEquals(18, both.months)
    }

    private val rate: (Money, LocalDate, LocalDate, Boolean) -> Money = { p, s, m, _ -> WealthMath.maturity(p, 700, s, m) }

    @Test fun `R7-4a reinvest for the same tenure`() {
        val plan = TenurePlan(d("2025-01-10"), 12, d("2026-01-10"), AtMaturity.REINVEST)
        val ev = Tenure.due(plan, d("2026-02-01"), null, rs(1_00_000), rate)
        assertEquals(1, ev.size)
        val r = ev.single() as MaturityEvent.Reinvested
        assertEquals(d("2027-01-10"), r.nextMaturity)
        assertEquals(12, r.months)
        assertTrue(r.amount > rs(1_07_000) && r.amount < rs(1_08_000), "7% for a year on 1 lakh: ${r.amount}")
    }

    @Test fun `R7-4b reinvest for a tenure the owner sets`() {
        val plan = TenurePlan(d("2025-01-10"), 12, d("2026-01-10"), AtMaturity.REINVEST, reinvestMonths = 24)
        val r = Tenure.due(plan, d("2026-01-10"), null, rs(1_00_000), rate).single() as MaturityEvent.Reinvested
        assertEquals(24, r.months)
        assertEquals(d("2028-01-10"), r.nextMaturity)
    }

    @Test fun `R7-4c add to an account closes it into the chosen bank`() {
        val plan = TenurePlan(d("2025-01-10"), 12, d("2026-01-10"), AtMaturity.TO_ACCOUNT, toAccountId = 7)
        val ev = Tenure.due(plan, d("2027-05-01"), null, rs(50_000), rate)
        val p = ev.single() as MaturityEvent.PaidOut
        assertEquals(7L, p.accountId)
        assertEquals(d("2026-01-10"), p.date)
    }

    @Test fun `R7-5 maturities happen on their date, once, keeping the old rate`() {
        val plan = TenurePlan(d("2024-01-10"), 12, d("2025-01-10"), AtMaturity.REINVEST)
        assertTrue(Tenure.due(plan, d("2025-01-09"), null, rs(1_00_000), rate).isEmpty(), "not before the date")
        val two = Tenure.due(plan, d("2026-01-10"), null, rs(1_00_000), rate)
        assertEquals(listOf(d("2025-01-10"), d("2026-01-10")), two.map { it.date })
        // The second renewal compounds the first matured amount at the same 7%.
        assertEquals(WealthMath.maturity(two[0].amount, 700, d("2025-01-10"), d("2026-01-10")), two[1].amount)
        // Run again later the same day: nothing is done twice.
        assertTrue(Tenure.due(plan, d("2026-01-10"), d("2026-01-10"), rs(1_00_000), rate).isEmpty())
        val third = Tenure.due(plan, d("2027-01-10"), d("2026-01-10"), rs(1_00_000), rate)
        assertEquals(listOf(d("2027-01-10")), third.map { it.date })
        assertTrue(Tenure.due(plan.copy(at = AtMaturity.NONE), d("2030-01-01"), null, rs(1), rate).isEmpty())
    }

    @Test fun `R7-6a investing from a bank is taken off what is left`() {
        val items = listOf(
            MoneyItem(d("2026-10-01"), rs(60_000), TxnType.INCOME),
            MoneyItem(d("2026-10-05"), rs(35_000), TxnType.EXPENSE),
            MoneyItem(d("2026-10-10"), rs(5_000), TxnType.TRANSFER, invest = PaidFrom.BANK),
        )
        val f = MoneyFlow.of(items)
        assertEquals(rs(20_000), f.left)
        assertEquals(33, f.leftPct)
        assertEquals(33, MonthSummary.of(items, d("2026-10-01"), d("2026-11-15")).savedPct)
    }

    @Test fun `R7-6b cut from salary grows wealth but takes nothing from what is left`() {
        val items = listOf(
            MoneyItem(d("2026-10-01"), rs(60_000), TxnType.INCOME),
            MoneyItem(d("2026-10-05"), rs(35_000), TxnType.EXPENSE),
            MoneyItem(d("2026-10-01"), rs(3_600), TxnType.TRANSFER, invest = PaidFrom.SALARY),
        )
        val f = MoneyFlow.of(items)
        assertEquals(rs(25_000), f.left)
        assertEquals(rs(3_600), f.invested)
        assertEquals(rs(3_600), f.cutFromSalary)
    }

    @Test fun `R7-7 payroll items start as cut from salary, others from a bank`() {
        assertEquals(PaidFrom.SALARY, PaidFrom.defaultFor("EPF and VPF"))
        assertEquals(PaidFrom.SALARY, PaidFrom.defaultFor("NPS"))
        assertEquals(PaidFrom.BANK, PaidFrom.defaultFor("Mutual fund or SIP"))
        assertEquals(PaidFrom.BANK, PaidFrom.defaultFor("Recurring deposit"))
        assertEquals(PaidFrom.BANK, PaidFrom.parse(null))
        assertEquals(PaidFrom.SALARY, PaidFrom.parse("SALARY"))
    }

    @Test fun `R7-8 a bank SMS for a SIP links to its instalment`() {
        val dues = listOf(InvestDue(1, 10, rs(5_000), d("2026-11-05"), "sample index fund"), InvestDue(2, 10, rs(2_000), d("2026-11-05")))
        assertEquals(1L, InvestmentLink.find(10, rs(5_000), d("2026-11-06"), "Rs 5000 debited NACH", dues)?.recurringId)
        assertNull(InvestmentLink.find(10, rs(5_000), d("2026-11-20"), "", dues), "too far from the due date")
        assertNull(InvestmentLink.find(11, rs(5_000), d("2026-11-05"), "", dues), "another account")
        assertNull(InvestmentLink.find(10, rs(9_000), d("2026-11-05"), "", dues), "another amount")
    }

    @Test fun `R7-9 a row from an older backup fits the newer table`() {
        val cols = listOf(
            ColInfo("id", "INTEGER", true, false, pk = true), ColInfo("name", "TEXT", true, false),
            ColInfo("kind", "TEXT", true, false), ColInfo("tenureMonths", "INTEGER", false, false),
            ColInfo("atMaturity", "TEXT", true, true), ColInfo("paidFrom", "TEXT", true, false),
        )
        val (row, issues) = RestoreFix.fit("recurring", cols, mapOf("id" to 3L, "name" to "Sample RD", "kind" to "GADGET", "gone" to 1),
            mapOf("recurring.kind" to listOf("BILL", "INVESTMENT"), "recurring.paidFrom" to listOf("BANK", "SALARY")))
        assertEquals("BILL", row["kind"])
        assertEquals("BANK", row["paidFrom"])
        assertFalse("atMaturity" in row, "left to the table default")
        assertFalse("gone" in row)
        assertEquals(2, issues.size)
        assertEquals(listOf("1 repeating items restored with a detail filled in"), RestoreFix.summary(issues))
    }

    @Test fun `R7-17 how quickly each kind of holding can be reached`() {
        assertEquals(0, Liquidity.defaultDays("Savings account"))
        assertEquals(1, Liquidity.defaultDays("Liquid fund"))
        assertEquals(3, Liquidity.defaultDays("Mutual fund or SIP"))
        assertEquals(1, Liquidity.defaultDays("Stocks and ETFs"))
        assertEquals(0, Liquidity.defaultDays("Fixed deposit")); assertTrue(Liquidity.penalty("Fixed deposit"))
        assertEquals(0, Liquidity.defaultDays("Recurring deposit")); assertTrue(Liquidity.penalty("Recurring deposit"))
        for (t in listOf("PPF", "EPF and VPF", "NPS")) assertEquals(Liquidity.LOCKED, Liquidity.defaultDays(t), t)
        val g = Liquidity.groups(listOf(Liquidity.Item("Bank", rs(60_000), 0), Liquidity.Item("Fund", rs(30_000), 3), Liquidity.Item("PPF", rs(10_000), Liquidity.LOCKED)))
        assertEquals(listOf(Liquidity.Group.SAME_DAY, Liquidity.Group.FEW_DAYS, Liquidity.Group.LOCKED), g.map { it.group })
        assertEquals(listOf(60, 30, 10), g.map { it.share })
        assertEquals("Same day, with a penalty", Liquidity.label(0, true))
    }

    @Test fun `R7-18 export scopes`() {
        assertEquals(listOf("transactions", "repeating"), ExportReadme.files(ExportScope.SPENDS).map { it.file })
        assertEquals(listOf("holdings", "accounts", "repeating"), ExportReadme.files(ExportScope.WEALTH).map { it.file })
        assertEquals(listOf("transactions", "holdings", "accounts", "repeating"), ExportReadme.files(ExportScope.BOTH).map { it.file })
    }

    @Test fun `R7-20 the README explains every column of every file`() {
        val t = ExportReadme.text(ExportScope.BOTH, "All time", "2026-12-14")
        for (f in ExportReadme.files(ExportScope.BOTH)) {
            assertTrue("## ${f.file}.csv" in t, f.file)
            for (c in f.columns) assertTrue("| ${c.name} |" in t, "${f.file}.${c.name}")
        }
        for (w in listOf("category", "note", "tags", "account", "type", "INR")) assertTrue(w in t, w)
    }

    @Test fun `R7-21 holdings entered today are a starting value, not growth`() {
        val today = d("2026-12-14")
        val info = listOf(HoldingInfo(1, "Sample PPF", "PPF", "Retirement", false, rs(5_00_000)))
        val pts = listOf(ValuePoint(1, today, rs(5_00_000), added = rs(5_00_000)))
        val g = GrowthView.of(info, pts, d("2025-08-01"), today)
        assertEquals(Money.ZERO, g.split.putIn, "nothing put in")
        assertEquals(Money.ZERO, g.split.change, "nothing grew")
        // A later SIP instalment still counts as put in, and a later rise as growth.
        val more = pts + ValuePoint(1, today.plusDays(10), rs(5_20_000), added = rs(10_000))
        val g2 = GrowthView.of(info, more, today, today.plusDays(10))
        assertEquals(rs(10_000), g2.split.putIn)
        assertEquals(rs(20_000), g2.split.change)
        val snaps = listOf(d("2026-12-01") to rs(1_00_000), d("2026-12-13") to rs(1_00_000))
        assertEquals(listOf(rs(6_00_000), rs(6_00_000)), WealthMath.withOpenings(snaps, d("2026-12-01"), pts).map { it.second })
    }

    @Test fun `R7-22 the emergency target can be a rupee amount`() {
        val e = Emergency(rs(2_00_000), rs(35_000), 6, targetAmount = rs(3_60_000))
        assertEquals(rs(3_60_000), e.target)
        assertTrue(e.byAmount)
        assertFalse(e.covered)
        assertEquals(rs(2_10_000), Emergency(rs(2_00_000), rs(35_000), 6).target)
    }

    // ---------- export files (R7-18, R7-19, R7-20) ----------

    private val sampleTxns = listOf(
        app.trackit.core.export.CsvTxn(java.time.LocalDateTime.parse("2026-11-03T09:15"), TxnType.EXPENSE, rs(450), "Corner store", "Sample Bank 0001", "", "Groceries", listOf("home", "weekly"), "milk, \"bread\"", null, "MANUAL"),
        app.trackit.core.export.CsvTxn(java.time.LocalDateTime.parse("2026-11-01T10:00"), TxnType.INCOME, rs(50_000), "Employer", "Sample Bank 0001", "", "Salary", emptyList(), "", null, "SMS"),
        app.trackit.core.export.CsvTxn(java.time.LocalDateTime.parse("2026-11-05T08:00"), TxnType.TRANSFER, rs(5_000), "Index fund SIP", "Sample Bank 0001", "Index fund", "Investments", emptyList(), "", PaidFrom.BANK, "RECURRING"),
    )
    private val sampleHoldings = listOf(
        app.trackit.core.export.CsvHolding("Sample FD", "Fixed deposit", "deposit", rs(1_00_000), rs(1_04_000), d("2026-12-01"), null, null, null,
            d("2026-06-01"), 12, d("2027-06-01"), "reinvest", "7.10", null, "Same day, with a penalty", rs(1_00_000), ""),
        app.trackit.core.export.CsvHolding("Sample EPF", "EPF and VPF", "retirement", rs(3_00_000), rs(3_00_000), d("2026-12-01"), rs(3_600), "monthly", "salary",
            null, null, null, null, null, null, "Locked", Money.ZERO, "payroll"),
    )
    private val sampleAccounts = listOf(app.trackit.core.export.CsvAccount("Sample Bank", "Sample Bank", "BANK", "0001", rs(60_000), d("2026-12-10"), rs(60_000)))
    private val sampleRepeats = listOf(
        app.trackit.core.export.CsvRepeat("Rent", "BILL", rs(12_000), "monthly", 5, d("2026-01-05"), null, "Sample Bank 0001", null, "Rent", null, emptyList(), false),
        app.trackit.core.export.CsvRepeat("EPF", "INVESTMENT", rs(3_600), "monthly", 1, d("2026-01-01"), null, "", "salary", null, "Sample EPF", emptyList(), false),
    )
    private fun files(scope: ExportScope) = app.trackit.core.export.CsvTables.files(scope, "Nov 2026", "2026-12-14", sampleTxns, sampleHoldings, sampleAccounts, sampleRepeats)

    @Test fun `R7-18 spends wealth or both export the right files`() {
        assertEquals(listOf("README.md", "transactions.csv", "repeating.csv"), files(ExportScope.SPENDS).keys.toList())
        assertEquals(listOf("README.md", "holdings.csv", "accounts.csv", "repeating.csv"), files(ExportScope.WEALTH).keys.toList())
        assertEquals(listOf("README.md", "transactions.csv", "holdings.csv", "accounts.csv", "repeating.csv"), files(ExportScope.BOTH).keys.toList())
        // Spends keep bills, wealth keeps investments, both keep everything.
        assertTrue("Rent" in files(ExportScope.SPENDS)["repeating.csv"]!! && "EPF" !in files(ExportScope.SPENDS)["repeating.csv"]!!)
        assertTrue("EPF" in files(ExportScope.WEALTH)["repeating.csv"]!! && "Rent" !in files(ExportScope.WEALTH)["repeating.csv"]!!)
        assertEquals(3, files(ExportScope.BOTH)["repeating.csv"]!!.trim().lines().size)
    }

    @Test fun `R7-20 every CSV header is exactly the columns the README explains`() {
        val all = files(ExportScope.BOTH)
        for (f in ExportReadme.files(ExportScope.BOTH)) {
            val rows = app.trackit.core.csv.Csv.parse(all["${f.file}.csv"]!!)
            assertEquals(f.columns.map { it.name }, rows.first(), f.file)
            for (r in rows.drop(1)) assertEquals(f.columns.size, r.size, "${f.file} row width")
        }
        val tx = app.trackit.core.csv.Csv.parse(all["transactions.csv"]!!)
        val h = tx.first()
        val byPayee = tx.drop(1).associateBy { it[h.indexOf("payee")] }
        assertEquals("milk, \"bread\"", byPayee["Corner store"]!![h.indexOf("note")])
        assertEquals("home;weekly", byPayee["Corner store"]!![h.indexOf("tags")])
        assertEquals("Groceries", byPayee["Corner store"]!![h.indexOf("category")])
        assertEquals("yes", byPayee["Corner store"]!![h.indexOf("counts_as_spending")])
        assertEquals("bank", byPayee["Index fund SIP"]!![h.indexOf("investment")])
        assertEquals("", byPayee["Index fund SIP"]!![h.indexOf("category")])
        assertEquals("50000.00", byPayee["Employer"]!![h.indexOf("amount")])
        val ho = app.trackit.core.csv.Csv.parse(all["holdings.csv"]!!)
        val hh = ho.first()
        val fd = ho.drop(1).first { it[0] == "Sample FD" }
        assertEquals("1 year", fd[hh.indexOf("tenure")])
        assertEquals("reinvest", fd[hh.indexOf("at_maturity")])
        val epf = ho.drop(1).first { it[0] == "Sample EPF" }
        assertEquals("No end", epf[hh.indexOf("tenure")])
        assertEquals("salary", epf[hh.indexOf("paid_from")])
        assertEquals("74.3", epf[hh.indexOf("share_of_wealth_pct")])
        assertTrue(all["README.md"]!!.startsWith("# Track-it export"))
    }

    @Test fun `R7-19 the wealth part of the PDF has shares, reach groups and every holding`() {
        val w = app.trackit.core.export.WealthStatement.build(
            d("2026-12-14"),
            listOf(
                app.trackit.core.export.WealthLine("Sample Bank", "Bank account", rs(60_000), null, 0, false, emergency = rs(60_000)),
                app.trackit.core.export.WealthLine("Sample FD", "Fixed deposit", rs(1_00_000), rs(1_00_000), 0, true, d("2027-06-01")),
                app.trackit.core.export.WealthLine("Index fund", "Mutual fund", rs(40_000), rs(35_000), 3, false),
                app.trackit.core.export.WealthLine("Sample EPF", "EPF and VPF", rs(3_00_000), rs(3_00_000), Liquidity.LOCKED, false),
                app.trackit.core.export.WealthLine("Empty", "Other", Money.ZERO, null, 7, false),
            ),
            owed = rs(10_000),
        )
        assertEquals(rs(5_00_000), w.total)
        assertEquals(rs(4_90_000), w.netWorth)
        assertEquals(4, w.lines.size)
        assertEquals(listOf("EPF and VPF", "Fixed deposit", "Bank account", "Mutual fund"), w.byType.map { it.label })
        assertEquals(listOf(60, 20, 12, 8), w.byType.map { it.pct })
        assertEquals(listOf("Same day", "2 to 3 days", "Locked"), w.byReach.map { it.label })
        assertEquals(listOf(rs(1_60_000), rs(40_000), rs(3_00_000)), w.byReach.map { it.amount })
        val t = app.trackit.core.export.WealthText.of(w)
        assertEquals(listOf("Net worth" to "₹4,90,000", "Card dues" to "₹10,000", "Emergency money" to "₹60,000"), t.totals)
        assertEquals(0.6, t.types.first().fraction, 0.0001)
        assertEquals(listOf("Sample FD", "Fixed deposit", "Same day, with a penalty", "1 Jun 2027", "₹1,00,000"), t.rows.first { it[0] == "Sample FD" })
        assertEquals("Locked", t.rows.first { it[0] == "Sample EPF" }[2])
        // The spends part takes money invested from a bank off what is left.
        val st = app.trackit.core.export.Statement.build(
            listOf(
                app.trackit.core.export.StatementLine(java.time.LocalDateTime.parse("2026-11-01T10:00"), TxnType.INCOME, "Employer", "Bank", "Salary", 1, emptyList(), emptySet(), "", rs(50_000)),
                app.trackit.core.export.StatementLine(java.time.LocalDateTime.parse("2026-11-03T10:00"), TxnType.EXPENSE, "Store", "Bank", "Groceries", 2, emptyList(), emptySet(), "", rs(5_000)),
                app.trackit.core.export.StatementLine(java.time.LocalDateTime.parse("2026-11-05T10:00"), TxnType.TRANSFER, "SIP", "Bank", null, null, emptyList(), emptySet(), "", rs(10_000), invest = true),
            ),
            app.trackit.core.export.StatementOptions(app.trackit.core.period.DateRange(d("2026-11-01"), d("2026-11-30"))),
        )
        assertEquals(rs(10_000), st.invested)
        assertEquals(rs(35_000), st.leftOver)
        assertEquals(listOf("Spent", "Came in", "Invested", "Left over"), app.trackit.core.export.StatementText.of(st).totals.map { it.first })
    }
}
