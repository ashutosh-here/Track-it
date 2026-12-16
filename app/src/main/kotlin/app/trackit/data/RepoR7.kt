package app.trackit.data

import androidx.room.withTransaction
import app.trackit.core.insights.MoneyItem
import app.trackit.core.model.AccountKind
import app.trackit.core.model.Money
import app.trackit.core.model.PaidFrom
import app.trackit.core.model.TxnSource
import app.trackit.core.model.TxnType
import app.trackit.core.wealth.AtMaturity
import app.trackit.core.wealth.Liquidity
import app.trackit.core.wealth.MaturityEvent
import app.trackit.core.wealth.Tenure
import app.trackit.core.wealth.TenurePlan
import app.trackit.core.wealth.ValuePoint
import app.trackit.core.wealth.WealthMath
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.YearMonth

/*
 * Round 7: repeating money and tenures for every wealth type, paid from a bank or cut from salary, maturities done on
 * their date, emergency money by source, how quickly money can be reached.
 */

private suspend fun <T> Repo.r7io(block: suspend () -> T): T = withContext(Dispatchers.IO) { block() }

/**
 * The holding's tenure as the core sees it. Any two of start, tenure and maturity give the third (R7-3), also for a
 * holding saved or restored with only two of them, so a start and a tenure always have a maturity date.
 */
fun HoldingEntity.plan(): TenurePlan {
    val start = startDate?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
    val mat = maturityDate?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
    val months = tenureMonths?.takeIf { it > 0 }
    return TenurePlan(
        start ?: if (mat != null && months != null) mat.minusMonths(months.toLong()) else null,
        months,
        mat ?: if (start != null && months != null) start.plusMonths(months.toLong()) else null,
        runCatching { AtMaturity.valueOf(atMaturity) }.getOrDefault(AtMaturity.NONE),
        reinvestMonths,
        maturityAccountId,
    )
}

/** The holding with the date that its other two dates give filled in (R7-3). */
fun HoldingEntity.withPlanDates(): HoldingEntity = plan().let { p -> copy(startDate = p.start?.toString() ?: startDate, maturityDate = p.maturity?.toString() ?: maturityDate) }

val RecurringEntity.fromSalary: Boolean get() = kind == RecurringKind.INVESTMENT && PaidFrom.parse(paidFrom) == PaidFrom.SALARY

/**
 * Records one instalment of a repeating investment and adds it to its holding (R7-6). Returns false when this due date
 * was already recorded, so nothing is added twice.
 */
internal fun Repo.recordInvestmentNow(r: RecurringEntity, due: LocalDate, amount: Money, fromSalary: Boolean): Boolean {
    val id = db.wealth().insertPosting(WealthPostingEntity(r.id, due.toString(), r.holdingId, amount.paise, fromSalary))
    if (id <= 0L) return false
    r.holdingId?.let { addContributionNow(it, due, amount) }
    return true
}

/** Money put into a holding on [date]: its value and the amount invested both go up, and it counts as put in. */
internal fun Repo.addContributionNow(holdingId: Long, date: LocalDate, amount: Money) {
    val h = db.wealth().holding(holdingId) ?: return
    db.wealth().updateHolding(h.copy(investedPaise = h.investedPaise + amount.paise))
    val values = db.wealth().valuesFor(holdingId)
    val d = date.toString()
    val before = values.lastOrNull { it.date <= d }
    val existing = values.firstOrNull { it.date == d }
    db.wealth().putValue(HoldingValueEntity(holdingId, d, (existing?.valuePaise ?: before?.valuePaise ?: 0) + amount.paise, (existing?.addedPaise ?: 0) + amount.paise))
    // Values recorded after this date already include what was there; they gain this instalment too.
    for (v in values.filter { it.date > d }) db.wealth().putValue(v.copy(valuePaise = v.valuePaise + amount.paise))
}

