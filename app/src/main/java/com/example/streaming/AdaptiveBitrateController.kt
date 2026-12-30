package com.example.streaming

import com.example.data.model.StreamQualityPreset

data class AbrDecision(
    val preset: StreamQualityPreset,
    val jpegQuality: Int,
    val h264BitrateBps: Int,
    val targetFps: Int,
    val tierLabel: String,
    val resolutionChanged: Boolean
)

/**
 * Hysteresis-guarded Adaptive Bitrate (ABR) controller that dynamically scales
 * bitrate, JPEG quality, FPS ceiling, and capture resolution based on real
 * achieved FPS vs target FPS and upload/capture congestion without flickering.
 */
class AdaptiveBitrateController(
    initialPreset: StreamQualityPreset,
    initialFps: Int,
    private val clockMs: () -> Long = { System.currentTimeMillis() }
) {
    private var maxPreset: StreamQualityPreset = initialPreset
    private var maxFps: Int = initialFps.coerceIn(15, 60)

    private var currentPreset: StreamQualityPreset = initialPreset
    private var currentFps: Int = initialFps.coerceIn(15, 60)
    private var currentJpegQuality: Int = initialPreset.jpegQuality
    private var currentBitrateBps: Int = initialPreset.targetBitrateKbps * 1000
    private var lastAdjustmentMs: Long = 0L

    fun updateCeilings(preset: StreamQualityPreset, fps: Int) {
        maxPreset = preset
        maxFps = fps.coerceIn(15, 60)
        if (currentPreset.height > maxPreset.height) {
            currentPreset = maxPreset
        }
        currentFps = minOf(currentFps, maxFps)
        currentBitrateBps = minOf(currentBitrateBps, maxPreset.targetBitrateKbps * 1000)
        currentJpegQuality = minOf(currentJpegQuality, maxPreset.jpegQuality)
    }

    fun evaluate(
        measuredFps: Int,
        frameEncodeLatencyMs: Long,
        onCellular: Boolean
    ): AbrDecision {
        val now = clockMs()
        if (lastAdjustmentMs != 0L && now - lastAdjustmentMs < COOLDOWN_MS) {
            return currentDecision(resolutionChanged = false)
        }

        val fpsRatio = if (currentFps > 0) measuredFps.toFloat() / currentFps.toFloat() else 1f
        val congested = (measuredFps > 0 && fpsRatio < 0.55f) || frameEncodeLatencyMs > 180L
        val healthy = measuredFps >= (currentFps * 0.85f) && frameEncodeLatencyMs < 75L && !onCellular

        var resolutionChanged = false
        when {
            congested -> {
                lastAdjustmentMs = now
                currentBitrateBps = (currentBitrateBps * 0.72f).toInt().coerceAtLeast(450_000)
                currentJpegQuality = (currentJpegQuality - 8).coerceAtLeast(36)
                currentFps = when {
                    currentFps > 30 -> 30
                    currentFps > 20 -> 20
                    else -> 15
                }
                if (currentBitrateBps <= 800_000 && currentPreset == StreamQualityPreset.P1080) {
                    currentPreset = StreamQualityPreset.P720
                    resolutionChanged = true
                } else if (currentBitrateBps <= 550_000 && currentPreset == StreamQualityPreset.P720) {
                    currentPreset = StreamQualityPreset.P480
                    resolutionChanged = true
                }
            }

            healthy -> {
                lastAdjustmentMs = now
                val capBps = maxPreset.targetBitrateKbps * 1000
                currentBitrateBps = (currentBitrateBps * 1.18f).toInt().coerceAtMost(capBps)
                currentJpegQuality = (currentJpegQuality + 4).coerceAtMost(maxPreset.jpegQuality)
                currentFps = minOf(maxFps, currentFps + 4)

                if (currentBitrateBps >= 1_500_000 && currentPreset == StreamQualityPreset.P480 && maxPreset.height >= StreamQualityPreset.P720.height) {
                    currentPreset = StreamQualityPreset.P720
                    resolutionChanged = true
                } else if (currentBitrateBps >= 2_600_000 && currentPreset == StreamQualityPreset.P720 && maxPreset == StreamQualityPreset.P1080) {
                    currentPreset = StreamQualityPreset.P1080
                    resolutionChanged = true
                }
            }
        }
        return currentDecision(resolutionChanged)
    }

    private fun currentDecision(resolutionChanged: Boolean): AbrDecision {
        val label = when (currentPreset) {
            StreamQualityPreset.P1080 -> "ABR TURBO · ${currentPreset.shortLabel}"
            StreamQualityPreset.P720 -> "ABR BALANCED · ${currentPreset.shortLabel}"
            StreamQualityPreset.P480 -> "ABR SAVER · ${currentPreset.shortLabel}"
        }
        return AbrDecision(
            preset = currentPreset,
            jpegQuality = currentJpegQuality,
            h264BitrateBps = currentBitrateBps,
            targetFps = currentFps,
            tierLabel = label,
            resolutionChanged = resolutionChanged
        )
    }

    companion object {
        private const val COOLDOWN_MS = 4_000L
    }
}
