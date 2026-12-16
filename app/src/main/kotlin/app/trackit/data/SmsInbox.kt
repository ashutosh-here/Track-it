package app.trackit.data

import app.trackit.core.categorise.OwnMoney
import androidx.room.withTransaction
import app.trackit.core.categorise.Categoriser
import app.trackit.core.categorise.IncomeHints
import app.trackit.core.categorise.PayeeKeys
import app.trackit.core.model.AccountKind
import app.trackit.core.model.CategoryKind
import app.trackit.core.model.Money
import app.trackit.core.model.TxnSource
import app.trackit.core.model.TxnType
import app.trackit.core.recurring.RecurringMatch
import app.trackit.core.sms.BankDirectory
import app.trackit.core.sms.Direction
import app.trackit.core.sms.Instrument
import app.trackit.core.sms.ParsedSms
import app.trackit.core.sms.SmsReader
import app.trackit.core.sms.SmsResult
import app.trackit.core.link.Confidence
import app.trackit.core.link.Link
import app.trackit.core.link.LinkFlag
import app.trackit.core.link.LinkKind
import app.trackit.core.link.LinkMemory
import app.trackit.core.link.LinkTxn
import app.trackit.core.link.Linker
import app.trackit.core.link.OwnHandles
import app.trackit.core.categorise.MatchKind
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext

/** R9-6: raised when the SMS reader learns wordings it used to skip; an update then looks again at the last week once. */
const val READER_VERSION = 9

/** What the user decided for one SMS on the review screen (SM-6). */
data class ReviewChoice(
    val type: TxnType,
    val categoryId: Long?,
    val tagIds: Set<Long>,
    val payee: String,
    val toAccountId: Long? = null,
    val note: String = "",
)

/** What a notification says about one message (SM-14). */
enum class NoteKind { SPEND, INCOME, REFUND, TRANSFER, CARD_PAYMENT, QUESTION }

data class TxnNote(
    val smsId: Long,
    val txnId: Long?,
    val kind: NoteKind,
    val amount: Money,
    val payee: String,
    val account: String?,
    val toAccount: String?,
    val category: String?,
    val tags: List<String>,
    val confirmed: Boolean,
    /** Earlier notifications this one replaces, because their message is now part of the same move. */
    val replaces: List<Long>,
)

/** The SMS pipeline on the phone (SM-1 … SM-10, RC-3). Nothing here leaves the device. */
class SmsInbox(private val db: TrackitDb, val repo: Repo) {
    private val clock get() = repo.clock
    private suspend fun <T> tx(block: suspend () -> T): T = withContext(Dispatchers.IO) { db.withTransaction { block() } }
    private suspend fun <T> io(block: suspend () -> T): T = withContext(Dispatchers.IO) { block() }

    fun observePending(): Flow<List<SmsRecordEntity>> = db.sms().observePending()
    fun observePendingCount(): Flow<Int> = db.sms().observePendingCount()

    /** Bank short names the user enabled, or null when SMS reading is off. */
    suspend fun enabledBanks(): Set<String>? = io {
        if (db.settings().get(Settings.SMS_ENABLED) != "1") return@io null
        db.settings().get(Settings.SMS_SENDERS)?.split(',')?.filter { it.isNotBlank() }?.toSet() ?: emptySet()
    }

    suspend fun scanFrom(): Long = io { db.settings().get(Settings.SMS_SCAN_FROM)?.toLongOrNull() ?: 0L }
    suspend fun lastReceived(): Long = io { db.sms().lastReceived() ?: 0L }

    /** R12-3: when the inbox was last looked through, for the health check in Bank SMS. */
    suspend fun markScanned(at: Long) = io { db.settings().put(SettingEntity(Settings.SMS_LAST_SCAN, at.toString())) }
    suspend fun lastScanned(): Long? = io { db.settings().get(Settings.SMS_LAST_SCAN)?.toLongOrNull() }

    /** R9-6: true once after an update whose reader reads more wordings than the one before. */
    suspend fun needsReread(): Boolean = io { (db.settings().get(Settings.SMS_REREAD)?.toIntOrNull() ?: 0) < READER_VERSION }
    suspend fun markReread() = io { db.settings().put(app.trackit.data.SettingEntity(Settings.SMS_REREAD, READER_VERSION.toString())) }

    /**
     * R9-6: a message that an older reader skipped (kept only as "seen", with no text) is read again with this reader.
     * Only such machine-skipped records are touched: anything the user confirmed, dismissed or deleted stays as it is.
     * What is found waits in Review and is never posted by itself. Returns the new record's id, or null.
     */
    suspend fun reread(sender: String, body: String, receivedMillis: Long, enabled: Set<String>? = null): Long? {
        val on = enabled ?: enabledBanks() ?: return null
        if (senderKey(sender) !in on) return null
        val hash = SmsReader.hash(sender, body, receivedMillis)
        val old = io { db.sms().byHash(hash) } ?: return null
        if (old.status != SmsStatus.IGNORED || old.body.isNotEmpty() || old.amountPaise != null || old.bank != null || old.txnId != null) return null
        val p = (SmsReader.read(sender, body, clock.dateTime(receivedMillis).toLocalDate()) as? SmsResult.Parsed)?.sms ?: return null
        return tx {
            db.sms().deleteRecord(old.id)
            val id = place(sender, body, hash, receivedMillis, p, review = true)
            // Still a copy or a duplicate: remember it as seen again, as before.
            if (id == null && db.sms().exists(hash) == 0) db.sms().insert(old.copy(id = 0))
            id
        }
    }

    /** Which sender the user would have to enable for this SMS: a bank's short name, or the header for unknown senders. */
    fun senderKey(sender: String): String = BankDirectory.bankFor(sender)?.short ?: BankDirectory.header(sender)

    /** What became of one message as it arrived (R12-3). The words are never kept here. */
    enum class Outcome(val text: String) {
        READING_OFF("reading bank SMS is off"),
        NOT_CHOSEN("this bank is not picked in Bank SMS"),
        NO_TRANSACTION("no transaction in it"),
        ALREADY_SEEN("already read"),
        ADDED("added"),
        FAILED("could not be read, tried again later"),
    }
    data class Read(val id: Long?, val outcome: Outcome)

