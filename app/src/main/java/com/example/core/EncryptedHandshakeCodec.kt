package com.example.core

import android.content.Intent
import android.graphics.Bitmap
import android.nfc.NdefMessage
import android.nfc.NdefRecord
import android.nfc.NfcAdapter
import android.os.Build
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.EncodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.common.BitMatrix
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeWriter
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

data class VerifiedHandshake(
    val pairingCode: String,
    val hostName: String,
    val expiresAtMs: Long
)

object EncryptedHandshakeCodec {
    const val MIME_TYPE = "application/vnd.mrconnect.pair"
    private const val PREFIX = "MRCP1"

    fun createEnvelope(
        code: String,
        hostName: String,
        accountUid: String,
        expiresAtMs: Long
    ): String {
        val cleanCode = code.trim()
        require(CryptoUtils.isValidPairingCode(cleanCode)) { "Pairing code must be 6 digits" }
        val safeHost = hostName
            .replace("|", " ")
            .replace("\n", " ")
            .trim()
            .ifBlank { "MR-Host" }
            .take(40)
        val expSec = (expiresAtMs / 1000L).coerceAtLeast(1L)
        val body = "$PREFIX|$cleanCode|$expSec|$safeHost"
        val sig = hmacHex16(body, accountUid)
        return "$body|$sig"
    }

    fun verifyAndExtract(
        payload: String,
        accountUid: String,
        nowMs: Long = System.currentTimeMillis()
    ): Result<VerifiedHandshake> {
        val trimmed = payload.trim()
        val parts = trimmed.split("|")
        if (parts.size != 5 || parts[0] != PREFIX) {
            return Result.failure(IllegalArgumentException("Not a valid MR Connect QR/NFC handshake."))
        }
        val code = parts[1]
        if (!CryptoUtils.isValidPairingCode(code)) {
            return Result.failure(IllegalArgumentException("Handshake contains an invalid pairing code."))
        }
        val expSec = parts[2].toLongOrNull()
            ?: return Result.failure(IllegalArgumentException("Handshake timestamp is malformed."))
        val host = parts[3].ifBlank { "MR-Host" }
        val actualSig = parts[4]
        val body = parts.subList(0, 4).joinToString("|")
        val expectedSig = hmacHex16(body, accountUid)
        if (!CryptoUtils.constantTimeEquals(actualSig.lowercase(), expectedSig.lowercase())) {
            return Result.failure(SecurityException("Handshake signature mismatch — use the same Google account."))
        }
        val expMs = expSec * 1000L
        if (expMs < nowMs) {
            return Result.failure(IllegalStateException("QR/NFC handshake expired. Generate a fresh code on host."))
        }
        return Result.success(
            VerifiedHandshake(
                pairingCode = code,
                hostName = host,
                expiresAtMs = expMs
            )
        )
    }

    fun buildQrMatrix(payload: String, sizePx: Int = 512): BitMatrix {
        val hints = mapOf(
            EncodeHintType.MARGIN to 1,
            EncodeHintType.CHARACTER_SET to "UTF-8"
        )
        return QRCodeWriter().encode(payload, BarcodeFormat.QR_CODE, sizePx, sizePx, hints)
    }

    fun renderQrBitmap(
        payload: String,
        sizePx: Int = 420,
        fgColor: Int = 0xFF00FF88.toInt(),
        bgColor: Int = 0xFF06100B.toInt()
    ): Bitmap? {
        return runCatching {
            val matrix = buildQrMatrix(payload, sizePx)
            val w = matrix.width
            val h = matrix.height
            val pixels = IntArray(w * h)
            for (y in 0 until h) {
                val offset = y * w
                for (x in 0 until w) {
                    pixels[offset + x] = if (matrix.get(x, y)) fgColor else bgColor
                }
            }
            Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888)
        }.getOrNull()
    }

    fun decodeQrFromYPlane(
        yBytes: ByteArray,
        width: Int,
        height: Int,
        rowStride: Int
    ): String? {
        if (width <= 0 || height <= 0 || yBytes.isEmpty()) return null
        val compact = if (rowStride == width) {
            yBytes
        } else {
            val out = ByteArray(width * height)
            for (row in 0 until height) {
                val srcOffset = row * rowStride
                if (srcOffset + width <= yBytes.size) {
                    System.arraycopy(yBytes, srcOffset, out, row * width, width)
                }
            }
            out
        }
        return runCatching {
            val source = PlanarYUVLuminanceSource(
                compact,
                width,
                height,
                0,
                0,
                width,
                height,
                false
            )
            val bitmap = BinaryBitmap(HybridBinarizer(source))
            val hints = mapOf(
                DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeFormat.QR_CODE),
                DecodeHintType.TRY_HARDER to true
            )
            MultiFormatReader().decode(bitmap, hints).text
        }.getOrNull()
    }

    fun buildNdefMessage(payload: String): NdefMessage {
        val record = NdefRecord.createMime(MIME_TYPE, payload.toByteArray(Charsets.UTF_8))
        return NdefMessage(arrayOf(record))
    }

    fun extractPayloadFromNfcIntent(intent: Intent?): String? {
        if (intent == null) return null
        val action = intent.action ?: return null
        if (action != NfcAdapter.ACTION_NDEF_DISCOVERED &&
            action != NfcAdapter.ACTION_TECH_DISCOVERED &&
            action != NfcAdapter.ACTION_TAG_DISCOVERED
        ) {
            return null
        }
        val messages = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableArrayExtra(NfcAdapter.EXTRA_NDEF_MESSAGES, NdefMessage::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableArrayExtra(NfcAdapter.EXTRA_NDEF_MESSAGES)
        } ?: return null

        for (raw in messages) {
            val msg = raw as? NdefMessage ?: continue
            for (record in msg.records) {
                val mime = record.toMimeType()
                if (mime == MIME_TYPE || record.tnf == NdefRecord.TNF_MIME_MEDIA) {
                    val decoded = record.payload.toString(Charsets.UTF_8)
                    if (decoded.startsWith("$PREFIX|")) {
                        return decoded
                    }
                }
            }
        }
        return null
    }

    private fun hmacHex16(data: String, accountUid: String): String {
        val secretKey = "mrconnect-handshake-v1|${accountUid.ifBlank { "default" }}"
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(secretKey.toByteArray(Charsets.UTF_8), "HmacSHA256"))
        val digest = mac.doFinal(data.toByteArray(Charsets.UTF_8))
        return digest.take(16).joinToString("") { "%02x".format(it) }
    }
}
