package com.example.ui.components

import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.toArgb

val LocalAgslShadersEnabled = staticCompositionLocalOf { true }

object FluidGlassShaderSpec {
    const val FLUID_BACKDROP_AGSL = """
        uniform float2 iResolution;
        uniform float iTime;
        uniform float2 iTilt;
        layout(color) uniform half4 uAccent;
        layout(color) uniform half4 uSecondary;
        layout(color) uniform half4 uBackground;

        half4 main(float2 fragCoord) {
            float2 res = max(iResolution, float2(1.0, 1.0));
            float2 uv = fragCoord / res;
            float2 p = uv * 2.0 - 1.0;
            p.x *= res.x / res.y;
            p += iTilt * 0.14;

            float t = iTime * 0.65;
            float wave1 = sin(p.x * 2.6 + t) * cos(p.y * 2.1 - t * 0.8);
            float wave2 = sin((p.x + p.y) * 3.1 - t * 1.15);
            float caustic = smoothstep(0.15, 0.92, (wave1 + wave2) * 0.5 + 0.5);

            float radial = clamp(1.0 - length(p - float2(0.0, -0.35)) * 0.72, 0.0, 1.0);
            half4 glow = mix(uSecondary, uAccent, half(caustic));
            half4 base = mix(uBackground, glow, half(radial * 0.16 + caustic * 0.07));
            return half4(base.rgb, 1.0);
        }
    """

    const val CARD_CAUSTIC_AGSL = """
        uniform float2 iResolution;
        uniform float iTime;
        uniform float2 iTilt;
        layout(color) uniform half4 uAccent;

        half4 main(float2 fragCoord) {
            float2 res = max(iResolution, float2(1.0, 1.0));
            float2 uv = fragCoord / res;
            float sweep = sin(uv.x * 5.0 + uv.y * 3.5 - iTime * 1.4 + iTilt.x * 2.5);
            float rim = smoothstep(0.45, 1.0, sweep * 0.5 + 0.5);
            float edge = smoothstep(0.65, 0.0, uv.y) * 0.65 + 0.2;
            half alpha = half(rim * edge * 0.13);
            return half4(uAccent.rgb * alpha + half3(0.04) * alpha, alpha);
        }
    """

    fun isAgslSupported(sdkInt: Int = Build.VERSION.SDK_INT): Boolean =
        sdkInt >= Build.VERSION_CODES.TIRAMISU
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private class AgslShaderHolder(agslSource: String) {
    val shader: RuntimeShader? = runCatching { RuntimeShader(agslSource) }.getOrNull()
}

@Composable
fun rememberFluidPhaseSeconds(active: Boolean): Float {
    if (!active) return 0f
    val transition = rememberInfiniteTransition(label = "agsl_fluid_time")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = 62.8318f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 18_000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "agsl_phase"
    )
    return phase
}

fun buildFluidBackdropBrush(
    width: Float,
    height: Float,
    timeSec: Float,
    tiltX: Float,
    tiltY: Float,
    accent: Color,
    secondary: Color,
    background: Color,
    surfaceTop: Color,
    useAgsl: Boolean
): Brush {
    if (useAgsl && FluidGlassShaderSpec.isAgslSupported()) {
        val compiled = createBackdropShaderBrush(
            width = width,
            height = height,
            timeSec = timeSec,
            tiltX = tiltX,
            tiltY = tiltY,
            accent = accent,
            secondary = secondary,
            background = background
        )
        if (compiled != null) return compiled
    }
    return Brush.verticalGradient(
        colors = listOf(
            background,
            surfaceTop.copy(alpha = 0.58f),
            background
        )
    )
}

@Composable
fun rememberBackdropShaderState(): Any? {
    return if (FluidGlassShaderSpec.isAgslSupported()) {
        remember { AgslShaderHolder(FluidGlassShaderSpec.FLUID_BACKDROP_AGSL) }
    } else null
}