    /** Feeds one message through the pipeline. Returns the record id if it became a transaction or a review item. */
    suspend fun ingest(sender: String, body: String, receivedMillis: Long, enabled: Set<String>? = null): Long? =
        ingestWithReason(sender, body, receivedMillis, enabled).id

    /** As [ingest], and says what became of the message (R12-3). */
    suspend fun ingestWithReason(sender: String, body: String, receivedMillis: Long, enabled: Set<String>? = null): Read {
        val on = enabled ?: enabledBanks() ?: return Read(null, Outcome.READING_OFF)
        if (senderKey(sender) !in on) return Read(null, Outcome.NOT_CHOSEN)
        val hash = SmsReader.hash(sender, body, receivedMillis)
        val received = clock.dateTime(receivedMillis)
        val parsed = when (val r = SmsReader.read(sender, body, received.toLocalDate())) {
            is SmsResult.Ignored -> {
                // Remember only that it was seen, not what it said.
                io { db.sms().insert(SmsRecordEntity(sender = BankDirectory.header(sender), body = "", bodyHash = hash, receivedAt = receivedMillis, status = SmsStatus.IGNORED, bank = null, type = null, amountPaise = null, last4 = null, instrument = null, payee = null, ref = null, balancePaise = null)) }
                return Read(null, Outcome.NO_TRANSACTION)
            }
            is SmsResult.Parsed -> r.sms
        }
        val id = tx { place(sender, body, hash, receivedMillis, parsed) }
        return Read(id, if (id != null) Outcome.ADDED else Outcome.ALREADY_SEEN)
    }

    /** One line of the reading log (R12-3): when, which bank, what became of it. */
    data class LogLine(val atMillis: Long, val bank: String, val outcome: Outcome)

    /** Adds to the reading log, newest first, keeping the last 20. Only bank senders are logged, never the words. */
    suspend fun log(sender: String, atMillis: Long, outcome: Outcome) = io {
        val bank = BankDirectory.bankFor(sender)?.short ?: return@io
        val old = db.settings().get(Settings.SMS_LOG).orEmpty().lines().filter { it.isNotBlank() }
        val line = "$atMillis|$bank|${outcome.name}"
        db.settings().put(SettingEntity(Settings.SMS_LOG, (listOf(line) + old).take(20).joinToString("\n")))
    }

    suspend fun readLog(): List<LogLine> = io {
        db.settings().get(Settings.SMS_LOG).orEmpty().lines().mapNotNull { l ->
            val p = l.split('|')
            if (p.size != 3) null else LogLine(p[0].toLongOrNull() ?: return@mapNotNull null, p[1], runCatching { Outcome.valueOf(p[2]) }.getOrNull() ?: return@mapNotNull null)
        }
    }

    private fun kindOf(p: ParsedSms): AccountKind = when (p.instrument) {
        Instrument.CREDIT_CARD -> AccountKind.CREDIT_CARD
        // A debit card or UPI spends from the bank account, so it is that account (R3-8, R3-12).
        Instrument.WALLET -> AccountKind.WALLET
        else -> AccountKind.BANK
    }

    /**
     * The account an SMS belongs to (R2-2): bank + kind + last 4 digits. Masked digits that fit more than one account
     * give null, so the review screen asks. Only known banks make accounts (R2-1, R2-4).
     */
    private fun accountFor(bank: String, kind: AccountKind, last4: String?, debitCard: Boolean = false): Long? {
        val key = app.trackit.core.accounts.AccountKey(bank, kind, last4)
        val match = app.trackit.core.accounts.AccountMatcher.match(key, repo.knownAccounts())
        // A debit card's digits are the card's, not the account's (R3-8): with one bank account at that bank it is
        // that account, and the card's digits are kept as one more name for it; with several, the owner is asked.
        if (debitCard && match == app.trackit.core.accounts.AccountMatch.New) {
            val banks = db.accounts().all().filter { !it.archived && it.kind != AccountKind.CREDIT_CARD && it.kind != AccountKind.WALLET && it.kind != AccountKind.CASH && it.bank.equals(bank, true) }
            if (banks.size == 1) {
                val a = banks[0]
                db.accounts().update(a.copy(aliasKeys = (a.aliasKeys.split(';').filter { it.isNotBlank() } + keyText(bank, AccountKind.BANK, last4)).distinct().joinToString(";")))
                return a.id
            }
            if (banks.size > 1) return null
        }
        return when (val m = match) {
            is app.trackit.core.accounts.AccountMatch.Exact -> m.id
            is app.trackit.core.accounts.AccountMatch.Fits -> {
                // An account made without digits learns them from the first message that has all four.
                db.accounts().get(m.id)?.let { a -> if (a.last4 == null && last4 != null && last4.length == 4) db.accounts().update(a.copy(last4 = last4, name = app.trackit.core.accounts.AccountNames.label(key))) }
                m.id
            }
            is app.trackit.core.accounts.AccountMatch.Ask -> null
            app.trackit.core.accounts.AccountMatch.New -> repo.accountForKey(key)
        }
    }

    /** Payee as shown: all-caps names become Title Case; UPI IDs stay as they are. */
    fun pretty(p: String?): String? {
        if (p == null) return null
        if ('@' in p) return p
        if (p.any { it.isLowerCase() }) return p
        return p.lowercase().split(' ').joinToString(" ") { w -> w.replaceFirstChar { it.uppercase() } }
    }

