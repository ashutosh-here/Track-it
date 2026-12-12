package app.trackit.ui.screen

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.trackit.core.format.Rupees
import app.trackit.core.model.BudgetMode
import app.trackit.core.model.CategoryKind
import app.trackit.core.model.Money
import app.trackit.core.plan.FreeToSpend
import app.trackit.core.plan.MonthPlan
import app.trackit.core.plan.PlanMath
import app.trackit.data.Repo
import app.trackit.data.RecurringKind
import app.trackit.data.Settings
import app.trackit.ui.component.Amount
import app.trackit.ui.component.Bar
import app.trackit.ui.component.BottomActions
import app.trackit.ui.component.BottomBar
import app.trackit.ui.component.CapsLabel
import app.trackit.ui.component.Dot
import app.trackit.ui.component.IndianGrouping
import app.trackit.ui.component.InkCard
import app.trackit.ui.component.InkField
import app.trackit.ui.component.LinkButton
import app.trackit.ui.component.PlainIconButton
import app.trackit.ui.component.PrimaryButton
import app.trackit.ui.component.RoundIconButton
import app.trackit.ui.component.ScreenFrame
import app.trackit.ui.component.SplitBar
import app.trackit.ui.component.Tab
import app.trackit.ui.component.TextAction
import app.trackit.ui.component.TopBar
import app.trackit.ui.theme.Ink
import app.trackit.ui.theme.T
import app.trackit.ui.theme.TrackitIcons
import app.trackit.ui.theme.colorOf
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.YearMonth

data class BudgetLine(val name: String, val color: Color, val spent: Money, val budget: Money)

data class PlanState(
    val today: LocalDate,
    val plan: MonthPlan?,
    val free: FreeToSpend?,
    val bills: Money,
    val investments: Money,
    val dueThisWeek: Int,
    val budgets: List<BudgetLine>,
)

class PlanVm(repo: Repo) : ViewModel() {
    private val clock = repo.clock
    private val month = YearMonth.from(clock.today())

    val state: StateFlow<PlanState?> = combine(repo.observePlans(), repo.observeRecurring(), repo.observeMonth(month), repo.observeCategories()) { plans, rec, txns, cats ->
        val today = clock.today()
        val plan = PlanMath.planFor(month, plans)
        val rules = rec.map { it.rule }
        val fixed = Repo.fixedBills(rules, month)
        val items = MonthMath.spendItems(txns.map { it.txn }, clock)
        val free = plan?.let { PlanMath.freeToSpend(it.cap, fixed, PlanMath.flexibleSpent(items, month), today) }
        val byCat = PlanMath.spentByCategory(items, month)
        val due = rules.count { r ->
            if (r.paused) return@count false
            val next = app.trackit.core.recurring.Recurrence.nextDue(Repo.scheduleOf(r), today.minusDays(1))
            next != null && !next.isAfter(today.plusDays(7))
        }
        PlanState(
            today, plan, free, fixed, Repo.investments(rules, month), due,
            cats.filter { it.kind == CategoryKind.SPEND && it.budgetMode == BudgetMode.AMOUNT && it.budgetPaise != null }.map {
                BudgetLine(it.name, colorOf(it.color), byCat[it.id] ?: Money.ZERO, Money(it.budgetPaise!!))
            },
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
}

@Composable
fun PlanRoute(vm: PlanVm, go: (String) -> Unit, back: () -> Unit) {
    val s by vm.state.collectAsStateWithLifecycle()
    s?.let { PlanScreen(it, go, back) }
}

@Composable
fun PlanScreen(s: PlanState, go: (String) -> Unit, back: () -> Unit) {
    // Round 2: the budget page behind Home's "Details" (R2-29 moved Plan's tab to Insights).
    ScreenFrame {
        Row(Modifier.fillMaxWidth().padding(top = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            RoundIconButton(TrackitIcons.Back, "Back", back)
            Spacer(Modifier.width(12.dp))
            Text("Budget", style = T.title, color = Ink.text, modifier = Modifier.weight(1f))
            RoundIconButton(TrackitIcons.Tag, "Categories and tags", { go(Routes.CATEGORIES) })
            Spacer(Modifier.width(10.dp))
            RoundIconButton(TrackitIcons.Chart, "Monthly report", { go(Routes.report(YearMonth.from(s.today).minusMonths(1).toString())) })
        }
        FreeCard(s.free, s.plan != null, s.today, onClick = null, showFormula = true)
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Ink.surface).clickable(role = Role.Button) { go(Routes.RECURRING) }.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(TrackitIcons.Repeat, null, tint = Ink.wealth, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text("Repeats every month", style = T.bodyM, color = Ink.text)
                val due = if (s.dueThisWeek > 0) " · ${s.dueThisWeek} due this week" else ""
                Text("${Rupees.format(s.bills)} bills · ${Rupees.format(s.investments)} investments$due", style = T.small, color = Ink.textMuted)
            }
            Icon(TrackitIcons.ChevronRight, null, tint = Ink.textMuted, modifier = Modifier.size(18.dp))
        }
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 6.dp)) {
            CapsLabel("Flexible spending", Modifier.weight(1f))
            TextAction("Edit", { go(Routes.CATEGORIES) }, Ink.wealth)
        }
        if (s.budgets.isEmpty()) Text("Give categories a monthly budget to track them here.", style = T.label, color = Ink.textMuted)
        for (b in s.budgets) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(vertical = 4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Dot(b.color); Spacer(Modifier.width(8.dp))
                    Text(b.name, style = T.body, color = Ink.text, modifier = Modifier.weight(1f))
                    val over = b.spent > b.budget
                    Text(Rupees.format(b.spent), style = T.amountS, color = if (over) Ink.warning else Ink.text)
                    Text(" of ${Rupees.format(b.budget)}", style = T.amountS, color = Ink.textMuted)
                }
                Bar(PlanMath.progress(b.spent, b.budget), b.color, height = 4.dp)
            }
        }
        val p = s.plan
        InkCard(onClick = { go(Routes.SETUP_PLAN + "?edit=true") }) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(if (p == null) "Set your monthly plan" else "Income ${Rupees.format(p.income)}", style = T.bodyM, color = Ink.text, modifier = Modifier.weight(1f))
                Icon(TrackitIcons.Pencil, null, tint = Ink.wealth, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Edit", style = T.labelM, color = Ink.wealth)
            }
            if (p != null) {
                SplitBar(listOf(p.investPct.toDouble() to Ink.wealth, p.spendPct.toDouble() to Ink.spend, p.keepPct.toDouble() to Ink.cashBar))
                Row {
                    Text("Invest ${p.investPct}%", style = T.small, color = Ink.textSecondary, modifier = Modifier.weight(1f))
                    Text("Spend ${p.spendPct}%", style = T.small, color = Ink.textSecondary, modifier = Modifier.weight(1f))
                    Text("Keep ${p.keepPct}%", style = T.small, color = Ink.textSecondary)
                }
            }
        }
        Spacer(Modifier.height(8.dp))
    }
}

