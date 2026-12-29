package com.example.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.data.model.LauncherIconPreset
import com.example.data.model.StreamQualityPreset
import com.example.data.model.safeEnum
import com.example.ui.theme.AnimationMode
import com.example.ui.theme.ThemePreset
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.mrConnectDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "mr_connect_prefs"
)

data class LocalAppPreferences(
    val themePreset: ThemePreset = ThemePreset.MATRIX_EMERALD,
    val animationMode: AnimationMode = AnimationMode.BALANCED,
    val matrixRainEnabled: Boolean = true,
    val qualityPreset: StreamQualityPreset = StreamQualityPreset.P720,
    val targetFps: Int = 24,
    val autoReconnect: Boolean = true,
    val audioSharingEnabled: Boolean = false,
    val notificationsEnabled: Boolean = true,
    val diagnosticsOverlay: Boolean = true,
    val strictPairingOnly: Boolean = false,
    val customDeviceName: String = "",
    val appLockEnabled: Boolean = false,
    val launcherIconPreset: LauncherIconPreset = LauncherIconPreset.EMERALD,
    val customBadgeUri: String? = null
)

class PreferencesRepository(private val context: Context) {
    private object Keys {
        val THEME_PRESET = stringPreferencesKey("theme_preset")
        val ANIMATION_MODE = stringPreferencesKey("animation_mode")
        val MATRIX_ENABLED = booleanPreferencesKey("matrix_enabled")
        val QUALITY_PRESET = stringPreferencesKey("quality_preset")
        val TARGET_FPS = intPreferencesKey("target_fps")
        val AUTO_RECONNECT = booleanPreferencesKey("auto_reconnect")
        val AUDIO_SHARING = booleanPreferencesKey("audio_sharing")
        val NOTIFICATIONS = booleanPreferencesKey("notifications_enabled")
        val DIAGNOSTICS_OVERLAY = booleanPreferencesKey("diagnostics_overlay")
        val STRICT_PAIRING_ONLY = booleanPreferencesKey("strict_pairing_only")
        val CUSTOM_DEVICE_NAME = stringPreferencesKey("custom_device_name")
        val APP_LOCK_ENABLED = booleanPreferencesKey("app_lock_enabled")
        val LAUNCHER_ICON = stringPreferencesKey("launcher_icon_preset")
        val CUSTOM_BADGE_URI = stringPreferencesKey("custom_badge_uri")
    }

    val preferences: Flow<LocalAppPreferences> = context.mrConnectDataStore.data.map { prefs ->
        LocalAppPreferences(
            themePreset = safeEnum(prefs[Keys.THEME_PRESET], ThemePreset.MATRIX_EMERALD),
            animationMode = safeEnum(prefs[Keys.ANIMATION_MODE], AnimationMode.BALANCED),
            matrixRainEnabled = prefs[Keys.MATRIX_ENABLED] ?: true,
            qualityPreset = safeEnum(prefs[Keys.QUALITY_PRESET], StreamQualityPreset.P720),
            targetFps = (prefs[Keys.TARGET_FPS] ?: 24).coerceIn(15, 60),
            autoReconnect = prefs[Keys.AUTO_RECONNECT] ?: true,
            audioSharingEnabled = prefs[Keys.AUDIO_SHARING] ?: false,
            notificationsEnabled = prefs[Keys.NOTIFICATIONS] ?: true,
            diagnosticsOverlay = prefs[Keys.DIAGNOSTICS_OVERLAY] ?: true,
            strictPairingOnly = prefs[Keys.STRICT_PAIRING_ONLY] ?: false,
            customDeviceName = prefs[Keys.CUSTOM_DEVICE_NAME] ?: "",
            appLockEnabled = prefs[Keys.APP_LOCK_ENABLED] ?: false,
            launcherIconPreset = safeEnum(prefs[Keys.LAUNCHER_ICON], LauncherIconPreset.EMERALD),
            customBadgeUri = prefs[Keys.CUSTOM_BADGE_URI]
        )
    }

    suspend fun setThemePreset(preset: ThemePreset) {
        context.mrConnectDataStore.edit { it[Keys.THEME_PRESET] = preset.name }
    }

    suspend fun setAnimationMode(mode: AnimationMode) {
        context.mrConnectDataStore.edit { it[Keys.ANIMATION_MODE] = mode.name }
    }

    suspend fun setMatrixRainEnabled(enabled: Boolean) {
        context.mrConnectDataStore.edit { it[Keys.MATRIX_ENABLED] = enabled }
    }

    suspend fun setQualityPreset(preset: StreamQualityPreset) {
        context.mrConnectDataStore.edit { it[Keys.QUALITY_PRESET] = preset.name }
    }

    suspend fun setTargetFps(fps: Int) {
        context.mrConnectDataStore.edit { it[Keys.TARGET_FPS] = fps.coerceIn(15, 60) }
    }

    suspend fun setAutoReconnect(enabled: Boolean) {
        context.mrConnectDataStore.edit { it[Keys.AUTO_RECONNECT] = enabled }
    }

    suspend fun setAudioSharingEnabled(enabled: Boolean) {
        context.mrConnectDataStore.edit { it[Keys.AUDIO_SHARING] = enabled }
    }

    suspend fun setNotificationsEnabled(enabled: Boolean) {
        context.mrConnectDataStore.edit { it[Keys.NOTIFICATIONS] = enabled }
    }

    suspend fun setDiagnosticsOverlay(enabled: Boolean) {
        context.mrConnectDataStore.edit { it[Keys.DIAGNOSTICS_OVERLAY] = enabled }
    }

    suspend fun setStrictPairingOnly(enabled: Boolean) {
        context.mrConnectDataStore.edit { it[Keys.STRICT_PAIRING_ONLY] = enabled }
    }

    suspend fun setCustomDeviceName(name: String) {
        context.mrConnectDataStore.edit { it[Keys.CUSTOM_DEVICE_NAME] = name.trim().take(80) }
    }

    suspend fun setAppLockEnabled(enabled: Boolean) {
        context.mrConnectDataStore.edit { it[Keys.APP_LOCK_ENABLED] = enabled }
    }

    suspend fun setLauncherIconPreset(preset: LauncherIconPreset) {
        context.mrConnectDataStore.edit { it[Keys.LAUNCHER_ICON] = preset.name }
    }

    suspend fun setCustomBadgeUri(uri: String?) {
        context.mrConnectDataStore.edit {
            if (uri.isNullOrBlank()) it.remove(Keys.CUSTOM_BADGE_URI)
            else it[Keys.CUSTOM_BADGE_URI] = uri
        }
    }
}
