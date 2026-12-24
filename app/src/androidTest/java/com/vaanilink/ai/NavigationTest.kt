package com.vaanilink.ai

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.Rule
import org.junit.Test

class NavigationTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Test
    fun mainTabsAndDisconnectedChat() {
        compose.onNodeWithText("Send a message").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Send a message").performClick()
        compose.onNodeWithText("Nearby devices").assertIsDisplayed()
        compose.onNodeWithText("Home").performClick()
        compose.onNodeWithText("Send a message").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Chats").performClick()
        compose.onNodeWithText("Send").assertIsNotEnabled()
        compose.onNodeWithText("Find nearby devices").performClick()
        compose.onNodeWithText("Nearby devices").assertIsDisplayed()
        compose.onNodeWithText("Settings").performClick()
        compose.onNodeWithText("Appearance").assertIsDisplayed()
        compose.onNodeWithText("Home").performClick()
        compose.onNodeWithText("Recent conversations").performScrollTo().assertIsDisplayed()
    }
}
