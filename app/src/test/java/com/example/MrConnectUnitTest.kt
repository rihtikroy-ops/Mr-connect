package com.example

import com.example.core.AppMetadata
import com.example.core.CryptoUtils
import com.example.core.DiagnosticSanitizer
import com.example.core.FeatureInfoCatalog
import com.example.core.LanFrameCipher
import com.example.core.SlidingWindowRateLimiter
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
}
