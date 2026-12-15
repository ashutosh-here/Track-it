package app.trackit.data

import androidx.room.withTransaction
import app.trackit.core.accounts.AccountKey
import app.trackit.core.accounts.KnownAccount
import app.trackit.core.categorise.CategoryLooks
import app.trackit.core.insights.NetWorth
import app.trackit.core.wealth.WorthHistory
import app.trackit.core.model.AccountKind
import app.trackit.core.model.CategoryKind
import app.trackit.core.model.Money
import app.trackit.core.model.TxnSource
import app.trackit.core.model.TxnType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.YearMonth

private suspend fun <T> Repo.r3tx(block: suspend () -> T): T = withContext(Dispatchers.IO) { db.withTransaction { block() } }
private suspend fun <T> Repo.r3io(block: suspend () -> T): T = withContext(Dispatchers.IO) { block() }

/** Income categories every install has (R3-11). Missing ones are added; the owner's own are left alone. */
val INCOME_CATEGORIES = listOf("Salary", "Investment income", "Interest", "Cashback and rewards", "Rental income", "Gifts received", "Other income")

/** "bank|KIND|last4" as kept in [AccountEntity.aliasKeys]. */
fun keyText(bank: String, kind: AccountKind, last4: String?) = "$bank|${kind.name}|${last4 ?: ""}"

fun parseKeyText(s: String): AccountKey? {
    val p = s.split('|')
    if (p.size != 3) return null
    val kind = runCatching { AccountKind.valueOf(p[1]) }.getOrNull() ?: return null
    return AccountKey(p[0], kind, p[2].ifBlank { null })
}

/** An account's own key, then the keys of every account merged into it, so their messages still land here (R3-45). */
fun AccountEntity.keys(): List<AccountKey> =
    listOf(AccountKey(if (kind == AccountKind.CASH) "Cash" else bank, kind, last4)) +
        aliasKeys.split(';').filter { it.isNotBlank() }.mapNotNull(::parseKeyText)

fun knownOf(accounts: List<AccountEntity>): List<KnownAccount> = accounts.flatMap { a -> a.keys().map { KnownAccount(a.id, it) } }

/** Bank account or credit card, as the owner sees it (R3-12). Debit cards and UPI spend from the bank account. */
fun AccountKind.isCard() = this == AccountKind.CREDIT_CARD
fun AccountKind.shown(): AccountKind = when (this) { AccountKind.DEBIT_CARD, AccountKind.UPI -> AccountKind.BANK; else -> this }

/**
 * Brings a round 2 database up to round 3, once (R3-11, R3-12, R3-7): debit card and UPI accounts become the bank
 * account they spend from, income categories exist, and messages already in the import stop counting as new.
 */
fun Repo.ensureRound3() {
    // Income categories, every start, so a deleted one comes back only if the owner never had it.
    val cats = db.categories().all()
    if (db.settings().get(Settings.R3_INCOME_SEEDED) != "1") {
        var sort = cats.size
        for (n in INCOME_CATEGORIES) {
            if (cats.any { it.kind == CategoryKind.INCOME && it.name.equals(n, true) }) continue
            val look = CategoryLooks.guess(n)
            db.categories().insert(CategoryEntity(name = n, color = look.color, icon = look.icon, kind = CategoryKind.INCOME, sort = 100 + sort++))
        }
        db.settings().put(SettingEntity(Settings.R3_INCOME_SEEDED, "1"))
    }
    if (db.settings().get(Settings.R3_CLEANUP) == "1") return
    // Debit cards and UPI handles are the bank account they spend from (R3-12). One bank account of that bank
    // takes them in; with none, they become the bank account; with several, they stay as their own bank account.
    val all = db.accounts().all()
    for (a in all) {
        if (a.kind != AccountKind.DEBIT_CARD && a.kind != AccountKind.UPI) continue
        val banks = all.filter { it.id != a.id && it.kind == AccountKind.BANK && it.bank.equals(a.bank, true) && !it.archived }
        if (banks.size == 1) {
            mergeNow(banks[0].id, listOf(a.id), null)
        } else {
            db.accounts().update(a.copy(kind = AccountKind.BANK, name = if (a.origName == null && a.name.contains(" Debit")) a.name.replace(" Debit", "") else a.name))
        }
    }
    relinkImportedNow()
    db.settings().put(SettingEntity(Settings.R3_CLEANUP, "1"))
}

