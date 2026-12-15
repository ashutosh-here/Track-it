package app.trackit.core.wealth

/**
 * R11-5: every wealth type gets a colour no other type has, in the pie, its legend and the bars. Each built-in kind
 * has a colour of its own; a type the owner adds takes the first colour no other type uses. With the same set of
 * types the colours never change, whatever order they are shown in.
 */
object TypeColours {
    /**
     * Twenty-four colours chosen so that the first ones shown together are as far apart as the eye can tell (each
     * next colour is the one furthest, in CIE Lab, from all before it), as ARGB. More types get [colour] beyond these.
     */
    val palette: List<Long> = listOf(
        0xFF7FA7F5, // blue
        0xFF3BDC3B, // green
        0xFFDC4B3B, // red
        0xFFF1EBB5, // cream
        0xFFDC3BDC, // magenta
        0xFF3BDCDC, // cyan
        0xFFDB70A5, // rose
        0xFFDCDC3B, // yellow
        0xFF58BF77, // leaf
        0xFFDC9C3B, // orange
        0xFFE7C0CF, // blush
        0xFF8C67E4, // violet
        0xFFBF7758, // clay
        0xFF58A0BF, // steel
        0xFFA5E467, // lime
        0xFFC0E7E7, // ice
        0xFFD192EB, // lilac
        0xFFBFB558, // olive
        0xFFA2DBAE, // mint
        0xFFDC3BAC, // fuchsia
        0xFFE46773, // coral
        0xFFE5B798, // sand
        0xFFB5C7F1, // periwinkle
        0xFF47D162, // emerald
    )

    /** How different two colours look (CIE76 distance in Lab); about 25 or more reads clearly as two colours. */
    fun distance(a: Long, b: Long): Double {
        val x = lab(a); val y = lab(b)
        return kotlin.math.sqrt((x[0] - y[0]) * (x[0] - y[0]) + (x[1] - y[1]) * (x[1] - y[1]) + (x[2] - y[2]) * (x[2] - y[2]))
    }

    private fun lab(c: Long): DoubleArray {
        fun lin(v: Long): Double { val u = v / 255.0; return if (u <= 0.04045) u / 12.92 else Math.pow((u + 0.055) / 1.055, 2.4) }
        val r = lin((c shr 16) and 0xFF); val g = lin((c shr 8) and 0xFF); val b = lin(c and 0xFF)
        val x = (0.4124 * r + 0.3576 * g + 0.1805 * b) / 0.95047
        val y = 0.2126 * r + 0.7152 * g + 0.0722 * b
        val z = (0.0193 * r + 0.1192 * g + 0.9505 * b) / 1.08883
        fun f(t: Double) = if (t > 0.008856) Math.cbrt(t) else 7.787 * t + 16.0 / 116.0
        return doubleArrayOf(116 * f(y) - 16, 500 * (f(x) - f(y)), 200 * (f(y) - f(z)))
    }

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

    /**
     * An index for [colour] for each of [types]; no two alike, however many types there are. Built-in kinds are placed
     * first and keep their own colour when it stands clearly apart from those already used; otherwise, and for types
     * the owner adds, each takes the free colour that looks most different from every colour already used, so the
     * types shown together are as easy to tell apart as possible. The same set always gives the same colours.
     */
    fun assign(types: Collection<String>): Map<String, Int> {
        val out = LinkedHashMap<String, Int>()
        val used = ArrayList<Int>()
        val names = types.distinct().sortedWith(compareBy<String>({ if (preferred(it) >= 0) 0 else 1 }, { preferred(it) }, { it.lowercase() }, { it }))
        fun apart(i: Int): Double = used.minOfOrNull { distance(colour(i), colour(it)) } ?: Double.MAX_VALUE
        for (n in names) {
            val want = preferred(n)
            val free = palette.indices.filter { it !in used }
            val pick = when {
                want >= 0 && want !in used && apart(want) >= CLEAR -> want
                free.isNotEmpty() -> free.maxWith(compareBy<Int>({ apart(it) }, { -it }))
                else -> generateSequence(palette.size) { it + 1 }.first { it !in used }
            }
            out[n] = pick
            used += pick
        }
        return out
    }

    /** A distance at which two colours read clearly as different. */
    const val CLEAR = 28.0
}
