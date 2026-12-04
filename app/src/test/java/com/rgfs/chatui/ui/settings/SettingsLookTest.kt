package com.rgfs.chatui.ui.settings

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Scaffold
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureRoboImage
import com.rgfs.chatui.R
import com.rgfs.chatui.data.ThemeMode
import com.rgfs.chatui.ui.theme.ChatUITheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.RobolectricTestRunner
import com.github.takahirom.roborazzi.RobolectricDeviceQualifiers

/** Settings at phone size, to set beside the phone's own Settings. */
@OptIn(ExperimentalMaterial3Api::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = RobolectricDeviceQualifiers.Pixel7)
class SettingsLookTest {
    @get:Rule val compose = createComposeRule()

    private fun render(dark: Boolean, name: String) {
        compose.setContent {
            ChatUITheme(themeMode = if (dark) ThemeMode.Dark else ThemeMode.Light, dynamicColor = false) {
                val scroll = TopAppBarDefaults.pinnedScrollBehavior()
                Scaffold(
                    containerColor = settingsPageColor(),
                    modifier = Modifier.fillMaxSize().nestedScroll(scroll.nestedScrollConnection),
                    topBar = { SettingsTopBar("Settings", {}, scroll) },
                ) { padding ->
                    LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = padding.calculateTopPadding(), bottom = 24.dp)) {
                        group("a", R.string.settings_appearance) {
                            ThemeRow(ThemeMode.System) {}
                            SwitchRow("Wallpaper colors", R.drawable.ic_palette, false, {})
                        }
                        group("m", R.string.settings_model) {
                            SwitchRow("Use GPU", R.drawable.ic_memory, true, {})
                            SettingRow("Benchmark", R.drawable.ic_speed, value = "Tokens per second on this phone", onClick = {})
                        }
                        group("c", R.string.settings_your_data) {
                            SettingRow("Memory", R.drawable.ic_bookmark_add, value = "3 facts", onClick = {})
                            SettingRow("Files", R.drawable.ic_folder_open, onClick = {})
                        }
                        group("d", null) {
                            SettingRow("Delete all chats", R.drawable.ic_delete_forever, titleColor = androidx.compose.ui.graphics.Color(0xFFBA1A1A), onClick = {})
                        }
                    }
                }
            }
        }
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/$name.png")
    }

    @Test fun phoneDark() = render(true, "settings_phone_dark")
    @Test fun phoneLight() = render(false, "settings_phone_light")
}
