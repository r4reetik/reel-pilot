package com.r4reetik.reelpilot

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.r4reetik.reelpilot.data.PrefsRepository
import com.r4reetik.reelpilot.ui.ReelPilotApp
import com.r4reetik.reelpilot.ui.theme.ReelPilotTheme

/**
 * The single launcher Activity. Hosts the in-app Compose UI — the onboarding
 * flow and the settings hub — routed by [ReelPilotApp] based on current
 * permission status.
 */
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val prefs = PrefsRepository.getInstance(this)
        setContent {
            ReelPilotTheme {
                ReelPilotApp(prefs)
            }
        }
    }
}
