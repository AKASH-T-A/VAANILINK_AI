package com.vaanilink.ai

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.Rule
import org.junit.Test

class NavigationTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Test
    fun offlineSosPractice() {
        compose.waitUntil(timeoutMillis = 10_000) {
            compose.onAllNodesWithText("SOS  /  Emergency help").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("SOS  /  Emergency help").performClick()
        compose.onNodeWithText("Ask for help?").assertIsDisplayed()
        compose.onNodeWithText("Cancel").performClick()
        compose.onNodeWithText("Settings").performClick()
        compose.onNodeWithText("Emergency contacts").performClick()
        compose.onNodeWithText("Practice SOS on this phone").performScrollTo().performClick()
        compose.onNodeWithText("Cancel").performClick()
        compose.onNodeWithText("Practice SOS on this phone").performClick()
        compose.mainClock.advanceTimeBy(3500)
        compose.onNodeWithText("Confirm practice").performClick()
        compose.onNodeWithText("Practice complete").assertIsDisplayed()
        compose.onNodeWithText("Done").performClick()
    }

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
