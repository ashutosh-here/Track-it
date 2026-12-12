package app.trackit.ui.screen

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.trackit.core.format.Rupees
import app.trackit.core.model.BudgetMode
import app.trackit.core.model.CategoryKind
import app.trackit.core.model.Money
import app.trackit.core.model.Palette
import app.trackit.data.Bus
import app.trackit.data.CategoryEntity
import app.trackit.data.DuplicateName
import app.trackit.data.Repo
import app.trackit.data.TagEntity
import app.trackit.ui.component.BottomActions
import app.trackit.ui.component.CapsLabel
import app.trackit.ui.component.Chip
import app.trackit.ui.component.ChipFlow
import app.trackit.ui.component.ConfirmDialog
import app.trackit.ui.component.Divider
import app.trackit.ui.component.Dot
import app.trackit.ui.component.IndianGrouping
import app.trackit.ui.component.InkCard
import app.trackit.ui.component.InkField
import app.trackit.ui.component.PickerDialog
import app.trackit.ui.component.PrimaryButton
import app.trackit.ui.component.RoundIconButton
import app.trackit.ui.component.ScreenFrame
import app.trackit.ui.component.SecondaryButton
import app.trackit.ui.component.Segmented
import app.trackit.ui.component.TagPill
import app.trackit.ui.component.ToggleRow
import app.trackit.ui.component.TopBar
import app.trackit.ui.theme.Ink
import app.trackit.ui.theme.T
import app.trackit.ui.theme.TrackitIcons
import app.trackit.ui.theme.colorOf
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class CategoriesVm(repo: Repo) : ViewModel() {
    val state = combine(repo.observeCategories(), repo.observeTags()) { c, t -> c to t }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
}

@Composable
fun CategoriesRoute(vm: CategoriesVm, back: () -> Unit, go: (String) -> Unit) {
    val s by vm.state.collectAsStateWithLifecycle()
    s?.let { (c, t) -> CategoriesScreen(c, t, back, go) }
}

fun budgetLabel(c: CategoryEntity): String = when (c.budgetMode) {
    BudgetMode.FIXED -> "Fixed"
    BudgetMode.NONE -> "No budget"
    BudgetMode.AMOUNT -> c.budgetPaise?.let { Rupees.format(Money(it)) } ?: "No budget"
}

