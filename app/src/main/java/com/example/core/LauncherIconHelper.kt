package com.example.core

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import com.example.MainActivity
import com.example.R
import com.example.data.model.LauncherIconPreset

/**
 * Supports Android-compatible launcher icon switching via activity-alias entries
 * and dynamic/pinned launcher shortcut creation.
 */
object LauncherIconHelper {
    fun applyLauncherPreset(context: Context, preset: LauncherIconPreset): Result<Unit> {
        return runCatching {
            val pm = context.packageManager
            val pkg = context.packageName
            for (candidate in LauncherIconPreset.entries) {
                val component = ComponentName(pkg, "$pkg${candidate.aliasSuffix}")
                val newState = if (candidate == preset) {
                    PackageManager.COMPONENT_ENABLED_STATE_ENABLED
                } else {
                    PackageManager.COMPONENT_ENABLED_STATE_DISABLED
                }
                pm.setComponentEnabledSetting(
                    component,
                    newState,
                    PackageManager.DONT_KILL_APP
                )
            }
        }
    }

    fun requestPinnedShortcut(context: Context, label: String): Boolean {
        if (!ShortcutManagerCompat.isRequestPinShortcutSupported(context)) {
            return false
        }
        val launchIntent = Intent(context, MainActivity::class.java).apply {
            action = Intent.ACTION_VIEW
        }
        val shortcut = ShortcutInfoCompat.Builder(context, "mr_connect_quick_link")
            .setShortLabel(label.ifBlank { "MR Connect" }.take(20))
            .setLongLabel("MR Connect Quick Link")
            .setIcon(IconCompat.createWithResource(context, R.mipmap.ic_launcher))
            .setIntent(launchIntent)
            .build()
        return ShortcutManagerCompat.requestPinShortcut(context, shortcut, null)
    }
}
