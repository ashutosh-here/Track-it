package app.trackit.ui.screen

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDefaults
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.trackit.core.format.Rupees
import app.trackit.core.model.Money
import app.trackit.core.wealth.WealthMath
import app.trackit.core.wealth.AtMaturity
import app.trackit.core.wealth.Liquidity
import app.trackit.core.wealth.Tenure
import app.trackit.core.wealth.TenurePlan
import app.trackit.core.model.PaidFrom
import app.trackit.data.plan
import androidx.compose.ui.platform.testTag
import app.trackit.data.AccountEntity
import app.trackit.data.AssetGroup
import app.trackit.data.AssetTypeEntity
import app.trackit.data.Bus
import app.trackit.data.HoldingEntity
import app.trackit.data.RecurringEntity
import app.trackit.data.RecurringKind
import app.trackit.data.Repo
import app.trackit.data.recordSnapshot
import app.trackit.data.backfillHistory
import app.trackit.data.Settings
import app.trackit.ui.component.BottomActions
import app.trackit.ui.component.CapsLabel
import app.trackit.ui.component.ConfirmDialog
import app.trackit.ui.component.Divider
import app.trackit.ui.component.FieldRow
import app.trackit.ui.component.Fmt
import app.trackit.ui.component.IndianGrouping
import app.trackit.ui.component.InkCard
import app.trackit.ui.component.InkField
import app.trackit.ui.component.LinkButton
import app.trackit.ui.component.PickerDialog
import app.trackit.ui.component.PrimaryButton
import app.trackit.ui.component.ScreenFrame
import app.trackit.ui.component.Segmented
import app.trackit.ui.component.ToggleRow
import app.trackit.ui.component.TopBar
import app.trackit.ui.theme.Ink
import app.trackit.ui.theme.T
import app.trackit.ui.theme.TrackitIcons
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

/** How often a repeating amount comes (R7-1). */
enum class Often(val label: String, val unit: String, val step: Int) {
    WEEKLY("Weekly", "WEEK", 1), MONTHLY("Monthly", "MONTH", 1), QUARTERLY("Every 3 months", "MONTH", 3),
    HALF_YEARLY("Every 6 months", "MONTH", 6), YEARLY("Yearly", "YEAR", 1), CUSTOM("Custom", "MONTH", 2);

    companion object {
        fun of(unit: String, step: Int): Often = when {
            unit == "WEEK" && step == 1 -> WEEKLY
            unit == "YEAR" && step == 1 -> YEARLY
            unit == "MONTH" && step == 1 -> MONTHLY
            unit == "MONTH" && step == 3 -> QUARTERLY
            unit == "MONTH" && step == 6 -> HALF_YEARLY
            else -> CUSTOM
        }
    }
}

data class AssetForm(
    val id: Long = 0,
    val typeId: Long = 0,
    val name: String = "",
    /** R7-1: every type can repeat. */
    val sip: Boolean = false,
    val sipAmount: String = "",
    val sipDay: Int = 5,
    val often: Often = Often.MONTHLY,
    /** For a custom schedule: every [customStep] [customUnit]s. */
    val customStep: Int = 2,
    val customUnit: String = "MONTH",
    val accountId: Long? = null,
    /** R7-6, R7-7: from a bank, or cut from salary before take-home. */
    val paidFrom: PaidFrom = PaidFrom.BANK,
    val invested: String = "",
    val worth: String = "",
    val units: String = "",
    /** R7-2, R7-3: start, tenure and maturity, kept in step. */
    val plan: TenurePlan = TenurePlan(null, null, null),
    val rate: String = "",
    /** R13-6: his own estimate of the yearly return, for projections only. */
    val expect: String = "",
    val reachable: Boolean = false,
    /** Part counted as emergency money; empty means all of it (R7-14). */
    val emergencyAmount: String = "",
    /** Days to take it out; null means the type's usual (R7-17). */
    val reachDays: Int? = null,
    val notes: String = "",
    val original: HoldingEntity? = null,
    val originalSip: RecurringEntity? = null,
    val lastWorth: Money? = null,
) {
    val investedMoney: Money get() = Money.parse(invested) ?: Money.ZERO
    val worthMoney: Money? get() = Money.parse(worth)
    val sipMoney: Money? get() = Money.parsePositive(sipAmount)
    val rateBp: Int? get() = rate.toBigDecimalOrNull()?.movePointRight(2)?.toInt()?.takeIf { it > 0 }
    val expectBp: Int? get() = expect.toBigDecimalOrNull()?.movePointRight(2)?.toInt()?.takeIf { it in -9_999..99_999 && it != 0 }
    val maturity: LocalDate? get() = plan.maturity
    val unit: String get() = if (often == Often.CUSTOM) customUnit else often.unit
    val step: Int get() = if (often == Often.CUSTOM) customStep else often.step
    val oftenLabel: String get() = if (often != Often.CUSTOM) often.label else "Every $customStep ${when (customUnit) { "WEEK" -> "weeks"; "YEAR" -> "years"; "DAY" -> "days"; else -> "months" }}"
}

