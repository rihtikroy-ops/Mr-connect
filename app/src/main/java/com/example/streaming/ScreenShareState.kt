package com.example.streaming

import android.graphics.Bitmap
import com.example.data.model.ConnectionQuality
import com.example.data.model.StreamQualityPreset
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class RelayFramePacket(
    val seq: Long,
    val jpegBytes: ByteArray,
    val width: Int,
    val height: Int,
    val capturedAtMs: Long
)

data class ScreenShareRuntimeState(
    val active: Boolean = false,
    val sessionId: String? = null,
    val resolutionLabel: String = StreamQualityPreset.P720.shortLabel,
    val codecLabel: String = "JPEG",
    val abrTierLabel: String = "MANUAL",
    val targetFps: Int = 24,
    val measuredFps: Int = 0,
    val bitrateKbps: Int = 0,
    val totalFrames: Long = 0L,
    val lanViewers: Int = 0,
    val cloudViewers: Int = 0,
    val connectedViewers: Int = 0,
    val hostEndpoint: String? = null,
    val ephemeralToken: String? = null,
    val cloudRelayActive: Boolean = false,
    val relayFramesUploaded: Long = 0L,
    val relayLastKb: Int = 0,
    val isBlackOrProtectedFrame: Boolean = false,
    val isEncryptedLan: Boolean = true,
    val audioStreamingActive: Boolean = false,
    val audioMuted: Boolean = false,
    val overlayActive: Boolean = false,
    val orientationLabel: String = "PORTRAIT",
    val startedAtMs: Long = 0L,
    val lastError: String? = null,
    val quality: ConnectionQuality = ConnectionQuality.IDLE,
    val lastFramePreview: Bitmap? = null
)

object ScreenShareRuntimeHolder {
    private val _state = MutableStateFlow(ScreenShareRuntimeState())
    val state: StateFlow<ScreenShareRuntimeState> = _state.asStateFlow()

    private val _latestRelayFrame = MutableStateFlow<RelayFramePacket?>(null)
    val latestRelayFrame: StateFlow<RelayFramePacket?> = _latestRelayFrame.asStateFlow()

    fun update(transform: (ScreenShareRuntimeState) -> ScreenShareRuntimeState) {
        val next = transform(_state.value)
        _state.value = next.copy(connectedViewers = (next.lanViewers + next.cloudViewers).coerceAtLeast(0))
    }

    fun emitRelayFrame(packet: RelayFramePacket) {
        _latestRelayFrame.value = packet
    }

    fun reset(errorMessage: String? = null) {
        _latestRelayFrame.value = null
        _state.value = ScreenShareRuntimeState(lastError = errorMessage)
    }
}

data class ViewerRuntimeState(
    val connected: Boolean = false,
    val connecting: Boolean = false,
    val transportModeLabel: String = "STANDBY",
    val codecLabel: String = "JPEG",
    val endpoint: String = "",
    val sessionId: String? = null,
    val remoteBitmap: Bitmap? = null,
    val resolutionLabel: String = "--",
    val measuredFps: Int = 0,
    val bitrateKbps: Int = 0,
    val latencyMs: Int = 0,
    val connectedAtMs: Long = 0L,
    val isEncryptedLan: Boolean = false,
    val receivingAudio: Boolean = false,
    val viewerAudioMuted: Boolean = false,
    val reconnectAttempt: Int = 0,
    val quality: ConnectionQuality = ConnectionQuality.IDLE,
    val statusMessage: String = "Idle — works on ANY network via Cloud Relay",
    val lastError: String? = null
)
