package app.trackit.data

import app.trackit.core.accounts.AccountKey
import app.trackit.core.accounts.AccountMatch
import app.trackit.core.accounts.AccountMatcher
import app.trackit.core.ledger.Ledger
import app.trackit.core.ledger.LedgerBuild
import app.trackit.core.ledger.LedgerSums
import app.trackit.core.ledger.Line
import app.trackit.core.model.AccountKind
import app.trackit.core.model.Money
import app.trackit.core.model.TxnType
import app.trackit.core.recurring.SkipWindow
import app.trackit.core.recurring.SkipWindows
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.YearMonth

// Round 11: one ledger for every balance, net worth, the chart and the list of what changed (R11-3, R11-7, R11-8,
// R11-10, R11-11, R11-12), the salary account (R11-6) and skip windows (R11-9).

private suspend fun <T> Repo.r11io(block: suspend () -> T): T = withContext(Dispatchers.IO) { block() }

// ---------- salary account (R11-6) ----------

/** The bank marked as the salary account, if it still exists. */
fun Repo.salaryAccountNow(): Long? = db.settings().get(Settings.SALARY_ACCOUNT)?.toLongOrNull()
    ?.takeIf { id -> db.accounts().get(id)?.let { !it.archived && it.kind != AccountKind.CREDIT_CARD } == true }

suspend fun Repo.salaryAccount(): Long? = r11io { salaryAccountNow() }

/** The repeating income item that is the salary, if one is set. */
fun Repo.salaryItemNow(): RecurringEntity? = db.settings().get(Settings.SALARY_ITEM)?.toLongOrNull()?.let { db.recurring().get(it)?.rule }

suspend fun Repo.salaryItem(): RecurringEntity? = r11io { salaryItemNow() }

/**
 * Marks [accountId] as the salary account, or clears it (R11-6a). When [amount] is given, the salary is a repeating
 * income into that account on [day] (a DayRule day, such as the last working day), kept as the one salary item.
 */
suspend fun Repo.setSalary(accountId: Long?, amount: Money?, day: Int?) = r11io {
    if (accountId == null) {
        db.settings().remove(Settings.SALARY_ACCOUNT)
        return@r11io
    }
    db.settings().put(SettingEntity(Settings.SALARY_ACCOUNT, accountId.toString()))
    if (amount == null || day == null) return@r11io
    // An income item already named Salary is taken as the salary, so it is never made twice.
    val old = salaryItemNow() ?: db.recurring().all().map { it.rule }.firstOrNull { it.kind == RecurringKind.INCOME && it.name.contains("salary", true) }
    val item = old?.copy(amountPaise = amount.paise, dayOfMonth = day, accountId = accountId, paused = false)
        ?: RecurringEntity(
            name = "Salary", kind = RecurringKind.INCOME, amountPaise = amount.paise, categoryId = incomeCategoryId(),
            accountId = accountId, dayOfMonth = day, startDate = YearMonth.from(clock.today()).atDay(1).toString(), autoPost = true, matchText = "salary",
        )
    val id = if (old != null) { db.recurring().update(item); old.id } else db.recurring().insert(item)
    db.settings().put(SettingEntity(Settings.SALARY_ITEM, id.toString()))
}

private fun Repo.incomeCategoryId(): Long? = db.categories().all().firstOrNull { it.kind == app.trackit.core.model.CategoryKind.INCOME && it.name.contains("salary", true) }?.id
    ?: db.categories().all().firstOrNull { it.kind == app.trackit.core.model.CategoryKind.INCOME }?.id

// ---------- the ledger ----------

/** Card spends before the start of last month are taken as paid when no due was typed by hand (R11-12a). */
fun Repo.cardsSettledBefore(): Long = clock.monthStart(YearMonth.from(clock.today()).minusMonths(1))

/**
 * Builds the ledger from everything saved. Every balance, net worth, the chart and the list of changes read this one
 * ledger, so they always agree.
 */