// ---------------- Plan editor (ON-4, PL-1) ----------------

data class PlanForm(val income: String = "", val cap: Long = 0, val invest: Long = 0, val loaded: Boolean = false) {
    val incomeRupees: Long get() = Money.parse(income)?.rupees ?: 0
    val keep: Long get() = (incomeRupees - cap - invest).coerceAtLeast(0)
    fun pct(x: Long): Int = if (incomeRupees <= 0) 0 else Math.round(x * 100.0 / incomeRupees).toInt()
}

class PlanEditVm(private val repo: Repo, private val onboarding: Boolean) : ViewModel() {
    val form = MutableStateFlow(PlanForm())
    val done = MutableStateFlow(false)

    init {
        viewModelScope.launch {
            val month = YearMonth.from(repo.today())
            val p = PlanMath.planFor(month, repo.plans())
            if (p != null) {
                val inc = p.income.rupees
                form.value = PlanForm(inc.toString(), p.cap.rupees, inc * p.investPct / 100, true)
            } else {
                // Use what is already known: salary-like income last month, repeating investments.
                val rules = repo.recurring().map { it.rule }
                val inv = Repo.investments(rules, month).rupees
                form.value = PlanForm("", 0, inv, true)
            }
        }
    }

    fun setIncome(s: String) = form.update {
        val f = it.copy(income = IndianGrouping.clean(s).substringBefore('.'))
        val inc = f.incomeRupees
        f.copy(cap = it.cap.coerceAtMost(inc), invest = it.invest.coerceAtMost((inc - it.cap.coerceAtMost(inc)).coerceAtLeast(0)))
    }
    fun setCap(v: Long) = form.update { it.copy(cap = v, invest = it.invest.coerceAtMost((it.incomeRupees - v).coerceAtLeast(0))) }
    fun setInvest(v: Long) = form.update { it.copy(invest = v.coerceAtMost((it.incomeRupees - it.cap).coerceAtLeast(0))) }

    fun save() {
        val f = form.value
        viewModelScope.launch {
            val inv = f.pct(f.invest); val sp = f.pct(f.cap)
            repo.savePlan(MonthPlan(YearMonth.from(repo.today()), Money.ofRupees(f.incomeRupees), Money.ofRupees(f.cap), inv, sp, (100 - inv - sp).coerceAtLeast(0)))
            if (onboarding) repo.putSetting(Settings.ONBOARDED, "1")
            done.value = true
        }
    }

    fun skip() {
        viewModelScope.launch { if (onboarding) repo.putSetting(Settings.ONBOARDED, "1"); done.value = true }
    }
}

