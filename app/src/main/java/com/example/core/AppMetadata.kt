package com.example.core

import android.os.Build
import com.example.BuildConfig

data class LibraryLicenseInfo(
    val name: String,
    val license: String,
    val purpose: String
)

data class PermissionDocItem(
    val name: String,
    val purpose: String
)

data class ArchitectureSpec(
    val component: String,
    val mechanism: String
)

object AppMetadata {
    const val APP_NAME = "MR Connect"
    const val DEVELOPER_NAME = "Sajan Rana"
    const val DEVELOPER_EMAIL = "sajanrana602@gmail.com"
    const val DEVELOPER_CONTACT = "+91 7449689173"
    const val BUILD_DATE = "2026-12-29"
    const val KOTLIN_VERSION = "2.4.21"
    const val ARCHITECTURE = "MVVM + Clean Repository + Unidirectional StateFlow"
    const val REPO_NAME = "mr-connect-android"
    const val REPO_STATUS = "Ready for GitHub sync via AI Studio GitHub action (no secrets committed)"

    val versionName: String get() = BuildConfig.VERSION_NAME
    val versionCode: Int get() = BuildConfig.VERSION_CODE
    val androidSdkLabel: String get() = "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})"

    val installedFeatures = listOf(
        "Official Google OAuth 2.0 Sign-In (Jetpack Credential Manager)",
        "Host Device Registration, Custom Rename & Cloud Settings Sync",
        "Expiring 6-Digit OTP, NFC Tap-to-Pair & HMAC-SHA256 Encrypted QR Handshake",
        "Cross-Network Cloud Relay Streaming with Viewer Presence Counter",
        "Native libwebrtc (GetStream WebRTC Android) SDP/ICE + STUN/TURN Negotiation",
        "Hardware H.264 MediaCodec Video Engine + Adaptive Bitrate (ABR) Auto-Scaler",
        "Zero-IP LAN Auto-Discovery via mDNS / NsdManager (_mrconnect._tcp.)",
        "MRC2 AES-256-GCM Encrypted Direct LAN Turbo with Replay Guard",
        "Live AR-Style Neon Laser Pointer & Multi-Color Drawing Overlay",
        "Fighter-Jet Telemetry HUD (FPS & RTT Sparklines, Codec, ABR Tier, Battery)",
        "Gyroscope 3D Liquid-Glass Parallax + Android 13+ AGSL GPU Fluid Shaders",
        "Matrix Rain Customization Studio (Katakana, Binary, Devanagari, Hex + Speed/Density)",
        "Sync Haptic Pulse Waveforms (Pairing, Stream Lock, Laser Ping, Security Alert)",
        "Optional Microphone Audio Sharing, Floating Stop Pill & Draggable Zoom Viewer",
        "24-Hour Room Diagnostics, Cloud Audit Logs, Gemini High-Thinking Audit & App PIN Lock"
    )

    val architectureBreakdown = listOf(
        ArchitectureSpec("Authentication & Zero-Trust", "Official Google OAuth 2.0 via Android Credential Manager + Firebase Auth + Android Keystore AES-256-GCM vault + strict per-UID Firestore rules."),
        ArchitectureSpec("Give Access Pipeline", "MediaProjection VirtualDisplay + ScreenShareForegroundService with live rotation rebuild, Hardware H.264 MediaCodec, ABR Auto-Scaler, and mDNS/NSD broadcaster."),
        ArchitectureSpec("Take Access & Cross-Network", "Automatic Firestore Cloud Relay (works on any two networks), native libwebrtc STUN/TURN + SDP/ICE negotiation, optional MRC2 AES-256-GCM LAN Turbo, and AR neon overlay."),
        ArchitectureSpec("NFC / CameraX QR Handshake", "HMAC-SHA256 signed MRCP1 envelopes rendered via ZXing QR codes, scanned live via CameraX ImageAnalysis, and dispatched over NFC NDEF foreground dispatch."),
        ArchitectureSpec("Futuristic Liquid-Glass Engine", "Android 13+ AGSL RuntimeShader caustic/plasma GPU shaders, 3D gyroscope tilt parallax, Matrix Customization Studio, Fighter-Jet Telemetry HUD, and HapticEngine waveforms.")
    )