    private suspend fun place(sender: String, body: String, hash: String, receivedMillis: Long, p: ParsedSms, review: Boolean = false): Long? {
        if (db.sms().exists(hash) > 0) return null
        // Only a known bank makes an account; a shop or app sender ("SWIGGY") never does (R2-1, R2-4).
        val knownBank = p.bank ?: BankDirectory.bankFor(sender)
        val bank = knownBank?.short ?: BankDirectory.header(sender)
        val kind = kindOf(p)
        val accountId: Long? = if (knownBank == null) null else accountFor(bank, kind, p.last4, debitCard = p.instrument == Instrument.DEBIT_CARD)
        val receivedAt = clock.dateTime(receivedMillis)
        val at = if (p.date != null && p.date != receivedAt.toLocalDate()) p.date!!.atTime(receivedAt.toLocalTime()) else receivedAt
        val atMillis = clock.millis(at)
        // R8-4: banks sometimes send old alerts again ("sent again in error"). A copy is remembered as seen and adds nothing.
        if (resentCopy(sender, body, receivedMillis, bank, p)) {
            db.sms().insert(SmsRecordEntity(sender = BankDirectory.header(sender), body = "", bodyHash = hash, receivedAt = receivedMillis, status = SmsStatus.IGNORED, bank = null, type = null, amountPaise = null, last4 = null, instrument = null, payee = null, ref = null, balancePaise = null))
            return null
        }
        // Keep the last balance seen (SM-9). Card messages give a limit, not a balance. R11-3c: a re-sent copy (above)
        // or a message about an older day carries an old balance, so it never replaces the one the account has.
        val olderDay = p.date != null && p.date!!.isBefore(receivedAt.toLocalDate())
        if (accountId != null && p.balance != null && kind != AccountKind.CREDIT_CARD && !olderDay) {
            db.accounts().get(accountId)?.let { if ((it.balanceAt ?: 0) <= receivedMillis) db.accounts().update(it.copy(balancePaise = p.balance!!.paise, balanceAt = receivedMillis, balanceSource = "SMS")) }
        }
        val type = when {
            p.direction == Direction.DEBIT -> TxnType.EXPENSE
            p.refund -> TxnType.REFUND
            // Money into a credit card is the bill being paid, never income (R3-2).
            kind == AccountKind.CREDIT_CARD || p.cardPayment -> TxnType.CARD_PAYMENT
            else -> TxnType.INCOME
        }
        // No made-up payees like "HDFC credit" (R2-13): a message without one says what it was.
        val payee = pretty(p.payee) ?: when {
            p.cardPayment -> "Card bill payment"
            type == TxnType.INCOME -> "Money received"
            type == TxnType.REFUND -> "Refund"
            else -> "Payment"
        }

        var rec = SmsRecordEntity(
            sender = BankDirectory.header(sender), body = body, bodyHash = hash, receivedAt = receivedMillis, status = SmsStatus.PENDING,
            bank = bank, type = type, amountPaise = p.amount.paise, last4 = p.last4, instrument = p.instrument.name, payee = payee,
            ref = p.ref, balancePaise = p.balance?.paise,
        )
        val hour = 60 * 60 * 1000L

        // 0. The owner's own money coming back (a deposit paying out, money from their own account) is a transfer in,
        // never income (R4-1). If the import already has it, the message joins that row; otherwise it may still be
        // the other side of a debit from another of their accounts (step 3), and if not, it is saved as money in.
        val ownMoney = type == TxnType.INCOME && kind != AccountKind.CREDIT_CARD &&
            repo.ownMoneyRulesNow().let { (owner, vpas) -> OwnMoney.isOwnMoney("$payee $body", owner, vpas) }
        if (ownMoney) {
            val w = app.trackit.core.insights.DuplicateGuard.window(atMillis)
            val accounts = db.accounts().all().associateBy { it.id }
            db.txns().withAmount(p.amount.paise, w.first, w.last).firstOrNull { t ->
                t.type.isMove && t.smsId == null && t.accountId == null &&
                    (t.toAccountId == null || t.toAccountId == accountId || accounts[t.toAccountId]?.bank.equals(bank, true))
            }?.let { t ->
                val id = db.sms().insert(rec.copy(status = SmsStatus.CONFIRMED, txnId = t.id, linkType = TxnType.TRANSFER, linkSure = true))
                if (id > 0) db.txns().update(t.copy(smsId = id, toAccountId = t.toAccountId ?: accountId))
                return id
            }
        }

        // 1a. Already in the Axio import (R3-7): the import may have its own account for the same bank, so the bank and
        // side are enough.
        if (!ownMoney && (type == TxnType.EXPENSE || type == TxnType.INCOME)) {
            repo.importTwin(bank, p.instrument.name, p.amount.paise, atMillis, type == TxnType.EXPENSE)?.let { t ->
                val id = db.sms().insert(rec.copy(status = SmsStatus.CONFIRMED, txnId = t.id))
                if (id > 0) db.txns().update(t.copy(smsId = id, accountId = t.accountId ?: accountId))
                return id
            }
        }
        // 1. Already recorded by hand or by import (same account, same amount, within 2 days): link, don't add (R2-14).
        if (!ownMoney) run {
            val w = app.trackit.core.insights.DuplicateGuard.window(atMillis)
            val pool = db.txns().withAmount(p.amount.paise, w.first, w.last)
                .filter { it.smsId == null && it.source != TxnSource.RECURRING && sameDirection(it.type, type) }
            val hit = app.trackit.core.insights.DuplicateGuard.find(
                accountId, p.amount, atMillis, type == TxnType.EXPENSE,
                pool.map { app.trackit.core.insights.DupCandidate(it.id, it.accountId, Money(it.amountPaise), it.atMillis, it.type == TxnType.EXPENSE) },
            ) ?: return@run
            val t = pool.first { it.id == hit.id }
            val id = db.sms().insert(rec.copy(status = SmsStatus.CONFIRMED, txnId = t.id))
            if (id > 0) db.txns().update(t.copy(smsId = id, accountId = t.accountId ?: accountId))
            return id
        }

        // 2. A repeating item (RC-3).
        for (rw in db.recurring().all()) {
            if (ownMoney) break
            // R9-2: a guessed spend is never matched to a repeating item; the user says what it is in Review.
            if (p.guessed) break
            val r = rw.rule
            if (r.paused) continue
            // R7-6b: money cut from salary never leaves a bank, so no bank SMS is its instalment.
            if (r.fromSalary) continue
            val wantsDebit = r.kind != RecurringKind.INCOME
            if (wantsDebit != (p.direction == Direction.DEBIT)) continue
            if (type.isMove && r.kind == RecurringKind.INCOME) continue
            if (r.accountId != null && accountId != null && r.accountId != accountId) continue
            val due = RecurringMatch.dueFor(Repo.scheduleOf(r), Money(r.amountPaise), Repo.riseOf(r), p.amount, at.toLocalDate()) ?: continue
            if (r.startDate > due.toString()) continue
            val posted = db.txns().forDue(r.id, due.toString())
            if (posted != null) {
                val id = db.sms().insert(rec.copy(status = SmsStatus.CONFIRMED, txnId = posted.id, suggestedRecurringId = r.id))
                if (id > 0) db.txns().update(posted.copy(smsId = id, amountPaise = p.amount.paise, accountId = posted.accountId ?: accountId, atMillis = atMillis, updatedAt = clock.nowMillis()))
                return id
            }
            if (r.autoPost) {
                val id = db.sms().insert(rec.copy(status = SmsStatus.CONFIRMED, suggestedRecurringId = r.id))
                if (id <= 0) return null
                val txnType = when (r.kind) { RecurringKind.INCOME -> TxnType.INCOME; RecurringKind.INVESTMENT -> TxnType.TRANSFER; else -> TxnType.EXPENSE }
                val tid = db.txns().insert(TxnEntity(
                    type = txnType, amountPaise = p.amount.paise, atMillis = atMillis, payee = r.name, accountId = r.accountId ?: accountId,
                    categoryId = if (txnType == TxnType.TRANSFER) null else r.categoryId, note = r.note, countsInCap = txnType == TxnType.EXPENSE,
                    source = TxnSource.SMS, recurringId = r.id, recurringDue = due.toString(), smsId = id,
                    createdAt = clock.nowMillis(), updatedAt = clock.nowMillis(),
                ))
                db.txns().insertTags(rw.tags.map { TxnTagEntity(tid, it.id) })
                db.sms().update(rec.copy(id = id, status = SmsStatus.CONFIRMED, suggestedRecurringId = r.id, txnId = tid))
                // R7-8: the SIP or RD instalment from this SMS adds to its holding, once.
                if (r.kind == RecurringKind.INVESTMENT) repo.recordInvestmentNow(r, due, p.amount, fromSalary = false)
                return id
            }
            rec = rec.copy(suggestedRecurringId = r.id, suggestedCategoryId = r.categoryId, suggestedTagIds = rw.tags.joinToString(",") { it.id.toString() })
            break
        }

        // 3. Card bills and money moved between own accounts (SM-8, SM-11, SM-12).
        if (rec.suggestedRecurringId == null && type != TxnType.REFUND && accountId != null && !p.guessed) {
            when (val o = linkStep(rec, p, accountId, kind, atMillis)) {
                is LinkOutcome.Done -> return o.id
                is LinkOutcome.Ask -> rec = o.rec
                LinkOutcome.None -> Unit
            }
        }

        // Own money with no other side found: saved at once as money into this account.
        if (ownMoney && rec.linkType == null) {
            val id = db.sms().insert(rec.copy(linkType = TxnType.TRANSFER, linkSure = true))
            if (id <= 0) return null
            val now = clock.nowMillis()
            val tid = db.txns().insert(TxnEntity(
                type = TxnType.TRANSFER, amountPaise = p.amount.paise, atMillis = atMillis, payee = payee, accountId = null, toAccountId = accountId,
                categoryId = null, countsInCap = false, source = TxnSource.SMS, smsId = id, createdAt = now, updatedAt = now,
            ))
            db.sms().update(rec.copy(id = id, status = SmsStatus.CONFIRMED, txnId = tid, linkType = TxnType.TRANSFER, linkSure = true))
            return id
        }

        // 4. Smart category (SM-7, AC-*).
        var bySource = false
        if (rec.suggestedCategoryId == null && rec.linkType == null && !type.isMove) {
            // Income is known by who sent it into which account (SM-13), then by the usual keys.
            val keys = if (type == TxnType.INCOME) listOfNotNull(accountId?.let { PayeeKeys.sourceKey(payee, it) }) + PayeeKeys.keysFor(p.payee, null, body)
            else PayeeKeys.keysFor(p.payee, null, body)
            Categoriser.suggest(keys) { repo.lookup(it) }?.let { s ->
                bySource = s.matchedBy.kind == MatchKind.SOURCE
                if (db.categories().get(s.categoryId) != null) {
                    val tags = db.tags().all().map { it.id }.toSet()
                    rec = rec.copy(suggestedCategoryId = s.categoryId, suggestedTagIds = s.tagIds.filter { it in tags }.joinToString(","))
                }
            }
        }

        // A first salary credit, before the user has named its sender, is suggested as Salary from its wording.
        if (rec.suggestedCategoryId == null && rec.linkType == null && type == TxnType.INCOME && IncomeHints.looksLikeSalary(body)) {
            db.categories().all().firstOrNull { it.kind == CategoryKind.INCOME && !it.archived && it.name.equals("Salary", ignoreCase = true) }
                ?.let { rec = rec.copy(suggestedCategoryId = it.id) }
        }

        val id = db.sms().insert(rec)
        if (id <= 0) return null

        // 5. Optional: confirm straight away when the payee is already known (SM-10).
        // Salary and other income already named by the user for this sender and account are taken as before (SM-13).
        // R9-2: a guessed spend always waits in Review, whatever the auto-confirm setting.
        val auto = !p.guessed && !review && (db.settings().get(Settings.SMS_AUTO_CONFIRM) == "1" || bySource)
        if (auto && rec.suggestedCategoryId != null && rec.linkType == null && rec.suggestedTransferAccountId == null && rec.suggestedRecurringId == null) {
            val tid = insertTxn(rec.copy(id = id), accountId, ReviewChoice(type, rec.suggestedCategoryId, tagSet(rec.suggestedTagIds), payee), atMillis, auto = true)
            db.sms().update(rec.copy(id = id, status = SmsStatus.CONFIRMED, txnId = tid))
        }
        return id
    }

