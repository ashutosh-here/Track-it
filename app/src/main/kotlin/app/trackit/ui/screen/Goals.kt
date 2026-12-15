package app.trackit.ui.screen

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.trackit.core.format.Rupees
import app.trackit.core.goals.GoalMath
import app.trackit.core.model.Money
import app.trackit.core.recurring.DayRule
import app.trackit.core.recurring.Every
import app.trackit.data.GoalEntity
import app.trackit.data.GoalPlace
import app.trackit.data.GoalView
import app.trackit.data.HideState
import app.trackit.data.Repo
import app.trackit.data.addGoal
import app.trackit.data.addToGoal
import app.trackit.data.deleteGoal
import app.trackit.data.goalPlaces
import app.trackit.data.goals
import app.trackit.data.observeGoalSteps
import app.trackit.data.observeGoals
import app.trackit.data.observeHide
import app.trackit.data.remindDayOf
import app.trackit.data.updateGoal
import app.trackit.data.goalAlertOn
import app.trackit.data.setGoalAlert
import app.trackit.ui.component.Bar
import app.trackit.ui.component.Bar3
import app.trackit.ui.component.Caption
import app.trackit.ui.component.Chev
import app.trackit.ui.component.ConfirmDialog
import app.trackit.ui.component.DatePick
import app.trackit.ui.component.FitText
import app.trackit.ui.component.Hairline
import app.trackit.ui.component.InkField
import app.trackit.ui.component.PickedLine
import app.trackit.ui.component.PickerDialog
import app.trackit.ui.component.PrimaryButton
import app.trackit.ui.component.Row3
import app.trackit.ui.component.RowsCard
import app.trackit.ui.component.ScreenFrame
import app.trackit.ui.component.SecondaryButton
import app.trackit.ui.component.Segmented
import app.trackit.ui.component.TapBar
import app.trackit.ui.component.TapBars
import app.trackit.ui.component.Tile
import app.trackit.ui.component.moneyText
import app.trackit.ui.theme.Ink
import app.trackit.ui.theme.T
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

// ---------------- Goals (R10-6 .. R10-11) ----------------
// A goal sets aside part of money already held. It is an earmark inside a bank account, cash or a holding, never a
// separate pot, so net worth is the same with or without goals, and deleting a goal moves no money.

private val goalMonth = DateTimeFormatter.ofPattern("MMM", Locale.ENGLISH)
private val goalMonthYear = DateTimeFormatter.ofPattern("MMM yyyy", Locale.ENGLISH)
private val goalDay = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH)

private val goalTints = listOf(Color(0xFF8FBF9F), Color(0xFF7FA7F5), Color(0xFFE6B450), Color(0xFFC792EA), Color(0xFF6CC5C9), Color(0xFFFF8A65))
fun goalTint(i: Int): Color = goalTints[((i % goalTints.size) + goalTints.size) % goalTints.size]

data class GoalsState(val today: LocalDate, val goals: List<GoalView>, val hide: HideState) {
    val saved: Money get() = Money(goals.sumOf { it.saved.paise })
}

