package io.github.ekkus93.wavelink.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNode
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import io.github.ekkus93.wavelink.security.*
import io.github.ekkus93.wavelink.ui.theme.WaveLinkTheme
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class TrustedDevicesTest {
    @get:Rule val compose=createComposeRule()
    @Test fun renameAndForgetRequireExplicitAction() {
        val id=VerifiedPeerIdentity("AA:BB:CC:DD:EE:FF","a".repeat(64))
        var renamed:String?=null
        var forgotten:VerifiedPeerIdentity?=null
        compose.setContent {
            WaveLinkTheme {
                Column { TrustedDevices(RegistryView(listOf(TrustedPeer(id,"Desktop"))),
                    { identity,label -> assertEquals(id,identity);renamed=label },{ forgotten=it }) }
            }
        }
        compose.onNodeWithText("Desktop").assertExists()
        compose.onNodeWithText("Rename").performClick()
        compose.onNode(hasSetTextAction() and hasText("Desktop")).performTextReplacement("Work PC")
        compose.onNodeWithText("Save").performClick()
        compose.runOnIdle { assertEquals("Work PC",renamed) }
        compose.onNodeWithText("Forget").performClick()
        compose.runOnIdle { assertNull(forgotten) }
        compose.onNodeWithText("Forget computer").performClick()
        compose.runOnIdle { assertEquals(id,forgotten) }
    }
}
