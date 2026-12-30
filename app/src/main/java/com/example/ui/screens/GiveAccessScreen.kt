package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.ScreenShare
import androidx.compose.material.icons.filled.StopScreenShare
import androidx.compose.material.icons.outlined.BluetoothAudio
import androidx.compose.material.icons.outlined.CloudSync
import androidx.compose.material.icons.outlined.Devices
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Router
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.EncryptedHandshakeCodec
import com.example.core.FeatureInfoCatalog
import com.example.core.FeatureInfoSpec
import com.example.core.PermissionCardModel
import com.example.core.PermissionInspector
import com.example.core.PermissionState
import com.example.data.model.PairingCodeRecord
import com.example.data.model.PairingCodeStatus
import com.example.data.model.ScreenSession
import com.example.data.model.SessionStatus
import com.example.streaming.ArAnnotationCanvas
import com.example.streaming.ArToolMode
import com.example.ui.CloudUiState
import com.example.ui.MrConnectViewModel
import com.example.ui.components.DropletInfoButton
import com.example.ui.components.GlassStatusPill
import com.example.ui.components.LiquidGlassCard
import com.example.ui.components.TelemetryHudOverlay
import com.example.ui.theme.LocalGlassPalette
import com.example.ui.theme.StatusError
import com.example.ui.theme.StatusInfo
import com.example.ui.theme.StatusSuccess
import com.example.ui.theme.StatusWarning
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

