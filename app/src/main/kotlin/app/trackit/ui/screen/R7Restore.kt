package app.trackit.ui.screen

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.trackit.data.Repo
import app.trackit.data.RestoreNeed
import app.trackit.data.Settings
import app.trackit.data.clearRestoreNeeds
import app.trackit.data.parseRestoreNeeds
import app.trackit.ui.component.Bar3
import app.trackit.ui.component.Caption
import app.trackit.ui.component.Chev
import app.trackit.ui.component.PrimaryButton
import app.trackit.ui.component.Row3
import app.trackit.ui.component.RowsCard
import app.trackit.ui.component.ScreenFrame
import app.trackit.ui.theme.Ink
import app.trackit.ui.theme.T
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** R7-9: what a restore filled in or left out, and wealth items that need details. */
class RestoreNeedsVm(val repo: Repo) : ViewModel() {
    val needs: StateFlow<List<RestoreNeed>?> = repo.observeSettings().map { parseRestoreNeeds(it[Settings.RESTORE_NEEDS]) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    fun clear(done: () -> Unit) = viewModelScope.launch { repo.clearRestoreNeeds(); done() }
}

@Composable
fun RestoreNeedsRoute(vm: RestoreNeedsVm, go: (String) -> Unit, back: () -> Unit) {
    val n by vm.needs.collectAsStateWithLifecycle()
    RestoreNeedsScreen(n ?: return, go, back) { vm.clear(back) }
}

@Composable
fun RestoreNeedsScreen(needs: List<RestoreNeed>, go: (String) -> Unit, back: () -> Unit, clear: () -> Unit) {
    val items = needs.filter { it.kind != "info" }
    val info = needs.filter { it.kind == "info" }
    ScreenFrame(top = { Bar3("Needs details", back, "From your restored backup") }) {
        Column(Modifier.padding(horizontal = 16.dp).testTag("rn_list")) {
            Text(
                if (needs.isEmpty()) "Nothing needs details. Everything in the backup was restored."
                else "Everything that could be restored is back. These need a look.",
                style = T.body, color = Ink.textSecondary, modifier = Modifier.padding(vertical = 12.dp).testTag("rn_intro"),
            )
            if (items.isNotEmpty()) RowsCard(Modifier.testTag("rn_items")) {
                items.forEach { x ->
                    Box(Modifier.testTag("rn_${x.kind}_${x.id ?: 0}")) {
                        Row3(x.title, x.detail, onClick = when (x.kind) {
                            "holding" -> x.id?.let { id -> { go(Routes.assetEdit(id)) } }
                            else -> null
                        }, trailing = { if (x.kind == "holding") Chev() })
                    }
                }
            }
            if (info.isNotEmpty()) {
                Caption("What the restore did")
                RowsCard(Modifier.testTag("rn_info")) { info.forEach { Row3(it.title) } }
            }
            if (needs.isNotEmpty()) PrimaryButton("Done, clear this list", clear, Modifier.fillMaxWidth().padding(vertical = 16.dp).testTag("rn_clear"))
        }
    }
}
