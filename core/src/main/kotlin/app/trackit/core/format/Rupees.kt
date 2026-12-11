package app.trackit.core.format

import app.trackit.core.model.Money
import java.math.BigDecimal
import java.math.RoundingMode

/** Formats rupees the Indian way: ₹12,34,567. */
object Rupees {
    /** Groups digits as 12,34,567. */
    fun group(n: Long): String {
        val s = kotlin.math.abs(n).toString()
        if (s.length <= 3) return (if (n < 0) "-" else "") + s
        val tail = s.takeLast(3)
        var head = s.dropLast(3)
        val parts = ArrayDeque<String>()
        while (head.length > 2) {
            parts.addFirst(head.takeLast(2)); head = head.dropLast(2)
        }
        if (head.isNotEmpty()) parts.addFirst(head)
        return (if (n < 0) "-" else "") + parts.joinToString(",") + "," + tail
    }

    /** ₹1,20,000 or ₹640.50; paise only when non-zero, or always if [alwaysPaise]. */
    fun format(m: Money, symbol: Boolean = true, alwaysPaise: Boolean = false): String {
        val sign = if (m.isNegative) "−" else ""
        val abs = kotlin.math.abs(m.paise)
        val body = group(abs / 100) + if (alwaysPaise || abs % 100 != 0L) "." + (abs % 100).toString().padStart(2, '0') else ""
        return sign + (if (symbol) "₹" else "") + body
    }

    /** Short form for charts: ₹950, ₹14.2k, ₹1.2L, ₹3.4Cr. */
    fun compact(m: Money): String {
        val sign = if (m.isNegative) "−" else ""
        val r = BigDecimal(kotlin.math.abs(m.paise)).movePointLeft(2)
        fun one(d: BigDecimal, unit: String): String {
            val v = d.setScale(1, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString()
            return "$sign₹$v$unit"
        }
        return when {
            r >= BigDecimal(10_000_000) -> one(r.divide(BigDecimal(10_000_000)), "Cr")
            r >= BigDecimal(100_000) -> one(r.divide(BigDecimal(100_000)), "L")
            r >= BigDecimal(1_000) -> one(r.divide(BigDecimal(1_000)), "k")
            else -> sign + "₹" + r.setScale(0, RoundingMode.HALF_UP).toPlainString()
        }
    }
}
