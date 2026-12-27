package com.vaanilink.ai.ui.navigation

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Insights
import androidx.compose.ui.graphics.vector.ImageVector

sealed class Screen(
    val route: String,
    val title: String,
    val icon: ImageVector? = null
) {
    data object Sos : Screen("sos", "Emergency SOS")
    data object Contacts : Screen("emergency_contacts", "Emergency contacts")
    data object SosDiscovery : Screen("sos_discovery", "Connect for SOS")
    data object Dashboard : Screen("dashboard", "Home", Icons.Rounded.Home)
    data object Discovery : Screen("discovery", "Devices", Icons.Rounded.Devices)
    data object Messaging : Screen("messaging", "Messages", Icons.Rounded.ChatBubbleOutline)
    data object AdaptiveLink : Screen("adaptive_link", "Adaptive Link", Icons.Rounded.AutoAwesome)
    data object NetworkMonitoring : Screen("network_monitoring", "Network Monitor", Icons.Rounded.Speed)
    data object MlAnalytics : Screen("ml_analytics", "ML Analytics", Icons.Rounded.Insights)
    data object ExperimentMode : Screen("experiment_mode", "Experiments", Icons.Rounded.Science)
    data object Settings : Screen("settings", "Settings", Icons.Rounded.Settings)

    companion object {
        // Compute dynamically (or lazy) so Screen.<clinit> never reads uninitialized subclass singletons.
        val primaryTabs: List<Screen>
            get() = listOf(Dashboard, Messaging, Discovery, Settings)

        val allScreens: List<Screen>
            get() = listOf(
                Sos, Contacts, SosDiscovery, Dashboard,
                Discovery,
                Messaging,
                AdaptiveLink,
                NetworkMonitoring,
                MlAnalytics,
                ExperimentMode,
                Settings
            )
    }
}