    /**
     * R8-4: is this a copy of an alert already read? Either the same words arrived at least 6 hours earlier, or the
     * message dates itself a day or more before it arrived and an alert for the same amount, card or account, payee
     * and reference was read on that date. Two real payments of the same amount on one day arrive together, so they stay.
     */
    private fun resentCopy(sender: String, body: String, receivedMillis: Long, bank: String, p: ParsedSms): Boolean {
        val hours6 = 6 * 60 * 60 * 1000L
        if (db.sms().sameBody(BankDirectory.header(sender), body).any { receivedMillis - it >= hours6 }) return true
        val stated = p.date ?: return false
        val arrived = clock.dateTime(receivedMillis).toLocalDate()
        if (!stated.isBefore(arrived)) return false
        val dayMs = 24 * 60 * 60 * 1000L
        val from = clock.millis(stated.atStartOfDay()) - dayMs
        val want = payeeKey(pretty(p.payee))
        return db.sms().withAmount(p.amount.paise, from, from + 3 * dayMs).any { r ->
            r.receivedAt < receivedMillis - hours6 && r.bank.equals(bank, true) && r.last4 == p.last4 &&
                (p.payee == null || payeeKey(r.payee) == want) && (r.ref == null || p.ref == null || r.ref == p.ref)
        }
    }

