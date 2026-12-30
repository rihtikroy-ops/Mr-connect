package com.example.streaming

import android.graphics.BitmapFactory
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.util.Log
import com.example.core.CryptoUtils
import com.example.core.LanFrameCipher
import com.example.data.model.ConnectionQuality
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.net.InetSocketAddress
import java.net.Socket

private const val TAG = "LanFrameClient"
private const val MAGIC_HEADER_V2 = 0x4D524332 // "MRC2"
private const val FRAME_TYPE_JPEG = 1
private const val FRAME_TYPE_HEARTBEAT = 2
private const val FRAME_TYPE_AUDIO = 3
private const val FRAME_TYPE_H264 = 4
private const val MAX_FRAME_BYTES = 2 * 1024 * 1024 + 64
private const val MAX_AUDIO_BYTES = 64 * 1024 + 64
private const val AUDIO_SAMPLE_RATE = 16_000

/**
 * Authenticated, AES-256-GCM encrypted Direct LAN Turbo viewer client.
 * Supports challenge-response token auth (no raw token sent over wire),
 * replay protection via monotonic sequence checks, real Bitmap decoding,
 * and live PCM16 AudioTrack playback with mute support.
 */
class LanFrameClient {
    @Volatile
    var audioMuted: Boolean = false

    fun connectAndStream(
        endpoint: String,
        sessionToken: String,
        sessionId: String?
    ): Flow<ViewerRuntimeState> = flow {
        val parts = endpoint.trim().split(":")
        if (parts.size != 2) {
            emit(
                ViewerRuntimeState(
                    connected = false,
                    statusMessage = "Invalid endpoint format",
                    lastError = "Expected host:port endpoint."
                )
            )
            return@flow
        }
        val host = parts[0].trim()
        val port = parts[1].trim().toIntOrNull()
        if (host.isBlank() || port == null || port !in 1..65535) {
            emit(
                ViewerRuntimeState(
                    connected = false,
                    statusMessage = "Invalid host or port",
                    lastError = "Port must be between 1 and 65535."
                )
            )
            return@flow
        }

        emit(
            ViewerRuntimeState(
                connecting = true,
                endpoint = endpoint,
                sessionId = sessionId,
                statusMessage = "Establishing AES-256-GCM LAN link to $endpoint..."
            )
        )

        val socket = Socket()
        var audioTrack: AudioTrack? = null
        var h264Decoder: H264VideoDecoder? = null
        val connectedAt = System.currentTimeMillis()
        try {
            socket.connect(InetSocketAddress(host, port), 6_000)
            socket.soTimeout = 15_000
            socket.tcpNoDelay = true

            val input = DataInputStream(BufferedInputStream(socket.getInputStream()))
            val output = DataOutputStream(BufferedOutputStream(socket.getOutputStream()))

            // MRC2 Challenge-response auth
            output.writeInt(MAGIC_HEADER_V2)
            output.flush()

            val challengeStatus = input.readByte().toInt()
            if (challengeStatus != 1) {
                emit(
                    ViewerRuntimeState(
                        connected = false,
                        endpoint = endpoint,
                        statusMessage = "Host rejected MRC2 handshake",
                        lastError = "Update MR Connect on host device."
                    )
                )
                return@flow
            }
            val salt = ByteArray(LanFrameCipher.SALT_BYTES)
            input.readFully(salt)
            val saltHex = bytesToHex(salt)

            val tokenHash = CryptoUtils.sha256Hex(sessionToken)
            val proof = CryptoUtils.sha256Hex("$tokenHash:$saltHex").toByteArray(Charsets.UTF_8)
            output.writeInt(proof.size)
            output.write(proof)
            output.flush()

            val authStatus = input.readByte().toInt()
            if (authStatus != 1) {
                emit(
                    ViewerRuntimeState(
                        connected = false,
                        endpoint = endpoint,
                        statusMessage = "Authorization rejected by host",
                        lastError = "Invalid or expired session token."
                    )
                )
                return@flow
            }

            val cipher = LanFrameCipher(tokenHash, salt)

            var frameCountWindow = 0
            var bytesWindow = 0L
            var windowStartMs = System.currentTimeMillis()
            var measuredFps = 0
            var bitrateKbps = 0
            var lastPingMs = 0L
            var measuredLatencyMs = 0
            var highestSeq = 0L
            var receivingAudio = false
            var lastAudioSeenMs = 0L

            emit(
                ViewerRuntimeState(
                    connected = true,
                    isEncryptedLan = true,
                    transportModeLabel = "LAN TURBO · AES-256-GCM",
                    endpoint = endpoint,
                    sessionId = sessionId,
                    connectedAtMs = connectedAt,
                    quality = ConnectionQuality.GOOD,
                    statusMessage = "Encrypted LAN link active — awaiting first frame"
                )
            )

            while (true) {
                currentCoroutineContext().ensureActive()
                val packetType = input.read()
                if (packetType == -1) break

                when (packetType) {
                    FRAME_TYPE_HEARTBEAT -> {
                        if (lastPingMs > 0L) {
                            measuredLatencyMs = (System.currentTimeMillis() - lastPingMs).toInt().coerceAtLeast(1)
                        }
                    }

                    FRAME_TYPE_AUDIO -> {
                        val seq = input.readLong()
                        val timestamp = input.readLong()
                        val iv = ByteArray(LanFrameCipher.IV_BYTES)
                        input.readFully(iv)
                        val length = input.readInt()
                        if (length <= 0 || length > MAX_AUDIO_BYTES) {
                            throw IllegalStateException("Audio packet length out of bounds: $length")
                        }
                        val ciphertext = ByteArray(length)
                        input.readFully(ciphertext)
                        if (seq <= highestSeq) {
                            continue // Replay guard
                        }
                        highestSeq = seq
                        val pcmBytes = cipher.decrypt(FRAME_TYPE_AUDIO, seq, timestamp, iv, ciphertext)
                        receivingAudio = true
                        lastAudioSeenMs = System.currentTimeMillis()
                        if (!audioMuted) {
                            val track = audioTrack ?: createAudioTrack().also {
                                audioTrack = it
                                runCatching { it.play() }
                            }
                            runCatching { track.write(pcmBytes, 0, pcmBytes.size) }
                        }
                    }

                    FRAME_TYPE_JPEG -> {
                        val seq = input.readLong()
                        val frameTimestamp = input.readLong()
                        val iv = ByteArray(LanFrameCipher.IV_BYTES)
                        input.readFully(iv)
                        val length = input.readInt()
                        if (length <= 0 || length > MAX_FRAME_BYTES) {
                            throw IllegalStateException("Frame length out of bounds: $length")
                        }
                        val ciphertext = ByteArray(length)
                        input.readFully(ciphertext)
                        if (seq <= highestSeq) {
                            continue // Replay guard
                        }
                        highestSeq = seq

                        val data = cipher.decrypt(FRAME_TYPE_JPEG, seq, frameTimestamp, iv, ciphertext)
                        val bitmap = BitmapFactory.decodeByteArray(data, 0, data.size)
                        val now = System.currentTimeMillis()
                        if (now - lastAudioSeenMs > 3_500L) {
                            receivingAudio = false
                        }
                        frameCountWindow++
                        bytesWindow += length
                        val estDelta = (now - frameTimestamp).toInt()
                        if (estDelta in 1..2000 && measuredLatencyMs == 0) {
                            measuredLatencyMs = estDelta
                        }

                        val elapsed = now - windowStartMs
                        if (elapsed >= 1_000L) {
                            measuredFps = ((frameCountWindow * 1000L) / elapsed).toInt()
                            bitrateKbps = (((bytesWindow * 8L) / 1000L) * 1000L / elapsed).toInt()
                            frameCountWindow = 0
                            bytesWindow = 0L
                            windowStartMs = now
                            lastPingMs = now
                            output.writeByte(FRAME_TYPE_HEARTBEAT)
                            output.flush()
                        }

                        val quality = when {
                            measuredLatencyMs in 1..60 && measuredFps >= 18 -> ConnectionQuality.EXCELLENT
                            measuredLatencyMs in 1..140 && measuredFps >= 10 -> ConnectionQuality.GOOD
                            measuredLatencyMs in 1..300 -> ConnectionQuality.FAIR
                            else -> ConnectionQuality.POOR
                        }

                        if (bitmap != null) {
                            emit(
                                ViewerRuntimeState(
                                    connected = true,
                                    isEncryptedLan = true,
                                    receivingAudio = receivingAudio,
                                    viewerAudioMuted = audioMuted,
                                    transportModeLabel = "LAN TURBO · AES-256-GCM",
                                    codecLabel = "JPEG",
                                    endpoint = endpoint,
                                    sessionId = sessionId,
                                    remoteBitmap = bitmap,
                                    resolutionLabel = "${bitmap.width}×${bitmap.height}",
                                    measuredFps = measuredFps,
                                    bitrateKbps = bitrateKbps,
                                    latencyMs = measuredLatencyMs,
                                    connectedAtMs = connectedAt,
                                    quality = quality,
                                    statusMessage = "Live AES-256-GCM encrypted LAN Turbo stream"
                                )
                            )
                        }
                    }

                    FRAME_TYPE_H264 -> {
                        val seq = input.readLong()
                        val frameTimestamp = input.readLong()
                        val iv = ByteArray(LanFrameCipher.IV_BYTES)
                        input.readFully(iv)
                        val length = input.readInt()
                        if (length <= 4 || length > MAX_FRAME_BYTES) {
                            throw IllegalStateException("H.264 packet length out of bounds: $length")
                        }
                        val ciphertext = ByteArray(length)
                        input.readFully(ciphertext)
                        if (seq <= highestSeq) {
                            continue
                        }
                        highestSeq = seq

                        val packed = cipher.decrypt(FRAME_TYPE_H264, seq, frameTimestamp, iv, ciphertext)
                        if (packed.size <= 4) continue
                        val w = ((packed[0].toInt() and 0xFF) shl 8) or (packed[1].toInt() and 0xFF)
                        val h = ((packed[2].toInt() and 0xFF) shl 8) or (packed[3].toInt() and 0xFF)
                        if (w !in 64..4096 || h !in 64..4096) continue
                        val nalu = packed.copyOfRange(4, packed.size)

                        if (h264Decoder == null || h264Decoder?.width != w || h264Decoder?.height != h) {
                            h264Decoder?.release()
                            h264Decoder = H264VideoDecoder(w, h)
                        }
                        val bitmap = h264Decoder?.decodeFrame(nalu)
                        val now = System.currentTimeMillis()
                        if (now - lastAudioSeenMs > 3_500L) {
                            receivingAudio = false
                        }
                        frameCountWindow++
                        bytesWindow += length
                        val estDelta = (now - frameTimestamp).toInt()
                        if (estDelta in 1..2000 && measuredLatencyMs == 0) {
                            measuredLatencyMs = estDelta
                        }
                        val elapsed = now - windowStartMs
                        if (elapsed >= 1_000L) {
                            measuredFps = ((frameCountWindow * 1000L) / elapsed).toInt()
                            bitrateKbps = (((bytesWindow * 8L) / 1000L) * 1000L / elapsed).toInt()
                            frameCountWindow = 0
                            bytesWindow = 0L
                            windowStartMs = now
                            lastPingMs = now
                            output.writeByte(FRAME_TYPE_HEARTBEAT)
                            output.flush()
                        }
                        val quality = when {
                            measuredLatencyMs in 1..60 && measuredFps >= 18 -> ConnectionQuality.EXCELLENT
                            measuredLatencyMs in 1..140 && measuredFps >= 10 -> ConnectionQuality.GOOD
                            measuredLatencyMs in 1..300 -> ConnectionQuality.FAIR
                            else -> ConnectionQuality.POOR
                        }
                        if (bitmap != null) {
                            emit(
                                ViewerRuntimeState(
                                    connected = true,
                                    isEncryptedLan = true,
                                    receivingAudio = receivingAudio,
                                    viewerAudioMuted = audioMuted,
                                    transportModeLabel = "LAN TURBO · H.264 HW",
                                    codecLabel = "H.264 HW",
                                    endpoint = endpoint,
                                    sessionId = sessionId,
                                    remoteBitmap = bitmap,
                                    resolutionLabel = "${bitmap.width}×${bitmap.height}",
                                    measuredFps = measuredFps,
                                    bitrateKbps = bitrateKbps,
                                    latencyMs = measuredLatencyMs,
                                    connectedAtMs = connectedAt,
                                    quality = quality,
                                    statusMessage = "Live Hardware H.264 AES-256-GCM LAN stream"
                                )
                            )
                        }
                    }
                }
            }

            emit(
                ViewerRuntimeState(
                    connected = false,
                    endpoint = endpoint,
                    sessionId = sessionId,
                    statusMessage = "Host stopped sharing or closed connection"
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "LAN stream error: ${e.message}")
            emit(
                ViewerRuntimeState(
                    connected = false,
                    endpoint = endpoint,
                    sessionId = sessionId,
                    statusMessage = "Disconnected from host",
                    lastError = e.localizedMessage ?: "Unable to connect to host stream."
                )
            )
        } finally {
            runCatching { h264Decoder?.release() }
            runCatching {
                audioTrack?.stop()
                audioTrack?.release()
            }
            runCatching { socket.close() }
        }
    }.flowOn(Dispatchers.IO)

    private fun createAudioTrack(): AudioTrack {
        val minBuf = AudioTrack.getMinBufferSize(
            AUDIO_SAMPLE_RATE,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(3200)
        return AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(AUDIO_SAMPLE_RATE)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build()
            )
            .setBufferSizeInBytes(minBuf * 2)
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()
    }

    private fun bytesToHex(bytes: ByteArray): String {
        val hexChars = "0123456789abcdef"
        val chars = CharArray(bytes.size * 2)
        for (i in bytes.indices) {
            val v = bytes[i].toInt() and 0xFF
            chars[i * 2] = hexChars[v ushr 4]
            chars[i * 2 + 1] = hexChars[v and 0x0F]
        }
        return String(chars)
    }
}
