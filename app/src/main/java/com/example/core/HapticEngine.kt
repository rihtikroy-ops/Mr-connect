package com.example.core

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager

enum class HapticPattern(
    val timingsMs: LongArray,
    val amplitudes: IntArray
) {
    PAIRING_VERIFIED(
        timingsMs = longArrayOf(0L, 35L, 55L, 65L),
        amplitudes = intArrayOf(0, 140, 0, 230)
    ),
    STREAM_CONNECTED(
        timingsMs = longArrayOf(0L, 25L, 35L, 35L, 45L, 80L),
        amplitudes = intArrayOf(0, 110, 0, 175, 0, 255)
    ),
    LASER_PING(
        timingsMs = longArrayOf(0L, 18L),
        amplitudes = intArrayOf(0, 95)
    ),
    SECURITY_ALERT(
        timingsMs = longArrayOf(0L, 90L, 60L, 90L),
        amplitudes = intArrayOf(0, 255, 0, 255)
    )
}

class HapticEngine(private val context: Context) {

    fun play(pattern: HapticPattern, enabled: Boolean = true) {
        if (!enabled) return
        runCatching {
            val vibrator = resolveVibrator() ?: return
            if (!vibrator.hasVibrator()) return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val effect = VibrationEffect.createWaveform(
                    pattern.timingsMs,
                    pattern.amplitudes,
                    -1
                )
                vibrator.vibrate(effect)
            } else {
                @Suppress("DEPRECATION")
                vibrator.vibrate(pattern.timingsMs, -1)
            }
        }
    }

    private fun resolveVibrator(): Vibrator? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            context.getSystemService(VibratorManager::class.java)?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Vibrator::class.java)
        }
    }
}
