package app.trackit.core.link

import app.trackit.core.model.Money
import kotlin.math.abs

/** What a message says about itself that helps joining (SM-8, SM-11). */
enum class LinkFlag {
    /** A bank debit towards a credit card bill. */
    CARD_BILL_DEBIT,
    /** A card's "payment received" credit. */
    PAYMENT_RECEIVED,
    /** The message itself says it is the user's own account ("own a/c", "self transfer"). */
    OWN_TRANSFER,
    REFUND,
}

/** One side of a possible join: a debit or a credit on one of the user's accounts. */
data class LinkTxn(
    val id: Long,
    val credit: Boolean,
    val amount: Money,
    val atMillis: Long,
    /** The account this happened on, as "bank|last4" or any stable key; null when unknown. */
    val account: String?,
    val accountIsCard: Boolean = false,
    val accountLast4: String? = null,
    val payee: String? = null,
    val vpa: String? = null,
    /** A last four of the *other* account named in the message ("towards card XX7788"). */
    val otherLast4: String? = null,
    val flags: Set<LinkFlag> = emptySet(),
)

enum class LinkKind { TRANSFER, CARD_BILL }
enum class Confidence { SURE, ASK }

/**
 * A join. For a card bill or transfer with both sides, [debitId] and [creditId] are set.
 * A one-sided card payment or transfer has only one of them.
 */
data class Link(
    val kind: LinkKind,
    val debitId: Long?,
    val creditId: Long?,
    val confidence: Confidence,
    /** The account the money went to, when known. */
    val toAccount: String? = null,
)

/** The user's own accounts and handles, so a payment to them is a transfer. */
data class OwnHandles(
    val vpas: Set<String> = emptySet(),
    /** Last fours of the user's accounts, by account key. */
    val last4ByAccount: Map<String, String> = emptyMap(),
    /** Last fours of the user's credit cards, by account key. */
    val cards: Map<String, String> = emptyMap(),
) {
    fun accountForLast4(l4: String?): String? = l4?.let { x -> last4ByAccount.entries.firstOrNull { it.value == x }?.key }
    fun cardForLast4(l4: String?): String? = l4?.let { x -> cards.entries.firstOrNull { it.value == x }?.key }
}

/** Remembered answers: true = yes, join; false = no, keep apart; null = never asked. */
fun interface LinkMemory {
    fun answer(kind: LinkKind, fromAccount: String, toAccount: String, payee: String?): Boolean?
}

/**
 * Joins card bill payments and transfers between the user's own accounts (SM-8, SM-11, SM-12).
 * Pure and deterministic: the same input gives the same joins.
 */
object Linker {
    const val TRANSFER_WINDOW_MS = 30 * 60 * 1000L
    const val CARD_BILL_WINDOW_MS = 3 * 24 * 60 * 60 * 1000L
    const val LATE_TRANSFER_WINDOW_MS = 3 * 24 * 60 * 60 * 1000L
    private val cardWords = Regex("""(?i)\b(credit ?card|cc ?(bill|payment|pay)?|card ?(bill|payment)|towards (your )?card|bill ?desk.*card|cred\b|cheq\b)""")

    fun looksLikeCardBill(text: String?): Boolean = text != null && cardWords.containsMatchIn(text)

