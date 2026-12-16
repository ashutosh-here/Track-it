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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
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
import app.trackit.data.addToGoal
import app.trackit.data.addToGoalAt
import app.trackit.data.GoalLineEntity
import app.trackit.data.GoalPartView
import app.trackit.data.OverPlace
import app.trackit.data.SourcePlan
import app.trackit.data.AccountEntity
import app.trackit.data.TxnEntity
import app.trackit.data.goalEditData
import app.trackit.data.goalBanks
import app.trackit.data.goalRedeems
import app.trackit.data.lowerGoalAt
import app.trackit.data.markGoalUsed
import app.trackit.data.overPlaces
import app.trackit.data.placeKey
import app.trackit.data.lineSkipKey
import app.trackit.data.saveGoalFull
import app.trackit.data.setEmergency
import app.trackit.data.spendsForGoal
import app.trackit.data.txnsByIds
import app.trackit.data.unlinkSpend
import app.trackit.data.deleteGoal
import app.trackit.data.goals
import app.trackit.data.observeGoalSteps
import app.trackit.data.observeGoals
import app.trackit.data.observeHide
import app.trackit.data.remindDayOf
import app.trackit.data.updateGoal
import app.trackit.core.format.Share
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

// ---------------- Goals (R10-6 .. R10-11, R13-1 .. R13-4) ----------------
// A goal sets aside part of money already held. It is an earmark inside bank accounts, cash or holdings, never a
// separate pot, so net worth is the same with or without goals, and deleting a goal moves no money. A goal can sit in
// several places, each in rupees or as a share of the place (R13-1), and each place splits into emergency money, goal
// parts and what is free, never more than it holds.

private val goalMonth = DateTimeFormatter.ofPattern("MMM", Locale.ENGLISH)
private val goalMonthYear = DateTimeFormatter.ofPattern("MMM yyyy", Locale.ENGLISH)
private val goalDay = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH)
private val goalShortDay = DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH)

private val goalTints = listOf(Color(0xFF8FBF9F), Color(0xFF7FA7F5), Color(0xFFE6B450), Color(0xFFC792EA), Color(0xFF6CC5C9), Color(0xFFFF8A65))
fun goalTint(i: Int): Color = goalTints[((i % goalTints.size) + goalTints.size) % goalTints.size]

data class GoalsState(val today: LocalDate, val goals: List<GoalView>, val hide: HideState, val over: List<OverPlace> = emptyList()) {
    val saved: Money get() = Money(goals.sumOf { it.saved.paise })
}

@OptIn(ExperimentalCoroutinesApi::class)
class GoalsVm(val repo: Repo) : ViewModel() {
    val state: StateFlow<GoalsState?> = combine(
        repo.observeGoals(), repo.observeGoalSteps(), repo.observeAccounts(), repo.observeHoldingValues(), repo.observeHide(),
    ) { _, _, _, _, h -> h }.mapLatest { h -> GoalsState(repo.clock.today(), repo.goals(), h, repo.overPlaces()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** R13-1f: lowers one goal's part where a place holds less than is set aside in it. */
    fun lowerGoal(o: OverPlace, goalId: Long) = viewModelScope.launch {
        val part = o.split.goals[goalId] ?: return@launch
        repo.lowerGoalAt(goalId, o.place.holding, o.place.id, Money(minOf(part.paise, o.split.over.paise)))
    }
    fun lowerEmergency(o: OverPlace) = viewModelScope.launch {
        val left = (o.split.emergency.paise - o.split.over.paise).coerceAtLeast(0)
        repo.setEmergency(o.place.holding, o.place.id, left > 0, if (left > 0) Money(left) else null)
    }
}

/** What a goal says in one line: saved of target, and the gap or surplus (R10-8a, R10-10). */
fun goalSub(v: GoalView, hidden: Boolean): String {
    val l = v.line
    if (v.used) return (if (v.waiting) "Used · waiting for the spend · " else "Used · ") + moneyText(v.saved, hidden) + " set aside"
    val head = "${l.percent}% · " + moneyText(v.saved, hidden) + " of " + moneyText(Money(v.goal.targetPaise), hidden)
    return head + " · " + when {
        l.reached && l.gap.paise > 0 -> moneyText(l.gap, hidden) + " more than needed"
        l.reached -> "reached"
        else -> moneyText(l.left, hidden) + " to go"
    }
}

/** One goal in a list: its name, a progress bar, saved of target and what is left. */
@Composable
fun GoalRow(v: GoalView, i: Int, hidden: Boolean, total: Money? = null, onClick: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable(role = Role.Button, onClick = onClick).padding(vertical = 10.dp).testTag("goal_row_${v.id}"),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(Modifier.size(10.dp).clip(CircleShape).background(goalTint(i)))
            Text(v.goal.name, style = T.body, color = Ink.text, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                (total?.let { Share.text(v.saved.paise, it.paise) } ?: "${v.line.share}%") + " of goals",
                style = T.small, color = Ink.textMuted, maxLines = 1, modifier = Modifier.testTag("goal_share_${v.id}"),
            )
            Chev()
        }
        Bar(if (v.used) 1.0 else v.line.percent.coerceIn(0, 100) / 100.0, if (v.line.reached || v.used) Ink.wealth else goalTint(i))
        Text(goalSub(v, hidden), style = T.label, color = if (v.line.reached) Ink.wealth else Ink.textSecondary, maxLines = 2, modifier = Modifier.testTag("goal_sub_${v.id}"))
    }
}