    private sealed interface LinkOutcome {
        data class Done(val id: Long?) : LinkOutcome
        data class Ask(val rec: SmsRecordEntity) : LinkOutcome
        data object None : LinkOutcome
    }

    private fun ownHandles(): OwnHandles {
        val accts = db.accounts().all()
        val extra = (db.settings().get(Settings.OWN_VPAS) ?: "").split(',').map { it.trim().lowercase() }.filter { it.isNotEmpty() }
        return OwnHandles(
            vpas = (accts.mapNotNull { it.vpa?.trim()?.lowercase()?.takeIf { v -> v.isNotEmpty() } } + extra).toSet(),
            last4ByAccount = accts.filter { it.kind != AccountKind.CREDIT_CARD && it.last4 != null }.associate { it.id.toString() to it.last4!! },
            cards = accts.filter { it.kind == AccountKind.CREDIT_CARD && it.last4 != null }.associate { it.id.toString() to it.last4!! },
        )
    }

    /** Answers the user gave before. A card bill is remembered by account and payee, a transfer by its two accounts. */
    private val memory = LinkMemory { k, from, to, payee ->
        db.links().get(k.name, from, if (k == LinkKind.CARD_BILL) payeeKey(payee) else to)?.yes
    }

    private fun payeeKey(p: String?) = (p ?: "").trim().lowercase()

    private fun flagsOf(p: ParsedSms?): Set<LinkFlag> = buildSet {
        if (p == null) return@buildSet
        if (p.cardBill) add(LinkFlag.CARD_BILL_DEBIT)
        if (p.cardPayment) add(LinkFlag.PAYMENT_RECEIVED)
        if (p.ownTransfer) add(LinkFlag.OWN_TRANSFER)
        if (p.refund) add(LinkFlag.REFUND)
    }

    private fun parse(r: SmsRecordEntity): ParsedSms? = (SmsReader.read(r.sender, r.body, clock.dateTime(r.receivedAt).toLocalDate()) as? SmsResult.Parsed)?.sms

    private fun moveName(t: TxnType) = if (t == TxnType.CARD_PAYMENT) "Credit card bill" else "Transfer"

    /**
     * Step 3 of [place]: joins this message with the other side of a card bill or a transfer.
     * Sure joins are saved at once as one Card payment or Transfer; unsure ones wait as a question (SM-12).
     */
    private fun linkStep(rec: SmsRecordEntity, p: ParsedSms, accountId: Long, kind: AccountKind, atMillis: Long): LinkOutcome {
        val day = 24 * 60 * 60 * 1000L
        val amount = p.amount.paise
        val credit = p.direction != Direction.DEBIT
        val accounts = db.accounts().all().associateBy { it.id }

        // The other side of a move saved earlier: attach to it.
        db.txns().withAmount(amount, atMillis - 3 * day, atMillis + 3 * day).firstOrNull { t ->
            t.type.isMove && db.sms().forTxn(t.id).none { (it.type == TxnType.EXPENSE) != credit } &&
                if (credit) t.toAccountId == accountId || (t.toAccountId == null && t.accountId != accountId && (p.cardPayment || p.ownTransfer))
                else t.accountId == accountId || (t.accountId == null && t.toAccountId != accountId && (p.cardBill || p.ownTransfer))
        }?.let { t ->
            val id = db.sms().insert(rec.copy(status = SmsStatus.PAIRED, txnId = t.id, linkType = t.type, linkSure = true))
            if (id > 0) db.txns().update(if (credit) t.copy(toAccountId = accountId, updatedAt = clock.nowMillis()) else t.copy(accountId = accountId, updatedAt = clock.nowMillis()))
            return LinkOutcome.Done(id.takeIf { it > 0 })
        }

        val asked = db.sms().pending().mapNotNull { if (it.linkType != null && !it.linkSure) it.pairSmsId else null }.toSet()
        val records = db.sms().pendingWithAmount(amount, rec.receivedAt - 3 * day, rec.receivedAt + 3 * day)
            .filter { it.type != null && it.linkType == null && it.id !in asked }
        val saved = db.txns().withAmount(amount, atMillis - 3 * day, atMillis + 3 * day)
            .filter { (it.type == TxnType.EXPENSE || it.type == TxnType.INCOME) && it.source != TxnSource.RECURRING }
        val me = LinkTxn(
            id = 0, credit = credit, amount = p.amount, atMillis = atMillis, account = accountId.toString(),
            accountIsCard = kind == AccountKind.CREDIT_CARD, accountLast4 = p.last4, payee = rec.payee,
            vpa = p.payee?.takeIf { '@' in it }, otherLast4 = p.otherLast4, flags = flagsOf(p),
        )
        val others = records.map { o ->
            val op = parse(o)
            LinkTxn(
                id = o.id, credit = o.type != TxnType.EXPENSE, amount = Money(amount), atMillis = atOf(o), account = accountOfRecord(o)?.toString(),
                accountIsCard = o.instrument == "CREDIT_CARD", accountLast4 = o.last4, payee = o.payee,
                vpa = op?.payee?.takeIf { '@' in it }, otherLast4 = op?.otherLast4, flags = flagsOf(op),
            )
        } + saved.map { t ->
            val a = t.accountId?.let { accounts[it] }
            LinkTxn(
                id = -t.id, credit = t.type == TxnType.INCOME, amount = Money(amount), atMillis = t.atMillis, account = t.accountId?.toString(),
                accountIsCard = a?.kind == AccountKind.CREDIT_CARD, accountLast4 = a?.last4, payee = t.payee, vpa = t.payee.takeIf { '@' in it },
            )
        }
        val link = Linker.link(listOf(me) + others, ownHandles(), memory).firstOrNull { it.debitId == 0L || it.creditId == 0L } ?: return LinkOutcome.None
        val linkType = if (link.kind == LinkKind.CARD_BILL) TxnType.CARD_PAYMENT else TxnType.TRANSFER
        val other = if (link.debitId == 0L) link.creditId else link.debitId
        val otherAccount = when {
            other == null -> null
            other > 0 -> records.firstOrNull { it.id == other }?.let(::accountOfRecord)
            else -> saved.firstOrNull { it.id == -other }?.accountId
        }
        val (from, to) = if (!credit) accountId to (otherAccount ?: link.toAccount?.toLongOrNull()) else otherAccount to accountId

        if (link.confidence == Confidence.ASK) {
            return LinkOutcome.Ask(rec.copy(
                linkType = linkType, linkSure = false,
                pairSmsId = other?.takeIf { it > 0 }, pairTxnId = other?.takeIf { it < 0 }?.let { -it },
                suggestedTransferAccountId = otherAccount,
            ))
        }
        val id = db.sms().insert(rec.copy(linkType = linkType, linkSure = true))
        if (id <= 0) return LinkOutcome.Done(null)
        join(rec.copy(id = id, linkType = linkType, linkSure = true), linkType, other, from, to, atMillis)
        return LinkOutcome.Done(id)
    }

