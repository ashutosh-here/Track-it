package app.trackit.data

import app.trackit.core.balance.BalanceCheck
import app.trackit.core.balance.BalanceChecks
import app.trackit.core.balance.BalanceReply
import app.trackit.core.model.AccountKind
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/*
 * Round 6 (R6-4): ask the bank for a savings account's balance. The app fills in the bank's number and text and the
 * person taps Send or Call; the bank's reply SMS then updates that account's balance.
 */

internal const val BALANCE_CHECK_PREFIX = "balance_check_"
internal const val BALANCE_ASK = "balance_ask"

/** How long after tapping Refresh a reply with no account digits is taken as the answer for that account. */
internal const val BALANCE_ASK_WINDOW_MS = 60 * 60 * 1000L

/** The person's own number and text for this account, else the bank's own (from its website), else null. */
suspend fun Repo.balanceCheckFor(accountId: Long): Pair<BalanceCheck?, Boolean> = withContext(Dispatchers.IO) {
    val own = BalanceCheck.decode(db.settings().get(BALANCE_CHECK_PREFIX + accountId))
    if (own != null) return@withContext own to true
    val a = db.accounts().get(accountId) ?: return@withContext null to false
    BalanceChecks.forBank(a.bank) to false
}

/** Saves the person's own number and text for this account; null goes back to the bank's own. */
suspend fun Repo.setBalanceCheck(accountId: Long, check: BalanceCheck?) = putSetting(BALANCE_CHECK_PREFIX + accountId, check?.encode())

/** Notes that the person just asked for this account's balance, so a reply without digits can find it. */
suspend fun Repo.markBalanceAsk(accountId: Long) = putSetting(BALANCE_ASK, "$accountId|${clock.nowMillis()}")

/**
 * The account a balance reply is for: the bank's account with those last digits; else the account just asked about
 * (within the hour, same bank); else the bank's only savings account. Cards and wallets never.
 */
/** A reply's time comes from the SMS, which can be a little behind this phone's clock. */
private const val BALANCE_ASK_SKEW_MS = 2 * 60_000L

internal fun Repo.accountForBalanceReply(r: BalanceReply, receivedMillis: Long): Long? {
    val bank = r.bank ?: return null
    val mine = db.accounts().all().filter {
        !it.archived && it.bank.equals(bank, true) && it.kind != AccountKind.CREDIT_CARD && it.kind != AccountKind.WALLET && it.kind != AccountKind.CASH
    }
    r.last4?.let { d -> mine.firstOrNull { it.last4 == d || it.aliasKeys.split(';').any { k -> k.endsWith("|$d") } }?.let { return it.id } }
    db.settings().get(BALANCE_ASK)?.split('|')?.let { p ->
        val id = p.getOrNull(0)?.toLongOrNull(); val at = p.getOrNull(1)?.toLongOrNull()
        if (id != null && at != null && receivedMillis - at in -BALANCE_ASK_SKEW_MS..BALANCE_ASK_WINDOW_MS && mine.any { it.id == id }) return id
    }
    return if (r.last4 == null && mine.size == 1) mine[0].id else null
}