/** Repeating investments due on dates near [date], paid from a bank, for the SMS link (R7-8). */
internal fun Repo.investDuesNow(date: LocalDate): List<app.trackit.core.recurring.InvestDue> =
    db.recurring().all().map { it.rule }.filter { it.kind == RecurringKind.INVESTMENT && !it.paused && !it.fromSalary }.flatMap { r ->
        val s = Repo.scheduleOf(r)
        app.trackit.core.recurring.Recurrence.dueDates(s, date.minusDays(4), date.plusDays(4)).map { d ->
            app.trackit.core.recurring.InvestDue(r.id, r.accountId, app.trackit.core.recurring.Recurrence.amountOn(Money(r.amountPaise), s.start, Repo.riseOf(r), d), d, r.matchText)
        }
    }

/**
 * R7-5: every holding whose maturity date has come is handled once, on or after that date. Reinvest: the matured
 * amount becomes the new amount invested and a new term starts, at the same rate until the owner edits it.
 * Add to an account: the amount moves into the chosen bank and the holding closes. Returns how many were handled.
 */
internal fun Repo.processMaturitiesNow(): Int {
    val today = clock.today()
    var n = 0
    for (h in db.wealth().holdings()) {
        if (h.archived) continue
        val plan = h.plan()
        val due = plan.maturity
        if (plan.at == AtMaturity.NONE || due == null || due.isAfter(today)) continue
        val values = db.wealth().valuesFor(h.id)
        val sip = db.recurring().all().map { it.rule }.firstOrNull { it.holdingId == h.id && it.kind == RecurringKind.INVESTMENT }
        fun valueAt(principal: Money, start: LocalDate, maturity: LocalDate, first: Boolean): Money {
            val rate = h.rateBp
            if (rate != null && rate > 0 && sip == null) return WealthMath.maturity(principal, rate, start, maturity)
            if (!first) return principal
            val last = values.lastOrNull { it.date <= maturity.toString() }?.valuePaise
            return Money(maxOf(last ?: 0L, principal.paise))
        }
        val events = Tenure.due(plan, today, h.maturedThrough?.let { runCatching { LocalDate.parse(it) }.getOrNull() }, Money(h.investedPaise), ::valueAt)
        if (events.isEmpty()) continue
        var cur = h
        for (e in events) {
            when (e) {
                is MaturityEvent.Reinvested -> {
                    db.wealth().putValue(HoldingValueEntity(h.id, e.date.toString(), e.amount.paise, 0))
                    cur = cur.copy(
                        investedPaise = e.amount.paise, startDate = e.date.toString(), maturityDate = e.nextMaturity.toString(),
                        tenureMonths = e.months, maturedThrough = e.date.toString(),
                    )
                    // A recurring deposit keeps paying in for the new term.
                    if (sip != null && sip.endDate != null) db.recurring().update(sip.copy(endDate = e.nextMaturity.toString()))
                }
                is MaturityEvent.PaidOut -> {
                    val at = clock.millis(e.date.atTime(9, 0))
                    db.txns().insertIgnore(TxnEntity(
                        type = TxnType.TRANSFER, amountPaise = e.amount.paise, atMillis = at, payee = "${h.name} matured",
                        accountId = null, toAccountId = e.accountId, note = "Matured on ${e.date}", countsInCap = false,
                        source = TxnSource.RECURRING, createdAt = clock.nowMillis(), updatedAt = clock.nowMillis(),
                    ))
                    db.wealth().putValue(HoldingValueEntity(h.id, e.date.toString(), 0, 0))
                    cur = cur.copy(archived = true, maturedThrough = e.date.toString())
                    if (sip != null) db.recurring().update(sip.copy(paused = true))
                }
            }
            n++
        }
        db.wealth().updateHolding(cur)
    }
    return n
}

suspend fun Repo.processMaturities(): Int = r7io { db.withTransaction { processMaturitiesNow() } }

/** Ids of repeating investments, so their bank payments count as invested, not as moves (R7-6). */
suspend fun Repo.investmentIds(): Set<Long> = r7io { db.recurring().all().map { it.rule }.filter { it.kind == RecurringKind.INVESTMENT }.map { it.id }.toSet() }

