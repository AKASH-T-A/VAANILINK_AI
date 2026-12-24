package com.vaanilink.ai

import android.graphics.Bitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Surface
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.vaanilink.ai.domain.model.*
import com.vaanilink.ai.ui.components.ConnectionBackdrop
import com.vaanilink.ai.ui.components.SectionHeader
import com.vaanilink.ai.ui.theme.VaaniLinkTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class ConnectionBackdropTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun followsEachTransportAndRoutesCancellation() {
        val bt = TransportEndpointState(TransportType.BLUETOOTH_CLASSIC,
            connectionState = TransportConnectionState.CONNECTING, statusMessage = "Waiting for a connection")
        val wifi = bt.copy(transport = TransportType.WIFI_DIRECT)
        val radios = mutableStateOf(listOf(bt))
        var cancelled: TransportType? = null
        val preview = InstrumentationRegistry.getArguments().getString("preview") == "true"
        if (preview) compose.mainClock.autoAdvance = false
        compose.setContent {
            VaaniLinkTheme(ThemeMode.DARK) {
                Surface(Modifier.fillMaxSize()) {
                    Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        SectionHeader("Nearby devices")
                        ConnectionBackdrop(radios.value) { cancelled = it }
                    }
                }
            }
        }

        if (preview) compose.mainClock.advanceTimeByFrame()
        compose.onNodeWithText("Connecting via Bluetooth").assertIsDisplayed()
        if (preview) exportFrames("bluetooth")
        compose.onNodeWithText("Cancel").performClick()
        assertEquals(bt.transport, cancelled)
        compose.runOnIdle { radios.value = listOf(bt.copy(connectionState = TransportConnectionState.DISCONNECTED), wifi) }
        if (preview) compose.mainClock.advanceTimeBy(64)
        compose.onNodeWithText("Connecting via Bluetooth").assertDoesNotExist()
        compose.onNodeWithText("Connecting via Wi-Fi Direct").assertIsDisplayed()
        if (preview) exportFrames("wifi")
        compose.onNodeWithText("Cancel").performClick()
        assertEquals(wifi.transport, cancelled)
        compose.mainClock.autoAdvance = true
        for (state in TransportConnectionState.entries.filter { it != TransportConnectionState.CONNECTING }) {
            compose.runOnIdle { radios.value = listOf(bt.copy(connectionState = state), wifi.copy(connectionState = state)) }
            compose.onNodeWithText("Cancel").assertDoesNotExist()
        }
    }

    // Opt-in visual QA. Capture only this test composition, never the phone screen.
    @OptIn(ExperimentalTestApi::class)
    private fun exportFrames(label: String) {
        val cache = InstrumentationRegistry.getInstrumentation().targetContext.cacheDir
        ZipOutputStream(File(cache, "mesh-$label.zip").outputStream().buffered()).use { zip ->
            repeat(100) { index ->
                compose.mainClock.advanceTimeBy(40, ignoreFrameDuration = true)
                val frame = compose.onRoot().captureToImage().asAndroidBitmap()
                val height = (540 * frame.height / frame.width) and -2
                val small = Bitmap.createScaledBitmap(frame, 540, height, true)
                zip.putNextEntry(ZipEntry("$index.png"))
                small.compress(Bitmap.CompressFormat.PNG, 100, zip)
                zip.closeEntry()
                if (small !== frame) small.recycle()
                frame.recycle()
            }
        }
    }
}