/** R10-10: the Goals section on Wealth. */
@Composable
fun GoalsSection(goals: List<GoalView>, hidden: Boolean, go: (String) -> Unit, over: List<OverPlace> = emptyList()) {
    Caption("Goals", if (goals.isEmpty()) "+ New goal" else "See all", onLink = { go(if (goals.isEmpty()) Routes.goalEdit() else Routes.GOALS) })
    // R13-1f: a place now holds less than is set aside in it. Nothing is cut by itself; the Goals page asks which part to lower.
    if (over.isNotEmpty()) RowsCard(Modifier.testTag("wealth_over")) {
        Row3(
            if (over.size == 1) "${over[0].place.name} holds less than is set aside" else "${over.size} places hold less than is set aside",
            "Choose which part to lower", lead = { Tile("info", Ink.warning) }, subColor = Ink.warning, onClick = { go(Routes.GOALS) },
        ) { Chev() }
    }
    RowsCard(Modifier.testTag("wealth_goals")) {
        if (goals.isEmpty()) {
            Row3(
                "Save up for something", "Set aside part of what you already have for a PS5, a trip or trading money",
                lead = { Tile("plus", Ink.wealth) }, onClick = { go(Routes.goalEdit()) },
            )
        } else {
            val total = Money(goals.sumOf { it.saved.paise })
            for ((i, v) in goals.withIndex()) {
                if (i > 0) Hairline()
                GoalRow(v, i, hidden, total) { go(Routes.goal(v.id)) }
            }
            Hairline()
            Row3("New goal", null, lead = { Tile("plus", Ink.wealth) }, onClick = { go(Routes.goalEdit()) })
        }
    }
}

@Composable
fun GoalsRoute(vm: GoalsVm, go: (String) -> Unit, back: () -> Unit) {
    val s by vm.state.collectAsStateWithLifecycle()
    s?.let { GoalsScreen(it, go, back, vm::lowerGoal, vm::lowerEmergency) }
}

/** R13-1f: where a place is worth less than its parts, each part with a button to lower it by the gap. */
@Composable
fun OverCard(over: List<OverPlace>, hidden: Boolean, lowerGoal: (OverPlace, Long) -> Unit, lowerEmergency: (OverPlace) -> Unit) {
    fun m(x: Money) = moneyText(x, hidden)
    RowsCard(Modifier.testTag("goals_over")) {
        for ((n, o) in over.withIndex()) {
            if (n > 0) Hairline()
            Column(Modifier.padding(vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    "${o.place.name} is worth ${m(o.split.value)}, but ${m(o.split.assigned)} of it is set aside. Pick which part to lower by ${m(o.split.over)}.",
                    style = T.label, color = Ink.warning, modifier = Modifier.testTag("over_note_${placeKey(o.place.holding, o.place.id)}"),
                )
                if (o.split.emergency.paise > 0) OverPartRow("Emergency money", m(o.split.emergency), "over_lower_e_${placeKey(o.place.holding, o.place.id)}") { lowerEmergency(o) }
                for ((gid, part) in o.split.goals) OverPartRow(o.goalNames[gid] ?: "Goal", m(part), "over_lower_${gid}_${placeKey(o.place.holding, o.place.id)}") { lowerGoal(o, gid) }
            }
        }
    }
}

@Composable
private fun OverPartRow(name: String, amount: String, tag: String, onLower: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(name, style = T.body, color = Ink.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(amount, style = T.small, color = Ink.textMuted, maxLines = 1)
        }
        Text("Lower", style = T.labelM, color = Ink.wealth, modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(role = Role.Button, onClick = onLower).padding(10.dp).testTag(tag))
    }
}

@Composable
fun GoalsScreen(
    s: GoalsState, go: (String) -> Unit, back: () -> Unit,
    lowerGoal: (OverPlace, Long) -> Unit = { _, _ -> }, lowerEmergency: (OverPlace) -> Unit = {},
) {
    val hidden = s.hide.hideWealth
    var picked by remember { mutableStateOf<String?>(null) }
    ScreenFrame(top = { Bar3("Goals", back, "Money you are setting aside, inside what you already hold") }) {
        if (s.over.isNotEmpty()) {
            Caption("Needs a look")
            OverCard(s.over, hidden, lowerGoal, lowerEmergency)
        }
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
                    center = p?.let { Share.text(it.saved.paise, s.saved.paise) } ?: moneyText(s.saved, hidden), under = p?.goal?.name ?: "set aside",
                    tag = "goals_donut", onClear = { picked = null },
                )
                Text("Set aside across ${s.goals.size} ${if (s.goals.size == 1) "goal" else "goals"}. It stays inside your accounts and holdings.", style = T.small, color = Ink.textMuted)
            }
        }
        Caption("All goals")
        RowsCard(Modifier.testTag("goals_list")) {
            for ((i, v) in s.goals.withIndex()) {
                if (i > 0) Hairline()
                GoalRow(v, i, hidden, s.saved) { go(Routes.goal(v.id)) }
            }
        }
        PrimaryButton("New goal", { go(Routes.goalEdit()) }, Modifier.fillMaxWidth().testTag("goal_new"))
    }
}

// ---------------- One goal ----------------

/** What the Used dialog offers (R13-4a): recent spends closest to the target, holdings to take money out of, banks. */
data class UseData(val spends: List<TxnEntity>, val redeems: List<GoalPartView>, val banks: List<AccountEntity>, val linked: Set<Long>)

data class GoalState(
    val today: LocalDate, val view: GoalView?, val index: Int, val hide: HideState,
    val places: Map<String, GoalPlace> = emptyMap(), val salaryName: String? = null, val linked: List<TxnEntity> = emptyList(),
)

