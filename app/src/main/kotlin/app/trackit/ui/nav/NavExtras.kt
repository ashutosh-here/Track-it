package app.trackit.ui.nav

import app.trackit.ui.component.PeriodCode
import app.trackit.ui.screen.BreakdownRoute
import app.trackit.ui.screen.BreakdownVm
import app.trackit.ui.screen.ExportPdfRoute
import app.trackit.ui.screen.ExportVm
import app.trackit.ui.screen.LinksRoute
import app.trackit.ui.screen.LinksVm
import app.trackit.ui.screen.NotifyRoute
import app.trackit.ui.screen.NotifyVm

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.composable
import app.trackit.AppContainer
import kotlinx.coroutines.launch
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.trackit.data.monthlyBase
import app.trackit.data.setHide
import app.trackit.ui.component.BottomActions
import app.trackit.ui.component.BottomBar
import app.trackit.ui.component.EmptyNote
import app.trackit.ui.component.LinkButton
import app.trackit.ui.component.PrimaryButton
import app.trackit.ui.component.ScreenFrame
import app.trackit.ui.component.Tab
import app.trackit.ui.component.TopBar
import app.trackit.ui.screen.Routes
import app.trackit.ui.screen.*
import app.trackit.ui.screen.RecurringEditRoute
import app.trackit.ui.screen.RecurringEditVm
import app.trackit.ui.screen.RecurringRoute
import app.trackit.ui.screen.RecurringVm
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavType
import androidx.navigation.navArgument
import app.trackit.ui.screen.SettingsScreen
import app.trackit.ui.screen.SendersRoute
import app.trackit.ui.screen.SendersVm
import app.trackit.ui.screen.ReviewRoute
import app.trackit.ui.screen.ReviewVm
import app.trackit.ui.screen.StepHeader
import app.trackit.ui.theme.Ink
import app.trackit.ui.theme.T

@Composable
fun SettingsRoute(c: AppContainer, go: (String) -> Unit, back: () -> Unit) {
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val h = app.trackit.ui.component.LocalHide.current
    val s by androidx.compose.runtime.remember { c.repo.observeSettings() }.collectAsStateWithLifecycle(emptyMap())
    var hide by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    val budget by androidx.compose.runtime.produceState<app.trackit.core.model.Money?>(null, s) {
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { c.repo.monthlyBase(s, c.repo.today(), app.trackit.core.model.Money.ZERO) }
    }
    val plan by androidx.compose.runtime.produceState<app.trackit.core.plan.MonthPlan?>(null, s) {
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            app.trackit.core.plan.PlanMath.planFor(java.time.YearMonth.from(c.repo.today()), c.repo.plans())
        }
    }
    val senders = s[app.trackit.data.Settings.SMS_SENDERS]?.split(',')?.count { it.isNotBlank() } ?: 0
    val facts = app.trackit.ui.screen.SettingsFacts(
        budget = budget?.takeIf { it.paise > 0 }?.let { app.trackit.core.format.Rupees.format(it) + " a month" } ?: "Not set · tap to set one",
        sms = when { s[app.trackit.data.Settings.SMS_ENABLED] == "0" -> "Off"; senders == 0 -> "Which banks to read"; else -> "Which banks to read · $senders on" },
        backup = app.trackit.ui.screen.backupLine(c, s),
        plan = plan?.let { p ->
            val f = { m: app.trackit.core.model.Money -> app.trackit.core.format.Rupees.format(m) }
            "Take-home ${f(p.income)} · spend ${f(p.cap)} · invest ${f(app.trackit.core.model.Money(p.income.paise * p.investPct / 100))}"
        } ?: "Take-home, spending and investing · tap to set",
        hide = listOfNotNull("wealth".takeIf { h.wealth }, "spends".takeIf { h.spends }, "transactions".takeIf { h.txns })
            .joinToString(", ").replaceFirstChar { it.uppercase() }.ifBlank { "Nothing is hidden" } + if (h.on) " · hidden now" else "",
    )
    SettingsScreen(go, back, facts, onHide = { hide = true }, safety = { SafetyGroups(c, go) })
    if (hide) app.trackit.ui.component.HideSheet(h, { w, sp, t -> scope.launch { c.repo.setHide(w, sp, t) } }) { hide = false }
}

