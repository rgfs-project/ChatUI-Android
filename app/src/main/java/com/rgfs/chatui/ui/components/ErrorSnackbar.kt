package com.rgfs.chatui.ui.components

import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember

/** Shows [message] in a snackbar once, then calls [onShown]. Pass the result to a `SnackbarHost`. */
@Composable
fun rememberMessageSnackbar(message: String?, onShown: () -> Unit): SnackbarHostState {
    val host = remember { SnackbarHostState() }
    LaunchedEffect(message) {
        if (message != null) {
            host.showSnackbar(message, withDismissAction = true, duration = SnackbarDuration.Long)
            onShown()
        }
    }
    return host
}
