package app.trackit.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/** Line icons from the Warm ink designs (24 × 24, 1.8 stroke). Tint them with Icon(tint = …). */
object TrackitIcons {
    private fun icon(name: String, vararg paths: String): ImageVector {
        val b = ImageVector.Builder(name = name, defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f)
        for (p in paths) b.addPath(pathData = addPathNodes(p), stroke = SolidColor(Color.Black), strokeLineWidth = 1.8f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
        return b.build()
    }

    val Logo: ImageVector by lazy { icon("Logo", "M4 16l5-5 4 3 7-8", "M4 21h16") }
    val Phone: ImageVector by lazy { icon("Phone", "M8.0 2.0h8.0a2.0 2.0 0 0 1 2.0 2.0v16.0a2.0 2.0 0 0 1 -2.0 2.0h-8.0a2.0 2.0 0 0 1 -2.0 -2.0v-16.0a2.0 2.0 0 0 1 2.0 -2.0z", "M11 18h2") }
    val Message: ImageVector by lazy { icon("Message", "M21 15a2 2 0 0 1-2 2H7l-4 4V5a2 2 0 0 1 2-2h14a2 2 0 0 1 2 2z") }
    val Lock: ImageVector by lazy { icon("Lock", "M6.0 11.0h12.0a2.0 2.0 0 0 1 2.0 2.0v6.0a2.0 2.0 0 0 1 -2.0 2.0h-12.0a2.0 2.0 0 0 1 -2.0 -2.0v-6.0a2.0 2.0 0 0 1 2.0 -2.0z", "M8 11V7a4 4 0 0 1 8 0v4") }
    val Back: ImageVector by lazy { icon("Back", "M19 12H5M11 6l-6 6 6 6") }
    val Check: ImageVector by lazy { icon("Check", "M5 12l5 5 9-10") }
    val Search: ImageVector by lazy { icon("Search", "M4.0 11.0a7.0 7.0 0 1 0 14.0 0a7.0 7.0 0 1 0 -14.0 0", "m20 20-3.5-3.5") }
    val File: ImageVector by lazy { icon("File", "M14 3H6a2 2 0 0 0-2 2v14a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2V9z", "M14 3v6h6") }
    val Warning: ImageVector by lazy { icon("Warning", "M12 3 2 20h20z", "M12 10v4M12 17h.01") }
    val Pencil: ImageVector by lazy { icon("Pencil", "M4 20h4L19 9l-4-4L4 16z") }
    val Plus: ImageVector by lazy { icon("Plus", "M12 5v14M5 12h14") }
    val Settings: ImageVector by lazy { icon("Settings", "M9.0 12.0a3.0 3.0 0 1 0 6.0 0a3.0 3.0 0 1 0 -6.0 0", "M19.4 15a1.7 1.7 0 0 0 .3 1.8l.1.1a2 2 0 1 1-2.8 2.8l-.1-.1a1.7 1.7 0 0 0-1.8-.3 1.7 1.7 0 0 0-1 1.5V21a2 2 0 1 1-4 0v-.1a1.7 1.7 0 0 0-1.1-1.5 1.7 1.7 0 0 0-1.8.3l-.1.1a2 2 0 1 1-2.8-2.8l.1-.1a1.7 1.7 0 0 0 .3-1.8 1.7 1.7 0 0 0-1.5-1H3a2 2 0 1 1 0-4h.1a1.7 1.7 0 0 0 1.5-1.1 1.7 1.7 0 0 0-.3-1.8l-.1-.1a2 2 0 1 1 2.8-2.8l.1.1a1.7 1.7 0 0 0 1.8.3H9a1.7 1.7 0 0 0 1-1.5V3a2 2 0 1 1 4 0v.1a1.7 1.7 0 0 0 1 1.5 1.7 1.7 0 0 0 1.8-.3l.1-.1a2 2 0 1 1 2.8 2.8l-.1.1a1.7 1.7 0 0 0-.3 1.8V9a1.7 1.7 0 0 0 1.5 1H21a2 2 0 1 1 0 4h-.1a1.7 1.7 0 0 0-1.5 1z") }
    val ChevronRight: ImageVector by lazy { icon("ChevronRight", "m9 6 6 6-6 6") }
    val ChevronLeft: ImageVector by lazy { icon("ChevronLeft", "M15 6l-6 6 6 6") }
    val ArrowUp: ImageVector by lazy { icon("ArrowUp", "M12 19V5M6 11l6-6 6 6") }
    val ArrowDown: ImageVector by lazy { icon("ArrowDown", "M12 5v14M6 13l6 6 6-6") }
    val Home: ImageVector by lazy { icon("Home", "M3 10.5 12 3l9 7.5V20a1 1 0 0 1-1 1h-5v-6H9v6H4a1 1 0 0 1-1-1z") }
    val Receipt: ImageVector by lazy { icon("Receipt", "M5 3h14v18l-3-2-2 2-2-2-2 2-2-2-3 2z", "M9 8h6M9 12h6") }
    val Trend: ImageVector by lazy { icon("Trend", "M3 17l6-6 4 4 8-8", "M15 7h6v6") }
    val Target: ImageVector by lazy { icon("Target", "M3.0 12.0a9.0 9.0 0 1 0 18.0 0a9.0 9.0 0 1 0 -18.0 0", "M7.0 12.0a5.0 5.0 0 1 0 10.0 0a5.0 5.0 0 1 0 -10.0 0", "M11.0 12.0a1.0 1.0 0 1 0 2.0 0a1.0 1.0 0 1 0 -2.0 0") }
    val Bell: ImageVector by lazy { icon("Bell", "M6 8a6 6 0 0 1 12 0c0 7 3 9 3 9H3s3-2 3-9", "M10.3 21a1.94 1.94 0 0 0 3.4 0") }
    val Clock: ImageVector by lazy { icon("Clock", "M3.0 12.0a9.0 9.0 0 1 0 18.0 0a9.0 9.0 0 1 0 -18.0 0", "M12 7v5l3 2") }
    val Bank: ImageVector by lazy { icon("Bank", "M3 10 12 4l9 6M5 10v8M9 10v8M15 10v8M19 10v8M3 21h18") }
    val Note: ImageVector by lazy { icon("Note", "M4 4h16v16H4z", "M8 9h8M8 13h8M8 17h5") }
    val Repeat: ImageVector by lazy { icon("Repeat", "M17 2l3 3-3 3", "M4 11V9a4 4 0 0 1 4-4h12", "M7 22l-3-3 3-3", "M20 13v2a4 4 0 0 1-4 4H4") }
    val Close: ImageVector by lazy { icon("Close", "M6 6l12 12M18 6 6 18") }
    val Transfer: ImageVector by lazy { icon("Transfer", "M7 7h13l-3-3M17 17H4l3 3") }
    val Tag: ImageVector by lazy { icon("Tag", "M20 12 12 20 3 11V3h8z", "M6.0 7.5a1.5 1.5 0 1 0 3.0 0a1.5 1.5 0 1 0 -3.0 0") }
    val Chart: ImageVector by lazy { icon("Chart", "M5 20V11M12 20V5M19 20v-6") }
    val Calendar: ImageVector by lazy { icon("Calendar", "M5.0 5.0h14.0a2.0 2.0 0 0 1 2.0 2.0v12.0a2.0 2.0 0 0 1 -2.0 2.0h-14.0a2.0 2.0 0 0 1 -2.0 -2.0v-12.0a2.0 2.0 0 0 1 2.0 -2.0z", "M3 10h18M8 3v4M16 3v4") }
    val Bolt: ImageVector by lazy { icon("Bolt", "M13 2 4 14h7l-1 8 9-12h-7z") }
    val Shield: ImageVector by lazy { icon("Shield", "M12 3 4 6v6c0 5 3.5 8 8 9 4.5-1 8-4 8-9V6z", "m9 12 2 2 4-4") }
    val Download: ImageVector by lazy { icon("Download", "M12 4v11M7 10l5 5 5-5M5 20h14") }
    val Cloud: ImageVector by lazy { icon("Cloud", "M17.5 19H7a5 5 0 1 1 1-9.9A6 6 0 0 1 19.5 11 4 4 0 0 1 17.5 19z") }
    val Wifi: ImageVector by lazy { icon("Wifi", "M2 9a15 15 0 0 1 20 0M5 12.5a10 10 0 0 1 14 0M8.5 16a5 5 0 0 1 7 0", "M11.0 19.5a1.0 1.0 0 1 0 2.0 0a1.0 1.0 0 1 0 -2.0 0") }
    val Key: ImageVector by lazy { icon("Key", "M4.0 15.0a4.0 4.0 0 1 0 8.0 0a4.0 4.0 0 1 0 -8.0 0", "m11 12 9-9M16 7l3 3") }
    val Upload: ImageVector by lazy { icon("Upload", "M12 20V9M7 14l5-5 5 5M5 4h14") }
    val Fingerprint: ImageVector by lazy { icon("Fingerprint", "M12 11v3a6 6 0 0 1-1 3.5M8 12a4 4 0 0 1 8 0v1M5 13a7 7 0 0 1 14-2M15.5 17c.3-.9.5-1.9.5-3M8 16.5c.4-.8.6-1.6.6-2.5") }
    val Code: ImageVector by lazy { icon("Code", "m8 8-5 4 5 4M16 8l5 4-5 4") }
    val Trash: ImageVector by lazy { icon("Trash", "M4 7h16M9 7V4h6v3M6 7l1 13h10l1-13") }
    val Pause: ImageVector by lazy { icon("Pause", "M9 5v14M15 5v14") }
    val Play: ImageVector by lazy { icon("Play", "M7 4l13 8-13 8z") }
}
