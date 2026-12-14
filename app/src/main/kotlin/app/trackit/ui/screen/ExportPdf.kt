package app.trackit.ui.screen

import android.content.Context
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.trackit.core.export.Statement
import app.trackit.core.export.StatementLine
import app.trackit.core.export.StatementOptions
import app.trackit.core.export.StatementText
import app.trackit.core.model.Money
import app.trackit.core.period.Period
import app.trackit.data.Bus
import app.trackit.data.Repo
import app.trackit.data.emergencySources
import app.trackit.data.wealthItems
import app.trackit.export.PdfWriter
import app.trackit.ui.component.BottomActions
import app.trackit.ui.component.CapsLabel
import app.trackit.ui.component.Chip
import app.trackit.ui.component.ChipFlow
import app.trackit.ui.component.PeriodChips
import app.trackit.ui.component.PrimaryButton
import app.trackit.ui.component.ScreenFrame
import app.trackit.ui.component.SecondaryButton
import app.trackit.ui.component.ToggleRow
import app.trackit.ui.component.TopBar
import app.trackit.ui.theme.Ink
import app.trackit.ui.theme.T
import app.trackit.ui.theme.colorOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalDate

data class ExportState(
    val period: Period,
    val today: LocalDate,
    val categories: List<Triple<Long, String, Color>>,
    val tags: List<Triple<Long, String, Color>>,
    val pickedCategories: Set<Long>,
    val pickedTags: Set<Long>,
    val expenses: Boolean,
    val income: Boolean,
    val moves: Boolean,
    val text: StatementText,
    val fileName: String,
    /** R7-18: spends, wealth or both. */
    val scope: app.trackit.core.export.ExportScope = app.trackit.core.export.ExportScope.SPENDS,
    /** R7-19: the wealth pages, when the scope has wealth. */
    val wealth: app.trackit.core.export.WealthText? = null,
    val periodLabel: String = "",
)

/** EX-2: a statement for a chosen range, narrowed by category or tag, saved or shared as a PDF. */
@OptIn(ExperimentalCoroutinesApi::class)
class ExportVm(private val repo: Repo, private val bus: Bus) : ViewModel() {
    private val clock = repo.clock
    private data class Ui(
        val period: Period = Period.ThisMonth, val cats: Set<Long> = emptySet(), val tags: Set<Long> = emptySet(),
        val expenses: Boolean = true, val income: Boolean = true, val moves: Boolean = false,
        val scope: app.trackit.core.export.ExportScope = app.trackit.core.export.ExportScope.SPENDS,
    )
    private val ui = MutableStateFlow(Ui())
    private val lookups = combine(repo.observeCategories(), repo.observeTags(), repo.observeAccounts()) { c, t, a -> Lookups.of(c, t, a) }
    private val txns = ui.flatMapLatest { val r = it.period.range(clock.today()); repo.observeRange(r.from, r.to) }
    private val investIds = repo.observeRecurring().map { l -> l.filter { it.rule.kind == app.trackit.data.RecurringKind.INVESTMENT }.map { it.rule.id }.toSet() }
    /** R7-19: everything held, worded for the PDF; rebuilt when holdings, values or accounts change. */
    private val wealth = combine(repo.observeHoldings(), repo.observeHoldingValues(), repo.observeAccounts()) { _, _, _ -> Unit }
        .mapLatest { withContext(Dispatchers.IO) { buildWealth() } }

    private suspend fun buildWealth(): app.trackit.core.export.WealthText = app.trackit.export.WealthExport.text(repo)

