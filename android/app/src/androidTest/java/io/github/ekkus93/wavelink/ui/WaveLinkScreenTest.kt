package io.github.ekkus93.wavelink.ui

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.platform.app.InstrumentationRegistry
import io.github.ekkus93.wavelink.protocol.PlaybackStats
import io.github.ekkus93.wavelink.service.BridgeState
import io.github.ekkus93.wavelink.transport.HostStatus
import io.github.ekkus93.wavelink.ui.theme.WaveLinkTheme
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import java.io.File

class WaveLinkScreenTest {
    @get:Rule val compose = createComposeRule()

    @Test fun interactionAndScreenshotMatrix() {
        val state = mutableStateOf(BridgeState())
        val dark = mutableStateOf(true)
        var started = false
        var approved = false
        var copied = false
        compose.setContent {
            WaveLinkTheme(dark=dark.value) {
                WaveLinkScreen(state.value,true,"UI test fixture",emptyList(),true,
                    if(dark.value) "Dark" else "Light",
                    onStart={started=true},onStop={},onDiscover={},onBluetoothSettings={},onAppSettings={},
                    onApprove={id,allow->approved=id==42L && allow},onVolume={},onMute={},
                    onTheme={dark.value=it!="Light"},onNotifications={},onRefreshDevices={},
                    onCopyDiagnostics={copied=true})
            }
        }
        compose.onNodeWithText("Ready to connect").assertExists()
        screenshot("disconnected-dark")
        compose.onNodeWithText("Start local test listener").performScrollTo().performClick()
        compose.onNodeWithText("Start controlled Bluetooth test?").assertExists()
        compose.onNodeWithText("Start test").performClick()
        compose.runOnIdle { assertTrue(started) }
        compose.runOnIdle {
            state.value=BridgeState(HostStatus(true,"approval","Confirm this computer","Fixture PC","AA:BB",42))
        }
        compose.onNodeWithText("Approve this test session").performScrollTo().performClick()
        compose.runOnIdle {
            assertTrue(approved)
            state.value=BridgeState(HostStatus(true,"streaming","Streaming audio","Fixture PC","AA:BB"),
                PlaybackStats(60,0,0,48000,false,"focused","speaker"),0.55f,0.75f,false)
        }
        compose.onNodeWithText("Fixture PC").performScrollTo()
        screenshot("connected-dark")
        compose.runOnIdle { dark.value=false }
        screenshot("connected-light")
        compose.onNodeWithText("Diagnostics").performClick()
        compose.onNodeWithText("Receiver buffer").assertExists()
        screenshot("diagnostics-light")
        compose.onNodeWithText("Copy sanitized diagnostics").performScrollTo().performClick()
        compose.runOnIdle { assertTrue(copied) }
    }

    private fun screenshot(name: String) {
        compose.waitForIdle()
        val instrumentation=InstrumentationRegistry.getInstrumentation()
        val bitmap=checkNotNull(instrumentation.uiAutomation.takeScreenshot())
        val dir=File(instrumentation.targetContext.filesDir,"wavelink-screenshots").apply { mkdirs() }
        try {
            File(dir,"$name.png").outputStream().use { out ->
                assertTrue(bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG,100,out))
            }
        } finally { bitmap.recycle() }
    }
}
