package app.trackit.data

import androidx.room.withTransaction
import app.trackit.core.categorise.CategoryLooks
import app.trackit.core.categorise.PayeeKeys
import app.trackit.core.insights.Fixed
import app.trackit.core.insights.FixedCosts
import app.trackit.core.insights.InsightView
import app.trackit.core.insights.Insights
import app.trackit.core.insights.NetWorth
import app.trackit.core.insights.NetWorthPart
import app.trackit.core.insights.PartKind
import app.trackit.core.insights.PartSource
import app.trackit.core.insights.RecurringFinder
import app.trackit.core.insights.RepeatCost
import app.trackit.core.insights.RepeatSuggestion
import app.trackit.core.insights.SnapshotGrowth
import app.trackit.core.insights.SpendPoint
import app.trackit.core.model.AccountKind
import app.trackit.core.model.BudgetMode
import app.trackit.core.model.CategoryKind
import app.trackit.core.model.Money
import app.trackit.core.model.TxnType
import app.trackit.core.recurring.Recurrence
import app.trackit.core.sms.BankDirectory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.YearMonth

// Round 2 data (R2-*). Functions that take no suspend are for use inside a database transaction.

/** The Miscellaneous category, made if missing (R2-12). It can't be deleted. */
fun Repo.miscId(): Long {
    val all = db.categories().all()
    all.firstOrNull { it.name.equals(CategoryLooks.MISC, true) && it.kind == CategoryKind.SPEND }?.let { return it.id }
    all.firstOrNull { it.name.equals(CategoryLooks.MISC, true) }?.let { return it.id }
    val l = CategoryLooks.MISC_LOOK
    return db.categories().insert(CategoryEntity(name = CategoryLooks.MISC, color = l.color, icon = l.icon, kind = CategoryKind.SPEND, sort = 999))
}

/** The one Cash wallet, made if missing (R2-5). */
fun Repo.cashId(): Long {
    db.accounts().all().firstOrNull { it.kind == AccountKind.CASH }?.let { return it.id }
    return db.accounts().insert(AccountEntity(name = "Cash", bank = "Cash", kind = AccountKind.CASH, last4 = null, includeInNetWorth = true, emergency = true))
}

private suspend fun <T> Repo.rtx(block: suspend () -> T): T = withContext(Dispatchers.IO) { db.withTransaction { block() } }
private suspend fun <T> Repo.rio(block: suspend () -> T): T = withContext(Dispatchers.IO) { block() }

/**
 * Brings a round 1 database up to round 2, once, and keeps the fixed parts in place on every start: Miscellaneous and
 * Cash exist, every category has an icon, every spend or income has a category, and senders that are not banks are
 * no longer read (R2-1, R2-4, R2-5, R2-12, R2-20).
 */
fun Repo.ensureRound2() {
    val misc = miscId()
    cashId()
    for (c in db.categories().all()) if (c.icon.isBlank()) {
        val look = CategoryLooks.guess(c.name)
        db.categories().update(c.copy(icon = look.icon))
    }
    db.txns().fillCategory(misc)
    if (db.settings().get(Settings.R2_CLEANUP) == "1") return
    // Senders that were turned on in round 1 but are not banks.
    db.settings().get(Settings.SMS_SENDERS)?.let { s ->
        val keep = s.split(',').filter { it.isNotBlank() }.filter { key ->
            BankDirectory.all.any { it.short == key } || BankDirectory.bankFor(key) != null
        }
        db.settings().put(SettingEntity(Settings.SMS_SENDERS, keep.joinToString(",")))
    }
    // Accounts made from a shop or app sender ("SWIGGY Bank"), with nothing on them, go (R2-4).
    val used = db.txns().all().flatMap { listOfNotNull(it.accountId, it.toAccountId) }.toSet() + db.recurring().all().mapNotNull { it.rule.accountId }
    for (a in db.accounts().all()) {
        if (a.kind == AccountKind.CASH || a.id in used) continue
        if (BankDirectory.bankNamed(a.bank) == null && BankDirectory.bankNamed(a.name) == null) db.accounts().delete(a.id)
    }
    db.settings().put(SettingEntity(Settings.R2_CLEANUP, "1"))
}