fun Repo.ledgerNow(alsoCount: Long? = null): Ledger {
    val cash = cashId()
    val accounts = db.accounts().all()
    val txns = db.txns().all()
    val txById = txns.associateBy { it.id }
    val salaryItem = db.settings().get(Settings.SALARY_ITEM)?.toLongOrNull()
    // The salary account takes spends saved with no account only once it has a balance to start from.
    val salary = salaryAccountNow()?.takeIf { id -> accounts.firstOrNull { it.id == id }?.balancePaise != null }
    val known = knownAccounts()
    val settled = cardsSettledBefore()
    val accts = accounts.map { a ->
        LedgerBuild.Acct(
            a.id, a.name, a.kind, a.balancePaise, a.balanceAt, hand = a.balanceSource == "HAND",
            counts = (!a.archived && a.includeInNetWorth) || a.id == alsoCount, cash = a.id == cash,
            settledBefore = if (a.kind == AccountKind.CREDIT_CARD) settled else null,
        )
    }
    val msgs = ArrayList<LedgerBuild.Msg>()
    for (r in db.sms().all()) {
        if (r.txnId == null && r.balancePaise == null) continue
        val t = r.txnId?.let { txById[it] }
        val card = r.instrument == "CREDIT_CARD"
        val id = t?.let { if (it.type.isMove && r.type != TxnType.EXPENSE) it.toAccountId else it.accountId }
            ?: r.bank?.let { b ->
                when (val m = AccountMatcher.match(AccountKey(b, if (card) AccountKind.CREDIT_CARD else AccountKind.BANK, r.last4), known)) {
                    is AccountMatch.Exact -> m.id
                    is AccountMatch.Fits -> m.id
                    else -> null
                }
            }
        // A message about an older day (a re-sent alert) is not a current balance (R11-3c).
        // R11-3e: also when the message itself names an older day, even if it made no transaction here.
        val arrived = clock.dateTime(r.receivedAt).toLocalDate()
        val stated = if (r.balancePaise != null && r.body.isNotBlank()) app.trackit.core.sms.SmsReader.date(r.body, arrived) else null
        val stale = (t != null && clock.dateTime(t.atMillis).toLocalDate().isBefore(arrived)) || (stated != null && stated.isBefore(arrived))
        msgs += LedgerBuild.Msg(r.txnId, r.receivedAt, r.type == TxnType.EXPENSE, id, if (card) null else r.balancePaise, stale)
    }
    val values = db.wealth().values().groupBy { it.holdingId }
    val holdings = db.wealth().holdings().mapNotNull { h ->
        val pts = values[h.id].orEmpty().sortedBy { it.date }
        if (pts.isEmpty()) return@mapNotNull null
        val closed = h.archived && h.maturedThrough != null && pts.last().valuePaise == 0L
        if (h.archived && !closed) return@mapNotNull null
        LedgerBuild.Holding(
            h.id, h.name,
            pts.map { LedgerBuild.Point(clock.millis(LocalDate.parse(it.date).atStartOfDay()), it.valuePaise, it.addedPaise) },
            closedAt = if (closed) clock.millis(LocalDate.parse(pts.last().date).atStartOfDay()) else null,
            // The point written the day it was entered: the value the owner gave then (R11-11b).
            createdAt = h.createdAt.takeIf { it > 0 }?.let { clock.millis(clock.dateTime(it).toLocalDate().atStartOfDay()) },
        )
    }
    val lt = txns.map { LedgerBuild.Txn(it.id, it.type, it.amountPaise, it.atMillis, it.accountId, it.toAccountId, it.payee, salary = salaryItem != null && it.recurringId == salaryItem) }
    return Ledger(LedgerBuild.books(accts, lt, msgs, holdings, salary))
}

suspend fun Repo.ledger(): Ledger = r11io { ledgerNow() }

/**
 * R14-1: what is owed on a card now, the figure taken off net worth. Worked out even when the card is not counted,
 * so the sheet can show it before it is switched on. Never below zero.
 */
