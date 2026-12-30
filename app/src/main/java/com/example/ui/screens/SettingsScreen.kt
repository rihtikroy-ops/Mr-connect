package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.BatteryChargingFull
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Devices
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.HelpOutline
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.example.R
import com.example.auth.onGoogleSignInClicked
import com.example.core.AppMetadata
import com.example.core.FeatureInfoCatalog
import com.example.core.FeatureInfoSpec
import com.example.core.LauncherIconHelper
import com.example.core.PermissionInspector
import com.example.data.model.LauncherIconPreset
import com.example.data.model.StreamQualityPreset
import com.example.widget.MrConnectClockWidgetProvider
import com.example.ui.CloudUiState
import com.example.ui.MrConnectViewModel
import com.example.ui.components.DropletInfoButton
import com.example.ui.components.GlassStatusPill
import com.example.ui.components.LiquidGlassCard
import com.example.ui.components.MatrixGlyphStyle
import com.example.ui.theme.AnimationMode
import com.example.ui.theme.LocalGlassPalette
import com.example.ui.theme.StatusError
import com.example.ui.theme.StatusSuccess
import com.example.ui.theme.StatusWarning
import com.example.ui.theme.ThemePreset
import com.google.firebase.Firebase
import com.google.firebase.auth.auth

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    viewModel: MrConnectViewModel,
    onOpenGuide: () -> Unit,
    onOpenDiagnostics: () -> Unit,
    onSignOutConfirmed: () -> Unit,
    onShowInfo: (FeatureInfoSpec) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val palette = LocalGlassPalette.current
    val prefs by viewModel.preferences.collectAsStateWithLifecycle()
    val devicesState by viewModel.devicesState.collectAsStateWithLifecycle()
    val diagEvents by viewModel.diagnosticEvents.collectAsStateWithLifecycle()
    val hasPinConfigured by viewModel.hasPinConfigured.collectAsStateWithLifecycle()
    val user = Firebase.auth.currentUser
    val credentialManager = remember(context) { CredentialManager.create(context) }

    var showSignOutDialog by remember { mutableStateOf(false) }
    var deviceIdToRemove by remember { mutableStateOf<Pair<String, String>?>(null) }
    var showRenameDialog by remember { mutableStateOf(false) }
    var renameInput by remember { mutableStateOf("") }
    var showPinDialog by remember { mutableStateOf(false) }
    var pinInput by remember { mutableStateOf("") }
    var showTurnDialog by remember { mutableStateOf(false) }
    var turnUrlInput by remember(prefs.turnUrl) { mutableStateOf(prefs.turnUrl) }
    var turnUserInput by remember(prefs.turnUsername) { mutableStateOf(prefs.turnUsername) }
    var turnPassInput by remember { mutableStateOf("") }
    var showAboutDetails by remember { mutableStateOf(false) }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri != null) {
            viewModel.setCustomBadgeUri(uri.toString())
            viewModel.showBanner("In-app badge preview updated (launcher icon unchanged).", false)
        }
    }

    val devices = (devicesState as? CloudUiState.Success)?.data.orEmpty()
    val ignoringBattery = remember { PermissionInspector.isIgnoringBatteryOptimizations(context) }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 1. Google Account Section
        item {
            LiquidGlassCard(highlighted = true) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Outlined.AccountCircle, contentDescription = null, tint = palette.accent)
                        Spacer(Modifier.width(8.dp))
                        Text("Google Account", style = MaterialTheme.typography.titleMedium)
                    }
                    DropletInfoButton(featureSpec = FeatureInfoCatalog.googleAuth, onShowInfo = onShowInfo)
                }
                Spacer(Modifier.height(10.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    val photoUrl = user?.photoUrl
                    if (photoUrl != null) {
                        AsyncImage(
                            model = photoUrl,
                            contentDescription = "Authenticated Google account avatar",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(54.dp)
                                .clip(CircleShape)
                                .border(1.5.dp, palette.accent.copy(alpha = 0.7f), CircleShape)
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .size(54.dp)
                                .clip(CircleShape)
                                .background(palette.accent.copy(alpha = 0.16f))
                                .border(1.5.dp, palette.accent.copy(alpha = 0.6f), CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = (user?.displayName?.firstOrNull() ?: user?.email?.firstOrNull() ?: 'M').uppercase(),
                                style = MaterialTheme.typography.titleLarge,
                                color = palette.accent
                            )
                        }
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(user?.displayName ?: "MR Connect Owner", style = MaterialTheme.typography.titleMedium)
                        Text(user?.email ?: "No email exposed", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.height(4.dp))
                        GlassStatusPill(
                            text = if (user != null) "OAUTH 2.0 ACTIVE" else "REAUTH NEEDED",
                            color = if (user != null) StatusSuccess else StatusWarning,
                            pulsing = user != null
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = {
                            onGoogleSignInClicked(
                                context = context,
                                credentialManager = credentialManager,
                                onAuthSuccess = {
                                    viewModel.showBanner("Google session refreshed.", false)
                                    viewModel.refreshDeviceRegistration()
                                },
                                onAuthError = { viewModel.showBanner(it, true) },
                                scope = scope
                            )
                        },
                        modifier = Modifier.weight(1f).testTag("reauth_button"),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text("Reauthenticate", style = MaterialTheme.typography.labelMedium)
                    }
                    OutlinedButton(
                        onClick = { showSignOutDialog = true },
                        modifier = Modifier.weight(1f).testTag("sign_out_button"),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ExitToApp, contentDescription = null, tint = StatusError, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Disconnect", color = StatusError, style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }

        // 1b. Complete Setup Guide & Step-by-Step Notes
        item {
            LiquidGlassCard(
                highlighted = true,
                accentOverride = StatusSuccess,
                modifier = Modifier
                    .clickable(onClick = onOpenGuide)
                    .testTag("open_guide_card")
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Outlined.HelpOutline, contentDescription = null, tint = StatusSuccess, modifier = Modifier.size(26.dp))
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Text("Complete Setup Guide & Notes", style = MaterialTheme.typography.titleMedium, color = StatusSuccess)
                            Text(
                                "Host Endpoint info • Different Network (Cloud Relay) • Step-by-step Hinglish manual",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "Open setup guide", tint = StatusSuccess)
                }
            }
        }

        // 2. Diagnostics & High-Thinking AI Analyzer Entry
        item {
            LiquidGlassCard(
                modifier = Modifier
                    .clickable(onClick = onOpenDiagnostics)
                    .testTag("open_diagnostics_card")
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Outlined.BugReport, contentDescription = null, tint = palette.accent, modifier = Modifier.size(26.dp))
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Text("Diagnostics & Deep AI Audit", style = MaterialTheme.typography.titleMedium)
                            Text(
                                "${diagEvents.size} events (24h rolling) • Gemini high-thinking analysis",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        DropletInfoButton(featureSpec = FeatureInfoCatalog.aiAudit, onShowInfo = onShowInfo)
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = palette.accent)
                    }
                }
            }
        }

        // 3. Connected Devices Management
        item {
            LiquidGlassCard {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Outlined.Devices, contentDescription = null, tint = palette.accentSecondary)
                    Text("Connected Devices (${devices.size})", style = MaterialTheme.typography.titleMedium)
                }
                Spacer(Modifier.height(8.dp))
                if (devices.isEmpty()) {
                    Text("No devices synced yet.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    devices.forEach { d ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = Color.White.copy(alpha = 0.04f),
                            border = BorderStroke(0.6.dp, palette.accent.copy(alpha = 0.2f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = if (d.id == viewModel.localDeviceId) "${d.deviceName} (This Device)" else d.deviceName,
                                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium)
                                    )
                                    Text("${d.androidVersion} • ${d.status}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                if (d.id != viewModel.localDeviceId) {
                                    IconButton(
                                        onClick = { deviceIdToRemove = d.id to d.deviceName },
                                        modifier = Modifier.testTag("remove_device_${d.id}")
                                    ) {
                                        Icon(Icons.Outlined.DeleteOutline, contentDescription = "Remove device", tint = StatusError)
                                    }
                                } else {
                                    IconButton(
                                        onClick = {
                                            renameInput = viewModel.localDeviceName
                                            showRenameDialog = true
                                        },
                                        modifier = Modifier.testTag("rename_this_device_button")
                                    ) {
                                        Icon(Icons.Outlined.Edit, contentDescription = "Rename this device", tint = palette.accent)
                                    }
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(6.dp))
                TextButton(
                    onClick = { viewModel.cleanupOldCloudHistory() },
                    modifier = Modifier.testTag("settings_prune_history_button")
                ) {
                    Text("Clean Up Old Ended Sessions & Codes", style = MaterialTheme.typography.labelSmall)
                }
            }
        }

        // 4. Streaming Quality & Screen-Sharing Settings
        item {
            LiquidGlassCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.Tune, contentDescription = null, tint = palette.accent)
                        Spacer(Modifier.width(8.dp))
                        Text("Streaming Quality", style = MaterialTheme.typography.titleMedium)
                    }
                    DropletInfoButton(featureSpec = FeatureInfoCatalog.signalingTransport, onShowInfo = onShowInfo)
                }
                Spacer(Modifier.height(8.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StreamQualityPreset.entries.forEach { preset ->
                        FilterChip(
                            selected = prefs.qualityPreset == preset,
                            onClick = { viewModel.setQualityPreset(preset) },
                            label = { Text(preset.shortLabel, style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text("Target Frame Rate", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(15, 24, 30, 60).forEach { fps ->
                        FilterChip(
                            selected = prefs.targetFps == fps,
                            onClick = { viewModel.setTargetFps(fps) },
                            label = { Text("$fps FPS", style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                }
                SettingToggleRow("Auto-Reconnect", "Exponential backoff retry after LAN Turbo drops", prefs.autoReconnect) {
                    viewModel.setAutoReconnect(it)
                }
                SettingToggleRow("Audio Sharing (Optional)", "Requests microphone access on Give Access (LAN MRC2)", prefs.audioSharingEnabled) {
                    viewModel.setAudioSharingEnabled(it)
                }
                SettingToggleRow("Session Notifications", "Show optional status alerts (OS foreground bar stays mandatory)", prefs.notificationsEnabled) {
                    viewModel.setNotificationsEnabled(it)
                }
                SettingToggleRow("Strict Pairing-Only Mode", "Require explicit 6-digit pairing before viewer auto-attaches", prefs.strictPairingOnly) {
                    viewModel.setStrictPairingOnly(it)
                }
                SettingToggleRow("Live Diagnostics Overlay", "Show RTT, FPS, and resolution on viewer", prefs.diagnosticsOverlay) {
                    viewModel.setDiagnosticsOverlay(it)
                }
                SettingToggleRow("Hardware H.264 Codec (MediaCodec)", "Low-data 60fps AVC encoding on LAN (falls back to JPEG if unsupported)", prefs.hardwareCodecEnabled) {
                    viewModel.setHardwareCodecEnabled(it)
                }
                SettingToggleRow("Adaptive Bitrate (ABR) Auto-Scaler", "Automatically scales resolution, FPS, and bitrate when network shifts", prefs.adaptiveBitrateEnabled) {
                    viewModel.setAdaptiveBitrateEnabled(it)
                }
                Spacer(Modifier.height(8.dp))
                val webRtcDiag by viewModel.webRtcDiagnostics.collectAsStateWithLifecycle()
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = { viewModel.probeStunConnectivity() },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f).testTag("probe_stun_button")
                    ) {
                        Text("Probe STUN NAT", style = MaterialTheme.typography.labelSmall)
                    }
                    OutlinedButton(
                        onClick = { showTurnDialog = true },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f).testTag("configure_turn_button")
                    ) {
                        Text(
                            if (prefs.turnUrl.isBlank()) "Configure TURN" else "TURN Ready",
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                }
                webRtcDiag.publicMappedEndpoint?.let { mapped ->
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "STUN Reflexive Endpoint: $mapped • ICE: ${webRtcDiag.iceConnectionState}",
                        style = MaterialTheme.typography.labelSmall,
                        color = StatusSuccess
                    )
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "Transport note: Cross-network live video uses Cloud Relay + libwebrtc SDP/ICE/STUN/TURN negotiation. Direct LAN Turbo uses AES-256-GCM (MRC2) with Hardware H.264 & JPEG fallback.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // 5. Appearance, Theme & Matrix Animation
        item {
            LiquidGlassCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.Palette, contentDescription = null, tint = palette.accentSecondary)
                        Spacer(Modifier.width(8.dp))
                        Text("Appearance & Matrix Rain", style = MaterialTheme.typography.titleMedium)
                    }
                    DropletInfoButton(featureSpec = FeatureInfoCatalog.matrixAnimation, onShowInfo = onShowInfo)
                }
                Spacer(Modifier.height(8.dp))
                Text("Theme Preset", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ThemePreset.entries.forEach { preset ->
                        FilterChip(
                            selected = prefs.themePreset == preset,
                            onClick = { viewModel.setThemePreset(preset) },
                            label = { Text(preset.label, style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                }
                SettingToggleRow("Matrix Background Rain", "Pauses automatically when app is backgrounded", prefs.matrixRainEnabled) {
                    viewModel.setMatrixRainEnabled(it)
                }
                SettingToggleRow("3D Gyroscope Liquid Parallax", "Subtle 3D glass tilt & light refraction via motion sensor", prefs.gyroParallaxEnabled) {
                    viewModel.setGyroParallaxEnabled(it)
                }
                SettingToggleRow(
                    title = "AGSL GPU Fluid Glass Shaders",
                    subtitle = if (com.example.ui.components.FluidGlassShaderSpec.isAgslSupported()) {
                        "Android 13+ GPU RuntimeShader fluid waves & liquid caustics active"
                    } else {
                        "Uses GPU gradient fallback on Android < 13"
                    },
                    checked = prefs.agslShadersEnabled
                ) {
                    viewModel.setAgslShadersEnabled(it)
                }
                SettingToggleRow(
                    title = "Sync Haptic Pulse Waveforms",
                    subtitle = "Distinct tactile pulses on pairing verify, stream lock, laser & alerts",
                    checked = prefs.hapticsEnabled
                ) {
                    viewModel.setHapticsEnabled(it)
                }
                Spacer(Modifier.height(6.dp))
                Text("Animation Performance", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AnimationMode.entries.forEach { mode ->
                        FilterChip(
                            selected = prefs.animationMode == mode,
                            onClick = { viewModel.setAnimationMode(mode) },
                            label = { Text(mode.label, style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text("Matrix Glyph Set", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MatrixGlyphStyle.entries.forEach { style ->
                        FilterChip(
                            selected = prefs.matrixGlyphStyle == style,
                            onClick = { viewModel.setMatrixGlyphStyle(style) },
                            label = { Text(style.label, style = MaterialTheme.typography.labelSmall) },
                            modifier = Modifier.testTag("matrix_glyph_${style.name}")
                        )
                    }
                }
                Spacer(Modifier.height(6.dp))
                val speedLabel = String.format(java.util.Locale.US, "%.1fx", prefs.matrixSpeedMultiplier)
                Text("Rain Fall Speed ($speedLabel)", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Slider(
                    value = prefs.matrixSpeedMultiplier,
                    onValueChange = { viewModel.setMatrixSpeedMultiplier(it) },
                    valueRange = 0.5f..2.0f,
                    colors = SliderDefaults.colors(
                        thumbColor = palette.accent,
                        activeTrackColor = palette.accent
                    ),
                    modifier = Modifier.testTag("matrix_speed_slider")
                )
                val densityLabel = String.format(java.util.Locale.US, "%.1fx", prefs.matrixDensityMultiplier)
                Text("Column Density ($densityLabel)", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Slider(
                    value = prefs.matrixDensityMultiplier,
                    onValueChange = { viewModel.setMatrixDensityMultiplier(it) },
                    valueRange = 0.5f..1.5f,
                    colors = SliderDefaults.colors(
                        thumbColor = palette.accentSecondary,
                        activeTrackColor = palette.accentSecondary
                    ),
                    modifier = Modifier.testTag("matrix_density_slider")
                )
            }
        }

        // 6. Icon & Profile Badge Studio
        item {
            LiquidGlassCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Outlined.PhotoLibrary, contentDescription = null, tint = palette.accent)
                        Spacer(Modifier.width(8.dp))
                        Text("Icon & Badge Studio", style = MaterialTheme.typography.titleMedium)
                    }
                    DropletInfoButton(featureSpec = FeatureInfoCatalog.iconStudio, onShowInfo = onShowInfo)
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "Android allows switching between compiled launcher icon presets (via activity-alias) or pinning shortcuts. Picking a gallery image changes only your in-app badge preview.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Box(
                        modifier = Modifier
                            .size(56.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .border(1.5.dp, palette.accent.copy(alpha = 0.7f), RoundedCornerShape(16.dp))
                    ) {
                        if (!prefs.customBadgeUri.isNullOrBlank()) {
                            AsyncImage(
                                model = prefs.customBadgeUri,
                                contentDescription = "Custom in-app badge preview",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            Image(
                                painter = painterResource(R.drawable.mr_connect_icon_fg_1798559241204),
                                contentDescription = "MR Connect adaptive icon preview",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        OutlinedButton(
                            onClick = {
                                photoPickerLauncher.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            },
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.testTag("pick_icon_preview_button")
                        ) {
                            Text("Preview Custom Image", style = MaterialTheme.typography.labelSmall)
                        }
                        if (!prefs.customBadgeUri.isNullOrBlank()) {
                            TextButton(onClick = { viewModel.setCustomBadgeUri(null) }) {
                                Text("Reset Badge Preview", style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                Text("Launcher Icon Preset (activity-alias)", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    LauncherIconPreset.entries.forEach { preset ->
                        FilterChip(
                            selected = prefs.launcherIconPreset == preset,
                            onClick = {
                                viewModel.setLauncherIconPreset(preset)
                                LauncherIconHelper.applyLauncherPreset(context, preset)
                                    .onSuccess {
                                        viewModel.showBanner("Launcher icon switched to ${preset.label}. Some launchers take a few seconds to refresh.", false)
                                    }
                                    .onFailure {
                                        viewModel.showBanner("Launcher icon switch failed: ${it.localizedMessage}", true)
                                    }
                            },
                            label = { Text(preset.label, style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(
                        onClick = {
                            val ok = LauncherIconHelper.requestPinnedShortcut(context, "MR Connect")
                            viewModel.showBanner(
                                if (ok) "Pinned shortcut requested on your home screen."
                                else "Your launcher does not support pinned shortcuts.",
                                !ok
                            )
                        },
                        modifier = Modifier.testTag("pin_shortcut_button")
                    ) {
                        Text("Quick Shortcut", style = MaterialTheme.typography.labelSmall)
                    }
                    TextButton(
                        onClick = {
                            val ok = MrConnectClockWidgetProvider.requestPinClockWidget(context)
                            viewModel.showBanner(
                                if (ok) "Live clock widget pin request sent to your launcher."
                                else "Add 'MR Connect Live Clock' from your home-screen Widgets menu.",
                                !ok
                            )
                        },
                        modifier = Modifier.testTag("pin_clock_widget_button")
                    ) {
                        Text("Pin Live Clock Widget", style = MaterialTheme.typography.labelSmall, color = palette.accent)
                    }
                }
            }
        }

        // 7. Battery Optimization & Privacy/Security
        item {
            LiquidGlassCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.BatteryChargingFull, contentDescription = null, tint = StatusWarning)
                        Spacer(Modifier.width(8.dp))
                        Text("Battery Optimization", style = MaterialTheme.typography.titleMedium)
                    }
                    DropletInfoButton(featureSpec = FeatureInfoCatalog.batteryOptimization, onShowInfo = onShowInfo)
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    text = if (ignoringBattery) "Unrestricted battery mode active — active sharing is less likely to be paused."
                    else "Standard battery optimization is active. Adjust if Android pauses screen sharing unexpectedly.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(8.dp))
                OutlinedButton(
                    onClick = { PermissionInspector.openBatterySettings(context) },
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text("Open Battery Settings", style = MaterialTheme.typography.labelMedium)
                }
            }
        }

        item {
            LiquidGlassCard {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Outlined.Security, contentDescription = null, tint = palette.accent)
                    Text("Privacy & Security", style = MaterialTheme.typography.titleMedium)
                }
                Spacer(Modifier.height(6.dp))
                InfoKeyVal("Password Storage", "None (OAuth 2.0 only)")
                InfoKeyVal("Token Vault", if (viewModel.keystoreActive) "Android Keystore AES-256" else "Session Memory")
                InfoKeyVal("Pairing Security", "6-digit • 5m TTL • Rate-limited")
                InfoKeyVal("LAN Stream Encryption", "MRC2 AES-256-GCM + Replay Guard")
                InfoKeyVal("Database Isolation", "Strict per-UID Firestore rules")
                InfoKeyVal("Secret Redaction", "Active on logs & AI audits")
                InfoKeyVal("App PIN Lock", if (hasPinConfigured && prefs.appLockEnabled) "Enabled (Salted SHA-256)" else "Off")
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = {
                            pinInput = ""
                            showPinDialog = true
                        },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f).testTag("configure_pin_button")
                    ) {
                        Icon(Icons.Outlined.Lock, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (hasPinConfigured) "Change / Disable PIN" else "Set App PIN Lock", style = MaterialTheme.typography.labelSmall)
                    }
                    if (hasPinConfigured && prefs.appLockEnabled) {
                        OutlinedButton(
                            onClick = { viewModel.lockAppNow() },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.testTag("lock_now_button")
                        ) {
                            Text("Lock Now", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }
        }

        // 8. Professional About Section
        item {
            LiquidGlassCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.Info, contentDescription = null, tint = palette.accent)
                        Spacer(Modifier.width(8.dp))
                        Text("About MR Connect", style = MaterialTheme.typography.titleMedium)
                    }
                    TextButton(
                        onClick = { showAboutDetails = !showAboutDetails },
                        modifier = Modifier.testTag("toggle_about_details_button")
                    ) {
                        Text(if (showAboutDetails) "Hide Details" else "Full Specs", style = MaterialTheme.typography.labelSmall)
                    }
                }
                Spacer(Modifier.height(6.dp))
                InfoKeyVal("Application", "${AppMetadata.APP_NAME} v${AppMetadata.versionName} (${AppMetadata.versionCode})")
                InfoKeyVal("Developer", AppMetadata.DEVELOPER_NAME)
                InfoKeyVal("Email", AppMetadata.DEVELOPER_EMAIL)
                InfoKeyVal("Contact", AppMetadata.DEVELOPER_CONTACT)
                InfoKeyVal("Build Date", AppMetadata.BUILD_DATE)
                InfoKeyVal("Android SDK", AppMetadata.androidSdkLabel)
                InfoKeyVal("Kotlin", AppMetadata.KOTLIN_VERSION)
                InfoKeyVal("Architecture", AppMetadata.ARCHITECTURE)
                InfoKeyVal("Repository", AppMetadata.REPO_NAME)

                if (showAboutDetails) {
                    Spacer(Modifier.height(10.dp))
                    Text("How It Was Built & Working Mechanisms", style = MaterialTheme.typography.labelMedium, color = palette.accent)
                    AppMetadata.architectureBreakdown.forEach {
                        Text("• ${it.component}: ${it.mechanism}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Spacer(Modifier.height(8.dp))
                    Text("Installed Features", style = MaterialTheme.typography.labelMedium, color = palette.accent)
                    AppMetadata.installedFeatures.forEach {
                        Text("• $it", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Spacer(Modifier.height(8.dp))
                    Text("Permissions & Purposes", style = MaterialTheme.typography.labelMedium, color = palette.accent)
                    AppMetadata.permissionsCatalog.forEach {
                        Text("• ${it.name}: ${it.purpose}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Spacer(Modifier.height(8.dp))
                    Text("Libraries & Licenses", style = MaterialTheme.typography.labelMedium, color = palette.accent)
                    AppMetadata.libraries.forEach {
                        Text("• ${it.name} (${it.license}) — ${it.purpose}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Spacer(Modifier.height(8.dp))
                    Text("Changelog", style = MaterialTheme.typography.labelMedium, color = palette.accent)
                    AppMetadata.changelog.forEach {
                        Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }

    if (showSignOutDialog) {
        AlertDialog(
            onDismissRequest = { showSignOutDialog = false },
            containerColor = Color(0xFF0A1410),
            title = { Text("Disconnect Google Account?") },
            text = { Text("Active pairing sessions and real-time listeners on this device will be stopped immediately. You can sign back in anytime.") },
            confirmButton = {
                Button(
                    onClick = {
                        showSignOutDialog = false
                        onSignOutConfirmed()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = StatusError),
                    modifier = Modifier.testTag("confirm_sign_out_button")
                ) {
                    Text("Disconnect")
                }
            },
            dismissButton = {
                TextButton(onClick = { showSignOutDialog = false }) { Text("Cancel") }
            }
        )
    }

    deviceIdToRemove?.let { (id, name) ->
        AlertDialog(
            onDismissRequest = { deviceIdToRemove = null },
            containerColor = Color(0xFF0A1410),
            title = { Text("Remove Paired Device?") },
            text = { Text("Remove '$name' from your MR Connect device list?") },
            confirmButton = {
                Button(
                    onClick = {
                        deviceIdToRemove = null
                        viewModel.removePairedDevice(id)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = StatusError)
                ) { Text("Remove") }
            },
            dismissButton = {
                TextButton(onClick = { deviceIdToRemove = null }) { Text("Cancel") }
            }
        )
    }

    if (showRenameDialog) {
        AlertDialog(
            onDismissRequest = { showRenameDialog = false },
            containerColor = Color(0xFF0A1410),
            title = { Text("Rename This Device") },
            text = {
                OutlinedTextField(
                    value = renameInput,
                    onValueChange = { renameInput = it.take(80) },
                    label = { Text("Friendly Device Name") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth().testTag("rename_device_input")
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.renameLocalDevice(renameInput)
                        showRenameDialog = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = palette.accent, contentColor = Color.Black)
                ) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { showRenameDialog = false }) { Text("Cancel") }
            }
        )
    }

    if (showPinDialog) {
        AlertDialog(
            onDismissRequest = { showPinDialog = false },
            containerColor = Color(0xFF0A1410),
            title = { Text(if (hasPinConfigured) "Manage App PIN Lock" else "Set App PIN Lock") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Enter a 4–6 digit PIN to lock MR Connect on launch. Stored as a salted SHA-256 hash inside Android Keystore.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = pinInput,
                        onValueChange = { raw -> pinInput = raw.filter { it.isDigit() }.take(6) },
                        label = { Text("4–6 Digit PIN") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth().testTag("setup_pin_input")
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (viewModel.setAppPin(pinInput)) {
                            showPinDialog = false
                        }
                    },
                    enabled = pinInput.length >= 4,
                    colors = ButtonDefaults.buttonColors(containerColor = palette.accent, contentColor = Color.Black)
                ) { Text("Save PIN") }
            },
            dismissButton = {
                Row {
                    if (hasPinConfigured) {
                        TextButton(
                            onClick = {
                                viewModel.clearAppPin()
                                showPinDialog = false
                            }
                        ) { Text("Disable PIN", color = StatusError) }
                    }
                    TextButton(onClick = { showPinDialog = false }) { Text("Cancel") }
                }
            }
        )
    }

    if (showTurnDialog) {
        AlertDialog(
            onDismissRequest = { showTurnDialog = false },
            containerColor = Color(0xFF0A1410),
            title = { Text("Configure WebRTC TURN Relay") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Optional: Enter your own coturn/metered TURN server for direct WebRTC NAT relay. Password is stored encrypted inside Android Keystore.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = turnUrlInput,
                        onValueChange = { turnUrlInput = it.take(240) },
                        label = { Text("TURN URI (e.g. turn:host:3478)") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth().testTag("turn_url_input")
                    )
                    OutlinedTextField(
                        value = turnUserInput,
                        onValueChange = { turnUserInput = it.take(120) },
                        label = { Text("TURN Username") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth().testTag("turn_user_input")
                    )
                    OutlinedTextField(
                        value = turnPassInput,
                        onValueChange = { turnPassInput = it.take(120) },
                        label = { Text("TURN Credential (optional update)") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth().testTag("turn_pass_input")
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.saveTurnServerConfig(turnUrlInput, turnUserInput, turnPassInput)
                        turnPassInput = ""
                        showTurnDialog = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = palette.accent, contentColor = Color.Black)
                ) { Text("Save TURN") }
            },
            dismissButton = {
                Row {
                    if (prefs.turnUrl.isNotBlank()) {
                        TextButton(
                            onClick = {
                                viewModel.saveTurnServerConfig("", "", "")
                                turnUrlInput = ""
                                turnUserInput = ""
                                turnPassInput = ""
                                showTurnDialog = false
                            }
                        ) { Text("Clear", color = StatusError) }
                    }
                    TextButton(onClick = { showTurnDialog = false }) { Text("Cancel") }
                }
            }
        )
    }
}

@Composable
private fun SettingToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
            Text(title, style = MaterialTheme.typography.bodyMedium)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