    val permissionsCatalog = listOf(
        PermissionDocItem("INTERNET / ACCESS_NETWORK_STATE / ACCESS_WIFI_STATE", "Authenticated Google sign-in, Firestore Cloud Relay, libwebrtc STUN/TURN, and mDNS LAN discovery."),
        PermissionDocItem("FOREGROUND_SERVICE_MEDIA_PROJECTION", "Required by Android 14+ to run visible consent-based screen capture."),
        PermissionDocItem("CAMERA (Optional Runtime)", "Requested only when you tap 'Scan QR' to decode an encrypted pairing QR code with CameraX."),
        PermissionDocItem("NFC (Optional Hardware)", "Reads MR Connect NDEF encrypted handshake tags when held near host phone."),
        PermissionDocItem("VIBRATE (Normal)", "Powers tactile waveform pulses for pairing confirmation, stream connection, laser ping, and alerts."),
        PermissionDocItem("FOREGROUND_SERVICE_MICROPHONE & RECORD_AUDIO (Optional)", "Activated strictly when you enable Audio Sharing AND grant microphone access."),
        PermissionDocItem("POST_NOTIFICATIONS", "Displays mandatory active sharing indicator and one-tap Stop Sharing control."),
        PermissionDocItem("SYSTEM_ALERT_WINDOW (Optional)", "Enables draggable floating Stop Sharing pill over other apps."),
        PermissionDocItem("BLUETOOTH_CONNECT (Optional) & RECEIVE_BOOT_COMPLETED", "Audio route inspection and clean ONLINE status sync after device reboot.")
    )

    val libraries = listOf(
        LibraryLicenseInfo("Jetpack Compose, Material 3 & AGSL", "Apache 2.0", "Adaptive liquid-glass UI, RuntimeShader GPU caustics, and 3D gyro parallax"),
        LibraryLicenseInfo("GetStream WebRTC Android (libwebrtc)", "Apache 2.0 / BSD", "Native PeerConnectionFactory, SDP/ICE, and STUN/TURN traversal"),
        LibraryLicenseInfo("Android MediaCodec (H.264 AVC)", "Android AOSP", "Hardware-accelerated low-bitrate video encoding and decoding"),
        LibraryLicenseInfo("AndroidX CameraX & ZXing Core", "Apache 2.0", "Encrypted QR code rendering and live YUV frame QR scanning"),
        LibraryLicenseInfo("Firebase Auth, Firestore, AI Logic & App Check", "Apache 2.0", "Cloud Relay, AR annotations, audit logs, and Gemini high-thinking diagnostics"),
        LibraryLicenseInfo("Jetpack Credential Manager & GoogleId", "Apache 2.0", "Official Google OAuth 2.0 sign-in"),
        LibraryLicenseInfo("AndroidX Room, DataStore & Coil", "Apache 2.0", "24h rolling diagnostic log, preferences, and icon preview loading"),
        LibraryLicenseInfo("Kotlin Coroutines & Flow", "Apache 2.0", "Non-blocking async streaming and reactive state management")
    )

    val changelog = listOf(
        "v1.2.0 (2026-12-29) — Futuristic Pro Upgrade (#11, #12, #14, #19, #21, #23, #24, #26, #27, #28, #35): Added Hardware H.264 MediaCodec engine, native libwebrtc + STUN NAT probe & Keystore-backed TURN config, Adaptive Bitrate (ABR) Auto-Scaler, zero-IP LAN auto-discovery (NsdManager mDNS), live AR-style neon laser pointer & drawing overlay with owner-isolated Firestore rules, Fighter-Jet Telemetry HUD with FPS/RTT sparklines & battery strip, 3D gyroscope liquid-glass parallax, Matrix Rain Customization Studio (Katakana/Binary/Devanagari/Hex + speed/density), Android 13+ AGSL RuntimeShader fluid glass shaders, Sync Haptic Pulse Waveforms, and NFC NDEF + CameraX HMAC-SHA256 Encrypted QR Handshake.",
        "v1.1.0 (2026-12-29) — Added MRC2 AES-256-GCM LAN encryption with challenge-response auth, optional AudioRecord→AudioTrack audio sharing with mute toggles, live orientation rotation rebuild, Cloud Relay viewer presence count, draggable floating Stop overlay, Bluetooth audio route diagnostics, fullscreen pinch-to-zoom & BackHandler, auto-reconnect backoff, live config updates, Strict Pairing-Only mode, Cloud Settings sync, Cloud Audit Log tab, Markdown AI rendering, device rename, history pruning, Keystore-backed App PIN Lock, animated Google verification, permission readiness progress, live home-screen TextClock widget, and reboot ONLINE presence.",
        "v1.0.0 (2026-12-29) — Initial release: Google Sign-In, Give/Take Access modules, expiring pairing codes, MediaProjection screen capture service, Cloud Relay cross-network streaming, 24h Room diagnostics, AI high-thinking audit, Setup Guide & Notes, liquid-glass Matrix UI, adaptive clock icon presets."
    )
}
