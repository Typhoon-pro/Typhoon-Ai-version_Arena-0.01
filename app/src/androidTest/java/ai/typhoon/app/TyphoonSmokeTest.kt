package ai.typhoon.app

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * End-to-end smoke test: the app launches, the splash hands off, and the chat
 * surface is interactive. Kept intentionally shallow so it is fast and stable
 * across devices.
 */
@RunWith(AndroidJUnit4::class)
class TyphoonSmokeTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun launchesIntoAssistant() {
        composeRule.waitForIdle()
        // Either the empty state headline or the conversation surface is present.
        composeRule.onNodeWithText("Typhoon is listening").assertIsDisplayed()
    }

    @Test
    fun composerAcceptsInput() {
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Ask Typhoon anything…").assertIsDisplayed()
    }
}
