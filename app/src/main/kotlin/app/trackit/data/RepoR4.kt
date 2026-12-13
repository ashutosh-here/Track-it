package app.trackit.data

import androidx.room.withTransaction
import app.trackit.core.categorise.OwnMoney
import app.trackit.core.model.AccountKind
import app.trackit.core.model.TxnSource
import app.trackit.core.model.TxnType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.abs

/*
 * Round 4 (R4-1, R4-2): "Came in" counted the owner's own money and counted some credits twice.
 *  - A deposit paying out, or money sent from the owner's own account, is a transfer in, not income.
 *  - An SMS saved before the Axio import, on an account the import named differently, was a second copy.
 */

/** The owner's name as banks show it and their own UPI IDs, used to tell their own money from income. */
internal fun Repo.ownMoneyRulesNow(): Pair<String?, Set<String>> {
    val owner = db.settings().get(Settings.OWNER_NAME)?.trim()?.ifBlank { null }
    val vpas = db.accounts().all().mapNotNull { it.vpa?.trim()?.lowercase()?.ifBlank { null } } +
        (db.settings().get(Settings.OWN_VPAS) ?: "").split(',').map { it.trim().lowercase() }.filter { it.isNotEmpty() }
    return owner to vpas.toSet()
}

suspend fun Repo.ownMoneyRules(): Pair<String?, Set<String>> = withContext(Dispatchers.IO) { ownMoneyRulesNow() }

/**
 * Turns income that is really the owner's own money into a transfer in (R4-1). Only rows the owner has not edited
 * are changed, so a choice they made by hand stays.
 */
internal fun Repo.repairOwnMoneyNow(): Int {
    val (owner, vpas) = ownMoneyRulesNow()
    val accounts = db.accounts().all().associateBy { it.id }
    var n = 0
    for (t in db.txns().all()) {
        if (t.type != TxnType.INCOME || t.updatedAt != t.createdAt || t.recurringId != null) continue
        val acc = t.accountId?.let { accounts[it] }
        if (acc?.kind == AccountKind.CREDIT_CARD) continue
        val body = t.smsId?.let { db.sms().get(it)?.body }.orEmpty()
        if (!OwnMoney.isOwnMoney("${t.payee} ${t.note} $body", owner, vpas)) continue
        db.txns().update(t.copy(type = TxnType.TRANSFER, accountId = null, toAccountId = t.accountId, categoryId = null, countsInCap = false))
        n++
    }
    return n
}

/**
 * Joins a transaction saved from an SMS with the same one from the Axio import (R4-2): same amount, same side, within
 * two days, at the same bank and on the same kind of account (card or not). The import's row is kept, with the SMS
 * attached to it, the SMS row's tags added, and the owner's edits on the SMS row carried over.
 */
internal fun Repo.mergeSmsCopiesNow(): Int {
    val all = db.txns().all()
    val accounts = db.accounts().all().associateBy { it.id }
    val imports = all.filter { it.source == TxnSource.IMPORT && it.smsId == null && !it.type.isMove }.toMutableList()
    if (imports.isEmpty()) return 0
    val day = 86_400_000L
    val taken = HashSet<Long>()
    var n = 0
    for (s in all.filter { it.source == TxnSource.SMS && !it.type.isMove && it.smsId != null }.sortedBy { it.atMillis }) {
        val sa = s.accountId?.let { accounts[it] }
        val twin = imports.asSequence()
            .filter { it.id !in taken && it.amountPaise == s.amountPaise && sameSide(it.type, s.type) && abs(it.atMillis - s.atMillis) <= 2 * day }
            .filter { i ->
                val ia = i.accountId?.let { accounts[it] }
                ia == null || sa == null || ia.id == sa.id ||
                    (ia.bank.equals(sa.bank, true) && ia.kind.isCard() == sa.kind.isCard())
            }
            .minByOrNull { abs(it.atMillis - s.atMillis) } ?: continue
        taken += twin.id
        val edited = s.updatedAt != s.createdAt
        val tags = db.txns().allTxnTags()
        val union = (tags.filter { it.txnId == twin.id } + tags.filter { it.txnId == s.id }).map { it.tagId }.toSet()
        val records = db.sms().forTxn(s.id)
        // The SMS copy goes first: its SMS link and repeating date are unique, so the import can take them only after.
        db.txns().clearTags(s.id)
        db.txns().delete(s.id)
        db.txns().update(twin.copy(
            smsId = s.smsId,
            accountId = twin.accountId ?: s.accountId,
            categoryId = if (edited && s.categoryId != null) s.categoryId else twin.categoryId,
            note = twin.note.ifBlank { s.note },
            recurringId = twin.recurringId ?: s.recurringId,
            recurringDue = twin.recurringDue ?: s.recurringDue,
        ))
        db.txns().setTags(twin.id, union)
        for (r in records) db.sms().update(r.copy(txnId = twin.id))
        n++
    }
    return n
}

private fun sameSide(a: TxnType, b: TxnType): Boolean =
    (a == TxnType.EXPENSE) == (b == TxnType.EXPENSE)

/** Once per install, on the first start of round 4: joins SMS copies with the import and moves own money out of income. */
fun Repo.ensureRound4() {
    if (db.settings().get(Settings.R4_FIX) == "1") return
    mergeSmsCopiesNow()
    repairOwnMoneyNow()
    db.settings().put(SettingEntity(Settings.R4_FIX, "1"))
}

/** Saves the owner's name as banks show it, then moves their own money out of income again (R4-1). */
suspend fun Repo.saveOwnerName(name: String?) = withContext(Dispatchers.IO) {
    db.withTransaction {
        val v = name?.trim()?.ifBlank { null }
        if (v == null) db.settings().remove(Settings.OWNER_NAME) else db.settings().put(SettingEntity(Settings.OWNER_NAME, v))
        repairOwnMoneyNow()
    }
}

/** Joins SMS copies with the import, then moves own money out of income; returns how many of each (R4-1, R4-2). */
suspend fun Repo.cleanUpIncome(): Pair<Int, Int> = withContext(Dispatchers.IO) {
    db.withTransaction { mergeSmsCopiesNow() to repairOwnMoneyNow() }
}