// ---------- accounts (R2-2, R2-3) ----------

/**
 * Moves everything on [others] to [keep] and deletes them (R2-3): transactions on both sides, repeating items and
 * transfer suggestions. A balance is kept from [keep], or taken from the newest of the others when [keep] has none.
 */
suspend fun Repo.mergeAccounts(keep: Long, others: Collection<Long>, name: String? = null) = rtx {
    val target = db.accounts().get(keep) ?: return@rtx
    var best = target
    for (id in others) {
        if (id == keep) continue
        val o = db.accounts().get(id) ?: continue
        db.txns().moveAccount(id, keep)
        db.txns().moveToAccount(id, keep)
        db.recurring().moveAccount(id, keep)
        db.sms().moveAccount(id, keep)
        if (best.balancePaise == null || (o.balancePaise != null && (o.balanceAt ?: 0) > (best.balanceAt ?: 0) && target.balancePaise == null)) {
            best = best.copy(balancePaise = o.balancePaise, balanceAt = o.balanceAt, balanceSource = o.balanceSource)
        }
        db.accounts().delete(id)
    }
    // A transfer from an account to itself after a merge is no longer a transfer between two accounts.
    for (t in db.txns().all()) if (t.type.isMove && t.accountId == keep && t.toAccountId == keep) db.txns().update(t.copy(toAccountId = null))
    db.accounts().update(best.copy(id = keep, name = name?.trim()?.ifBlank { null } ?: target.name, last4 = target.last4 ?: best.last4))
}

/** Groups of accounts that are surely the same: same bank, side and last 4 (R2-3). */
suspend fun Repo.sureMerges(): List<List<AccountEntity>> = rio {
    db.accounts().all().filter { it.kind != AccountKind.CASH && it.last4 != null && it.last4.length == 4 }
        .groupBy { Triple(it.bank.lowercase(), if (it.kind == AccountKind.CREDIT_CARD) "card" else if (it.kind == AccountKind.WALLET) "wallet" else "bank", it.last4) }
        .values.filter { it.size > 1 }
}

/** The last account used on the Add screen, if it still exists (R2-9). */
suspend fun Repo.lastAccount(): Long? = rio {
    fun live(id: Long?) = id?.takeIf { db.accounts().get(it)?.archived == false }
    live(db.settings().get(Settings.LAST_ACCOUNT)?.toLongOrNull())
        // Nothing added by hand yet: the account of the latest spend, or the only account.
        ?: live(db.txns().lastSpendAccount())
        ?: db.accounts().all().filter { !it.archived }.singleOrNull()?.id
}

/** Sets an account's balance by hand (R2-6); for Cash it is the opening balance from now on (R2-5). */
suspend fun Repo.setBalance(accountId: Long, balance: Money?) = rio {
    val a = db.accounts().get(accountId) ?: return@rio
    db.accounts().update(a.copy(balancePaise = balance?.paise, balanceAt = if (balance == null) null else clock.nowMillis(), balanceSource = if (balance == null) null else "HAND"))
}

// ---------- cash (R2-5) ----------

/** What one transaction does to the Cash wallet: spends lower it, income and withdrawals into it raise it. */
fun cashDelta(t: TxnEntity, cash: Long): Money {
    val amt = Money(t.amountPaise)
    return when {
        t.type.isMove && t.toAccountId == cash && t.accountId != cash -> amt
        t.type.isMove && t.accountId == cash && t.toAccountId != cash -> -amt
        t.accountId != cash -> Money.ZERO
        t.type == TxnType.EXPENSE -> -amt
        t.type == TxnType.INCOME || t.type == TxnType.REFUND -> amt
        else -> Money.ZERO
    }
}

/** R11-3: Cash from the one ledger, so every screen shows the same figure. */
fun Repo.cashBalanceNow(ledger: app.trackit.core.ledger.Ledger? = null): Money {
    val id = cashId()
    val a = db.accounts().get(id) ?: return Money.ZERO
    if (a.balanceAt == null) return Money(a.balancePaise ?: 0)
    return ledgerBalance(ledger ?: ledgerNow(), id) ?: Money(a.balancePaise ?: 0)
}