/** Instalments cut from salary between two dates, as money items (R7-6b). */
suspend fun Repo.salaryItems(from: LocalDate, to: LocalDate): List<MoneyItem> = r7io {
    db.wealth().postings().filter { it.fromSalary && it.due >= from.toString() && it.due <= to.toString() }
        .map { MoneyItem(LocalDate.parse(it.due), Money(it.amountPaise), TxnType.TRANSFER, invest = PaidFrom.SALARY) }
}

// ---------- emergency money (R7-13, R7-14, R7-15) ----------

/** One account or holding that is, or can be, counted as emergency money. */
data class EmergencySource(
    val holding: Boolean, val id: Long, val name: String, val type: String, val value: Money?, val on: Boolean,
    /** Part counted, when the owner set one; null means all of it. */
    val cap: Money?,
    /** R10-2: how soon it can be used. Bank accounts, the wallet and cash are ready now. */
    val reach: app.trackit.core.wealth.Reach = app.trackit.core.wealth.Reach.READY_NOW,
    /** R13-2: what goals have set aside here. Emergency money never counts the same rupee. */
    val goalsHere: Money = Money.ZERO,
) {
    /**
     * R13-2a: "all of it" is what goals here have not set aside; a rupee amount is counted up to what is left after the
     * goals. With no goal here this is the same as before round 13.
     */
    val counted: Money get() {
        if (!on || value == null) return Money.ZERO
        val room = Money((value.paise - goalsHere.paise.coerceAtLeast(0)).coerceAtLeast(0))
        return cap?.let { if (it < room) it else room } ?: room
    }
    val claims: app.trackit.core.wealth.PlaceClaims get() = app.trackit.core.wealth.PlaceClaims(value ?: Money.ZERO, on, cap)
}

/** R13-2: every place with emergency settings, and what goals have set aside in each. */
fun Repo.emergencySourcesNow(ledger: app.trackit.core.ledger.Ledger? = null): List<EmergencySource> {
    val raw = emergencySourcesRawNow(ledger)
    val claims = goalClaimsNow(raw.associate { placeKey(it.holding, it.id) to it.value })
    return raw.map { s -> s.copy(goalsHere = Money(claims[placeKey(s.holding, s.id)].orEmpty().values.sumOf { it.paise })) }
        .sortedWith(compareByDescending<EmergencySource> { it.on }.thenByDescending { it.counted.paise }.thenByDescending { it.value?.paise ?: -1L })
}

fun Repo.emergencySourcesRawNow(ledger: app.trackit.core.ledger.Ledger? = null): List<EmergencySource> {
    val cash = cashId()
    val l = ledger ?: ledgerNow()
    val out = ArrayList<EmergencySource>()
    for (a in db.accounts().all()) {
        if (a.archived || a.kind == AccountKind.CREDIT_CARD || a.kind == AccountKind.DEBIT_CARD) continue
        val v = if (a.id == cash) (if (a.balanceAt != null) cashBalanceNow(l) else null) else bankBalanceNow(a, l)
        out += EmergencySource(false, a.id, app.trackit.ui.screen.Lookups.accountName(a), if (a.id == cash) "Cash" else if (a.kind == AccountKind.WALLET) "Wallet" else "Bank account", v, a.emergency, a.emergencyPaise?.let(::Money))
    }
    val types = db.wealth().types().associateBy { it.id }
    val values = db.wealth().values().groupBy { it.holdingId }
    for (h in db.wealth().holdings()) {
        if (h.archived) continue
        val last = values[h.id]?.maxByOrNull { it.date }
        val tn = types[h.assetTypeId]?.name ?: "Other"
        out += EmergencySource(
            true, h.id, h.name, tn, last?.let { Money(it.valuePaise) }, h.reachable, h.emergencyPaise?.let(::Money),
            app.trackit.core.wealth.Reach.of(h.reachDays(tn), Liquidity.penalty(tn)),
        )
    }
    return out
}