suspend fun Repo.cardDueNow(accountId: Long): Money? = r11io {
    val a = db.accounts().get(accountId) ?: return@r11io null
    val l = if (a.includeInNetWorth && !a.archived) ledgerNow() else ledgerNow(alsoCount = accountId)
    ledgerBalance(l, accountId)?.let { Money(maxOf(0L, -it.paise)) }
}

/** An account's balance now from the ledger, or null when it is not counted (no balance known). */
fun Repo.ledgerBalance(l: Ledger, accountId: Long): Money? {
    val key = LedgerBuild.accountKey(accountId)
    if (l.book(key) == null) return null
    return Money(l.value(key, ledgerNowMs()))
}

/**
 * The moment "now" balances are read at: the end of today, so a spend saved for later today already counts, while a
 * date picked in the future does not.
 */
fun Repo.ledgerNowMs(): Long = maxOf(clock.nowMillis(), clock.millis(clock.today().plusDays(1).atStartOfDay()) - 1)

/** What the Wealth tab shows for a period: the sums and the lines, newest first (R11-8). */
data class LedgerView(val sums: LedgerSums, val lines: List<Line>, val from: Long, val to: Long)

suspend fun Repo.ledgerView(fromMillis: Long?, ledger: Ledger? = null): LedgerView = r11io {
    val l = ledger ?: ledgerNow()
    val to = ledgerNowMs()
    val from = fromMillis ?: (firstDayMillis() - 1)
    LedgerView(LedgerSums.of(l, from, to), l.lines(from, to).sortedByDescending { it.atMillis }, from, to)
}

/** The first day the app has data for, as a moment just before it. */
fun Repo.firstDayMillis(): Long {
    val first = db.txns().all().minOfOrNull { it.atMillis }
    val fromSetting = db.settings().get(Settings.FIRST_DAY)?.let { runCatching { LocalDate.parse(it) }.getOrNull() }?.let { clock.millis(it.atStartOfDay()) }
    return listOfNotNull(first, fromSetting).minOrNull() ?: clock.millis(clock.today().atStartOfDay())
}

// ---------- skip windows (R11-9) ----------

fun Repo.skipsNow(key: String): List<SkipWindow> = SkipWindows.parse(db.settings().get(key))

suspend fun Repo.skips(key: String): List<SkipWindow> = r11io { skipsNow(key) }

suspend fun Repo.addSkip(key: String, start: LocalDate, end: LocalDate) = r11io {
    val w = SkipWindow(minOf(start, end), maxOf(start, end))
    val list = (skipsNow(key) + w).distinct().sortedBy { it.start }
    db.settings().put(SettingEntity(key, SkipWindows.format(list)))
}

suspend fun Repo.removeSkip(key: String, w: SkipWindow) = r11io {
    val list = skipsNow(key).filter { it != w }
    if (list.isEmpty()) db.settings().remove(key) else db.settings().put(SettingEntity(key, SkipWindows.format(list)))
}

fun Repo.skippedRecurring(rid: Long, d: LocalDate): Boolean = SkipWindows.skipped(skipsNow(SkipWindows.keyFor(rid)), d)
fun Repo.skippedGoal(gid: Long, d: LocalDate): Boolean = SkipWindows.skipped(skipsNow(SkipWindows.keyForGoal(gid)), d)

// ---------- goal alerts (R11-4) ----------

fun goalAlertKey(goalId: Long) = "goal.alert.$goalId"

fun Repo.goalAlertOnNow(goalId: Long): Boolean = db.settings().get(goalAlertKey(goalId)) != "0"

suspend fun Repo.goalAlertOn(goalId: Long): Boolean = r11io { goalAlertOnNow(goalId) }

suspend fun Repo.setGoalAlert(goalId: Long, on: Boolean) = r11io { db.settings().put(SettingEntity(goalAlertKey(goalId), if (on) "1" else "0")) }

/** R11-5: every wealth type name, so each one gets a colour no other type has. */
suspend fun Repo.holdingTypeNames(): List<String> = r11io { db.wealth().types().map { it.name } }