@Composable
fun GiveAccessScreen(
    viewModel: MrConnectViewModel,
    onRequestScreenShareConsent: () -> Unit,
    onStopScreenShare: () -> Unit,
    onRequestPermission: (PermissionCardModel) -> Unit,
    onShowInfo: (FeatureInfoSpec) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val palette = LocalGlassPalette.current
    val shareState by viewModel.hostShareState.collectAsStateWithLifecycle()
    val pairingState by viewModel.pairingCodesState.collectAsStateWithLifecycle()
    val sessionsState by viewModel.sessionsState.collectAsStateWithLifecycle()
    val permissions by viewModel.permissions.collectAsStateWithLifecycle()
    val audioRoute by viewModel.audioRoute.collectAsStateWithLifecycle()
    val signalingStatus by viewModel.signalingStatus.collectAsStateWithLifecycle()
    val networkLabel by viewModel.networkLabel.collectAsStateWithLifecycle()
    val networkOnline by viewModel.networkOnline.collectAsStateWithLifecycle()
    val arAnnotations by viewModel.arAnnotations.collectAsStateWithLifecycle()
    val telemetryHistory by viewModel.telemetryHistory.collectAsStateWithLifecycle()
    val batteryPercent by viewModel.localBatteryPercent.collectAsStateWithLifecycle()
    val webRtcDiag by viewModel.webRtcDiagnostics.collectAsStateWithLifecycle()
    val prefs by viewModel.preferences.collectAsStateWithLifecycle()
    val user = Firebase.auth.currentUser

    var showConsentExplanation by remember { mutableStateOf(false) }
    var showOptionalLan by remember { mutableStateOf(false) }
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }

    LaunchedEffect(Unit) {
        while (isActive) {
            delay(1_000L)
            nowMs = System.currentTimeMillis()
        }
    }

    val activeCodes = (pairingState as? CloudUiState.Success)?.data
        ?.filter { it.status == PairingCodeStatus.ACTIVE.name && it.hostDeviceId == viewModel.localDeviceId }
        .orEmpty()

    val pendingRequests = (sessionsState as? CloudUiState.Success)?.data
        ?.filter { it.status == SessionStatus.REQUESTED.name && it.hostDeviceId == viewModel.localDeviceId }
        .orEmpty()

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Incoming Consent Requests Banner (host must explicitly approve!)
        if (pendingRequests.isNotEmpty()) {
            items(pendingRequests, key = { it.id }) { req ->
                IncomingRequestCard(
                    session = req,
                    onApprove = { viewModel.respondToSessionRequest(req.id, approve = true) },
                    onDeny = { viewModel.respondToSessionRequest(req.id, approve = false) },
                    onShowInfo = onShowInfo
                )
            }
        }

        // A. Device Registration Card
        item {
            LiquidGlassCard(highlighted = shareState.active) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        Icon(
                            imageVector = Icons.Outlined.Devices,
                            contentDescription = null,
                            tint = palette.accent,
                            modifier = Modifier.size(22.dp)
                        )
                        Spacer(Modifier.width(10.dp))
                        Column {
                            Text("Host Device Identity", style = MaterialTheme.typography.titleMedium)
                            Text(
                                text = viewModel.localDeviceName,
                                style = MaterialTheme.typography.labelMedium,
                                color = palette.accent
                            )
                        }
                    }
                    DropletInfoButton(
                        featureSpec = FeatureInfoCatalog.deviceRegistration,
                        onShowInfo = onShowInfo
                    )
                }

                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GlassStatusPill(
                        text = if (shareState.active) "SHARING LIVE" else if (networkOnline) "ONLINE" else "OFFLINE",
                        color = if (shareState.active) StatusError else if (networkOnline) StatusSuccess else StatusWarning,
                        pulsing = shareState.active || networkOnline
                    )
                    GlassStatusPill(
                        text = networkLabel.uppercase(),
                        color = StatusInfo
                    )
                }

                Spacer(Modifier.height(10.dp))
                InfoKeyVal("Device ID", viewModel.localDeviceId)
                InfoKeyVal("Android OS", "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
                InfoKeyVal("Account", user?.email ?: "Authenticated")
                InfoKeyVal("Keystore AES-256", if (viewModel.keystoreActive) "Active (Hardware)" else "Session Memory")

                Spacer(Modifier.height(10.dp))
                OutlinedButton(
                    onClick = { viewModel.refreshDeviceRegistration() },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("refresh_device_button"),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Register / Refresh Device")
                }
            }
        }

        // B. Screen Sharing Control Panel (MediaProjection)
        item {
            LiquidGlassCard(
                highlighted = shareState.active,
                accentOverride = if (shareState.active) StatusError else palette.accent
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        Icon(
                            imageVector = if (shareState.active) Icons.Filled.ScreenShare else Icons.Filled.StopScreenShare,
                            contentDescription = null,
                            tint = if (shareState.active) StatusError else palette.accent,
                            modifier = Modifier.size(22.dp)
                        )
                        Spacer(Modifier.width(10.dp))
                        Text("Screen Sharing Control", style = MaterialTheme.typography.titleMedium)
                    }
                    DropletInfoButton(
                        featureSpec = FeatureInfoCatalog.mediaProjection,
                        onShowInfo = onShowInfo
                    )
                }

                Spacer(Modifier.height(8.dp))
                Text(
                    text = if (shareState.active) {
                        "Screen live hai via Cloud Relay (different networks supported!). Persistent notification ON hai — kabhi bhi Stop dabao."
                    } else {
                        "Step: 'Start Screen Sharing' dabao → Android popup mein Allow karo. Cloud Relay apne aap chalu ho jayega — alag network (4G/5G/Wi-Fi) pe bhi bina IP/Host Endpoint ke chalega!"
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Spacer(Modifier.height(8.dp))
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = StatusSuccess.copy(alpha = 0.12f),
                    border = androidx.compose.foundation.BorderStroke(0.8.dp, StatusSuccess.copy(alpha = 0.45f))
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Outlined.CloudSync, contentDescription = null, tint = StatusSuccess, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Column {
                                Text(
                                    text = if (shareState.active && shareState.cloudRelayActive) {
                                        "Cloud Relay LIVE • ${shareState.relayFramesUploaded} frames (${shareState.relayLastKb} KB)"
                                    } else {
                                        "Cloud Relay Ready (Any Network — No IP Needed)"
                                    },
                                    style = MaterialTheme.typography.labelMedium,
                                    color = StatusSuccess
                                )
                                Text(
                                    text = "Works across 4G/5G + Wi-Fi automatically. Host Endpoint optional hai.",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        DropletInfoButton(
                            featureSpec = FeatureInfoCatalog.cloudRelayGuide,
                            onShowInfo = onShowInfo,
                            tint = StatusSuccess
                        )
                    }
                }

                shareState.lastError?.let { err ->
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = err,
                        style = MaterialTheme.typography.bodySmall,
                        color = StatusError
                    )
                }

                if (shareState.active) {
                    Spacer(Modifier.height(12.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        MetricMiniTile("RES", shareState.resolutionLabel, Modifier.weight(1f))
                        MetricMiniTile("FPS", "${shareState.measuredFps}", Modifier.weight(1f))
                        MetricMiniTile("KBPS", "${shareState.bitrateKbps}", Modifier.weight(1f))
                        MetricMiniTile("VIEWERS", "${shareState.connectedViewers}", Modifier.weight(1f))
                    }
                    Spacer(Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        GlassStatusPill(
                            text = "LAN:${shareState.lanViewers} · CLOUD:${shareState.cloudViewers}",
                            color = StatusInfo
                        )
                        GlassStatusPill(
                            text = shareState.orientationLabel,
                            color = palette.accentSecondary
                        )
                        GlassStatusPill(
                            text = shareState.codecLabel,
                            color = palette.accent
                        )
                        GlassStatusPill(
                            text = shareState.abrTierLabel,
                            color = StatusInfo
                        )
                        if (shareState.overlayActive) {
                            GlassStatusPill(text = "OVERLAY ON", color = StatusSuccess)
                        }
                    }
                    if (shareState.audioStreamingActive) {
                        Spacer(Modifier.height(8.dp))
                        OutlinedButton(
                            onClick = { viewModel.toggleHostAudioMute() },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth().height(48.dp).testTag("host_audio_mute_button")
                        ) {
                            Icon(
                                imageVector = if (shareState.audioMuted) Icons.Filled.MicOff else Icons.Filled.Mic,
                                contentDescription = if (shareState.audioMuted) "Unmute host microphone" else "Mute host microphone",
                                tint = if (shareState.audioMuted) StatusWarning else StatusSuccess,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(if (shareState.audioMuted) "Mic Muted — Tap to Unmute" else "Sharing Audio Live — Tap to Mute")
                        }
                    }
                    shareState.sessionId?.let { sid ->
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
                                onClick = { viewModel.sendSignalingOffer(sid) },
                                modifier = Modifier.testTag("publish_webrtc_offer_button")
                            ) {
                                Text("Sync SDP", style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }

                    shareState.hostEndpoint?.let { endpoint ->
                        Spacer(Modifier.height(10.dp))
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color.White.copy(alpha = 0.04f))
                                .border(0.8.dp, StatusWarning.copy(alpha = 0.35f), RoundedCornerShape(12.dp))
                                .padding(10.dp)
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                        Icon(Icons.Outlined.Lock, contentDescription = null, tint = StatusSuccess, modifier = Modifier.size(15.dp))
                                        Spacer(Modifier.width(5.dp))
                                        Text(
                                            text = "OPTIONAL: LAN Turbo · AES-256-GCM",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = StatusWarning
                                        )
                                    }
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        DropletInfoButton(
                                            featureSpec = FeatureInfoCatalog.hostEndpointGuide,
                                            onShowInfo = onShowInfo,
                                            tint = StatusWarning
                                        )
                                        IconButton(
                                            onClick = { showOptionalLan = !showOptionalLan },
                                            modifier = Modifier.testTag("toggle_host_lan_button")
                                        ) {
                                            Icon(
                                                imageVector = if (showOptionalLan) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                                                contentDescription = if (showOptionalLan) "Hide LAN details" else "Show LAN details",
                                                tint = StatusWarning
                                            )
                                        }
                                    }
                                }
                                Text(
                                    text = "Note: Alag network ke liye yeh zaroori NAHI hai. Sirf same Wi-Fi par 24–60 FPS ke liye kholo.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                AnimatedVisibility(visible = showOptionalLan) {
                                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text("HOST ENDPOINT: $endpoint", style = MaterialTheme.typography.labelMedium, color = palette.accent)
                                            IconButton(
                                                onClick = {
                                                    copyToClipboard(context, "MR Connect LAN Endpoint", endpoint)
                                                    viewModel.showBanner("LAN endpoint copied (same Wi-Fi only).", false)
                                                },
                                                modifier = Modifier.testTag("copy_endpoint_button")
                                            ) {
                                                Icon(Icons.Filled.ContentCopy, contentDescription = "Copy endpoint", modifier = Modifier.size(18.dp))
                                            }
                                        }
                                        shareState.ephemeralToken?.let { token ->
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Text(
                                                    text = "TOKEN: ${token.take(8)}••••${token.takeLast(6)}",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                                TextButton(
                                                    onClick = {
                                                        copyToClipboard(context, "MR Connect Session Token", token)
                                                        viewModel.showBanner("Ephemeral session token copied.", false)
                                                    }
                                                ) {
                                                    Text("Copy Token", style = MaterialTheme.typography.labelSmall)
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    if (shareState.isBlackOrProtectedFrame) {
                        Spacer(Modifier.height(10.dp))
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = StatusWarning.copy(alpha = 0.14f),
                            border = androidx.compose.foundation.BorderStroke(0.9.dp, StatusWarning.copy(alpha = 0.55f))
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = "Black / Protected Screen Detected (Android Security)",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = StatusWarning
                                )
                                Text(
                                    text = "Agar 'App content hidden from screen share for security' dikhe:\n• Home button dabakar koi normal app (Gallery/Settings) kholo.\n• Real Android 15/16 phone par test kar rahe ho to: Settings → Developer Options → 'Disable screen share protections' ON karo.\n• Banking/UPI/Password apps ko Android OS khud block karta hai.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }

                    shareState.lastFramePreview?.takeIf { !it.isRecycled }?.let { bmp ->
                        Spacer(Modifier.height(10.dp))
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(160.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .border(1.dp, StatusError.copy(alpha = 0.5f), RoundedCornerShape(14.dp))
                        ) {
                            Image(
                                bitmap = bmp.asImageBitmap(),
                                contentDescription = "Active local MediaProjection capture thumbnail",
                                contentScale = ContentScale.Fit,
                                modifier = Modifier.fillMaxSize()
                            )
                            ArAnnotationCanvas(
                                payload = arAnnotations,
                                toolMode = ArToolMode.OFF,
                                penColorHex = 0xFF00FF88L,
                                interactive = false,
                                modifier = Modifier.fillMaxSize()
                            )
                            if (prefs.diagnosticsOverlay && telemetryHistory.isNotEmpty()) {
                                TelemetryHudOverlay(
                                    samples = telemetryHistory,
                                    codecLabel = shareState.codecLabel,
                                    abrTierLabel = shareState.abrTierLabel,
                                    iceStatusLabel = webRtcDiag.iceConnectionState,
                                    batteryPercent = batteryPercent,
                                    compact = true,
                                    modifier = Modifier
                                        .align(Alignment.TopStart)
                                        .padding(6.dp)
                                )
                            }
                        }
                        if (arAnnotations.strokes.isNotEmpty() || arAnnotations.laserActive) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "AR Overlay Active (${arAnnotations.strokes.size} strokes)",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = palette.accent
                                )
                                TextButton(
                                    onClick = { viewModel.clearArAnnotations() },
                                    modifier = Modifier.testTag("host_clear_ar_button")
                                ) {
                                    Text("Clear AR", style = MaterialTheme.typography.labelSmall, color = StatusWarning)
                                }
                            }
                        }
                    }

                    Spacer(Modifier.height(12.dp))
                    Button(
                        onClick = onStopScreenShare,
                        colors = ButtonDefaults.buttonColors(containerColor = StatusError, contentColor = Color.White),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .testTag("stop_sharing_button")
                    ) {
                        Icon(Icons.Filled.StopScreenShare, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("STOP SHARING IMMEDIATELY", style = MaterialTheme.typography.labelLarge)
                    }
                } else {
                    Spacer(Modifier.height(12.dp))
                    Button(
                        onClick = { showConsentExplanation = true },
                        colors = ButtonDefaults.buttonColors(containerColor = palette.accent, contentColor = Color(0xFF001C0E)),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .testTag("start_sharing_button")
                    ) {
                        Icon(Icons.Filled.ScreenShare, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Start Screen Sharing", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold))
                    }
                }
            }
        }

        // C. Expiring One-Time Pairing Code Card
        item {
            LiquidGlassCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        Icon(
                            imageVector = Icons.Outlined.Key,
                            contentDescription = null,
                            tint = palette.accentSecondary,
                            modifier = Modifier.size(22.dp)
                        )
                        Spacer(Modifier.width(10.dp))
                        Text("One-Time Pairing Code", style = MaterialTheme.typography.titleMedium)
                    }
                    DropletInfoButton(
                        featureSpec = FeatureInfoCatalog.pairingCode,
                        onShowInfo = onShowInfo
                    )
                }

                Spacer(Modifier.height(8.dp))
                Text(
                    text = "Step: Code generate karo → Take Access phone mein daalo → Request aane par 'Approve' dabao. (Valid 5 min, single-use OTP. Cloud Relay direct start karne par code ki zarurat bhi nahi padti!)",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                val latestCode = activeCodes.firstOrNull()
                AnimatedVisibility(visible = latestCode != null) {
                    latestCode?.let { record ->
                        val handshakeEnvelope = remember(record.code, viewModel.localDeviceName, user?.uid) {
                            viewModel.buildHandshakeEnvelope(record)
                        }
                        PairingCodeDisplay(
                            record = record,
                            handshakeEnvelope = handshakeEnvelope,
                            nowMs = nowMs,
                            onCopy = {
                                copyToClipboard(context, "MR Connect Pairing Code", record.code)
                                viewModel.showBanner("Pairing code ${record.code} copied.", false)
                            },
                            onRevoke = { viewModel.revokePairingCode(record.code) }
                        )
                    }
                }

                Spacer(Modifier.height(10.dp))
                OutlinedButton(
                    onClick = { viewModel.generatePairingCode() },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("generate_pairing_code_button")
                ) {
                    Icon(Icons.Outlined.Key, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(if (latestCode == null) "Generate 6-Digit Code" else "Generate Fresh Code")
                }
            }
        }

        // D. Live Permission Monitoring Dashboard Header & Readiness Progress
        item {
            val grantedCount = permissions.count {
                it.state == PermissionState.GRANTED || it.state == PermissionState.OPTIONAL_NOT_NEEDED
            }
            val totalCount = permissions.size.coerceAtLeast(1)
            val progressTarget = grantedCount.toFloat() / totalCount.toFloat()
            val animatedProgress by androidx.compose.animation.core.animateFloatAsState(
                targetValue = progressTarget,
                animationSpec = androidx.compose.animation.core.spring(
                    dampingRatio = androidx.compose.animation.core.Spring.DampingRatioMediumBouncy,
                    stiffness = androidx.compose.animation.core.Spring.StiffnessLow
                ),
                label = "permission_progress"
            )
            Column(modifier = Modifier.fillMaxWidth().padding(top = 6.dp, start = 4.dp, end = 4.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Outlined.Shield,
                            contentDescription = null,
                            tint = palette.accent,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "LIVE PERMISSION DASHBOARD",
                            style = MaterialTheme.typography.labelLarge,
                            color = palette.accent
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        GlassStatusPill(
                            text = "$grantedCount/$totalCount READY",
                            color = if (grantedCount == totalCount) StatusSuccess else palette.accentSecondary,
                            pulsing = grantedCount == totalCount
                        )
                        TextButton(onClick = { viewModel.refreshPermissions() }) {
                            Text("Refresh", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
                Spacer(Modifier.height(6.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(50))
                        .background(Color.White.copy(alpha = 0.08f))
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(animatedProgress)
                            .height(6.dp)
                            .clip(RoundedCornerShape(50))
                            .background(if (grantedCount == totalCount) StatusSuccess else palette.accent)
                    )
                }
            }
        }

        items(permissions, key = { it.id }) { item ->
            PermissionStatusCard(
                model = item,
                onAction = {
                    if (item.requiresSettings) {
                        PermissionInspector.openOverlaySettings(context)
                    } else if (item.id == "screen_capture" && !shareState.active) {
                        showConsentExplanation = true
                    } else {
                        onRequestPermission(item)
                    }
                },
                onOpenSettings = { PermissionInspector.openAppDetailsSettings(context) },
                onShowInfo = onShowInfo
            )
        }

        // E. Audio & Bluetooth Route Diagnostics Card
        item {
            LiquidGlassCard(contentPadding = 14.dp) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        Icon(
                            imageVector = Icons.Outlined.BluetoothAudio,
                            contentDescription = null,
                            tint = if (audioRoute.isBluetoothActive) StatusSuccess else palette.accentSecondary,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text("Audio & Bluetooth Route", style = MaterialTheme.typography.titleMedium)
                    }
                    TextButton(onClick = { viewModel.refreshAudioRoute() }) {
                        Text("Scan", style = MaterialTheme.typography.labelSmall)
                    }
                }
                Spacer(Modifier.height(6.dp))
                InfoKeyVal("Active Output", audioRoute.activeRouteLabel)
                InfoKeyVal(
                    "Wired Headset",
                    if (audioRoute.isWiredHeadsetConnected) "Connected" else "None"
                )
                InfoKeyVal(
                    "Paired Bluetooth",
                    when {
                        !audioRoute.bluetoothPermissionGranted -> "Grant BLUETOOTH_CONNECT to list"
                        audioRoute.pairedBluetoothNames.isEmpty() -> "No paired audio devices"
                        else -> audioRoute.pairedBluetoothNames.joinToString(", ")
                    }
                )
            }
        }
    }

    if (showConsentExplanation) {
        AlertDialog(
            onDismissRequest = { showConsentExplanation = false },
            containerColor = Color(0xFF0A1410),
            titleContentColor = MaterialTheme.colorScheme.onBackground,
            textContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
            icon = { Icon(Icons.Outlined.Security, contentDescription = null, tint = palette.accent) },
            title = { Text("Screen Sharing Consent") },
            text = {
                Text(
                    "Android will display its official capture prompt next. Everything visible on your screen—including messages, notifications, and passwords—will be captured while sharing is active. You can stop anytime from the persistent notification or the red Stop button."
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showConsentExplanation = false
                        onRequestScreenShareConsent()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = palette.accent, contentColor = Color.Black),
                    modifier = Modifier.testTag("confirm_capture_dialog_button")
                ) {
                    Text("Continue to Android Prompt")
                }
            },
            dismissButton = {
                TextButton(onClick = { showConsentExplanation = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun IncomingRequestCard(
    session: ScreenSession,
    onApprove: () -> Unit,
    onDeny: () -> Unit,
    onShowInfo: (FeatureInfoSpec) -> Unit
) {
    LiquidGlassCard(highlighted = true, accentOverride = StatusWarning) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                Icon(Icons.Outlined.WarningAmber, contentDescription = null, tint = StatusWarning)
                Spacer(Modifier.width(8.dp))
                Text("Incoming Connection Request", style = MaterialTheme.typography.titleMedium, color = StatusWarning)
            }
            DropletInfoButton(featureSpec = FeatureInfoCatalog.takeAccessViewer, onShowInfo = onShowInfo, tint = StatusWarning)
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = "${session.viewerDeviceName ?: "Paired Device"} requests consent-based access (${session.resolution} @ ${session.targetFps}fps).",
            style = MaterialTheme.typography.bodyMedium
        )
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Button(
                onClick = onApprove,
                colors = ButtonDefaults.buttonColors(containerColor = StatusSuccess, contentColor = Color.Black),
                modifier = Modifier.weight(1f).testTag("approve_request_button")
            ) {
                Text("Approve")
            }
            OutlinedButton(
                onClick = onDeny,
                modifier = Modifier.weight(1f).testTag("deny_request_button")
            ) {
                Text("Deny", color = StatusError)
            }
        }
    }
}

