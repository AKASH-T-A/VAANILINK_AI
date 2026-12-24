package com.vaanilink.ai

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.Rule
import org.junit.Test

class NavigationTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Test
    fun mainTabsAndDisconnectedChat() {
        compose.waitUntil(timeoutMillis = 5_000) {
            compose.onAllNodesWithContentDescription("How to connect").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithContentDescription("How to connect").performClick()
        compose.onNodeWithText("How to connect").assertIsDisplayed()
        compose.onNodeWithContentDescription("Close guide").performClick()
        compose.onNodeWithText("Find nearby devices").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Find nearby devices").performClick()
        compose.onNodeWithText("Nearby devices").assertIsDisplayed()
        compose.onNodeWithText("Home").performClick()
        compose.onNodeWithText("Find nearby devices").performScrollTo().assertIsDisplayed()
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