suspend fun Repo.emergencySources(): List<EmergencySource> = r7io { emergencySourcesNow() }

/** Switches one account or holding on or off as emergency money, and sets the part counted (null: all of it). */
suspend fun Repo.setEmergency(holding: Boolean, id: Long, on: Boolean, cap: Money?): Boolean = r7io {
    // R13-2c: a rupee amount can be no more than what goals here leave free.
    if (on && cap != null) {
        val s = emergencySourcesNow().firstOrNull { it.holding == holding && it.id == id }
        if (s?.value != null && cap.paise > (s.value.paise - s.goalsHere.paise).coerceAtLeast(0)) return@r7io false
    }
    if (holding) db.wealth().holding(id)?.let { db.wealth().updateHolding(it.copy(reachable = on, emergencyPaise = cap?.paise)) }
    else db.accounts().get(id)?.let { db.accounts().update(it.copy(emergency = on, emergencyPaise = cap?.paise)) }
    true
}

/**
 * R7-15: emergency money at each month end, oldest first, for the last [months] months and today. Holdings use their
 * recorded values (a holding entered later counts from its first value); accounts use the balances in bank SMS and
 * balances set by hand, at or before each date.
 */
suspend fun Repo.emergencyHistory(months: Int = 12): List<Pair<LocalDate, Money>> = r7io {
    val today = clock.today()
    val src = emergencySourcesNow().filter { it.on }
    val holdIds = src.filter { it.holding }.associateBy { it.id }
    val accIds = src.filter { !it.holding }.associateBy { it.id }
    // R10-5: a holding counts only from the day it existed (its start date, or its first value), never copied back.
    val pts = db.wealth().values().filter { it.holdingId in holdIds }.map { ValuePoint(it.holdingId, LocalDate.parse(it.date), Money(it.valuePaise), Money(it.addedPaise)) }
    val started = db.wealth().holdings().filter { it.id in holdIds }
        .mapNotNull { h -> h.startDate?.let { runCatching { LocalDate.parse(it) }.getOrNull() }?.let { h.id to it } }.toMap()
    // R11-3: accounts at each date from the one ledger, the same figure the account list shows.
    val l = ledgerNow()
    val dates = (months downTo 1).map { YearMonth.from(today).minusMonths(it.toLong()).atEndOfMonth() } + today
    dates.map { d ->
        val end = clock.millis(d.plusDays(1).atStartOfDay())
        var total = 0L
        for ((id, v) in app.trackit.core.wealth.EmergencyPlan.valuesFrom(pts, started, d)) {
            val cap = holdIds[id]?.cap?.paise
            total += if (cap != null) minOf(cap, v.paise) else v.paise
        }
        for ((id, src) in accIds) {
            val key = app.trackit.core.ledger.LedgerBuild.accountKey(id)
            val book = l.book(key) ?: continue
            // Before the account's first balance it is not counted, rather than worked back from today.
            val firstKnown = book.anchors.minOfOrNull { it.atMillis } ?: continue
            if (firstKnown >= end) continue
            val v = l.value(key, end - 1)
            val cap = src.cap?.paise
            total += if (cap != null) minOf(cap, v) else v
        }
        d to Money(total)
    }
}

// ---------- how quickly money can be reached (R7-17) ----------

fun HoldingEntity.reachDays(typeName: String): Int = liquidityDays ?: Liquidity.defaultDays(typeName, name)

suspend fun Repo.setReachDays(holdingId: Long, days: Int?) = r7io {
    db.wealth().holding(holdingId)?.let { db.wealth().updateHolding(it.copy(liquidityDays = days)) }
}

/** The repeating investment that adds to [holdingId], with its paid-from choice (R7-6). */
suspend fun Repo.setPaidFrom(recurringId: Long, from: PaidFrom, accountId: Long?) = r7io {
    db.recurring().get(recurringId)?.rule?.let { db.recurring().update(it.copy(paidFrom = from.name, accountId = accountId ?: it.accountId)) }
}


