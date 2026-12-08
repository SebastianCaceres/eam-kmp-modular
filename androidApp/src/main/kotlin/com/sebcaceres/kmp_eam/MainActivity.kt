package com.sebcaceres.kmp_eam

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import com.sebcaceres.eam.ui.basic.BasicEamApp

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)

        PlatformStorage.init(applicationContext)

        setContent {
            BasicEamApp()
        }
    }
}

@Preview
@Composable
fun AppAndroidPreview() {
    BasicEamApp()
}