    /** Saves a sure join: one transaction for both messages, or an earlier transaction turned into the move. */
    private fun join(r: SmsRecordEntity, linkType: TxnType, other: Long?, from: Long?, to: Long?, atMillis: Long): Long {
        val now = clock.nowMillis()
        if (other != null && other < 0) {
            val t = db.txns().get(-other)
            if (t != null) {
                val prev = "${t.type.name}|${t.categoryId ?: ""}|${t.accountId ?: ""}|${t.toAccountId ?: ""}"
                db.txns().update(t.copy(type = linkType, categoryId = null, countsInCap = false, accountId = from ?: t.accountId, toAccountId = to, smsId = t.smsId ?: r.id, updatedAt = now))
                db.sms().update(r.copy(status = SmsStatus.CONFIRMED, txnId = t.id, linkType = linkType, linkSure = true, pairTxnId = t.id, pairSmsId = null, pairPrev = prev))
                return t.id
            }
        }
        val pairSms = other?.takeIf { it > 0 }
        val tid = db.txns().insert(TxnEntity(
            type = linkType, amountPaise = r.amountPaise!!, atMillis = atMillis, payee = moveName(linkType), accountId = from, toAccountId = to,
            categoryId = null, countsInCap = false, source = TxnSource.SMS, smsId = r.id, createdAt = now, updatedAt = now,
        ))
        db.sms().update(r.copy(status = SmsStatus.CONFIRMED, txnId = tid, linkType = linkType, linkSure = true, pairSmsId = pairSms, pairTxnId = null))
        pairSms?.let { db.sms().get(it) }?.let { o -> db.sms().update(o.copy(status = SmsStatus.PAIRED, txnId = tid, linkType = linkType, linkSure = true, pairSmsId = r.id)) }
        return tid
    }

    /** "Is this a move between your accounts?" answered on the review screen (SM-12). The answer is remembered. */
    suspend fun answer(smsId: Long, yes: Boolean): Long? = tx {
        val r = db.sms().get(smsId) ?: return@tx null
        if (r.status != SmsStatus.PENDING || r.linkType == null || r.amountPaise == null) return@tx null
        val acc = accountOfRecord(r)
        val otherAcc = r.suggestedTransferAccountId
        val (from, to) = if (r.type == TxnType.EXPENSE) acc to otherAcc else otherAcc to acc
        db.links().put(LinkRuleEntity(LinkKind.TRANSFER.name, from?.toString() ?: "", to?.toString() ?: "", yes, clock.nowMillis()))
        if (!yes) {
            db.sms().update(r.copy(linkType = null, linkSure = false, pairSmsId = null, pairTxnId = null, suggestedTransferAccountId = null))
            return@tx null
        }
        val other = r.pairSmsId?.takeIf { db.sms().get(it)?.status == SmsStatus.PENDING } ?: r.pairTxnId?.takeIf { db.txns().get(it) != null }?.let { -it }
        join(r, r.linkType, other, from, to, atOf(r))
    }

    /**
     * The messages whose notification should show for [smsId]. A message that only completed a move shown earlier has
     * none of its own, so the earlier one is shown again with both sides filled in.
     */
    suspend fun toNotify(smsId: Long): List<Long> = io {
        val r = db.sms().get(smsId) ?: return@io emptyList()
        val tid = r.txnId
        if (r.status != SmsStatus.PAIRED || tid == null) return@io listOf(smsId)
        db.sms().forTxn(tid).filter { it.id != smsId && it.status == SmsStatus.CONFIRMED }.map { it.id }.ifEmpty { listOf(smsId) }
    }

    /** The messages joined with [smsId] in one move, itself included. */
    suspend fun joinedWith(smsId: Long): List<Long> = io {
        val tid = db.sms().get(smsId)?.txnId ?: return@io listOf(smsId)
        (db.sms().forTxn(tid).map { it.id } + smsId).distinct()
    }

