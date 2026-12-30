package com.example

import android.Manifest
import android.app.Activity
import android.app.PendingIntent
import android.content.Intent
import android.content.IntentFilter
import android.media.projection.MediaProjectionManager
import android.nfc.NfcAdapter
import android.os.Build
import android.os.Bundle
import android.view.View
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Phonelink
import androidx.compose.material.icons.filled.ScreenShare
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.HelpOutline
import androidx.compose.material.icons.outlined.Phonelink
import androidx.compose.material.icons.outlined.ScreenShare
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.credentials.CredentialManager
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.auth.signOutSafely
import com.example.core.EncryptedHandshakeCodec
import com.example.core.FeatureInfoSpec
import com.example.core.SecureTokenStore
import com.example.core.configureAppCheck
import com.example.data.local.DiagnosticDatabase
import com.example.data.local.DiagnosticRepository
import com.example.data.local.PreferencesRepository
import com.example.data.remote.MrConnectRepository
import com.example.streaming.ScreenShareForegroundService
import com.example.ui.MrConnectViewModel
import com.example.ui.components.GlassStatusPill
import com.example.ui.components.LiquidInfoOverlay
import com.example.ui.components.LocalAgslShadersEnabled
import com.example.ui.components.LocalParallaxTilt
import com.example.ui.components.MatrixRainBackground
import com.example.ui.components.rememberParallaxTilt
import com.example.ui.screens.AppLockScreen
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.DiagnosticsScreen
import com.example.ui.screens.GiveAccessScreen
import com.example.ui.screens.GuideScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.TakeAccessScreen
import com.example.ui.theme.AnimationMode
import com.example.ui.theme.LocalGlassPalette
import com.example.ui.theme.MyApplicationTheme
import com.example.ui.theme.StatusError
import com.example.ui.theme.StatusSuccess
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class MainTab(
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
) {
    GIVE_ACCESS("Give Access", Icons.Filled.ScreenShare, Icons.Outlined.ScreenShare, "tab_give_access"),
    TAKE_ACCESS("Take Access", Icons.Filled.Phonelink, Icons.Outlined.Phonelink, "tab_take_access"),
    SETTINGS("Settings", Icons.Filled.Settings, Icons.Outlined.Settings, "tab_settings")
}

class MainActivity : ComponentActivity() {
    private val pendingNfcPayload = MutableStateFlow<String?>(null)
    private var nfcAdapter: NfcAdapter? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // STEP 1: Configure Firebase App Check with launch intent BEFORE Compose UI or ViewModels
        configureAppCheck(this, intent)

        // Prevent Android 15+ Sensitive Content Protection from falsely blacking out
        // MR Connect's own non-password dashboard UI during screen sharing.
        applyNotSensitiveWindowHint()

        nfcAdapter = runCatching { NfcAdapter.getDefaultAdapter(this) }.getOrNull()
        EncryptedHandshakeCodec.extractPayloadFromNfcIntent(intent)?.let {
            pendingNfcPayload.value = it
        }

        enableEdgeToEdge()
        setContent {
            val prefsRepo = remember { PreferencesRepository(applicationContext) }
            val prefs by prefsRepo.preferences.collectAsStateWithLifecycle(
                initialValue = com.example.data.local.LocalAppPreferences()
            )
            MyApplicationTheme(themePreset = prefs.themePreset) {
                MrConnectRoot(
                    pendingNfcPayload = pendingNfcPayload.asStateFlow(),
                    onConsumeNfcPayload = { pendingNfcPayload.value = null }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        EncryptedHandshakeCodec.extractPayloadFromNfcIntent(intent)?.let { payload ->
            pendingNfcPayload.value = payload
        }
    }

    override fun onResume() {
        super.onResume()
        applyNotSensitiveWindowHint()
        enableNfcForegroundDispatch()
    }

    override fun onPause() {
        disableNfcForegroundDispatch()
        super.onPause()
    }

    private fun enableNfcForegroundDispatch() {
        val adapter = nfcAdapter ?: return
        runCatching {
            if (!adapter.isEnabled) return
            val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
            } else {
                PendingIntent.FLAG_UPDATE_CURRENT
            }
            val pendingIntent = PendingIntent.getActivity(
                this,
                0,
                Intent(this, javaClass).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
                flags
            )
            val ndefFilter = IntentFilter(NfcAdapter.ACTION_NDEF_DISCOVERED).apply {
                addDataType(EncryptedHandshakeCodec.MIME_TYPE)
            }
            adapter.enableForegroundDispatch(this, pendingIntent, arrayOf(ndefFilter), null)
        }
    }

    private fun disableNfcForegroundDispatch() {
        val adapter = nfcAdapter ?: return
        runCatching { adapter.disableForegroundDispatch(this) }
    }

    private fun applyNotSensitiveWindowHint() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM) {
            window.decorView.setContentSensitivity(View.CONTENT_SENSITIVITY_NOT_SENSITIVE)
        }
    }
}