data class AssetEditState(
    val form: AssetForm = AssetForm(),
    val type: AssetTypeEntity? = null,
    val accounts: List<AccountEntity> = emptyList(),
    val reminder: Boolean = true,
    val today: LocalDate = LocalDate.now(),
    val done: Boolean = false,
) {
    val market get() = type?.group == AssetGroup.MARKET
    fun has(field: String) = type?.fields?.split(',')?.map { it.trim() }?.contains(field) == true
    val banks get() = accounts.filter { it.kind == app.trackit.core.model.AccountKind.BANK || it.kind == app.trackit.core.model.AccountKind.CASH || it.kind == app.trackit.core.model.AccountKind.WALLET }
    val canSave get() = type != null && form.name.isNotBlank() && (!form.sip || form.sipMoney != null) &&
        (form.investedMoney.paise > 0 || form.worthMoney != null || form.sip) &&
        (form.plan.at != AtMaturity.TO_ACCOUNT || form.plan.toAccountId != null)
    val usualDays get() = Liquidity.defaultDays(type?.name ?: "", form.name)
    val days get() = form.reachDays ?: usualDays

    /** WL-8: what a deposit grows to by its maturity date, at its rate, with any monthly instalment. */
    val maturityValue: Money? get() {
        val m = form.maturity ?: return null
        val r = form.rateBp ?: return null
        val start = form.plan.start ?: form.original?.createdAt?.takeIf { it > 0 }?.let { Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate() } ?: today
        if (!m.isAfter(start)) return null
        return WealthMath.maturity(form.investedMoney, r, start, m, if (form.sip && form.often == Often.MONTHLY) form.sipMoney else null)
    }
}

/** WL-3, WL-4, WL-5, WL-8, R7-1..R7-7, R7-14, R7-17: add or edit something the owner holds. */
class AssetEditVm(val repo: Repo, private val bus: Bus, id: Long, typeId: Long) : ViewModel() {
    private val form = MutableStateFlow(AssetForm(typeId = typeId))
    private val type = MutableStateFlow<AssetTypeEntity?>(null)
    private val done = MutableStateFlow(false)

    val state: StateFlow<AssetEditState> = combine(form, type, repo.observeAccounts(), repo.observeSettings(), done) { f, t, a, s, d ->
        AssetEditState(f, t, a.filter { !it.archived }, s[Settings.VALUE_REMINDER] != "0", repo.today(), d)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AssetEditState())

