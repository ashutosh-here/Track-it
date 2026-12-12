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
import app.trackit.data.AccountEntity
import app.trackit.data.AssetGroup
import app.trackit.data.AssetTypeEntity
import app.trackit.data.Bus
import app.trackit.data.HoldingEntity
import app.trackit.data.RecurringEntity
import app.trackit.data.RecurringKind
import app.trackit.data.Repo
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

data class AssetForm(
    val id: Long = 0,
    val typeId: Long = 0,
    val name: String = "",
    val sip: Boolean = false,
    val sipAmount: String = "",
    val sipDay: Int = 5,
    val accountId: Long? = null,
    val invested: String = "",
    val worth: String = "",
    val units: String = "",
    val maturity: LocalDate? = null,
    val rate: String = "",
    val reachable: Boolean = false,
    val notes: String = "",
    val original: HoldingEntity? = null,
    val originalSip: RecurringEntity? = null,
    val lastWorth: Money? = null,
) {
    val investedMoney: Money get() = Money.parse(invested) ?: Money.ZERO
    val worthMoney: Money? get() = Money.parse(worth)
    val sipMoney: Money? get() = Money.parsePositive(sipAmount)
    val rateBp: Int? get() = rate.toBigDecimalOrNull()?.movePointRight(2)?.toInt()?.takeIf { it > 0 }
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
    val canSave get() = type != null && form.name.isNotBlank() && (!form.sip || form.sipMoney != null) &&
        (form.investedMoney.paise > 0 || form.worthMoney != null || form.sip)

    /** WL-8: what a deposit grows to by its maturity date, at its rate, with any monthly instalment. */
    val maturityValue: Money? get() {
        val m = form.maturity ?: return null
        val r = form.rateBp ?: return null
        val start = form.original?.createdAt?.takeIf { it > 0 }?.let { Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate() } ?: today
        if (!m.isAfter(start)) return null
        return WealthMath.maturity(form.investedMoney, r, start, m, if (form.sip) form.sipMoney else null)
    }
}

