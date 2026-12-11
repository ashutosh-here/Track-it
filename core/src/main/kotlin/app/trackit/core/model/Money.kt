package app.trackit.core.model

import java.math.BigDecimal
import java.math.RoundingMode

/** An amount of rupees held exactly, in paise. Never a floating point number (P-5). */
@JvmInline
value class Money(val paise: Long) : Comparable<Money> {
    operator fun plus(other: Money) = Money(paise + other.paise)
    operator fun minus(other: Money) = Money(paise - other.paise)
    operator fun unaryMinus() = Money(-paise)
    operator fun times(n: Int) = Money(paise * n)
    override fun compareTo(other: Money) = paise.compareTo(other.paise)

    val isZero get() = paise == 0L
    val isNegative get() = paise < 0L
    val rupees: Long get() = paise / 100
    val paisePart: Int get() = (kotlin.math.abs(paise) % 100).toInt()

    /** Divides and rounds half up to the paisa. */
    fun div(n: Int): Money = Money(BigDecimal(paise).divide(BigDecimal(n), 0, RoundingMode.HALF_UP).toLong())

    /** Multiplies by a percentage given in basis points (10% = 1000), rounding half up. */
    fun percentBp(bp: Int): Money = Money(BigDecimal(paise).multiply(BigDecimal(bp)).divide(BigDecimal(10_000), 0, RoundingMode.HALF_UP).toLong())

    fun toBigDecimal(): BigDecimal = BigDecimal(paise).movePointLeft(2)

    companion object {
        val ZERO = Money(0)
        fun ofRupees(rupees: Long) = Money(rupees * 100)

        private val stripPrefix = Regex("""^(?:₹|rs\.?|inr)\s*""", RegexOption.IGNORE_CASE)
        private val valid = Regex("""^\d+(\.\d{1,2})?$""")

        /**
         * Parses what a person or a bank writes for an amount: "640", "1,20,000", "₹ 12,34,567.89",
         * "Rs.486", "INR 2,000.00". Returns null for anything else, including negatives.
         */
        fun parse(text: String): Money? {
            val t = stripPrefix.replace(text.trim(), "").replace(",", "").trim()
            if (!valid.matches(t)) return null
            return Money(BigDecimal(t).movePointRight(2).longValueExact())
        }

        /** Like [parse] but also requires the amount to be greater than zero (TX-3). */
        fun parsePositive(text: String): Money? = parse(text)?.takeIf { it.paise > 0 }
    }
}

fun Iterable<Money>.sum(): Money = fold(Money.ZERO) { a, b -> a + b }
inline fun <T> Iterable<T>.sumOfMoney(selector: (T) -> Money): Money = fold(Money.ZERO) { a, t -> a + selector(t) }