@Composable
fun CategoriesScreen(cats: List<CategoryEntity>, tags: List<TagEntity>, back: () -> Unit, go: (String) -> Unit) {
    ScreenFrame(top = {
        TopBar("Categories and tags", back) { RoundIconButton(TrackitIcons.Plus, "New category", { go(Routes.newItem("category")) }); Spacer(Modifier.width(12.dp)) }
    }) {
        for ((kind, title) in listOf(CategoryKind.SPEND to "Categories · monthly budget", CategoryKind.INCOME to "Income categories")) {
            val list = cats.filter { it.kind == kind }
            if (list.isEmpty()) continue
            CapsLabel(title, Modifier.padding(top = 4.dp))
            InkCard(padding = PaddingValues(0.dp)) {
                Column {
                    list.forEachIndexed { i, c ->
                        if (i > 0) Divider(Modifier.padding(start = 52.dp))
                        Row(
                            Modifier.fillMaxWidth().heightIn(min = 52.dp).clickable(role = Role.Button) { go(Routes.newItem("category", c.id)) }.padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(Modifier.size(24.dp).clip(RoundedCornerShape(8.dp)).background(colorOf(c.color).copy(alpha = 0.16f)), contentAlignment = Alignment.Center) { Dot(colorOf(c.color)) }
                            Spacer(Modifier.width(12.dp))
                            Text(c.name, style = T.body, color = Ink.text, modifier = Modifier.weight(1f))
                            if (kind == CategoryKind.SPEND) Text(budgetLabel(c), style = T.amountS, color = Ink.textMuted)
                            Spacer(Modifier.width(8.dp))
                            Icon(TrackitIcons.ChevronRight, null, tint = Ink.textMuted, modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }
        }
        CapsLabel("Tags", Modifier.padding(top = 8.dp))
        Text("Tags cut across categories. A grocery bill can be tagged Home and Flat at once.", style = T.label, color = Ink.textSecondary)
        ChipFlow {
            for (t in tags) Chip(t.name, true, { go(Routes.newItem("tag", t.id)) }, colorOf(t.color))
            Chip("+ New tag", false, { go(Routes.newItem("tag")) })
        }
        Spacer(Modifier.height(16.dp))
    }
}

data class ItemForm(
    val kind: String,
    val id: Long = 0,
    val name: String = "",
    val color: Long = Palette.choices[6],
    val suggestFor: Set<Long> = emptySet(),
    val catKind: CategoryKind = CategoryKind.SPEND,
    val budgetMode: BudgetMode = BudgetMode.NONE,
    val budget: String = "",
    val archived: Boolean = false,
    val sort: Int = 0,
    /** Icon from the bundled set (R2-20); blank picks one from the name. */
    val icon: String = "",
    val error: String? = null,
    val loaded: Boolean = true,
)

/** New or edit tag and category (CT-1, CT-5, CT-6, CT-7). */
class ItemVm(private val repo: Repo, private val bus: Bus, kind: String, id: Long) : ViewModel() {
    val form = MutableStateFlow(ItemForm(kind = if (kind == "tag") "tag" else "category", id = id, loaded = id == 0L, catKind = if (kind == "income") CategoryKind.INCOME else CategoryKind.SPEND))
    val categories = repo.observeCategories().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val done = MutableStateFlow(false)
    val inUse = MutableStateFlow(0)

    init {
        viewModelScope.launch {
            if (id == 0L) {
                val used = if (kind == "tag") repo.tags().map { it.color } else repo.categories().map { it.color }
                val free = Palette.choices.firstOrNull { it !in used } ?: Palette.choices[used.size % Palette.choices.size]
                form.update { it.copy(color = free) }
            } else if (kind == "tag") {
                val t = repo.tag(id) ?: run { done.value = true; return@launch }
                val sugg = repo.tagSuggestions().filter { it.tagId == id }.map { it.categoryId }.toSet()
                form.value = ItemForm("tag", id, t.name, t.color, sugg)
            } else {
                val c = repo.category(id) ?: run { done.value = true; return@launch }
                form.value = ItemForm(
                    "category", id, c.name, c.color, catKind = c.kind, budgetMode = c.budgetMode,
                    budget = c.budgetPaise?.let { Money(it).toBigDecimal().stripTrailingZeros().toPlainString() } ?: "",
                    archived = c.archived, sort = c.sort, icon = c.icon,
                )
                inUse.value = repo.categoryInUse(id)
            }
        }
    }

    fun setKind(k: String) = form.update { it.copy(kind = k, error = null) }
    fun setName(n: String) = form.update { it.copy(name = n, error = null) }
    fun setColor(c: Long) = form.update { it.copy(color = c) }
    fun setIcon(i: String) = form.update { it.copy(icon = i) }
    fun toggleSuggest(id: Long) = form.update { it.copy(suggestFor = if (id in it.suggestFor) it.suggestFor - id else it.suggestFor + id) }
    fun setCatKind(k: CategoryKind) = form.update { it.copy(catKind = k) }
    fun setBudgetMode(m: BudgetMode) = form.update { it.copy(budgetMode = m) }
    fun setBudget(b: String) = form.update { it.copy(budget = IndianGrouping.clean(b)) }
    fun setArchived(a: Boolean) = form.update { it.copy(archived = a) }

    fun save() {
        val f = form.value
        if (f.name.isBlank()) { form.update { it.copy(error = "Give it a name.") }; return }
        viewModelScope.launch {
            try {
                val id = if (f.kind == "tag") repo.saveTag(TagEntity(f.id, f.name, f.color), f.suggestFor)
                else {
                    val budget = if (f.budgetMode != BudgetMode.NONE) Money.parsePositive(f.budget)?.paise else null
                    if (f.budgetMode == BudgetMode.AMOUNT && budget == null) { form.update { it.copy(error = "Enter a monthly budget, or pick No budget.") }; return@launch }
                    repo.saveCategory(CategoryEntity(f.id, f.name, f.color, f.catKind, if (f.catKind == CategoryKind.INCOME) BudgetMode.NONE else f.budgetMode, budget, f.sort, f.archived, f.icon.ifBlank { app.trackit.core.categorise.CategoryLooks.guess(f.name).icon }))
                }
                if (f.id == 0L) bus.created.value = Bus.Created(f.kind, id)
                done.value = true
            } catch (e: DuplicateName) {
                form.update { it.copy(error = e.message) }
            }
        }
    }

    fun move(by: Int) {
        viewModelScope.launch {
            val list = repo.categories().filter { it.kind == form.value.catKind }.sortedWith(compareBy({ it.sort }, { it.name }))
            val i = list.indexOfFirst { it.id == form.value.id }
            val j = i + by
            if (i < 0 || j !in list.indices) return@launch
            val re = list.toMutableList().apply { add(j, removeAt(i)) }
            re.forEachIndexed { n, c -> repo.saveCategory(c.copy(sort = n + (if (c.kind == CategoryKind.INCOME) 100 else 0))) }
            form.update { it.copy(sort = re.indexOfFirst { c -> c.id == it.id }) }
        }
    }

    fun delete(moveTo: Long?) {
        viewModelScope.launch {
            val f = form.value
            if (f.kind == "tag") repo.deleteTag(f.id) else repo.deleteCategory(f.id, moveTo)
            done.value = true
        }
    }
}

@Composable
fun ItemRoute(vm: ItemVm, back: () -> Unit) {
    val f by vm.form.collectAsStateWithLifecycle()
    val cats by vm.categories.collectAsStateWithLifecycle()
    val done by vm.done.collectAsStateWithLifecycle()
    val inUse by vm.inUse.collectAsStateWithLifecycle()
    if (done) { androidx.compose.runtime.LaunchedEffect(Unit) { back() }; return }
    if (f.loaded) ItemScreen(f, cats, inUse, vm, back)
}

@Composable
fun ItemScreen(f: ItemForm, cats: List<CategoryEntity>, inUse: Int, vm: ItemVm, back: () -> Unit) {
    var confirm by remember { mutableStateOf(false) }
    var moveTo by remember { mutableStateOf(false) }
    val isTag = f.kind == "tag"
    val isMisc = !isTag && f.id != 0L && f.name == "Miscellaneous"
    val title = when { f.id == 0L -> if (isTag) "New tag" else "New category"; isTag -> "Edit tag"; else -> "Edit category" }
    ScreenFrame(
        top = { TopBar(title, back) },
        bottom = {
            BottomActions {
                if (f.id != 0L && !isMisc) Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    SecondaryButton("Delete", { if (!isTag && inUse > 0) moveTo = true else confirm = true }, Modifier.weight(1f))
                    PrimaryButton("Save", vm::save, Modifier.weight(1.4f), enabled = f.name.isNotBlank())
                } else if (f.id != 0L) PrimaryButton("Save", vm::save, enabled = f.name.isNotBlank())
                else PrimaryButton(if (isTag) "Create tag" else "Create category", vm::save, enabled = f.name.isNotBlank())
            }
        },
    ) {
        if (f.id == 0L) Segmented(listOf("Category", "Tag"), if (isTag) 1 else 0, { vm.setKind(if (it == 1) "tag" else "category") })
        Text("Name", style = T.label, color = Ink.textSecondary)
        InkField(f.name, vm::setName, if (isTag) "e.g. Flat" else "e.g. Pets")
        Text("Colour", style = T.body, color = Ink.textSecondary)
        app.trackit.ui.component.ColourRow(f.color, vm::setColor)
        if (isTag) {
            CapsLabel("Suggest it for")
            ChipFlow { for (c in cats.filter { it.kind == CategoryKind.SPEND }) Chip(c.name, c.id in f.suggestFor, { vm.toggleSuggest(c.id) }) }
            Text("You can still add it to anything.", style = T.small, color = Ink.textMuted)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Preview", style = T.label, color = Ink.textSecondary)
                TagPill(f.name.ifBlank { "Tag" }, colorOf(f.color))
            }
        } else {
            Text("Icon", style = T.body, color = Ink.textSecondary)
            val shownIcon = f.icon.ifBlank { app.trackit.core.categorise.CategoryLooks.guess(f.name).icon }
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                for (row in app.trackit.ui.theme.AppIcons.picker.chunked(7)) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (ic in row) {
                        val on = ic == shownIcon
                        Box(
                            Modifier.weight(1f).clip(RoundedCornerShape(12.dp))
                                .border(if (on) 2.dp else 0.dp, if (on) Ink.text else Ink.bg, RoundedCornerShape(12.dp))
                                .clickable(role = Role.RadioButton) { vm.setIcon(ic) }.semantics { selected = on; contentDescription = "Icon $ic" }.padding(3.dp),
                            contentAlignment = Alignment.Center,
                        ) { app.trackit.ui.component.CategoryIcon(ic, colorOf(f.color), 38.dp) }
                    }
                    repeat(7 - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
            if (isMisc) Text("Miscellaneous holds anything without a category, so it can't be deleted.", style = T.small, color = Ink.textMuted)
            Text("Kind", style = T.body, color = Ink.textSecondary)
            Segmented(listOf("Spending", "Income"), if (f.catKind == CategoryKind.SPEND) 0 else 1, { vm.setCatKind(if (it == 0) CategoryKind.SPEND else CategoryKind.INCOME) })
            if (f.catKind == CategoryKind.SPEND) {
                Text("Monthly budget", style = T.body, color = Ink.textSecondary)
                Segmented(listOf("Amount", "Fixed", "None"), when (f.budgetMode) { BudgetMode.AMOUNT -> 0; BudgetMode.FIXED -> 1; BudgetMode.NONE -> 2 },
                    { vm.setBudgetMode(listOf(BudgetMode.AMOUNT, BudgetMode.FIXED, BudgetMode.NONE)[it]) })
                when (f.budgetMode) {
                    BudgetMode.AMOUNT -> {
                        Text("A limit you try to stay under each month.", style = T.body, color = Ink.textSecondary)
                        InkField(f.budget, vm::setBudget, "₹ a month", keyboard = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                    }
                    BudgetMode.FIXED -> {
                        // R3-26: say what Fixed means in one line.
                        Text("Same amount every month, like rent. Enter that amount.", style = T.body, color = Ink.textSecondary)
                        InkField(f.budget, vm::setBudget, "₹ every month", keyboard = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                    }
                    BudgetMode.NONE -> {}
                }
            }
            if (f.id != 0L) {
                ToggleRow("Archived", "Hidden from pickers; past transactions keep it", f.archived, vm::setArchived)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    SecondaryButton("Move up", { vm.move(-1) }, Modifier.weight(1f))
                    SecondaryButton("Move down", { vm.move(1) }, Modifier.weight(1f))
                }
            }
        }
        f.error?.let { Text(it, style = T.label, color = Ink.warning) }
        Spacer(Modifier.height(16.dp))
    }
    if (confirm) ConfirmDialog(
        if (isTag) "Delete this tag?" else "Delete this category?",
        if (isTag) "It comes off every transaction that has it." else "Nothing uses it yet.",
        "Delete", { confirm = false; vm.delete(null) }, { confirm = false }, danger = true,
    )
    if (moveTo) PickerDialog(
        "Move its $inUse transactions to",
        cats.filter { it.id != f.id && it.kind == f.catKind },
        { it.name },
        { moveTo = false; vm.delete(it.id) },
        { moveTo = false },
    )
}
