package com.example.streaming

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import java.util.UUID

enum class ArToolMode(val label: String) {
    OFF("View Only"),
    LASER("Laser Pointer"),
    DRAW("Neon AR Pen")
}

data class ArNormPoint(
    val x: Float,
    val y: Float
)

data class ArStroke(
    val id: String = UUID.randomUUID().toString().take(8),
    val colorHex: Long = 0xFF00FF88L,
    val points: List<ArNormPoint> = emptyList()
)

data class ArAnnotationPayload(
    val laserX: Float = -1f,
    val laserY: Float = -1f,
    val laserActive: Boolean = false,
    val strokes: List<ArStroke> = emptyList(),
    val updatedAtMs: Long = 0L
)

object ArAnnotationCodec {
    private const val HEADER = "AR1"
    private const val MAX_STROKES = 16
    private const val MAX_POINTS_PER_STROKE = 64

    fun encode(payload: ArAnnotationPayload): String {
        val sb = StringBuilder(256)
        val lx = (payload.laserX.coerceIn(-1f, 1f) * 1000f).toInt()
        val ly = (payload.laserY.coerceIn(-1f, 1f) * 1000f).toInt()
        sb.append(HEADER).append('|')
            .append(lx).append(',').append(ly).append(',')
            .append(if (payload.laserActive) 1 else 0).append(',')
            .append(payload.updatedAtMs)
        payload.strokes.takeLast(MAX_STROKES).forEach { stroke ->
            sb.append('|')
            val cleanId = stroke.id.replace("|", "").replace(",", "").replace(";", "").take(12).ifBlank { "s" }
            sb.append(cleanId).append(',').append(stroke.colorHex.toString(16)).append(',')
            val sampled = downsample(stroke.points, MAX_POINTS_PER_STROKE)
            sampled.forEachIndexed { idx, pt ->
                if (idx > 0) sb.append(';')
                val px = (pt.x.coerceIn(0f, 1f) * 1000f).toInt()
                val py = (pt.y.coerceIn(0f, 1f) * 1000f).toInt()
                sb.append(px).append(':').append(py)
            }
        }
        return sb.toString()
    }

    fun decode(raw: String?): ArAnnotationPayload {
        if (raw.isNullOrBlank()) return ArAnnotationPayload()
        return runCatching {
            val parts = raw.split('|')
            if (parts.size < 2 || parts[0] != HEADER) return ArAnnotationPayload()
            val meta = parts[1].split(',')
            if (meta.size < 4) return ArAnnotationPayload()
            val lx = (meta[0].toIntOrNull() ?: -1000) / 1000f
            val ly = (meta[1].toIntOrNull() ?: -1000) / 1000f
            val la = meta[2] == "1"
            val ts = meta[3].toLongOrNull() ?: 0L
            val strokes = ArrayList<ArStroke>((parts.size - 2).coerceIn(0, MAX_STROKES))
            for (i in 2 until minOf(parts.size, 2 + MAX_STROKES)) {
                val segs = parts[i].split(',', limit = 3)
                if (segs.size < 3) continue
                val id = segs[0].ifBlank { "s$i" }
                val color = segs[1].toLongOrNull(16) ?: 0xFF00FF88L
                val pts = segs[2].split(';').take(MAX_POINTS_PER_STROKE).mapNotNull { pairStr ->
                    val xy = pairStr.split(':')
                    if (xy.size != 2) null
                    else {
                        val px = xy[0].toIntOrNull()?.let { (it / 1000f).coerceIn(0f, 1f) } ?: return@mapNotNull null
                        val py = xy[1].toIntOrNull()?.let { (it / 1000f).coerceIn(0f, 1f) } ?: return@mapNotNull null
                        ArNormPoint(px, py)
                    }
                }
                if (pts.isNotEmpty()) {
                    strokes.add(ArStroke(id = id, colorHex = color, points = pts))
                }
            }
            ArAnnotationPayload(
                laserX = lx,
                laserY = ly,
                laserActive = la,
                strokes = strokes,
                updatedAtMs = ts
            )
        }.getOrDefault(ArAnnotationPayload())
    }

    private fun downsample(points: List<ArNormPoint>, maxCount: Int): List<ArNormPoint> {
        if (points.size <= maxCount) return points
        val step = (points.size - 1).toFloat() / (maxCount - 1).toFloat()
        return List(maxCount) { idx ->
            val target = (idx * step).toInt().coerceIn(0, points.lastIndex)
            points[target]
        }
    }
}

