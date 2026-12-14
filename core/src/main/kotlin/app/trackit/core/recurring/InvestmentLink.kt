package app.trackit.core.recurring

import app.trackit.core.model.Money
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.abs

/** A repeating investment paid from a bank, as the SMS link sees it (R7-8). */
data class InvestDue(val recurringId: Long, val accountId: Long?, val amount: Money, val due: LocalDate, val matchText: String = "")

/**
 * R7-8: a bank SMS for a SIP or RD payment is the same money as the repeating item's instalment. A debit of the item's
 * amount from its account within [WINDOW_DAYS] days of a due date is that instalment, not a new spend.
 */
object InvestmentLink {
    const val WINDOW_DAYS = 3L

    fun find(accountId: Long?, amount: Money, date: LocalDate, text: String, dues: List<InvestDue>): InvestDue? =
        dues.asSequence()
            .filter { it.accountId == null || accountId == null || it.accountId == accountId }
            .filter { RecurringMatch.closeEnough(it.amount, amount) }
            .filter { abs(ChronoUnit.DAYS.between(it.due, date)) <= WINDOW_DAYS }
            .sortedWith(compareByDescending<InvestDue> { it.matchText.isNotBlank() && it.matchText.split(' ').any { w -> w.length > 2 && w in text.lowercase() } }
                .thenBy { abs(ChronoUnit.DAYS.between(it.due, date)) })
            .firstOrNull()
}
