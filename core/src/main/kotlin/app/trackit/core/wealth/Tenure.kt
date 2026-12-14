package app.trackit.core.wealth

import app.trackit.core.model.Money
import java.time.LocalDate

/** What happens to a holding with a tenure when it matures (R7-4). */
enum class AtMaturity {
    /** Nothing is done; the holding shows as matured. */
    NONE,

    /** The matured amount becomes the new amount invested, for the same tenure or for [TenurePlan.reinvestMonths] (R7-4a, R7-4b). */
    REINVEST,

    /** The matured amount goes into a bank account and the holding closes (R7-4c). */
    TO_ACCOUNT,
}

/**
 * A holding's tenure (R7-2, R7-3). [months] null means "No end". Any two of start, tenure and maturity give the third:
 * the form keeps them in step with [withStart], [withMonths] and [withMaturity].
 */
data class TenurePlan(
    val start: LocalDate?,
    val months: Int?,
    val maturity: LocalDate?,
    val at: AtMaturity = AtMaturity.NONE,
    /** Months for each renewal; null means the same tenure again (R7-4a). */
    val reinvestMonths: Int? = null,
    val toAccountId: Long? = null,
) {
    val noEnd: Boolean get() = months == null && maturity == null

    /** A new start date: with a tenure the maturity follows it. */
    fun withStart(d: LocalDate?): TenurePlan = when {
        d == null -> copy(start = null)
        months != null -> copy(start = d, maturity = d.plusMonths(months.toLong()))
        else -> copy(start = d)
    }

    /** A new tenure: from the start date if known, else the start is worked back from the maturity (R7-3). */
    fun withMonths(m: Int?): TenurePlan = when {
        m == null -> copy(months = null, maturity = null)
        start != null -> copy(months = m, maturity = start.plusMonths(m.toLong()))
        maturity != null -> copy(months = m, start = maturity.minusMonths(m.toLong()))
        else -> copy(months = m)
    }

    /** A new maturity date: with a tenure the start is worked back from it (R7-3); with a start the tenure is worked out. */
    fun withMaturity(d: LocalDate?): TenurePlan = when {
        d == null -> copy(maturity = null)
        months != null -> copy(maturity = d, start = d.minusMonths(months.toLong()))
        start != null && d.isAfter(start) -> copy(maturity = d, months = Tenure.monthsBetween(start, d))
        else -> copy(maturity = d)
    }
}

/** One thing that happened at a maturity date (R7-5). */
sealed class MaturityEvent {
    abstract val date: LocalDate
    abstract val amount: Money

    /** The matured [amount] is the new amount invested from [date] until [nextMaturity]. */
    data class Reinvested(override val date: LocalDate, override val amount: Money, val nextMaturity: LocalDate, val months: Int) : MaturityEvent()

    /** The matured [amount] went into [accountId] on [date]; the holding is closed. */
    data class PaidOut(override val date: LocalDate, override val amount: Money, val accountId: Long?) : MaturityEvent()
}

object Tenure {
    /** Whole months from [a] to [b], rounded to the nearest month. */
    fun monthsBetween(a: LocalDate, b: LocalDate): Int {
        var m = java.time.temporal.ChronoUnit.MONTHS.between(a, b).toInt()
        if (java.time.temporal.ChronoUnit.DAYS.between(a.plusMonths(m.toLong()), b) > 15) m++
        return m.coerceAtLeast(1)
    }

    /** "1 year", "18 months", "2 years 6 months"; "No end" for null. */
    fun label(months: Int?): String {
        if (months == null) return "No end"
        val y = months / 12; val m = months % 12
        val ys = if (y == 1) "1 year" else "$y years"
        val ms = if (m == 1) "1 month" else "$m months"
        return when { y == 0 -> ms; m == 0 -> ys; else -> "$ys $ms" }
    }

    /**
     * Every maturity from the holding's [maturity] up to [today], in order (R7-5). [value] gives what the holding is
     * worth at a maturity: the deposit's own maths when a rate is known, else its last recorded value. A renewed deposit
     * keeps the old rate until the owner edits it, so [value] is asked again for each renewal with the new start date
     * and the matured amount as the principal. [handledThrough] is the last maturity already handled, so nothing is done twice.
     */
    fun due(
        plan: TenurePlan,
        today: LocalDate,
        handledThrough: LocalDate?,
        invested: Money,
        value: (principal: Money, start: LocalDate, maturity: LocalDate, first: Boolean) -> Money,
    ): List<MaturityEvent> {
        val out = ArrayList<MaturityEvent>()
        var mat = plan.maturity ?: return out
        if (plan.at == AtMaturity.NONE) return out
        var start = plan.start ?: plan.months?.let { mat.minusMonths(it.toLong()) } ?: mat
        var principal = invested
        var first = true
        var guard = 0
        while (!mat.isAfter(today) && guard++ < 400) {
            if (handledThrough != null && !mat.isAfter(handledThrough)) {
                // Already handled: move on to the next renewal without doing it again.
                if (plan.at != AtMaturity.REINVEST) return out
                val months = plan.reinvestMonths ?: plan.months ?: monthsBetween(start, mat)
                principal = value(principal, start, mat, first)
                start = mat; mat = mat.plusMonths(months.toLong()); first = false
                continue
            }
            val amount = value(principal, start, mat, first)
            when (plan.at) {
                AtMaturity.TO_ACCOUNT -> { out += MaturityEvent.PaidOut(mat, amount, plan.toAccountId); return out }
                AtMaturity.REINVEST -> {
                    val months = plan.reinvestMonths ?: plan.months ?: monthsBetween(start, mat)
                    val next = mat.plusMonths(months.toLong())
                    out += MaturityEvent.Reinvested(mat, amount, next, months)
                    principal = amount; start = mat; mat = next; first = false
                }
                AtMaturity.NONE -> return out
            }
        }
        return out
    }
}