@Composable
fun rememberCardCausticShaderState(): Any? {
    return if (FluidGlassShaderSpec.isAgslSupported()) {
        remember { AgslShaderHolder(FluidGlassShaderSpec.CARD_CAUSTIC_AGSL) }
    } else null
}

fun resolveCardCausticBrush(
    shaderState: Any?,
    width: Float,
    height: Float,
    timeSec: Float,
    tiltX: Float,
    tiltY: Float,
    accent: Color,
    highlighted: Boolean
): Brush {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && shaderState is AgslShaderHolder) {
        val brush = applyCardCausticUniforms(
            holder = shaderState,
            width = width,
            height = height,
            timeSec = timeSec,
            tiltX = tiltX,
            tiltY = tiltY,
            accent = accent
        )
        if (brush != null) return brush
    }
    val shiftX = tiltX * 160f
    val shiftY = tiltY * 120f
    return Brush.linearGradient(
        colors = listOf(
            Color.White.copy(alpha = 0.11f),
            accent.copy(alpha = if (highlighted) 0.09f else 0.03f),
            Color.Transparent
        ),
        start = Offset((shiftX * 0.5f).coerceAtLeast(0f), (shiftY * 0.4f).coerceAtLeast(0f)),
        end = Offset(width * 0.65f + shiftX, height * 0.5f + shiftY)
    )
}

fun resolveBackdropBrushWithHolder(
    shaderState: Any?,
    width: Float,
    height: Float,
    timeSec: Float,
    tiltX: Float,
    tiltY: Float,
    accent: Color,
    secondary: Color,
    background: Color,
    surfaceTop: Color,
    useAgsl: Boolean
): Brush {
    if (useAgsl && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && shaderState is AgslShaderHolder) {
        val shader = shaderState.shader
        if (shader != null && width > 0f && height > 0f) {
            val brush = runCatching {
                shader.setFloatUniform("iResolution", width, height)
                shader.setFloatUniform("iTime", timeSec)
                shader.setFloatUniform("iTilt", tiltX, tiltY)
                shader.setColorUniform("uAccent", accent.toArgb())
                shader.setColorUniform("uSecondary", secondary.toArgb())
                shader.setColorUniform("uBackground", background.toArgb())
                ShaderBrush(shader)
            }.getOrNull()
            if (brush != null) return brush
        }
    }
    return Brush.verticalGradient(
        colors = listOf(
            background,
            surfaceTop.copy(alpha = 0.55f),
            background
        )
    )
}

private fun createBackdropShaderBrush(
    width: Float,
    height: Float,
    timeSec: Float,
    tiltX: Float,
    tiltY: Float,
    accent: Color,
    secondary: Color,
    background: Color
): Brush? {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || width <= 0f || height <= 0f) return null
    return runCatching {
        val shader = RuntimeShader(FluidGlassShaderSpec.FLUID_BACKDROP_AGSL)
        shader.setFloatUniform("iResolution", width, height)
        shader.setFloatUniform("iTime", timeSec)
        shader.setFloatUniform("iTilt", tiltX, tiltY)
        shader.setColorUniform("uAccent", accent.toArgb())
        shader.setColorUniform("uSecondary", secondary.toArgb())
        shader.setColorUniform("uBackground", background.toArgb())
        ShaderBrush(shader)
    }.getOrNull()
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private fun applyCardCausticUniforms(
    holder: AgslShaderHolder,
    width: Float,
    height: Float,
    timeSec: Float,
    tiltX: Float,
    tiltY: Float,
    accent: Color
): Brush? {
    val shader = holder.shader ?: return null
    if (width <= 0f || height <= 0f) return null
    return runCatching {
        shader.setFloatUniform("iResolution", width, height)
        shader.setFloatUniform("iTime", timeSec)
        shader.setFloatUniform("iTilt", tiltX, tiltY)
        shader.setColorUniform("uAccent", accent.toArgb())
        ShaderBrush(shader)
    }.getOrNull()
}
