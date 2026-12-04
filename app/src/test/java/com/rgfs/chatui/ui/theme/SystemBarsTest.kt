package com.rgfs.chatui.ui.theme

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.core.view.WindowCompat
import com.rgfs.chatui.data.ThemeMode
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The status bar's clock and icons follow the app's theme, whatever the phone's own setting. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "night")
class SystemBarsTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private fun lightIcons(): Boolean {
        val window = compose.activity.window
        return WindowCompat.getInsetsController(window, window.decorView).isAppearanceLightStatusBars
    }

    @Test fun lightAppOnDarkPhoneHasDarkIcons() {
        compose.setContent { ChatUITheme(themeMode = ThemeMode.Light) { Box {} } }
        compose.waitForIdle()
        assertTrue("light status bar appearance (dark icons)", lightIcons())
    }

    @Test fun darkAppHasLightIcons() {
        compose.setContent { ChatUITheme(themeMode = ThemeMode.Dark) { Box {} } }
        compose.waitForIdle()
        assertFalse(lightIcons())
    }
}