    init {
        viewModelScope.launch {
            if (id != 0L) {
                val h = repo.holding(id) ?: return@launch
                val last = repo.holdingValues(id).lastOrNull()?.let { Money(it.valuePaise) }
                val sip = repo.sipFor(id)
                val t = repo.assetType(h.assetTypeId)
                type.value = t
                val often = sip?.let { Often.of(it.unit, if (it.unit == "MONTH") maxOf(it.everyMonths, it.step) else it.step) } ?: Often.MONTHLY
                form.value = AssetForm(
                    id = h.id, typeId = h.assetTypeId, name = h.name,
                    sip = sip != null && !sip.paused, sipAmount = sip?.let { plain(Money(it.amountPaise)) } ?: "",
                    sipDay = sip?.dayOfMonth ?: 5, often = often,
                    customStep = sip?.let { if (it.unit == "MONTH") maxOf(it.everyMonths, it.step) else it.step } ?: 2, customUnit = sip?.unit ?: "MONTH",
                    accountId = sip?.accountId, paidFrom = sip?.let { PaidFrom.parse(it.paidFrom) } ?: PaidFrom.defaultFor(t?.name ?: ""),
                    invested = plain(Money(h.investedPaise)), worth = last?.let(::plain) ?: "",
                    units = h.units ?: "", plan = h.plan(),
                    rate = h.rateBp?.let { BigDecimal(it).movePointLeft(2).stripTrailingZeros().toPlainString() } ?: "",
                    expect = h.expectBp?.let { BigDecimal(it).movePointLeft(2).stripTrailingZeros().toPlainString() } ?: "",
                    reachable = h.reachable, emergencyAmount = h.emergencyPaise?.let { plain(Money(it)) } ?: "", reachDays = h.liquidityDays,
                    notes = h.notes, original = h, originalSip = sip, lastWorth = last,
                )
            } else {
                val t = repo.assetType(typeId)
                type.value = t
                form.update {
                    it.copy(
                        sip = t?.group == AssetGroup.MARKET && t.name.contains("fund", ignoreCase = true),
                        reachable = t?.group == AssetGroup.DEPOSITS,
                        sipDay = repo.today().dayOfMonth,
                        paidFrom = PaidFrom.defaultFor(t?.name ?: ""),
                        plan = TenurePlan(repo.today(), null, null),
                    )
                }
            }
        }
    }

    private fun plain(m: Money) = m.toBigDecimal().stripTrailingZeros().toPlainString()

    fun update(f: (AssetForm) -> AssetForm) = form.update(f)
    fun plan(f: (TenurePlan) -> TenurePlan) = form.update { it.copy(plan = f(it.plan)) }

    fun reminder(on: Boolean) = viewModelScope.launch { repo.putSetting(Settings.VALUE_REMINDER, if (on) "1" else "0") }

    fun save() {
        val s = state.value
        val f = s.form
        val t = s.type ?: return
        if (!s.canSave) return
        viewModelScope.launch {
            val p = f.plan
            val h = (f.original ?: HoldingEntity(assetTypeId = t.id, name = "", investedPaise = 0)).copy(
                name = f.name.trim(), investedPaise = f.investedMoney.paise,
                units = f.units.trim().ifBlank { null }, maturityDate = p.maturity?.toString(), rateBp = f.rateBp, expectBp = f.expectBp,
                reachable = f.reachable, notes = f.notes.trim(),
                startDate = p.start?.toString(), tenureMonths = p.months, atMaturity = if (p.maturity == null) AtMaturity.NONE.name else p.at.name,
                reinvestMonths = p.reinvestMonths, maturityAccountId = p.toAccountId,
                liquidityDays = f.reachDays?.takeIf { it != s.usualDays },
                emergencyPaise = if (f.reachable) Money.parsePositive(f.emergencyAmount)?.paise else null,
                // A new maturity date is handled when it comes, even if an older one was.
                maturedThrough = f.original?.maturedThrough?.takeIf { old -> p.maturity == null || old >= p.maturity.toString() },
            )
            val worth = f.worthMoney?.takeIf { f.original == null || it != f.lastWorth }
            val today = repo.today()
            val sip = when {
                f.sip && f.sipMoney != null -> {
                    val o = f.originalSip
                    val m = f.sipMoney!!
                    val same = o != null && o.amountPaise == m.paise && o.dayOfMonth == f.sipDay && o.unit == f.unit && (if (f.unit == "MONTH") o.everyMonths == f.step else o.step == f.step) && !o.paused
                    // The amount invested so far already covers today, so a new or changed schedule starts tomorrow.
                    val end = p.maturity?.toString()
                    (o ?: RecurringEntity(name = h.name, kind = RecurringKind.INVESTMENT, amountPaise = m.paise, dayOfMonth = f.sipDay, startDate = ""))
                        .copy(
                            name = h.name, amountPaise = m.paise, dayOfMonth = f.sipDay, unit = f.unit, step = if (f.unit == "MONTH") 1 else f.step,
                            everyMonths = if (f.unit == "MONTH") f.step else 1,
                            accountId = if (f.paidFrom == PaidFrom.SALARY) null else f.accountId, paidFrom = f.paidFrom.name, paused = false,
                            startDate = if (same) o!!.startDate else today.plusDays(1).toString(), matchText = h.name.lowercase(), endDate = end,
                        )
                }
                f.originalSip != null && !f.originalSip.paused -> f.originalSip.copy(paused = true)
                else -> null
            }
            repo.saveHolding(h, worth, sip)
            repo.postDueRecurring()
            // R7-21: the older net worth points take this holding in at its opening value.
            runCatching { repo.recordSnapshot(); repo.backfillHistory() }
            bus.say(if (f.id == 0L) "${h.name} added" else "Saved")
            done.value = true
        }
    }

