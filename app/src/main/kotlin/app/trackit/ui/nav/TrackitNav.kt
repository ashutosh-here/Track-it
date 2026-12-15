package app.trackit.ui.nav

import app.trackit.data.backfillHistory
import app.trackit.data.relinkImported
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import app.trackit.AppContainer
import app.trackit.data.Settings
import app.trackit.data.recordSnapshot
import app.trackit.ui.component.Tab
import app.trackit.ui.screen.AccountsRoute
import app.trackit.ui.screen.GoalEditRoute
import app.trackit.ui.screen.GoalEditVm
import app.trackit.ui.screen.GoalRoute
import app.trackit.ui.screen.GoalVm
import app.trackit.ui.screen.GoalsRoute
import app.trackit.ui.screen.GoalsVm
import app.trackit.ui.screen.AccountsVm
import app.trackit.ui.screen.AddRoute
import app.trackit.ui.screen.AddVm
import app.trackit.ui.screen.CategoriesRoute
import app.trackit.ui.screen.CategoriesVm
import app.trackit.ui.screen.HomeRoute
import app.trackit.ui.screen.HomeVm
import app.trackit.ui.screen.ImportRoute
import app.trackit.ui.screen.ImportVm
import app.trackit.ui.screen.ItemRoute
import app.trackit.ui.screen.ItemVm
import app.trackit.ui.screen.LearnedRoute
import app.trackit.ui.screen.LearnedVm
import app.trackit.ui.screen.PlanEditRoute
import app.trackit.ui.screen.PlanEditVm
import app.trackit.ui.screen.PlanRoute
import app.trackit.ui.screen.PlanVm
import app.trackit.ui.screen.Routes
import app.trackit.ui.screen.SettingsScreen
import app.trackit.ui.screen.SpendsRoute
import app.trackit.ui.screen.SpendsVm
import app.trackit.ui.screen.WelcomeScreen
import app.trackit.ui.screen.*
import app.trackit.ui.component.LocalHide
import app.trackit.ui.component.PeriodCode
import app.trackit.data.HideState
import app.trackit.data.observeHide
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import app.trackit.ui.theme.Ink
import app.trackit.ui.theme.T
import kotlinx.coroutines.launch

/** The tab whose page this route is, or null for any other page. */
fun tabFor(route: String): Tab? = when (route) {
    Routes.HOME -> Tab.HOME; Routes.SPENDS -> Tab.SPENDS; Routes.WEALTH -> Tab.WEALTH; Routes.INSIGHTS -> Tab.INSIGHTS
    else -> null
}

fun NavHostController.tab(t: Tab) {
    val route = when (t) { Tab.HOME -> Routes.HOME; Tab.SPENDS -> Routes.SPENDS; Tab.WEALTH -> Routes.WEALTH; Tab.INSIGHTS -> Routes.INSIGHTS }
    // Round 4: a tap on the tab that is already open does nothing, and tabs no longer save and restore whole back
    // stacks, which could leave a tap on Home doing nothing. What each tab shows is kept in Repo.memory instead.
    if (currentDestination?.route == route) return
    navigate(route) {
        popUpTo(Routes.HOME)
        launchSingleTop = true
    }
}

