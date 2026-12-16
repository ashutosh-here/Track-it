package app.trackit.core.wealth

import app.trackit.core.model.Money

/**
 * R13-1, R13-2: every bank account, the cash wallet and every holding splits into parts: emergency money, one part per
 * goal, and what is free. The parts always add up to the value. When what is set aside is more than the value (the
 * market fell, or a balance went down) the free part goes below zero and [PlaceSplit.over] says by how much; nothing
 * is ever cut by itself, the owner picks which part to reduce.
 */
data class PlaceClaims(
    val value: Money,
    val emergencyOn: Boolean,
    /** A rupee amount for emergency money; null with [emergencyOn] means "all of it", which is what no goal has set aside. */
    val emergencyCap: Money? = null,
    val goals: Map<Long, Money> = emptyMap(),
)

data class PlaceSplit(val value: Money, val emergency: Money, val goals: Map<Long, Money>, val free: Money) {
    val goalTotal: Money get() = Money(goals.values.sumOf { it.paise })
    val assigned: Money get() = emergency + goalTotal
    /** How much more is set aside than the place holds. */
    val over: Money get() = if (free.isNegative) -free else Money.ZERO
}

/** One goal's part in one place: a % of the value (follows it) plus rupee amounts set aside there. */
data class GoalPart(val goalId: Long, val percentBp: Int?, val amount: Money) {
    fun of(value: Money): Money {
        val p = percentBp?.let { if (value.isNegative) Money.ZERO else value.percentBp(it) } ?: Money.ZERO
        val t = p + amount
        return if (t.isNegative) Money.ZERO else t
    }
}

object Parts {
    fun split(c: PlaceClaims): PlaceSplit {
        val goals = c.goals.mapValues { if (it.value.isNegative) Money.ZERO else it.value }.filterValues { it.paise > 0 }
        val g = goals.values.sumOf { it.paise }
        val value = c.value
        val e = when {
            !c.emergencyOn -> 0L
            c.emergencyCap != null -> c.emergencyCap.paise.coerceAtLeast(0)
            else -> (value.paise - g).coerceAtLeast(0)
        }
        return PlaceSplit(value, Money(e), goals, Money(value.paise - e - g))
    }

    /**
     * The most a goal ([goalId]) can have in a place, counting the emergency amount and every other goal there. Emergency
     * money set to "all of it" gives way to goals, so it does not limit them.
     */
    fun roomForGoal(c: PlaceClaims, goalId: Long): Money {
        val others = c.goals.filterKeys { it != goalId }.values.sumOf { it.paise.coerceAtLeast(0) }
        val e = if (c.emergencyOn && c.emergencyCap != null) c.emergencyCap.paise.coerceAtLeast(0) else 0L
        return Money((c.value.paise - others - e).coerceAtLeast(0))
    }

    /** The most emergency money can be in a place: what the goals there leave free. */
    fun roomForEmergency(c: PlaceClaims): Money =
        Money((c.value.paise - c.goals.values.sumOf { it.paise.coerceAtLeast(0) }).coerceAtLeast(0))

    /** R13-1e, R13-2c: may a goal have [want] in this place? */
    fun goalFits(c: PlaceClaims, goalId: Long, want: Money): Boolean = want <= roomForGoal(c, goalId)

    fun emergencyFits(c: PlaceClaims, cap: Money?): Boolean = cap == null || cap <= roomForEmergency(c)
}