// ---------- accounts (R3-6, R3-12, R3-21, R3-22, R3-45) ----------

/** Merge without its own transaction, for use inside one. Keeps the merged accounts' keys as aliases (R3-45). */
internal fun Repo.mergeNow(keep: Long, others: Collection<Long>, name: String?) {
    val target = db.accounts().get(keep) ?: return
    var best = target
    val aliases = target.aliasKeys.split(';').filter { it.isNotBlank() }.toMutableList()
    for (id in others) {
        if (id == keep) continue
        val o = db.accounts().get(id) ?: continue
        db.txns().moveAccount(id, keep)
        db.txns().moveToAccount(id, keep)
        db.recurring().moveAccount(id, keep)
        db.sms().moveAccount(id, keep)
        if (o.kind != AccountKind.CASH) {
            aliases += keyText(o.bank, o.kind, o.last4)
            aliases += o.aliasKeys.split(';').filter { it.isNotBlank() }
        }
        if (best.balancePaise == null && o.balancePaise != null) {
            best = best.copy(balancePaise = o.balancePaise, balanceAt = o.balanceAt, balanceSource = o.balanceSource)
        }
        if (o.emergency) best = best.copy(emergency = true)
        db.accounts().delete(id)
    }
    for (t in db.txns().all()) if (t.type.isMove && t.accountId == keep && t.toAccountId == keep) db.txns().update(t.copy(toAccountId = null))
    val own = keyText(target.bank, target.kind, target.last4)
    db.accounts().update(best.copy(
        id = keep,
        name = name?.trim()?.ifBlank { null } ?: target.name,
        last4 = target.last4 ?: best.last4,
        aliasKeys = aliases.distinct().filter { it != own }.joinToString(";"),
    ))
}

/** Everything on one account, for the delete and merge sheets (R3-22). */
data class AccountUse(val txns: Int, val repeats: Int, val sms: Int)

suspend fun Repo.accountUse(id: Long): AccountUse = r3io {
    val txns = db.txns().all().count { it.accountId == id || it.toAccountId == id }
    val repeats = db.recurring().all().count { it.rule.accountId == id || it.rule.toAccountId == id }
    val sms = db.sms().all().count { r -> r.txnId != null && db.txns().get(r.txnId)?.let { it.accountId == id || it.toAccountId == id } == true }
    AccountUse(txns, repeats, sms)
}

/** Number of transactions per account, for the Accounts list. */
suspend fun Repo.accountCounts(): Map<Long, Int> = r3io {
    val m = HashMap<Long, Int>()
    for (t in db.txns().all()) {
        t.accountId?.let { m[it] = (m[it] ?: 0) + 1 }
        t.toAccountId?.let { if (it != t.accountId) m[it] = (m[it] ?: 0) + 1 }
    }
    m
}

/** Saves the owner's edits. A new name keeps the name read from SMS as the original, shown only in Settings (R3-6). */
suspend fun Repo.saveAccount(id: Long, name: String, kind: AccountKind, last4: String?, inNetWorth: Boolean, emergency: Boolean) = r3io {
    val a = db.accounts().get(id) ?: return@r3io
    val n = name.trim().ifBlank { a.name }
    val orig = a.origName ?: if (n != a.name) a.name else null
    val digits = last4?.filter { it.isDigit() }?.takeLast(4)?.ifBlank { null }
    db.accounts().update(a.copy(name = n, origName = orig, kind = kind, last4 = digits ?: a.last4, includeInNetWorth = inNetWorth, emergency = emergency))
}

/** Merge [from] into [into] (R3-45): transactions, repeats and history move; the SMS name stays as an alias. */
suspend fun Repo.mergeInto(from: Long, into: Long) = r3tx { mergeNow(into, listOf(from), null) }

/**
 * Deletes an account (R3-22). With [moveTo], its transactions, repeating items and balance history move there first.
 * Without, its transactions are deleted too; repeating items lose their account.
 */