@Composable
private fun MrConnectRoot(
    pendingNfcPayload: StateFlow<String?>,
    onConsumeNfcPayload: () -> Unit
) {
    var currentUser by remember { mutableStateOf(Firebase.auth.currentUser) }
    var holdingForVerification by remember { mutableStateOf(false) }

    DisposableEffect(Unit) {
        val listener = FirebaseAuth.AuthStateListener { auth ->
            currentUser = auth.currentUser
            if (auth.currentUser == null) {
                holdingForVerification = false
            }
        }
        Firebase.auth.addAuthStateListener(listener)
        onDispose { Firebase.auth.removeAuthStateListener(listener) }
    }

    val user = currentUser
    if (user == null || holdingForVerification) {
        AuthScreen(
            verifiedUser = user,
            onSignInStarted = { holdingForVerification = true },
            onProceedToWorkspace = { holdingForVerification = false },
            onAuthSuccess = { currentUser = Firebase.auth.currentUser }
        )
    } else {
        key(user.uid) {
            AuthenticatedWorkspace(
                uid = user.uid,
                pendingNfcPayload = pendingNfcPayload,
                onConsumeNfcPayload = onConsumeNfcPayload
            )
        }
    }
}

@Composable
private fun AuthenticatedWorkspace(
    uid: String,
    pendingNfcPayload: StateFlow<String?>,
    onConsumeNfcPayload: () -> Unit
) {
    val context = LocalContext.current
    val appContext = context.applicationContext
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val viewModel: MrConnectViewModel = viewModel(
        key = uid,
        factory = viewModelFactory {
            initializer {
                val repo = MrConnectRepository(appContext)
                val diagRepo = DiagnosticRepository(DiagnosticDatabase.getInstance(appContext).diagnosticDao())
                val prefsRepo = PreferencesRepository(appContext)
                val tokenStore = SecureTokenStore(appContext)
                MrConnectViewModel(
                    appContext = appContext,
                    repository = repo,
                    diagnostics = diagRepo,
                    prefsRepo = prefsRepo,
                    tokenStore = tokenStore
                )
            }
        }
    )

    val prefs by viewModel.preferences.collectAsStateWithLifecycle()
    val hostShare by viewModel.hostShareState.collectAsStateWithLifecycle()
    val isAppLocked by viewModel.isAppLocked.collectAsStateWithLifecycle()
    val banner by viewModel.statusBanner.collectAsStateWithLifecycle()
    val palette = LocalGlassPalette.current

    var selectedTab by rememberSaveable { mutableStateOf(MainTab.GIVE_ACCESS) }
    var showDiagnostics by rememberSaveable { mutableStateOf(false) }
    var showGuide by rememberSaveable { mutableStateOf(false) }
    var activeInfoSpec by remember { mutableStateOf<FeatureInfoSpec?>(null) }

    val incomingNfc by pendingNfcPayload.collectAsStateWithLifecycle()
    LaunchedEffect(incomingNfc) {
        val payload = incomingNfc
        if (!payload.isNullOrBlank()) {
            selectedTab = MainTab.TAKE_ACCESS
            viewModel.acceptEncryptedHandshakePayload(payload, "NFC Tap")
            onConsumeNfcPayload()
        }
    }

    // Refresh real Android OS permission status on every ON_RESUME
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refreshPermissions()
                viewModel.logLocal("LIFECYCLE", "INFO", "App resumed.")
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // Official Android MediaProjection consent launcher
    val mediaProjectionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK && result.data != null) {
            val startIntent = ScreenShareForegroundService.createStartIntent(
                context = context,
                resultCode = result.resultCode,
                data = result.data!!,
                quality = prefs.qualityPreset,
                targetFps = prefs.targetFps,
                audioEnabled = prefs.audioSharingEnabled,
                hardwareCodecEnabled = prefs.hardwareCodecEnabled,
                adaptiveBitrateEnabled = prefs.adaptiveBitrateEnabled
            )
            ContextCompat.startForegroundService(context, startIntent)
            viewModel.logLocal("SCREEN_SHARE", "INFO", "User granted MediaProjection consent.")
            viewModel.showBanner("Screen sharing started — ongoing notification active.", false)
        } else {
            viewModel.logLocal("SCREEN_SHARE", "WARNING", "MediaProjection consent cancelled by user.")
            viewModel.showBanner("Screen sharing cancelled — no capture started.", true)
        }
    }

    // Runtime permission launcher (POST_NOTIFICATIONS, RECORD_AUDIO, BLUETOOTH_CONNECT)
    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        viewModel.refreshPermissions()
        viewModel.logLocal("PERMISSION", if (granted) "INFO" else "WARNING", "Runtime permission result: granted=$granted")
        viewModel.showBanner(
            if (granted) "Permission granted." else "Permission denied — you can enable it in App Settings.",
            !granted
        )
    }

    val startCaptureConsent: () -> Unit = {
        val projectionManager = context.getSystemService(MediaProjectionManager::class.java)
        if (projectionManager != null) {
            mediaProjectionLauncher.launch(projectionManager.createScreenCaptureIntent())
        } else {
            viewModel.showBanner("MediaProjection is unavailable on this device.", true)
        }
    }

    val stopCapture: () -> Unit = {
        context.startService(ScreenShareForegroundService.createStopIntent(context))
        viewModel.showBanner("Screen sharing stopped.", false)
    }

    val parallaxTilt = rememberParallaxTilt(
        enabled = prefs.gyroParallaxEnabled && prefs.animationMode != AnimationMode.OFF
    )

    CompositionLocalProvider(
        LocalParallaxTilt provides parallaxTilt,
        LocalAgslShadersEnabled provides (prefs.agslShadersEnabled && prefs.animationMode != AnimationMode.OFF)
    ) {
    Box(modifier = Modifier.fillMaxSize()) {
        MatrixRainBackground(
            enabled = prefs.matrixRainEnabled,
            animationMode = prefs.animationMode,
            glyphStyle = prefs.matrixGlyphStyle,
            speedMultiplier = prefs.matrixSpeedMultiplier,
            densityMultiplier = prefs.matrixDensityMultiplier,
            agslShadersEnabled = prefs.agslShadersEnabled
        )

        if (isAppLocked) {
            AppLockScreen(
                onVerifyPin = { pin -> viewModel.verifyAppPin(pin) }
            )
            return@Box
        }

        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val useRail = maxWidth >= 700.dp

            Scaffold(
                containerColor = Color.Transparent,
                contentWindowInsets = WindowInsets.safeDrawing,
                bottomBar = {
                    if (!useRail && !showDiagnostics && !showGuide) {
                        NavigationBar(
                            containerColor = palette.surfaceBottom.copy(alpha = 0.88f),
                            tonalElevation = 0.dp,
                            modifier = Modifier.border(
                                width = 0.8.dp,
                                color = palette.accent.copy(alpha = 0.25f)
                            )
                        ) {
                            MainTab.entries.forEach { tab ->
                                val selected = selectedTab == tab
                                NavigationBarItem(
                                    selected = selected,
                                    onClick = { selectedTab = tab },
                                    icon = {
                                        Icon(
                                            imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                            contentDescription = tab.label
                                        )
                                    },
                                    label = { Text(tab.label, style = MaterialTheme.typography.labelSmall) },
                                    colors = NavigationBarItemDefaults.colors(
                                        selectedIconColor = Color.Black,
                                        selectedTextColor = palette.accent,
                                        indicatorColor = palette.accent,
                                        unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                        unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                                    ),
                                    modifier = Modifier.testTag(tab.testTag)
                                )
                            }
                        }
                    }
                }
            ) { innerPadding ->
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                ) {
                    if (useRail && !showDiagnostics && !showGuide) {
                        NavigationRail(
                            containerColor = palette.surfaceBottom.copy(alpha = 0.82f),
                            modifier = Modifier.fillMaxHeight()
                        ) {
                            MainTab.entries.forEach { tab ->
                                val selected = selectedTab == tab
                                NavigationRailItem(
                                    selected = selected,
                                    onClick = { selectedTab = tab },
                                    icon = {
                                        Icon(
                                            imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                            contentDescription = tab.label
                                        )
                                    },
                                    label = { Text(tab.label, style = MaterialTheme.typography.labelSmall) },
                                    modifier = Modifier.testTag(tab.testTag)
                                )
                            }
                        }
                    }

                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .widthIn(max = 720.dp)
                            .weight(1f)
                    ) {
                        // Top Status Header
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column {
                                Text(
                                    text = "MR CONNECT",
                                    style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                                    color = palette.accent
                                )
                                Text(
                                    text = when {
                                        showGuide -> "Setup Guide & Notes"
                                        showDiagnostics -> "Diagnostics & Security Audit"
                                        else -> selectedTab.label
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                IconButton(
                                    onClick = {
                                        showDiagnostics = false
                                        showGuide = true
                                    },
                                    modifier = Modifier.testTag("top_bar_guide_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.HelpOutline,
                                        contentDescription = "Open Setup Guide and Notes",
                                        tint = palette.accent
                                    )
                                }
                                GlassStatusPill(
                                    text = if (hostShare.active) "LIVE" else "SECURE",
                                    color = if (hostShare.active) StatusError else StatusSuccess,
                                    pulsing = hostShare.active
                                )
                            }
                        }

                        // Dismissible Status Banner
                        AnimatedVisibility(visible = banner != null) {
                            banner?.let { (msg, isError) ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 4.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background((if (isError) StatusError else palette.accent).copy(alpha = 0.16f))
                                        .border(
                                            0.8.dp,
                                            (if (isError) StatusError else palette.accent).copy(alpha = 0.6f),
                                            RoundedCornerShape(12.dp)
                                        )
                                        .padding(start = 12.dp, top = 4.dp, bottom = 4.dp, end = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = msg,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.weight(1f)
                                    )
                                    IconButton(onClick = { viewModel.dismissBanner() }) {
                                        Icon(Icons.Filled.Close, contentDescription = "Dismiss", modifier = Modifier.size(18.dp))
                                    }
                                }
                            }
                        }

                        // Main Content Area
                        AnimatedContent(
                            targetState = when {
                                showGuide -> "GUIDE"
                                showDiagnostics -> "DIAGNOSTICS"
                                else -> selectedTab.name
                            },
                            transitionSpec = { fadeIn() togetherWith fadeOut() },
                            label = "screen_transition",
                            modifier = Modifier.weight(1f)
                        ) { route ->
                            when (route) {
                                "GUIDE" -> GuideScreen(
                                    onBack = { showGuide = false },
                                    onShowInfo = { activeInfoSpec = it }
                                )
                                "DIAGNOSTICS" -> DiagnosticsScreen(
                                    viewModel = viewModel,
                                    onBack = { showDiagnostics = false },
                                    onShowInfo = { activeInfoSpec = it }
                                )
                                MainTab.GIVE_ACCESS.name -> GiveAccessScreen(
                                    viewModel = viewModel,
                                    onRequestScreenShareConsent = startCaptureConsent,
                                    onStopScreenShare = stopCapture,
                                    onRequestPermission = { card ->
                                        when (card.id) {
                                            "notifications" -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                                permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                            }
                                            "microphone" -> permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                            "bluetooth" -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                                                permissionLauncher.launch(Manifest.permission.BLUETOOTH_CONNECT)
                                            }
                                            "media_picker" -> viewModel.showBanner("Photo Picker needs zero storage permissions — open Settings > Icon Studio.", false)
                                        }
                                    },
                                    onShowInfo = { activeInfoSpec = it }
                                )
                                MainTab.TAKE_ACCESS.name -> TakeAccessScreen(
                                    viewModel = viewModel,
                                    onShowInfo = { activeInfoSpec = it }
                                )
                                MainTab.SETTINGS.name -> SettingsScreen(
                                    viewModel = viewModel,
                                    onOpenGuide = { showGuide = true },
                                    onOpenDiagnostics = { showDiagnostics = true },
                                    onSignOutConfirmed = {
                                        if (hostShare.active) stopCapture()
                                        signOutSafely(
                                            credentialManager = credentialManager,
                                            scope = scope,
                                            onBeforeSignOut = { viewModel.prepareForSignOut() },
                                            onSignOutComplete = {}
                                        )
                                    },
                                    onShowInfo = { activeInfoSpec = it }
                                )
                            }
                        }
                    }
                }
            }
        }

        // Animated Liquid-Glass Information Panel Overlay
        LiquidInfoOverlay(
            spec = activeInfoSpec,
            onDismiss = { activeInfoSpec = null }
        )
    }
    }
}
