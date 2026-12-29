package com.example.core

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import android.util.Log
import java.security.KeyStore
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

private const val TAG = "SecureTokenStore"
private const val KEYSTORE_PROVIDER = "AndroidKeyStore"
private const val KEY_ALIAS = "mr_connect_aes_master_v1"
private const val PREFS_NAME = "mr_connect_encrypted_store"
private const val TRANSFORMATION = "AES/GCM/NoPadding"
private const val GCM_TAG_LENGTH = 128

/**
 * Hardware-backed Android Keystore AES-256-GCM encrypted key-value storage
 * for ephemeral session tokens, device identifiers, and pairing secrets.
 */
class SecureTokenStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    @Volatile
    private var keyUnavailableLogged = false

    private fun getOrCreateKey(): SecretKey? {
        return try {
            val keyStore = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
            val existing = keyStore.getKey(KEY_ALIAS, null) as? SecretKey
            if (existing != null) return existing

            val keyGen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE_PROVIDER)
            val spec = KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
            keyGen.init(spec)
            keyGen.generateKey()
        } catch (e: Exception) {
            if (!keyUnavailableLogged) {
                keyUnavailableLogged = true
                Log.w(TAG, "Android Keystore unavailable; encrypted store operating in memory fallback: ${e.message}")
            }
            null
        }
    }

    private val memoryFallback = java.util.concurrent.ConcurrentHashMap<String, String>()

    fun putSecret(key: String, value: String) {
        val secretKey = getOrCreateKey()
        if (secretKey == null) {
            memoryFallback[key] = value
            return
        }
        try {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, secretKey)
            val iv = cipher.iv
            val ciphertext = cipher.doFinal(value.toByteArray(Charsets.UTF_8))
            val encodedIv = Base64.encodeToString(iv, Base64.NO_WRAP)
            val encodedCipher = Base64.encodeToString(ciphertext, Base64.NO_WRAP)
            prefs.edit().putString(key, "$encodedIv:$encodedCipher").apply()
        } catch (e: Exception) {
            Log.e(TAG, "Encryption failed for key=$key", e)
            memoryFallback[key] = value
        }
    }

    fun getSecret(key: String): String? {
        val stored = prefs.getString(key, null) ?: return memoryFallback[key]
        val secretKey = getOrCreateKey() ?: return memoryFallback[key]
        return try {
            val parts = stored.split(":", limit = 2)
            if (parts.size != 2) return null
            val iv = Base64.decode(parts[0], Base64.NO_WRAP)
            val ciphertext = Base64.decode(parts[1], Base64.NO_WRAP)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, secretKey, GCMParameterSpec(GCM_TAG_LENGTH, iv))
            String(cipher.doFinal(ciphertext), Charsets.UTF_8)
        } catch (e: Exception) {
            Log.w(TAG, "Decryption failed for key=$key; clearing stale entry", e)
            removeSecret(key)
            null
        }
    }

    fun removeSecret(key: String) {
        memoryFallback.remove(key)
        prefs.edit().remove(key).apply()
    }

    fun getOrCreateDeviceId(): String {
        val key = "device_unique_id"
        getSecret(key)?.takeIf { it.matches(Regex("^[a-zA-Z0-9_\\-]{8,64}$")) }?.let { return it }
        val generated = "mrc-" + UUID.randomUUID().toString().replace("-", "").take(20)
        putSecret(key, generated)
        return generated
    }

    fun isHardwareKeystoreActive(): Boolean = getOrCreateKey() != null
}
