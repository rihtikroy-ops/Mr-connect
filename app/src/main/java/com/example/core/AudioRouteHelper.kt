package com.example.core

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import androidx.core.content.ContextCompat

data class AudioRouteDiagnostics(
    val activeRouteLabel: String,
    val isBluetoothActive: Boolean,
    val isWiredHeadsetConnected: Boolean,
    val bluetoothPermissionGranted: Boolean,
    val pairedBluetoothNames: List<String>
)

/**
 * Inspects real Android audio output routes and paired Bluetooth audio accessories.
 * Gracefully avoids SecurityException when BLUETOOTH_CONNECT is not granted on API 31+.
 */
object AudioRouteHelper {

    @SuppressLint("MissingPermission")
    fun inspect(context: Context): AudioRouteDiagnostics {
        val audioManager = context.getSystemService(AudioManager::class.java)
        val devices = runCatching {
            audioManager?.getDevices(AudioManager.GET_DEVICES_OUTPUTS).orEmpty()
        }.getOrDefault(emptyArray())

        var activeRoute = "Phone Speaker"
        var btActive = false
        var wiredActive = false

        for (device in devices) {
            when (device.type) {
                AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
                AudioDeviceInfo.TYPE_BLUETOOTH_SCO,
                AudioDeviceInfo.TYPE_BLE_HEADSET,
                AudioDeviceInfo.TYPE_BLE_SPEAKER -> {
                    btActive = true
                    val label = device.productName?.toString()?.takeIf { it.isNotBlank() }
                    activeRoute = if (label != null) "Bluetooth ($label)" else "Bluetooth Audio"
                }
                AudioDeviceInfo.TYPE_WIRED_HEADSET,
                AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
                AudioDeviceInfo.TYPE_USB_HEADSET -> {
                    wiredActive = true
                    if (!btActive) {
                        activeRoute = "Wired / USB Headset"
                    }
                }
                AudioDeviceInfo.TYPE_BUILTIN_EARPIECE -> {
                    if (!btActive && !wiredActive) {
                        activeRoute = "Phone Speaker"
                    }
                }
            }
        }

        val btPermissionGranted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.BLUETOOTH_CONNECT
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }

        val pairedNames = if (btPermissionGranted) {
            runCatching {
                val btManager = context.getSystemService(BluetoothManager::class.java)
                btManager?.adapter?.bondedDevices
                    ?.mapNotNull { it.name?.takeIf { n -> n.isNotBlank() } }
                    ?.distinct()
                    ?.take(6)
                    .orEmpty()
            }.getOrDefault(emptyList())
        } else {
            emptyList()
        }

        return AudioRouteDiagnostics(
            activeRouteLabel = activeRoute,
            isBluetoothActive = btActive,
            isWiredHeadsetConnected = wiredActive,
            bluetoothPermissionGranted = btPermissionGranted,
            pairedBluetoothNames = pairedNames
        )
    }
}