suspend fun Repo.cashBalance(): Money = rio { cashBalanceNow() }

/**
 * R11-3: a bank account's balance now, from the one ledger: its newest balance (from a bank message or set by hand)
 * plus what moved in or out after it. Money a bank message's balance already holds is never added again, because
 * each side of a transaction counts from its own message's time. Null when no balance is known.
 */
fun Repo.bankBalanceNow(a: AccountEntity, ledger: app.trackit.core.ledger.Ledger? = null): Money? {
    if (a.balancePaise == null) return null
    return ledgerBalance(ledger ?: ledgerNow(), a.id) ?: Money(a.balancePaise)
}

// ---------- net worth (R2-6, R2-7, R2-8) ----------

private val groupOfAsset = mapOf(AssetGroup.MARKET to "Market", AssetGroup.DEPOSITS to "Deposits", AssetGroup.RETIREMENT to "Retirement", AssetGroup.OTHER to "Other")

fun Repo.netWorthPartsNow(ledger: app.trackit.core.ledger.Ledger? = null): List<NetWorthPart> {
    val l = ledger ?: ledgerNow()
    val parts = ArrayList<NetWorthPart>()
    val cash = cashId()
    fun date(ms: Long?) = ms?.let { clock.dateTime(it).toLocalDate() }
    for (a in db.accounts().all()) {
        if (a.archived || !a.includeInNetWorth) continue
        val group = if (a.kind == AccountKind.WALLET) "Wallets" else "Savings"
        when {
            // Cash counts once the user has set what is in the wallet; until then it is "not counted yet", never ₹0.
            a.id == cash -> parts += if (a.balanceAt != null) NetWorthPart(a.name, PartKind.CASH, cashBalanceNow(l), PartSource.COMPUTED, clock.today(), "Cash", a.id, "Cash")
            else NetWorthPart(a.name, PartKind.CASH, null, PartSource.NONE, null, "Cash", a.id, "Cash")
            // R11-12: unpaid card spends are owed: a due typed by hand, then the card's spends and bill payments since.
            a.kind == AccountKind.CREDIT_CARD -> {
                val owed = ledgerBalance(l, a.id)?.let { -it }
                parts += when {
                    owed == null -> NetWorthPart(a.name, PartKind.CARD_DUE, null, PartSource.NONE, null, "Card dues", a.id, a.bank)
                    a.balanceSource == "HAND" && a.balanceAt != null -> NetWorthPart(a.name, PartKind.CARD_DUE, owed, PartSource.HAND, date(a.balanceAt), "Card dues", a.id, a.bank)
                    else -> NetWorthPart(a.name, PartKind.CARD_DUE, owed, PartSource.COMPUTED, clock.today(), "Card dues", a.id, a.bank)
                }
            }
            a.balancePaise == null -> parts += NetWorthPart(a.name, PartKind.ACCOUNT, null, PartSource.NONE, null, group, a.id, a.bank)
            else -> parts += NetWorthPart(
                a.name, PartKind.ACCOUNT, bankBalanceNow(a, l)!!, if (a.balanceSource == "HAND") PartSource.HAND else PartSource.SMS,
                date(a.balanceAt), group, a.id, a.bank,
            )
        }
    }
    val types = db.wealth().types().associateBy { it.id }
    val values = db.wealth().values().groupBy { it.holdingId }
    for (h in db.wealth().holdings()) {
        if (h.archived) continue
        val last = values[h.id]?.maxByOrNull { it.date } ?: continue
        val type = types[h.assetTypeId]
        parts += NetWorthPart(h.name, PartKind.HOLDING, Money(last.valuePaise), PartSource.HOLDING, LocalDate.parse(last.date), type?.name ?: groupOfAsset[type?.group] ?: "Other", h.id)
    }
    return NetWorth.ordered(parts)
}

suspend fun Repo.netWorthParts(): List<NetWorthPart> = rio { netWorthPartsNow() }