    fun delete() {
        val o = form.value.original ?: return
        viewModelScope.launch {
            repo.deleteHolding(o.id)
            runCatching { repo.recordSnapshot(); repo.backfillHistory() }
            bus.say("${o.name} deleted")
            done.value = true
        }
    }
}

@Composable
fun AssetEditRoute(vm: AssetEditVm, back: () -> Unit) {
    val s by vm.state.collectAsStateWithLifecycle()
    LaunchedEffect(s.done) { if (s.done) back() }
    AssetEditScreen(s, vm, back)
}

private val tenures: List<Int?> = listOf(null, 3, 6, 9, 12, 18, 24, 36, 60, 84, 120, 180)
private val reachChoices = listOf(0, 1, 2, 3, 5, 7, 15, 30, Liquidity.LOCKED)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AssetEditScreen(s: AssetEditState, vm: AssetEditVm, back: () -> Unit) {
    val f = s.form
    val t = s.type
    var picker by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf(false) }
    val isEdit = f.id != 0L
    val money = KeyboardOptions(keyboardType = KeyboardType.Decimal)
    val p = f.plan
    ScreenFrame(
        top = { TopBar(t?.name ?: "Add asset", back) },
        bottom = {
            BottomActions {
                PrimaryButton("Save", vm::save, enabled = s.canSave)
                if (isEdit) LinkButton("Delete", { confirm = true })
            }
        },
    ) {
        // R7-1: any wealth type can have a repeating amount.
        Segmented(listOf("Repeating", "One-time"), if (f.sip) 0 else 1, { i -> vm.update { it.copy(sip = i == 0) } }, Modifier.testTag("asset_repeat"))
        CapsLabel("Name")
        InkField(f.name, { n -> vm.update { it.copy(name = n) } }, if (s.market) "Fund or stock, e.g. Nifty 50 index fund" else "Name, e.g. ${t?.name ?: "Asset"} at SBI", Modifier.testTag("asset_name"))
        if (f.sip) {
            CapsLabel("Each time")
            InkField(f.sipAmount, { a -> vm.update { it.copy(sipAmount = IndianGrouping.clean(a)) } }, "Amount in ₹", Modifier.testTag("asset_sip_amount"), keyboard = money)
            InkCard(padding = PaddingValues(0.dp), modifier = Modifier.testTag("asset_schedule")) {
                Column {
                    FieldRow(TrackitIcons.Clock, "How often", f.oftenLabel, { picker = "often" })
                    Divider()
                    if (f.unit == "MONTH" || f.unit == "YEAR") FieldRow(TrackitIcons.Calendar, "On day", app.trackit.core.recurring.DayRule.label(f.sipDay).substringBefore(" ("), { picker = "day" })
                    else FieldRow(TrackitIcons.Calendar, "Starts", "Tomorrow, then every ${if (f.step > 1) "${f.step} " else ""}${if (f.unit == "WEEK") "week" else "day"}${if (f.step > 1) "s" else ""}", null)
                    Divider()
                    FieldRow(
                        TrackitIcons.Bank, "Paid from",
                        if (f.paidFrom == PaidFrom.SALARY) "Cut from salary" else s.accounts.firstOrNull { it.id == f.accountId }?.let(Lookups::accountName) ?: "Choose a bank",
                        { picker = "account" }, valueColor = if (f.paidFrom == PaidFrom.BANK && f.accountId == null) Ink.textMuted else Ink.text,
                    )
                }
            }
            Text(
                if (f.paidFrom == PaidFrom.SALARY) "Cut from your pay before take-home: it grows this holding and takes nothing from any bank or from what's left of your income."
                else "Each payment comes out of the bank and off what's left of your income. Its bank SMS is matched to it, so it's counted once, as investing.",
                style = T.small, color = Ink.textMuted, modifier = Modifier.testTag("asset_paid_note"),
            )
            // R11-9a: an existing SIP, RD or EPF instalment can be paused for a while.
            f.originalSip?.let { r -> SkipEditor(vm.repo, app.trackit.core.recurring.SkipWindows.keyFor(r.id), s.today, "instalments") }
        }
        CapsLabel("Invested so far")
        InkField(f.invested, { a -> vm.update { it.copy(invested = IndianGrouping.clean(a)) } }, "Amount in ₹", Modifier.testTag("asset_invested"), keyboard = money)
        CapsLabel("Worth today")
        InkField(f.worth, { a -> vm.update { it.copy(worth = IndianGrouping.clean(a)) } }, "Leave empty to use the amount invested", Modifier.testTag("asset_worth"), keyboard = money)
        if (s.has("units")) {
            CapsLabel("Units or quantity")
            InkField(f.units, { u -> vm.update { it.copy(units = u) } }, "e.g. 120.5 units or 10 g", keyboard = money)
        }
        if (s.has("rate")) {
            CapsLabel("Interest rate")
            InkField(f.rate, { r -> vm.update { it.copy(rate = IndianGrouping.clean(r)) } }, "% a year", keyboard = money)
        }
        // R13-6: every type can carry his own estimate of the yearly return. It is used only for projections.
        CapsLabel("Expected return (your estimate)")
        InkField(f.expect, { r -> vm.update { it.copy(expect = r.filter { ch -> ch.isDigit() || ch == '.' || ch == '-' }) } }, "% a year, optional", Modifier.testTag("asset_expect"), keyboard = money)
        val base = f.worthMoney ?: f.investedMoney
        val proj = if (base.paise > 0) WealthMath.project(base, f.expectBp, 5) else null
        Text(
            if (proj != null) "If it grows ${f.expect}% a year, about ${Rupees.format(proj)} in 5 years. This is only your estimate; it never changes the value or your net worth."
            else "Optional. Used only to show where it could be in a few years, never to change its value." + if (s.has("rate")) " The interest rate above is what the deposit pays." else "",
            style = T.small, color = if (proj != null) Ink.wealth else Ink.textMuted, modifier = Modifier.testTag("asset_expect_note"),
        )
        // R7-2, R7-3, R7-4: any holding can run for a set term, and the term says what happens at the end.
        CapsLabel("Term")
        InkCard(padding = PaddingValues(0.dp), modifier = Modifier.testTag("asset_term")) {
            Column {
                FieldRow(TrackitIcons.Calendar, "Starts", p.start?.let { Fmt.date(it, s.today) } ?: "Choose a date", { picker = "start" }, valueColor = if (p.start == null) Ink.textMuted else Ink.text)
                Divider()
                FieldRow(TrackitIcons.Clock, "Tenure", Tenure.label(p.months).takeIf { p.months != null || p.maturity == null } ?: "Until the date below", { picker = "tenure" })
                Divider()
                FieldRow(TrackitIcons.Clock, "Matures", p.maturity?.let { Fmt.date(it, s.today) } ?: "No end", { picker = "maturity" }, valueColor = if (p.maturity == null) Ink.textMuted else Ink.text)
                if (p.maturity != null) {
                    Divider()
                    FieldRow(null, "At maturity", when (p.at) { AtMaturity.NONE -> "Do nothing"; AtMaturity.REINVEST -> "Reinvest"; AtMaturity.TO_ACCOUNT -> "Add to an account" }, { picker = "at" })
                    if (p.at == AtMaturity.REINVEST) {
                        Divider()
                        FieldRow(null, "Reinvest for", p.reinvestMonths?.let(Tenure::label) ?: "Same tenure${p.months?.let { " (${Tenure.label(it)})" } ?: ""}", { picker = "reinvest" })
                    }
                    if (p.at == AtMaturity.TO_ACCOUNT) {
                        Divider()
                        FieldRow(TrackitIcons.Bank, "Into", s.accounts.firstOrNull { it.id == p.toAccountId }?.let(Lookups::accountName) ?: "Choose a bank", { picker = "matAccount" },
                            valueColor = if (p.toAccountId == null) Ink.textMuted else Ink.text)
                    }
                }
            }
        }
        val mat = p.maturity
        if (mat != null) Text(
            when (p.at) {
                AtMaturity.REINVEST -> "On ${Fmt.date(mat, s.today)} the matured amount becomes the new amount invested, for ${p.reinvestMonths?.let(Tenure::label) ?: "the same tenure"}, at the same rate until you change it."
                AtMaturity.TO_ACCOUNT -> "On ${Fmt.date(mat, s.today)} the matured amount moves into the bank you pick and this holding closes."
                AtMaturity.NONE -> "It shows as matured on ${Fmt.date(mat, s.today)}; nothing else changes."
            },
            style = T.small, color = Ink.textMuted, modifier = Modifier.testTag("asset_term_note"),
        )
        s.maturityValue?.let { Text("About ${Rupees.format(it)} at maturity, at ${f.rate}% compounded every quarter.", style = T.label, color = Ink.wealth) }
        InkCard(padding = PaddingValues(horizontal = 16.dp, vertical = 4.dp)) {
            Column {
                FieldRow(null, "Take out in", Liquidity.label(s.days, Liquidity.penalty(t?.name ?: "")) + if (f.reachDays == null) " (usual)" else "", { picker = "reach" }, chevron = true)
                Divider()
                ToggleRow("Emergency money", "Counts toward your emergency fund", f.reachable, { r -> vm.update { it.copy(reachable = r) } }, Modifier.testTag("asset_emergency"))
                if (f.reachable) {
                    InkField(f.emergencyAmount, { a -> vm.update { it.copy(emergencyAmount = IndianGrouping.clean(a)) } }, "Part to count, in ₹ (empty: all of it)", Modifier.padding(bottom = 8.dp).testTag("asset_emergency_amount"), keyboard = money)
                }
                Divider()
                ToggleRow("Remind me to update the value", "On the 1st of each month", s.reminder, { vm.reminder(it) })
            }
        }
        InkField(f.notes, { n -> vm.update { it.copy(notes = n) } }, "Notes, e.g. folio number or nominee", singleLine = false)
    }
    @Composable
    fun DatePick(initial: LocalDate?, onPick: (LocalDate) -> Unit) {
        val st = rememberDatePickerState(initialSelectedDateMillis = (initial ?: s.today).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli())
        DatePickerDialog(
            onDismissRequest = { picker = "" },
            confirmButton = {
                TextButton({
                    st.selectedDateMillis?.let { ms -> onPick(Instant.ofEpochMilli(ms).atZone(ZoneOffset.UTC).toLocalDate()) }
                    picker = ""
                }) { Text("Done", color = Ink.wealth) }
            },
            dismissButton = { TextButton({ picker = "" }) { Text("Cancel", color = Ink.textSecondary) } },
            colors = DatePickerDefaults.colors(containerColor = Ink.surfaceRaised),
        ) { DatePicker(st, colors = DatePickerDefaults.colors(containerColor = Ink.surfaceRaised, selectedDayContainerColor = Ink.wealth, selectedDayContentColor = Ink.onWealth)) }
    }
    when (picker) {
        "day" -> PickerDialog("On which day", app.trackit.core.recurring.DayRule.choices, { app.trackit.core.recurring.DayRule.label(it) }, { d -> vm.update { it.copy(sipDay = d) }; picker = "" }, { picker = "" })
        "often" -> PickerDialog("How often", Often.entries.toList(), { it.label }, { o -> vm.update { it.copy(often = o) }; picker = if (o == Often.CUSTOM) "custom" else "" }, { picker = "" })
        "custom" -> PickerDialog(
            "Repeat every", listOf(2 to "WEEK", 3 to "WEEK", 2 to "MONTH", 4 to "MONTH", 9 to "MONTH", 2 to "YEAR", 3 to "YEAR", 5 to "YEAR"),
            { (n, u) -> "$n ${when (u) { "WEEK" -> "weeks"; "YEAR" -> "years"; else -> "months" }}" },
            { (n, u) -> vm.update { it.copy(often = Often.CUSTOM, customStep = n, customUnit = u) }; picker = "" }, { picker = "" },
        )
        "account" -> PickerDialog(
            "Paid from", listOf<AccountEntity?>(null) + s.banks, { it?.let(Lookups::accountName) ?: "Cut from salary before take-home" },
            { a -> vm.update { it.copy(accountId = a?.id ?: it.accountId, paidFrom = if (a == null) PaidFrom.SALARY else PaidFrom.BANK) }; picker = "" }, { picker = "" },
        )
        "matAccount" -> PickerDialog("Matured amount goes into", s.banks, { Lookups.accountName(it) }, { a -> vm.plan { it.copy(toAccountId = a.id) }; picker = "" }, { picker = "" })
        "tenure" -> PickerDialog("Tenure", tenures, { Tenure.label(it) }, { m -> vm.plan { it.withMonths(m) }; picker = "" }, { picker = "" })
        "reinvest" -> PickerDialog("Reinvest for", listOf<Int?>(null) + tenures.filterNotNull(), { it?.let(Tenure::label) ?: "Same tenure" }, { m -> vm.plan { it.copy(reinvestMonths = m) }; picker = "" }, { picker = "" })
        "at" -> PickerDialog("At maturity", AtMaturity.entries.toList(), { when (it) { AtMaturity.NONE -> "Do nothing"; AtMaturity.REINVEST -> "Reinvest"; AtMaturity.TO_ACCOUNT -> "Add to an account" } }, { a -> vm.plan { it.copy(at = a) }; picker = "" }, { picker = "" })
        "reach" -> PickerDialog("How quickly can you take it out?", listOf<Int?>(null) + reachChoices, { it?.let { d -> Liquidity.label(d) } ?: "Usual for this type (${Liquidity.label(s.usualDays)})" }, { d -> vm.update { it.copy(reachDays = d) }; picker = "" }, { picker = "" })
        "start" -> DatePick(p.start) { d -> vm.plan { it.withStart(d) } }
        "maturity" -> DatePick(p.maturity ?: s.today.plusYears(1)) { d -> vm.plan { it.withMaturity(d) } }
    }
    if (confirm) ConfirmDialog(
        "Delete ${f.name}?", "Its value history goes too. A repeating amount that fed it keeps running, with no holding.", "Delete",
        { confirm = false; vm.delete() }, { confirm = false }, danger = true,
    )
}