suspend fun Repo.deleteAccount(id: Long, moveTo: Long?) = r3tx {
    val a = db.accounts().get(id) ?: return@r3tx
    if (a.kind == AccountKind.CASH) return@r3tx
    if (moveTo != null && moveTo != id) {
        mergeNow(moveTo, listOf(id), null)
    } else {
        for (t in db.txns().all()) {
            if (t.accountId == id && (t.toAccountId == null || !t.type.isMove)) {
                db.sms().forTxn(t.id).forEach { db.sms().update(it.copy(txnId = null, status = SmsStatus.IGNORED)) }
                db.txns().clearTags(t.id); db.txns().delete(t.id)
            } else if (t.accountId == id) db.txns().update(t.copy(accountId = null))
            else if (t.toAccountId == id) db.txns().update(t.copy(toAccountId = null))
        }
        for (rw in db.recurring().all()) {
            val r = rw.rule
            if (r.accountId == id || r.toAccountId == id) db.recurring().update(r.copy(accountId = r.accountId.takeIf { it != id }, toAccountId = r.toAccountId.takeIf { it != id }))
        }
        db.sms().clearAccount(id)
        db.accounts().delete(id)
    }
}

/**
 * Accounts that look like the same one (R3-8): same bank and side, where one has no digits or holds only imported or
 * very few transactions. The owner decides; nothing merges by itself unless the digits match exactly.
 */
suspend fun Repo.likelySame(): List<Pair<AccountEntity, AccountEntity>> = r3io {
    val counts = HashMap<Long, Int>()
    for (t in db.txns().all()) t.accountId?.let { counts[it] = (counts[it] ?: 0) + 1 }
    val acc = db.accounts().all().filter { !it.archived && it.kind != AccountKind.CASH && it.kind != AccountKind.WALLET }
    val out = ArrayList<Pair<AccountEntity, AccountEntity>>()
    for ((_, group) in acc.groupBy { it.bank.lowercase() + "|" + (if (it.kind.isCard()) "card" else "bank") }) {
        if (group.size < 2) continue
        val sorted = group.sortedByDescending { counts[it.id] ?: 0 }
        val main = sorted.first()
        for (o in sorted.drop(1)) {
            val few = (counts[o.id] ?: 0) <= 3
            if (o.last4 == null || main.last4 == null || few || o.last4 == main.last4) out += main to o
        }
    }
    out
}

// ---------- SMS already in the import (R3-7) and one "to check" count (R3-9) ----------

/** The import txn that holds the same money as this SMS: same bank and side, same amount, within 2 days. */
internal fun Repo.importTwin(bank: String?, instrument: String?, amountPaise: Long, atMillis: Long, expense: Boolean, taken: Set<Long> = emptySet()): TxnEntity? {
    if (bank == null) return null
    val w = app.trackit.core.insights.DuplicateGuard.window(atMillis)
    val card = instrument == "CREDIT_CARD"
    val accounts = db.accounts().all().associateBy { it.id }
    return db.txns().withAmount(amountPaise, w.first, w.last)
        .filter { it.source == TxnSource.IMPORT && it.smsId == null && it.id !in taken && (it.type == TxnType.EXPENSE) == expense && !it.type.isMove }
        .filter { t ->
            val a = t.accountId?.let { accounts[it] } ?: return@filter true
            a.bank.equals(bank, true) && a.kind.isCard() == card
        }
        .minByOrNull { kotlin.math.abs(it.atMillis - atMillis) }
}

/** Links waiting messages to the imported transaction they repeat, so they never show as new (R3-7). */
internal fun Repo.relinkImportedNow(): Int {
    var n = 0
    val taken = HashSet<Long>()
    for (r in db.sms().pending()) {
        val amt = r.amountPaise ?: continue
        val type = r.type ?: continue
        if (r.linkType != null) continue
        if (type != TxnType.EXPENSE && type != TxnType.INCOME) continue
        val t = importTwin(r.bank, r.instrument, amt, r.receivedAt, type == TxnType.EXPENSE, taken) ?: continue
        taken += t.id
        db.sms().update(r.copy(status = SmsStatus.CONFIRMED, txnId = t.id))
        db.txns().update(t.copy(smsId = r.id))
        n++
    }
    return n
}

suspend fun Repo.relinkImported(): Int = r3tx { relinkImportedNow() }