@OptIn(ExperimentalCoroutinesApi::class)
class GoalsVm(val repo: Repo) : ViewModel() {
    val state: StateFlow<GoalsState?> = combine(
        repo.observeGoals(), repo.observeGoalSteps(), repo.observeAccounts(), repo.observeHoldingValues(), repo.observeHide(),
    ) { _, _, _, _, h -> h }.mapLatest { h -> GoalsState(repo.clock.today(), repo.goals(), h) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
}

/** What a goal says in one line: saved of target, and the gap or surplus (R10-8a, R10-10). */
fun goalSub(v: GoalView, hidden: Boolean): String {
    val l = v.line
    val head = "${l.percent}% · " + moneyText(v.saved, hidden) + " of " + moneyText(Money(v.goal.targetPaise), hidden)
    return head + " · " + when {
        l.reached && l.gap.paise > 0 -> moneyText(l.gap, hidden) + " more than needed"
        l.reached -> "reached"
        else -> moneyText(l.left, hidden) + " to go"
    }
}

/** One goal in a list: its name, a progress bar, saved of target and what is left. */
@Composable
fun GoalRow(v: GoalView, i: Int, hidden: Boolean, onClick: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable(role = Role.Button, onClick = onClick).padding(vertical = 10.dp).testTag("goal_row_${v.id}"),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(Modifier.size(10.dp).clip(CircleShape).background(goalTint(i)))
            Text(v.goal.name, style = T.body, color = Ink.text, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("${v.line.share}% of goals", style = T.small, color = Ink.textMuted, maxLines = 1)
            Chev()
        }
        Bar(v.line.percent.coerceIn(0, 100) / 100.0, if (v.line.reached) Ink.wealth else goalTint(i))
        Text(goalSub(v, hidden), style = T.label, color = if (v.line.reached) Ink.wealth else Ink.textSecondary, maxLines = 2, modifier = Modifier.testTag("goal_sub_${v.id}"))
    }
}

/** R10-10: the Goals section on Wealth. */
@Composable
fun GoalsSection(goals: List<GoalView>, hidden: Boolean, go: (String) -> Unit) {
    Caption("Goals", if (goals.isEmpty()) "+ New goal" else "See all", onLink = { go(if (goals.isEmpty()) Routes.goalEdit() else Routes.GOALS) })
    RowsCard(Modifier.testTag("wealth_goals")) {
        if (goals.isEmpty()) {
            Row3(
                "Save up for something", "Set aside part of what you already have for a PS5, a trip or trading money",
                lead = { Tile("plus", Ink.wealth) }, onClick = { go(Routes.goalEdit()) },
            )
        } else {
            for ((i, v) in goals.withIndex()) {
                if (i > 0) Hairline()
                GoalRow(v, i, hidden) { go(Routes.goal(v.id)) }
            }
            Hairline()
            Row3("New goal", null, lead = { Tile("plus", Ink.wealth) }, onClick = { go(Routes.goalEdit()) })
        }
    }
}

@Composable
fun GoalsRoute(vm: GoalsVm, go: (String) -> Unit, back: () -> Unit) {
    val s by vm.state.collectAsStateWithLifecycle()
    s?.let { GoalsScreen(it, go, back) }
}