/** Onboarding step 1 of 3: bank SMS (ON-2). */
@Composable
fun SetupSmsRoute(c: AppContainer, back: () -> Unit, next: () -> Unit) {
    SendersRoute(viewModel { SendersVm(c.repo, c.sms) }, onboarding = true, back = back, next = next)
}

/** Screens filled in by later stages. */
fun NavGraphBuilder.laterRoutes(c: AppContainer, nav: NavHostController, go: (String) -> Unit, back: () -> Unit, tab: (Tab) -> Unit) {
    composable(Routes.WEALTH) { WealthRoute(viewModel { WealthVm(c.repo) }, go, tab) }
    composable(Routes.ASSET_TYPES) { AssetTypesRoute(viewModel { AssetTypesVm(c.repo) }, back, go) }
    composable(
        Routes.ASSET_EDIT,
        arguments = listOf(
            navArgument("id") { type = NavType.LongType; defaultValue = 0L },
            navArgument("type") { type = NavType.LongType; defaultValue = 0L },
        ),
    ) { e ->
        val a = e.arguments!!
        AssetEditRoute(viewModel { AssetEditVm(c.repo, c.bus, a.getLong("id"), a.getLong("type")) }) {
            // After adding, go back to Wealth rather than to the type grid.
            if (a.getLong("id") != 0L || !nav.popBackStack(Routes.WEALTH, inclusive = false)) back()
        }
    }
    composable(Routes.GROWTH) { GrowthRoute(viewModel { GrowthVm(c.repo) }, back) }
    composable(Routes.REPORT, arguments = listOf(navArgument("month") { type = NavType.StringType; defaultValue = "" })) { e ->
        val m = e.arguments?.getString("month")?.let { runCatching { java.time.YearMonth.parse(it) }.getOrNull() }
            ?: java.time.YearMonth.from(c.repo.today()).minusMonths(1)
        ReportRoute(viewModel { ReportVm(c.repo, m) }, back, go)
    }
    composable(Routes.RECURRING) { RecurringRoute(viewModel { RecurringVm(c.repo) }, back, go) }
    composable(
        Routes.RECURRING_EDIT,
        arguments = listOf(
            navArgument("id") { type = NavType.LongType; defaultValue = 0L },
            navArgument("fromTxn") { type = NavType.LongType; defaultValue = 0L },
            navArgument("fromSms") { type = NavType.LongType; defaultValue = 0L },
            navArgument("fromCat") { type = NavType.LongType; defaultValue = 0L },
        ),
    ) { e ->
        val a = e.arguments!!
        RecurringEditRoute(viewModel { RecurringEditVm(c.repo, c.bus, a.getLong("id"), a.getLong("fromTxn"), a.getLong("fromCat")) }, back, go)
    }
    composable(Routes.REVIEW) { ReviewRoute(viewModel { ReviewVm(c.repo, c.sms, c.bus) }, back, go) }
    composable(Routes.BREAKDOWN, arguments = listOf(navArgument("p") { type = NavType.StringType; defaultValue = "m" })) { e ->
        val p = PeriodCode.parse(e.arguments?.getString("p"))
        BreakdownRoute(viewModel { BreakdownVm(c.repo, p) }, back)
    }
    composable(Routes.EXPORT_PDF) { ExportPdfRoute(viewModel { ExportVm(c.repo, c.bus) }, back) }
    composable(Routes.LINKS) { LinksRoute(viewModel { LinksVm(c.repo, c.sms, c.bus) }, back) }
    composable(Routes.NOTIFY) { NotifyRoute(viewModel { NotifyVm(c.repo) }, back) }
    composable(Routes.SMS_SENDERS) { SendersRoute(viewModel { SendersVm(c.repo, c.sms) }, onboarding = false, back = back, next = back) }
    composable(Routes.BACKUP) {
        val ctx = androidx.compose.ui.platform.LocalContext.current.applicationContext
        BackupRoute(viewModel { BackupVm(c, app.trackit.backup.BackupManager(ctx, c), ctx) }, back, go)
    }
    composable(Routes.RESTORE) {
        val ctx = androidx.compose.ui.platform.LocalContext.current.applicationContext
        RestoreRoute(viewModel { RestoreVm(c, app.trackit.backup.BackupManager(ctx, c), ctx) }, back) {
            nav.navigate(Routes.HOME) { popUpTo(0) { inclusive = true } }
            // R7-9: anything that needs details after the restore is shown straight away.
            if (it) nav.navigate(Routes.RESTORE_NEEDS)
        }
    }
}
