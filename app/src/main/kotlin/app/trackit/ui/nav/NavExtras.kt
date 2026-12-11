package app.trackit.ui.nav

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
import app.trackit.ui.component.BottomActions
import app.trackit.ui.component.BottomBar
import app.trackit.ui.component.EmptyNote
import app.trackit.ui.component.LinkButton
import app.trackit.ui.component.PrimaryButton
import app.trackit.ui.component.ScreenFrame
import app.trackit.ui.component.Tab
import app.trackit.ui.component.TopBar
import app.trackit.ui.screen.Routes
import app.trackit.ui.screen.SettingsScreen
import app.trackit.ui.screen.StepHeader
import app.trackit.ui.theme.Ink
import app.trackit.ui.theme.T

@Composable
fun SettingsRoute(c: AppContainer, go: (String) -> Unit, back: () -> Unit) {
    SettingsScreen(go, back)
}

/** Onboarding step 1 of 3. The SMS permission itself is asked here once stage 3 lands. */
@Composable
fun SetupSmsRoute(c: AppContainer, back: () -> Unit, next: () -> Unit) {
    ScreenFrame(
        top = { StepHeader(1, back) },
        bottom = { BottomActions { PrimaryButton("Continue", next); LinkButton("Skip, I'll add by hand", next) } },
    ) {
        Text("Track spends from bank messages", style = T.display, color = Ink.text)
        Text("Track-it can read messages from banks and cards to fill in amounts for you. You review each one before it counts.", style = T.body, color = Ink.textSecondary)
        Spacer(Modifier.height(8.dp))
    }
}

/** Screens filled in by later stages. */
fun NavGraphBuilder.laterRoutes(c: AppContainer, nav: NavHostController, go: (String) -> Unit, back: () -> Unit, tab: (Tab) -> Unit) {
    composable(Routes.WEALTH) {
        ScreenFrame(top = { TopBar("Wealth", null) }, bottom = { BottomBar(Tab.WEALTH, tab) }) {
            EmptyNote("Your holdings will show here.")
        }
    }
    for (r in listOf(Routes.RECURRING, Routes.REVIEW, Routes.BACKUP, Routes.RESTORE, Routes.SMS_SENDERS, Routes.ASSET_TYPES, Routes.GROWTH)) {
        composable(r) { ScreenFrame(top = { TopBar("", back) }) { EmptyNote("Not ready yet.") } }
    }
}