@Composable
private fun PairingCodeDisplay(
    record: PairingCodeRecord,
    handshakeEnvelope: String?,
    nowMs: Long,
    onCopy: () -> Unit,
    onRevoke: () -> Unit
) {
    val palette = LocalGlassPalette.current
    val expiresAtMs = record.expiresAt?.toDate()?.time ?: (nowMs + 300_000L)
    val remainingSec = ((expiresAtMs - nowMs) / 1000L).coerceAtLeast(0L)
    val formatted = "%02d:%02d".format(remainingSec / 60L, remainingSec % 60L)
    val qrBitmap = remember(handshakeEnvelope) {
        handshakeEnvelope?.let { EncryptedHandshakeCodec.renderQrBitmap(it, sizePx = 380) }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 12.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(Color.White.copy(alpha = 0.05f))
            .border(1.dp, palette.accent.copy(alpha = 0.55f), RoundedCornerShape(16.dp))
            .padding(14.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = record.code.chunked(3).joinToString(" "),
            style = MaterialTheme.typography.displayLarge.copy(
                letterSpacing = 6.sp,
                fontSize = 34.sp
            ),
            color = palette.accent
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = if (remainingSec > 0L) "Expires in $formatted" else "Expired — generate a new code",
            style = MaterialTheme.typography.labelSmall,
            color = if (remainingSec > 30L) MaterialTheme.colorScheme.onSurfaceVariant else StatusWarning
        )
        if (qrBitmap != null && !qrBitmap.isRecycled) {
            Spacer(Modifier.height(10.dp))
            Image(
                bitmap = qrBitmap.asImageBitmap(),
                contentDescription = "Encrypted HMAC-SHA256 pairing QR code",
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .size(164.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .border(1.2.dp, palette.accent.copy(alpha = 0.7f), RoundedCornerShape(14.dp))
                    .testTag("pairing_qr_image")
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = "HMAC-SHA256 Encrypted QR • NFC NDEF Ready",
                style = MaterialTheme.typography.labelSmall,
                color = palette.accentSecondary
            )
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(onClick = onCopy, modifier = Modifier.testTag("copy_pairing_code_button")) {
                Icon(Icons.Filled.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Copy")
            }
            TextButton(onClick = onRevoke, modifier = Modifier.testTag("revoke_pairing_code_button")) {
                Icon(Icons.Filled.DeleteOutline, contentDescription = null, tint = StatusError, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Revoke", color = StatusError)
            }
        }
    }
}

@Composable
private fun PermissionStatusCard(
    model: PermissionCardModel,
    onAction: () -> Unit,
    onOpenSettings: () -> Unit,
    onShowInfo: (FeatureInfoSpec) -> Unit
) {
    val isGranted = model.state == PermissionState.GRANTED
    val (label, color) = when (model.state) {
        PermissionState.GRANTED -> "GRANTED" to StatusSuccess
        PermissionState.DENIED -> "DENIED" to StatusError
        PermissionState.OPTIONAL_NOT_NEEDED -> "OPTIONAL" to StatusInfo
        PermissionState.SYSTEM_PROMPT_PER_SESSION -> "PER SESSION" to StatusWarning
    }
    val checkScale by animateFloatAsState(
        targetValue = if (isGranted) 1f else 0.7f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "permission_check_scale"
    )

    LiquidGlassCard(
        contentPadding = 14.dp,
        highlighted = isGranted,
        accentOverride = if (isGranted) StatusSuccess else null
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(model.title, style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(4.dp))
                GlassStatusPill(text = label, color = color, pulsing = isGranted)
            }
            DropletInfoButton(featureSpec = model.infoSpec, onShowInfo = onShowInfo, tint = color)
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = model.description,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (isGranted) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 8.dp)) {
                    Icon(
                        imageVector = Icons.Filled.CheckCircle,
                        contentDescription = null,
                        tint = StatusSuccess,
                        modifier = Modifier
                            .size(18.dp)
                            .scale(checkScale)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(model.actionLabel, style = MaterialTheme.typography.labelMedium, color = StatusSuccess)
                }
            } else {
                OutlinedButton(
                    onClick = onAction,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.testTag("perm_action_${model.id}")
                ) {
                    Text(model.actionLabel, style = MaterialTheme.typography.labelMedium)
                }
            }
            if (model.state == PermissionState.DENIED) {
                TextButton(onClick = onOpenSettings) {
                    Text("App Settings", style = MaterialTheme.typography.labelSmall)
                }
            }
        }
    }
}

@Composable
fun MetricMiniTile(label: String, value: String, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(Color.White.copy(alpha = 0.05f))
            .padding(vertical = 8.dp, horizontal = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.labelLarge, color = LocalGlassPalette.current.accent)
    }
}

@Composable
fun InfoKeyVal(key: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(key, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurface)
    }
}

fun copyToClipboard(context: Context, label: String, value: String) {
    val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
    cb.setPrimaryClip(ClipData.newPlainText(label, value))
}
