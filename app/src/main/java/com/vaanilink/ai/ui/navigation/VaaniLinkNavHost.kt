package com.vaanilink.ai.ui.navigation

import androidx.compose.animation.*
import com.vaanilink.ai.sos.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.background
import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.Alignment
import androidx.compose.ui.semantics.Role
import com.vaanilink.ai.ui.components.frostedPanel
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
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
    sos: SosCoordinator,
    viewModelFactory: ViewModelProvider.Factory,
    onRequestPermissions: (List<String>) -> Unit,
    requiredPermissions: () -> List<String>
) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route ?: Screen.Dashboard.route
    val isPrimaryTab = Screen.primaryTabs.any { it.route == currentRoute }
    val currentScreen = Screen.allScreens.firstOrNull { it.route == currentRoute }

    SosDialogs(sos)
    val active by sos.current.collectAsStateWithLifecycle()
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentColor = MaterialTheme.colorScheme.onBackground,
        topBar = {
            if (!isPrimaryTab) {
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
            if (currentScreen !in listOf(Screen.Sos, Screen.Contacts, Screen.SosDiscovery))
            Column(Modifier.navigationBarsPadding().padding(horizontal = 14.dp, vertical = 6.dp)
                .frostedPanel(RoundedCornerShape(28.dp)).padding(6.dp)) {
                Row(Modifier.fillMaxWidth()) {
                    Screen.primaryTabs.forEach { tab ->
                        val selected = currentRoute == tab.route
                        val emphasis = animateFloatAsState(if (selected) 1f else 0f, tween(210), label = "Active tab")
                        val ink by animateColorAsState(
                            if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                            tween(180), label = "Tab color")
                        Column(Modifier.weight(1f).clip(RoundedCornerShape(22.dp))
                            .background(MaterialTheme.colorScheme.primary.copy(alpha = emphasis.value))
                            .selectable(selected, role = Role.Tab, onClick = {
                            if (tab == Screen.Dashboard) {
                                navController.popBackStack(Screen.Dashboard.route, inclusive = false, saveState = true)
                            } else if (!selected) {
                                navController.navigate(tab.route) {
                                    popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            }
                        }).padding(bottom = 10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Spacer(Modifier.height(10.dp))
                            Icon(requireNotNull(tab.icon), null, tint = ink, modifier = Modifier.graphicsLayer {
                                scaleX = 1f + .10f * emphasis.value
                                scaleY = scaleX
                                translationY = -2.dp.toPx() * emphasis.value
                            })
                            Spacer(Modifier.height(4.dp))
                            BasicText(if (tab == Screen.Messaging) "Chats" else tab.title,
                                style = MaterialTheme.typography.labelMedium.copy(color = ink), maxLines = 1,
                                autoSize = TextAutoSize.StepBased(minFontSize = 8.sp, maxFontSize = 12.sp, stepSize = .5.sp))
                        }
                    }
                }
            }
        }
    ) { innerPadding ->
        Box(Modifier.padding(innerPadding)) {
            NavHost(navController = navController, startDestination = Screen.Dashboard.route,
                enterTransition = { fadeIn(tween(200)) + slideInVertically(tween(245)) { it / 24 } },
                exitTransition = { fadeOut(tween(115)) },
                popEnterTransition = { fadeIn(tween(170)) },
                popExitTransition = { fadeOut(tween(145)) + slideOutVertically(tween(160)) { it / 28 } }) {
                composable(Screen.Sos.route) {
                    SosScreen(sos, { navController.navigate(Screen.SosDiscovery.route) },
                        { navController.navigate(Screen.Contacts.route) }, { navController.popBackStack() })
                }
                composable(Screen.Contacts.route) {
                    ContactsScreen(sos)
                }
                composable(Screen.SosDiscovery.route) {
                    val vm: DiscoveryViewModel = viewModel(factory = viewModelFactory)
                    DiscoveryScreen(vm, { onRequestPermissions(requiredPermissions()) },
                        { navController.popBackStack() }, forSos = true)
                }
                composable(Screen.Dashboard.route) {
                    val vm: DashboardViewModel = viewModel(factory = viewModelFactory)
                    DashboardScreen(
                        hasSos = active != null,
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
                        onOpenChat = {
                            navController.navigate(Screen.Messaging.route) {
                                popUpTo(Screen.Dashboard.route)
                                launchSingleTop = true
                            }
                        },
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