    /** "Not a transfer" or "Not a card bill": splits the join back into what the messages said, and remembers it. */
    suspend fun unlink(smsId: Long): Boolean = tx {
        val r = db.sms().get(smsId) ?: return@tx false
        val tid = r.txnId ?: return@tx false
        val t = db.txns().get(tid) ?: return@tx false
        if (!t.type.isMove) return@tx false
        val recs = db.sms().forTxn(tid)
        val kind = if (t.type == TxnType.CARD_PAYMENT) LinkKind.CARD_BILL else LinkKind.TRANSFER
        val debitRec = recs.firstOrNull { it.type == TxnType.EXPENSE }
        val key = if (kind == LinkKind.CARD_BILL) payeeKey(debitRec?.payee ?: t.payee) else t.toAccountId?.toString() ?: ""
        db.links().put(LinkRuleEntity(kind.name, t.accountId?.toString() ?: "", key, false, clock.nowMillis()))
        val converted = recs.firstOrNull { it.pairTxnId == tid && it.pairPrev != null }
        if (converted != null) {
            val parts = converted.pairPrev!!.split('|')
            val type = TxnType.valueOf(parts[0])
            db.txns().update(t.copy(
                type = type, categoryId = parts.getOrNull(1)?.toLongOrNull(), accountId = parts.getOrNull(2)?.toLongOrNull(),
                toAccountId = parts.getOrNull(3)?.toLongOrNull(), countsInCap = type == TxnType.EXPENSE,
                smsId = if (t.smsId == converted.id) null else t.smsId, updatedAt = clock.nowMillis(),
            ))
        } else {
            db.txns().delete(tid)
        }
        for (x in recs) {
            if (converted != null && x.id != converted.id && x.status != SmsStatus.PAIRED) continue
            db.sms().update(x.copy(status = SmsStatus.PENDING, txnId = null, linkType = null, linkSure = false, pairSmsId = null, pairTxnId = null, pairPrev = null, suggestedTransferAccountId = null))
        }
        true
    }

    private fun accountName(a: AccountEntity): String =
        if (a.kind == AccountKind.CASH || a.last4 == null || a.name.contains(a.last4)) a.name else "${a.name} ·${a.last4}"

    /** What a notification shows for one message, or null when it needs none (the second side of a move already shown). */
    suspend fun describe(smsId: Long): TxnNote? = io {
        val r = db.sms().get(smsId) ?: return@io null
        if (r.amountPaise == null || r.status == SmsStatus.PAIRED || r.status == SmsStatus.IGNORED || r.status == SmsStatus.DISMISSED) return@io null
        val t = r.txnId?.let { db.txns().getWithTags(it) }
        val accts = db.accounts().all().associateBy { it.id }
        fun name(id: Long?) = id?.let { accts[it] }?.let(::accountName)
        val type = t?.txn?.type ?: r.type ?: return@io null
        val question = r.status == SmsStatus.PENDING && r.linkType != null && !r.linkSure
        val kind = when {
            question -> NoteKind.QUESTION
            type == TxnType.CARD_PAYMENT -> NoteKind.CARD_PAYMENT
            type == TxnType.TRANSFER -> NoteKind.TRANSFER
            type == TxnType.INCOME -> NoteKind.INCOME
            type == TxnType.REFUND -> NoteKind.REFUND
            else -> NoteKind.SPEND
        }
        val catId = if (type.isMove) null else t?.txn?.categoryId ?: r.suggestedCategoryId
        val tagIds = t?.tags?.map { it.id }?.toSet() ?: tagSet(r.suggestedTagIds)
        val tagNames = db.tags().all().filter { it.id in tagIds }.map { it.name }
        val from = t?.txn?.accountId ?: accountOfRecord(r)
        val to = t?.txn?.toAccountId ?: r.suggestedTransferAccountId.takeIf { question }
        val replaces = buildList {
            r.pairSmsId?.let(::add)
            r.pairTxnId?.let { tid -> db.sms().forTxn(tid).filter { it.id != r.id }.forEach { add(it.id) } }
        }
        TxnNote(
            smsId = r.id, txnId = t?.txn?.id, kind = kind, amount = Money(r.amountPaise),
            payee = t?.txn?.payee?.takeIf { !type.isMove } ?: r.payee ?: "",
            account = name(from), toAccount = name(to),
            category = catId?.let { db.categories().get(it)?.name }, tags = tagNames,
            confirmed = r.status == SmsStatus.CONFIRMED, replaces = replaces,
        )
    }

    /** "Looks right" on a notification: keeps what was suggested (SM-14). */
    suspend fun confirmSuggested(smsId: Long): Long? {
        val r = io { db.sms().get(smsId) } ?: return null
        if (r.status != SmsStatus.PENDING || r.type == null) return r.txnId
        if (r.linkType != null && !r.linkSure) return null
        return confirm(r.id, ReviewChoice(r.type, r.suggestedCategoryId, tagSet(r.suggestedTagIds), r.payee ?: ""))
    }

    private fun sameDirection(a: TxnType, b: TxnType): Boolean {
        val out = setOf(TxnType.EXPENSE)
        val inn = setOf(TxnType.INCOME, TxnType.REFUND)
        return (a in out && b in out) || (a in inn && b in inn) || (a.isMove && b.isMove)
    }

    /** The account an SMS record belongs to, from its bank and last four. */
    private fun accountOfRecord(r: SmsRecordEntity): Long? {
        val bank = r.bank ?: return null
        if (BankDirectory.all.none { it.short == bank }) return null
        val kind = when (r.instrument) { "CREDIT_CARD" -> AccountKind.CREDIT_CARD; "WALLET" -> AccountKind.WALLET; else -> AccountKind.BANK }
        return when (val m = app.trackit.core.accounts.AccountMatcher.match(app.trackit.core.accounts.AccountKey(bank, kind, r.last4), repo.knownAccounts())) {
            is app.trackit.core.accounts.AccountMatch.Exact -> m.id
            is app.trackit.core.accounts.AccountMatch.Fits -> m.id
            else -> null
        }
    }

