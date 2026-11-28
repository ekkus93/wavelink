package io.github.ekkus93.wavelink.ui

import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import io.github.ekkus93.wavelink.MainActivity
import org.junit.Rule
import org.junit.Test

class ActivityRecreationTest {
    @get:Rule val compose=createAndroidComposeRule<MainActivity>()

    @Test fun navigationSurvivesActivityRecreationWithoutBluetooth() {
        compose.onNodeWithText("Settings").performClick()
        compose.onNodeWithText("Appearance").assertExists()
        compose.activityRule.scenario.recreate()
        compose.waitForIdle()
        compose.onNodeWithText("Appearance").assertExists()
        compose.onNodeWithText("Devices").performClick()
        compose.onNodeWithText("Paired devices").assertExists()
    }
}
