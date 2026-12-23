package com.lizard.errorpicker

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import com.lizard.errorpicker.ui.nav.AppRoot
import com.lizard.errorpicker.ui.theme.LizardTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            LizardTheme {
                AppRoot()
            }
        }
    }
}
