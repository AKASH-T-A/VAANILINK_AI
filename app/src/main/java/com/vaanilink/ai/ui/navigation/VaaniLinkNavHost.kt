package com.vaanilink.ai.ui.navigation

import com.vaanilink.ai.ui.components.AmbientBackground
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.LocalContentColor
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.vaanilink.ai.ui.screens.AdaptiveLinkScreen
import com.vaanilink.ai.ui.screens.DashboardScreen
import com.vaanilink.ai.ui.screens.DiscoveryScreen
import com.vaanilink.ai.ui.screens.ExperimentScreen
import com.vaanilink.ai.ui.screens.MessagingScreen
import com.vaanilink.ai.ui.screens.MlAnalyticsScreen
import com.vaanilink.ai.ui.screens.NetworkMonitoringScreen
import com.vaanilink.ai.ui.screens.SettingsScreen
import com.vaanilink.ai.ui.screens.SplashScreen
import com.vaanilink.ai.ui.viewmodel.AdaptiveLinkViewModel
import com.vaanilink.ai.ui.viewmodel.DashboardViewModel
import com.vaanilink.ai.ui.viewmodel.DiscoveryViewModel
import com.vaanilink.ai.ui.viewmodel.ExperimentViewModel
import com.vaanilink.ai.ui.viewmodel.MessagingViewModel
import com.vaanilink.ai.ui.viewmodel.MlAnalyticsViewModel
import com.vaanilink.ai.ui.viewmodel.NetworkMonitoringViewModel
import com.vaanilink.ai.ui.viewmodel.SettingsViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VaaniLinkNavHost(
    viewModelFactory: ViewModelProvider.Factory,
    onRequestPermissions: (List<String>) -> Unit,
    requiredPermissions: () -> List<String>
) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route ?: Screen.Splash.route
    val showChrome = currentRoute != Screen.Splash.route
    val isPrimaryTab = Screen.primaryTabs.any { it.route == currentRoute }
    val currentScreen = Screen.allScreens.firstOrNull { it.route == currentRoute }

    Scaffold(
        topBar = {
            if (showChrome && !isPrimaryTab) {
                TopAppBar(
                    title = { Text(currentScreen?.title ?: "VaaniLink AI") },
                    navigationIcon = {
                        IconButton(onClick = { navController.popBackStack() }) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = "Back"
                            )
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surface
                    )
                )
            }
        },
        bottomBar = {
            if (showChrome) {
                val dock = RoundedCornerShape(26.dp)
                NavigationBar(
                    modifier = Modifier.navigationBarsPadding().padding(horizontal = 12.dp, vertical = 6.dp)
                        .clip(dock).border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = .65f), dock),
                    windowInsets = WindowInsets(0, 0, 0, 0),
                    tonalElevation = 0.dp,
                    containerColor = MaterialTheme.colorScheme.surface
                ) {
                    Screen.primaryTabs.forEach { tab ->
                        val selected = currentRoute == tab.route
                        val emphasis = animateFloatAsState(
                            if (selected) 1.12f else 1f, tween(180), label = "Selected tab"
                        )
                        NavigationBarItem(
                            colors = NavigationBarItemDefaults.colors(
                                indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                                selectedIconColor = MaterialTheme.colorScheme.primary,
                                selectedTextColor = MaterialTheme.colorScheme.primary
                            ),
                            selected = selected,
                            onClick = {
                                if (tab == Screen.Dashboard) {
                                    // Restoring the start destination can also restore its last child.
                                    navController.popBackStack(Screen.Dashboard.route, inclusive = false, saveState = true)
                                } else if (!selected) navController.navigate(tab.route) {
                                    popUpTo(navController.graph.findStartDestination().id) {
                                        saveState = true
                                    }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            icon = {
                                tab.icon?.let { Icon(it, contentDescription = null, modifier = Modifier.graphicsLayer {
                                    scaleX = emphasis.value
                                    scaleY = emphasis.value
                                }) }
                            },
                            label = {
                                BasicText(
                                    text = if (tab == Screen.Messaging) "Chats" else tab.title,
                                    maxLines = 1,
                                    style = MaterialTheme.typography.labelMedium.copy(color = LocalContentColor.current),
                                    autoSize = TextAutoSize.StepBased(minFontSize = 8.sp, maxFontSize = 12.sp, stepSize = .5.sp)
                                )
                            }
                        )
                    }
                }
            }
        }
    ) { innerPadding ->
        AmbientBackground(currentRoute, Modifier.padding(innerPadding)) {
            NavHost(
                navController = navController,
                startDestination = Screen.Dashboard.route,
                enterTransition = { fadeIn(tween(210)) + slideInHorizontally(tween(240)) { it / 12 } },
                exitTransition = { fadeOut(tween(120)) },
                popEnterTransition = { fadeIn(tween(210)) + slideInHorizontally(tween(240)) { -it / 12 } },
                popExitTransition = { fadeOut(tween(120)) },
                modifier = Modifier
            ) {
                composable(Screen.Splash.route) {
                    SplashScreen(
                        onFinished = {
                            navController.navigate(Screen.Dashboard.route) {
                                popUpTo(Screen.Splash.route) { inclusive = true }
                            }
                        }
                    )
                }
                composable(Screen.Dashboard.route) {
                    val vm: DashboardViewModel = viewModel(factory = viewModelFactory)
                    DashboardScreen(
                        viewModel = vm,
                        onNavigate = { route ->
                            navController.navigate(route) {
                                launchSingleTop = true
                            }
                        }
                    )
                }
                composable(Screen.Discovery.route) {
                    val vm: DiscoveryViewModel = viewModel(factory = viewModelFactory)
                    DiscoveryScreen(
                        viewModel = vm,
                        onRequestPermissions = { onRequestPermissions(requiredPermissions()) }
                    )
                }
                composable(Screen.Messaging.route) {
                    val vm: MessagingViewModel = viewModel(factory = viewModelFactory)
                    MessagingScreen(
                        viewModel = vm,
                        onOpenDiscovery = {
                            navController.navigate(Screen.Discovery.route) {
                                popUpTo(navController.graph.findStartDestination().id) {
                                    saveState = true
                                }
                                launchSingleTop = true
                                restoreState = true
                            }
                        }
                    )
                }
                composable(Screen.AdaptiveLink.route) {
                    val vm: AdaptiveLinkViewModel = viewModel(factory = viewModelFactory)
                    AdaptiveLinkScreen(viewModel = vm)
                }
                composable(Screen.NetworkMonitoring.route) {
                    val vm: NetworkMonitoringViewModel = viewModel(factory = viewModelFactory)
                    NetworkMonitoringScreen(viewModel = vm)
                }
                composable(Screen.MlAnalytics.route) {
                    val vm: MlAnalyticsViewModel = viewModel(factory = viewModelFactory)
                    MlAnalyticsScreen(viewModel = vm)
                }
                composable(Screen.ExperimentMode.route) {
                    val vm: ExperimentViewModel = viewModel(factory = viewModelFactory)
                    ExperimentScreen(viewModel = vm)
                }
                composable(Screen.Settings.route) {
                    val vm: SettingsViewModel = viewModel(factory = viewModelFactory)
                    SettingsScreen(
                        viewModel = vm,
                        onRequestPermissions = onRequestPermissions,
                        onNavigate = { navController.navigate(it) { launchSingleTop = true } }
                    )
                }
            }
        }
    }
}
