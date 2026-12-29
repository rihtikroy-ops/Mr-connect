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
        "Expiring 6-Digit One-Time Pairing Codes & Strict Pairing-Only Mode",
        "Cross-Network Cloud Relay Streaming with Viewer Presence Counter",
        "Real MediaProjection Capture with Live Orientation Rotation Rebuild",
        "MRC2 AES-256-GCM Encrypted Direct LAN Turbo with Replay Guard",
        "Optional Microphone Audio Sharing (AudioRecord → AudioTrack) & Mute",
        "Draggable Floating Stop Sharing Overlay Pill (SYSTEM_ALERT_WINDOW)",
        "Take Access Viewer with Fullscreen BackHandler, Pinch-to-Zoom & Auto-Reconnect",
        "Firestore WebRTC SDP/ICE Signaling Exchange (native libwebrtc media engine not bundled)",
        "Bluetooth & Wired Audio Route Diagnostics + Live Permission Dashboard",
        "24-Hour Room Diagnostics + Cloud Audit Log Viewer + History Auto-Cleanup",
        "High-Thinking AI Diagnostics with Formatted Markdown Rendering",
        "Salted SHA-256 App PIN Lock in Android Keystore AES-256-GCM Vault",
        "Adaptive Clock Launcher Icon, Live TextClock Home Widget & Matrix Liquid-Glass UI"
    )

    val architectureBreakdown = listOf(
        ArchitectureSpec("Authentication", "Official Google OAuth 2.0 via Android Credential Manager + Firebase Auth + animated DP verification card (zero password fields)."),
        ArchitectureSpec("Give Access Pipeline", "MediaProjection VirtualDisplay + ImageReader + ScreenShareForegroundService with live rotation rebuild and floating Stop pill."),
        ArchitectureSpec("Take Access Viewer", "Real-time Firestore Cloud Relay listener + direct MRC2 AES-256-GCM LAN socket client with automatic reconnection and pinch-to-zoom."),
        ArchitectureSpec("Security & Rules Vault", "Android Keystore AES-256-GCM encrypted store, salted SHA-256 App PIN lock, and zero-trust per-UID Firestore security rules."),
        ArchitectureSpec("Live Clock & Presence", "Launcher TextClock AppWidget for zero-drain real-time seconds + BootStatusReceiver updating ONLINE status cleanly after reboot.")
    )

    val permissionsCatalog = listOf(
        PermissionDocItem("INTERNET / ACCESS_NETWORK_STATE", "Authenticated Google sign-in, Firestore signaling, Cloud Relay, and LAN link monitoring."),
        PermissionDocItem("FOREGROUND_SERVICE_MEDIA_PROJECTION", "Required by Android 14+ to run visible consent-based screen capture."),
        PermissionDocItem("FOREGROUND_SERVICE_MICROPHONE (Optional)", "Activated strictly when you enable Audio Sharing AND grant microphone access."),
        PermissionDocItem("POST_NOTIFICATIONS", "Displays mandatory active sharing indicator and one-tap Stop Sharing control."),
        PermissionDocItem("SYSTEM_ALERT_WINDOW (Optional)", "Enables draggable floating Stop Sharing pill over other apps."),
        PermissionDocItem("RECORD_AUDIO (Optional)", "Only requested if you explicitly enable audio sharing in Settings."),
        PermissionDocItem("BLUETOOTH_CONNECT (Optional)", "Only used for paired audio accessory diagnostics."),
        PermissionDocItem("RECEIVE_BOOT_COMPLETED", "Marks the authenticated device ONLINE in Firestore after reboot without starting screen capture.")
    )

    val libraries = listOf(
        LibraryLicenseInfo("Jetpack Compose & Material 3", "Apache 2.0", "Adaptive liquid-glass UI and motion"),
        LibraryLicenseInfo("Firebase Auth & Cloud Firestore", "Apache 2.0", "Authenticated pairing, Cloud Relay, settings sync, signaling, and audit logs"),
        LibraryLicenseInfo("Firebase AI Logic & App Check", "Apache 2.0", "High-thinking diagnostic analysis with attestation"),
        LibraryLicenseInfo("Jetpack Credential Manager & GoogleId", "Apache 2.0", "Official Google OAuth 2.0 sign-in"),
        LibraryLicenseInfo("AndroidX Room & KSP", "Apache 2.0", "Local 24-hour rolling diagnostic event log"),
        LibraryLicenseInfo("AndroidX DataStore Preferences", "Apache 2.0", "Client-side theme, animation, and security flags"),
        LibraryLicenseInfo("Coil Compose", "Apache 2.0", "Profile photo and custom icon preview loading"),
        LibraryLicenseInfo("Kotlin Coroutines & Flow", "Apache 2.0", "Non-blocking async I/O and reactive streams")
    )

    val changelog = listOf(
        "v1.1.0 (2026-12-29) — Added MRC2 AES-256-GCM LAN encryption with challenge-response auth, optional AudioRecord→AudioTrack audio sharing with mute toggles, live orientation rotation rebuild, Cloud Relay viewer presence count, draggable floating Stop overlay, Bluetooth audio route diagnostics, fullscreen pinch-to-zoom & BackHandler, auto-reconnect backoff, live config updates, Strict Pairing-Only mode, Cloud Settings sync, Cloud Audit Log tab, Markdown AI rendering, device rename, history pruning, Keystore-backed App PIN Lock, animated Google verification, permission readiness progress, live home-screen TextClock widget, and reboot ONLINE presence.",
        "v1.0.0 (2026-12-29) — Initial release: Google Sign-In, Give/Take Access modules, expiring pairing codes, MediaProjection screen capture service, Cloud Relay cross-network streaming, 24h Room diagnostics, AI high-thinking audit, Setup Guide & Notes, liquid-glass Matrix UI, adaptive clock icon presets."
    )
}