    val state: StateFlow<ExportState?> = combine(ui, txns, lookups, investIds, wealth) { u, list, lk, inv, w ->
        val today = clock.today()
        val range = u.period.range(today)
        val lines = list.map { t ->
            val e = t.txn
            StatementLine(
                at = clock.dateTime(e.atMillis), type = e.type, payee = e.payee,
                account = listOfNotNull(lk.accountLabel(e.accountId), lk.accountLabel(e.toAccountId)).joinToString(" to "),
                category = e.categoryId?.let { lk.categories[it]?.name }, categoryId = e.categoryId,
                tags = t.tags.map { it.name }, tagIds = t.tags.map { it.id }.toSet(), note = e.note, amount = Money(e.amountPaise),
                invest = e.recurringId != null && e.recurringId in inv,
            )
        }
        val names = u.cats.mapNotNull { lk.categories[it]?.name } + u.tags.mapNotNull { lk.tags[it]?.name?.let { n -> "#$n" } }
        val st = Statement.build(lines, StatementOptions(range, u.cats, u.tags, includeIncome = u.income, includeExpenses = u.expenses, includeMoves = u.moves), names)
        val usedCats = list.mapNotNull { it.txn.categoryId }.toSet()
        val usedTags = list.flatMap { t -> t.tags.map { it.id } }.toSet()
        ExportState(
            u.period, today,
            lk.categories.values.filter { it.id in usedCats || it.id in u.cats }.sortedBy { it.name.lowercase() }.map { Triple(it.id, it.name, colorOf(it.color)) },
            lk.tags.values.filter { it.id in usedTags || it.id in u.tags }.sortedBy { it.name.lowercase() }.map { Triple(it.id, it.name, colorOf(it.color)) },
            u.cats, u.tags, u.expenses, u.income, u.moves,
            StatementText.of(st),
            when (u.scope) {
                app.trackit.core.export.ExportScope.SPENDS -> "Track-it spends ${range.from} to ${range.to}.pdf"
                app.trackit.core.export.ExportScope.WEALTH -> "Track-it wealth $today.pdf"
                app.trackit.core.export.ExportScope.BOTH -> "Track-it ${range.from} to ${range.to} with wealth.pdf"
            },
            u.scope, if (u.scope.wealth) w else null, range.label(),
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun period(p: Period) = ui.update { it.copy(period = p) }
    fun scope(x: app.trackit.core.export.ExportScope) = ui.update { it.copy(scope = x) }
    fun category(id: Long) = ui.update { it.copy(cats = if (id in it.cats) it.cats - id else it.cats + id) }
    fun tag(id: Long) = ui.update { it.copy(tags = if (id in it.tags) it.tags - id else it.tags + id) }
    fun allCategories() = ui.update { it.copy(cats = emptySet(), tags = emptySet()) }
    fun expenses(on: Boolean) = ui.update { it.copy(expenses = on) }
    fun income(on: Boolean) = ui.update { it.copy(income = on) }
    fun moves(on: Boolean) = ui.update { it.copy(moves = on) }

    /** Writes the PDF to a place the user picked (Save PDF). */
    fun save(ctx: Context, uri: android.net.Uri) {
        val s = state.value ?: return
        viewModelScope.launch {
            val pages = withContext(Dispatchers.IO) { ctx.contentResolver.openOutputStream(uri)?.use { PdfWriter.write(s.text.takeIf { s.scope.spends }, s.wealth, it) } }
            bus.say(if (pages == null) "Could not save the PDF." else "PDF saved, $pages ${if (pages == 1) "page" else "pages"}.")
        }
    }

    /** R7-18, R7-20: the chosen part as CSV files with a README, zipped, saved where the user picked. */
    fun csv(ctx: Context, uri: android.net.Uri) {
        val s = state.value ?: return
        viewModelScope.launch {
            val n = withContext(Dispatchers.IO) {
                runCatching {
                    val range = s.period.range(clock.today())
                    val files = app.trackit.export.CsvExport.build(repo, s.scope, range, s.periodLabel)
                    ctx.contentResolver.openOutputStream(uri)?.use { it.write(app.trackit.export.CsvExport.zip(files)) } ?: error("no stream")
                    files.size
                }.getOrNull()
            }
            bus.say(if (n == null) "Could not save the CSV zip there." else "Saved a zip with ${n - 1} CSV ${if (n - 1 == 1) "file" else "files"} and a README.")
        }
    }

    fun csvName(): String = state.value?.let { s ->
        "Track-it ${s.scope.label.lowercase().replace(" ", "-")} ${s.today}.zip"
    } ?: "Track-it export.zip"

    /** Writes the PDF to the app's own cache and opens the share sheet (Share). */
    fun share(ctx: Context) {
        val s = state.value ?: return
        viewModelScope.launch {
            val f = withContext(Dispatchers.IO) {
                val dir = File(ctx.cacheDir, "exports").apply { mkdirs() }
                dir.listFiles()?.forEach { it.delete() }
                File(dir, s.fileName).also { file -> file.outputStream().use { PdfWriter.write(s.text.takeIf { s.scope.spends }, s.wealth, it) } }
            }
            val uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".files", f)
            val send = Intent(Intent.ACTION_SEND).setType("application/pdf").putExtra(Intent.EXTRA_STREAM, uri)
                .putExtra(Intent.EXTRA_SUBJECT, s.fileName.removeSuffix(".pdf")).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            ctx.startActivity(Intent.createChooser(send, "Share statement").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }
}

@Composable
fun ExportPdfRoute(vm: ExportVm, back: () -> Unit) {
    val s by vm.state.collectAsStateWithLifecycle()
    val ctx = LocalContext.current
    val saver = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri -> uri?.let { vm.save(ctx, it) } }
    val csvZip = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri -> uri?.let { vm.csv(ctx, it) } }
    val st = s ?: return
    ScreenFrame(
        top = { TopBar("Export", back) },
        bottom = {
            BottomActions {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    SecondaryButton("Share", { vm.share(ctx) }, Modifier.weight(1f))
                    PrimaryButton("Save PDF", { saver.launch(st.fileName) }, Modifier.weight(1f))
                }
            }
        },
    ) {
        // R7-18: what goes in.
        val scopes = app.trackit.core.export.ExportScope.entries
        app.trackit.ui.component.Segmented(listOf("Spends", "Wealth", "Both"), scopes.indexOf(st.scope), { vm.scope(scopes[it]) }, Modifier.testTag("export_scope"))
        if (st.scope.spends) {
            PeriodChips(st.period, st.today, vm::period)
            CapsLabel("Only these")
            ChipFlow {
                Chip("All categories", st.pickedCategories.isEmpty() && st.pickedTags.isEmpty(), vm::allCategories)
                for ((id, name, color) in st.categories) Chip(name, id in st.pickedCategories, { vm.category(id) }, color)
            }
            if (st.tags.isNotEmpty()) ChipFlow { for ((id, name, color) in st.tags) Chip("#$name", id in st.pickedTags, { vm.tag(id) }, color) }
            ToggleRow("Expenses and refunds", null, st.expenses, vm::expenses)
            ToggleRow("Income", null, st.income, vm::income)
            ToggleRow("Transfers and card bills", "Listed apart, never in totals", st.moves, vm::moves)
            Preview(st.text)
        }
        st.wealth?.let { WealthPreview(it) }
        Text(
            "The CSV zip holds " + when (st.scope) {
                app.trackit.core.export.ExportScope.SPENDS -> "transactions and repeating items"
                app.trackit.core.export.ExportScope.WEALTH -> "holdings, accounts and repeating investments"
                app.trackit.core.export.ExportScope.BOTH -> "transactions, holdings, accounts and repeating items"
            } + ", with a README that explains every column.",
            style = T.small, color = Ink.textMuted, modifier = Modifier.testTag("export_csv_note"),
        )
        app.trackit.ui.component.LinkButton("Save as CSV zip", { csvZip.launch(vm.csvName()) }, Modifier.testTag("export_csv"))
    }
}