/** Writes today's net worth, once a day the app opens (R2-7). */
suspend fun Repo.recordSnapshot() = rio {
    val total = NetWorth.total(netWorthPartsNow())
    db.snapshots().put(NetWorthSnapshotEntity(clock.today().toString(), total.paise))
}

fun Repo.observeSnapshots(): Flow<List<Pair<LocalDate, Money>>> =
    db.snapshots().observeAll().map { l -> l.map { LocalDate.parse(it.date) to Money(it.paise) } }

suspend fun Repo.growth(windowDays: Long?): SnapshotGrowth = rio {
    SnapshotGrowth.of(db.snapshots().all().map { LocalDate.parse(it.date) to Money(it.paise) }, clock.today(), windowDays)
}

/**
 * Emergency money (R2-8): accounts marked as emergency money (Cash is by default) and holdings marked as reachable.
 * Null when none of them has a known amount, so the app never says "covered" without numbers.
 */
suspend fun Repo.emergencyMoney(): Money? = rio {
    // R7-14: each source counts the part the owner set, or all of it.
    val on = emergencySourcesNow().filter { it.on && it.value != null }
    if (on.isEmpty()) null else on.fold(Money.ZERO) { a, s -> a + s.counted }
}

// ---------- fixed costs and insights (R2-15, R2-29) ----------

private fun Repo.spendPoints(): List<SpendPoint> = db.txns().all().filter { it.type == TxnType.EXPENSE }.map { t ->
    val key = if (PayeeKeys.isPlaceholder(t.payee)) "cat:${t.categoryId}" else PayeeKeys.normaliseName(t.payee) ?: t.payee.lowercase()
    SpendPoint(key, t.payee, t.categoryId, clock.dateTime(t.atMillis).toLocalDate(), Money(t.amountPaise))
}

/** Each active repeating item's cost per month. */
private fun Repo.repeatCosts(): List<RepeatCost> = db.recurring().all().map { it.rule }
    .filter { !it.paused && it.kind != RecurringKind.INCOME && it.kind != RecurringKind.INVESTMENT && it.kind != RecurringKind.TRANSFER }
    .map { RepeatCost(it.name, it.categoryId, Money(Math.round(it.amountPaise * Repo.scheduleOf(it).perMonth()))) }

suspend fun Repo.fixedCosts(): FixedCosts = rio {
    val fixedCats = db.categories().all().filter { it.budgetMode == BudgetMode.FIXED }.map { it.id }.toSet()
    Fixed.costs(repeatCosts(), fixedCats, spendPoints(), clock.today())
}

suspend fun Repo.insights(): InsightView = rio {
    val cats = db.categories().all()
    val fixedCats = cats.filter { it.budgetMode == BudgetMode.FIXED }.map { it.id }.toSet()
    val spends = spendPoints()
    val fixed = Fixed.costs(repeatCosts(), fixedCats, spends, clock.today())
    Insights.of(spends, cats.associate { it.id to it.name }, clock.today(), fixed = fixed)
}

/** Payments that repeat monthly and are not repeating items yet (R2-15). */
suspend fun Repo.repeatSuggestions(): List<RepeatSuggestion> = rio {
    val known = db.recurring().all().map { it.rule }.flatMap { r ->
        listOfNotNull(PayeeKeys.normaliseName(r.name), r.matchText.takeIf { it.isNotBlank() })
    }.toSet()
    val dismissed = db.settings().get("repeat_dismissed")?.split('|')?.toSet() ?: emptySet()
    RecurringFinder.find(spendPoints(), clock.today(), known + dismissed)
}

suspend fun Repo.dismissRepeatSuggestion(key: String) = rio {
    val old = db.settings().get("repeat_dismissed")?.split('|')?.filter { it.isNotBlank() } ?: emptyList()
    db.settings().put(SettingEntity("repeat_dismissed", (old + key).distinct().takeLast(100).joinToString("|")))
}

