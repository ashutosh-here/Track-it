package app.trackit.core.wealth

/**
 * R11-5: every wealth type gets a colour no other type has, in the pie, its legend and the bars. Each built-in kind
 * has a colour of its own; a type the owner adds takes the first colour no other type uses. With the same set of
 * types the colours never change, whatever order they are shown in.
 */
object TypeColours {
    /** Twenty-four colours that stay apart on the dark background, as ARGB. More types get [colour] beyond these. */
    val palette: List<Long> = listOf(
        0xFF7FA7F5, // blue
        0xFF9ED6B0, // sage
        0xFFE3A869, // orange
        0xFFE9C46A, // gold
        0xFFB79CF2, // purple
        0xFF6FD3B8, // teal
        0xFFF08A6C, // coral
        0xFFF29CC0, // pink
        0xFFA8D672, // lime
        0xFFC9BBA6, // sand
        0xFF5FC3E6, // sky
        0xFFE07F9A, // raspberry
        0xFF66C27A, // green
        0xFFFFB547, // amber
        0xFFD7C4F7, // lavender
        0xFFC8734F, // rust
        0xFFB8B86A, // olive
        0xFF4FD8E0, // cyan
        0xFFF7B6B6, // rose
        0xFF9AA8BC, // slate
        0xFFF5C39A, // peach
        0xFFC77DBB, // plum
        0xFF6E9CC0, // steel
        0xFFB5F0D8, // mint
    )

    /** The colour for index [i]: the palette, then further colours spread around the wheel, never repeating. */
    fun colour(i: Int): Long {
        if (i in palette.indices) return palette[i]
        val n = i - palette.size
        val hue = ((n * 137.508 + 17.0) % 360.0).toFloat()
        val light = listOf(0.68f, 0.58f, 0.76f)[n % 3]
        val sat = listOf(0.62f, 0.48f, 0.72f)[(n / 3) % 3]
        return hsl(hue, sat, light)
    }

    private fun hsl(h: Float, s: Float, l: Float): Long {
        val c = (1 - kotlin.math.abs(2 * l - 1)) * s
        val x = c * (1 - kotlin.math.abs((h / 60f) % 2 - 1))
        val m = l - c / 2
        val (r, g, b) = when ((h / 60f).toInt()) {
            0 -> Triple(c, x, 0f); 1 -> Triple(x, c, 0f); 2 -> Triple(0f, c, x)
            3 -> Triple(0f, x, c); 4 -> Triple(x, 0f, c); else -> Triple(c, 0f, x)
        }
        fun ch(v: Float) = ((v + m) * 255f).toInt().coerceIn(0, 255).toLong()
        return (0xFFL shl 24) or (ch(r) shl 16) or (ch(g) shl 8) or ch(b)
    }

    /** The colour a type would like, from the kind of thing it is. */
    fun preferred(type: String): Int {
        val t = type.lowercase()
        return when {
            "bank" in t || "savings" in t -> 0
            "mutual" in t || "sip" in t -> 1
            "fixed" in t || t == "fd" -> 2
            "gold" in t || "silver" in t -> 3
            "nps" in t || "retire" in t -> 4
            "recurring" in t || t == "rd" -> 5
            "property" in t || "real" in t || "home" in t || "land" in t -> 6
            "ppf" in t -> 7
            "epf" in t || t == "pf" || "pension" in t || "provident" in t -> 8
            "cash" in t -> 9
            t == "stocks" || "share" in t || "equit" in t || "etf" in t -> 10
            "crypto" in t || "bitcoin" in t -> 11
            else -> -1
        }
    }

    /** An index for [colour] for each of [types]; no two alike, however many types there are. */
    fun assign(types: Collection<String>): Map<String, Int> {
        val out = LinkedHashMap<String, Int>()
        val used = HashSet<Int>()
        val names = types.distinct().sortedBy { it.lowercase() }
        // Built-in kinds first, so a type the owner adds never takes their colour.
        for (n in names.sortedBy { if (preferred(it) >= 0) 0 else 1 }) {
            val want = preferred(n)
            val pick = if (want >= 0 && want !in used) want else generateSequence(0) { it + 1 }.first { it !in used }
            out[n] = pick
            used += pick
        }
        return out
    }
}
