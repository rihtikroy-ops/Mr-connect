package com.example

import com.example.core.AppMetadata
import com.example.core.CryptoUtils
import com.example.core.DiagnosticSanitizer
import com.example.core.FeatureInfoCatalog
import com.example.core.LanFrameCipher
import com.example.core.SlidingWindowRateLimiter
import com.example.data.model.StreamQualityPreset
import com.example.streaming.AdaptiveBitrateController
import com.example.streaming.StunBindingProbe
import com.example.streaming.YuvColorConverter
import java.nio.ByteBuffer
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MrConnectUnitTest {

    @Test
    fun `pairing code generation produces valid 6 digit numeric strings`() {
        repeat(25) {
            val code = CryptoUtils.generateSixDigitCode()
            assertEquals(6, code.length)
            assertTrue(CryptoUtils.isValidPairingCode(code))
        }
        assertFalse(CryptoUtils.isValidPairingCode("12345"))
        assertFalse(CryptoUtils.isValidPairingCode("12ab56"))
        assertFalse(CryptoUtils.isValidPairingCode("1234567"))
    }

    @Test
    fun `sha256 hashing and constant time comparison work reliably`() {
        val tokenA = CryptoUtils.generateEphemeralSessionToken()
        val tokenB = CryptoUtils.generateEphemeralSessionToken()
        assertNotEquals(tokenA, tokenB)
        val hashA = CryptoUtils.sha256Hex(tokenA)
        assertEquals(64, hashA.length)
        assertTrue(CryptoUtils.constantTimeEquals(hashA, CryptoUtils.sha256Hex(tokenA)))
        assertFalse(CryptoUtils.constantTimeEquals(hashA, CryptoUtils.sha256Hex(tokenB)))
    }

    @Test
    fun `sliding window rate limiter blocks after max attempts and recovers after window`() {
        var now = 1_000L
        val limiter = SlidingWindowRateLimiter(maxAttempts = 3, windowMs = 10_000L, clock = { now })
        assertTrue(limiter.allowAttempt("dev"))
        assertTrue(limiter.allowAttempt("dev"))
        assertTrue(limiter.allowAttempt("dev"))
        assertFalse(limiter.allowAttempt("dev"))
        assertTrue(limiter.remainingCooldownSeconds("dev") >= 1)

        now += 11_000L
        assertTrue(limiter.allowAttempt("dev"))
    }

    @Test
    fun `diagnostic sanitizer redacts passwords oauth secrets api keys jwt and emails`() {
        val raw = "password=secret123 client_secret=GOCSPX-abcdef123456 key=AIzaSy1234567890abcdefghij email user@example.com"
        val clean = DiagnosticSanitizer.sanitize(raw)
        assertFalse(clean.contains("secret123"))
        assertFalse(clean.contains("GOCSPX-"))
        assertFalse(clean.contains("AIzaSy"))
        assertFalse(clean.contains("user@example.com"))
        assertTrue(clean.contains("[REDACTED"))
    }

    @Test
    fun `feature info catalog contains complete non empty metadata and step by step guides`() {
        val specs = FeatureInfoCatalog.allSpecs
        assertTrue(specs.any { it.id == "cloud_relay_guide" })
        assertTrue(specs.any { it.id == "host_endpoint_guide" })
        assertTrue(specs.any { it.id == "ephemeral_token_guide" })
        specs.forEach { spec ->
            assertTrue("title empty for ${spec.id}", spec.title.isNotBlank())
            assertTrue("whatItDoes empty for ${spec.id}", spec.whatItDoes.isNotBlank())
            assertTrue("howToUse empty for ${spec.id}", spec.howToUse.isNotBlank())
            assertTrue("requiredPermissions empty for ${spec.id}", spec.requiredPermissions.isNotBlank())
            assertTrue("securityImplications empty for ${spec.id}", spec.securityImplications.isNotBlank())
            assertTrue("whenDisabled empty for ${spec.id}", spec.whenDisabled.isNotBlank())
            assertTrue("simpleNote empty for ${spec.id}", spec.simpleNote.isNotBlank())
            assertTrue("stepByStepGuide empty for ${spec.id}", spec.stepByStepGuide.isNotEmpty())
        }
    }

    @Test
    fun `lan frame cipher encrypts decrypts and rejects tampered ciphertext or aad`() {
        val tokenHash = CryptoUtils.sha256Hex("ephemeral-token-test-value-123456")
        val salt = LanFrameCipher.generateSalt()
        val sender = LanFrameCipher(tokenHash, salt)
        val receiver = LanFrameCipher(tokenHash, salt)

        val payload = "jpeg-frame-bytes-sample-0123456789".toByteArray(Charsets.UTF_8)
        val (iv, ciphertext) = sender.encrypt(packetType = 1, seq = 42L, timestampMs = 1_700_000_000L, plaintext = payload)

        // Ciphertext differs from plaintext and round-trips identically
        assertFalse(payload.contentEquals(ciphertext))
        val decrypted = receiver.decrypt(packetType = 1, seq = 42L, timestampMs = 1_700_000_000L, iv = iv, ciphertext = ciphertext)
        assertArrayEquals(payload, decrypted)

        // Tampered ciphertext throws AEADBadTagException
        val tampered = ciphertext.copyOf()
        tampered[0] = (tampered[0].toInt() xor 0xFF).toByte()
        val tamperFailed = runCatching {
            receiver.decrypt(1, 42L, 1_700_000_000L, iv, tampered)
        }.isFailure
        assertTrue("Expected decryption to fail on tampered ciphertext", tamperFailed)

        // Wrong sequence AAD fails
        val wrongSeqFailed = runCatching {
            receiver.decrypt(1, 43L, 1_700_000_000L, iv, ciphertext)
        }.isFailure
        assertTrue("Expected decryption to fail on mismatched sequence AAD", wrongSeqFailed)
    }

    @Test
    fun `salted app pin hash is deterministic per salt and differs across salts`() {
        val salt1 = LanFrameCipher.generatePinSaltHex()
        val salt2 = LanFrameCipher.generatePinSaltHex()
        val hash1 = LanFrameCipher.hashPin("2580", salt1)
        val hash1Again = LanFrameCipher.hashPin("2580", salt1)
        val hash2 = LanFrameCipher.hashPin("2580", salt2)
        val wrongPin = LanFrameCipher.hashPin("2581", salt1)

        assertTrue(CryptoUtils.constantTimeEquals(hash1, hash1Again))
        assertNotEquals(hash1, hash2)
        assertNotEquals(hash1, wrongPin)
    }

    @Test
    fun `app metadata exposes accurate developer contact and architecture breakdown`() {
        assertEquals("+91 7449689173", AppMetadata.DEVELOPER_CONTACT)
        assertEquals("sajanrana602@gmail.com", AppMetadata.DEVELOPER_EMAIL)
        assertTrue(AppMetadata.architectureBreakdown.size >= 5)
        AppMetadata.architectureBreakdown.forEach { spec ->
            assertTrue(spec.component.isNotBlank())
            assertTrue(spec.mechanism.isNotBlank())
        }
    }

    @Test
    fun `argbToNv12 outputs exact YUV420 byte size for even capture dimensions`() {
        val w = 16
        val h = 16
        val pixels = IntArray(w * h) { 0xFF00FF88.toInt() }
        val nv12 = YuvColorConverter.argbToNv12(pixels, w, h)
        assertEquals(w * h + (w * h) / 2, nv12.size)
        // Ensure Y luminance is non-zero for neon emerald pixels
        assertTrue((nv12[0].toInt() and 0xFF) > 100)
    }

    @Test
    fun `stun binding parser extracts ipv4 endpoint and rejects wrong tx id`() {
        val cookie = 0x2112A442
        val txId = ByteArray(12) { (it + 1).toByte() }
        // Encode IPv4 203.0.113.5:51420 as XOR-MAPPED-ADDRESS
        val rawPort = 51420 xor (cookie ushr 16)
        val cookieBytes = ByteBuffer.allocate(4).putInt(cookie).array()
        val ipBytes = byteArrayOf(203.toByte(), 0, 113, 5)
        val xIp = ByteArray(4) { i -> (ipBytes[i].toInt() xor cookieBytes[i].toInt()).toByte() }

        val packet = ByteBuffer.allocate(32).apply {
            putShort(0x0101) // Binding Success Response
            putShort(12)     // Attribute length (4 header + 8 value)
            putInt(cookie)
            put(txId)
            putShort(0x0020) // XOR-MAPPED-ADDRESS
            putShort(8)
            put(0)
            put(0x01)        // IPv4
            putShort(rawPort.toShort())
            put(xIp)
        }.array()

        assertEquals("203.0.113.5:51420", StunBindingProbe.parseMappedAddress(packet, packet.size, txId))
        val wrongTxId = ByteArray(12) { 0 }
        assertEquals(null, StunBindingProbe.parseMappedAddress(packet, packet.size, wrongTxId))
    }

    @Test
    fun `adaptive bitrate controller scales down under congestion respects cooldown and recovers`() {
        var now = 10_000L
        val abr = AdaptiveBitrateController(
            initialPreset = StreamQualityPreset.P1080,
            initialFps = 60,
            clockMs = { now }
        )

        // Repeated congestion ticks respect 4s cooldown then reduce bitrate, FPS, and preset
        val d1 = abr.evaluate(measuredFps = 12, frameEncodeLatencyMs = 240L, onCellular = true)
        assertTrue(d1.targetFps < 60)
        assertTrue(d1.h264BitrateBps < 3_200_000)

        // Within cooldown window (<4s) -> no step change
        now += 1_000L
        val dCooldown = abr.evaluate(measuredFps = 8, frameEncodeLatencyMs = 300L, onCellular = true)
        assertEquals(d1.h264BitrateBps, dCooldown.h264BitrateBps)

        // Step down all the way under sustained poor link
        repeat(5) {
            now += 5_000L
            abr.evaluate(measuredFps = 8, frameEncodeLatencyMs = 250L, onCellular = true)
        }
        now += 5_000L
        val lowTier = abr.evaluate(measuredFps = 8, frameEncodeLatencyMs = 250L, onCellular = true)
        assertTrue(lowTier.preset.height <= StreamQualityPreset.P720.height)

        // Recover on strong Wi-Fi
        repeat(8) {
            now += 5_000L
            abr.evaluate(measuredFps = 30, frameEncodeLatencyMs = 20L, onCellular = false)
        }
        now += 5_000L
        val recovered = abr.evaluate(measuredFps = 58, frameEncodeLatencyMs = 18L, onCellular = false)
        assertTrue(recovered.h264BitrateBps > lowTier.h264BitrateBps)
    }

    @Test
    fun `ar annotation codec round trips laser coordinates and neon strokes cleanly`() {
        val original = com.example.streaming.ArAnnotationPayload(
            laserX = 0.42f,
            laserY = 0.75f,
            laserActive = true,
            strokes = listOf(
                com.example.streaming.ArStroke(
                    id = "s1",
                    colorHex = 0xFF00FF88L,
                    points = listOf(
                        com.example.streaming.ArNormPoint(0.1f, 0.2f),
                        com.example.streaming.ArNormPoint(0.9f, 0.8f)
                    )
                )
            ),
            updatedAtMs = 1_700_000_123L
        )
        val encoded = com.example.streaming.ArAnnotationCodec.encode(original)
        val decoded = com.example.streaming.ArAnnotationCodec.decode(encoded)
        assertTrue(decoded.laserActive)
        assertEquals(0.42f, decoded.laserX, 0.01f)
        assertEquals(0.75f, decoded.laserY, 0.01f)
        assertEquals(1, decoded.strokes.size)
        assertEquals(2, decoded.strokes.first().points.size)
        assertEquals(0xFF00FF88L, decoded.strokes.first().colorHex)
    }

    @Test
    fun `gyro parallax math remaps all display rotations and clamps tilt`() {
        assertEquals(
            android.hardware.SensorManager.AXIS_X to android.hardware.SensorManager.AXIS_Y,
            com.example.ui.components.GyroParallaxMath.remapRotationAxes(android.view.Surface.ROTATION_0)
        )
        assertEquals(
            android.hardware.SensorManager.AXIS_Y to android.hardware.SensorManager.AXIS_MINUS_X,
            com.example.ui.components.GyroParallaxMath.remapRotationAxes(android.view.Surface.ROTATION_90)
        )
        assertEquals(
            android.hardware.SensorManager.AXIS_MINUS_X to android.hardware.SensorManager.AXIS_MINUS_Y,
            com.example.ui.components.GyroParallaxMath.remapRotationAxes(android.view.Surface.ROTATION_180)
        )
        assertEquals(
            android.hardware.SensorManager.AXIS_MINUS_Y to android.hardware.SensorManager.AXIS_X,
            com.example.ui.components.GyroParallaxMath.remapRotationAxes(android.view.Surface.ROTATION_270)
        )
        assertEquals(1f, com.example.ui.components.GyroParallaxMath.normalizeTilt(1.2f), 0.001f)
        assertEquals(-1f, com.example.ui.components.GyroParallaxMath.normalizeTilt(-1.2f), 0.001f)
    }

    @Test
    fun `matrix customization studio presets and math clamp speed and density safely`() {
        val entries = com.example.ui.components.MatrixGlyphStyle.entries
        assertEquals(4, entries.size)
        entries.forEach { style ->
            assertTrue(style.label.isNotBlank())
            assertTrue(style.glyphs.length >= 16)
        }
        assertEquals(0.5f, com.example.ui.components.MatrixStudioMath.clampSpeed(0.1f), 0.001f)
        assertEquals(2.0f, com.example.ui.components.MatrixStudioMath.clampSpeed(5.0f), 0.001f)
        assertEquals(0.5f, com.example.ui.components.MatrixStudioMath.clampDensity(0.1f), 0.001f)
        assertEquals(1.5f, com.example.ui.components.MatrixStudioMath.clampDensity(3.0f), 0.001f)
        assertEquals(
            0,
            com.example.ui.components.MatrixStudioMath.computeColumnCount(
                com.example.ui.theme.AnimationMode.OFF,
                1.5f
            )
        )
        assertTrue(
            com.example.ui.components.MatrixStudioMath.computeColumnCount(
                com.example.ui.theme.AnimationMode.HIGH,
                1.5f
            ) > com.example.ui.components.MatrixStudioMath.computeColumnCount(
                com.example.ui.theme.AnimationMode.ECO,
                0.5f
            )
        )
    }

    @Test
    fun `encrypted handshake codec signs verifies rejects tampering and renders qr matrix`() {
        val now = 1_700_000_000_000L
        val envelope = com.example.core.EncryptedHandshakeCodec.createEnvelope(
            code = "482910",
            hostName = "Pixel-Host",
            accountUid = "uid-owner-01",
            expiresAtMs = now + 300_000L
        )
        val verified = com.example.core.EncryptedHandshakeCodec.verifyAndExtract(
            payload = envelope,
            accountUid = "uid-owner-01",
            nowMs = now + 10_000L
        )
        assertTrue(verified.isSuccess)
        assertEquals("482910", verified.getOrThrow().pairingCode)
        assertEquals("Pixel-Host", verified.getOrThrow().hostName)

        // Wrong Google account UID fails signature
        assertTrue(
            com.example.core.EncryptedHandshakeCodec.verifyAndExtract(
                payload = envelope,
                accountUid = "uid-other-user",
                nowMs = now + 10_000L
            ).isFailure
        )

        // Expired handshake rejected
        assertTrue(
            com.example.core.EncryptedHandshakeCodec.verifyAndExtract(
                payload = envelope,
                accountUid = "uid-owner-01",
                nowMs = now + 600_000L
            ).isFailure
        )

        // Tampered code rejected
        val tampered = envelope.replace("482910", "482911")
        assertTrue(
            com.example.core.EncryptedHandshakeCodec.verifyAndExtract(
                payload = tampered,
                accountUid = "uid-owner-01",
                nowMs = now + 10_000L
            ).isFailure
        )

        // ZXing QR BitMatrix generation
        val matrix = com.example.core.EncryptedHandshakeCodec.buildQrMatrix(envelope, 256)
        assertEquals(256, matrix.width)
        assertEquals(256, matrix.height)
    }
}