@OptIn(ExperimentalCoroutinesApi::class)
class GoalVm(val repo: Repo, val id: Long, val ctx: Context) : ViewModel() {
    val state: StateFlow<GoalState?> = combine(
        repo.observeGoals(), repo.observeGoalSteps(), repo.observeAccounts(), repo.observeHoldingValues(), repo.observeHide(),
    ) { _, _, _, _, h -> h }.mapLatest { h ->
        val all = repo.goals()
        val i = all.indexOfFirst { it.id == id }
        val v = all.getOrNull(i)
        val d = repo.goalEditData(0)
        GoalState(
            repo.clock.today(), v, i, h, d.places.associateBy { placeKey(it.holding, it.id) }, d.salaryName,
            v?.spends?.let { repo.txnsByIds(it) }.orEmpty(),
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val use = kotlinx.coroutines.flow.MutableStateFlow<UseData?>(null)
    val error = kotlinx.coroutines.flow.MutableStateFlow<String?>(null)

    private fun told() = viewModelScope.launch { app.trackit.sms.Notifier.goals(ctx, repo) }
    fun add(amount: Money, part: GoalPartView?) = viewModelScope.launch {
        if (part == null) repo.addToGoal(id, amount) else repo.addToGoalAt(id, part.place.holding, part.place.id, amount)
        told()
    }
    fun remind(on: Boolean, day: Int?) = viewModelScope.launch {
        val v = state.value?.view ?: return@launch
        repo.updateGoal(v.goal.copy(remind = on, remindDay = day ?: v.goal.remindDay), null)
    }
    fun delete(done: () -> Unit) = viewModelScope.launch { repo.deleteGoal(id); done() }

    /** R13-4a: opens the Used dialog with its spends, holdings and banks. */
    fun openUse() = viewModelScope.launch {
        val v = state.value?.view
        use.value = UseData(repo.spendsForGoal(id), if (v?.used == true) emptyList() else repo.goalRedeems(id), repo.goalBanks(), v?.spends.orEmpty().toSet())
    }
    fun closeUse() { use.value = null }
    fun markUsed(bank: Long?, picked: List<Long>) = viewModelScope.launch {
        val before = use.value?.linked.orEmpty()
        for (t in before - picked.toSet()) repo.unlinkSpend(t)
        val err = repo.markGoalUsed(id, bank, picked)
        error.value = err
        if (err == null) use.value = null
    }
}

@Composable
fun GoalRoute(vm: GoalVm, go: (String) -> Unit, back: () -> Unit) {
    val s by vm.state.collectAsStateWithLifecycle()
    val use by vm.use.collectAsStateWithLifecycle()
    val err by vm.error.collectAsStateWithLifecycle()
    val st = s ?: return
    if (st.view == null) {
        ScreenFrame(top = { Bar3("Goal", back) }) { app.trackit.ui.component.EmptyNote("This goal was deleted.") }
        return
    }
    GoalScreen(st, go, back, vm::add, vm::remind, { vm.delete(back) }, onUse = { vm.openUse() })
    use?.let { u -> UseDialog(st, u, err, { b, picked -> vm.markUsed(b, picked) }, { vm.closeUse() }) }
}

/** How often a set-aside line comes, and from where (R13-3). */
fun linePhrase(l: GoalLineEntity, places: Map<String, GoalPlace>, salaryName: String?): String {
    val unit = runCatching { Every.valueOf(l.unit) }.getOrDefault(Every.MONTH)
    val step = maxOf(1, l.step)
    val every = when (unit) {
        Every.MONTH -> (if (step > 1) "every $step months" else "every month") + " on " + DayRule.phrase(l.dayOfMonth)
        Every.YEAR -> "every year"
        Every.WEEK -> if (step > 1) "every $step weeks" else "every week"
        Every.DAY -> "every day"
    }
    val from = when {
        l.fromSalary -> "from salary" + (salaryName?.let { " into $it" } ?: "")
        l.sourceId != null -> "in " + (places[placeKey(l.holding, l.sourceId)]?.name ?: "a removed account")
        else -> null
    }
    return every + (from?.let { " · $it" } ?: "")
}

@Composable
fun GoalScreen(
    s: GoalState, go: (String) -> Unit, back: () -> Unit, add: (Money, GoalPartView?) -> Unit, remind: (Boolean, Int?) -> Unit, delete: () -> Unit,
    onUse: () -> Unit = {},
) {
    val v = s.view ?: return
    val g = v.goal
    val l = v.line
    val hidden = s.hide.hideWealth
    fun m(x: Money) = moneyText(x, hidden)
    val tint = if (l.reached || v.used) Ink.wealth else goalTint(s.index)
    val fin = l.finish
    var adding by remember { mutableStateOf(false) }
    var dayPick by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    var month by remember { mutableStateOf<String?>(null) }
    ScreenFrame(top = { Bar3(g.name, back, "A goal inside money you already have") }) {
        RowsCard(Modifier.testTag("goal_top")) {
            Column(Modifier.padding(vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(if (v.used) "Set aside, then used" else "Set aside", style = T.label, color = Ink.textSecondary)
                FitText(m(v.saved), T.amountXL, Ink.text, Modifier.fillMaxWidth(), tag = "goal_saved")
                Bar(if (v.used) 1.0 else l.percent.coerceIn(0, 100) / 100.0, tint, height = 10.dp)
                Text("${l.percent}% of ${m(Money(g.targetPaise))}", style = T.label, color = Ink.textSecondary, modifier = Modifier.testTag("goal_target_line"))
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(tint.copy(alpha = 0.14f)).padding(horizontal = 12.dp, vertical = 10.dp).testTag("goal_left"),
                ) {
                    Text(
                        when {
                            v.used -> "Used. It no longer counts as set aside."
                            l.reached && l.gap.paise > 0 -> "Reached, with ${m(l.gap)} more than you need. You can spend it now."
                            l.reached -> "Reached. You can spend it now."
                            else -> "${m(l.left)} to go"
                        },
                        style = T.labelM, color = tint,
                    )
                }
                if (!v.used) Text(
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
        // R13-4d..i: what was spent from it once used.
        if (v.used) {
            Caption("Used")
            RowsCard(Modifier.testTag("goal_used_state")) {
                Column(Modifier.padding(vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    val spent = Money(s.linked.sumOf { it.amountPaise })
                    Text(
                        when {
                            v.waiting -> "Waiting for the spend. Link it when its message comes, so it is kept out of your monthly plan."
                            spent < v.saved -> "Spent ${m(spent)} of ${m(v.saved)}. The ${m(v.saved - spent)} left over is free again where it sits."
                            spent > v.saved -> "Spent ${m(spent)}. ${m(v.saved)} came from the goal; the other ${m(spent - v.saved)} counts as normal spending."
                            else -> "Spent exactly what was set aside: ${m(spent)}."
                        },
                        style = T.label, color = if (v.waiting) Ink.warning else Ink.textSecondary, modifier = Modifier.testTag("goal_used_line"),
                    )
                    for (t in s.linked) Text(
                        "${t.payee ?: "Spend"} · ${m(Money(t.amountPaise))} · ${java.time.Instant.ofEpochMilli(t.atMillis).atZone(java.time.ZoneId.systemDefault()).toLocalDate().format(goalShortDay)}",
                        style = T.small, color = Ink.textMuted, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.testTag("goal_used_txn_${t.id}"),
                    )
                }
            }
        }
        // R10-8b: how the amount set aside has grown, month by month.
        val prog = GoalMath.progress(v.steps.map { LocalDate.parse(it.date) to Money(it.amountPaise) })
        val byMonth = prog.groupBy { YearMonth.from(it.first) }.toSortedMap().map { (ym, l2) -> ym to l2.last().second }
        if (byMonth.isNotEmpty() && !v.used) {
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
        Caption("Where it sits")
        RowsCard(Modifier.testTag("goal_details")) {
            if (v.parts.isEmpty()) {
                Row3("Where it sits", "Not tied to one account", lead = { Tile("bank", Ink.wealth) })
            }
            for ((i, p) in v.parts.withIndex()) {
                if (i > 0) Hairline()
                Box(Modifier.testTag("goal_part_$i")) {
                    Row3(
                        p.place.name,
                        (if (v.used) m(p.rupees) + " was set aside here" else m(p.part) + " set aside here") +
                            (p.percentBp?.let { bp -> " · " + Share.text(bp / 100.0) + " of it" } ?: "") +
                            (if (i == 0 && !v.used) v.room?.let { r -> " · ${m(r)} still free" } ?: "" else ""),
                        lead = { Tile(if (p.place.holding) "chart" else "bank", Ink.wealth) },
                    )
                }
            }
            if (v.parts.isNotEmpty() && v.unplaced.paise != 0L) {
                Hairline()
                Row3("Not in one place", m(v.unplaced), lead = { Tile("wallet", Ink.wealth) })
            }
            Hairline()
            val ls = v.lines.filter { it.amountPaise > 0 }
            if (ls.isEmpty()) Row3("Set aside regularly", "Not set", lead = { Tile("repeat", Ink.wealth) })
            for ((i, ln) in ls.withIndex()) {
                if (i > 0) Hairline()
                Box(Modifier.testTag("goal_line_$i")) {
                    Row3("Set aside regularly", "${m(Money(ln.amountPaise))} ${linePhrase(ln, s.places, s.salaryName)}", lead = { Tile("repeat", Ink.wealth) })
                }
            }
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
        if (!v.used) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PrimaryButton("Add or take out", { adding = true }, Modifier.weight(1f).testTag("goal_add"))
                SecondaryButton("Edit", { go(Routes.goalEdit(g.id)) }, Modifier.weight(1f).testTag("goal_edit"))
            }
            SecondaryButton("Mark as used", onUse, Modifier.fillMaxWidth().testTag("goal_use"))
            Text("When you have bought what it was for. You pick the spend that paid for it.", style = T.small, color = Ink.textMuted)
        } else {
            if (v.waiting) PrimaryButton("Link the spend", onUse, Modifier.fillMaxWidth().testTag("goal_use"))
            else SecondaryButton("Change the linked spends", onUse, Modifier.fillMaxWidth().testTag("goal_use"))
            SecondaryButton("Edit", { go(Routes.goalEdit(g.id)) }, Modifier.fillMaxWidth().testTag("goal_edit"))
        }
        SecondaryButton("Delete goal", { deleting = true }, Modifier.fillMaxWidth().testTag("goal_delete"), color = Ink.warning)
        Spacer(Modifier.padding(bottom = 24.dp))
    }
    if (adding) AddMoneyDialog(v, { a, p -> add(a, p); adding = false }, { adding = false })
    if (dayPick) PickerDialog("Remind me on", DayRule.choices, { DayRule.label(it).substringBefore(" (") }, { d -> remind(true, d); dayPick = false }, { dayPick = false })
    if (deleting) ConfirmDialog(
        "Delete ${g.name}?", "The money stays where it is. Only the goal and its progress go.", "Delete",
        { deleting = false; delete() }, { deleting = false }, danger = true,
    )
}

/** R13-4: pick the spends that paid for the goal; holdings in it are taken out into the bank you pick. */
@Composable
fun UseDialog(s: GoalState, u: UseData, error: String?, onSave: (Long?, List<Long>) -> Unit, onDismiss: () -> Unit) {
    val v = s.view ?: return
    val hidden = s.hide.hideWealth
    fun m(x: Money) = moneyText(x, hidden)
    val picked = remember { mutableStateListOf<Long>().apply { addAll(u.linked) } }
    var bank by remember { mutableStateOf(u.banks.firstOrNull()?.id) }
    var pickBank by remember { mutableStateOf(false) }
    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier.heightIn(max = 620.dp).clip(RoundedCornerShape(20.dp)).background(Ink.surfaceRaised).verticalScroll(rememberScrollState()).padding(20.dp).testTag("goal_use_dialog"),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(if (v.used) "What paid for ${v.goal.name}" else "Mark ${v.goal.name} as used", style = T.titleS, color = Ink.text)
            Text(
                "Pick what you bought with it. These are spends from the last 30 days, closest to ${m(Money(v.goal.targetPaise))} first. " +
                    "You can pick none now and link the spend when its message comes.",
                style = T.small, color = Ink.textMuted,
            )
            if (u.spends.isEmpty()) Text("No spends in the last 30 days.", style = T.label, color = Ink.textSecondary, modifier = Modifier.testTag("goal_use_none"))
            for (t in u.spends.take(15)) {
                Box(Modifier.testTag("goal_use_txn_${t.id}")) {
                    app.trackit.ui.component.CheckRow(
                        "${t.payee ?: "Spend"} · ${m(Money(t.amountPaise))}",
                        java.time.Instant.ofEpochMilli(t.atMillis).atZone(java.time.ZoneId.systemDefault()).toLocalDate().format(goalDay),
                        t.id in picked,
                    ) { on -> if (on) { if (t.id !in picked) picked += t.id } else picked.remove(t.id) }
                }
            }
            if (u.redeems.isNotEmpty()) {
                Hairline()
                Text(
                    u.redeems.joinToString(" and ") { "${m(it.part)} in ${it.place.name}" } + " will be taken out into a bank, so the spend can come out of it. Your net worth does not change.",
                    style = T.small, color = Ink.textSecondary,
                )
                Box(Modifier.testTag("goal_use_bank")) {
                    Row3("Into", u.banks.firstOrNull { it.id == bank }?.name ?: "Pick a bank", onClick = { pickBank = true }) { Chev() }
                }
            }
            if (error != null) Text(error, style = T.label, color = Ink.warning, modifier = Modifier.testTag("goal_use_error"))
            PrimaryButton(
                if (v.used) "Save" else "Mark as used", { onSave(if (u.redeems.isNotEmpty()) bank else null, picked.toList()) },
                Modifier.fillMaxWidth().testTag("goal_use_save"), enabled = u.redeems.isEmpty() || bank != null,
            )
            SecondaryButton("Cancel", onDismiss, Modifier.fillMaxWidth())
        }
    }
    if (pickBank) PickerDialog("Into which bank", u.banks, { it.name }, { bank = it.id; pickBank = false }, { pickBank = false })
}

@Composable
private fun AddMoneyDialog(v: GoalView, onSave: (Money, GoalPartView?) -> Unit, onDismiss: () -> Unit) {
    var out by remember { mutableStateOf(false) }
    var text by remember { mutableStateOf("") }
    var at by remember { mutableStateOf(0) }
    val part = v.parts.getOrNull(at)
    Dialog(onDismissRequest = onDismiss) {
        Column(Modifier.clip(RoundedCornerShape(20.dp)).background(Ink.surfaceRaised).padding(20.dp).testTag("goal_add_dialog"), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(v.goal.name, style = T.titleS, color = Ink.text)
            Segmented(listOf("Set aside more", "Take out"), if (out) 1 else 0, { out = it == 1 }, Modifier.testTag("goal_add_mode"))
            // R13-1: with several places, choose which one.
            if (v.parts.size > 1) RowsCard {
                for ((i, p) in v.parts.withIndex()) {
                    if (i > 0) Hairline()
                    Box(Modifier.testTag("goal_add_place_$i")) {
                        app.trackit.ui.component.CheckRow(p.place.name, Rupees.format(p.part) + " here", at == i) { if (it) at = i }
                    }
                }
            }
            InkField(text, { text = app.trackit.ui.component.IndianGrouping.clean(it) }, "e.g. 5,000", Modifier.testTag("goal_add_amount"), keyboard = KeyboardOptions(keyboardType = KeyboardType.Decimal))
            Text(
                if (out) "This only lowers what the goal counts. No money moves."
                else "No money moves: this marks more of ${part?.place?.name ?: v.place?.name ?: "what you have"} as set aside" + (if (at == 0) v.room?.let { " (${Rupees.format(it)} free there)" } ?: "" else "") + ".",
                style = T.small, color = Ink.textMuted,
            )
            val a = Money.parsePositive(text)
            PrimaryButton("Save", { a?.let { onSave(if (out) -it else it, if (v.parts.size > 1) part else null) } }, Modifier.fillMaxWidth().testTag("goal_add_save"), enabled = a != null)
        }
    }
}

// ---------------- New or edit (R10-7a, R10-11a, R13-1, R13-3) ----------------

data class GoalEditState(
    val goal: GoalEntity?, val saved: Money, val places: List<GoalPlace>, val today: LocalDate, val alert: Boolean = true,
    val parts: List<GoalPartView> = emptyList(), val lines: List<GoalLineEntity> = emptyList(), val unplaced: Money = Money.ZERO,
    /** The most this goal can have in each place, after emergency money and other goals (R13-1e). */
    val rooms: Map<String, Money?> = emptyMap(), val salaryName: String? = null,
)

/** One place on the form: rupees or a share of it. */
data class SrcRow(val place: GoalPlace, val pct: Boolean, val text: String)

/** One set-aside line on the form. */
data class LineRow(val id: Long, val amount: String, val unit: Every, val day: Int, val fromSalary: Boolean, val place: GoalPlace?, val startDate: String?)

class GoalEditVm(val repo: Repo, val id: Long, val ctx: Context) : ViewModel() {
    val state = kotlinx.coroutines.flow.MutableStateFlow<GoalEditState?>(null)
    val error = kotlinx.coroutines.flow.MutableStateFlow<String?>(null)
    init {
        viewModelScope.launch {
            val d = repo.goalEditData(id)
            state.value = GoalEditState(d.goal, d.saved, d.places, repo.clock.today(), d.alert, d.parts, d.lines, d.unplaced, d.rooms, d.salaryName)
        }
    }
    fun save(g: GoalEntity, sources: List<SourcePlan>, unplaced: Money, lines: List<GoalLineEntity>, alert: Boolean, done: () -> Unit) = viewModelScope.launch {
        val r = repo.saveGoalFull(g, sources, unplaced, lines)
        if (r.error != null) { error.value = r.error; return@launch }
        repo.setGoalAlert(r.id, alert)
        app.trackit.sms.Notifier.goals(ctx, repo)
        done()
    }
    fun delete(done: () -> Unit) = viewModelScope.launch { if (id > 0) repo.deleteGoal(id); done() }
}

@Composable
fun GoalEditRoute(vm: GoalEditVm, back: () -> Unit, deleted: () -> Unit) {
    val s by vm.state.collectAsStateWithLifecycle()
    val err by vm.error.collectAsStateWithLifecycle()
    val st = s ?: return
    GoalEditScreen(st, back, { g, src, unplaced, lines, alert -> vm.save(g, src, unplaced, lines, alert, back) }, { vm.delete(deleted) }, vm.repo, err)
}

private fun amountText(m: Money?): String = m?.takeIf { it.paise > 0 }?.toBigDecimal()?.stripTrailingZeros()?.toPlainString() ?: ""

private fun pctText(bp: Int): String = java.math.BigDecimal(bp).movePointLeft(2).stripTrailingZeros().toPlainString()

private fun placeLabel(p: GoalPlace): String = p.name + (p.value?.let { v -> " · " + Rupees.format(v) } ?: "")

/** What a place row asks for, in rupees. */
private fun SrcRow.want(): Money? = if (pct) {
    text.toBigDecimalOrNull()?.let { pc -> place.value?.let { v -> Money(v.toBigDecimal().multiply(pc).movePointLeft(2).movePointRight(2).toLong()) } }
} else Money.parse(text)

@Composable
fun GoalEditScreen(
    s: GoalEditState, back: () -> Unit, save: (GoalEntity, List<SourcePlan>, Money, List<GoalLineEntity>, Boolean) -> Unit, delete: () -> Unit,
    repo: Repo? = null, error: String? = null,
) {
    val g0 = s.goal
    var name by remember { mutableStateOf(g0?.name ?: "") }
    var target by remember { mutableStateOf(amountText(g0?.targetPaise?.let(::Money))) }
    var date by remember { mutableStateOf(g0?.targetDate?.let { runCatching { LocalDate.parse(it) }.getOrNull() }) }
    val rows = remember {
        mutableStateListOf<SrcRow>().apply {
            for (p in s.parts) add(SrcRow(s.places.firstOrNull { it.holding == p.place.holding && it.id == p.place.id } ?: p.place, p.percentBp != null,
                if (p.percentBp != null) pctText(p.percentBp) else amountText(p.rupees)))
        }
    }
    var unplaced by remember { mutableStateOf(amountText(if (g0 == null) s.saved else s.unplaced)) }
    val lines = remember {
        mutableStateListOf<LineRow>().apply {
            for (l in s.lines.filter { it.amountPaise > 0 }) add(LineRow(
                l.id, amountText(Money(l.amountPaise)), runCatching { Every.valueOf(l.unit) }.getOrDefault(Every.MONTH), l.dayOfMonth, l.fromSalary,
                l.sourceId?.let { sid -> s.places.firstOrNull { it.holding == l.holding && it.id == sid } }, l.startDate,
            ))
            if (isEmpty()) add(LineRow(0, "", Every.MONTH, s.today.dayOfMonth, false, null, null))
        }
    }
    var remind by remember { mutableStateOf(g0?.remind ?: true) }
    var remindDay by remember { mutableStateOf(g0?.let { remindDayOf(it) } ?: 1) }
    var alert by remember { mutableStateOf(s.alert) }
    var pickRemind by remember { mutableStateOf(false) }
    var pickPlace by remember { mutableStateOf<Int?>(null) }   // -1: a new place
    var pickDate by remember { mutableStateOf(false) }
    var pickDay by remember { mutableStateOf<Int?>(null) }
    var pickFrom by remember { mutableStateOf<Int?>(null) }
    var deleting by remember { mutableStateOf(false) }
    // R13-1e: each place is checked against what is free in it for this goal.
    val notes = rows.map { r ->
        val k = placeKey(r.place.holding, r.place.id)
        val room = s.rooms[k]
        val w = r.want()
        val pc = if (r.pct) r.text.toBigDecimalOrNull() else null
        when {
            r.pct && (pc == null || pc.signum() <= 0 || pc > java.math.BigDecimal(100)) -> "Type a share above 0% and up to 100%" to true
            w != null && room != null && w > room -> "Only ${Rupees.format(room)} is free here for this goal" to true
            room != null -> ((if (r.pct && w != null) Rupees.format(w) + " today · " else "") + Rupees.format(room) + " free here for this goal") to false
            else -> "" to false
        }
    }
    val blocked = notes.any { it.second }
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
        }
        // R13-1: where the money sits, in one or more places, each in rupees or as a share.
        Caption("Where the money sits")
        RowsCard(Modifier.testTag("goal_sources")) {
            if (rows.isEmpty()) Box(Modifier.testTag("goal_place")) {
                Row3("Where it sits", "Not tied to one account", onClick = { pickPlace = -1 }) { Chev() }
            }
            for ((i, r) in rows.withIndex()) {
                if (i > 0) Hairline()
                Column(Modifier.padding(vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(Modifier.testTag(if (i == 0) "goal_place" else "goal_src_place_$i")) {
                        Row3(if (i == 0) "Where it sits" else "Also in", placeLabel(r.place), onClick = { pickPlace = i }) {
                            Text(
                                "Remove", style = T.labelM, color = Ink.warning,
                                modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(role = Role.Button) {
                                    val w = rows[i].want()
                                    rows.removeAt(i)
                                    if (w != null && w.paise > 0) unplaced = amountText(Money((Money.parse(unplaced) ?: Money.ZERO).paise + w.paise))
                                }.padding(8.dp).testTag("goal_src_del_$i"),
                            )
                            Chev()
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Segmented(listOf("₹", "%"), if (r.pct) 1 else 0, { j -> rows[i] = rows[i].copy(pct = j == 1, text = "") }, Modifier.width(112.dp).testTag("goal_src_mode_$i"))
                        InkField(
                            r.text, { t -> rows[i] = rows[i].copy(text = if (rows[i].pct) t.filter { c -> c.isDigit() || c == '.' }.take(6) else app.trackit.ui.component.IndianGrouping.clean(t)) },
                            if (r.pct) "e.g. 40" else "e.g. 50,000", Modifier.weight(1f).testTag("goal_src_amt_$i"), keyboard = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        )
                    }
                    val (note, bad) = notes[i]
                    if (note.isNotEmpty()) Text(note, style = T.small, color = if (bad) Ink.warning else Ink.textMuted, modifier = Modifier.testTag("goal_src_note_$i"))
                }
            }
            if (rows.isNotEmpty()) {
                Hairline()
                Box(Modifier.testTag("goal_src_add")) {
                    Row3("Add another place", "Part of the goal can sit somewhere else", lead = { Tile("plus", Ink.wealth) }, onClick = { pickPlace = -1 })
                }
            }
        }
        if (rows.isEmpty() || (Money.parse(unplaced)?.paise ?: 0L) > 0) {
            Caption(if (rows.isEmpty()) (if (g0 == null) "Already set aside" else "Set aside so far") else "Set aside, not in one place")
            InkField(unplaced, { unplaced = app.trackit.ui.component.IndianGrouping.clean(it) }, "0", Modifier.testTag("goal_saved_now"), keyboard = KeyboardOptions(keyboardType = KeyboardType.Decimal))
        }
        Text("No money moves. A goal only marks part of these as set aside, so your net worth stays the same.", style = T.small, color = Ink.textMuted)
        // R13-3: one or more regular set-asides, each with its own day and where it comes from.
        Caption("Set aside regularly (optional)")
        for ((i, ln) in lines.withIndex()) {
            val first = i == 0
            val body: @Composable () -> Unit = {
                Column(Modifier.padding(vertical = if (first) 0.dp else 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    InkField(
                        ln.amount, { t -> lines[i] = lines[i].copy(amount = app.trackit.ui.component.IndianGrouping.clean(t)) }, "e.g. 5,000",
                        Modifier.testTag(if (first) "goal_repeat" else "goal_line_amt_$i"), keyboard = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    )
                    if (Money.parsePositive(ln.amount) != null) {
                        Segmented(listOf("Every week", "Every month", "Every year"), when (ln.unit) { Every.WEEK -> 0; Every.YEAR -> 2; else -> 1 }, { j ->
                            lines[i] = lines[i].copy(unit = when (j) { 0 -> Every.WEEK; 2 -> Every.YEAR; else -> Every.MONTH })
                        }, Modifier.testTag(if (first) "goal_unit" else "goal_line_unit_$i"))
                        if (ln.unit == Every.MONTH) RowsCard(Modifier.testTag(if (first) "goal_day" else "goal_line_day_$i")) {
                            Row3("On", DayRule.label(ln.day), onClick = { pickDay = i }) { Chev() }
                        }
                        RowsCard(Modifier.testTag("goal_line_from_$i")) {
                            Row3(
                                "From",
                                when {
                                    ln.fromSalary -> "Salary" + (s.salaryName?.let { " (set aside in $it)" } ?: "")
                                    ln.place != null -> ln.place.name
                                    else -> "Not set"
                                },
                                onClick = { pickFrom = i },
                            ) { Chev() }
                        }
                        // R13-3e: with more than one line, each can be paused on its own.
                        if (lines.size > 1 && ln.id > 0 && repo != null) SkipEditor(repo, lineSkipKey(ln.id), s.today, "set-asides", tagPrefix = "gl${i}_", caption = "Skip this one for a while")
                    }
                    if (!first) Text(
                        "Remove this set-aside", style = T.labelM, color = Ink.warning,
                        modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(role = Role.Button) { lines.removeAt(i) }.padding(8.dp).testTag("goal_line_del_$i"),
                    )
                }
            }
            if (first) body() else RowsCard(Modifier.testTag("goal_line_card_$i")) { body() }
        }
        if (Money.parsePositive(lines.firstOrNull()?.amount ?: "") != null) {
            SecondaryButton("Add another set-aside", { lines += LineRow(0, "", Every.MONTH, s.today.dayOfMonth, false, null, null) }, Modifier.fillMaxWidth().testTag("goal_line_add"))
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
        if (error != null) Text(error, style = T.label, color = Ink.warning, modifier = Modifier.testTag("goal_form_error"))
        val t = Money.parsePositive(target)
        val ok = name.isNotBlank() && t != null && !blocked
        PrimaryButton("Save", {
            val g = (g0 ?: GoalEntity(name = name, targetPaise = 0, holding = false)).copy(
                name = name.trim(), targetPaise = t!!.paise, targetDate = date?.toString(), remind = remind, remindDay = remindDay,
            )
            val plans = rows.map { r ->
                val bp = if (r.pct) r.text.toBigDecimalOrNull()?.movePointRight(2)?.setScale(0, java.math.RoundingMode.HALF_UP)?.toInt() else null
                SourcePlan(r.place.holding, r.place.id, bp, if (r.pct) null else (Money.parse(r.text) ?: Money.ZERO))
            }
            val ls = lines.mapNotNull { r ->
                val a = Money.parsePositive(r.amount) ?: return@mapNotNull null
                GoalLineEntity(
                    id = r.id, goalId = g0?.id ?: 0, amountPaise = a.paise, unit = r.unit.name, step = 1, dayOfMonth = r.day,
                    startDate = r.startDate, fromSalary = r.fromSalary, holding = r.place?.holding ?: false, sourceId = if (r.fromSalary) null else r.place?.id,
                )
            }
            save(g, plans, Money.parse(unplaced) ?: Money.ZERO, ls, alert)
        }, Modifier.fillMaxWidth().testTag("goal_save"), enabled = ok)
        if (g0 != null) SecondaryButton("Delete goal", { deleting = true }, Modifier.fillMaxWidth().testTag("goal_form_delete"), color = Ink.warning)
        Spacer(Modifier.padding(bottom = 24.dp))
    }
    pickPlace?.let { idx ->
        val taken = rows.filterIndexed { j, _ -> j != idx }.map { placeKey(it.place.holding, it.place.id) }.toSet()
        val options = listOf<GoalPlace?>(null) + s.places.filter { placeKey(it.holding, it.id) !in taken }
        PickerDialog("Where it sits", options, { p -> p?.let(::placeLabel) ?: "Not tied to one account" }, { p ->
            when {
                p == null && idx >= 0 -> {
                    val w = rows[idx].want()
                    rows.removeAt(idx)
                    if (w != null && w.paise > 0) unplaced = amountText(Money((Money.parse(unplaced) ?: Money.ZERO).paise + w.paise))
                }
                p != null && idx >= 0 -> rows[idx] = rows[idx].copy(place = p)
                p != null -> {
                    // The first place takes what was set aside without a place, so nothing is lost.
                    val carry = if (rows.isEmpty()) unplaced else ""
                    rows += SrcRow(p, false, carry)
                    if (carry.isNotEmpty()) unplaced = ""
                }
            }
            pickPlace = null
        }, { pickPlace = null })
    }
    if (pickDate) DatePick(date ?: s.today.plusMonths(6), { date = it; pickDate = false }, { pickDate = false }, "Wanted by")
    pickDay?.let { i -> PickerDialog("On which day", DayRule.choices, { DayRule.label(it) }, { d -> lines[i] = lines[i].copy(day = d); pickDay = null }, { pickDay = null }) }
    pickFrom?.let { i ->
        val salary: GoalPlace? = null
        val options = listOf("none", "salary") + s.places.map { placeKey(it.holding, it.id) }
        PickerDialog("Where it comes from", options, { k ->
            when (k) {
                "none" -> "Not set"
                "salary" -> "Salary" + (s.salaryName?.let { " (set aside in $it)" } ?: "")
                else -> s.places.firstOrNull { placeKey(it.holding, it.id) == k }?.let(::placeLabel) ?: k
            }
        }, { k ->
            lines[i] = when (k) {
                "none" -> lines[i].copy(fromSalary = false, place = salary)
                "salary" -> lines[i].copy(fromSalary = true, place = null)
                else -> lines[i].copy(fromSalary = false, place = s.places.firstOrNull { placeKey(it.holding, it.id) == k })
            }
            pickFrom = null
        }, { pickFrom = null })
    }
    if (pickRemind) PickerDialog("Remind me on", DayRule.choices, { DayRule.label(it).substringBefore(" (") }, { remindDay = it; pickRemind = false }, { pickRemind = false })
    if (deleting) ConfirmDialog(
        "Delete ${g0?.name ?: "goal"}?", "The money stays where it is. Only the goal and its progress go.", "Delete",
        { deleting = false; delete() }, { deleting = false }, danger = true,
    )
}
