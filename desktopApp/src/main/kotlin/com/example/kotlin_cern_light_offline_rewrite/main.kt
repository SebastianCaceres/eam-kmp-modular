package com.example.kotlin_cern_light_offline_rewrite

import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import com.example.eam.ui.basic.BasicEamApp

fun main() = application {
    Window(
        onCloseRequest = ::exitApplication,
        title = "EAM Kotlin Multiplatform",
        state = rememberWindowState(
            width = 480.dp,
            height = 820.dp
        )
    ) {
        BasicEamApp()
    }
}
