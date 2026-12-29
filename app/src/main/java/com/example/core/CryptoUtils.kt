package com.example.core

import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.ConcurrentHashMap

/**
 * Cryptographic helpers and lightweight in-memory rate limiting for pairing codes
 * and ephemeral session tokens.
 */
object CryptoUtils {
    private val secureRandom = SecureRandom()
    private const val TOKEN_BYTES = 24
    private const val HEX_CHARS = "0123456789abcdef"

    fun generateSixDigitCode(): String {
        val value = secureRandom.nextInt(900_000) + 100_000
        return value.toString()
    }

    fun isValidPairingCode(code: String): Boolean {
        return code.length == 6 && code.all { it.isDigit() }
    }

    fun generateEphemeralSessionToken(): String {
        val bytes = ByteArray(TOKEN_BYTES)
        secureRandom.nextBytes(bytes)
        return bytesToHex(bytes)
    }

    fun sha256Hex(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
        return bytesToHex(digest)
    }

    fun constantTimeEquals(a: String, b: String): Boolean {
        return MessageDigest.isEqual(a.toByteArray(Charsets.UTF_8), b.toByteArray(Charsets.UTF_8))
    }

    private fun bytesToHex(bytes: ByteArray): String {
        val chars = CharArray(bytes.size * 2)
        for (i in bytes.indices) {
            val v = bytes[i].toInt() and 0xFF
            chars[i * 2] = HEX_CHARS[v ushr 4]
            chars[i * 2 + 1] = HEX_CHARS[v and 0x0F]
        }
        return String(chars)
    }
}

/**
 * Sliding-window rate limiter to deter brute-force pairing code attempts.
 */
class SlidingWindowRateLimiter(
    private val maxAttempts: Int = 5,
    private val windowMs: Long = 60_000L,
    private val clock: () -> Long = { System.currentTimeMillis() }
) {
    private val attempts = ConcurrentHashMap<String, MutableList<Long>>()

    fun allowAttempt(key: String): Boolean {
        val now = clock()
        val list = attempts.getOrPut(key) { mutableListOf() }
        synchronized(list) {
            list.removeAll { now - it > windowMs }
            if (list.size >= maxAttempts) {
                return false
            }
            list.add(now)
            return true
        }
    }

    fun remainingCooldownSeconds(key: String): Int {
        val now = clock()
        val list = attempts[key] ?: return 0
        synchronized(list) {
            list.removeAll { now - it > windowMs }
            if (list.size < maxAttempts) return 0
            val oldest = list.minOrNull() ?: return 0
            return (((windowMs - (now - oldest)) + 999L) / 1000L).toInt().coerceAtLeast(1)
        }
    }

    fun reset(key: String) {
        attempts.remove(key)
    }
}

/**
 * Authenticated AES-256-GCM packet cipher for Direct LAN Turbo screen & audio frames.
 * Key is derived via SHA-256 from the ephemeral session token and a random 16-byte per-connection salt.
 * Every packet uses a fresh 12-byte random IV and binds packetType + sequence + timestamp as AAD.
 */
class LanFrameCipher(
    sessionTokenHashOrSecret: String,
    salt: ByteArray
) {
    private val secureRandom = java.security.SecureRandom()
    private val keySpec: javax.crypto.spec.SecretKeySpec

    init {
        val md = MessageDigest.getInstance("SHA-256")
        md.update(sessionTokenHashOrSecret.toByteArray(Charsets.UTF_8))
        md.update(":MRConnectLAN-v2:".toByteArray(Charsets.UTF_8))
        md.update(salt)
        keySpec = javax.crypto.spec.SecretKeySpec(md.digest(), "AES")
    }

    fun encrypt(
        packetType: Int,
        seq: Long,
        timestampMs: Long,
        plaintext: ByteArray
    ): Pair<ByteArray, ByteArray> {
        val iv = ByteArray(IV_BYTES)
        secureRandom.nextBytes(iv)
        val cipher = javax.crypto.Cipher.getInstance(TRANSFORMATION)
        cipher.init(
            javax.crypto.Cipher.ENCRYPT_MODE,
            keySpec,
            javax.crypto.spec.GCMParameterSpec(TAG_BITS, iv)
        )
        cipher.updateAAD(buildAad(packetType, seq, timestampMs))
        val ciphertext = cipher.doFinal(plaintext)
        return iv to ciphertext
    }

    fun decrypt(
        packetType: Int,
        seq: Long,
        timestampMs: Long,
        iv: ByteArray,
        ciphertext: ByteArray
    ): ByteArray {
        require(iv.size == IV_BYTES) { "Invalid GCM IV length: ${iv.size}" }
        val cipher = javax.crypto.Cipher.getInstance(TRANSFORMATION)
        cipher.init(
            javax.crypto.Cipher.DECRYPT_MODE,
            keySpec,
            javax.crypto.spec.GCMParameterSpec(TAG_BITS, iv)
        )
        cipher.updateAAD(buildAad(packetType, seq, timestampMs))
        return cipher.doFinal(ciphertext)
    }

    private fun buildAad(packetType: Int, seq: Long, timestampMs: Long): ByteArray {
        return java.nio.ByteBuffer.allocate(17)
            .put(packetType.toByte())
            .putLong(seq)
            .putLong(timestampMs)
            .array()
    }

    companion object {
        const val IV_BYTES = 12
        const val SALT_BYTES = 16
        private const val TAG_BITS = 128
        private const val TRANSFORMATION = "AES/GCM/NoPadding"

        fun generateSalt(): ByteArray {
            val bytes = ByteArray(SALT_BYTES)
            java.security.SecureRandom().nextBytes(bytes)
            return bytes
        }

        fun hashPin(pin: String, saltHex: String): String {
            return CryptoUtils.sha256Hex("mrc-pin-v1:$saltHex:$pin")
        }

        fun generatePinSaltHex(): String {
            return CryptoUtils.sha256Hex(CryptoUtils.generateEphemeralSessionToken()).take(32)
        }
    }
}
