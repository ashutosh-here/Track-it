package app.trackit.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/**
 * The line icons of the round 2 designs (design/v2/tools/gen_v2.py), by name, for categories, banks and kinds
 * (R2-20). Generated from the design's SVG paths: rect and circle are written as paths.
 */
object AppIcons {
    private val paths: Map<String, List<String>> = mapOf(
        "food" to listOf("M7 3v8a2 2 0 0 0 2 2v8M11 3v6a2 2 0 0 1-2 2M7 3v6", "M17 3c-1.7 0-3 2-3 5s1.3 4 3 4v9"),
        "cart" to listOf("M7.6 20a1.4 1.4 0 1 0 2.8 0a1.4 1.4 0 1 0 -2.8 0", "M16.6 20a1.4 1.4 0 1 0 2.8 0a1.4 1.4 0 1 0 -2.8 0", "M3 4h2l2.4 11h11l2-8H6.2"),
        "home" to listOf("M3 10.5 12 3l9 7.5V20a1 1 0 0 1-1 1h-5v-6H9v6H4a1 1 0 0 1-1-1z"),
        "bolt" to listOf("M13 2 4 14h7l-1 8 9-12h-7z"),
        "repeat" to listOf("M17 2l4 4-4 4", "M3 11v-1a4 4 0 0 1 4-4h14M7 22l-4-4 4-4", "M21 13v1a4 4 0 0 1-4 4H3"),
        "spark" to listOf("M12 3l1.8 5.2L19 10l-5.2 1.8L12 17l-1.8-5.2L5 10l5.2-1.8z", "M19 15l.8 2.2L22 18l-2.2.8L19 21l-.8-2.2L16 18l2.2-.8z"),
        "car" to listOf("M5 17h14M5 17v2M19 17v2M4 13l2-6h12l2 6v4H4z", "M7.2 14.5a0.8 0.8 0 1 0 1.6 0a0.8 0.8 0 1 0 -1.6 0", "M15.2 14.5a0.8 0.8 0 1 0 1.6 0a0.8 0.8 0 1 0 -1.6 0"),
        "bag" to listOf("M5 8h14l-1 13H6z", "M9 8V6a3 3 0 0 1 6 0v2"),
        "heart" to listOf("M20.8 6.6a5 5 0 0 0-8.8-2.4 5 5 0 0 0-8.8 2.4C2.6 11.4 12 20 12 20s9.4-8.6 8.8-13.4z"),
        "film" to listOf("M5 4h14a2 2 0 0 1 2 2v12a2 2 0 0 1 -2 2h-14a2 2 0 0 1 -2 -2v-12a2 2 0 0 1 2 -2z", "M7 4v16M17 4v16M3 9h4M3 15h4M17 9h4M17 15h4"),
        "dots" to listOf("M3.7 12a1.3 1.3 0 1 0 2.6 0a1.3 1.3 0 1 0 -2.6 0", "M10.7 12a1.3 1.3 0 1 0 2.6 0a1.3 1.3 0 1 0 -2.6 0", "M17.7 12a1.3 1.3 0 1 0 2.6 0a1.3 1.3 0 1 0 -2.6 0"),
        "brief" to listOf("M5 7h14a2 2 0 0 1 2 2v9a2 2 0 0 1 -2 2h-14a2 2 0 0 1 -2 -2v-9a2 2 0 0 1 2 -2z", "M9 7V5a2 2 0 0 1 2-2h2a2 2 0 0 1 2 2v2M3 13h18"),
        "plane" to listOf("M10.5 13.5 3 11l1.5-1.5 7 1L16 6c1-1 3-1.5 3.5-1s0 2.5-1 3.5l-4.5 4.5 1 7L13.5 21 11 13.5"),
        "trend" to listOf("M3 17l6-6 4 4 8-8", "M15 7h6v6"),
        "bank" to listOf("M3 10h18L12 4z", "M5 10v8M9.5 10v8M14.5 10v8M19 10v8M3 20h18"),
        "card" to listOf("M4.5 5h15a2 2 0 0 1 2 2v10a2 2 0 0 1 -2 2h-15a2 2 0 0 1 -2 -2v-10a2 2 0 0 1 2 -2z", "M2.5 10h19M6 15h4"),
        "wallet" to listOf("M4 7h15a2 2 0 0 1 2 2v9a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V6a2 2 0 0 1 2-2h12", "M15.3 13.5a1.2 1.2 0 1 0 2.4 0a1.2 1.2 0 1 0 -2.4 0"),
        "cash" to listOf("M4.5 6h15a2 2 0 0 1 2 2v8a2 2 0 0 1 -2 2h-15a2 2 0 0 1 -2 -2v-8a2 2 0 0 1 2 -2z", "M9.4 12a2.6 2.6 0 1 0 5.2 0a2.6 2.6 0 1 0 -5.2 0", "M6 9.5v5M18 9.5v5"),
        "cal" to listOf("M5 5h14a2 2 0 0 1 2 2v12a2 2 0 0 1 -2 2h-14a2 2 0 0 1 -2 -2v-12a2 2 0 0 1 2 -2z", "M3 10h18M8 3v4M16 3v4"),
        "eye" to listOf("M2 12s3.6-7 10-7 10 7 10 7-3.6 7-10 7S2 12 2 12z", "M9 12a3 3 0 1 0 6 0a3 3 0 1 0 -6 0"),
        "eyeoff" to listOf("M3 3l18 18", "M10.6 5.1A10 10 0 0 1 12 5c6.4 0 10 7 10 7a17 17 0 0 1-3.2 4M6.6 6.6C3.8 8.4 2 12 2 12s3.6 7 10 7a9.6 9.6 0 0 0 5.4-1.6", "M9.9 9.9a3 3 0 0 0 4.2 4.2"),
        "search" to listOf("M4 11a7 7 0 1 0 14 0a7 7 0 1 0 -14 0", "m20 20-3.5-3.5"),
        "plus" to listOf("M12 5v14M5 12h14"),
        "refresh" to listOf("M21 4v6h-6", "M3 20v-6h6", "M5.1 9a8 8 0 0 1 13.2-3l2.7 4", "M3 14l2.7 4a8 8 0 0 0 13.2-3"),
        "chev" to listOf("m9 6 6 6-6 6"),
        "chevd" to listOf("m6 9 6 6 6-6"),
        "back" to listOf("m15 6-6 6 6 6"),
        "check" to listOf("M5 12l5 5 9-10"),
        "x" to listOf("M6 6l12 12M18 6 6 18"),
        "swap" to listOf("M7 4 3 8l4 4M3 8h14M17 20l4-4-4-4M21 16H7"),
        "msg" to listOf("M21 15a2 2 0 0 1-2 2H7l-4 4V5a2 2 0 0 1 2-2h14a2 2 0 0 1 2 2z"),
        "merge" to listOf("M6 3v6a6 6 0 0 0 6 6h6M15 12l3 3-3 3M6 21v-4"),
        "bulb" to listOf("M9 18h6M10 21h4M12 3a6 6 0 0 0-4 10.5c.8.8 1 1.5 1 2.5h6c0-1 .2-1.7 1-2.5A6 6 0 0 0 12 3z"),
        "pie" to listOf("M21 12A9 9 0 1 1 12 3v9z", "M15 3.5A9 9 0 0 1 20.5 9H15z"),
        "shield" to listOf("M12 3 4 6v6c0 5 3.5 8 8 9 4.5-1 8-4 8-9V6z"),
        "fuel" to listOf("M4 21V5a2 2 0 0 1 2-2h6a2 2 0 0 1 2 2v16M3 21h12M4 10h10M14 8l3 3v6a1.5 1.5 0 0 0 3 0V9l-3-3"),
        "gift" to listOf("M3 8h18v5h-18z", "M5 13v8h14v-8M12 8v13M12 8C10 4 7 4 7 6s3 2 5 2c2 0 5 0 5-2s-3-2-5 2"),
        "book" to listOf("M4 4h6a2 2 0 0 1 2 2v14a2 2 0 0 0-2-2H4zM20 4h-6a2 2 0 0 0-2 2v14a2 2 0 0 1 2-2h6z"),
        "gold" to listOf("M3 18h8l-1.5-5h-5zM13 18h8l-1.5-5h-5zM8 11h8l-1.5-5h-5z"),
        "lock" to listOf("M6 11h12a2 2 0 0 1 2 2v6a2 2 0 0 1 -2 2h-12a2 2 0 0 1 -2 -2v-6a2 2 0 0 1 2 -2z", "M8 11V7a4 4 0 0 1 8 0v4"),
        "info" to listOf("M3 12a9 9 0 1 0 18 0a9 9 0 1 0 -18 0", "M12 11v6M12 7.5v.5"),
        "tag" to listOf("M3 12V4a1 1 0 0 1 1-1h8l9 9-9 9z", "M6.6 8a1.4 1.4 0 1 0 2.8 0a1.4 1.4 0 1 0 -2.8 0"),
        "settings" to listOf("M9 12a3 3 0 1 0 6 0a3 3 0 1 0 -6 0", "M12.22 2h-.44a2 2 0 0 0-2 2v.18a2 2 0 0 1-1 1.73l-.43.25a2 2 0 0 1-2 0l-.15-.08a2 2 0 0 0-2.73.73l-.22.38a2 2 0 0 0 .73 2.73l.15.1a2 2 0 0 1 1 1.72v.51a2 2 0 0 1-1 1.74l-.15.09a2 2 0 0 0-.73 2.73l.22.38a2 2 0 0 0 2.73.73l.15-.08a2 2 0 0 1 2 0l.43.25a2 2 0 0 1 1 1.73V20a2 2 0 0 0 2 2h.44a2 2 0 0 0 2-2v-.18a2 2 0 0 1 1-1.73l.43-.25a2 2 0 0 1 2 0l.15.08a2 2 0 0 0 2.73-.73l.22-.39a2 2 0 0 0-.73-2.73l-.15-.08a2 2 0 0 1-1-1.74v-.5a2 2 0 0 1 1-1.74l.15-.09a2 2 0 0 0 .73-2.73l-.22-.38a2 2 0 0 0-2.73-.73l-.15.08a2 2 0 0 1-2 0l-.43-.25a2 2 0 0 1-1-1.73V4a2 2 0 0 0-2-2z"),
        "phone" to listOf("M9 2h6a2 2 0 0 1 2 2v16a2 2 0 0 1 -2 2h-6a2 2 0 0 1 -2 -2v-16a2 2 0 0 1 2 -2z", "M11 18h2"),
        "water" to listOf("M12 3s6 6.5 6 11a6 6 0 0 1-12 0c0-4.5 6-11 6-11z"),
        "scissors" to listOf("M3.5 6a2.5 2.5 0 1 0 5 0a2.5 2.5 0 1 0 -5 0", "M3.5 18a2.5 2.5 0 1 0 5 0a2.5 2.5 0 1 0 -5 0", "M8 7.5 20 18M8 16.5 20 6"),
        "paw" to listOf("M5.4 9a1.6 1.6 0 1 0 3.2 0a1.6 1.6 0 1 0 -3.2 0", "M10.4 6.5a1.6 1.6 0 1 0 3.2 0a1.6 1.6 0 1 0 -3.2 0", "M15.4 9a1.6 1.6 0 1 0 3.2 0a1.6 1.6 0 1 0 -3.2 0", "M8 17c0-3 2-5 4-5s4 2 4 5c0 2-2 2.5-4 2.5S8 19 8 17z"),
        "dumbbell" to listOf("M6 7v10M3 9v6M18 7v10M21 9v6M6 12h12"),
        "pill" to listOf("M10.5 3.5a5 5 0 0 1 7 7l-7 7a5 5 0 0 1-7-7z", "M7 10l7 7"),
        "doc" to listOf("M14 3H6a2 2 0 0 0-2 2v14a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2V9z", "M14 3v6h6M8 13h8M8 17h5"),
        "bike" to listOf("M2.5 16a3.5 3.5 0 1 0 7 0a3.5 3.5 0 1 0 -7 0", "M14.5 16a3.5 3.5 0 1 0 7 0a3.5 3.5 0 1 0 -7 0", "M6 16l4-7h5l3 7M10 9 8 6H6M15 9l-2-3h3"),
        "coffee" to listOf("M4 8h13v5a5 5 0 0 1-5 5H9a5 5 0 0 1-5-5z", "M17 10h1.5a2.5 2.5 0 0 1 0 5H17M8 3v2M12 3v2"),
        "baby" to listOf("M8 8a4 4 0 1 0 8 0a4 4 0 1 0 -8 0", "M6 21a6 6 0 0 1 12 0M10.5 8h.01M13.5 8h.01"),
        "shirt" to listOf("M8 3 3 6l2 4 2-1v12h10V9l2 1 2-4-5-3a4 4 0 0 1-8 0z"),
        "game" to listOf("M7.5 7h9a5 5 0 0 1 5 5v1a5 5 0 0 1 -5 5h-9a5 5 0 0 1 -5 -5v-1a5 5 0 0 1 5 -5z", "M7 11v3M5.5 12.5h3M15 12h.01M17.5 13.5h.01"),
        "train" to listOf("M8 3h8a3 3 0 0 1 3 3v8a3 3 0 0 1 -3 3h-8a3 3 0 0 1 -3 -3v-8a3 3 0 0 1 3 -3z", "M5 11h14M8 21l2-4M16 21l-2-4M9 14h.01M15 14h.01"),
        "tools" to listOf("M14.7 6.3a4 4 0 0 0-5.4 5.4L3 18l3 3 6.3-6.3a4 4 0 0 0 5.4-5.4l-2.5 2.5-2.5-.5-.5-2.5z"),
        "people" to listOf("M5.5 8a3.5 3.5 0 1 0 7 0a3.5 3.5 0 1 0 -7 0", "M2.5 20a6.5 6.5 0 0 1 13 0M16 4.5a3.5 3.5 0 0 1 0 7M18 14a6 6 0 0 1 3.5 6"),
        "receipt" to listOf("M5 3h14v18l-3-2-2 2-2-2-2 2-2-2-3 2z", "M9 8h6M9 12h6"),
        "trash" to listOf("M4 7h16M10 11v6M14 11v6", "M6 7l1 13h10l1-13M9 7V4h6v3"),
        "clock" to listOf("M3 12a9 9 0 1 0 18 0a9 9 0 1 0 -18 0", "M12 7v5l3 2"),
        "note" to listOf("M5 3h10l4 4v14H5z", "M9 12h6M9 16h4"),
        "edit" to listOf("M4 20h4L19 9l-4-4L4 16z", "M13.5 6.5l4 4"),
        "sliders" to listOf("M4 6h10M18 6h2M4 12h4M12 12h8M4 18h12", "M14 6a2 2 0 1 0 4 0a2 2 0 1 0 -4 0", "M8 12a2 2 0 1 0 4 0a2 2 0 1 0 -4 0", "M16 18a2 2 0 1 0 4 0a2 2 0 1 0 -4 0"),
        "cloud" to listOf("M7 18a5 5 0 1 1 1-9.9A6 6 0 0 1 19.5 10 4 4 0 0 1 18 18z"),
        "upload" to listOf("M12 16V4M7 9l5-5 5 5", "M4 20h16"),
        "arrowr" to listOf("M5 12h14M13 6l6 6-6 6"),
        "list" to listOf("M8 6h12M8 12h12M8 18h12", "M4 6h.01M4 12h.01M4 18h.01"),
        "chart" to listOf("M5 20V11M12 20V5M19 20v-6"),
        "moon" to listOf("M20 14.5A8 8 0 1 1 9.5 4a6.5 6.5 0 0 0 10.5 10.5z"),
        "music" to listOf("M9 18V5l11-2v13", "M3 18a3 3 0 1 0 6 0a3 3 0 1 0 -6 0", "M14 16a3 3 0 1 0 6 0a3 3 0 1 0 -6 0"),
    )

    /** Icons offered in the category icon picker, in order. */
    val picker: List<String> = listOf("food", "cart", "home", "bolt", "repeat", "spark", "car", "bag", "heart", "film", "plane", "fuel", "gift", "book", "dots", "brief", "phone", "water", "scissors", "paw", "dumbbell", "pill", "doc", "bike", "coffee", "baby", "shirt", "game", "train", "tools", "people", "receipt", "chart", "moon", "music", "cash", "card", "bank", "wallet", "trend", "gold", "shield", "tag")

    private val cache = HashMap<String, ImageVector>()

    fun get(name: String): ImageVector = cache.getOrPut(name) {
        val ps = paths[name] ?: paths.getValue("dots")
        val b = ImageVector.Builder(name = name, defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f)
        for (p in ps) b.addPath(pathData = addPathNodes(p), stroke = SolidColor(Color.Black), strokeLineWidth = 1.8f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
        b.build()
    }

    fun has(name: String) = name in paths
}
