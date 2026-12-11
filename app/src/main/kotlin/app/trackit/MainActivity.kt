package app.trackit

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import app.trackit.ui.nav.TrackitNav
import app.trackit.ui.theme.Ink
import app.trackit.ui.theme.TrackitTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Ink.bg.toArgb()),
            navigationBarStyle = SystemBarStyle.dark(Ink.bgNav.toArgb()),
        )
        super.onCreate(savedInstanceState)
        setContent {
            TrackitTheme {
                Box(Modifier.fillMaxSize().background(Ink.bg)) { TrackitNav(container) }
            }
        }
    }
}
