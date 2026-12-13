package app.trackit.core.moves

import app.trackit.core.model.Money
import app.trackit.core.model.TxnType
import java.time.LocalDate
import kotlin.math.abs

/** One transfer or card bill row as stored: [from] is the account money left, [to] the account it reached. */
data class MoveItem(
    val id: Long,
    val date: LocalDate,
    val type: TxnType,
    val amount: Money,
    val from: Long?,
    val to: Long?,
    /** True for a credit into an own account whose source is not another account, such as a deposit paying out. */
    val fromOutside: Boolean = false,
)

/** What the moves in a period add up to once each one is counted a single time (R5-3). */
data class MoveSummary(
    /** Each move counted once. */
    val total: Money,
    val cardBills: Money,
    val betweenBanks: Money,
    /** Money arriving in an own account from a deposit, investment or other own source with no matching leg. */
    val intoAccounts: Money,
    /** How many rows were the second half of a move already counted. */
    val pairedLegs: Int,
)

/**
 * A move between two of the user's own accounts often arrives as two rows: the debit SMS or import line from the
 * account it left, and the credit line in the account it reached. Adding every row counts that money twice, which
 * is how a ₹45,000 transfer used to read as ₹90,000. Here a debit-only row and a credit-only row of the same
 * amount, between different accounts, within [windowDays] days, count once.
 */
object Moves {
    fun summarise(items: List<MoveItem>, windowDays: Long = 3): MoveSummary {
        val moves = items.filter { it.type.isMove }
        val debits = moves.filter { it.from != null && it.to == null }.sortedBy { it.date }
        val credits = moves.filter { it.from == null && it.to != null }.sortedBy { it.date }.toMutableList()
        val pairedCredit = HashSet<Long>()
        for (d in debits) {
            val match = credits.firstOrNull { c ->
                c.id !in pairedCredit && c.amount == d.amount && c.to != d.from &&
                    abs(java.time.temporal.ChronoUnit.DAYS.between(d.date, c.date)) <= windowDays
            } ?: continue
            pairedCredit += match.id
        }
        var card = 0L; var banks = 0L; var into = 0L
        for (m in moves) {
            if (m.id in pairedCredit) continue
            val p = m.amount.paise
            when {
                m.type == TxnType.CARD_PAYMENT -> card += p
                m.from == null && m.to != null -> into += p
                else -> banks += p
            }
        }
        return MoveSummary(Money(card + banks + into), Money(card), Money(banks), Money(into), pairedCredit.size)
    }
}
