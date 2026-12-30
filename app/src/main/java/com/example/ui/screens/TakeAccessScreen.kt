package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.nfc.NfcAdapter
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloseFullscreen
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.LinkOff
import androidx.compose.material.icons.filled.Phonelink
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material.icons.outlined.CloudSync
import androidx.compose.material.icons.outlined.Devices
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Nfc
import androidx.compose.material.icons.outlined.QrCodeScanner
import androidx.compose.material.icons.outlined.Router
import androidx.compose.material.icons.outlined.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.core.FeatureInfoCatalog
import com.example.core.FeatureInfoSpec
import com.example.data.model.ConnectionQuality
import com.example.data.model.ScreenSession
import com.example.data.model.SessionStatus
import com.example.streaming.ArAnnotationCanvas
import com.example.streaming.ArToolMode
import com.example.ui.CloudUiState
import com.example.ui.MrConnectViewModel
import com.example.ui.components.DropletInfoButton
import com.example.ui.components.GlassStatusPill
import com.example.ui.components.LiquidGlassCard
import com.example.ui.components.QrHandshakeScannerDialog
import com.example.ui.components.TelemetryHudOverlay
import com.example.ui.theme.LocalGlassPalette
import com.example.ui.theme.StatusError
import com.example.ui.theme.StatusInfo
import com.example.ui.theme.StatusSuccess
import com.example.ui.theme.StatusWarning
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

