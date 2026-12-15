package app.trackit.core.wealth

import app.trackit.core.model.Money

/**
 * How quickly money can be taken out (R7-17). Days are working days to get it into the bank; [LOCKED] means it is
 * held until a set age or date. The owner can change the days for any holding.
 */
object Liquidity {
    const val LOCKED = -1

    /** A group on the Wealth detail screen. */
    enum class Group(val label: String, val note: String) {
        SAME_DAY("Same day", "Bank, cash, deposits"),
        NEXT_DAY("Next working day", "Liquid and ultra short funds, stocks, ETFs"),
        FEW_DAYS("2 to 3 days", "Other mutual funds"),
        WEEK_PLUS("A week or more", "Gold, property, money lent"),
        LOCKED("Locked", "PPF, EPF, NPS"),
    }

    /**
     * The usual days for a holding, from its type's name and its own name (R7-17). R11-13: liquid, overnight, money
     * market and ultra short funds pay out the next working day, whatever type they are filed under.
     */
    fun defaultDays(typeName: String, holdingName: String = ""): Int {
        val t = typeName.lowercase()
        val n = holdingName.lowercase()
        val quick = listOf("liquid", "overnight", "ultra short", "ultra-short", "ultrashort", "money market")
        return when {
            listOf("ppf", "epf", "vpf", "nps", "pension", "provident", "sukanya", "ssy").any { it in t } -> LOCKED
            quick.any { it in t || it in n } -> 1
            "stock" in t || "share" in t || "etf" in t || "equity" in t -> 1
            "mutual" in t || "fund" in t || "sip" in t -> 3
            "fixed deposit" in t || t == "fd" || "recurring deposit" in t || t == "rd" || "savings" in t || "cash" in t || "bank" in t -> 0
            "post office" in t -> 0
            "gold" in t || "silver" in t || "crypto" in t || "bond" in t -> 2
            "property" in t || "land" in t || "lent" in t || "p2p" in t || "insurance" in t -> 30
            else -> 7
        }
    }

    /** Deposits can be broken early, with a penalty on the interest (R7-17). */
    fun penalty(typeName: String): Boolean {
        val t = typeName.lowercase()
        return "fixed deposit" in t || "recurring deposit" in t || t == "fd" || t == "rd" || "post office" in t
    }

    fun groupOf(days: Int): Group = when {
        days == LOCKED -> Group.LOCKED
        days <= 0 -> Group.SAME_DAY
        days == 1 -> Group.NEXT_DAY
        days <= 3 -> Group.FEW_DAYS
        else -> Group.WEEK_PLUS
    }

    /** "Same day", "Next day", "3 days", "Locked". */
    fun label(days: Int, penalty: Boolean = false): String = when {
        days == LOCKED -> "Locked"
        days <= 0 -> "Same day" + if (penalty) ", with a penalty" else ""
        days == 1 -> "Next working day"
        else -> "$days days"
    }

    data class Item(val name: String, val amount: Money, val days: Int)
    data class GroupTotal(val group: Group, val amount: Money, val share: Int, val items: List<Item>)

    /** Totals per group, in the order of [Group], leaving out empty ones. */
    fun groups(items: List<Item>): List<GroupTotal> {
        val total = items.filter { it.amount.paise > 0 }.sumOf { it.amount.paise }
        return Group.entries.mapNotNull { g ->
            val l = items.filter { groupOf(it.days) == g && it.amount.paise > 0 }
            if (l.isEmpty()) null else {
                val a = l.sumOf { it.amount.paise }
                GroupTotal(g, Money(a), if (total > 0) Math.round(a * 100.0 / total).toInt() else 0, l.sortedByDescending { it.amount.paise })
            }
        }
    }
}
