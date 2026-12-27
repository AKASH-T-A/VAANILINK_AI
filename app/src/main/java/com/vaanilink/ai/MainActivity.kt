package com.vaanilink.ai

import android.os.Bundle
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.vaanilink.ai.ui.components.LaunchIntro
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
        setTheme(R.style.Theme_VaaniLinkAI)
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        container = (application as VaaniLinkApp).container

        if (savedInstanceState == null)
            intent.getStringExtra(com.vaanilink.ai.sos.OPEN_ALERT)?.let { container.sos.open(it) }
        setContent {
            val themeMode by container.settingsRepository.themeMode.collectAsStateWithLifecycle()

            val permissionLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.RequestMultiplePermissions()
            ) {
                container.settingsRepository.refreshPermissions()
                container.transportRepository.refreshAllTransports()
            }

            VaaniLinkTheme(themeMode = themeMode) {
                var launching by remember { mutableStateOf(savedInstanceState == null) }
                val lightBars = !launching && MaterialTheme.colorScheme.background.luminance() > .5f
                SideEffect {
                    val bars = WindowCompat.getInsetsController(window, window.decorView)
                    bars.isAppearanceLightStatusBars = lightBars
                    bars.isAppearanceLightNavigationBars = lightBars
                }
                Box {
                    // Prepare Home underneath the intro so the first navigation frame never shows a blank window.
                    Box(if (launching) Modifier.clearAndSetSemantics {} else Modifier) {
                        VaaniLinkNavHost(
                            sos = container.sos,
                            viewModelFactory = container.viewModelFactory,
                            onRequestPermissions = { permissions ->
                                permissionLauncher.launch(permissions.toTypedArray())
                            },
                            requiredPermissions = {
                                container.settingsRepository.requiredRuntimePermissions()
                            }
                        )
                    }
                    if (launching) LaunchIntro { launching = false }
                }
            }
        }
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        intent.getStringExtra(com.vaanilink.ai.sos.OPEN_ALERT)?.let { container.sos.open(it) }
    }

    override fun onResume() {
        super.onResume()
        container.settingsRepository.refreshPermissions()
        container.transportRepository.refreshAllTransports()
    }
}
