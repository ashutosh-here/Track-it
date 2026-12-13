package app.trackit.data

import app.trackit.core.period.Period
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * What each main screen was showing (round 4): the period picked on Spends, Wealth and Insights and the Spends tab.
 * Kept for as long as the app runs, so moving between the bottom tabs never resets a filter.
 */
class ScreenMemory {
    val spendsPeriod = MutableStateFlow<Period>(Period.ThisMonth)
    val spendsView = MutableStateFlow("CATEGORIES")
    /** Null is All time. */
    val wealthPeriod = MutableStateFlow<Period?>(null)
    val insightsPeriod = MutableStateFlow<Period>(Period.LastMonths(6))
    /** Category, tag or account detail screens: their period, by what they show. */
    val drillPeriods = HashMap<String, Period>()

    /** Back to what a fresh start shows. */
    fun reset() {
        spendsPeriod.value = Period.ThisMonth; spendsView.value = "CATEGORIES"; wealthPeriod.value = null
        insightsPeriod.value = Period.LastMonths(6); drillPeriods.clear()
    }
}