    fun accountOf(r: SmsRecordEntity): Long? = accountOfRecord(r)

    private fun tagSet(csv: String): Set<Long> = csv.split(',').mapNotNull { it.trim().toLongOrNull() }.toSet()

    fun suggestedTags(r: SmsRecordEntity) = tagSet(r.suggestedTagIds)

    private fun insertTxn(r: SmsRecordEntity, accountId: Long?, c: ReviewChoice, atMillis: Long, auto: Boolean): Long {
        val now = clock.nowMillis()
        // For a transfer the SMS account is the side it came from: a debit leaves it, a credit arrives in it.
        val (from, to) = if (c.type.isMove) {
            if (r.type == TxnType.EXPENSE) accountId to c.toAccountId else c.toAccountId to accountId
        } else accountId to null
        val id = db.txns().insert(TxnEntity(
            type = c.type, amountPaise = r.amountPaise!!, atMillis = atMillis, payee = c.payee.trim(), accountId = from, toAccountId = to,
            categoryId = if (c.type.isMove) null else (c.categoryId ?: repo.miscId()), note = c.note,
            countsInCap = c.type == TxnType.EXPENSE, source = TxnSource.SMS, smsId = r.id, autoCategorised = auto,
            createdAt = now, updatedAt = now,
        ))
        db.txns().insertTags(c.tagIds.map { TxnTagEntity(id, it) })
        return id
    }

    private fun atOf(r: SmsRecordEntity): Long {
        val received = clock.dateTime(r.receivedAt)
        val d = SmsReader.date(r.body, received.toLocalDate())
        return clock.millis(if (d != null && d != received.toLocalDate()) d.atTime(received.toLocalTime()) else received)
    }

    /** Confirms one review item as a transaction, learning the category for next time (SM-6, AC-1). */
    suspend fun confirm(smsId: Long, c: ReviewChoice): Long? {
        val r = io { db.sms().get(smsId) } ?: return null
        if (r.status != SmsStatus.PENDING || r.amountPaise == null) return null
        // Learning goes through the normal save so the payee rule is written exactly as for manual entries.
        val accountId = io { accountOfRecord(r) }
        val at = repo.clock.dateTime(atOf(r))
        val (from, to) = if (c.type.isMove) {
            if (r.type == TxnType.EXPENSE) accountId to c.toAccountId else c.toAccountId to accountId
        } else accountId to null
        val tid = repo.saveTxn(TxnDraft(
            type = c.type, amount = Money(r.amountPaise), at = at, payee = c.payee, accountId = from, toAccountId = to,
            categoryId = c.categoryId, tagIds = c.tagIds, note = c.note, countsInCap = c.type == TxnType.EXPENSE,
            source = TxnSource.SMS, smsId = r.id, smsBody = r.body,
            recurringId = r.suggestedRecurringId,
            recurringDue = r.suggestedRecurringId?.let { rid -> dueFor(rid, r) },
        ))
        tx {
            db.sms().update(r.copy(status = SmsStatus.CONFIRMED, txnId = tid))
            // The other side of a transfer is the same money: close it too.
            if (c.type.isMove && r.suggestedTransferAccountId != null) {
                db.sms().pendingWithAmount(r.amountPaise, r.receivedAt - 86_400_000L, r.receivedAt + 86_400_000L)
                    .firstOrNull { it.id != r.id && accountOfRecord(it) == r.suggestedTransferAccountId }
                    ?.let { db.sms().update(it.copy(status = SmsStatus.CONFIRMED, txnId = tid)) }
            }
        }
        return tid
    }

    private suspend fun dueFor(rid: Long, r: SmsRecordEntity): String? = io {
        val rule = db.recurring().get(rid)?.rule ?: return@io null
        RecurringMatch.dueFor(Repo.scheduleOf(rule), Money(rule.amountPaise), Repo.riseOf(rule), Money(r.amountPaise!!), clock.dateTime(r.receivedAt).toLocalDate())
            ?.toString()?.takeIf { db.txns().forDue(rid, it) == null }
    }

    suspend fun dismiss(smsId: Long) = io {
        db.sms().get(smsId)?.let { if (it.status == SmsStatus.PENDING) db.sms().update(it.copy(status = SmsStatus.DISMISSED)) }
    }

    suspend fun restore(smsId: Long) = io {
        db.sms().get(smsId)?.let { if (it.status == SmsStatus.DISMISSED) db.sms().update(it.copy(status = SmsStatus.PENDING)) }
    }

    /** Confirms every remaining item with its suggestion (SM-6 "Confirm all"). */
    suspend fun confirmAll(): Int {
        var n = 0
        for (r in io { db.sms().pending() }) {
            // Questions about a move stay until the user answers them (SM-12).
            if (r.linkType != null && !r.linkSure) continue
            val type = when {
                r.suggestedTransferAccountId != null -> TxnType.TRANSFER
                else -> r.type ?: continue
            }
            confirm(r.id, ReviewChoice(type, r.suggestedCategoryId, tagSet(r.suggestedTagIds), r.payee ?: "", toAccountId = r.suggestedTransferAccountId)) ?: continue
            n++
        }
        return n
    }

    /** Banks seen in a list of (sender, body) pairs, with how many transaction messages each sent (setup, ON-2). */
    /** Senders that are not in the bank list but send money messages (R2-1): shown apart, off by default. */
    fun othersIn(messages: List<Pair<String, String>>): List<Pair<String, Int>> =
        messages.mapNotNull { (s, b) -> if (BankDirectory.bankFor(s) == null && SmsReader.read(s, b) is SmsResult.Parsed) senderKey(s) else null }.groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.map { it.key to it.value }

    fun banksIn(messages: List<Pair<String, String>>): List<Pair<String, Int>> =
        messages.mapNotNull { (s, b) -> if (BankDirectory.bankFor(s) != null && SmsReader.read(s, b) is SmsResult.Parsed) senderKey(s) else null }.groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.map { it.key to it.value }
}