@Composable
fun GoalsScreen(s: GoalsState, go: (String) -> Unit, back: () -> Unit) {
    val hidden = s.hide.hideWealth
    var picked by remember { mutableStateOf<String?>(null) }
    ScreenFrame(top = { Bar3("Goals", back, "Money you are setting aside, inside what you already hold") }) {
        if (s.goals.isEmpty()) {
            app.trackit.ui.component.EmptyNote("No goals yet. A goal sets aside part of what you already have, so your net worth stays the same.")
            PrimaryButton("New goal", { go(Routes.goalEdit()) }, Modifier.fillMaxWidth().testTag("goal_new"))
            return@ScreenFrame
        }
        RowsCard(Modifier.testTag("goals_share")) {
            Column(Modifier.fillMaxWidth().padding(vertical = 14.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                val slices = s.goals.mapIndexed { i, v -> DonutSlice(v.id.toString(), v.goal.name, if (v.saved.paise > 0) v.saved else Money(1), goalTint(i)) }
                val p = s.goals.firstOrNull { it.id.toString() == picked }
                Donut(
                    slices, picked, { sl -> picked = if (picked == sl.key) null else sl.key },
                    center = p?.let { "${it.line.share}%" } ?: moneyText(s.saved, hidden), under = p?.goal?.name ?: "set aside",
                    tag = "goals_donut", onClear = { picked = null },
                )
                Text("Set aside across ${s.goals.size} ${if (s.goals.size == 1) "goal" else "goals"}. It stays inside your accounts and holdings.", style = T.small, color = Ink.textMuted)
            }
        }
        Caption("All goals")
        RowsCard(Modifier.testTag("goals_list")) {
            for ((i, v) in s.goals.withIndex()) {
                if (i > 0) Hairline()
                GoalRow(v, i, hidden) { go(Routes.goal(v.id)) }
            }
        }
        PrimaryButton("New goal", { go(Routes.goalEdit()) }, Modifier.fillMaxWidth().testTag("goal_new"))
    }
}

// ---------------- One goal ----------------

data class GoalState(val today: LocalDate, val view: GoalView?, val index: Int, val hide: HideState)

@OptIn(ExperimentalCoroutinesApi::class)
class GoalVm(val repo: Repo, val id: Long, val ctx: Context) : ViewModel() {
    val state: StateFlow<GoalState?> = combine(
        repo.observeGoals(), repo.observeGoalSteps(), repo.observeAccounts(), repo.observeHoldingValues(), repo.observeHide(),
    ) { _, _, _, _, h -> h }.mapLatest { h ->
        val all = repo.goals()
        val i = all.indexOfFirst { it.id == id }
        GoalState(repo.clock.today(), all.getOrNull(i), i, h)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private fun told() = viewModelScope.launch { app.trackit.sms.Notifier.goals(ctx, repo) }
    fun add(amount: Money) = viewModelScope.launch { repo.addToGoal(id, amount); told() }
    fun remind(on: Boolean, day: Int?) = viewModelScope.launch {
        val v = state.value?.view ?: return@launch
        repo.updateGoal(v.goal.copy(remind = on, remindDay = day ?: v.goal.remindDay), null)
    }
    fun delete(done: () -> Unit) = viewModelScope.launch { repo.deleteGoal(id); done() }
}

@Composable
fun GoalRoute(vm: GoalVm, go: (String) -> Unit, back: () -> Unit) {
    val s by vm.state.collectAsStateWithLifecycle()
    val st = s ?: return
    if (st.view == null) {
        ScreenFrame(top = { Bar3("Goal", back) }) { app.trackit.ui.component.EmptyNote("This goal was deleted.") }
        return
    }
    GoalScreen(st, go, back, vm::add, vm::remind) { vm.delete(back) }
}

@Composable
fun GoalScreen(
    s: GoalState, go: (String) -> Unit, back: () -> Unit, add: (Money) -> Unit, remind: (Boolean, Int?) -> Unit, delete: () -> Unit,
) {
    val v = s.view ?: return
    val g = v.goal
    val l = v.line
    val hidden = s.hide.hideWealth
    fun m(x: Money) = moneyText(x, hidden)
    val tint = if (l.reached) Ink.wealth else goalTint(s.index)
    val fin = l.finish
    var adding by remember { mutableStateOf(false) }
    var dayPick by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    var month by remember { mutableStateOf<String?>(null) }
    ScreenFrame(top = { Bar3(g.name, back, "A goal inside money you already have") }) {
        RowsCard(Modifier.testTag("goal_top")) {
            Column(Modifier.padding(vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Set aside", style = T.label, color = Ink.textSecondary)
                FitText(m(v.saved), T.amountXL, Ink.text, Modifier.fillMaxWidth(), tag = "goal_saved")
                Bar(l.percent.coerceIn(0, 100) / 100.0, tint, height = 10.dp)
                Text("${l.percent}% of ${m(Money(g.targetPaise))}", style = T.label, color = Ink.textSecondary, modifier = Modifier.testTag("goal_target_line"))
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(tint.copy(alpha = 0.14f)).padding(horizontal = 12.dp, vertical = 10.dp).testTag("goal_left"),
                ) {
                    Text(
                        when {
                            l.reached && l.gap.paise > 0 -> "Reached, with ${m(l.gap)} more than you need. You can spend it now."
                            l.reached -> "Reached. You can spend it now."
                            else -> "${m(l.left)} to go"
                        },
                        style = T.labelM, color = tint,
                    )
                }
                Text(
                    when {
                        l.reached -> "Done"
                        fin != null -> "At this pace you reach it in ${fin.format(goalMonthYear)}" +
                            (g.targetDate?.let { d -> if (l.onTime == false) ", after your date of ${LocalDate.parse(d).format(goalDay)}" else ", in time for ${LocalDate.parse(d).format(goalDay)}" } ?: "")
                        g.targetDate != null -> "Wanted by ${LocalDate.parse(g.targetDate).format(goalDay)}. Add a repeating amount to see when you'll reach it."
                        else -> "Add a repeating amount to see when you'll reach it."
                    },
                    style = T.small, color = if (l.onTime == false) Ink.warning else Ink.textMuted, modifier = Modifier.testTag("goal_finish"),
                )
            }
        }
        // R10-8b: how the amount set aside has grown, month by month.
        val prog = GoalMath.progress(v.steps.map { LocalDate.parse(it.date) to Money(it.amountPaise) })
        val byMonth = prog.groupBy { YearMonth.from(it.first) }.toSortedMap().map { (ym, l2) -> ym to l2.last().second }
        if (byMonth.isNotEmpty()) {
            Caption("Progress")
            RowsCard(Modifier.testTag("goal_chart")) {
                Column(Modifier.padding(vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    TapBars(
                        byMonth.map { (ym, x) -> TapBar(ym.atDay(1).format(goalMonth), x, ym.toString()) }, month,
                        { b -> month = if (month == b.key) null else b.key }, hidden, tint, line = Money(g.targetPaise), tag = "goal_bars",
                    )
                    byMonth.firstOrNull { it.first.toString() == month }?.let { (ym, x) ->
                        PickedLine("End of " + ym.atDay(1).format(goalMonthYear), m(x), "${GoalMath.percent(x, Money(g.targetPaise))}% of the target", onClear = { month = null })
                    } ?: Text("Set aside at each month end. The dashed line is the target.", style = T.small, color = Ink.textMuted)
                }
            }
        }
        Caption("Details")
        RowsCard(Modifier.testTag("goal_details")) {
            Row3(
                "Where it sits", v.place?.let { p -> p.name + (v.room?.let { r -> " · ${m(r)} still free there" } ?: "") } ?: "Not tied to one account",
                lead = { Tile(if (v.place?.holding == true) "chart" else "bank", Ink.wealth) },
            )
            Hairline()
            Row3(
                "Set aside regularly",
                g.repeatPaise?.let { r -> "${m(Money(r))} ${repeatPhrase(g)}" } ?: "Not set",
                lead = { Tile("repeat", Ink.wealth) },
            )
            Hairline()
            Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Reminders", style = T.body, color = Ink.text)
                    Text(if (g.remind) "Monthly, on the ${DayRule.label(remindDayOf(g)).substringBefore(" (")}" else "Off", style = T.small, color = Ink.textMuted, modifier = Modifier.testTag("goal_remind_line"))
                }
                if (g.remind) Text(
                    "Change", style = T.labelM, color = Ink.wealth,
                    modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(role = Role.Button) { dayPick = true }.padding(10.dp).testTag("goal_remind_day"),
                )
                Switch(
                    g.remind, { remind(it, null) }, Modifier.testTag("goal_remind"),
                    colors = SwitchDefaults.colors(checkedTrackColor = Ink.wealth, checkedThumbColor = Ink.onWealth),
                )
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            PrimaryButton("Add or take out", { adding = true }, Modifier.weight(1f).testTag("goal_add"))
            SecondaryButton("Edit", { go(Routes.goalEdit(g.id)) }, Modifier.weight(1f).testTag("goal_edit"))
        }
        SecondaryButton("Delete goal", { deleting = true }, Modifier.fillMaxWidth().testTag("goal_delete"), color = Ink.warning)
        Spacer(Modifier.padding(bottom = 24.dp))
    }
    if (adding) AddMoneyDialog(v, { a -> add(a); adding = false }, { adding = false })
    if (dayPick) PickerDialog("Remind me on", DayRule.choices, { DayRule.label(it).substringBefore(" (") }, { d -> remind(true, d); dayPick = false }, { dayPick = false })
    if (deleting) ConfirmDialog(
        "Delete ${g.name}?", "The money stays where it is. Only the goal and its progress go.", "Delete",
        { deleting = false; delete() }, { deleting = false }, danger = true,
    )
}

private fun repeatPhrase(g: GoalEntity): String {
    val unit = runCatching { Every.valueOf(g.unit) }.getOrDefault(Every.MONTH)
    return when (unit) {
        Every.MONTH -> (if (g.step > 1) "every ${g.step} months" else "every month") + " on " + DayRule.phrase(g.dayOfMonth)
        Every.YEAR -> "every year"
        Every.WEEK -> if (g.step > 1) "every ${g.step} weeks" else "every week"
        Every.DAY -> "every day"
    }
}

@Composable
private fun AddMoneyDialog(v: GoalView, onSave: (Money) -> Unit, onDismiss: () -> Unit) {
    var out by remember { mutableStateOf(false) }
    var text by remember { mutableStateOf("") }
    Dialog(onDismissRequest = onDismiss) {
        Column(Modifier.clip(RoundedCornerShape(20.dp)).background(Ink.surfaceRaised).padding(20.dp).testTag("goal_add_dialog"), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(v.goal.name, style = T.titleS, color = Ink.text)
            Segmented(listOf("Set aside more", "Take out"), if (out) 1 else 0, { out = it == 1 }, Modifier.testTag("goal_add_mode"))
            InkField(text, { text = app.trackit.ui.component.IndianGrouping.clean(it) }, "e.g. 5,000", Modifier.testTag("goal_add_amount"), keyboard = KeyboardOptions(keyboardType = KeyboardType.Decimal))
            Text(
                if (out) "This only lowers what the goal counts. No money moves."
                else "No money moves: this marks more of ${v.place?.name ?: "what you have"} as set aside" + (v.room?.let { " (${Rupees.format(it)} free there)" } ?: "") + ".",
                style = T.small, color = Ink.textMuted,
            )
            val a = Money.parsePositive(text)
            PrimaryButton("Save", { a?.let { onSave(if (out) -it else it) } }, Modifier.fillMaxWidth().testTag("goal_add_save"), enabled = a != null)
        }
    }
}

// ---------------- New or edit (R10-7a, R10-11a) ----------------

data class GoalEditState(val goal: GoalEntity?, val saved: Money, val places: List<GoalPlace>, val today: LocalDate, val alert: Boolean = true)

class GoalEditVm(val repo: Repo, val id: Long, val ctx: Context) : ViewModel() {
    val state = kotlinx.coroutines.flow.MutableStateFlow<GoalEditState?>(null)
    init {
        viewModelScope.launch {
            val v = if (id > 0) repo.goals().firstOrNull { it.id == id } else null
            state.value = GoalEditState(v?.goal, v?.saved ?: Money.ZERO, repo.goalPlaces(), repo.clock.today(), if (id > 0) repo.goalAlertOn(id) else true)
        }
    }
    fun save(g: GoalEntity, saved: Money, alert: Boolean, done: () -> Unit) = viewModelScope.launch {
        val gid = if (g.id > 0) { repo.updateGoal(g, saved); g.id } else repo.addGoal(g, saved)
        repo.setGoalAlert(gid, alert)
        app.trackit.sms.Notifier.goals(ctx, repo)
        done()
    }
    fun delete(done: () -> Unit) = viewModelScope.launch { if (id > 0) repo.deleteGoal(id); done() }
}

@Composable
fun GoalEditRoute(vm: GoalEditVm, back: () -> Unit, deleted: () -> Unit) {
    val s by vm.state.collectAsStateWithLifecycle()
    val st = s ?: return
    GoalEditScreen(st, back, { g, saved, alert -> vm.save(g, saved, alert, back) }, { vm.delete(deleted) }, vm.repo)
}

private fun amountText(m: Money?): String = m?.takeIf { it.paise > 0 }?.toBigDecimal()?.stripTrailingZeros()?.toPlainString() ?: ""

@Composable
fun GoalEditScreen(s: GoalEditState, back: () -> Unit, save: (GoalEntity, Money, Boolean) -> Unit, delete: () -> Unit, repo: Repo? = null) {
    val g0 = s.goal
    var name by remember { mutableStateOf(g0?.name ?: "") }
    var target by remember { mutableStateOf(amountText(g0?.targetPaise?.let(::Money))) }
    var date by remember { mutableStateOf(g0?.targetDate?.let { runCatching { LocalDate.parse(it) }.getOrNull() }) }
    var place by remember { mutableStateOf(g0?.sourceId?.let { id -> s.places.firstOrNull { it.holding == g0.holding && it.id == id } }) }
    var saved by remember { mutableStateOf(amountText(s.saved)) }
    var repeat by remember { mutableStateOf(amountText(g0?.repeatPaise?.let(::Money))) }
    var unit by remember { mutableStateOf(runCatching { Every.valueOf(g0?.unit ?: "MONTH") }.getOrDefault(Every.MONTH)) }
    var day by remember { mutableStateOf(g0?.dayOfMonth ?: s.today.dayOfMonth) }
    var remind by remember { mutableStateOf(g0?.remind ?: true) }
    var remindDay by remember { mutableStateOf(g0?.let { remindDayOf(it) } ?: 1) }
    var alert by remember { mutableStateOf(s.alert) }
    var pickRemind by remember { mutableStateOf(false) }
    var pickPlace by remember { mutableStateOf(false) }
    var pickDate by remember { mutableStateOf(false) }
    var pickDay by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    ScreenFrame(top = { Bar3(if (g0 == null) "New goal" else "Edit goal", back, "Set aside part of what you already have") }) {
        Caption("What it's for")
        InkField(name, { name = it.take(40) }, "e.g. PS5, Trading money", Modifier.testTag("goal_name"))
        Caption("How much you need")
        InkField(target, { target = app.trackit.ui.component.IndianGrouping.clean(it) }, "e.g. 50,000", Modifier.testTag("goal_target"), keyboard = KeyboardOptions(keyboardType = KeyboardType.Decimal))
        RowsCard(Modifier.testTag("goal_form")) {
            Row3("By when", date?.format(goalDay) ?: "No date", onClick = { pickDate = true }) {
                if (date != null) Text(
                    "Clear", style = T.labelM, color = Ink.wealth,
                    modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(role = Role.Button) { date = null }.padding(8.dp).testTag("goal_date_clear"),
                )
                Chev()
            }
            Hairline()
            Box(Modifier.testTag("goal_place")) {
                Row3(
                    "Where it sits", place?.let { p -> p.name + (p.value?.let { v -> " · " + Rupees.format(v) } ?: "") } ?: "Not tied to one account",
                    onClick = { pickPlace = true },
                ) { Chev() }
            }
        }
        Caption(if (g0 == null) "Already set aside" else "Set aside so far")
        InkField(saved, { saved = app.trackit.ui.component.IndianGrouping.clean(it) }, "0", Modifier.testTag("goal_saved_now"), keyboard = KeyboardOptions(keyboardType = KeyboardType.Decimal))
        Text("No money moves. This only marks part of where it sits as set aside, so your net worth stays the same.", style = T.small, color = Ink.textMuted)
        Caption("Set aside regularly (optional)")
        InkField(repeat, { repeat = app.trackit.ui.component.IndianGrouping.clean(it) }, "e.g. 5,000", Modifier.testTag("goal_repeat"), keyboard = KeyboardOptions(keyboardType = KeyboardType.Decimal))
        if (Money.parsePositive(repeat) != null) {
            Segmented(listOf("Every week", "Every month", "Every year"), when (unit) { Every.WEEK -> 0; Every.YEAR -> 2; else -> 1 }, {
                unit = when (it) { 0 -> Every.WEEK; 2 -> Every.YEAR; else -> Every.MONTH }
            }, Modifier.testTag("goal_unit"))
            if (unit == Every.MONTH) RowsCard(Modifier.testTag("goal_day")) {
                Row3("On", DayRule.label(day), onClick = { pickDay = true }) { Chev() }
            }
        }
        // R11-4a, R11-4b: a reminder you tick, with the day you choose, and a separate alert for reaching the goal.
        Caption("Reminders")
        RowsCard(Modifier.testTag("goal_form_reminders")) {
            Box(Modifier.testTag("goal_form_remind")) {
                app.trackit.ui.component.CheckRow("Remind me", "A note each month to set money aside", remind) { remind = it }
            }
            if (remind) {
                Hairline()
                Box(Modifier.testTag("goal_form_remind_day")) {
                    Row3("On", DayRule.label(remindDay).substringBefore(" ("), onClick = { pickRemind = true }) { Chev() }
                }
            }
            Hairline()
            Box(Modifier.testTag("goal_form_alert")) {
                app.trackit.ui.component.CheckRow("Alert me when I reach this goal", "One notification when the target is met", alert) { alert = it }
            }
        }
        // R11-9a: pause the set-aside for a while (shown once the goal exists, so the dates belong to it).
        if (g0 != null && repo != null) SkipEditor(repo, app.trackit.core.recurring.SkipWindows.keyForGoal(g0.id), s.today, "set-asides")
        val t = Money.parsePositive(target)
        val ok = name.isNotBlank() && t != null
        PrimaryButton("Save", {
            val g = (g0 ?: GoalEntity(name = name, targetPaise = 0, holding = false)).copy(
                name = name.trim(), targetPaise = t!!.paise, targetDate = date?.toString(),
                holding = place?.holding ?: false, sourceId = place?.id,
                repeatPaise = Money.parsePositive(repeat)?.paise, unit = unit.name, step = 1, dayOfMonth = day,
                startDate = g0?.startDate ?: if (Money.parsePositive(repeat) != null) s.today.toString() else null,
                remind = remind, remindDay = remindDay,
            )
            save(g, Money.parse(saved) ?: Money.ZERO, alert)
        }, Modifier.fillMaxWidth().testTag("goal_save"), enabled = ok)
        if (g0 != null) SecondaryButton("Delete goal", { deleting = true }, Modifier.fillMaxWidth().testTag("goal_form_delete"), color = Ink.warning)
        Spacer(Modifier.padding(bottom = 24.dp))
    }
    if (pickPlace) PickerDialog(
        "Where it sits", listOf<GoalPlace?>(null) + s.places, { p -> p?.let { it.name + (it.value?.let { v -> " · " + Rupees.format(v) } ?: "") } ?: "Not tied to one account" },
        { place = it; pickPlace = false }, { pickPlace = false },
    )
    if (pickDate) DatePick(date ?: s.today.plusMonths(6), { date = it; pickDate = false }, { pickDate = false }, "Wanted by")
    if (pickDay) PickerDialog("On which day", DayRule.choices, { DayRule.label(it) }, { day = it; pickDay = false }, { pickDay = false })
    if (pickRemind) PickerDialog("Remind me on", DayRule.choices, { DayRule.label(it).substringBefore(" (") }, { remindDay = it; pickRemind = false }, { pickRemind = false })
    if (deleting) ConfirmDialog(
        "Delete ${g0?.name ?: "goal"}?", "The money stays where it is. Only the goal and its progress go.", "Delete",
        { deleting = false; delete() }, { deleting = false }, danger = true,
    )
}
