package app.trackit.ui.component

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.trackit.core.format.Rupees
import app.trackit.core.model.Money
import app.trackit.core.model.TxnType
import app.trackit.ui.theme.Ink
import app.trackit.ui.theme.T
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/** A full-height screen with system-bar padding, optional bottom content and a scrolling body. */
@Composable
fun ScreenFrame(
    top: @Composable () -> Unit = {},
    bottom: @Composable () -> Unit = {},
    scroll: Boolean = true,
    scrollState: androidx.compose.foundation.ScrollState? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(Modifier.fillMaxSize().background(Ink.bg).statusBarsPadding().imePadding()) {
        top()
        val sc = scrollState ?: rememberScrollState()
        Column(
            Modifier.weight(1f).fillMaxWidth().then(if (scroll) Modifier.verticalScroll(sc) else Modifier)
                .padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            content = content,
        )
        bottom()
    }
}

/** The area under a form for its main button(s). */
@Composable
fun BottomActions(content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp), content = content)
}

/** What a list row shows for one transaction. */
data class TxnRowData(
    val id: Long,
    val title: String,
    val subtitle: String,
    val amount: Money,
    val type: TxnType,
    val color: Color,
    val tags: List<Pair<String, Color>>,
    val icon: String = "",
)

@Composable
fun TxnRow(d: TxnRowData, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable(role = Role.Button, onClick = onClick).padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (d.icon.isNotBlank()) CategoryIcon(d.icon, d.color, 44.dp) else LetterAvatar(d.title, d.color)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(d.title, style = T.bodyM.copy(fontSize = T.body.fontSize), color = Ink.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(d.subtitle, style = T.label, color = Ink.textMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (d.tags.isNotEmpty()) Row(Modifier.padding(top = 3.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) { for ((n, c) in d.tags.take(3)) TagPill(n, c) }
        }
        Spacer(Modifier.width(8.dp))
        val (sign, color) = when (d.type) {
            TxnType.INCOME, TxnType.REFUND -> "+" to Ink.wealth
            TxnType.TRANSFER, TxnType.CARD_PAYMENT -> "" to Ink.textSecondary
            TxnType.EXPENSE -> "" to Ink.text
        }
        Text(moneyText(d.amount, LocalHide.current.hideTxns, sign), style = T.amount, color = color)
    }
}

@Composable
fun EmptyNote(text: String, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().padding(vertical = 24.dp), contentAlignment = Alignment.Center) {
        Text(text, style = T.body, color = Ink.textMuted)
    }
}

object Fmt {
    private val time = DateTimeFormatter.ofPattern("h:mm a", Locale.ENGLISH)
    private val dayMonth = DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH)
    private val dayMonthYear = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH)
    private val weekday = DateTimeFormatter.ofPattern("EEEE, d MMM", Locale.ENGLISH)
    private val month = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.ENGLISH)
    private val monthOnly = DateTimeFormatter.ofPattern("MMMM", Locale.ENGLISH)

    fun time(t: LocalDateTime): String = time.format(t).replace("am", "AM").replace("pm", "PM")
    fun weekday(d: LocalDate): String = weekday.format(d)
    fun month(m: java.time.YearMonth): String = month.format(m)
    fun monthName(m: java.time.YearMonth): String = monthOnly.format(m)
    fun date(d: LocalDate, today: LocalDate): String = when {
        d == today -> "Today"
        d == today.minusDays(1) -> "Yesterday"
        d.year == today.year -> dayMonth.format(d)
        else -> dayMonthYear.format(d)
    }
    fun dateTime(t: LocalDateTime, today: LocalDate): String = date(t.toLocalDate(), today) + ", " + time(t)
    fun dayLabel(d: LocalDate, today: LocalDate): String = date(d, today)
    fun short(d: LocalDate): String = dayMonth.format(d)
    fun long(d: LocalDate): String = dayMonthYear.format(d)
    private val longDate = DateTimeFormatter.ofPattern("EEE, d MMM yyyy", Locale.ENGLISH)
    /** "Mon, 1 Dec 2026". */
    fun longDate(d: LocalDate): String = longDate.format(d)
}
