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
    SettingsScreen(go, back, extra = {
        app.trackit.ui.component.CapsLabel("When the eye is closed, hide")
        app.trackit.ui.component.InkCard {
            app.trackit.ui.component.HideChoices(h) { w, sp, t -> scope.launch { c.repo.setHide(w, sp, t) } }
        }
    }, safety = { SafetyGroups(c, go) })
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
        ),
    ) { e ->
        val a = e.arguments!!
        RecurringEditRoute(viewModel { RecurringEditVm(c.repo, c.bus, a.getLong("id"), a.getLong("fromTxn")) }, back, go)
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
        }
    }
}
