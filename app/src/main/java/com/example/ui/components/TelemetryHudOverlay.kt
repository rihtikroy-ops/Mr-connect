package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.LocalGlassPalette
import com.example.ui.theme.StatusInfo
import com.example.ui.theme.StatusSuccess
import com.example.ui.theme.StatusWarning

data class TelemetrySample(
    val fps: Int,
    val latencyMs: Int,
    val bitrateKbps: Int,
    val timestampMs: Long = System.currentTimeMillis()
)

@Composable
fun TelemetryHudOverlay(
    samples: List<TelemetrySample>,
    codecLabel: String,
    abrTierLabel: String,
    iceStatusLabel: String,
    batteryPercent: Int,
    compact: Boolean,
    modifier: Modifier = Modifier
) {
    val palette = LocalGlassPalette.current
    val latest = samples.lastOrNull()
    val fps = latest?.fps ?: 0
    val rtt = latest?.latencyMs ?: 0
    val kbps = latest?.bitrateKbps ?: 0

    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(Color(0xFF030B08).copy(alpha = 0.74f))
            .border(0.8.dp, palette.accent.copy(alpha = 0.48f), RoundedCornerShape(12.dp))
            .padding(horizontal = if (compact) 8.dp else 10.dp, vertical = if (compact) 6.dp else 8.dp)
            .testTag("telemetry_hud_overlay"),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(
                modifier = Modifier
                    .width(6.dp)
                    .height(6.dp)
                    .clip(RoundedCornerShape(50))
                    .background(StatusSuccess)
            )
            Text(
                text = "HUD • $codecLabel • $abrTierLabel",
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, fontWeight = FontWeight.Bold),
                color = palette.accent
            )
            if (batteryPercent in 1..100) {
                Text(
                    text = "BAT $batteryPercent%",
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                    color = if (batteryPercent <= 20) StatusWarning else StatusInfo
                )
            }
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "${fps}fps",
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, fontWeight = FontWeight.SemiBold),
                color = StatusSuccess
            )
            Text(
                text = "${rtt}ms",
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                color = palette.accentSecondary
            )
            Text(
                text = "${kbps}kbps",
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                color = Color.White.copy(alpha = 0.85f)
            )
        }

        if (samples.size >= 2) {
            Spacer(Modifier.height(1.dp))
            HudSparklineCanvas(
                samples = samples,
                fpsColor = StatusSuccess,
                rttColor = StatusWarning,
                modifier = Modifier
                    .fillMaxWidth(if (compact) 1f else 0.9f)
                    .height(if (compact) 22.dp else 30.dp)
            )
        }

        if (!compact && iceStatusLabel.isNotBlank()) {
            Text(
                text = iceStatusLabel,
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun HudSparklineCanvas(
    samples: List<TelemetrySample>,
    fpsColor: Color,
    rttColor: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        if (w <= 4f || h <= 4f || samples.size < 2) return@Canvas

        val count = samples.size
        val stepX = w / (count - 1).coerceAtLeast(1)

        // Subtle tactical horizon grid line
        drawLine(
            color = Color.White.copy(alpha = 0.12f),
            start = Offset(0f, h * 0.5f),
            end = Offset(w, h * 0.5f),
            strokeWidth = 1f
        )

        val fpsPath = Path()
        val rttPath = Path()
        samples.forEachIndexed { idx, sample ->
            val x = idx * stepX
            val fpsNorm = (sample.fps / 60f).coerceIn(0.05f, 1f)
            val fpsY = h - fpsNorm * (h * 0.88f)
            val rttNorm = (sample.latencyMs / 1500f).coerceIn(0.04f, 1f)
            val rttY = h - rttNorm * (h * 0.82f)
            if (idx == 0) {
                fpsPath.moveTo(x, fpsY)
                rttPath.moveTo(x, rttY)
            } else {
                fpsPath.lineTo(x, fpsY)
                rttPath.lineTo(x, rttY)
            }
        }
        drawPath(
            path = rttPath,
            color = rttColor.copy(alpha = 0.7f),
            style = Stroke(width = 1.4.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        )
        drawPath(
            path = fpsPath,
            color = fpsColor,
            style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        )
    }
}