@Composable
fun TakeAccessScreen(
    viewModel: MrConnectViewModel,
    onShowInfo: (FeatureInfoSpec) -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalGlassPalette.current
    val viewerState by viewModel.viewerState.collectAsStateWithLifecycle()
    val sessionsState by viewModel.sessionsState.collectAsStateWithLifecycle()
    val devicesState by viewModel.devicesState.collectAsStateWithLifecycle()
    val prefs by viewModel.preferences.collectAsStateWithLifecycle()
    val signalingStatus by viewModel.signalingStatus.collectAsStateWithLifecycle()
    val discoveredLanHosts by viewModel.discoveredLanHosts.collectAsStateWithLifecycle()
    val isScanningLan by viewModel.isScanningLan.collectAsStateWithLifecycle()
    val arAnnotations by viewModel.arAnnotations.collectAsStateWithLifecycle()
    val arToolMode by viewModel.arToolMode.collectAsStateWithLifecycle()
    val arPenColorHex by viewModel.arPenColorHex.collectAsStateWithLifecycle()
    val telemetryHistory by viewModel.telemetryHistory.collectAsStateWithLifecycle()
    val batteryPercent by viewModel.localBatteryPercent.collectAsStateWithLifecycle()
    val webRtcDiag by viewModel.webRtcDiagnostics.collectAsStateWithLifecycle()
    val hostShare by viewModel.hostShareState.collectAsStateWithLifecycle()

    val context = LocalContext.current
    var pairingInput by remember { mutableStateOf("") }
    var lanEndpointInput by remember { mutableStateOf("") }
    var lanTokenInput by remember { mutableStateOf("") }
    var showLanTurbo by remember { mutableStateOf(false) }
    var showQrScanner by remember { mutableStateOf(false) }
    var isFullscreen by remember { mutableStateOf(false) }
    var zoomScale by remember { mutableStateOf(1f) }
    var panOffset by remember { mutableStateOf(Offset.Zero) }
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            showQrScanner = true
        } else {
            viewModel.showBanner("Camera permission required to scan Encrypted QR code.", true)
        }
    }
    val hasNfc = remember {
        runCatching { NfcAdapter.getDefaultAdapter(context) != null }.getOrDefault(false)
    }

    LaunchedEffect(viewerState.connected) {
        if (!viewerState.connected) return@LaunchedEffect
        while (isActive) {
            delay(1_000L)
            nowMs = System.currentTimeMillis()
        }
    }

    val durationLabel = if (viewerState.connected && viewerState.connectedAtMs > 0L) {
        val sec = ((nowMs - viewerState.connectedAtMs) / 1000L).coerceAtLeast(0L)
        "%02d:%02d".format(sec / 60L, sec % 60L)
    } else "00:00"

    if (isFullscreen && viewerState.connected) {
        BackHandler {
            zoomScale = 1f
            panOffset = Offset.Zero
            isFullscreen = false
        }
        Box(
            modifier = modifier
                .fillMaxSize()
                .background(Color.Black)
                .pointerInput(Unit) {
                    detectTapGestures(
                        onDoubleTap = {
                            if (zoomScale > 1.05f) {
                                zoomScale = 1f
                                panOffset = Offset.Zero
                            } else {
                                zoomScale = 2.5f
                            }
                        }
                    )
                }
                .pointerInput(Unit) {
                    detectTransformGestures { _, pan, zoom, _ ->
                        val nextScale = (zoomScale * zoom).coerceIn(1f, 4f)
                        zoomScale = nextScale
                        panOffset = if (nextScale > 1.02f) {
                            Offset(
                                x = (panOffset.x + pan.x).coerceIn(-600f * nextScale, 600f * nextScale),
                                y = (panOffset.y + pan.y).coerceIn(-600f * nextScale, 600f * nextScale)
                            )
                        } else {
                            Offset.Zero
                        }
                    }
                }
        ) {
            val bmp = viewerState.remoteBitmap?.takeIf { !it.isRecycled }
            if (bmp != null) {
                Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = "Fullscreen remote screen stream (pinch to zoom, double-tap to reset)",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            scaleX = zoomScale
                            scaleY = zoomScale
                            translationX = panOffset.x
                            translationY = panOffset.y
                        }
                )
                ArAnnotationCanvas(
                    payload = arAnnotations,
                    toolMode = arToolMode,
                    penColorHex = arPenColorHex,
                    interactive = true,
                    onLaserUpdate = { nx, ny, active -> viewModel.updateArLaser(nx, ny, active) },
                    onStrokeCommit = { stroke -> viewModel.addArStroke(stroke) },
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            scaleX = zoomScale
                            scaleY = zoomScale
                            translationX = panOffset.x
                            translationY = panOffset.y
                        }
                )
            } else {
                Text(
                    text = "Awaiting first frame from host...",
                    style = MaterialTheme.typography.bodyLarge,
                    color = palette.accent,
                    modifier = Modifier.align(Alignment.Center)
                )
            }
            if (prefs.diagnosticsOverlay) {
                TelemetryHudOverlay(
                    samples = telemetryHistory,
                    codecLabel = viewerState.codecLabel,
                    abrTierLabel = hostShare.abrTierLabel,
                    iceStatusLabel = "ICE: ${webRtcDiag.iceConnectionState} • STUN: ${webRtcDiag.publicMappedEndpoint ?: "Cloud Relay"}",
                    batteryPercent = batteryPercent,
                    compact = false,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(16.dp)
                )
            }
            Row(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(16.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color.Black.copy(alpha = 0.65f))
                    .padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (prefs.diagnosticsOverlay) {
                    Text(
                        text = "${viewerState.resolutionLabel} • ${viewerState.measuredFps}fps • ${viewerState.latencyMs}ms • ${"%.1f".format(zoomScale)}x",
                        style = MaterialTheme.typography.labelSmall,
                        color = palette.accent
                    )
                }
                if (viewerState.receivingAudio) {
                    IconButton(onClick = { viewModel.toggleViewerAudioMute() }) {
                        Icon(
                            imageVector = if (viewerState.viewerAudioMuted) Icons.Filled.VolumeOff else Icons.Filled.VolumeUp,
                            contentDescription = "Toggle viewer audio mute",
                            tint = Color.White
                        )
                    }
                }
                IconButton(
                    onClick = {
                        zoomScale = 1f
                        panOffset = Offset.Zero
                        isFullscreen = false
                    },
                    modifier = Modifier.testTag("exit_fullscreen_button")
                ) {
                    Icon(Icons.Filled.CloseFullscreen, contentDescription = "Exit fullscreen", tint = Color.White)
                }
            }
            Row(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(horizontal = 16.dp, vertical = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(
                    onClick = {
                        viewModel.setArToolMode(
                            when (arToolMode) {
                                ArToolMode.OFF -> ArToolMode.LASER
                                ArToolMode.LASER -> ArToolMode.DRAW
                                ArToolMode.DRAW -> ArToolMode.OFF
                            }
                        )
                    },
                    modifier = Modifier.height(48.dp).testTag("fullscreen_ar_mode_button")
                ) {
                    Text(arToolMode.label, color = palette.accent)
                }
                if (arAnnotations.strokes.isNotEmpty() || arAnnotations.laserActive) {
                    OutlinedButton(
                        onClick = { viewModel.clearArAnnotations() },
                        modifier = Modifier.height(48.dp).testTag("fullscreen_ar_clear_button")
                    ) {
                        Text("Clear AR", color = StatusWarning)
                    }
                }
                Button(
                    onClick = {
                        zoomScale = 1f
                        panOffset = Offset.Zero
                        isFullscreen = false
                        viewModel.disconnectViewerStream()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = StatusError),
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("fullscreen_disconnect_button")
                ) {
                    Icon(Icons.Filled.LinkOff, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text("Disconnect")
                }
            }
        }
        return
    }

    val activeSessions = (sessionsState as? CloudUiState.Success)?.data.orEmpty()
        .filter { it.status == SessionStatus.REQUESTED.name || it.status == SessionStatus.APPROVED.name || it.status == SessionStatus.STREAMING.name }

    // Automatically attach Cloud Relay when another device starts streaming (zero IP typing!)
    val streamingRemoteSession = activeSessions.firstOrNull { viewModel.shouldAutoAttachRelay(it) }
    LaunchedEffect(streamingRemoteSession?.id) {
        if (streamingRemoteSession != null) {
            viewModel.watchSessionViaCloudRelay(streamingRemoteSession.id, streamingRemoteSession.hostDeviceName)
        }
    }

    val otherDevices = (devicesState as? CloudUiState.Success)?.data.orEmpty()
        .filter { it.id != viewModel.localDeviceId }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 1. Live Screen Viewer Card
        item {
            LiquidGlassCard(highlighted = viewerState.connected) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        Icon(
                            imageVector = Icons.Filled.Phonelink,
                            contentDescription = null,
                            tint = palette.accent,
                            modifier = Modifier.size(22.dp)
                        )
                        Spacer(Modifier.width(10.dp))
                        Text("Live Screen Viewer", style = MaterialTheme.typography.titleMedium)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (viewerState.connected) {
                            IconButton(
                                onClick = { isFullscreen = true },
                                modifier = Modifier.testTag("toggle_fullscreen_button")
                            ) {
                                Icon(
                                    Icons.Filled.Fullscreen,
                                    contentDescription = stringResource(R.string.cd_fullscreen),
                                    tint = palette.accent
                                )
                            }
                        }
                        DropletInfoButton(
                            featureSpec = FeatureInfoCatalog.takeAccessViewer,
                            onShowInfo = onShowInfo
                        )
                    }
                }

                Spacer(Modifier.height(8.dp))
                val qualityColor = when (viewerState.quality) {
                    ConnectionQuality.EXCELLENT -> StatusSuccess
                    ConnectionQuality.GOOD -> palette.accentSecondary
                    ConnectionQuality.FAIR -> StatusWarning
                    ConnectionQuality.POOR -> StatusError
                    ConnectionQuality.IDLE -> StatusInfo
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GlassStatusPill(
                        text = if (viewerState.connected) "LIVE • ${viewerState.quality.name}" else if (viewerState.connecting) "CONNECTING..." else "STANDBY",
                        color = qualityColor,
                        pulsing = viewerState.connected || viewerState.connecting
                    )
                    GlassStatusPill(
                        text = "${viewerState.transportModeLabel} • ${viewerState.codecLabel}",
                        color = if (viewerState.transportModeLabel.contains("CLOUD")) StatusSuccess else StatusInfo
                    )
                }

                Spacer(Modifier.height(10.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(210.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color(0xFF040907))
                        .border(1.dp, qualityColor.copy(alpha = 0.45f), RoundedCornerShape(16.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    val bmp = viewerState.remoteBitmap?.takeIf { !it.isRecycled }
                    if (viewerState.connected && bmp != null) {
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = "Live remote device screen frame",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxSize()
                        )
                        ArAnnotationCanvas(
                            payload = arAnnotations,
                            toolMode = arToolMode,
                            penColorHex = arPenColorHex,
                            interactive = true,
                            onLaserUpdate = { nx, ny, active -> viewModel.updateArLaser(nx, ny, active) },
                            onStrokeCommit = { stroke -> viewModel.addArStroke(stroke) },
                            modifier = Modifier.fillMaxSize()
                        )
                        if (prefs.diagnosticsOverlay) {
                            TelemetryHudOverlay(
                                samples = telemetryHistory,
                                codecLabel = viewerState.codecLabel,
                                abrTierLabel = hostShare.abrTierLabel,
                                iceStatusLabel = webRtcDiag.iceConnectionState,
                                batteryPercent = batteryPercent,
                                compact = true,
                                modifier = Modifier
                                    .align(Alignment.TopStart)
                                    .padding(8.dp)
                            )
                        }
                    } else {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier.padding(16.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.CloudSync,
                                contentDescription = null,
                                tint = StatusSuccess.copy(alpha = 0.85f),
                                modifier = Modifier.size(34.dp)
                            )
                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = viewerState.statusMessage,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                textAlign = TextAlign.Center
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = "Different network (4G/5G + Wi-Fi) supported! Give Access pe Share dabao, yahan automatic ya 1-tap mein live dikhega.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }

                viewerState.lastError?.let { err ->
                    Spacer(Modifier.height(8.dp))
                    Text(err, style = MaterialTheme.typography.bodySmall, color = StatusError)
                }

                if (prefs.diagnosticsOverlay || viewerState.connected) {
                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        MetricMiniTile("RTT", "${viewerState.latencyMs}ms", Modifier.weight(1f))
                        MetricMiniTile("RES", viewerState.resolutionLabel, Modifier.weight(1f))
                        MetricMiniTile("FPS", "${viewerState.measuredFps}", Modifier.weight(1f))
                        MetricMiniTile("TIME", durationLabel, Modifier.weight(1f))
                    }
                }

                if (viewerState.receivingAudio && viewerState.connected) {
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(
                        onClick = { viewModel.toggleViewerAudioMute() },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth().height(48.dp).testTag("viewer_audio_mute_button")
                    ) {
                        Icon(
                            imageVector = if (viewerState.viewerAudioMuted) Icons.Filled.VolumeOff else Icons.Filled.VolumeUp,
                            contentDescription = "Mute or unmute incoming audio",
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(if (viewerState.viewerAudioMuted) "Audio Muted — Tap to Unmute" else "Audio Live — Tap to Mute")
                    }
                }
                viewerState.sessionId?.let { sid ->
                    Spacer(Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = signalingStatus,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(
                            onClick = { viewModel.sendSignalingAnswer(sid) },
                            modifier = Modifier.testTag("publish_webrtc_answer_button")
                        ) {
                            Text("Ack SDP", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }

                if (viewerState.connected) {
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        ArToolMode.entries.forEach { mode ->
                            val selected = arToolMode == mode
                            Surface(
                                onClick = { viewModel.setArToolMode(mode) },
                                shape = RoundedCornerShape(10.dp),
                                color = if (selected) palette.accent.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.05f),
                                border = BorderStroke(0.8.dp, if (selected) palette.accent else Color.White.copy(alpha = 0.14f)),
                                modifier = Modifier.weight(1f).testTag("ar_mode_${mode.name.lowercase()}")
                            ) {
                                Text(
                                    text = mode.label,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (selected) palette.accent else MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.padding(vertical = 10.dp, horizontal = 4.dp)
                                )
                            }
                        }
                        if (arAnnotations.strokes.isNotEmpty() || arAnnotations.laserActive) {
                            TextButton(
                                onClick = { viewModel.clearArAnnotations() },
                                modifier = Modifier.testTag("clear_ar_annotations_button")
                            ) {
                                Text("Clear", style = MaterialTheme.typography.labelSmall, color = StatusWarning)
                            }
                        }
                    }
                    if (arToolMode == ArToolMode.DRAW) {
                        Spacer(Modifier.height(6.dp))
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Pen:", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            listOf(
                                0xFF00FF88L to "Emerald green pen",
                                0xFF00E5FFL to "Cyber cyan pen",
                                0xFFFF2A6DL to "Neon rose pen",
                                0xFFFFC107L to "Amber gold pen"
                            ).forEach { (hex, desc) ->
                                val chosen = arPenColorHex == hex
                                IconButton(
                                    onClick = { viewModel.setArPenColor(hex) },
                                    modifier = Modifier
                                        .semantics { contentDescription = desc }
                                        .testTag("ar_color_${hex.toString(16)}")
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(28.dp)
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(Color(hex))
                                            .border(
                                                if (chosen) 2.dp else 0.8.dp,
                                                if (chosen) Color.White else Color.White.copy(alpha = 0.25f),
                                                RoundedCornerShape(8.dp)
                                            )
                                    )
                                }
                            }
                        }
                    }
                }

                if (viewerState.connected || viewerState.connecting) {
                    Spacer(Modifier.height(12.dp))
                    Button(
                        onClick = { viewModel.disconnectViewerStream() },
                        colors = ButtonDefaults.buttonColors(containerColor = StatusError, contentColor = Color.White),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("disconnect_viewer_button")
                    ) {
                        Icon(Icons.Filled.LinkOff, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Disconnect Stream")
                    }
                }
            }
        }

        // 2. Pair via One-Time 6-Digit Code
        item {
            LiquidGlassCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Outlined.Key, contentDescription = null, tint = palette.accent)
                        Spacer(Modifier.width(10.dp))
                        Text("Pair With 6-Digit Code", style = MaterialTheme.typography.titleMedium)
                    }
                    DropletInfoButton(featureSpec = FeatureInfoCatalog.pairingCode, onShowInfo = onShowInfo)
                }

                Spacer(Modifier.height(8.dp))
                Text(
                    text = "Enter the expiring pairing code generated on your Give Access device. The host must explicitly approve before viewing starts.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = pairingInput,
                    onValueChange = { raw -> pairingInput = raw.filter { it.isDigit() }.take(6) },
                    label = { Text("6-Digit Pairing Code") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("pairing_code_input"),
                    shape = RoundedCornerShape(14.dp)
                )

                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            val granted = ContextCompat.checkSelfPermission(
                                context,
                                Manifest.permission.CAMERA
                            ) == PackageManager.PERMISSION_GRANTED
                            if (granted) {
                                showQrScanner = true
                            } else {
                                cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                            }
                        },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("scan_qr_pairing_button")
                    ) {
                        Icon(Icons.Outlined.QrCodeScanner, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Scan QR", style = MaterialTheme.typography.labelLarge)
                    }
                    Button(
                        onClick = {
                            viewModel.requestSessionWithCode(pairingInput)
                            pairingInput = ""
                        },
                        enabled = pairingInput.length == 6,
                        colors = ButtonDefaults.buttonColors(containerColor = palette.accent, contentColor = Color.Black),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1.4f)
                            .height(48.dp)
                            .testTag("send_pairing_request_button")
                    ) {
                        Text("Pair Code", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold))
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(Icons.Outlined.Nfc, contentDescription = null, tint = palette.accentSecondary, modifier = Modifier.size(16.dp))
                    Text(
                        text = if (hasNfc) {
                            "NFC Ready: Hold near host NDEF handshake tag or scan Encrypted QR."
                        } else {
                            "Encrypted QR Handshake active (HMAC-SHA256 verified)."
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // 3. Active & Pending Sessions (Automatic Cloud Relay — ZERO Endpoint Needed!)
        if (activeSessions.isNotEmpty()) {
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 4.dp, top = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "ACTIVE & PENDING SESSIONS (CLOUD RELAY)",
                        style = MaterialTheme.typography.labelLarge,
                        color = StatusSuccess
                    )
                    DropletInfoButton(featureSpec = FeatureInfoCatalog.cloudRelayGuide, onShowInfo = onShowInfo, tint = StatusSuccess)
                }
            }
            items(activeSessions, key = { it.id }) { session ->
                SessionSummaryCard(
                    session = session,
                    isCurrentlyWatching = viewerState.sessionId == session.id && (viewerState.connected || viewerState.connecting),
                    onWatchCloudRelay = { viewModel.watchSessionViaCloudRelay(session.id, session.hostDeviceName) },
                    onEnd = { viewModel.endSession(session.id) },
                    onAutofillEndpoint = { endpoint ->
                        lanEndpointInput = endpoint
                        showLanTurbo = true
                    }
                )
            }
        } else {
            item {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = StatusSuccess.copy(alpha = 0.08f),
                    border = BorderStroke(0.8.dp, StatusSuccess.copy(alpha = 0.35f))
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Outlined.CloudSync, contentDescription = null, tint = StatusSuccess, modifier = Modifier.size(22.dp))
                            Spacer(Modifier.width(10.dp))
                            Column {
                                Text("Cloud Relay Active — No Host Endpoint Needed", style = MaterialTheme.typography.labelLarge, color = StatusSuccess)
                                Text(
                                    "Doosre phone (Give Access) par 'Start Screen Sharing' dabao — chahe alag 4G/5G/Wi-Fi pe ho, yahan session apne aap aa jayega!",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        DropletInfoButton(featureSpec = FeatureInfoCatalog.cloudRelayGuide, onShowInfo = onShowInfo, tint = StatusSuccess)
                    }
                }
            }
        }

        // 4. OPTIONAL: Direct LAN Turbo Mode (Same Wi-Fi Only — Collapsed by default)
        item {
            LiquidGlassCard(accentOverride = StatusWarning) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { showLanTurbo = !showLanTurbo },
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Outlined.Lock, contentDescription = null, tint = StatusSuccess)
                        Spacer(Modifier.width(10.dp))
                        Column {
                            Text("OPTIONAL: LAN Turbo (AES-256-GCM)", style = MaterialTheme.typography.titleMedium, color = StatusWarning)
                            Text("Same Wi-Fi only (24–60 FPS) • Encrypted MRC2 stream", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        DropletInfoButton(featureSpec = FeatureInfoCatalog.hostEndpointGuide, onShowInfo = onShowInfo, tint = StatusWarning)
                        IconButton(
                            onClick = { showLanTurbo = !showLanTurbo },
                            modifier = Modifier.testTag("toggle_lan_turbo_button")
                        ) {
                            Icon(
                                imageVector = if (showLanTurbo) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                                contentDescription = if (showLanTurbo) "Collapse LAN Turbo" else "Expand LAN Turbo",
                                tint = StatusWarning
                            )
                        }
                    }
                }

                Spacer(Modifier.height(6.dp))
                Text(
                    text = "COMPULSORY NAHI hai! Alag networks (5G + Wi-Fi) ke liye upar Cloud Relay automatic kaam karta hai. Yeh box SIRF tab bharo jab dono phones SAME Wi-Fi par hon aur high FPS chahiye.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                AnimatedVisibility(visible = showLanTurbo) {
                    Column(modifier = Modifier.padding(top = 10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = if (isScanningLan) "Scanning local Wi-Fi (mDNS)..." else "Auto-Discover Same Wi-Fi Host",
                                style = MaterialTheme.typography.labelSmall,
                                color = palette.accentSecondary
                            )
                            TextButton(
                                onClick = {
                                    if (isScanningLan) viewModel.stopLanDiscovery()
                                    else viewModel.startLanDiscovery()
                                },
                                modifier = Modifier.testTag("scan_lan_nsd_button")
                            ) {
                                Icon(Icons.Outlined.Wifi, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(if (isScanningLan) "Stop Scan" else "Scan Wi-Fi", style = MaterialTheme.typography.labelSmall)
                            }
                        }
                        if (discoveredLanHosts.isNotEmpty()) {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(bottom = 8.dp)) {
                                discoveredLanHosts.forEach { host ->
                                    Surface(
                                        onClick = { lanEndpointInput = host.endpoint },
                                        shape = RoundedCornerShape(12.dp),
                                        color = StatusSuccess.copy(alpha = 0.14f),
                                        border = BorderStroke(0.8.dp, StatusSuccess.copy(alpha = 0.5f))
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 12.dp, vertical = 10.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(host.serviceName, style = MaterialTheme.typography.labelMedium, color = StatusSuccess)
                                            Text(host.endpoint, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurface)
                                        }
                                    }
                                }
                            }
                        }
                        OutlinedTextField(
                            value = lanEndpointInput,
                            onValueChange = { lanEndpointInput = it },
                            label = { Text("Host Endpoint (e.g. 192.168.1.12:41234)") },
                            supportingText = { Text("Tap a scanned host above or copy from Give Access") },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("lan_endpoint_input"),
                            shape = RoundedCornerShape(14.dp)
                        )
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(
                            value = lanTokenInput,
                            onValueChange = { lanTokenInput = it },
                            label = { Text("Ephemeral Session Token (Optional LAN Key)") },
                            supportingText = { Text("Sirf LAN Turbo ke liye — Cloud Relay mein khaali chhod do") },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("lan_token_input"),
                            shape = RoundedCornerShape(14.dp)
                        )
                        Spacer(Modifier.height(10.dp))
                        OutlinedButton(
                            onClick = { viewModel.connectViewerStream(lanEndpointInput, lanTokenInput) },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("connect_lan_stream_button")
                        ) {
                            Icon(Icons.Filled.PlayArrow, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text("Connect LAN Turbo (Same Wi-Fi)")
                        }
                    }
                }
            }
        }

        // 5. Other Registered Owner Devices
        item {
            Text(
                text = "PAIRED PERSONAL DEVICES",
                style = MaterialTheme.typography.labelLarge,
                color = palette.accentSecondary,
                modifier = Modifier.padding(start = 4.dp, top = 4.dp)
            )
        }
        if (otherDevices.isEmpty()) {
            item {
                LiquidGlassCard(contentPadding = 16.dp) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Icon(Icons.Outlined.Devices, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(
                            text = "No secondary device registered yet. Install MR Connect on your second phone and sign in with the same Google account.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        } else {
            items(otherDevices, key = { it.id }) { device ->
                LiquidGlassCard(contentPadding = 14.dp) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(device.deviceName, style = MaterialTheme.typography.titleMedium)
                            Text("${device.androidVersion} • ${device.status}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        GlassStatusPill(
                            text = if (device.sharingActive) "SHARING" else device.status,
                            color = if (device.sharingActive) StatusSuccess else StatusInfo,
                            pulsing = device.sharingActive
                        )
                    }
                }
            }
        }
    }

    if (showQrScanner) {
        QrHandshakeScannerDialog(
            onPayloadScanned = { payload ->
                showQrScanner = false
                viewModel.acceptEncryptedHandshakePayload(payload, "Encrypted QR")
            },
            onDismiss = { showQrScanner = false }
        )
    }
}

