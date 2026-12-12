package app.trackit.core.accounts

import app.trackit.core.model.AccountKind
import app.trackit.core.sms.BankDirectory

/**
 * What identifies one of the user's accounts (R2-2): the bank's short name, the kind and the last 4 digits.
 * [last4] may hold fewer than 4 digits when a message masks more of the number, or be null when it gives none.
 */
data class AccountKey(val bank: String, val kind: AccountKind, val last4: String?) {
    /** Bank accounts, debit cards and UPI all spend from the same bank account; a credit card is its own thing. */
    val side: String get() = when (kind) {
        AccountKind.CREDIT_CARD -> "card"
        AccountKind.CASH -> "cash"
        AccountKind.WALLET -> "wallet"
        else -> "bank"
    }
}

object AccountNames {
    const val CASH = "Cash"
    private val tail = Regex("""(\d{3,4})\s*$""")

    /**
     * Normalises an account as an export or a message writes it (R2-2): "HDFC credit 1234", "HDFC Bank  1234",
     * "AU Bank Credit Card 5562", "CASH Spends". Returns null when the text names no known bank and is not cash,
     * so a shop or app name never becomes an account (R2-4).
     */
    fun parse(text: String): AccountKey? {
        val t = text.trim().replace(Regex("""\s+"""), " ")
        if (t.isEmpty()) return null
        val lower = t.lowercase()
        if (Regex("""\bcash\b""").containsMatchIn(lower)) return AccountKey(CASH, AccountKind.CASH, null)
        val bank = BankDirectory.bankNamed(t) ?: return null
        val digits = tail.find(t)?.groupValues?.get(1)
        val kind = when {
            bank.wallet -> AccountKind.WALLET
            bank.cardOnly || "credit" in lower || Regex("""\bcc\b""").containsMatchIn(lower) -> AccountKind.CREDIT_CARD
            "debit" in lower -> AccountKind.DEBIT_CARD
            else -> AccountKind.BANK
        }
        return AccountKey(bank.short, kind, digits)
    }

    /** "HDFC Card 4417", "SBI 6630", "Cash". */
    fun label(k: AccountKey): String {
        val kindWord = when (k.kind) {
            AccountKind.CREDIT_CARD -> " Card"
            AccountKind.DEBIT_CARD -> " Debit"
            AccountKind.CASH -> return CASH
            else -> ""
        }
        return (k.bank + kindWord + (k.last4?.let { " $it" } ?: "")).trim()
    }
}

/** An account the user already has, as the matcher sees it. */
data class KnownAccount(val id: Long, val key: AccountKey)

sealed interface AccountMatch {
    /** Same bank, side and digits. */
    data class Exact(val id: Long) : AccountMatch

    /** Only one account fits: masked digits that end the same, or no digits and one account of that bank and side. */
    data class Fits(val id: Long) : AccountMatch

    /** More than one account fits; the user is asked which (R2-2). */
    data class Ask(val ids: List<Long>) : AccountMatch

    /** Nothing fits; a new account may be made. */
    data object New : AccountMatch
}

object AccountMatcher {
    fun match(key: AccountKey, known: List<KnownAccount>): AccountMatch {
        if (key.kind == AccountKind.CASH) {
            return known.firstOrNull { it.key.kind == AccountKind.CASH }?.let { AccountMatch.Exact(it.id) } ?: AccountMatch.New
        }
        val same = known.filter { it.key.bank.equals(key.bank, true) && it.key.side == key.side }
        val d = key.last4
        if (d != null && d.length == 4) {
            same.firstOrNull { it.key.last4 == d }?.let { return AccountMatch.Exact(it.id) }
        }
        val fits = when {
            d == null -> same
            else -> same.filter { k -> k.key.last4 == null || k.key.last4.endsWith(d) || d.endsWith(k.key.last4) }
        }
        // An account with no digits yet fits anything from its bank, but a digit match is better.
        val withDigits = if (d != null) fits.filter { it.key.last4 != null } else emptyList()
        val pool = withDigits.ifEmpty { fits }
        return when (pool.size) {
            0 -> AccountMatch.New
            1 -> AccountMatch.Fits(pool[0].id)
            else -> AccountMatch.Ask(pool.map { it.id })
        }
    }
}