/** Messages that matched a transaction already in the Axio import (R3-7), for "N were already in your import". */
fun Repo.observeAlreadyImported(): Flow<Int> = db.sms().observeImportedCount()

/**
 * What the owner has to check, counted the same way on Home and Review (R3-9): waiting messages, without the second
 * message of an unsure transfer or card bill (asked as one question), plus repeating items that are due.
 */
fun Repo.observeToCheck(): Flow<Int> = combine(db.sms().observePending(), observeDueToReview()) { pending, due ->
    toCheckCount(pending) + due.size
}

fun toCheckCount(pending: List<SmsRecordEntity>): Int {
    val paired = pending.mapNotNull { q -> q.pairSmsId.takeIf { q.linkType != null && !q.linkSure } }.toSet()
    return pending.count { it.id !in paired }
}

// ---------- emergency target (R3-21) and wealth history (R3-42) ----------

/** The monthly spend the emergency target is built on: the owner's figure, else this month's budget, else the average. */
fun Repo.monthlyBase(settings: Map<String, String>, today: LocalDate, average: Money): Money {
    settings[Settings.ESSENTIAL_MONTHLY]?.toLongOrNull()?.let { return Money(it) }
    val month = YearMonth.from(today).toString()
    val plans = db.plans().all()
    val p = plans.lastOrNull { it.month <= month } ?: plans.firstOrNull()
    if (p != null && p.capPaise > 0) return Money(p.capPaise)
    return average
}

/** What one transaction did to net worth: income and refunds add, spends take away, moves change nothing. */
/**
 * Net worth at each month end before the app was first opened (R3-42, R4-3), rebuilt from known balances by
 * [WorthHistory]: each bank from its nearest SMS balance line or balance set by hand and its own movements, cash and
 * card dues worked back from now, and investments at their recorded values. Points the app saved itself from
 * its first day on are kept; everything before that day is rebuilt each time, so a wrong older point goes away.
 */
suspend fun Repo.backfillHistory(): Int = r3io {
    val txns = db.txns().all()
    if (txns.isEmpty()) return@r3io 0
    val today = clock.today()
    val snaps = db.snapshots().all()
    val firstDay = db.settings().get(Settings.FIRST_DAY)?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
        ?: snaps.map { LocalDate.parse(it.date) }.filter { it != YearMonth.from(it).atEndOfMonth() }.minOrNull()
        ?: today
    db.settings().put(SettingEntity(Settings.FIRST_DAY, firstDay.toString()))

    val cash = cashId()
    val accounts = db.accounts().all().filter { !it.archived && it.includeInNetWorth }
    val known = knownAccounts()
    val txnById = txns.associateBy { it.id }
    val readings = HashMap<Long, MutableList<WorthHistory.Reading>>()
    for (r in db.sms().all()) {
        val bal = r.balancePaise ?: continue
        if (r.instrument == "CREDIT_CARD") continue
        val t = r.txnId?.let { txnById[it] }
        val id = t?.let { if (it.type.isMove && r.type != TxnType.EXPENSE) it.toAccountId else it.accountId }
            ?: r.bank?.let { b ->
                when (val m = app.trackit.core.accounts.AccountMatcher.match(app.trackit.core.accounts.AccountKey(b, AccountKind.BANK, r.last4), known)) {
                    is app.trackit.core.accounts.AccountMatch.Exact -> m.id
                    is app.trackit.core.accounts.AccountMatch.Fits -> m.id
                    else -> null
                }
            } ?: continue
        readings.getOrPut(id) { ArrayList() } += WorthHistory.Reading(r.receivedAt, bal)
    }

    val banks = ArrayList<WorthHistory.Bank>()
    val worked = ArrayList<WorthHistory.Worked>()
    for (a in accounts) {
        when {
            a.id == cash -> if (a.balanceAt != null) worked += WorthHistory.Worked(
                cashBalanceNow().paise, clock.nowMillis(),
                txns.map { it.atMillis to cashDelta(it, cash).paise }.filter { it.second != 0L },
            )
            a.kind == AccountKind.CREDIT_CARD -> if (a.balancePaise != null && a.balanceSource == "HAND") worked += WorthHistory.Worked(
                a.balancePaise, a.balanceAt ?: clock.nowMillis(),
                txns.map { it.atMillis to -cashDelta(it, a.id).paise }.filter { it.second != 0L }, owed = true,
            )
            a.balancePaise == null -> Unit
            else -> banks += WorthHistory.Bank(
                (readings[a.id].orEmpty() + listOfNotNull(a.balanceAt?.let { WorthHistory.Reading(it, a.balancePaise) })).distinct(),
                txns.filter { it.accountId == a.id || it.toAccountId == a.id }.map { it.atMillis to cashDelta(it, a.id).paise }.filter { it.second != 0L },
            )
        }
    }
    val values = db.wealth().values().groupBy { it.holdingId }
    val holdings = db.wealth().holdings().filter { !it.archived }.mapNotNull { h ->
        // R7-21: a holding counts at its first known value from the start, not from the day it was entered, so the
        // older points include it and entering it today is not shown as growth.
        values[h.id]?.map { LocalDate.parse(it.date) to it.valuePaise }?.sortedBy { it.first }?.takeIf { it.isNotEmpty() }
            ?.mapIndexed { i, x -> if (i == 0) app.trackit.core.wealth.WealthMath.OPENING to x.second else x }?.let(WorthHistory::Holding)
    }

    val first = clock.dateTime(txns.minOf { it.atMillis }).toLocalDate()
    // R10-15: every point before today is rebuilt the same way: each month end, and each day the app saved a point
    // since it was first opened. A bank balance or a holding entered later then counts from the start in all of
    // them, so entering it is never growth and the chart has no jump at the end. Today's point is the live total.
    val dates = sortedSetOf<LocalDate>()
    var m = YearMonth.from(first)
    while (true) {
        val end = m.atEndOfMonth()
        if (!end.isBefore(today)) break
        dates += end
        m = m.plusMonths(1)
    }
    for (s in snaps) LocalDate.parse(s.date).takeIf { it.isBefore(today) && !it.isBefore(first) }?.let { dates += it }
    val cuts = dates.map { it to clock.millis(it.plusDays(1).atStartOfDay()) }
    val points = WorthHistory.points(cuts, banks, worked, holdings)
    db.withTransaction {
        db.snapshots().deleteBefore(today.toString())
        for ((d, v) in points) db.snapshots().put(NetWorthSnapshotEntity(d.toString(), v))
    }
    points.size
}

