package com.fleettrack.manager

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.fleettrack.manager.ui.AppRoot
import com.fleettrack.manager.ui.theme.FleetTrackTheme

class MainActivity : ComponentActivity() {
    override fun attachBaseContext(newBase: android.content.Context) {
        super.attachBaseContext(com.fleettrack.manager.core.settings.AppLocale.wrap(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val container = (application as FleetTrackApp).container
            val settings by container.settings.settings.collectAsState(initial = null)
            FleetTrackTheme(mode = settings?.themeMode ?: "system") {
                AppRoot(container)
            }
        }
    }
}