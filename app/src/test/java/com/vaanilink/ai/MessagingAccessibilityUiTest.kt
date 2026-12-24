package com.vaanilink.ai

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.vaanilink.ai.data.repository.TransportRepository
import com.vaanilink.ai.ui.screens.DashboardScreen
import com.vaanilink.ai.ui.screens.MessagingScreen
import com.vaanilink.ai.ui.theme.VaaniLinkTheme
import com.vaanilink.ai.ui.viewmodel.DashboardViewModel
import com.vaanilink.ai.ui.viewmodel.MessagingViewModel
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class MessagingAccessibilityUiTest {
    @get:Rule val compose = createComposeRule()

    @Test fun disconnectedHomeHasVisibleActionAtDoubleFontScale() {
        val repository = TransportRepository()
        var destination = ""
        val viewModel = DashboardViewModel(repository)
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, 2f)) {
                VaaniLinkTheme { DashboardScreen(viewModel) { destination = it } }
            }
        }
        compose.onNodeWithText("Find nearby devices").performScrollTo().assertIsDisplayed().performClick()
        assertEquals("discovery", destination)
        repository.release()
    }

    @Test fun disconnectedChatExplainsConnectionAndDisablesSend() {
        val repository = TransportRepository()
        var openedDevices = false
        val viewModel = MessagingViewModel(repository)
        compose.setContent {
            VaaniLinkTheme { MessagingScreen(viewModel) { openedDevices = true } }
        }
        compose.onNodeWithText("Send").assertIsDisplayed().assertIsNotEnabled()
        compose.onNodeWithText("Find nearby devices").assertIsDisplayed().performClick()
        assertEquals(true, openedDevices)
        repository.release()
    }
}
