package com.rgfs.chatui

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.rgfs.chatui.ui.chat.ChatApp
import com.rgfs.chatui.ui.theme.ChatUITheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            ChatUITheme {
                ChatApp()
            }
        }
    }
}
