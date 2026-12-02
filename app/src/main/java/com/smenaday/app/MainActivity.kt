package com.smenaday.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.smenaday.app.ui.navigation.MainScreen
import com.smenaday.app.ui.theme.SmenadayTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            SmenadayTheme {
                MainScreen()
            }
        }
    }
}