// ---------- emergency target and view (R7-13, R7-15, R7-22) ----------

/** Emergency money now: what is counted, the monthly base, and the target in months or in rupees. */
fun Repo.emergencyNow(settings: Map<String, String>): app.trackit.core.wealth.Emergency {
    val today = clock.today()
    val from = today.withDayOfMonth(1).minusMonths(3)
    val byMonth = HashMap<YearMonth, Money>()
    for (t in db.txns().all()) {
        val d = clock.dateTime(t.atMillis).toLocalDate()
        if (d.isBefore(from)) continue
        val m = YearMonth.from(d)
        when (t.type) {
            app.trackit.core.model.TxnType.EXPENSE -> byMonth[m] = (byMonth[m] ?: Money.ZERO) + Money(t.amountPaise)
            app.trackit.core.model.TxnType.REFUND -> byMonth[m] = (byMonth[m] ?: Money.ZERO) - Money(t.amountPaise)
            else -> Unit
        }
    }
    val average = app.trackit.core.wealth.WealthView.averageMonthlySpend(byMonth, today)
    val monthly = monthlyBase(settings, today, average)
    val months = settings[Settings.EMERGENCY_MONTHS]?.toIntOrNull() ?: 6
    // R10-3: the purposes, when set, make the target; otherwise the round 7 target stands.
    val target = purposeTarget(settings, monthly) ?: settings[Settings.EMERGENCY_TARGET]?.toLongOrNull()?.takeIf { it > 0 }?.let(::Money)
    val reach = emergencySourcesNow().fold(Money.ZERO) { a, x -> a + x.counted }
    return app.trackit.core.wealth.Emergency(reach, monthly, months, target)
}

suspend fun Repo.emergencyView(): app.trackit.core.wealth.Emergency = r7io { emergencyNow(db.settings().all().associate { it.key to it.value }) }

/** Sets the target as months of spending (clears a rupee target) or as an amount in rupees (R7-22). */
suspend fun Repo.setEmergencyTarget(months: Int?, amount: Money?) = r7io {
    db.settings().remove(Settings.EMERGENCY_PURPOSES)
    if (amount != null && amount.paise > 0) db.settings().put(SettingEntity(Settings.EMERGENCY_TARGET, amount.paise.toString()))
    else db.settings().remove(Settings.EMERGENCY_TARGET)
    if (months != null) db.settings().put(SettingEntity(Settings.EMERGENCY_MONTHS, months.toString()))
}

// ---------- wealth detail (R7-16, R7-17) ----------

/** One holding, bank account or the cash wallet in the wealth detail. */
data class WealthItem(
    val holding: Boolean, val id: Long, val name: String, val type: String, val value: Money,
    val days: Int, val usualDays: Int, val penalty: Boolean,
)

/** Everything counted in net worth that has a value, with how quickly it can be taken out. */
fun Repo.wealthItemsNow(ledger: app.trackit.core.ledger.Ledger? = null): List<WealthItem> {
    val out = ArrayList<WealthItem>()
    val cash = cashId()
    val l = ledger ?: ledgerNow()
    for (a in db.accounts().all()) {
        if (a.archived || !a.includeInNetWorth || a.kind == AccountKind.CREDIT_CARD || a.kind == AccountKind.DEBIT_CARD) continue
        val v = if (a.id == cash) (if (a.balanceAt != null) cashBalanceNow(l) else null) else bankBalanceNow(a, l)
        if (v == null || v.paise <= 0) continue
        val type = if (a.id == cash) "Cash" else "Bank account"
        out += WealthItem(false, a.id, app.trackit.ui.screen.Lookups.accountName(a), type, v, 0, 0, false)
    }
    val types = db.wealth().types().associateBy { it.id }
    val values = db.wealth().values().groupBy { it.holdingId }
    for (h in db.wealth().holdings()) {
        if (h.archived) continue
        val v = values[h.id]?.maxByOrNull { it.date }?.let { Money(it.valuePaise) } ?: continue
        if (v.paise <= 0) continue
        val type = types[h.assetTypeId]?.name ?: "Other"
        out += WealthItem(true, h.id, h.name, type, v, h.reachDays(type), Liquidity.defaultDays(type, h.name), Liquidity.penalty(type))
    }
    return out.sortedByDescending { it.value.paise }
}