@Composable
private fun SessionSummaryCard(
    session: ScreenSession,
    isCurrentlyWatching: Boolean,
    onWatchCloudRelay: () -> Unit,
    onEnd: () -> Unit,
    onAutofillEndpoint: (String) -> Unit
) {
    val color = when (session.status) {
        SessionStatus.STREAMING.name -> StatusSuccess
        SessionStatus.APPROVED.name -> StatusInfo
        else -> StatusWarning
    }
    LiquidGlassCard(highlighted = session.status == SessionStatus.STREAMING.name, accentOverride = color, contentPadding = 14.dp) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("${session.hostDeviceName} → ${session.viewerDeviceName ?: "Any Paired Device"}", style = MaterialTheme.typography.titleMedium)
                Text("${session.resolution} • ${session.targetFps}fps • Cloud Relay Ready", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            GlassStatusPill(text = session.status, color = color, pulsing = session.status == SessionStatus.STREAMING.name)
        }
        Spacer(Modifier.height(8.dp))
        if (session.status == SessionStatus.STREAMING.name || session.status == SessionStatus.APPROVED.name) {
            Button(
                onClick = onWatchCloudRelay,
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (isCurrentlyWatching) StatusInfo else StatusSuccess,
                    contentColor = Color.Black
                ),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("watch_cloud_relay_${session.id}")
            ) {
                Icon(Icons.Outlined.CloudSync, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(
                    if (isCurrentlyWatching) "Watching Live (Cloud Relay)" else "Watch Live (Cloud Relay — Any Network)",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold)
                )
            }
            Spacer(Modifier.height(4.dp))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            session.hostEndpoint?.let { endpoint ->
                TextButton(onClick = { onAutofillEndpoint(endpoint) }) {
                    Text("Use LAN Endpoint (Optional)", style = MaterialTheme.typography.labelSmall)
                }
            }
            TextButton(onClick = onEnd) {
                Text("End Session", color = StatusError, style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}
