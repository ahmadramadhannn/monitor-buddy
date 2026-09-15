package com.monitorbuddy

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState

fun main() = application {
    var alwaysOnTop by remember { mutableStateOf(false) }
    Window(
        onCloseRequest = ::exitApplication,
        title = "MonitorBuddy — punch me instead of opening YouTube",
        state = rememberWindowState(width = 960.dp, height = 640.dp),
        alwaysOnTop = alwaysOnTop,
    ) {
        App(alwaysOnTop = alwaysOnTop, onToggleTop = { alwaysOnTop = it })
    }
}
