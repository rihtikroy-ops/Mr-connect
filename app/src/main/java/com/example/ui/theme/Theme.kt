package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

enum class ThemePreset(val label: String, val description: String) {
    MATRIX_EMERALD("Matrix Emerald", "Obsidian black with neon emerald liquid glass"),
    CYBER_CYAN("Cyber Cyan", "Deep stealth slate with electric cyan glass edges"),
    STEALTH_AMBER("Stealth Amber", "Tactical terminal obsidian with amber highlights"),
    ULTRA_OLED("Ultra OLED", "Pure black low-power mode with crisp emerald lines")
}

enum class AnimationMode(val label: String, val frameDelayMs: Long, val columnDensity: Float) {
    HIGH("High (Fluid)", 33L, 1.0f),
    BALANCED("Balanced", 55L, 0.72f),
    ECO("Eco (Battery)", 95L, 0.45f),
    OFF("Off (Static)", 0L, 0f)
}

@Immutable
data class GlassPalette(
    val background: Color,
    val surfaceTop: Color,
    val surfaceBottom: Color,
    val accent: Color,
    val accentSecondary: Color,
    val borderGlow: Color,
    val glassFill: Color,
    val rainPrimary: Color,
    val rainSecondary: Color
)

val LocalGlassPalette = staticCompositionLocalOf {
    GlassPalette(
        background = ObsidianVoid,
        surfaceTop = Color(0xFF0E1B14),
        surfaceBottom = Color(0xFF060C09),
        accent = NeonEmerald,
        accentSecondary = NeonMint,
        borderGlow = Color(0x6600FF88),
        glassFill = Color(0xC209120E),
        rainPrimary = NeonEmerald,
        rainSecondary = MatrixCharDim
    )
}

val AppShapes = Shapes(
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(30.dp)
)

@Composable
fun MyApplicationTheme(
    themePreset: ThemePreset = ThemePreset.MATRIX_EMERALD,
    content: @Composable () -> Unit
) {
    val (colorScheme, glassPalette) = when (themePreset) {
        ThemePreset.MATRIX_EMERALD -> darkColorScheme(
            primary = NeonEmerald,
            onPrimary = Color(0xFF001F10),
            primaryContainer = EmeraldContainer,
            onPrimaryContainer = NeonEmerald,
            secondary = NeonMint,
            onSecondary = Color(0xFF002119),
            secondaryContainer = Color(0xFF062721),
            onSecondaryContainer = NeonMint,
            tertiary = StatusInfo,
            background = ObsidianVoid,
            onBackground = TextPrimary,
            surface = ObsidianDeep,
            onSurface = TextPrimary,
            surfaceVariant = ObsidianCard,
            onSurfaceVariant = TextSecondary,
            outline = Color(0xFF1F3B2D),
            outlineVariant = Color(0xFF13261C),
            error = StatusError,
            onError = Color(0xFF2B0008),
            errorContainer = StatusErrorContainer,
            onErrorContainer = StatusError
        ) to GlassPalette(
            background = ObsidianVoid,
            surfaceTop = Color(0xFF0E1C15),
            surfaceBottom = Color(0xFF050B08),
            accent = NeonEmerald,
            accentSecondary = NeonMint,
            borderGlow = Color(0x6600FF88),
            glassFill = Color(0xBF08120E),
            rainPrimary = NeonEmerald,
            rainSecondary = Color(0xFF005C31)
        )

        ThemePreset.CYBER_CYAN -> darkColorScheme(
            primary = CyberCyan,
            onPrimary = Color(0xFF001B21),
            primaryContainer = CyberContainer,
            onPrimaryContainer = CyberCyan,
            secondary = NeonEmerald,
            onSecondary = Color(0xFF002011),
            background = Color(0xFF02060A),
            onBackground = Color(0xFFE6F6FA),
            surface = Color(0xFF060E14),
            onSurface = Color(0xFFE6F6FA),
            surfaceVariant = Color(0xFF0A1620),
            onSurfaceVariant = Color(0xFF90B4C2),
            outline = Color(0xFF1B3A47),
            outlineVariant = Color(0xFF10242E),
            error = StatusError,
            errorContainer = StatusErrorContainer,
            onErrorContainer = StatusError
        ) to GlassPalette(
            background = Color(0xFF02060A),
            surfaceTop = Color(0xFF0C1D28),
            surfaceBottom = Color(0xFF040A0F),
            accent = CyberCyan,
            accentSecondary = NeonEmerald,
            borderGlow = Color(0x6600E5FF),
            glassFill = Color(0xBF07121A),
            rainPrimary = CyberCyan,
            rainSecondary = Color(0xFF004F61)
        )

        ThemePreset.STEALTH_AMBER -> darkColorScheme(
            primary = StealthAmber,
            onPrimary = Color(0xFF211600),
            primaryContainer = AmberContainer,
            onPrimaryContainer = StealthAmber,
            secondary = Color(0xFFFF8800),
            onSecondary = Color(0xFF241100),
            background = Color(0xFF060503),
            onBackground = Color(0xFFFBF2E1),
            surface = Color(0xFF0E0B06),
            onSurface = Color(0xFFFBF2E1),
            surfaceVariant = Color(0xFF17120A),
            onSurfaceVariant = Color(0xFFBFA982),
            outline = Color(0xFF3E3018),
            outlineVariant = Color(0xFF241B0D),
            error = StatusError,
            errorContainer = StatusErrorContainer,
            onErrorContainer = StatusError
        ) to GlassPalette(
            background = Color(0xFF060503),
            surfaceTop = Color(0xFF1F170B),
            surfaceBottom = Color(0xFF090704),
            accent = StealthAmber,
            accentSecondary = Color(0xFFFF8800),
            borderGlow = Color(0x66FFB800),
            glassFill = Color(0xBF120D06),
            rainPrimary = StealthAmber,
            rainSecondary = Color(0xFF5C3E00)
        )

        ThemePreset.ULTRA_OLED -> darkColorScheme(
            primary = NeonEmerald,
            onPrimary = Color.Black,
            primaryContainer = Color(0xFF061E13),
            onPrimaryContainer = NeonEmerald,
            secondary = NeonMint,
            onSecondary = Color.Black,
            background = Color.Black,
            onBackground = TextPrimary,
            surface = Color(0xFF040705),
            onSurface = TextPrimary,
            surfaceVariant = Color(0xFF070C09),
            onSurfaceVariant = TextSecondary,
            outline = Color(0xFF183626),
            outlineVariant = Color(0xFF0D1F16),
            error = StatusError,
            errorContainer = StatusErrorContainer,
            onErrorContainer = StatusError
        ) to GlassPalette(
            background = Color.Black,
            surfaceTop = Color(0xFF070E0A),
            surfaceBottom = Color.Black,
            accent = NeonEmerald,
            accentSecondary = NeonMint,
            borderGlow = Color(0x4D00FF88),
            glassFill = Color(0xD9030604),
            rainPrimary = Color(0xFF00C96C),
            rainSecondary = Color(0xFF003B1F)
        )
    }

    CompositionLocalProvider(LocalGlassPalette provides glassPalette) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = Typography,
            shapes = AppShapes,
            content = content
        )
    }
}
