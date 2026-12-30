package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.ui.theme.AnimationMode
import com.example.ui.theme.LocalGlassPalette
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlin.math.max
import kotlin.random.Random

enum class MatrixGlyphStyle(val label: String, val glyphs: String) {
    CLASSIC_KATAKANA("Katakana", "01アイウエオカキクケコサシスセソタチツテトMRCONNECT><+=*"),
    BINARY("Binary 01", "01010110011011000101MR"),
    DEVANAGARI("Devanagari", "अआइईउऊएऐओऔकखगघचछजझटठडढणतथदधनपफबभमयरलवशषसह०१२३४५६७८९"),
    CYBER_HEX("Hex Code", "0123456789ABCDEF#*/+=-:<>[]")
}

object MatrixStudioMath {
    fun clampSpeed(multiplier: Float): Float = multiplier.coerceIn(0.5f, 2.0f)
    fun clampDensity(multiplier: Float): Float = multiplier.coerceIn(0.5f, 1.5f)
    fun computeColumnCount(animationMode: AnimationMode, densityMultiplier: Float): Int {
        if (animationMode == AnimationMode.OFF) return 0
        return max(8, (36f * animationMode.columnDensity * clampDensity(densityMultiplier)).toInt())
    }
}

private class RainColumn(
    var y: Float,
    val speed: Float,
    val trailLength: Int,
    val charOffset: Int
)

/**
 * Lightweight, lifecycle-aware Matrix falling terminal rain Canvas.
 * Automatically pauses when the app moves to background or when AnimationMode.OFF is selected.
 */
@Composable
fun MatrixRainBackground(
    enabled: Boolean,
    animationMode: AnimationMode,
    modifier: Modifier = Modifier,
    glyphStyle: MatrixGlyphStyle = MatrixGlyphStyle.CLASSIC_KATAKANA,
    speedMultiplier: Float = 1.0f,
    densityMultiplier: Float = 1.0f,
    agslShadersEnabled: Boolean = true
) {
    val palette = LocalGlassPalette.current
    val tilt = LocalParallaxTilt.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var isResumed by remember { mutableStateOf(true) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            isResumed = when (event) {
                Lifecycle.Event.ON_RESUME -> true
                Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP -> false
                else -> isResumed
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val safeSpeed = MatrixStudioMath.clampSpeed(speedMultiplier)
    val safeDensity = MatrixStudioMath.clampDensity(densityMultiplier)
    val glyphs = glyphStyle.glyphs.ifEmpty { MatrixGlyphStyle.CLASSIC_KATAKANA.glyphs }
    val shouldAnimate = enabled && animationMode != AnimationMode.OFF && isResumed
    var frameTick by remember { mutableLongStateOf(0L) }

    LaunchedEffect(shouldAnimate, animationMode.frameDelayMs) {
        if (!shouldAnimate || animationMode.frameDelayMs <= 0L) return@LaunchedEffect
        while (isActive) {
            delay(animationMode.frameDelayMs)
            frameTick++
        }
    }

    val columns = remember(animationMode, safeDensity, glyphStyle) {
        val random = Random(42)
        val count = MatrixStudioMath.computeColumnCount(animationMode, safeDensity)
        List(count) {
            RainColumn(
                y = random.nextFloat() * 1400f - 700f,
                speed = 7f + random.nextFloat() * 11f,
                trailLength = 8 + random.nextInt(10),
                charOffset = random.nextInt(glyphs.length)
            )
        }
    }

    val paint = remember {
        android.graphics.Paint().apply {
            isAntiAlias = true
            typeface = android.graphics.Typeface.MONOSPACE
            textSize = 30f
        }
    }

    val backdropShaderState = rememberBackdropShaderState()
    val fluidPhase = rememberFluidPhaseSeconds(
        active = agslShadersEnabled && animationMode != AnimationMode.OFF && isResumed
    )

    Canvas(modifier = modifier.fillMaxSize()) {
        // AGSL GPU fluid glass plasma backdrop on Android 13+ (gradient fallback on older APIs)
        drawRect(
            brush = resolveBackdropBrushWithHolder(
                shaderState = backdropShaderState,
                width = size.width,
                height = size.height,
                timeSec = fluidPhase,
                tiltX = tilt.rollX,
                tiltY = tilt.pitchY,
                accent = palette.accent,
                secondary = palette.accentSecondary,
                background = palette.background,
                surfaceTop = palette.surfaceTop,
                useAgsl = agslShadersEnabled
            )
        )

        // Subtle radial ambient core glow
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    palette.accent.copy(alpha = 0.11f),
                    Color.Transparent
                ),
                center = center.copy(y = size.height * 0.22f),
                radius = size.maxDimension * 0.55f
            )
        )

        if (!enabled || animationMode == AnimationMode.OFF || columns.isEmpty()) {
            return@Canvas
        }

        // Read frameTick so draw invalidates smoothly without recomposing parent UI
        val tick = frameTick
        val colCount = columns.size
        val stepX = size.width / colCount.toFloat()
        val lineHeight = 34f
        val headRgb = palette.accent.copy(alpha = 0.62f).toArgb()

        drawIntoCanvas { canvas ->
            val nativeCanvas = canvas.nativeCanvas
            for (i in 0 until colCount) {
                val col = columns[i]
                if (shouldAnimate && tick > 0L) {
                    col.y += col.speed * safeSpeed
                    if (col.y - col.trailLength * lineHeight > size.height) {
                        col.y = -((i % 5) * 80f + 40f)
                    }
                }
                val x = i * stepX + stepX * 0.25f
                for (t in 0 until col.trailLength) {
                    val charY = col.y - t * lineHeight
                    if (charY < -lineHeight || charY > size.height + lineHeight) continue
                    val idx = ((col.charOffset + t + (tick / 5L).toInt() + i) % glyphs.length + glyphs.length) % glyphs.length
                    val ch = glyphs[idx].toString()
                    if (t == 0) {
                        paint.color = headRgb
                    } else {
                        val fade = (1f - t.toFloat() / col.trailLength.toFloat()).coerceIn(0f, 1f)
                        paint.color = palette.rainSecondary.copy(alpha = fade * 0.34f).toArgb()
                    }
                    nativeCanvas.drawText(ch, x, charY, paint)
                }
            }
        }

        // Soft top/bottom vignette so glass cards pop clearly
        drawRect(
            brush = Brush.verticalGradient(
                0.0f to palette.background.copy(alpha = 0.65f),
                0.25f to Color.Transparent,
                0.78f to Color.Transparent,
                1.0f to palette.background.copy(alpha = 0.85f)
            )
        )
    }
}