@Composable
fun TrackitNav(c: AppContainer, open: String? = null, opened: () -> Unit = {}) {
    var start by remember { mutableStateOf<String?>(null) }
    val appCtx = androidx.compose.ui.platform.LocalContext.current.applicationContext
    LaunchedEffect(Unit) {
        c.repo.seedIfEmpty()
        c.repo.postDueRecurring()
        runCatching { c.repo.recordSnapshot() }
        // R3-42: month ends before the app was installed, worked back from the transactions; R3-7: messages that
        // are already in the import stop counting as new.
        runCatching { c.repo.backfillHistory() }
        runCatching { c.repo.relinkImported() }
        // R10-7b, R10-9: goal amounts due while the app was closed, then a goal just reached or its monthly reminder.
        runCatching { app.trackit.sms.Notifier.goals(appCtx, c.repo) }
        // R3-17: All time starts at the first record.
        runCatching { kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { c.repo.db.txns().firstAt() }?.let { app.trackit.core.period.Period.earliest = c.repo.dateTime(it).toLocalDate() } }
        start = if (c.repo.setting(Settings.ONBOARDED) == "1") Routes.HOME else Routes.WELCOME
    }
    val s = start ?: return
    val nav = rememberNavController()
    val repo = c.repo
    // Navigation must run on the main thread; a screen may call these after a save finishes elsewhere.
    val main = remember { android.os.Handler(android.os.Looper.getMainLooper()) }
    fun onMain(f: () -> Unit) { if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) f() else main.post(f) }
    val back: () -> Unit = { onMain { if (!nav.popBackStack()) nav.navigate(Routes.HOME) } }
    // Round 4: a link to a tab's own page (Home's budget card, "All", Insights rows) goes the way a tab tap does, so the
    // tab pages never pile up on each other and a later tap on Home always lands on Home.
    val go: (String) -> Unit = { r -> onMain { tabFor(r)?.let { nav.tab(it) } ?: nav.navigate(r) } }
    val tab: (Tab) -> Unit = { t -> onMain { nav.tab(t) } }
    LaunchedEffect(open) {
        if (open != null && s == Routes.HOME) { go(open); opened() }
    }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val note by c.bus.note.collectAsStateWithLifecycle()
    LaunchedEffect(note) {
        val n = note ?: return@LaunchedEffect
        c.bus.note.value = null
        val r = snackbar.showSnackbar(n.text, actionLabel = if (n.undo != null) "Undo" else null, duration = SnackbarDuration.Short)
        if (r == SnackbarResult.ActionPerformed) scope.launch { n.undo?.invoke() }
    }

    val hide by remember { repo.observeHide() }.collectAsState(HideState(false, true, true, false))
    CompositionLocalProvider(LocalHide provides hide) {
    Box(Modifier.fillMaxSize().background(Ink.bg)) {
        NavHost(nav, startDestination = s) {
            composable(Routes.WELCOME) { WelcomeScreen(start = { go(Routes.SETUP_SMS) }, restore = { go(Routes.RESTORE) }) }
            setupRoutes(c, nav, go, back)
            composable(Routes.HOME) { HomeRoute(viewModel { HomeVm(repo) }, go, tab) }
            composable(Routes.SPENDS) { SpendsRoute(viewModel { SpendsVm(repo) }, go, tab) }
            composable(Routes.PLAN) { PlanRoute(viewModel { PlanVm(repo) }, go, back) }
            composable(Routes.INSIGHTS) { InsightsRoute(viewModel { InsightsVm(repo) }, go, tab) }
            composable(Routes.NET_WORTH) { NetWorthRoute(viewModel { NetWorthVm(repo) }, go, back) }
            composable(Routes.RESTORE_NEEDS) { RestoreNeedsRoute(viewModel { RestoreNeedsVm(repo) }, go, back) }
            composable(Routes.WEALTH_DETAIL) { WealthDetailRoute(viewModel { WealthDetailVm(repo) }, go, back) }
            composable(Routes.EMERGENCY) { EmergencyRoute(viewModel { EmergencyVm(repo) }, go, back) }
            composable(Routes.GOALS) { GoalsRoute(viewModel { GoalsVm(repo) }, go, back) }
            composable(Routes.GOAL, arguments = listOf(navArgument("id") { type = NavType.LongType; defaultValue = 0L })) { e ->
                val id = e.arguments?.getLong("id") ?: 0L
                val ctx = androidx.compose.ui.platform.LocalContext.current.applicationContext
                GoalRoute(viewModel(key = "goal$id") { GoalVm(repo, id, ctx) }, go, back)
            }
            composable(Routes.GOAL_EDIT, arguments = listOf(navArgument("id") { type = NavType.LongType; defaultValue = 0L })) { e ->
                val id = e.arguments?.getLong("id") ?: 0L
                val ctx = androidx.compose.ui.platform.LocalContext.current.applicationContext
                // After a delete, leave both the form and the goal it came from.
                GoalEditRoute(viewModel(key = "goaledit$id") { GoalEditVm(repo, id, ctx) }, back) {
                    onMain { if (!nav.popBackStack(Routes.WEALTH, false)) nav.navigate(Routes.WEALTH) }
                }
            }
            composable(Routes.SEARCH, arguments = listOf(navArgument("q") { type = NavType.StringType; defaultValue = "" })) { e ->
                val q = e.arguments?.getString("q").orEmpty()
                SearchRoute(viewModel { SearchVm(repo, q) }, go, back)
            }
            composable(
                Routes.DRILL,
                arguments = listOf(
                    navArgument("kind") { type = NavType.StringType; defaultValue = "cat" },
                    navArgument("id") { type = NavType.LongType; defaultValue = 0L },
                    navArgument("p") { type = NavType.StringType; defaultValue = "m" },
                ),
            ) { e ->
                val a = e.arguments!!
                val p = PeriodCode.parse(a.getString("p"))
                DrillRoute(viewModel { DrillVm(repo, a.getString("kind") ?: "cat", a.getLong("id"), p) }, go, back, tab)
            }
            composable(Routes.MONTHS, arguments = listOf(navArgument("m") { type = NavType.StringType; defaultValue = "" })) { e ->
                val m = e.arguments?.getString("m")?.takeIf { it.isNotBlank() }?.let { runCatching { java.time.YearMonth.parse(it) }.getOrNull() }
                MonthsRoute(viewModel { MonthsVm(repo, m) }, go, back, tab)
            }
            composable(
                Routes.ADD,
                arguments = listOf(
                    navArgument("type") { type = NavType.StringType; defaultValue = "EXPENSE" },
                    navArgument("id") { type = NavType.LongType; defaultValue = 0L },
                    navArgument("repeat") { type = NavType.BoolType; defaultValue = false },
                ),
            ) { e ->
                val a = e.arguments!!
                AddRoute(viewModel { AddVm(repo, c.bus, a.getString("type") ?: "EXPENSE", a.getLong("id"), a.getBoolean("repeat")) }, back, go)
            }
            composable(Routes.CATEGORIES) { CategoriesRoute(viewModel { CategoriesVm(repo) }, back, go) }
            composable(
                Routes.NEW_ITEM,
                arguments = listOf(navArgument("kind") { type = NavType.StringType; defaultValue = "tag" }, navArgument("id") { type = NavType.LongType; defaultValue = 0L }),
            ) { e -> ItemRoute(viewModel { ItemVm(repo, c.bus, e.arguments!!.getString("kind") ?: "tag", e.arguments!!.getLong("id")) }, back) }
            composable(Routes.SETTINGS) { SettingsRoute(c, go, back) }
            composable(Routes.LEARNED) { LearnedRoute(viewModel { LearnedVm(repo) }, back) }
            composable(Routes.ACCOUNTS) { AccountsRoute(viewModel { AccountsVm(repo) }, go, back) }
            composable(Routes.ACCOUNT_EDIT, arguments = listOf(navArgument("id") { type = NavType.LongType; defaultValue = 0L })) { e ->
                AccountEditRoute(repo, e.arguments!!.getLong("id"), back)
            }
            composable(Routes.IMPORT) { ImportRoute(viewModel { ImportVm(repo) }, onboarding = false, back = back, next = back) }
            laterRoutes(c, nav, go, back, tab)
        }
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 72.dp)) { d ->
            Snackbar(d, containerColor = Ink.surfaceSelected, contentColor = Ink.text, actionColor = Ink.wealth)
        }
    }
    }
}

private fun androidx.navigation.NavGraphBuilder.setupRoutes(c: AppContainer, nav: NavHostController, go: (String) -> Unit, back: () -> Unit) {
    val finish: () -> Unit = { nav.navigate(Routes.HOME) { popUpTo(0) { inclusive = true } } }
    composable(Routes.SETUP_SMS) { SetupSmsRoute(c, back) { go(Routes.SETUP_IMPORT) } }
    composable(Routes.SETUP_IMPORT) { ImportRoute(viewModel { ImportVm(c.repo) }, onboarding = true, back = back, next = { go(Routes.SETUP_PLAN) }) }
    composable(
        Routes.SETUP_PLAN + "?edit={edit}",
        arguments = listOf(navArgument("edit") { type = NavType.BoolType; defaultValue = false }),
    ) { e ->
        val edit = e.arguments!!.getBoolean("edit")
        PlanEditRoute(viewModel { PlanEditVm(c.repo, onboarding = !edit) }, onboarding = !edit, back = back, finished = if (edit) back else finish)
    }
}
