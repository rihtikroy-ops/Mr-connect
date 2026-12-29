package com.example.core

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.core.content.ContextCompat
import com.example.streaming.ScreenShareRuntimeHolder

enum class PermissionState { GRANTED, DENIED, OPTIONAL_NOT_NEEDED, SYSTEM_PROMPT_PER_SESSION }

data class PermissionCardModel(
    val id: String,
    val title: String,
    val description: String,
    val state: PermissionState,
    val infoSpec: FeatureInfoSpec,
    val actionLabel: String,
    val requiresSettings: Boolean = false
)

object PermissionInspector {
    fun isNotificationsGranted(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    fun isOverlayGranted(context: Context): Boolean {
        return Settings.canDrawOverlays(context)
    }

    fun isMicrophoneGranted(context: Context): Boolean {
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun isBluetoothGranted(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.BLUETOOTH_CONNECT
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    fun isIgnoringBatteryOptimizations(context: Context): Boolean {
        val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return false
        return pm.isIgnoringBatteryOptimizations(context.packageName)
    }

    fun buildDashboardItems(
        context: Context,
        audioSharingEnabled: Boolean
    ): List<PermissionCardModel> {
        val sharingActive = ScreenShareRuntimeHolder.state.value.active
        val notifGranted = isNotificationsGranted(context)
        val overlayGranted = isOverlayGranted(context)
        val micGranted = isMicrophoneGranted(context)
        val btGranted = isBluetoothGranted(context)

        return listOf(
            PermissionCardModel(
                id = "screen_capture",
                title = "Screen-Sharing Authorization",
                description = "Official Android MediaProjection consent required fresh for every session.",
                state = if (sharingActive) PermissionState.GRANTED else PermissionState.SYSTEM_PROMPT_PER_SESSION,
                infoSpec = FeatureInfoCatalog.mediaProjection,
                actionLabel = if (sharingActive) "Active" else "Start Session"
            ),
            PermissionCardModel(
                id = "notifications",
                title = "Notifications (POST_NOTIFICATIONS)",
                description = "Displays the visible ongoing sharing indicator and instant Stop Sharing button.",
                state = if (notifGranted) PermissionState.GRANTED else PermissionState.DENIED,
                infoSpec = FeatureInfoCatalog.permNotifications,
                actionLabel = if (notifGranted) "Granted" else "Allow"
            ),
            PermissionCardModel(
                id = "overlay",
                title = "Display Over Other Apps",
                description = "Optional special permission for floating stop-sharing reminders over other apps.",
                state = if (overlayGranted) PermissionState.GRANTED else PermissionState.OPTIONAL_NOT_NEEDED,
                infoSpec = FeatureInfoCatalog.permOverlay,
                actionLabel = if (overlayGranted) "Enabled" else "Open Settings",
                requiresSettings = true
            ),
            PermissionCardModel(
                id = "media_picker",
                title = "Photos & Media (Zero-Permission)",
                description = "Uses Android Photo Picker for single-image icon preview. Zero broad storage access requested.",
                state = PermissionState.GRANTED,
                infoSpec = FeatureInfoCatalog.permMedia,
                actionLabel = "Private Picker"
            ),
            PermissionCardModel(
                id = "microphone",
                title = "Microphone (Optional Audio)",
                description = if (audioSharingEnabled) {
                    "Audio sharing is enabled in Settings. Grant microphone permission to include audio."
                } else {
                    "Not requested while audio sharing is turned off in Settings."
                },
                state = when {
                    micGranted -> PermissionState.GRANTED
                    audioSharingEnabled -> PermissionState.DENIED
                    else -> PermissionState.OPTIONAL_NOT_NEEDED
                },
                infoSpec = FeatureInfoCatalog.permAudio,
                actionLabel = when {
                    micGranted -> "Granted"
                    audioSharingEnabled -> "Allow"
                    else -> "Optional"
                }
            ),
            PermissionCardModel(
                id = "bluetooth",
                title = "Bluetooth Audio Info (Optional)",
                description = "Optional Android 12+ access solely for paired headset routing diagnostics.",
                state = if (btGranted && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    PermissionState.GRANTED
                } else {
                    PermissionState.OPTIONAL_NOT_NEEDED
                },
                infoSpec = FeatureInfoCatalog.permBluetooth,
                actionLabel = if (btGranted) "Granted" else "Allow"
            )
        )
    }

    fun openAppDetailsSettings(context: Context) {
        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.fromParts("package", context.packageName, null)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(intent) }
    }

    fun openOverlaySettings(context: Context) {
        val intent = Intent(
            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
            Uri.parse("package:${context.packageName}")
        ).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
        runCatching { context.startActivity(intent) }
            .onFailure { openAppDetailsSettings(context) }
    }

    fun openBatterySettings(context: Context) {
        val intent = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(intent) }
            .onFailure { openAppDetailsSettings(context) }
    }
}
