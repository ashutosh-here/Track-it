package app.trackit.ui

import android.os.Build
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_STRONG
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import app.trackit.ui.component.PrimaryButton
import app.trackit.ui.theme.Ink
import app.trackit.ui.theme.T
import app.trackit.ui.theme.TrackitIcons
import kotlinx.coroutines.flow.MutableStateFlow

/** SC-2: whether the app is locked, and when it last went to the background. */
class LockState {
    val locked = MutableStateFlow(false)
    @Volatile var enabled = false
    @Volatile var afterMinutes = 1
    private var stoppedAt: Long? = null

    /** Called when the app comes to the front. Locks on a cold start, or after the chosen idle time. */
    fun onStart(now: Long) {
        if (!enabled) { locked.value = false; return }
        val s = stoppedAt
        if (s == null || now - s >= afterMinutes * 60_000L) locked.value = true
    }

    fun onStop(now: Long) { if (!locked.value) stoppedAt = now }

    fun unlocked(now: Long) { locked.value = false; stoppedAt = now }
}

object Biometric {
    private val allowed get() = if (Build.VERSION.SDK_INT >= 30) BIOMETRIC_STRONG or DEVICE_CREDENTIAL else BIOMETRIC_WEAK or DEVICE_CREDENTIAL

    /** True when the phone has a fingerprint, face or screen lock that can confirm it is the owner. */
    fun available(a: FragmentActivity) = BiometricManager.from(a).canAuthenticate(allowed) == BiometricManager.BIOMETRIC_SUCCESS

    fun prompt(a: FragmentActivity, title: String, onOk: () -> Unit, onFail: (String) -> Unit = {}) {
        if (!available(a)) { onFail("Set a fingerprint or screen lock on your phone first."); return }
        val p = BiometricPrompt(a, ContextCompat.getMainExecutor(a), object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) = onOk()
            override fun onAuthenticationError(code: Int, msg: CharSequence) = onFail(msg.toString())
        })
        p.authenticate(BiometricPrompt.PromptInfo.Builder().setTitle(title).setSubtitle("Track-it").setAllowedAuthenticators(allowed).build())
    }
}

@Composable
fun LockScreen(unlock: () -> Unit) {
    LaunchedEffect(Unit) { unlock() }
    Box(Modifier.fillMaxSize().background(Ink.bg), contentAlignment = Alignment.Center) {
        Column(Modifier.padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Icon(TrackitIcons.Lock, null, tint = Ink.wealth, modifier = Modifier.size(40.dp))
            Text("Track-it is locked", style = T.title, color = Ink.text)
            Text("Use your fingerprint or screen lock to open it.", style = T.body, color = Ink.textSecondary)
            PrimaryButton("Unlock", unlock)
        }
    }
}
