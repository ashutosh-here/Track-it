package app.trackit.core.categorise

/** An icon name (from the app's icon set) and an ARGB colour for a category (R2-20). */
data class Look(val icon: String, val color: Long)

/** Picks a fitting icon and colour from a category's name, for categories the user has not styled. */
object CategoryLooks {
    const val MISC = "Miscellaneous"
    val MISC_LOOK = Look("dots", 0xFFA89F92)

    private val rules: List<Pair<Regex, Look>> = listOf(
        "food|dining|restaurant|swiggy|zomato|eat|lunch|dinner|snack" to Look("food", 0xFFFF9F6B),
        "coffee|cafe|tea" to Look("coffee", 0xFFE0A060),
        "grocer|kirana|vegetable|sabzi|dmart|zepto|blinkit" to Look("cart", 0xFFB9E66A),
        "\\brent|house|home|flat\\b|society|maintenance" to Look("home", 0xFFE8C07A),
        "electric|bill|power|gas" to Look("bolt", 0xFFFFD166),
        "water|ro\\b|ro recharge" to Look("water", 0xFF6FC3FF),
        "recharge|mobile|phone|internet|broadband|wifi|jio|airtel" to Look("phone", 0xFF5FD4C8),
        "subscription|netflix|prime|spotify|ott" to Look("repeat", 0xFF7AA7FF),
        "\\bai\\b|ai tools|openai|chatgpt|claude|software|cloud" to Look("spark", 0xFFB49CFF),
        "fuel|petrol|diesel" to Look("fuel", 0xFFE0A060),
        "bike|scooter" to Look("bike", 0xFF5FD4C8),
        "transport|cab|uber|ola|auto|metro|car|commute|parking|toll" to Look("car", 0xFF5FD4C8),
        "train|rail|irctc|bus" to Look("train", 0xFF5FD4C8),
        "travel|flight|trip|holiday|hotel|vacation" to Look("plane", 0xFF6FC3FF),
        "shop|amazon|flipkart|myntra|cloth|apparel|fashion" to Look("bag", 0xFFF08BC0),
        "medic|pharma|pill" to Look("pill", 0xFFFF8A8A),
        "health|doctor|hospital|clinic|dental" to Look("heart", 0xFFFF8A8A),
        "gym|fitness|sport|badminton|yoga|cricket|football" to Look("dumbbell", 0xFF8FD1A6),
        "salon|hair|beauty|grooming|spa" to Look("scissors", 0xFFF7A1C4),
        "maid|help|cook|servant|cleaning|laundry" to Look("people", 0xFFC59BFF),
        "pet|dog|cat\\b|vet" to Look("paw", 0xFFE8C07A),
        "kid|child|baby|school fee" to Look("baby", 0xFFF7A1C4),
        "movie|film|entertain|cinema|concert|party|outing" to Look("film", 0xFFC59BFF),
        "game|gaming|steam|playstation" to Look("game", 0xFFC59BFF),
        "music" to Look("music", 0xFFC59BFF),
        "gift|donation|charity" to Look("gift", 0xFFF7A1C4),
        "education|course|book|study|learn|tuition|school|college" to Look("book", 0xFF8FD1A6),
        "tax|govt|government|fine|challan" to Look("doc", 0xFFA89F92),
        "insurance|premium|policy" to Look("shield", 0xFF9ED6B0),
        "repair|service|plumber|electrician" to Look("tools", 0xFFA89F92),
        "membership|club" to Look("receipt", 0xFF7AA7FF),
        "trading|invest|mutual|sip|stock|share|returns|dividend" to Look("trend", 0xFF9ED6B0),
        "interest" to Look("bank", 0xFF9ED6B0),
        "cashback|reward" to Look("gift", 0xFF9ED6B0),
        "salary|payroll|wage|bonus|freelance|income" to Look("brief", 0xFF9ED6B0),
        "emi|loan|credit card" to Look("card", 0xFFFF8A8A),
        "misc|other|general" to MISC_LOOK,
    ).map { (p, l) -> Regex("""(?i)(?:$p)""") to l }

    fun guess(name: String): Look = rules.firstOrNull { it.first.containsMatchIn(name) }?.second ?: MISC_LOOK
}
