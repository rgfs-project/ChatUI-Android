package com.rgfs.chatui.ui.settings

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.input.rememberTextFieldState
import com.rgfs.chatui.ui.components.SearchPill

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
                Scaffold(
                    containerColor = settingsPageColor(),
                    modifier = Modifier.fillMaxSize(),
                    topBar = { SettingsBackBar("Settings", showTitle = false, onBack = {}) },
                ) { padding ->
                    LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = padding.calculateTopPadding(), bottom = 24.dp)) {
                        pageHeader(R.string.settings, R.string.settings_subtitle)
                        item { SearchPill(rememberTextFieldState(), "Search settings", Modifier.padding(bottom = 12.dp)) }
                        item { HighlightSwitch("Use online features", "Off means the app never uses the internet", true) {} }
                        group("d", R.string.settings_your_data) {
                            SettingRow("Memory", R.drawable.ic_bookmark_add, value = "What the model knows about you", onClick = {})
                            SettingRow("Files", R.drawable.ic_folder_open, value = "Attached and created files", onClick = {})
                        }
                        group("m", R.string.settings_models) {
                            SwitchRow("Use GPU", R.drawable.ic_memory, true, {}, value = "Faster replies.")
                            SettingRow("Benchmark", R.drawable.ic_speed, value = "Time the loaded model and compare models", onClick = {})
                        }
                        group("a", R.string.settings_appearance) {
                            SettingRow("Theme", R.drawable.ic_dark_mode, value = "System", onClick = {})
                            SwitchRow("Wallpaper colors", R.drawable.ic_palette, false, {})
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
