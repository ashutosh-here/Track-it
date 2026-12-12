package app.trackit.ui.component

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.trackit.core.model.Palette
import app.trackit.ui.theme.AppIcons
import app.trackit.ui.theme.Ink
import app.trackit.ui.theme.T
import app.trackit.ui.theme.colorOf

/** One row of round swatches and a last one that opens your own colour (R3-3, R3-18). */
@Composable
fun ColourRow(selected: Long, onPick: (Long) -> Unit) {
    var own by remember { mutableStateOf(false) }
    val custom = selected !in Palette.choices
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        for (c in Palette.choices) Swatch(colorOf(c), c == selected, "Colour") { onPick(c) }
        Box(
            Modifier.size(32.dp).testTag(Tags.SQUARE).clip(CircleShape)
                .background(Brush.sweepGradient(listOf(Color(0xFFFF6B6B), Color(0xFFFFD93D), Color(0xFF6BCB77), Color(0xFF4D96FF), Color(0xFFC77DFF), Color(0xFFFF6B6B))))
                .then(if (custom) Modifier.border(2.dp, Ink.text, CircleShape) else Modifier)
                .clickable(role = Role.Button) { own = true }.semantics { contentDescription = "Your own colour"; this.selected = custom },
            contentAlignment = Alignment.Center,
        ) {
            Box(Modifier.size(18.dp).clip(CircleShape).background(if (custom) colorOf(selected) else Ink.bg), contentAlignment = Alignment.Center) {
                if (!custom) Icon(AppIcons.get("plus"), null, tint = Ink.text, modifier = Modifier.size(12.dp))
            }
        }
    }
    if (own) ColourPickerSheet(selected, { onPick(it); own = false }) { own = false }
}

@Composable
private fun Swatch(c: Color, on: Boolean, label: String, onClick: () -> Unit) {
    Box(
        Modifier.size(32.dp).testTag(Tags.SQUARE).clip(CircleShape)
            .then(if (on) Modifier.border(2.dp, Ink.text, CircleShape).padding(4.dp).clip(CircleShape) else Modifier)
            .background(c).clickable(role = Role.RadioButton, onClick = onClick).semantics { selected = on; contentDescription = label },
    )
}

private fun hsvOf(argb: Long): FloatArray {
    val out = FloatArray(3)
    android.graphics.Color.colorToHSV(argb.toInt(), out)
    return out
}

private fun argbOf(h: Float, s: Float, v: Float): Long = (android.graphics.Color.HSVToColor(floatArrayOf(h, s, v)).toLong() and 0xFFFFFFFFL)

/** Hue strip, a shade square and a hex box (R3-18). Very dark picks are lifted so text on them stays readable. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ColourPickerSheet(start: Long, onUse: (Long) -> Unit, onDismiss: () -> Unit) {
    val hsv0 = remember { hsvOf(start) }
    var h by remember { mutableFloatStateOf(hsv0[0]) }
    var s by remember { mutableFloatStateOf(hsv0[1]) }
    var v by remember { mutableFloatStateOf(hsv0[2].coerceAtLeast(0.35f)) }
    val argb = argbOf(h, s, v)
    var hex by remember { mutableStateOf(String.format("%06X", argb and 0xFFFFFF)) }
    fun fromHsv() { hex = String.format("%06X", argbOf(h, s, v) and 0xFFFFFF) }
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = Ink.surface, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.padding(horizontal = 20.dp).navigationBarsPadding().padding(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text("Your own colour", style = T.titleS, color = Ink.text)
            val hueColor = Color(argbOf(h, 1f, 1f))
            Canvas(
                Modifier.fillMaxWidth().height(180.dp).clip(RoundedCornerShape(18.dp)).testTag("shade")
                    .pointerInput(Unit) {
                        fun at(o: Offset) { s = (o.x / size.width).coerceIn(0f, 1f); v = (1f - o.y / size.height).coerceIn(0f, 1f); fromHsv() }
                        detectTapGestures { at(it) }
                    }
                    .pointerInput(Unit) {
                        detectDragGestures { ch, _ -> s = (ch.position.x / size.width).coerceIn(0f, 1f); v = (1f - ch.position.y / size.height).coerceIn(0f, 1f); fromHsv() }
                    },
            ) {
                drawRect(Brush.horizontalGradient(listOf(Color.White, hueColor)))
                drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color.Black)))
                val p = Offset(s * size.width, (1f - v) * size.height)
                drawCircle(Color.White, 12.dp.toPx(), p, style = Stroke(3.dp.toPx()))
            }
            val hues = (0..6).map { Color(argbOf(it * 60f % 360f, 1f, 1f)) }
            Canvas(
                Modifier.fillMaxWidth().height(28.dp).testTag("hue")
                    .pointerInput(Unit) { detectTapGestures { h = (it.x / size.width * 360f).coerceIn(0f, 359.9f); fromHsv() } }
                    .pointerInput(Unit) { detectDragGestures { ch, _ -> h = (ch.position.x / size.width * 360f).coerceIn(0f, 359.9f); fromHsv() } },
            ) {
                drawRoundRect(Brush.horizontalGradient(hues), cornerRadius = CornerRadius(size.height / 2))
                val x = h / 360f * size.width
                drawCircle(Color(argbOf(h, 1f, 1f)), size.height / 2, Offset(x, size.height / 2))
                drawCircle(Color.White, size.height / 2, Offset(x, size.height / 2), style = Stroke(3.dp.toPx()))
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(44.dp).testTag(Tags.SQUARE).clip(CircleShape).background(Color(argb)))
                Spacer(Modifier.width(14.dp))
                BasicTextField(
                    hex, { t ->
                        hex = t.uppercase().filter { it in "0123456789ABCDEF" }.take(6)
                        if (hex.length == 6) { val hv = hsvOf(0xFF000000L or hex.toLong(16)); h = hv[0]; s = hv[1]; v = hv[2] }
                    },
                    singleLine = true, textStyle = T.body.copy(color = Ink.text), cursorBrush = SolidColor(Ink.wealth),
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp).clip(RoundedCornerShape(14.dp)).background(Ink.bg).border(1.dp, Ink.outline, RoundedCornerShape(14.dp))
                        .padding(horizontal = 14.dp, vertical = 13.dp).semantics { contentDescription = "Hex colour" },
                    decorationBox = { inner -> Row { Text("# ", style = T.body, color = Ink.textMuted); inner() } },
                )
            }
            Text("Very dark shades are lifted a little so text and icons on them stay readable.", style = T.small, color = Ink.textMuted)
            ButtonPair("Cancel", onDismiss, "Use colour", { onUse(argbOf(h, s, v.coerceAtLeast(0.35f))) })
        }
    }
}
