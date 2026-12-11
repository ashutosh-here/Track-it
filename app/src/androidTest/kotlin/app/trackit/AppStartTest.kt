package app.trackit

import android.view.WindowManager
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.trackit.data.Settings
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** ON-1 and SC-3 on a real phone: the app opens its encrypted database and shows the first screen. */
@RunWith(AndroidJUnit4::class)
class AppStartTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    @Test fun opensToTheFirstScreen() {
        rule.waitUntil(10_000) {
            runCatching { rule.onNodeWithText("Track-it", substring = true).assertExists() }.isSuccess
        }
    }

    @Test fun appLockHidesTheScreenFromRecents() {
        val c = (rule.activity.application as TrackitApp).container
        runBlocking { c.repo.putSetting(Settings.LOCK_ENABLED, "1") }
        rule.waitUntil(5_000) { rule.activity.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE != 0 }
        runBlocking { c.repo.putSetting(Settings.LOCK_ENABLED, "0") }
        rule.waitUntil(5_000) { rule.activity.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE == 0 }
        assertTrue(true)
    }
}