suspend fun Repo.wealthItems(): List<WealthItem> = r7io { wealthItemsNow() }


// ---------- R7-23: income goes into a bank ----------

/** Where new income lands by default: the bank account that took the latest income, else the bank used most, else any bank. Never a card. */
suspend fun Repo.incomeAccount(): Long? = r7io {
    val banks = db.accounts().all().filter { !it.archived && it.kind == AccountKind.BANK }
    if (banks.isEmpty()) return@r7io null
    val ids = banks.map { it.id }.toSet()
    db.txns().incomeAccounts().firstOrNull { it in ids }
        ?: db.txns().accountsByUse().firstOrNull { it in ids }
        ?: banks.first().id
}

/** True when this account can't take income by default (a card, wallet or UPI handle). */
suspend fun Repo.isBankAccount(id: Long?): Boolean = r7io { id != null && db.accounts().get(id)?.kind == AccountKind.BANK }

// ---------- R7-9: what a restore left for the owner ----------

/** One line on the "Needs details" list after a restore. [kind] is holding, recurring or info. */
data class RestoreNeed(val kind: String, val id: Long?, val title: String, val detail: String)

/**
 * Saves what the owner should look at after a restore: rows that were filled in or left out, wealth items with a
 * maturity date but no term, and, from a backup made before round 7, repeating investments whose "Paid from" was
 * set for them.
 */
suspend fun Repo.saveRestoreNeeds(issues: List<app.trackit.core.restore.RestoreIssue>, fromSchema: Int) = r7io {
    val out = ArrayList<RestoreNeed>()
    for (line in app.trackit.core.restore.RestoreFix.summary(issues)) out += RestoreNeed("info", null, line, "")
    val holdings = db.wealth().holdings().filter { !it.archived }
    for (h in holdings) {
        if (h.maturityDate != null && h.tenureMonths == null && h.startDate == null)
            out += RestoreNeed("holding", h.id, h.name, "Add its start date or tenure, and what happens when it matures.")
    }
    if (fromSchema in 1..4) {
        val byId = holdings.associateBy { it.id }
        for (r in db.recurring().all().map { it.rule }) {
            if (r.kind != RecurringKind.INVESTMENT) continue
            val h = r.holdingId?.let { byId[it] } ?: continue
            out += RestoreNeed("holding", h.id, h.name,
                if (r.paidFrom == PaidFrom.SALARY.name) "Set as cut from salary. Switch it to a bank if you pay it yourself."
                else "Set as paid from a bank. Switch it to cut from salary if it comes off your payslip.")
        }
    }
    val json = org.json.JSONArray()
    out.distinctBy { Triple(it.kind, it.id, it.detail) }.forEach {
        json.put(org.json.JSONObject().put("kind", it.kind).put("id", it.id ?: org.json.JSONObject.NULL).put("title", it.title).put("detail", it.detail))
    }
    if (json.length() == 0) db.settings().remove(Settings.RESTORE_NEEDS)
    else db.settings().put(SettingEntity(Settings.RESTORE_NEEDS, json.toString()))
}

fun parseRestoreNeeds(raw: String?): List<RestoreNeed> = runCatching {
    val a = org.json.JSONArray(raw ?: return emptyList())
    (0 until a.length()).map { i ->
        val o = a.getJSONObject(i)
        RestoreNeed(o.getString("kind"), if (o.isNull("id")) null else o.getLong("id"), o.getString("title"), o.optString("detail"))
    }
}.getOrDefault(emptyList())

suspend fun Repo.clearRestoreNeeds() = r7io { db.settings().remove(Settings.RESTORE_NEEDS) }
