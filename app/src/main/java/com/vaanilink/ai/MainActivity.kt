package com.vaanilink.ai

import android.os.Bundle
import androidx.compose.runtime.SideEffect
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.graphics.luminance
import androidx.core.view.WindowCompat
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.vaanilink.ai.ui.navigation.VaaniLinkNavHost
import com.vaanilink.ai.ui.theme.VaaniLinkTheme

class MainActivity : ComponentActivity() {

    private lateinit var container: AppContainer

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        container = (application as VaaniLinkApp).container

        setContent {
            val themeMode by container.settingsRepository.themeMode.collectAsStateWithLifecycle()

            val permissionLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.RequestMultiplePermissions()
            ) {
                container.settingsRepository.refreshPermissions()
                container.transportRepository.refreshAllTransports()
            }

            VaaniLinkTheme(themeMode = themeMode) {
                val lightBars = MaterialTheme.colorScheme.background.luminance() > .5f
                SideEffect {
                    val bars = WindowCompat.getInsetsController(window, window.decorView)
                    bars.isAppearanceLightStatusBars = lightBars
                    bars.isAppearanceLightNavigationBars = lightBars
                }
                VaaniLinkNavHost(
                    viewModelFactory = container.viewModelFactory,
                    onRequestPermissions = { permissions ->
                        permissionLauncher.launch(permissions.toTypedArray())
                    },
                    requiredPermissions = {
                        container.settingsRepository.requiredRuntimePermissions()
                    }
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        container.settingsRepository.refreshPermissions()
        container.transportRepository.refreshAllTransports()
    }
}
