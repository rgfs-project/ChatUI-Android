package com.rgfs.chatui

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.rgfs.chatui.data.Settings
import com.rgfs.chatui.ui.ChatApp
import com.rgfs.chatui.ui.theme.ChatUITheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val settingsFlow = (application as ChatApplication).settingsRepository.settings
        setContent {
            val settings by settingsFlow.collectAsStateWithLifecycle(initialValue = Settings())
            ChatUITheme(themeMode = settings.themeMode, dynamicColor = settings.dynamicColor) {
                ChatApp()
            }
        }
    }
}
