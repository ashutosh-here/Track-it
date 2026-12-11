package app.trackit.ui.component

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import app.trackit.ui.theme.Ink
import app.trackit.ui.theme.T

/** Shows 1234567.5 as 12,34,567.5 while the user types (P-5). */
object IndianGrouping : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        val s = text.text
        val dot = s.indexOf('.').let { if (it < 0) s.length else it }
        val n = dot
        val commaBefore = HashSet<Int>()
        if (n > 3) { var p = n - 3; while (p > 0) { commaBefore += p; p -= 2 } }
        val sb = StringBuilder()
        val o2t = IntArray(s.length + 1)
        val t2o = ArrayList<Int>(s.length + 8)
        for (i in s.indices) {
            if (i in commaBefore) { sb.append(','); t2o.add(i) }
            o2t[i] = sb.length
            sb.append(s[i]); t2o.add(i)
        }
        o2t[s.length] = sb.length
        t2o.add(s.length)
        return TransformedText(AnnotatedString(sb.toString()), object : OffsetMapping {
            override fun originalToTransformed(offset: Int) = o2t[offset.coerceIn(0, s.length)]
            override fun transformedToOriginal(offset: Int) = t2o[offset.coerceIn(0, t2o.size - 1)]
        })
    }

    /** Keeps only what can be an amount: digits and one dot with at most two decimals. */
    fun clean(input: String): String {
        val sb = StringBuilder(); var dot = false; var decimals = 0
        for (c in input) {
            when {
                c.isDigit() -> { if (dot) { if (decimals < 2) { sb.append(c); decimals++ } } else if (sb.length < 11) sb.append(c) }
                c == '.' && !dot -> { dot = true; sb.append(if (sb.isEmpty()) "0." else ".") }
            }
        }
        val all = sb.toString()
        val intPart = all.substringBefore('.').trimStart('0')
        val rest = if ('.' in all) "." + all.substringAfter('.') else ""
        return if (intPart.isEmpty() && rest.isNotEmpty()) "0$rest" else intPart + rest
    }
}

/** A simple list picker in a dialog. */
@Composable
fun <T> PickerDialog(title: String, options: List<T>, label: (T) -> String, onPick: (T) -> Unit, onDismiss: () -> Unit, extra: (@Composable () -> Unit)? = null) {
    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Ink.surfaceRaised).padding(vertical = 12.dp)
                .heightIn(max = 520.dp),
        ) {
            Text(title, style = T.bar, color = Ink.text, modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp))
            Column(Modifier.verticalScroll(rememberScrollState())) {
                for (o in options) {
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(role = Role.Button) { onPick(o) }.padding(horizontal = 20.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) { Text(label(o), style = T.body, color = Ink.text) }
                }
                extra?.invoke()
            }
        }
    }
}

@Composable
fun ConfirmDialog(title: String, text: String, confirm: String, onConfirm: () -> Unit, onDismiss: () -> Unit, danger: Boolean = false) {
    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Ink.surfaceRaised).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(title, style = T.bar, color = Ink.text)
            Text(text, style = T.body, color = Ink.textSecondary)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                SecondaryButton("Cancel", onDismiss, Modifier.weight(1f))
                PrimaryButton(confirm, onConfirm, Modifier.weight(1f), color = if (danger) Ink.warning else Ink.wealth, textColor = Ink.bg)
            }
        }
    }
}