    fun link(txns: List<LinkTxn>, own: OwnHandles = OwnHandles(), memory: LinkMemory = LinkMemory { _, _, _, _ -> null }): List<Link> {
        val used = HashSet<Long>()
        val out = ArrayList<Link>()
        val debits = txns.filter { !it.credit && LinkFlag.REFUND !in it.flags }
        val credits = txns.filter { it.credit && LinkFlag.REFUND !in it.flags }

        // 1. Card bills: the card's "payment received" credit and a bank debit for the same amount.
        val cardCredits = credits.filter { LinkFlag.PAYMENT_RECEIVED in it.flags || (it.accountIsCard && cardWords.containsMatchIn(it.payee ?: "")) }
        for (c in cardCredits.sortedBy { it.atMillis }) {
            val cands = debits.filter { d ->
                d.id !in used && !d.accountIsCard && d.amount == c.amount && abs(d.atMillis - c.atMillis) <= CARD_BILL_WINDOW_MS &&
                    (LinkFlag.CARD_BILL_DEBIT in d.flags || (d.otherLast4 != null && d.otherLast4 == c.accountLast4) ||
                        (looksLikeCardBill(d.payee) && memory.answer(LinkKind.CARD_BILL, d.account ?: "", "", d.payee) != false))
            }.sortedBy { abs(it.atMillis - c.atMillis) }
            val d = cands.firstOrNull()
            used += c.id
            if (d == null) {
                out += Link(LinkKind.CARD_BILL, null, c.id, Confidence.SURE, toAccount = c.account)
            } else {
                used += d.id
                out += Link(LinkKind.CARD_BILL, d.id, c.id, Confidence.SURE, toAccount = c.account)
            }
        }
        // A card-bill debit whose card SMS never came is still a card payment.
        for (d in debits) {
            if (d.id in used) continue
            // A payee that only looks like a card bill ("CRED" also takes rent) is skipped once the user said no.
            if (LinkFlag.CARD_BILL_DEBIT !in d.flags && memory.answer(LinkKind.CARD_BILL, d.account ?: "", "", d.payee) == false) continue
            if (LinkFlag.CARD_BILL_DEBIT in d.flags || (!d.accountIsCard && looksLikeCardBill(d.payee))) {
                used += d.id
                out += Link(LinkKind.CARD_BILL, d.id, null, Confidence.SURE, toAccount = own.cardForLast4(d.otherLast4))
            }
        }

        // 2. Transfers: a debit from A and a credit into B within 30 minutes, closest pairs first.
        data class Cand(val d: LinkTxn, val c: LinkTxn, val gap: Long)
        val cands = ArrayList<Cand>()
        for (d in debits) for (c in credits) {
            if (d.id in used || c.id in used) continue
            if (d.amount != c.amount) continue
            if (d.account != null && d.account == c.account) continue
            val gap = abs(d.atMillis - c.atMillis)
            // R10-17: a NEFT credit can come hours or a day after the debit. When the two messages name each other's
            // account endings, the pair is still joined up to [LATE_TRANSFER_WINDOW_MS] apart. An "own account" word
            // alone is not enough that late, because it doesn't say which account.
            if (gap > TRANSFER_WINDOW_MS && !(gap <= LATE_TRANSFER_WINDOW_MS && namesEachOther(d, c))) continue
            cands += Cand(d, c, gap)
        }
        for (k in cands.sortedWith(compareBy({ it.gap }, { it.d.id }, { it.c.id }))) {
            if (k.d.id in used || k.c.id in used) continue
            val from = k.d.account ?: ""
            val to = k.c.account ?: ""
            val remembered = memory.answer(LinkKind.TRANSFER, from, to, k.d.payee)
            if (remembered == false) continue
            val sure = remembered == true || sureTransfer(k.d, k.c, own)
            used += k.d.id; used += k.c.id
            out += Link(LinkKind.TRANSFER, k.d.id, k.c.id, if (sure) Confidence.SURE else Confidence.ASK, toAccount = k.c.account)
        }

        // 3. One-sided: a payment to one of the user's own VPAs or account numbers.
        for (d in debits) {
            if (d.id in used) continue
            val vpaOwn = d.vpa != null && d.vpa.lowercase() in own.vpas
            // R10-17c: the debit names one of the owner's own account endings as where the money went, so it is a
            // transfer even when that bank's message never comes.
            val acct = own.accountForLast4(d.otherLast4)?.takeIf { it != d.account }
            if (vpaOwn || acct != null) {
                used += d.id
                out += Link(LinkKind.TRANSFER, d.id, null, Confidence.SURE, toAccount = acct)
            }
        }
        return out
    }

    private fun namesEachOther(d: LinkTxn, c: LinkTxn): Boolean =
        (d.otherLast4 != null && d.otherLast4 == c.accountLast4) || (c.otherLast4 != null && c.otherLast4 == d.accountLast4)

    private fun sureTransfer(d: LinkTxn, c: LinkTxn, own: OwnHandles): Boolean =
        LinkFlag.OWN_TRANSFER in d.flags || LinkFlag.OWN_TRANSFER in c.flags ||
            (d.vpa != null && d.vpa.lowercase() in own.vpas) ||
            (d.otherLast4 != null && d.otherLast4 == c.accountLast4) ||
            (c.otherLast4 != null && c.otherLast4 == d.accountLast4)
}
