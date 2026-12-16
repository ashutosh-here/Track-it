package app.trackit

import android.content.Intent
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import app.trackit.data.Settings
import app.trackit.ui.Biometric
import app.trackit.ui.LockScreen
import app.trackit.ui.nav.TrackitNav
import app.trackit.ui.theme.Ink
import app.trackit.ui.theme.TrackitTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking

class MainActivity : FragmentActivity() {
    /** A screen to open, from a notification. */
    private val route = mutableStateOf<String?>(null)

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        route.value = intent.getStringExtra("route")
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Ink.bg.toArgb()),
            navigationBarStyle = SystemBarStyle.dark(Ink.bgNav.toArgb()),
        )
        super.onCreate(savedInstanceState)
        route.value = intent?.getStringExtra("route")
        val lock = container.lock
        // Read the lock setting before the first frame, so a locked app never shows its screens (SC-2, SC-3).
        runBlocking { applyLock(container.repo.observeSettings().first()) }
        lifecycleScope.launch { container.repo.observeSettings().collect(::applyLock) }
        setContent {
            TrackitTheme {
                val locked by lock.locked.collectAsStateWithLifecycle()
                Box(Modifier.fillMaxSize().background(Ink.bg)) {
                    if (locked) LockScreen { unlock() }
                    else TrackitNav(container, route.value) { route.value = null }
                }
            }
        }
    }

    private fun applyLock(s: Map<String, String>) {
        val lock = container.lock
        lock.enabled = s[Settings.LOCK_ENABLED] == "1"
        lock.afterMinutes = s[Settings.LOCK_AFTER_MIN]?.toIntOrNull() ?: 1
        if (lock.enabled) window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)
        else { window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE); lock.locked.value = false }
    }

    private fun unlock() {
        // If the phone's own lock was removed, the app cannot confirm anyone, so it opens rather than locking the owner out.
        if (!Biometric.available(this)) { container.lock.unlocked(System.currentTimeMillis()); return }
        Biometric.prompt(this, "Unlock Track-it", { container.lock.unlocked(System.currentTimeMillis()) })
    }

    override fun onStart() {
        super.onStart()
        container.lock.onStart(System.currentTimeMillis())
        // R12-2: each time the app opens, read the last few days of bank messages again (at most every 15 minutes).
        val app = applicationContext
        lifecycleScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            runCatching {
                val sms = app.container.sms
                if (sms.enabledBanks() != null && app.trackit.sms.SmsAccess.granted(app) &&
                    System.currentTimeMillis() - (sms.lastScanned() ?: 0L) > 15 * 60 * 1000L) app.trackit.sms.SmsCatchUpWorker.onOpen(app)
            }
        }
    }

    override fun onStop() {
        super.onStop()
        container.lock.onStop(System.currentTimeMillis())
    }
}
