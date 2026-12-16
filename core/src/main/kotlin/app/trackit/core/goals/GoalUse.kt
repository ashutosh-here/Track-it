package app.trackit.core.goals

import app.trackit.core.model.Money

/**
 * R13-4: using a goal. The owner marks a goal Used and links the spends that paid for it. Nothing is linked by itself:
 * the app only lists likely spends and asks about a close new one.
 */
data class SpendPick(val id: Long, val amount: Money, val atMillis: Long, val payee: String)

object GoalUse {
    const val DAYS = 30
    const val NEAR = 0.20

    /** R13-4a: spends from the last 30 days, the one closest to [amount] first, newest first among equals. */
    fun candidates(spends: List<SpendPick>, amount: Money, nowMillis: Long, days: Int = DAYS): List<SpendPick> {
        val from = nowMillis - days * 86_400_000L
        return spends.filter { it.atMillis in from..nowMillis }
            .sortedWith(compareBy<SpendPick> { kotlin.math.abs(it.amount.paise - amount.paise) }.thenByDescending { it.atMillis }.thenByDescending { it.id })
    }

    /** R13-4c: is a new spend of [spend] close enough to a goal of [amount] to ask about it? */
    fun near(spend: Money, amount: Money): Boolean =
        amount.paise > 0 && spend.paise > 0 && kotlin.math.abs(spend.paise - amount.paise) <= amount.paise * NEAR

    /**
     * R13-4g, R13-4i: how much of each linked spend is goal spending, kept out of the monthly plan. The spends are
     * covered oldest first up to what was set aside ([saved]); anything above it counts as normal spending.
     */
    fun covers(saved: Money, linked: List<SpendPick>): Map<Long, Money> {
        var left = saved.paise.coerceAtLeast(0)
        val out = LinkedHashMap<Long, Money>()
        for (s in linked.sortedWith(compareBy<SpendPick> { it.atMillis }.thenBy { it.id })) {
            val c = minOf(left, s.amount.paise.coerceAtLeast(0))
            out[s.id] = Money(c)
            left -= c
        }
        return out
    }

    /** R13-4h: set aside but not spent: free again. */
    fun leftover(saved: Money, linked: Money): Money = if (linked >= saved) Money.ZERO else saved - linked

    /** R13-4i: spent above what was set aside: normal spending. */
    fun extra(saved: Money, linked: Money): Money = if (linked <= saved) Money.ZERO else linked - saved
}