@Composable
fun PlanEditRoute(vm: PlanEditVm, onboarding: Boolean, back: () -> Unit, finished: () -> Unit) {
    val f by vm.form.collectAsStateWithLifecycle()
    val done by vm.done.collectAsStateWithLifecycle()
    if (done) { androidx.compose.runtime.LaunchedEffect(Unit) { finished() }; return }
    if (f.loaded) PlanEditScreen(f, onboarding, back, vm::setIncome, vm::setCap, vm::setInvest, vm::save, vm::skip)
}

@Composable
fun PlanEditScreen(
    f: PlanForm, onboarding: Boolean, back: () -> Unit,
    setIncome: (String) -> Unit, setCap: (Long) -> Unit, setInvest: (Long) -> Unit, save: () -> Unit, skip: () -> Unit,
) {
    ScreenFrame(
        top = { if (onboarding) StepHeader(3, back) else TopBar("Monthly plan", back) },
        bottom = {
            BottomActions {
                PrimaryButton(if (onboarding) "Finish setup" else "Save plan", save, enabled = f.incomeRupees > 0 && f.cap > 0)
                if (onboarding) LinkButton("Skip for now", skip)
            }
        },
    ) {
        if (onboarding) {
            Text("Your monthly plan", style = T.title, color = Ink.text)
            Text("Every number here can be changed later from Plan.", style = T.body, color = Ink.textSecondary)
        } else Text("Changes apply from this month. Past months keep their own plan.", style = T.label, color = Ink.textSecondary)
        InkCard {
            Text("Monthly income", style = T.label, color = Ink.textSecondary)
            InkField(f.income, setIncome, "₹ take-home pay", style = T.amountL, keyboard = KeyboardOptions(keyboardType = KeyboardType.Number))
            Text("Salary and regular pay. Bonus and other income are added when they arrive.", style = T.small, color = Ink.textMuted)
        }
        val inc = f.incomeRupees.coerceAtLeast(0)
        InkCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Spending cap", style = T.label, color = Ink.textSecondary, modifier = Modifier.weight(1f))
                Amount(Money.ofRupees(f.cap), T.amountM, Ink.spend)
            }
            Text("Drag to change", style = T.small, color = Ink.textMuted)
            RupeeSlider(f.cap, inc, setCap, Ink.spend)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Invest", style = T.label, color = Ink.textSecondary, modifier = Modifier.weight(1f))
                Amount(Money.ofRupees(f.invest), T.amountM, Ink.wealth)
            }
            RupeeSlider(f.invest, (inc - f.cap).coerceAtLeast(0), setInvest, Ink.wealth)
            SplitBar(listOf(f.invest.toDouble() to Ink.wealth, f.cap.toDouble() to Ink.spend, f.keep.toDouble() to Ink.cashBar))
            for ((label, amount, color) in listOf(Triple("Invest", f.invest, Ink.wealth), Triple("Spend", f.cap, Ink.spend), Triple("Keep in bank", f.keep, Ink.cashBar))) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.heightIn(min = 28.dp)) {
                    Box(Modifier.size(10.dp).clip(RoundedCornerShape(3.dp)).background(color))
                    Spacer(Modifier.width(10.dp))
                    Text(label, style = T.body, color = Ink.text, modifier = Modifier.weight(1f))
                    Text(Rupees.format(Money.ofRupees(amount)), style = T.amountS, color = Ink.text)
                    Text("  ${f.pct(amount)}%", style = T.amountS, color = Ink.textMuted)
                }
            }
        }
        Spacer(Modifier.height(8.dp))
    }
}

/** A slider in steps of ₹500. */
@Composable
fun RupeeSlider(value: Long, max: Long, onChange: (Long) -> Unit, color: Color) {
    val top = max.coerceAtLeast(1).toFloat()
    Slider(
        value = value.coerceIn(0, max).toFloat(), valueRange = 0f..top,
        onValueChange = { v -> onChange(((v / 500f).toLong() * 500).coerceAtMost(max)) },
        colors = SliderDefaults.colors(thumbColor = color, activeTrackColor = color, inactiveTrackColor = Ink.surfaceSelected, activeTickColor = Color.Transparent, inactiveTickColor = Color.Transparent),
        enabled = max > 0,
    )
}

/** "Step n of 3" header for onboarding. */
@Composable
fun StepHeader(step: Int, back: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
        Box(Modifier.padding(top = 6.dp)) { PlainIconButton(TrackitIcons.Back, "Back", back) }
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            for (i in 1..3) Box(Modifier.weight(1f).height(4.dp).clip(RoundedCornerShape(2.dp)).background(if (i <= step) Ink.wealth else Ink.surfaceSelected))
        }
        Text("Step $step of 3", style = T.small, color = Ink.textMuted, modifier = Modifier.padding(top = 10.dp, bottom = 8.dp))
    }
}
