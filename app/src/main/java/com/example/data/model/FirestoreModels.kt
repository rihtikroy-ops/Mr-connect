package com.example.data.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

enum class DeviceRole { HOST, VIEWER, DUAL }
enum class DeviceStatus { ONLINE, SHARING, OFFLINE }
enum class PairingCodeStatus { ACTIVE, CLAIMED, REVOKED, EXPIRED }
enum class SessionStatus { REQUESTED, APPROVED, STREAMING, DENIED, ENDED, REVOKED }
enum class ConnectionQuality { EXCELLENT, GOOD, FAIR, POOR, IDLE }
enum class TransportMode { CLOUD_RELAY, LAN_STREAM, WEBRTC_SIGNALING, LOCAL_CAPTURE }
enum class AuditSeverity { INFO, WARNING, ERROR, SECURITY }

enum class StreamQualityPreset(
    val label: String,
    val shortLabel: String,
    val width: Int,
    val height: Int,
    val jpegQuality: Int,
    val targetBitrateKbps: Int
) {
    P480("480p (Data Saver)", "480p", 480, 854, 52, 850),
    P720("720p (Balanced HD)", "720p", 720, 1280, 62, 1800),
    P1080("1080p (Sharp FHD)", "1080p", 1080, 1920, 70, 3200)
}

enum class LauncherIconPreset(val label: String, val aliasSuffix: String) {
    EMERALD("Neon Clock", ".MainActivity"),
    CYAN("Cyber Cyan", ".MainActivityCyan"),
    AMBER("Stealth Amber", ".MainActivityAmber")
}

inline fun <reified T : Enum<T>> safeEnum(raw: String?, default: T): T {
    if (raw.isNullOrBlank()) return default
    return enumValues<T>().firstOrNull { it.name == raw } ?: default
}

@Keep
@IgnoreExtraProperties
data class UserProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "",
    val email: String = "",
    val photoUrl: String? = null,
    @ServerTimestamp val lastSeenAt: Timestamp? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class RegisteredDevice(
    @DocumentId val id: String = "",
    val userId: String = "",
    val deviceName: String = "",
    val manufacturer: String = "",
    val model: String = "",
    val androidVersion: String = "",
    val sdkInt: Long = 24L,
    val appVersion: String = "1.0",
    val role: String = DeviceRole.DUAL.name,
    val status: String = DeviceStatus.ONLINE.name,
    val sharingActive: Boolean = false,
    val capabilities: List<String> = emptyList(),
    @ServerTimestamp val lastHeartbeatAt: Timestamp? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class PairingCodeRecord(
    @DocumentId val id: String = "",
    val userId: String = "",
    val hostDeviceId: String = "",
    val hostDeviceName: String = "",
    val code: String = "",
    val status: String = PairingCodeStatus.ACTIVE.name,
    val claimedByDeviceId: String? = null,
    val claimedByDeviceName: String? = null,
    val expiresAt: Timestamp? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class ScreenSession(
    @DocumentId val id: String = "",
    val userId: String = "",
    val hostDeviceId: String = "",
    val hostDeviceName: String = "",
    val viewerDeviceId: String? = null,
    val viewerDeviceName: String? = null,
    val pairingCode: String? = null,
    val status: String = SessionStatus.REQUESTED.name,
    val resolution: String = "720p",
    val targetFps: Long = 24L,
    val actualFps: Long = 0L,
    val bitrateKbps: Long = 0L,
    val latencyMs: Long = 0L,
    val connectionQuality: String = ConnectionQuality.IDLE.name,
    val transportMode: String = TransportMode.LOCAL_CAPTURE.name,
    val hostEndpoint: String? = null,
    val sessionTokenHash: String = "",
    val signalingOfferSdp: String? = null,
    val signalingAnswerSdp: String? = null,
    val startedAt: Timestamp? = null,
    val endedAt: Timestamp? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class IceCandidateRecord(
    @DocumentId val id: String = "",
    val userId: String = "",
    val senderDeviceId: String = "",
    val sdpMid: String = "",
    val sdpMLineIndex: Long = 0L,
    val candidate: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class RelayedFrame(
    @DocumentId val id: String = "",
    val userId: String = "",
    val hostDeviceId: String = "",
    val frameSeq: Long = 0L,
    val resolution: String = "",
    val jpegBase64: String = "",
    val byteSize: Long = 0L,
    val width: Long = 0L,
    val height: Long = 0L,
    val capturedAtMs: Long = 0L,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class ConnectionAuditLog(
    @DocumentId val id: String = "",
    val userId: String = "",
    val deviceId: String = "",
    val sessionId: String? = null,
    val eventType: String = "",
    val severity: String = AuditSeverity.INFO.name,
    val message: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class UserSettingsCloud(
    @DocumentId val id: String = "",
    val userId: String = "",
    val preferredQuality: String = StreamQualityPreset.P720.name,
    val targetFps: Long = 24L,
    val matrixRainEnabled: Boolean = true,
    val animationMode: String = "BALANCED",
    val themePreset: String = "MATRIX_EMERALD",
    val notificationsEnabled: Boolean = true,
    val autoReconnectEnabled: Boolean = true,
    val audioSharingEnabled: Boolean = false,
    val diagnosticsOverlayEnabled: Boolean = true,
    val strictPairingOnly: Boolean = false,
    val customDeviceName: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class ViewerPresence(
    @DocumentId val id: String = "",
    val userId: String = "",
    val viewerDeviceId: String = "",
    val viewerDeviceName: String = "",
    val transportMode: String = TransportMode.CLOUD_RELAY.name,
    @ServerTimestamp val lastSeenAt: Timestamp? = null
)