/** Makes a repeating bill from a suggestion (R2-15), only when the user says yes. */
suspend fun Repo.acceptRepeatSuggestion(s: RepeatSuggestion): Long = rtx {
    val last = db.txns().all().filter { it.type == TxnType.EXPENSE && (PayeeKeys.normaliseName(it.payee) == s.key || "cat:${it.categoryId}" == s.key) }.maxByOrNull { it.atMillis }
    val start = YearMonth.from(clock.today()).plusMonths(1).atDay(1)
    val r = RecurringEntity(
        name = s.name, kind = RecurringKind.BILL, amountPaise = s.amount.paise, categoryId = s.categoryId, accountId = last?.accountId,
        dayOfMonth = s.dayOfMonth, startDate = start.toString(), autoPost = false, matchText = s.key.takeIf { !it.startsWith("cat:") } ?: "",
    )
    db.recurring().insert(r)
}

/** Repeating items by kind with their next date and amount, for Home (R2-28). */
data class UpcomingRepeat(val id: Long, val name: String, val kind: RecurringKind, val next: LocalDate?, val amount: Money, val categoryId: Long?, val accountId: Long?, val everyMonths: Int, val perMonth: Double = 1.0 / everyMonths)

suspend fun Repo.upcomingRepeats(): List<UpcomingRepeat> = rio {
    val today = clock.today()
    db.recurring().all().map { it.rule }.filter { !it.paused }.map { r ->
        val s = Repo.scheduleOf(r)
        val skips = skipsNow(app.trackit.core.recurring.SkipWindows.keyFor(r.id))
        val next = if (skips.isEmpty()) Recurrence.nextDue(s, today.minusDays(1))
            else app.trackit.core.recurring.SkipWindows.without(skips, Recurrence.dueDates(s, today, today.plusYears(5))).firstOrNull()
        val amount = next?.let { Recurrence.amountOn(Money(r.amountPaise), s.start, Repo.riseOf(r), it) } ?: Money(r.amountPaise)
        UpcomingRepeat(r.id, r.name, r.kind, next, amount, r.categoryId, r.accountId, maxOf(1, r.everyMonths), Repo.scheduleOf(r).perMonth())
    }.sortedBy { it.next ?: LocalDate.MAX }
}

// ---------- search (R2-16) ----------

suspend fun Repo.search(query: String, limit: Int = 200): List<TxnEntity> = rio {
    val q = query.trim()
    if (q.isEmpty()) return@rio emptyList()
    val paise = Money.parse(q)?.paise ?: 0L
    db.txns().search("%" + q.replace("%", "").replace("_", "") + "%", paise, limit)
}

// ---------- hide amounts (R2-25) ----------

data class HideState(val on: Boolean, val wealth: Boolean, val spends: Boolean, val txns: Boolean) {
    val hideWealth get() = on && wealth
    val hideSpends get() = on && spends
    val hideTxns get() = on && txns

    companion object {
        fun of(s: Map<String, String>) = HideState(
            on = s[Settings.HIDE_ON] == "1",
            wealth = (s[Settings.HIDE_WEALTH] ?: "1") == "1",
            spends = (s[Settings.HIDE_SPENDS] ?: "1") == "1",
            txns = (s[Settings.HIDE_TXNS] ?: "0") == "1",
        )
    }
}

fun Repo.observeHide(): Flow<HideState> = observeSettings().map { HideState.of(it) }

suspend fun Repo.toggleEye() = rio {
    val on = db.settings().get(Settings.HIDE_ON) == "1"
    db.settings().put(SettingEntity(Settings.HIDE_ON, if (on) "0" else "1"))
}

suspend fun Repo.setHide(wealth: Boolean, spends: Boolean, txns: Boolean) = rio {
    db.settings().put(SettingEntity(Settings.HIDE_WEALTH, if (wealth) "1" else "0"))
    db.settings().put(SettingEntity(Settings.HIDE_SPENDS, if (spends) "1" else "0"))
    db.settings().put(SettingEntity(Settings.HIDE_TXNS, if (txns) "1" else "0"))
}

/** Category ids by how often they were used in the last 90 days (R2-21). */
suspend fun Repo.categoryUsage(): List<Long> = rio { db.txns().categoriesByUse(clock.nowMillis() - 90L * 24 * 3600 * 1000) }
