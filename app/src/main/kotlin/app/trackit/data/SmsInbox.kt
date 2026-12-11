package app.trackit.data

import androidx.room.withTransaction
import app.trackit.core.categorise.Categoriser
import app.trackit.core.categorise.PayeeKeys
import app.trackit.core.model.AccountKind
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
import app.trackit.core.sms.TransferPairing
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext

/** What the user decided for one SMS on the review screen (SM-6). */
data class ReviewChoice(
    val type: TxnType,
    val categoryId: Long?,
    val tagIds: Set<Long>,
    val payee: String,
    val toAccountId: Long? = null,
    val note: String = "",
)

/** The SMS pipeline on the phone (SM-1 … SM-10, RC-3). Nothing here leaves the device. */
class SmsInbox(private val db: TrackitDb, private val repo: Repo) {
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

    /** Which sender the user would have to enable for this SMS: a bank's short name, or the header for unknown senders. */
    fun senderKey(sender: String): String = BankDirectory.bankFor(sender)?.short ?: BankDirectory.header(sender)

    /** Feeds one message through the pipeline. Returns the record id if it became a transaction or a review item. */
    suspend fun ingest(sender: String, body: String, receivedMillis: Long, enabled: Set<String>? = null): Long? {
        val on = enabled ?: enabledBanks() ?: return null
        if (senderKey(sender) !in on) return null
        val hash = SmsReader.hash(sender, body, receivedMillis)
        val received = clock.dateTime(receivedMillis)
        val parsed = when (val r = SmsReader.read(sender, body, received.toLocalDate())) {
            is SmsResult.Ignored -> {
                // Remember only that it was seen, not what it said.
                io { db.sms().insert(SmsRecordEntity(sender = BankDirectory.header(sender), body = "", bodyHash = hash, receivedAt = receivedMillis, status = SmsStatus.IGNORED, bank = null, type = null, amountPaise = null, last4 = null, instrument = null, payee = null, ref = null, balancePaise = null)) }
                return null
            }
            is SmsResult.Parsed -> r.sms
        }
        return tx { place(sender, body, hash, receivedMillis, parsed) }
    }

    private fun kindOf(p: ParsedSms): AccountKind = when (p.instrument) {
        Instrument.CREDIT_CARD -> AccountKind.CREDIT_CARD
        Instrument.DEBIT_CARD -> AccountKind.DEBIT_CARD
        Instrument.WALLET -> AccountKind.WALLET
        else -> AccountKind.BANK
    }

    private fun accountFor(bank: String, kind: AccountKind, last4: String?): Long {
        val all = db.accounts().all()
        val found = all.firstOrNull { last4 != null && it.last4 == last4 && it.bank.equals(bank, true) && it.kind == kind }
            ?: all.firstOrNull { last4 != null && it.last4 == last4 && it.bank.equals(bank, true) }
            ?: all.firstOrNull { last4 == null && it.bank.equals(bank, true) && it.kind == kind }
        if (found != null) return found.id
        val label = when (kind) { AccountKind.CREDIT_CARD -> "Card"; AccountKind.DEBIT_CARD -> "Debit card"; AccountKind.WALLET -> "Wallet"; else -> "Bank" }
        return db.accounts().insert(AccountEntity(name = if (kind == AccountKind.WALLET) bank else "$bank $label", bank = bank, kind = kind, last4 = last4))
    }

    /** Payee as shown: all-caps names become Title Case; UPI IDs stay as they are. */
    fun pretty(p: String?): String? {
        if (p == null) return null
        if ('@' in p) return p
        if (p.any { it.isLowerCase() }) return p
        return p.lowercase().split(' ').joinToString(" ") { w -> w.replaceFirstChar { it.uppercase() } }
    }

    private suspend fun place(sender: String, body: String, hash: String, receivedMillis: Long, p: ParsedSms): Long? {
        if (db.sms().exists(hash) > 0) return null
        val bank = p.bank?.short ?: BankDirectory.header(sender)
        val kind = kindOf(p)
        val accountId = accountFor(bank, kind, p.last4)
        // Keep the last balance seen (SM-9). Card messages give a limit, not a balance.
        if (p.balance != null && kind != AccountKind.CREDIT_CARD) {
            db.accounts().get(accountId)?.let { if ((it.balanceAt ?: 0) <= receivedMillis) db.accounts().update(it.copy(balancePaise = p.balance!!.paise, balanceAt = receivedMillis)) }
        }
        val receivedAt = clock.dateTime(receivedMillis)
        val at = if (p.date != null && p.date != receivedAt.toLocalDate()) p.date!!.atTime(receivedAt.toLocalTime()) else receivedAt
        val atMillis = clock.millis(at)
        val type = when {
            p.cardPayment -> TxnType.TRANSFER
            p.direction == Direction.DEBIT -> TxnType.EXPENSE
            p.refund -> TxnType.REFUND
            else -> TxnType.INCOME
        }
        val payee = pretty(p.payee) ?: when (type) { TxnType.INCOME -> "$bank credit"; else -> bank }

        var rec = SmsRecordEntity(
            sender = BankDirectory.header(sender), body = body, bodyHash = hash, receivedAt = receivedMillis, status = SmsStatus.PENDING,
            bank = bank, type = type, amountPaise = p.amount.paise, last4 = p.last4, instrument = p.instrument.name, payee = payee,
            ref = p.ref, balancePaise = p.balance?.paise,
        )
        val hour = 60 * 60 * 1000L

        // 1. Already recorded by hand or by import (same amount within 3 hours): link, don't ask again.
        db.txns().withAmount(p.amount.paise, atMillis - 3 * hour, atMillis + 3 * hour)
            .firstOrNull { it.smsId == null && it.source != TxnSource.RECURRING && sameDirection(it.type, type) }
            ?.let { t ->
                val id = db.sms().insert(rec.copy(status = SmsStatus.CONFIRMED, txnId = t.id))
                if (id > 0) db.txns().update(t.copy(smsId = id, accountId = t.accountId ?: accountId))
                return id
            }

        // 2. A repeating item (RC-3).
        for (rw in db.recurring().all()) {
            val r = rw.rule
            if (r.paused) continue
            val wantsDebit = r.kind != RecurringKind.INCOME
            if (wantsDebit != (p.direction == Direction.DEBIT)) continue
            if (r.accountId != null && r.accountId != accountId) continue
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
                return id
            }
            rec = rec.copy(suggestedRecurringId = r.id, suggestedCategoryId = r.categoryId, suggestedTagIds = rw.tags.joinToString(",") { it.id.toString() })
            break
        }

