package app.trackit.core.wealth

import app.trackit.core.model.Money
import java.time.LocalDate

/**
 * R10-3: one reason to keep emergency money (job loss, medical, anything the owner adds), with its own amount. The
 * amount is either rupees or months of the monthly spending base, so "6 months of living costs" keeps following the
 * budget the way the round 7 target did.
 */
data class Purpose(val name: String, val amount: Money? = null, val months: Int? = null) {
    fun target(monthly: Money): Money = amount ?: if (months != null) monthly * months else Money.ZERO
    val byMonths: Boolean get() = amount == null && months != null
}

object Purposes {
    const val JOB_LOSS = "Job loss"
    const val MEDICAL = "Medical"

    /** One purpose per line: name, rupee amount in paise (or empty), months (or empty), tab separated. */
    fun encode(list: List<Purpose>): String =
        list.joinToString("\n") { p -> listOf(p.name.replace('\t', ' ').replace('\n', ' '), p.amount?.paise?.toString() ?: "", p.months?.toString() ?: "").joinToString("\t") }

    fun decode(s: String?): List<Purpose>? {
        if (s == null) return null
        if (s.isBlank()) return emptyList()
        return s.lines().mapNotNull { line ->
            val f = line.split('\t')
            val name = f.getOrNull(0)?.trim().orEmpty()
            if (name.isEmpty()) null else Purpose(name, f.getOrNull(1)?.toLongOrNull()?.let(::Money), f.getOrNull(2)?.toIntOrNull())
        }
    }

    /**
     * R10-3b: before round 10 the target was a number of months, or a rupee amount (R7-22). It becomes one purpose
     * with exactly the same amount, so nothing on screen changes until the owner edits it.
     */
    fun fromOld(months: Int, amount: Money?): List<Purpose> =
        if (amount != null && amount.paise > 0) listOf(Purpose("Emergency money", amount = amount))
        else listOf(Purpose("$JOB_LOSS (living costs)", months = months))

    fun total(list: List<Purpose>, monthly: Money): Money = list.fold(Money.ZERO) { a, p -> a + p.target(monthly) }
}

/** R10-2: how soon emergency money can be used. */
enum class Reach(val label: String, val note: String) {
    READY_NOW("Ready now", "Bank and cash"),
    SOON("In 1 to 3 days", "Liquid funds, FDs and other funds"),
    LOCKED("Locked", "EPF, PPF, NPS and anything slower"),
    ;

    companion object {
        /** Deposits can be broken the same day, but with a penalty and a visit, so they count as "In 1 to 3 days". */
        fun of(days: Int, penalty: Boolean): Reach = when {
            days == Liquidity.LOCKED -> LOCKED
            days <= 0 && !penalty -> READY_NOW
            days <= 3 -> SOON
            else -> LOCKED
        }
    }
}

/** One account or holding counted as emergency money, with how soon it can be used. */
data class EmergencyPart(val name: String, val amount: Money, val reach: Reach)

/**
 * R10-1..R10-4: emergency money as need against have. [gap] is positive for a surplus and negative for a shortfall.
 * The bar is drawn to the larger of the two, so the target marker always sits inside it.
 */
data class EmergencyPlan(
    val have: Money,
    val target: Money,
    val monthly: Money,
    val purposes: List<Pair<Purpose, Money>>,
    val groups: List<Pair<Reach, Money>>,
) {
    val gap: Money get() = have - target
    val surplus: Boolean get() = gap.paise >= 0
    private val scale: Long get() = maxOf(have.paise, target.paise, 1L)
    /** Where the target marker sits on the bar, 0 to 1. */
    val markerAt: Double get() = target.paise.toDouble() / scale
    /** How much of the bar is filled by what is counted, 0 to 1. */
    val filled: Double get() = have.paise.coerceAtLeast(0).toDouble() / scale

    companion object {
        fun of(parts: List<EmergencyPart>, purposes: List<Purpose>, monthly: Money): EmergencyPlan {
            val have = parts.fold(Money.ZERO) { a, p -> a + p.amount }
            val groups = Reach.entries.map { r -> r to parts.filter { it.reach == r }.fold(Money.ZERO) { a, p -> a + p.amount } }
            val ps = purposes.map { it to it.target(monthly) }
            return EmergencyPlan(have, ps.fold(Money.ZERO) { a, x -> a + x.second }, monthly, ps, groups)
        }

        /**
         * R10-5: what each holding was worth on [date], counting it only from the day it existed: its start date
         * when the owner gave one, else the first value recorded for it. Nothing is copied back before that.
         */
        fun valuesFrom(points: List<ValuePoint>, existedFrom: Map<Long, LocalDate>, date: LocalDate): Map<Long, Money> {
            val out = HashMap<Long, Money>()
            for ((id, l) in points.groupBy { it.holdingId }) {
                val sorted = l.sortedBy { it.date }
                val from = existedFrom[id] ?: sorted.first().date
                if (date.isBefore(from)) continue
                // The first recorded value also stands for the days between the start date and that record.
                val v = sorted.lastOrNull { !it.date.isAfter(date) } ?: sorted.first()
                out[id] = v.value
            }
            return out
        }
    }
}