@Composable
fun ArAnnotationCanvas(
    payload: ArAnnotationPayload,
    toolMode: ArToolMode,
    penColorHex: Long,
    interactive: Boolean,
    onLaserUpdate: (x: Float, y: Float, active: Boolean) -> Unit = { _, _, _ -> },
    onStrokeCommit: (ArStroke) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val activeStrokePoints = remember { mutableStateListOf<ArNormPoint>() }
    var localLaser by remember { mutableStateOf<Offset?>(null) }

    val gestureModifier = if (interactive && toolMode != ArToolMode.OFF) {
        modifier
            .pointerInput(toolMode) {
                if (toolMode == ArToolMode.LASER) {
                    detectTapGestures(
                        onPress = { offset ->
                            val nx = (offset.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                            val ny = (offset.y / size.height.coerceAtLeast(1)).coerceIn(0f, 1f)
                            localLaser = Offset(nx, ny)
                            onLaserUpdate(nx, ny, true)
                            tryAwaitRelease()
                            localLaser = null
                            onLaserUpdate(-1f, -1f, false)
                        }
                    )
                }
            }
            .pointerInput(toolMode, penColorHex) {
                detectDragGestures(
                    onDragStart = { start ->
                        val nx = (start.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                        val ny = (start.y / size.height.coerceAtLeast(1)).coerceIn(0f, 1f)
                        if (toolMode == ArToolMode.LASER) {
                            localLaser = Offset(nx, ny)
                            onLaserUpdate(nx, ny, true)
                        } else if (toolMode == ArToolMode.DRAW) {
                            activeStrokePoints.clear()
                            activeStrokePoints.add(ArNormPoint(nx, ny))
                        }
                    },
                    onDrag = { change, _ ->
                        change.consume()
                        val nx = (change.position.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                        val ny = (change.position.y / size.height.coerceAtLeast(1)).coerceIn(0f, 1f)
                        if (toolMode == ArToolMode.LASER) {
                            localLaser = Offset(nx, ny)
                            onLaserUpdate(nx, ny, true)
                        } else if (toolMode == ArToolMode.DRAW) {
                            val last = activeStrokePoints.lastOrNull()
                            if (last == null || kotlin.math.hypot((nx - last.x).toDouble(), (ny - last.y).toDouble()) > 0.008) {
                                activeStrokePoints.add(ArNormPoint(nx, ny))
                            }
                        }
                    },
                    onDragEnd = {
                        if (toolMode == ArToolMode.LASER) {
                            localLaser = null
                            onLaserUpdate(-1f, -1f, false)
                        } else if (toolMode == ArToolMode.DRAW && activeStrokePoints.isNotEmpty()) {
                            onStrokeCommit(
                                ArStroke(
                                    colorHex = penColorHex,
                                    points = activeStrokePoints.toList()
                                )
                            )
                            activeStrokePoints.clear()
                        }
                    },
                    onDragCancel = {
                        if (toolMode == ArToolMode.LASER) {
                            localLaser = null
                            onLaserUpdate(-1f, -1f, false)
                        } else {
                            activeStrokePoints.clear()
                        }
                    }
                )
            }
    } else {
        modifier
    }

    Canvas(modifier = gestureModifier) {
        val w = size.width
        val h = size.height
        if (w <= 1f || h <= 1f) return@Canvas

        // Render committed neon strokes
        payload.strokes.forEach { stroke ->
            drawNeonStroke(stroke.points, Color(stroke.colorHex), w, h)
        }
        // Render in-progress local stroke
        if (activeStrokePoints.isNotEmpty()) {
            drawNeonStroke(activeStrokePoints, Color(penColorHex), w, h)
        }

        // Render AR laser reticle (either local immediate pointer or synced remote laser)
        val laserNormX = localLaser?.x ?: if (payload.laserActive) payload.laserX else -1f
        val laserNormY = localLaser?.y ?: if (payload.laserActive) payload.laserY else -1f
        if (laserNormX in 0f..1f && laserNormY in 0f..1f) {
            val center = Offset(laserNormX * w, laserNormY * h)
            val laserColor = Color(0xFFFF2A6D)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(laserColor.copy(alpha = 0.7f), laserColor.copy(alpha = 0.18f), Color.Transparent),
                    center = center,
                    radius = 28.dp.toPx()
                ),
                radius = 28.dp.toPx(),
                center = center
            )
            drawCircle(
                color = laserColor,
                radius = 12.dp.toPx(),
                center = center,
                style = Stroke(width = 2.dp.toPx())
            )
            drawCircle(
                color = Color.White,
                radius = 4.5.dp.toPx(),
                center = center
            )
        }
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawNeonStroke(
    points: List<ArNormPoint>,
    color: Color,
    w: Float,
    h: Float
) {
    if (points.isEmpty()) return
    if (points.size == 1) {
        val c = Offset(points[0].x * w, points[0].y * h)
        drawCircle(color = color.copy(alpha = 0.4f), radius = 7.dp.toPx(), center = c)
        drawCircle(color = color, radius = 3.dp.toPx(), center = c)
        return
    }
    val path = Path().apply {
        moveTo(points[0].x * w, points[0].y * h)
        for (i in 1 until points.size) {
            lineTo(points[i].x * w, points[i].y * h)
        }
    }
    drawPath(
        path = path,
        color = color.copy(alpha = 0.32f),
        style = Stroke(width = 9.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
    )
    drawPath(
        path = path,
        color = color,
        style = Stroke(width = 3.2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
    )
}