suspend fun Repo.lastSmsBalance(accountId: Long): Pair<Money, LocalDate>? = r3io {
    db.sms().all().asSequence()
        .filter { it.balancePaise != null && it.txnId != null }
        .sortedByDescending { it.receivedAt }
        .firstOrNull { r -> db.txns().get(r.txnId!!)?.accountId == accountId }
        ?.let { Money(it.balancePaise!!) to clock.dateTime(it.receivedAt).toLocalDate() }
}

/** The day of each account's latest transaction, for "seen 8 Dec" on the Accounts list. */
suspend fun Repo.accountLastSeen(): Map<Long, LocalDate> = r3io {
    val m = HashMap<Long, Long>()
    for (t in db.txns().all()) t.accountId?.let { if ((m[it] ?: 0L) < t.atMillis) m[it] = t.atMillis }
    m.mapValues { clock.dateTime(it.value).toLocalDate() }
}

/** How many of an account's transactions came from the import, for "all from the import". */
suspend fun Repo.importedCounts(): Map<Long, Int> = r3io {
    val m = HashMap<Long, Int>()
    for (t in db.txns().all()) if (t.source == TxnSource.IMPORT) t.accountId?.let { m[it] = (m[it] ?: 0) + 1 }
    m
}

const val NOT_SAME_KEY = "accounts.notSame"

/** Pairs the owner said are different accounts, so they are not flagged again (R3-8). */
fun notSamePairs(settings: Map<String, String>): Set<String> = settings[NOT_SAME_KEY].orEmpty().split(';').filter { it.isNotBlank() }.toSet()
fun pairKey(a: Long, b: Long) = if (a < b) "$a-$b" else "$b-$a"

suspend fun Repo.markNotSame(a: Long, b: Long) {
    val s = observeSettingsOnce()
    putSetting(NOT_SAME_KEY, (notSamePairs(s) + pairKey(a, b)).joinToString(";"))
}