        // 3. Money moved between own accounts (SM-8).
        if (rec.suggestedRecurringId == null && type != TxnType.REFUND) {
            val day = 24 * hour
            val other = db.sms().pendingWithAmount(p.amount.paise, receivedMillis - day, receivedMillis + day)
                .firstOrNull { o -> o.type != null && sameDirection(o.type, type).not() && accountOfRecord(o) != accountId }
            if (other != null && TransferPairing.isPair(p.amount, receivedMillis, Money(other.amountPaise!!), other.receivedAt, true)) {
                val otherAcc = accountOfRecord(other)
                rec = rec.copy(suggestedTransferAccountId = otherAcc)
                db.sms().update(other.copy(suggestedTransferAccountId = accountId))
            }
        }

        // 4. Smart category (SM-7, AC-*).
        if (rec.suggestedCategoryId == null && type != TxnType.TRANSFER) {
            Categoriser.suggest(PayeeKeys.keysFor(p.payee, null, body)) { repo.lookup(it) }?.let { s ->
                if (db.categories().get(s.categoryId) != null) {
                    val tags = db.tags().all().map { it.id }.toSet()
                    rec = rec.copy(suggestedCategoryId = s.categoryId, suggestedTagIds = s.tagIds.filter { it in tags }.joinToString(","))
                }
            }
        }

        val id = db.sms().insert(rec)
        if (id <= 0) return null

        // 5. Optional: confirm straight away when the payee is already known (SM-10).
        if (db.settings().get(Settings.SMS_AUTO_CONFIRM) == "1" && rec.suggestedCategoryId != null && rec.suggestedTransferAccountId == null && rec.suggestedRecurringId == null) {
            val tid = insertTxn(rec.copy(id = id), accountId, ReviewChoice(type, rec.suggestedCategoryId, tagSet(rec.suggestedTagIds), payee), atMillis, auto = true)
            db.sms().update(rec.copy(id = id, status = SmsStatus.CONFIRMED, txnId = tid))
        }
        return id
    }

    private fun sameDirection(a: TxnType, b: TxnType): Boolean {
        val out = setOf(TxnType.EXPENSE)
        val inn = setOf(TxnType.INCOME, TxnType.REFUND)
        return (a in out && b in out) || (a in inn && b in inn) || (a == TxnType.TRANSFER && b == TxnType.TRANSFER)
    }

    /** The account an SMS record belongs to, from its bank and last four. */
    private fun accountOfRecord(r: SmsRecordEntity): Long? {
        val all = db.accounts().all()
        return all.firstOrNull { r.last4 != null && it.last4 == r.last4 && it.bank.equals(r.bank, true) }?.id
            ?: all.firstOrNull { r.last4 == null && it.bank.equals(r.bank, true) }?.id
    }

    fun accountOf(r: SmsRecordEntity): Long? = accountOfRecord(r)

    private fun tagSet(csv: String): Set<Long> = csv.split(',').mapNotNull { it.trim().toLongOrNull() }.toSet()

    fun suggestedTags(r: SmsRecordEntity) = tagSet(r.suggestedTagIds)

    private fun insertTxn(r: SmsRecordEntity, accountId: Long?, c: ReviewChoice, atMillis: Long, auto: Boolean): Long {
        val now = clock.nowMillis()
        // For a transfer the SMS account is the side it came from: a debit leaves it, a credit arrives in it.
        val (from, to) = if (c.type == TxnType.TRANSFER) {
            if (r.type == TxnType.EXPENSE) accountId to c.toAccountId else c.toAccountId to accountId
        } else accountId to null
        val id = db.txns().insert(TxnEntity(
            type = c.type, amountPaise = r.amountPaise!!, atMillis = atMillis, payee = c.payee.trim(), accountId = from, toAccountId = to,
            categoryId = if (c.type == TxnType.TRANSFER) null else c.categoryId, note = c.note,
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
        val (from, to) = if (c.type == TxnType.TRANSFER) {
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
            if (c.type == TxnType.TRANSFER && r.suggestedTransferAccountId != null) {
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
    fun banksIn(messages: List<Pair<String, String>>): List<Pair<String, Int>> =
        messages.mapNotNull { (s, b) -> if (SmsReader.read(s, b) is SmsResult.Parsed) senderKey(s) else null }.groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.map { it.key to it.value }
}
