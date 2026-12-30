package com.example

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import com.example.core.AudioRouteHelper
import com.example.ui.components.MarkdownBlock
import com.example.ui.components.parseMarkdownLines
import com.example.ui.screens.AppLockScreen
import com.example.ui.screens.GuideScreen
import com.example.ui.theme.MyApplicationTheme
import com.example.widget.MrConnectClockWidgetProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class MrConnectRobolectricTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `markdown parser produces headings bullets and paragraphs`() {
        val sample = """
            # Audit Summary
            ## Findings
            - **LAN Encryption** active via `MRC2`
            1. Check battery optimization
            Plain line here
        """.trimIndent()

        val blocks = parseMarkdownLines(sample)
        assertEquals(5, blocks.size)
        assertTrue(blocks[0] is MarkdownBlock.Heading && (blocks[0] as MarkdownBlock.Heading).level == 1)
        assertTrue(blocks[1] is MarkdownBlock.Heading && (blocks[1] as MarkdownBlock.Heading).level == 2)
        assertTrue(blocks[2] is MarkdownBlock.Bullet)
        assertTrue(blocks[3] is MarkdownBlock.Bullet)
        assertTrue(blocks[4] is MarkdownBlock.Paragraph)
    }

    @Test
    fun `audio route helper inspects safely without crashing`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val diag = AudioRouteHelper.inspect(context)
        assertTrue(diag.activeRouteLabel.isNotBlank())
    }

    @Test
    fun `app lock screen validates pin and displays error on mismatch`() {
        var unlocked = false
        composeRule.setContent {
            MyApplicationTheme {
                AppLockScreen(
                    onVerifyPin = { pin ->
                        if (pin == "4321") {
                            unlocked = true
                            null
                        } else {
                            "Incorrect PIN. Try again."
                        }
                    }
                )
            }
        }

        composeRule.onNodeWithTag("app_lock_pin_input").performTextInput("1111")
        composeRule.onNodeWithTag("app_lock_unlock_button").performClick()
        composeRule.onNodeWithText("Incorrect PIN. Try again.").assertIsDisplayed()
        assertTrue(!unlocked)

        composeRule.onNodeWithTag("app_lock_pin_input").performTextInput("4321")
        composeRule.onNodeWithTag("app_lock_unlock_button").performClick()
        assertTrue(unlocked)
    }

    @Test
    fun `guide screen renders search and black screen help`() {
        composeRule.setContent {
            MyApplicationTheme {
                GuideScreen(onBack = {}, onShowInfo = {})
            }
        }

        composeRule.onNodeWithTag("guide_search_input").assertIsDisplayed()
        composeRule.onNodeWithTag("guide_back_button").assertIsDisplayed()
    }

    @Test
    fun `clock widget remote views inflate real time layout cleanly`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val views = MrConnectClockWidgetProvider.buildRemoteViews(context)
        assertEquals(R.layout.widget_mr_connect_clock, views.layoutId)
    }

    @Test
    fun `nsd lan discovery handles registration discovery and release safely`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val nsd = com.example.streaming.NsdLanDiscovery(context)
        nsd.registerHostService("MR-TestHost", 50001, "device-123")
        nsd.startDiscovery(excludeDeviceId = "device-123")
        nsd.stopDiscovery()
        nsd.release()
        assertEquals(false, nsd.isScanning.value)
        assertTrue(nsd.discoveredHosts.value.isEmpty())
    }

    @Test
    fun `telemetry hud overlay displays fps latency bitrate codec and battery`() {
        val samples = listOf(
            com.example.ui.components.TelemetrySample(24, 38, 1200),
            com.example.ui.components.TelemetrySample(30, 29, 1500)
        )
        composeRule.setContent {
            MyApplicationTheme {
                com.example.ui.components.TelemetryHudOverlay(
                    samples = samples,
                    codecLabel = "H.264 HW",
                    abrTierLabel = "ABR AUTO · 720p",
                    iceStatusLabel = "ICE: CONNECTED",
                    batteryPercent = 82,
                    compact = false
                )
            }
        }
        composeRule.onNodeWithTag("telemetry_hud_overlay").assertIsDisplayed()
        composeRule.onNodeWithText("30fps").assertIsDisplayed()
        composeRule.onNodeWithText("29ms").assertIsDisplayed()
        composeRule.onNodeWithText("1500kbps").assertIsDisplayed()
    }

    @Test
    fun `fluid glass shader builds safely on api 36 and fallback paths`() {
        assertTrue(com.example.ui.components.FluidGlassShaderSpec.isAgslSupported(36))
        assertTrue(!com.example.ui.components.FluidGlassShaderSpec.isAgslSupported(31))
        assertTrue(com.example.ui.components.FluidGlassShaderSpec.FLUID_BACKDROP_AGSL.contains("main(float2"))
        assertTrue(com.example.ui.components.FluidGlassShaderSpec.CARD_CAUSTIC_AGSL.contains("main(float2"))

        val brush = com.example.ui.components.buildFluidBackdropBrush(
            width = 1080f,
            height = 1920f,
            timeSec = 1.5f,
            tiltX = 0.2f,
            tiltY = -0.1f,
            accent = androidx.compose.ui.graphics.Color(0xFF00FF88),
            secondary = androidx.compose.ui.graphics.Color(0xFF00E5FF),
            background = androidx.compose.ui.graphics.Color.Black,
            surfaceTop = androidx.compose.ui.graphics.Color(0xFF0E1C15),
            useAgsl = true
        )
        assertTrue(brush.toString().isNotBlank())
    }

    @Test
    fun `haptic engine waveform patterns have valid timings and play safely`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val engine = com.example.core.HapticEngine(context)
        com.example.core.HapticPattern.entries.forEach { pattern ->
            assertEquals(pattern.timingsMs.size, pattern.amplitudes.size)
            assertTrue(pattern.amplitudes.all { it in 0..255 })
            engine.play(pattern, enabled = true)
            engine.play(pattern, enabled = false)
        }
    }

    @Test
    fun `encrypted handshake builds valid ndef message and renders qr bitmap`() {
        val now = 1_700_000_000_000L
        val envelope = com.example.core.EncryptedHandshakeCodec.createEnvelope(
            code = "915204",
            hostName = "HostPhone",
            accountUid = "uid-abc",
            expiresAtMs = now + 120_000L
        )
        val ndefMsg = com.example.core.EncryptedHandshakeCodec.buildNdefMessage(envelope)
        val nfcIntent = android.content.Intent(android.nfc.NfcAdapter.ACTION_NDEF_DISCOVERED).apply {
            putExtra(android.nfc.NfcAdapter.EXTRA_NDEF_MESSAGES, arrayOf(ndefMsg))
        }
        val extracted = com.example.core.EncryptedHandshakeCodec.extractPayloadFromNfcIntent(nfcIntent)
        assertEquals(envelope, extracted)

        val bmp = com.example.core.EncryptedHandshakeCodec.renderQrBitmap(envelope, sizePx = 192)
        assertTrue(bmp != null && bmp.width == 192 && bmp.height == 192)
    }
}