/** R7-19: a small picture of the wealth page: totals, each type's share and how quickly it can be taken out. */
@Composable
private fun WealthPreview(w: app.trackit.core.export.WealthText) {
    val paper = Color(0xFFF7F3EC); val ink = Color(0xFF1C1916); val grey = Color(0xFF6B6358)
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(paper).padding(16.dp).testTag("export_wealth_preview"),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(w.title, style = T.titleS, color = ink)
        Text(w.subtitle, style = T.small, color = grey)
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            for ((label, value) in w.totals) Column(Modifier.weight(1f)) {
                Text(label, style = T.small, color = grey, maxLines = 1)
                Text(value, style = T.amountS, color = ink, maxLines = 1)
            }
        }
        for (x in w.types.take(4)) Row {
            Text(x.label, style = T.small, color = ink, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(x.share, style = T.small, color = grey, modifier = Modifier.padding(end = 10.dp))
            Text(x.amount, style = T.small, color = ink)
        }
        if (w.reach.isNotEmpty()) Text(w.reach.joinToString(" · ") { "${it.label} ${it.share}" }, style = T.small, color = grey)
        Text(w.footer.substringBefore("."), style = T.small, color = grey)
    }
}

/** A small picture of the first page, so the user sees what the PDF will hold. */
@Composable
private fun Preview(t: StatementText) {
    val paper = Color(0xFFF7F3EC); val ink = Color(0xFF1C1916); val grey = Color(0xFF6B6358)
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(paper).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(t.title, style = T.titleS, color = ink)
        Text(t.subtitle + (t.filters?.let { " · $it" } ?: ""), style = T.small, color = grey)
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            for ((label, value) in t.totals) Column(Modifier.weight(1f)) {
                Text(label, style = T.small, color = grey)
                Text(value, style = T.amountS, color = ink)
            }
        }
        for ((name, count, amount) in t.categories.take(3)) Row {
            Text(name, style = T.small, color = ink, modifier = Modifier.weight(1f))
            Text(count, style = T.small, color = grey, modifier = Modifier.padding(end = 10.dp))
            Text(amount, style = T.small, color = ink)
        }
        for (r in t.rows.take(3)) Row {
            Column(Modifier.weight(1f)) {
                Text(r.date, style = T.small, color = grey)
                Text(
                    listOf(r.payee, r.categoryAndTags, r.account).joinToString(" · ") + (if (r.note.isNotBlank()) " · \"${r.note}\"" else ""),
                    style = T.small, color = ink, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
            Text(r.amount, style = T.small, color = ink, modifier = Modifier.padding(start = 8.dp))
        }
        Text(t.footer.substringBefore("."), style = T.small, color = grey)
    }
}
