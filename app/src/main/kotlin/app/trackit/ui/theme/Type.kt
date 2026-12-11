package app.trackit.ui.theme

import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import app.trackit.R

val Fraunces = FontFamily(
    Font(R.font.fraunces_medium, FontWeight.Medium),
    Font(R.font.fraunces_semibold, FontWeight.SemiBold),
)

val InstrumentSans = FontFamily(
    Font(R.font.instrument_sans_regular, FontWeight.Normal),
    Font(R.font.instrument_sans_medium, FontWeight.Medium),
    Font(R.font.instrument_sans_semibold, FontWeight.SemiBold),
)

/** Text styles used across screens. Numbers use Fraunces with tabular figures. */
object T {
    private val num = TextStyle(fontFamily = Fraunces, fontFeatureSettings = "tnum, lnum", letterSpacing = (-0.01).em)
    val hero = num.copy(fontSize = 36.sp, fontWeight = FontWeight.SemiBold, lineHeight = 40.sp)
    val amountXL = num.copy(fontSize = 52.sp, fontWeight = FontWeight.SemiBold, lineHeight = 58.sp)
    val amountL = num.copy(fontSize = 30.sp, fontWeight = FontWeight.SemiBold, lineHeight = 34.sp)
    val amountM = num.copy(fontSize = 20.sp, fontWeight = FontWeight.SemiBold, lineHeight = 24.sp)
    val amount = num.copy(fontSize = 16.sp, fontWeight = FontWeight.Medium, lineHeight = 20.sp)
    val amountS = num.copy(fontSize = 13.sp, fontWeight = FontWeight.Medium, lineHeight = 16.sp)

    val display = TextStyle(fontFamily = Fraunces, fontSize = 32.sp, fontWeight = FontWeight.SemiBold, lineHeight = 36.sp, letterSpacing = (-0.01).em)
    val title = TextStyle(fontFamily = Fraunces, fontSize = 26.sp, fontWeight = FontWeight.SemiBold, lineHeight = 31.sp)
    val titleS = TextStyle(fontFamily = Fraunces, fontSize = 20.sp, fontWeight = FontWeight.SemiBold, lineHeight = 25.sp)

    val bar = TextStyle(fontFamily = InstrumentSans, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, lineHeight = 22.sp)
    val body = TextStyle(fontFamily = InstrumentSans, fontSize = 15.sp, fontWeight = FontWeight.Normal, lineHeight = 21.sp)
    val bodyM = body.copy(fontWeight = FontWeight.Medium)
    val label = TextStyle(fontFamily = InstrumentSans, fontSize = 13.sp, fontWeight = FontWeight.Normal, lineHeight = 18.sp)
    val labelM = label.copy(fontWeight = FontWeight.Medium)
    val small = TextStyle(fontFamily = InstrumentSans, fontSize = 12.sp, fontWeight = FontWeight.Normal, lineHeight = 16.sp)
    val caps = TextStyle(fontFamily = InstrumentSans, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, lineHeight = 16.sp, letterSpacing = 0.08.em)
    val button = TextStyle(fontFamily = InstrumentSans, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, lineHeight = 20.sp)
    val mono = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 12.sp, lineHeight = 16.sp)
}
