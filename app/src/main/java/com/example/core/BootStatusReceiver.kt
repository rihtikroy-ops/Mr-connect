package com.example.core

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.data.local.PreferencesRepository
import com.example.data.model.DeviceRole
import com.example.data.remote.MrConnectRepository
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Updates this device's authenticated Firestore presence to ONLINE (sharingActive = false)
 * after device reboot so the paired device sees it available immediately.
 * Never auto-starts MediaProjection or foreground capture services in the background.
 */
class BootStatusReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != Intent.ACTION_BOOT_COMPLETED) return
        if (Firebase.auth.currentUser == null) return

        val appContext = context.applicationContext
        val pendingResult = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                withTimeoutOrNull(12_000L) {
                    val deviceId = SecureTokenStore(appContext).getOrCreateDeviceId()
                    val customName = runCatching {
                        PreferencesRepository(appContext).preferences.first().customDeviceName
                    }.getOrDefault("")
                    MrConnectRepository(appContext).registerOrHeartbeatDevice(
                        deviceId = deviceId,
                        customName = customName,
                        role = DeviceRole.DUAL,
                        sharingActive = false
                    )
                }
            } finally {
                pendingResult.finish()
            }
        }
    }
}