/** WL-3, WL-4, WL-5, WL-8: add or edit something the user owns, optionally fed by a monthly SIP. */
class AssetEditVm(private val repo: Repo, private val bus: Bus, id: Long, typeId: Long) : ViewModel() {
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
                type.value = repo.assetType(h.assetTypeId)
                form.value = AssetForm(
                    id = h.id, typeId = h.assetTypeId, name = h.name,
                    sip = sip != null && !sip.paused, sipAmount = sip?.let { plain(Money(it.amountPaise)) } ?: "",
                    sipDay = sip?.dayOfMonth ?: 5, accountId = sip?.accountId,
                    invested = plain(Money(h.investedPaise)), worth = last?.let(::plain) ?: "",
                    units = h.units ?: "", maturity = h.maturityDate?.let { runCatching { LocalDate.parse(it) }.getOrNull() },
                    rate = h.rateBp?.let { BigDecimal(it).movePointLeft(2).stripTrailingZeros().toPlainString() } ?: "",
                    reachable = h.reachable, notes = h.notes, original = h, originalSip = sip, lastWorth = last,
                )
            } else {
                val t = repo.assetType(typeId)
                type.value = t
                form.update {
                    it.copy(
                        sip = t?.group == AssetGroup.MARKET && t.name.contains("fund", ignoreCase = true),
                        reachable = t?.group == AssetGroup.DEPOSITS,
                        sipDay = repo.today().dayOfMonth.coerceAtMost(28),
                    )
                }
            }
        }
    }

    private fun plain(m: Money) = m.toBigDecimal().stripTrailingZeros().toPlainString()

    fun update(f: (AssetForm) -> AssetForm) = form.update(f)

    fun reminder(on: Boolean) = viewModelScope.launch { repo.putSetting(Settings.VALUE_REMINDER, if (on) "1" else "0") }

    fun save() {
        val s = state.value
        val f = s.form
        val t = s.type ?: return
        if (!s.canSave) return
        viewModelScope.launch {
            val h = (f.original ?: HoldingEntity(assetTypeId = t.id, name = "", investedPaise = 0)).copy(
                name = f.name.trim(), investedPaise = f.investedMoney.paise,
                units = f.units.trim().ifBlank { null }, maturityDate = f.maturity?.toString(), rateBp = f.rateBp,
                reachable = f.reachable, notes = f.notes.trim(),
            )
            val worth = f.worthMoney?.takeIf { f.original == null || it != f.lastWorth }
            val today = repo.today()
            val sip = when {
                f.sip && f.sipMoney != null -> {
                    val o = f.originalSip
                    val m = f.sipMoney!!
                    val same = o != null && o.amountPaise == m.paise && o.dayOfMonth == f.sipDay && !o.paused
                    // The amount invested so far already covers today, so a new or changed SIP starts tomorrow.
                    (o ?: RecurringEntity(name = h.name, kind = RecurringKind.INVESTMENT, amountPaise = m.paise, dayOfMonth = f.sipDay, startDate = ""))
                        .copy(
                            name = h.name, amountPaise = m.paise, dayOfMonth = f.sipDay, accountId = f.accountId, paused = false,
                            startDate = if (same) o!!.startDate else today.plusDays(1).toString(), matchText = h.name.lowercase(),
                        )
                }
                f.originalSip != null && !f.originalSip.paused -> f.originalSip.copy(paused = true)
                else -> null
            }
            repo.saveHolding(h, worth, sip)
            repo.postDueRecurring()
            bus.say(if (f.id == 0L) "${h.name} added" else "Saved")
            done.value = true
        }
    }

    fun delete() {
        val o = form.value.original ?: return
        viewModelScope.launch {
            repo.deleteHolding(o.id)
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AssetEditScreen(s: AssetEditState, vm: AssetEditVm, back: () -> Unit) {
    val f = s.form
    val t = s.type
    var picker by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf(false) }
    val isEdit = f.id != 0L
    val money = KeyboardOptions(keyboardType = KeyboardType.Decimal)
    ScreenFrame(
        top = { TopBar(t?.name ?: "Add asset", back) },
        bottom = {
            BottomActions {
                PrimaryButton(if (f.sip && s.market) "Save SIP" else "Save", vm::save, enabled = s.canSave)
                if (isEdit) LinkButton("Delete", { confirm = true })
            }
        },
    ) {
        if (s.market) Segmented(listOf("SIP", "One-time"), if (f.sip) 0 else 1, { i -> vm.update { it.copy(sip = i == 0) } })
        CapsLabel("Name")
        InkField(f.name, { n -> vm.update { it.copy(name = n) } }, if (s.market) "Fund or stock, e.g. Nifty 50 index fund" else "Name, e.g. ${t?.name ?: "Asset"} at SBI")
        if (s.market && f.sip) {
            CapsLabel("Every month")
            InkField(f.sipAmount, { a -> vm.update { it.copy(sipAmount = IndianGrouping.clean(a)) } }, "Amount in ₹", keyboard = money)
            InkCard(padding = PaddingValues(0.dp)) {
                Column {
                    FieldRow(TrackitIcons.Calendar, "On day", ordinal(f.sipDay), { picker = "day" })
                    Divider()
                    FieldRow(TrackitIcons.Bank, "Paid from", s.accounts.firstOrNull { it.id == f.accountId }?.let(Lookups::accountName) ?: "Choose", { picker = "account" },
                        valueColor = if (f.accountId == null) Ink.textMuted else Ink.text)
                }
            }
            Text("Each instalment is matched to its SMS and counted as investing, not spending.", style = T.small, color = Ink.textMuted)
        }
        CapsLabel("Invested so far")
        InkField(f.invested, { a -> vm.update { it.copy(invested = IndianGrouping.clean(a)) } }, "Amount in ₹", keyboard = money)
        CapsLabel("Worth today")
        InkField(f.worth, { a -> vm.update { it.copy(worth = IndianGrouping.clean(a)) } }, "Leave empty to use the amount invested", keyboard = money)
        if (s.has("units")) {
            CapsLabel("Units or quantity")
            InkField(f.units, { u -> vm.update { it.copy(units = u) } }, "e.g. 120.5 units or 10 g", keyboard = money)
        }
        if (s.has("rate") || s.has("maturity")) InkCard(padding = PaddingValues(0.dp)) {
            Column {
                if (s.has("rate")) Row(Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
                    InkField(f.rate, { r -> vm.update { it.copy(rate = IndianGrouping.clean(r)) } }, "Interest rate, % a year", keyboard = money)
                }
                if (s.has("rate") && s.has("maturity")) Divider()
                if (s.has("maturity")) FieldRow(TrackitIcons.Clock, "Matures", f.maturity?.let { Fmt.date(it, s.today) } ?: "Choose a date", { picker = "maturity" },
                    valueColor = if (f.maturity == null) Ink.textMuted else Ink.text)
            }
        }
        s.maturityValue?.let { Text("About ${Rupees.format(it)} at maturity, at ${f.rate}% compounded every quarter.", style = T.label, color = Ink.wealth) }
        InkCard(padding = PaddingValues(horizontal = 16.dp, vertical = 4.dp)) {
            Column {
                ToggleRow("Emergency money", "You can reach it within a day; counts toward your emergency fund", f.reachable, { r -> vm.update { it.copy(reachable = r) } })
                Divider()
                ToggleRow("Remind me to update the value", "On the 1st of each month", s.reminder, { vm.reminder(it) })
            }
        }
        InkField(f.notes, { n -> vm.update { it.copy(notes = n) } }, "Notes, e.g. folio number or nominee", singleLine = false)
    }
    when (picker) {
        "day" -> PickerDialog("On which day", (1..28).toList(), { ordinal(it) }, { d -> vm.update { it.copy(sipDay = d) }; picker = "" }, { picker = "" })
        "account" -> PickerDialog("Paid from", listOf<AccountEntity?>(null) + s.accounts, { it?.let(Lookups::accountName) ?: "Not set" }, { a -> vm.update { it.copy(accountId = a?.id) }; picker = "" }, { picker = "" })
        "maturity" -> {
            val st = rememberDatePickerState(initialSelectedDateMillis = (f.maturity ?: s.today.plusYears(1)).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli())
            DatePickerDialog(
                onDismissRequest = { picker = "" },
                confirmButton = {
                    TextButton({
                        st.selectedDateMillis?.let { ms -> vm.update { it.copy(maturity = Instant.ofEpochMilli(ms).atZone(ZoneOffset.UTC).toLocalDate()) } }
                        picker = ""
                    }) { Text("Done", color = Ink.wealth) }
                },
                dismissButton = { TextButton({ picker = "" }) { Text("Cancel", color = Ink.textSecondary) } },
                colors = DatePickerDefaults.colors(containerColor = Ink.surfaceRaised),
            ) { DatePicker(st, colors = DatePickerDefaults.colors(containerColor = Ink.surfaceRaised, selectedDayContainerColor = Ink.wealth, selectedDayContentColor = Ink.onWealth)) }
        }
    }
    if (confirm) ConfirmDialog(
        "Delete ${f.name}?", "Its value history goes too. A SIP that fed it keeps running, with no holding.", "Delete",
        { confirm = false; vm.delete() }, { confirm = false }, danger = true,
    )
}
