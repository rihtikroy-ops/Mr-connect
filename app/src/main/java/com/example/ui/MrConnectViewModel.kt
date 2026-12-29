package com.example.ui

import android.app.Application
import android.content.Context
import android.graphics.BitmapFactory
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.Build
import android.util.Base64
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.core.AudioRouteDiagnostics
import com.example.core.AudioRouteHelper
import com.example.core.CryptoUtils
import com.example.core.LanFrameCipher
import com.example.core.PermissionCardModel
import com.example.core.PermissionInspector
import com.example.core.SecureTokenStore
import com.example.core.SlidingWindowRateLimiter
import com.example.data.ai.AiDiagnosticsAnalyzer
import com.example.data.local.DiagnosticDatabase
import com.example.data.local.DiagnosticEventEntity
import com.example.data.local.DiagnosticRepository
import com.example.data.local.LocalAppPreferences
import com.example.data.local.PreferencesRepository
import com.example.data.model.AuditSeverity
import com.example.data.model.ConnectionAuditLog
import com.example.data.model.ConnectionQuality
import com.example.data.model.DeviceRole
import com.example.data.model.IceCandidateRecord
import com.example.data.model.LauncherIconPreset
import com.example.data.model.PairingCodeRecord
import com.example.data.model.RegisteredDevice
import com.example.data.model.ScreenSession
import com.example.data.model.SessionStatus
import com.example.data.model.StreamQualityPreset
import com.example.data.model.TransportMode
import com.example.data.model.safeEnum
import com.example.data.remote.MrConnectRepository
import com.example.streaming.LanFrameClient
import com.example.streaming.ScreenShareForegroundService
import com.example.streaming.ScreenShareRuntimeHolder
import com.example.streaming.ScreenShareRuntimeState
import com.example.streaming.ViewerRuntimeState
import com.example.ui.theme.AnimationMode
import com.example.ui.theme.ThemePreset
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val TAG = "MrConnectViewModel"

sealed interface CloudUiState<out T> {
    data object Loading : CloudUiState<Nothing>
    data class Success<T>(val data: T) : CloudUiState<T>
    data class Error(val message: String) : CloudUiState<Nothing>
}

sealed interface AiAuditUiState {
    data object Idle : AiAuditUiState
    data object Thinking : AiAuditUiState
    data class Streaming(val text: String) : AiAuditUiState
    data class Complete(val text: String) : AiAuditUiState
    data class Error(val message: String) : AiAuditUiState
}

class MrConnectViewModel(
    private val appContext: Context,
    private val repository: MrConnectRepository,
    private val diagnostics: DiagnosticRepository,
    private val prefsRepo: PreferencesRepository,
    private val tokenStore: SecureTokenStore,
    private val aiAnalyzer: AiDiagnosticsAnalyzer = AiDiagnosticsAnalyzer(),
    private val lanClient: LanFrameClient = LanFrameClient()
) : ViewModel() {

    val localDeviceId: String = tokenStore.getOrCreateDeviceId()
    private val defaultHardwareName: String =
        "${Build.MANUFACTURER.replaceFirstChar { it.uppercase() }} ${Build.MODEL}"
    val localDeviceName: String
        get() = preferences.value.customDeviceName.takeIf { it.isNotBlank() } ?: defaultHardwareName
    val keystoreActive: Boolean = tokenStore.isHardwareKeystoreActive()

    val preferences: StateFlow<LocalAppPreferences> = prefsRepo.preferences
        .stateIn(viewModelScope, SharingStarted.Eagerly, LocalAppPreferences())

    val diagnosticEvents: StateFlow<List<DiagnosticEventEntity>> = diagnostics.observeLast24Hours()
        .catch { e ->
            if (e is CancellationException) throw e
            Log.e(TAG, "Diagnostic stream error", e)
            emit(emptyList())
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), emptyList())

    val hostShareState: StateFlow<ScreenShareRuntimeState> = ScreenShareRuntimeHolder.state

    private val _devicesState = MutableStateFlow<CloudUiState<List<RegisteredDevice>>>(CloudUiState.Loading)
    val devicesState: StateFlow<CloudUiState<List<RegisteredDevice>>> = _devicesState.asStateFlow()

    private val _pairingCodesState = MutableStateFlow<CloudUiState<List<PairingCodeRecord>>>(CloudUiState.Loading)
    val pairingCodesState: StateFlow<CloudUiState<List<PairingCodeRecord>>> = _pairingCodesState.asStateFlow()

    private val _sessionsState = MutableStateFlow<CloudUiState<List<ScreenSession>>>(CloudUiState.Loading)
    val sessionsState: StateFlow<CloudUiState<List<ScreenSession>>> = _sessionsState.asStateFlow()

    private val _cloudLogsState = MutableStateFlow<CloudUiState<List<ConnectionAuditLog>>>(CloudUiState.Loading)
    val cloudLogsState: StateFlow<CloudUiState<List<ConnectionAuditLog>>> = _cloudLogsState.asStateFlow()

    private val _cloudLogsHasMore = MutableStateFlow(false)
    val cloudLogsHasMore: StateFlow<Boolean> = _cloudLogsHasMore.asStateFlow()

    private val _loadingMoreCloudLogs = MutableStateFlow(false)
    val loadingMoreCloudLogs: StateFlow<Boolean> = _loadingMoreCloudLogs.asStateFlow()

    private val _permissions = MutableStateFlow<List<PermissionCardModel>>(emptyList())
    val permissions: StateFlow<List<PermissionCardModel>> = _permissions.asStateFlow()

    private val _audioRoute = MutableStateFlow(AudioRouteHelper.inspect(appContext))
    val audioRoute: StateFlow<AudioRouteDiagnostics> = _audioRoute.asStateFlow()

    private val _iceCandidates = MutableStateFlow<List<IceCandidateRecord>>(emptyList())
    val iceCandidates: StateFlow<List<IceCandidateRecord>> = _iceCandidates.asStateFlow()

    private val _signalingStatus = MutableStateFlow("Signaling ready (Cloud Relay active)")
    val signalingStatus: StateFlow<String> = _signalingStatus.asStateFlow()

    private val _isAppLocked = MutableStateFlow(false)
    val isAppLocked: StateFlow<Boolean> = _isAppLocked.asStateFlow()

    private val _hasPinConfigured = MutableStateFlow(tokenStore.getSecret(PIN_HASH_KEY) != null)
    val hasPinConfigured: StateFlow<Boolean> = _hasPinConfigured.asStateFlow()

    private val _networkLabel = MutableStateFlow("Checking network...")
    val networkLabel: StateFlow<String> = _networkLabel.asStateFlow()

    private val _networkOnline = MutableStateFlow(true)
    val networkOnline: StateFlow<Boolean> = _networkOnline.asStateFlow()

    private val _statusBanner = MutableStateFlow<Pair<String, Boolean>?>(null)
    val statusBanner: StateFlow<Pair<String, Boolean>?> = _statusBanner.asStateFlow()

    private val _viewerState = MutableStateFlow(ViewerRuntimeState())
    val viewerState: StateFlow<ViewerRuntimeState> = _viewerState.asStateFlow()

    private val _aiAuditState = MutableStateFlow<AiAuditUiState>(AiAuditUiState.Idle)
    val aiAuditState: StateFlow<AiAuditUiState> = _aiAuditState.asStateFlow()

    private val pairingRateLimiter = SlidingWindowRateLimiter(maxAttempts = 5, windowMs = 60_000L)
    private val pinRateLimiter = SlidingWindowRateLimiter(maxAttempts = 5, windowMs = 60_000L)
    private var cloudObserversJob: Job? = null
    private var cloudLogsJob: Job? = null
    private var cloudLogsSeverityFilter: String = "ALL"
    private var cloudLogsActive: Boolean = false
    private var latestLiveLogs: List<ConnectionAuditLog> = emptyList()
    private var olderPagedLogs: List<ConnectionAuditLog> = emptyList()
    private var cloudLogsCursor: DocumentSnapshot? = null
    private var viewerStreamJob: Job? = null
    private var viewerPresenceJob: Job? = null
    private var hostPresenceObserverJob: Job? = null
    private var iceObserverJob: Job? = null
    private var telemetrySyncJob: Job? = null
    private var relayLifecycleJob: Job? = null
    private var relayUploadJob: Job? = null
    private var aiAuditJob: Job? = null
    private var activeHostSessionId: String? = null
    private var activeViewerPresenceSessionId: String? = null
    private var pendingApprovedSessionId: String? = null
    private var creatingHostSession = false
    private var lastUploadedSeq = -1L
    private var lastDisconnectedSessionId: String? = null
    private var appliedInitialCloudSettings = false
    private var networkCallback: ConnectivityManager.NetworkCallback? = null

    init {
        refreshPermissions()
        refreshAudioRoute()
        registerNetworkMonitor()
        viewModelScope.launch {
            diagnostics.pruneExpired()
            diagnostics.record("LIFECYCLE", "INFO", "MR Connect session initialized for $localDeviceName (${Build.VERSION.RELEASE}).")
        }
        viewModelScope.launch {
            preferences.collect { p ->
                if (p.appLockEnabled && _hasPinConfigured.value && !initialLockEvaluated) {
                    initialLockEvaluated = true
                    _isAppLocked.value = true
                }
            }
        }
        startCloudSyncIfAuthenticated()
    }

    private var initialLockEvaluated = false

    private fun startCloudSyncIfAuthenticated() {
        val uid = Firebase.auth.currentUser?.uid
        if (uid.isNullOrBlank()) return

        viewModelScope.launch {
            repository.upsertUserProfile()
            repository.registerOrHeartbeatDevice(localDeviceId, localDeviceName, DeviceRole.DUAL, hostShareState.value.active)
                .onSuccess { logLocal("DEVICE", "INFO", "Registered host device in Firestore.") }
                .onFailure { err ->
                    logLocal("DEVICE", "ERROR", "Device registration error: ${err.message}")
                    showBanner("Cloud sync warning: ${err.localizedMessage}", isError = true)
                }
            repository.pruneOldHistory()
        }

        cloudObserversJob?.cancel()
        cloudObserversJob = viewModelScope.launch {
            launch {
                repository.observeDevices()
                    .catch { e -> handleStreamError(e, "DEVICES") { _devicesState.value = CloudUiState.Error(it) } }
                    .collect { _devicesState.value = CloudUiState.Success(it) }
            }
            launch {
                repository.observePairingCodes()
                    .catch { e -> handleStreamError(e, "PAIRING") { _pairingCodesState.value = CloudUiState.Error(it) } }
                    .collect { _pairingCodesState.value = CloudUiState.Success(it) }
            }
            launch {
                repository.observeSessions()
                    .catch { e -> handleStreamError(e, "SESSION") { _sessionsState.value = CloudUiState.Error(it) } }
                    .collect { _sessionsState.value = CloudUiState.Success(it) }
            }
            launch {
                repository.observeUserSettings()
                    .catch { e -> handleStreamError(e, "SETTINGS_SYNC") {} }
                    .collect { cloud ->
                        if (cloud != null && !appliedInitialCloudSettings) {
                            appliedInitialCloudSettings = true
                            prefsRepo.setThemePreset(safeEnum(cloud.themePreset, ThemePreset.MATRIX_EMERALD))
                            prefsRepo.setAnimationMode(safeEnum(cloud.animationMode, AnimationMode.BALANCED))
                            prefsRepo.setMatrixRainEnabled(cloud.matrixRainEnabled)
                            prefsRepo.setQualityPreset(safeEnum(cloud.preferredQuality, StreamQualityPreset.P720))
                            prefsRepo.setTargetFps(cloud.targetFps.toInt().coerceIn(15, 60))
                            prefsRepo.setAutoReconnect(cloud.autoReconnectEnabled)
                            prefsRepo.setAudioSharingEnabled(cloud.audioSharingEnabled)
                            prefsRepo.setNotificationsEnabled(cloud.notificationsEnabled)
                            prefsRepo.setDiagnosticsOverlay(cloud.diagnosticsOverlayEnabled)
                            prefsRepo.setStrictPairingOnly(cloud.strictPairingOnly)
                            if (cloud.customDeviceName.isNotBlank()) {
                                prefsRepo.setCustomDeviceName(cloud.customDeviceName)
                            }
                            refreshPermissions()
                        }
                    }
            }
        }

        // Automatic Cloud Relay host session binding & frame upload (works across different networks!)
        startHostRelayCoordinator()

        // Periodic heartbeat + telemetry sync while host screen sharing is running
        telemetrySyncJob?.cancel()
        telemetrySyncJob = viewModelScope.launch {
            while (isActive) {
                delay(10_000L)
                val share = hostShareState.value
                val targetSessionId = share.sessionId ?: activeHostSessionId
                if (share.active && !targetSessionId.isNullOrBlank()) {
                    repository.updateSessionTelemetry(
                        sessionId = targetSessionId,
                        actualFps = share.measuredFps,
                        bitrateKbps = share.bitrateKbps,
                        latencyMs = if (share.connectedViewers > 0) 24 else 0,
                        hostEndpoint = share.hostEndpoint,
                        quality = share.quality,
                        status = SessionStatus.STREAMING,
                        transportMode = TransportMode.CLOUD_RELAY
                    )
                }
            }
        }
    }

    private fun startHostRelayCoordinator() {
        relayLifecycleJob?.cancel()
        relayUploadJob?.cancel()

        relayLifecycleJob = viewModelScope.launch {
            var wasActive = false
            hostShareState.collect { share ->
                if (share.active) {
                    wasActive = true
                    if (share.sessionId.isNullOrBlank() && activeHostSessionId == null && !creatingHostSession) {
                        val candidateApproved = pendingApprovedSessionId
                        if (!candidateApproved.isNullOrBlank()) {
                            pendingApprovedSessionId = null
                            activeHostSessionId = candidateApproved
                            ScreenShareRuntimeHolder.update {
                                it.copy(sessionId = candidateApproved, cloudRelayActive = true)
                            }
                            repository.updateSessionTelemetry(
                                sessionId = candidateApproved,
                                actualFps = 0,
                                bitrateKbps = 0,
                                latencyMs = 0,
                                hostEndpoint = share.hostEndpoint,
                                quality = ConnectionQuality.GOOD,
                                status = SessionStatus.STREAMING,
                                transportMode = TransportMode.CLOUD_RELAY
                            )
                            repository.registerOrHeartbeatDevice(localDeviceId, localDeviceName, DeviceRole.DUAL, true)
                            logLocal("CLOUD_RELAY", "INFO", "Bound active capture to approved session $candidateApproved.")
                        } else {
                            creatingHostSession = true
                            val tokenHash = CryptoUtils.sha256Hex(
                                share.ephemeralToken ?: CryptoUtils.generateEphemeralSessionToken()
                            )
                            val p = preferences.value
                            repository.createHostSessionForCapture(
                                hostDeviceId = localDeviceId,
                                hostDeviceName = localDeviceName,
                                qualityPreset = p.qualityPreset,
                                targetFps = p.targetFps,
                                hostEndpoint = share.hostEndpoint,
                                sessionTokenHash = tokenHash
                            ).onSuccess { createdId ->
                                activeHostSessionId = createdId
                                ScreenShareRuntimeHolder.update {
                                    it.copy(sessionId = createdId, cloudRelayActive = true)
                                }
                                startHostPresenceObserver(createdId)
                                startIceObserver(createdId)
                                repository.registerOrHeartbeatDevice(localDeviceId, localDeviceName, DeviceRole.DUAL, true)
                                logLocal("CLOUD_RELAY", "INFO", "Created cross-network Cloud Relay session $createdId.")
                            }.onFailure { err ->
                                logLocal("CLOUD_RELAY", "ERROR", "Cloud Relay session error: ${err.message}")
                            }
                            creatingHostSession = false
                        }
                    } else if (!share.sessionId.isNullOrBlank() && hostPresenceObserverJob == null) {
                        startHostPresenceObserver(share.sessionId)
                        startIceObserver(share.sessionId)
                    }
                } else if (wasActive) {
                    wasActive = false
                    lastUploadedSeq = -1L
                    hostPresenceObserverJob?.cancel()
                    hostPresenceObserverJob = null
                    iceObserverJob?.cancel()
                    iceObserverJob = null
                    _iceCandidates.value = emptyList()
                    val sessionToClose = activeHostSessionId
                    activeHostSessionId = null
                    creatingHostSession = false
                    if (!sessionToClose.isNullOrBlank()) {
                        repository.clearRelayFrame(sessionToClose)
                        repository.updateSessionConsent(sessionToClose, SessionStatus.ENDED, localDeviceId)
                        repository.registerOrHeartbeatDevice(localDeviceId, localDeviceName, DeviceRole.DUAL, false)
                        logLocal("CLOUD_RELAY", "INFO", "Cleared Cloud Relay frames and ended session $sessionToClose.")
                    }
                }
            }
        }

        relayUploadJob = viewModelScope.launch(Dispatchers.IO) {
            ScreenShareRuntimeHolder.latestRelayFrame
                .filterNotNull()
                .collect { packet ->
                    val share = hostShareState.value
                    val sessionId = share.sessionId ?: activeHostSessionId
                    if (!share.active || sessionId.isNullOrBlank() || packet.seq <= lastUploadedSeq) {
                        return@collect
                    }
                    lastUploadedSeq = packet.seq
                    repository.publishRelayFrame(
                        sessionId = sessionId,
                        hostDeviceId = localDeviceId,
                        frameSeq = packet.seq,
                        jpegBytes = packet.jpegBytes,
                        width = packet.width,
                        height = packet.height,
                        capturedAtMs = packet.capturedAtMs
                    ).onSuccess { bytesUploaded ->
                        ScreenShareRuntimeHolder.update {
                            it.copy(
                                cloudRelayActive = true,
                                relayFramesUploaded = it.relayFramesUploaded + 1L,
                                relayLastKb = (bytesUploaded / 1024).coerceAtLeast(1)
                            )
                        }
                    }.onFailure { err ->
                        logLocal("CLOUD_RELAY", "WARNING", "Relay upload skipped: ${err.message}")
                    }
                }
        }
    }

    private suspend fun handleStreamError(
        error: Throwable,
        category: String,
        onUiError: (String) -> Unit
    ) {
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) throw error
        val msg = firestoreError?.localizedMessage ?: error.localizedMessage ?: "Cloud stream unavailable."
        logLocal(category, "ERROR", "Stream error: $msg")
        onUiError(msg)
    }

    fun refreshPermissions() {
        val audioEnabled = preferences.value.audioSharingEnabled
        _permissions.value = PermissionInspector.buildDashboardItems(appContext, audioEnabled)
        refreshAudioRoute()
    }

    fun refreshAudioRoute() {
        _audioRoute.value = AudioRouteHelper.inspect(appContext)
    }

    private fun startHostPresenceObserver(sessionId: String) {
        hostPresenceObserverJob?.cancel()
        hostPresenceObserverJob = viewModelScope.launch {
            repository.observeViewerPresenceCount(sessionId)
                .catch { e -> if (e is CancellationException) throw e }
                .collect { count ->
                    ScreenShareRuntimeHolder.update { it.copy(cloudViewers = count) }
                }
        }
    }

    private fun startIceObserver(sessionId: String) {
        iceObserverJob?.cancel()
        iceObserverJob = viewModelScope.launch {
            repository.observeIceCandidates(sessionId)
                .catch { e -> if (e is CancellationException) throw e }
                .collect { list ->
                    _iceCandidates.value = list
                    if (list.isNotEmpty()) {
                        _signalingStatus.value = "Signaling active (${list.size} ICE candidate(s) exchanged; pixels via Cloud Relay)"
                    }
                }
        }
    }

    fun setCloudLogsSubscription(enabled: Boolean, severityFilter: String) {
        if (!enabled) {
            cloudLogsActive = false
            cloudLogsJob?.cancel()
            cloudLogsJob = null
            return
        }
        val uid = Firebase.auth.currentUser?.uid
        if (uid.isNullOrBlank()) {
            _cloudLogsState.value = CloudUiState.Error("Sign in with Google to view cloud audit logs.")
            return
        }
        if (cloudLogsActive && cloudLogsSeverityFilter == severityFilter && cloudLogsJob?.isActive == true) {
            return
        }
        cloudLogsActive = true
        cloudLogsSeverityFilter = severityFilter
        latestLiveLogs = emptyList()
        olderPagedLogs = emptyList()
        cloudLogsCursor = null
        _cloudLogsHasMore.value = false
        _cloudLogsState.value = CloudUiState.Loading

        cloudLogsJob?.cancel()
        cloudLogsJob = viewModelScope.launch {
            repository.observeCloudLogs(severityFilter = severityFilter, pageSize = CLOUD_LOGS_PAGE_SIZE)
                .catch { e -> handleStreamError(e, "AUDIT") { _cloudLogsState.value = CloudUiState.Error(it) } }
                .collect { page ->
                    latestLiveLogs = page.items
                    if (olderPagedLogs.isEmpty()) {
                        cloudLogsCursor = page.lastSnapshot
                        _cloudLogsHasMore.value = page.hasMore
                    }
                    _cloudLogsState.value = CloudUiState.Success(
                        (latestLiveLogs + olderPagedLogs).distinctBy { it.id }
                    )
                }
        }
    }

    fun loadMoreCloudLogs() {
        val cursor = cloudLogsCursor ?: return
        if (_loadingMoreCloudLogs.value || !_cloudLogsHasMore.value) return
        _loadingMoreCloudLogs.value = true
        viewModelScope.launch {
            repository.fetchOlderCloudLogs(
                lastSnapshot = cursor,
                severityFilter = cloudLogsSeverityFilter,
                pageSize = CLOUD_LOGS_PAGE_SIZE
            ).onSuccess { page ->
                olderPagedLogs = (olderPagedLogs + page.items).distinctBy { it.id }
                cloudLogsCursor = page.lastSnapshot ?: cloudLogsCursor
                _cloudLogsHasMore.value = page.hasMore
                _cloudLogsState.value = CloudUiState.Success(
                    (latestLiveLogs + olderPagedLogs).distinctBy { it.id }
                )
            }.onFailure { err ->
                showBanner("Unable to load older logs: ${err.localizedMessage}", isError = true)
            }
            _loadingMoreCloudLogs.value = false
        }
    }

    fun sendSignalingOffer(sessionId: String) {
        viewModelScope.launch {
            val endpoint = hostShareState.value.hostEndpoint
            val offerStub = "v=0\r\no=mrconnect 1 1 IN IP4 0.0.0.0\r\ns=MRConnectScreen\r\nt=0 0\r\na=mrconnect-mode:signaling-only\r\n"
            val candidate = "candidate:1 1 udp 2122260223 ${endpoint?.substringBefore(":") ?: "relay"} ${endpoint?.substringAfter(":", "0") ?: "0"} typ host"
            repository.publishSignalingOfferWithCandidate(
                sessionId = sessionId,
                offerSdp = offerStub,
                hostEndpoint = endpoint,
                senderDeviceId = localDeviceId,
                sdpMid = "video",
                sdpMLineIndex = 0,
                candidate = candidate
            ).onSuccess {
                _signalingStatus.value = "Offer & host ICE candidate published (awaiting viewer answer)"
                logLocal("SIGNALING", "INFO", "Published batched WebRTC signaling offer + ICE for $sessionId.")
            }.onFailure {
                showBanner("Signaling offer failed: ${it.localizedMessage}", isError = true)
            }
        }
    }

    fun sendSignalingAnswer(sessionId: String) {
        viewModelScope.launch {
            val answerStub = "v=0\r\no=mrconnect-viewer 1 1 IN IP4 0.0.0.0\r\ns=MRConnectAnswer\r\nt=0 0\r\na=mrconnect-mode:signaling-only\r\n"
            repository.publishSignalingAnswerWithCandidate(
                sessionId = sessionId,
                answerSdp = answerStub,
                senderDeviceId = localDeviceId,
                sdpMid = "video",
                sdpMLineIndex = 0,
                candidate = "candidate:2 1 udp 1686052607 viewer-relay 0 typ srflx"
            ).onSuccess {
                _signalingStatus.value = "Viewer SDP answer & ICE candidate published"
                logLocal("SIGNALING", "INFO", "Published batched WebRTC signaling answer + ICE for $sessionId.")
            }.onFailure {
                showBanner("Signaling answer failed: ${it.localizedMessage}", isError = true)
            }
        }
    }

    fun refreshDeviceRegistration() {
        viewModelScope.launch {
            val active = hostShareState.value.active
            repository.registerOrHeartbeatDevice(localDeviceId, localDeviceName, DeviceRole.DUAL, active)
                .onSuccess {
                    showBanner("Device identity verified & online.", isError = false)
                    logLocal("DEVICE", "INFO", "Refreshed device registration heartbeat.")
                }
                .onFailure {
                    showBanner("Registration failed: ${it.localizedMessage}", isError = true)
                    logLocal("DEVICE", "ERROR", "Registration failed: ${it.message}")
                }
        }
    }

    fun generatePairingCode() {
        viewModelScope.launch {
            repository.generatePairingCode(localDeviceId, localDeviceName, ttlMinutes = 5L)
                .onSuccess { record ->
                    showBanner("Pairing code ${record.code} generated (expires in 5 min).", isError = false)
                    logLocal("PAIRING", "INFO", "Generated new 6-digit pairing code (TTL 5m).")
                }
                .onFailure {
                    showBanner("Failed to generate code: ${it.localizedMessage}", isError = true)
                    logLocal("PAIRING", "ERROR", "Pairing code error: ${it.message}")
                }
        }
    }

    fun revokePairingCode(code: String) {
        viewModelScope.launch {
            repository.revokePairingCode(code, localDeviceId)
                .onSuccess {
                    showBanner("Pairing code revoked.", isError = false)
                    logLocal("PAIRING", "SECURITY", "Pairing code revoked by host.")
                }
                .onFailure {
                    showBanner("Revoke failed: ${it.localizedMessage}", isError = true)
                }
        }
    }

    fun requestSessionWithCode(code: String) {
        val trimmed = code.trim()
        if (!CryptoUtils.isValidPairingCode(trimmed)) {
            showBanner("Enter a valid 6-digit numeric pairing code.", isError = true)
            return
        }
        if (!pairingRateLimiter.allowAttempt(localDeviceId)) {
            val wait = pairingRateLimiter.remainingCooldownSeconds(localDeviceId)
            showBanner("Too many attempts. Try again in ${wait}s.", isError = true)
            logLocal("SECURITY", "WARNING", "Rate-limited pairing attempt (cooldown ${wait}s).")
            return
        }
        viewModelScope.launch {
            val p = preferences.value
            repository.requestSessionWithPairingCode(
                code = trimmed,
                viewerDeviceId = localDeviceId,
                viewerDeviceName = localDeviceName,
                qualityPreset = p.qualityPreset,
                targetFps = p.targetFps
            ).onSuccess { (session, rawToken) ->
                tokenStore.putSecret("viewer_token_${session.id}", rawToken)
                pairingRateLimiter.reset(localDeviceId)
                showBanner("Connection request sent. Waiting for host device approval.", isError = false)
                logLocal("SESSION", "INFO", "Requested consent session with ${session.hostDeviceName}.")
            }.onFailure {
                showBanner(it.localizedMessage ?: "Pairing failed.", isError = true)
                logLocal("SESSION", "WARNING", "Pairing request rejected: ${it.message}")
            }
        }
    }

    fun respondToSessionRequest(sessionId: String, approve: Boolean) {
        val status = if (approve) {
            if (hostShareState.value.active) SessionStatus.STREAMING else SessionStatus.APPROVED
        } else SessionStatus.DENIED
        viewModelScope.launch {
            repository.updateSessionConsent(sessionId, status, localDeviceId)
                .onSuccess {
                    if (approve) {
                        if (hostShareState.value.active) {
                            activeHostSessionId = sessionId
                            ScreenShareRuntimeHolder.update {
                                it.copy(sessionId = sessionId, cloudRelayActive = true)
                            }
                            showBanner("Session approved & live via Cloud Relay!", isError = false)
                        } else {
                            pendingApprovedSessionId = sessionId
                            showBanner("Approved! Now tap 'Start Screen Sharing' to stream on any network.", isError = false)
                        }
                    } else {
                        showBanner("Connection request denied.", isError = false)
                    }
                    logLocal("SESSION", "SECURITY", "Host ${if (approve) "approved" else "denied"} session $sessionId.")
                }
                .onFailure {
                    showBanner("Unable to update session: ${it.localizedMessage}", isError = true)
                }
        }
    }

    fun endSession(sessionId: String) {
        viewModelScope.launch {
            repository.updateSessionConsent(sessionId, SessionStatus.ENDED, localDeviceId)
                .onSuccess {
                    showBanner("Session ended securely.", isError = false)
                    logLocal("SESSION", "INFO", "Ended session $sessionId.")
                }
                .onFailure {
                    showBanner("End session failed: ${it.localizedMessage}", isError = true)
                }
        }
    }

    fun removePairedDevice(deviceId: String) {
        viewModelScope.launch {
            repository.removeDevice(deviceId)
                .onSuccess {
                    showBanner("Device removed from account.", isError = false)
                    logLocal("DEVICE", "SECURITY", "Removed device $deviceId.")
                }
                .onFailure {
                    showBanner("Remove failed: ${it.localizedMessage}", isError = true)
                }
        }
    }

    fun watchSessionViaCloudRelay(sessionId: String, hostDeviceName: String) {
        if (sessionId.isBlank()) return
        lastDisconnectedSessionId = null
        viewerStreamJob?.cancel()
        stopViewerPresenceHeartbeat()
        activeViewerPresenceSessionId = sessionId
        startIceObserver(sessionId)

        viewerPresenceJob = viewModelScope.launch {
            while (isActive) {
                repository.upsertViewerPresence(sessionId, localDeviceId, localDeviceName, TransportMode.CLOUD_RELAY)
                delay(12_000L)
            }
        }

        viewerStreamJob = viewModelScope.launch {
            val startedMs = System.currentTimeMillis()
            var lastWindowMs = startedMs
            var framesInWindow = 0
            var bytesInWindow = 0L
            var currentFps = 0
            var currentKbps = 0

            _viewerState.value = ViewerRuntimeState(
                connected = false,
                connecting = true,
                transportModeLabel = "CLOUD RELAY (Any Network)",
                sessionId = sessionId,
                statusMessage = "Connecting to $hostDeviceName via Cloud Relay (different networks OK)..."
            )
            logLocal("VIEWER", "INFO", "Subscribed to Cloud Relay for session $sessionId ($hostDeviceName).")

            repository.observeLatestRelayFrame(sessionId)
                .catch { e ->
                    if (e is CancellationException) throw e
                    val msg = e.localizedMessage ?: "Cloud Relay stream error."
                    _viewerState.value = _viewerState.value.copy(
                        connected = false,
                        connecting = false,
                        lastError = msg,
                        statusMessage = "Cloud Relay disconnected"
                    )
                    logLocal("VIEWER", "ERROR", "Cloud Relay error: $msg")
                }
                .collect { frame ->
                    if (frame == null || frame.jpegBase64.isBlank()) {
                        _viewerState.value = _viewerState.value.copy(
                            connected = false,
                            connecting = true,
                            transportModeLabel = "CLOUD RELAY (Any Network)",
                            statusMessage = "Waiting for $hostDeviceName to send screen frame..."
                        )
                        return@collect
                    }

                    val decodedBitmap = withContext(Dispatchers.Default) {
                        runCatching {
                            val bytes = Base64.decode(frame.jpegBase64, Base64.NO_WRAP)
                            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                        }.getOrNull()
                    } ?: return@collect

                    val now = System.currentTimeMillis()
                    framesInWindow++
                    bytesInWindow += frame.byteSize
                    val elapsed = now - lastWindowMs
                    if (elapsed >= 1_500L) {
                        currentFps = ((framesInWindow * 1000L) / elapsed).toInt().coerceAtLeast(1)
                        currentKbps = (((bytesInWindow * 8L) / 1000L) * 1000L / elapsed).toInt()
                        framesInWindow = 0
                        bytesInWindow = 0L
                        lastWindowMs = now
                    }
                    val approxLatency = (now - frame.capturedAtMs).coerceIn(0L, 15_000L).toInt()
                    val quality = when {
                        approxLatency in 1..600 -> ConnectionQuality.EXCELLENT
                        approxLatency <= 1_400 -> ConnectionQuality.GOOD
                        approxLatency <= 3_000 -> ConnectionQuality.FAIR
                        else -> ConnectionQuality.POOR
                    }

                    _viewerState.value = ViewerRuntimeState(
                        connected = true,
                        connecting = false,
                        transportModeLabel = "CLOUD RELAY (Any Network)",
                        endpoint = "Cloud Relay • ${(frame.byteSize / 1024).coerceAtLeast(1)} KB/frame",
                        sessionId = sessionId,
                        remoteBitmap = decodedBitmap,
                        resolutionLabel = frame.resolution.ifBlank { "${frame.width}×${frame.height}" },
                        measuredFps = currentFps.coerceAtLeast(1),
                        bitrateKbps = currentKbps,
                        latencyMs = approxLatency,
                        connectedAtMs = _viewerState.value.connectedAtMs.takeIf { it > 0L } ?: startedMs,
                        quality = quality,
                        statusMessage = "Live via Cloud Relay — works across different networks",
                        lastError = null
                    )
                }
        }
    }

    private fun stopViewerPresenceHeartbeat() {
        viewerPresenceJob?.cancel()
        viewerPresenceJob = null
        val sid = activeViewerPresenceSessionId
        activeViewerPresenceSessionId = null
        if (!sid.isNullOrBlank()) {
            viewModelScope.launch {
                repository.removeViewerPresence(sid, localDeviceId)
            }
        }
    }

    fun shouldAutoAttachRelay(session: ScreenSession): Boolean {
        val current = _viewerState.value
        if (current.connected || current.connecting) return false
        if (session.id == lastDisconnectedSessionId) return false
        if (session.status != SessionStatus.STREAMING.name || session.hostDeviceId == localDeviceId) {
            return false
        }
        return if (preferences.value.strictPairingOnly) {
            session.viewerDeviceId == localDeviceId
        } else {
            true
        }
    }

    fun connectViewerStream(endpoint: String, sessionToken: String, sessionId: String? = null) {
        val cleanEndpoint = endpoint.trim()
        val cleanToken = sessionToken.trim()
        if (cleanEndpoint.isBlank() || cleanToken.length < 16) {
            showBanner("Direct LAN Turbo requires host ip:port + token. For different networks, use Cloud Relay instead!", isError = true)
            return
        }
        lastDisconnectedSessionId = null
        stopViewerPresenceHeartbeat()
        viewerStreamJob?.cancel()
        viewerStreamJob = viewModelScope.launch {
            var attempt = 0
            val maxAttempts = if (preferences.value.autoReconnect) 5 else 1
            while (isActive && attempt < maxAttempts) {
                attempt++
                if (attempt > 1) {
                    val backoffMs = (1500L * (1 shl (attempt - 2))).coerceAtMost(12_000L)
                    _viewerState.value = _viewerState.value.copy(
                        connecting = true,
                        reconnectAttempt = attempt,
                        statusMessage = "Auto-reconnecting LAN Turbo ($attempt/$maxAttempts)..."
                    )
                    delay(backoffMs)
                }
                logLocal("VIEWER", "INFO", "Connecting AES-256-GCM LAN Turbo to $cleanEndpoint (attempt $attempt).")
                var reachedConnected = false
                lanClient.connectAndStream(cleanEndpoint, cleanToken, sessionId)
                    .collect { state ->
                        if (state.connected) reachedConnected = true
                        _viewerState.value = state.copy(
                            transportModeLabel = "LAN TURBO · AES-256-GCM",
                            isEncryptedLan = true,
                            viewerAudioMuted = lanClient.audioMuted,
                            reconnectAttempt = if (attempt > 1) attempt else 0
                        )
                        state.lastError?.let {
                            logLocal("VIEWER", "ERROR", "LAN stream error: $it")
                        }
                    }
                if (!preferences.value.autoReconnect || !reachedConnected && attempt >= 2) {
                    break
                }
            }
        }
    }

    fun toggleHostAudioMute() {
        val intent = ScreenShareForegroundService.createToggleMuteIntent(appContext)
        runCatching { appContext.startService(intent) }
    }

    fun toggleViewerAudioMute() {
        val next = !lanClient.audioMuted
        lanClient.audioMuted = next
        _viewerState.value = _viewerState.value.copy(viewerAudioMuted = next)
    }

    fun disconnectViewerStream() {
        lastDisconnectedSessionId = _viewerState.value.sessionId
        stopViewerPresenceHeartbeat()
        viewerStreamJob?.cancel()
        viewerStreamJob = null
        _viewerState.value = ViewerRuntimeState(statusMessage = "Disconnected — tap Watch Live to reconnect anytime")
        logLocal("VIEWER", "INFO", "Viewer disconnected from stream.")
    }

    fun runAiDiagnosticsAudit() {
        aiAuditJob?.cancel()
        aiAuditJob = viewModelScope.launch {
            _aiAuditState.value = AiAuditUiState.Thinking
            logLocal("AI_AUDIT", "INFO", "Started deep AI diagnostics audit (gemini-4-carbon, HIGH thinking).")
            val summary = buildSanitizedDiagnosticSummary()
            try {
                var lastText = ""
                aiAnalyzer.streamAuditReport(summary).collect { text ->
                    lastText = text
                    _aiAuditState.value = AiAuditUiState.Streaming(text)
                }
                if (lastText.isNotBlank()) {
                    _aiAuditState.value = AiAuditUiState.Complete(lastText)
                    logLocal("AI_AUDIT", "INFO", "AI diagnostics audit completed (${lastText.length} chars).")
                } else {
                    _aiAuditState.value = AiAuditUiState.Error("AI returned an empty analysis. Please retry.")
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "AI audit failed", e)
                val msg = e.localizedMessage ?: "AI analysis failed. Check connectivity and App Check."
                _aiAuditState.value = AiAuditUiState.Error(msg)
                logLocal("AI_AUDIT", "ERROR", "AI audit error: $msg")
            }
        }
    }

    fun buildSanitizedDiagnosticSummary(): String {
        val share = hostShareState.value
        val viewer = viewerState.value
        val permsSummary = permissions.value.joinToString("\n") { "- ${it.title}: ${it.state.name}" }
        val recentEvents = diagnosticEvents.value.take(25).joinToString("\n") {
            "[${it.severity}] ${it.category}: ${it.message}"
        }
        return """
            MR Connect Diagnostics Snapshot
            Device: $localDeviceName | Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})
            Network: ${_networkLabel.value} (online=${_networkOnline.value})
            Hardware Keystore Active: $keystoreActive
            Host Capture Active: ${share.active} (${share.resolutionLabel}, ${share.measuredFps} fps, ${share.bitrateKbps} kbps, viewers=${share.connectedViewers})
            Viewer Stream Connected: ${viewer.connected} (${viewer.resolutionLabel}, ${viewer.measuredFps} fps, RTT=${viewer.latencyMs}ms)
            Permissions:
            $permsSummary
            Recent 24h Sanitized Events:
            $recentEvents
        """.trimIndent()
    }

    fun logLocal(category: String, severity: String, message: String) {
        viewModelScope.launch {
            diagnostics.record(category, severity, message)
        }
    }

    fun clearLocalDiagnostics() {
        viewModelScope.launch {
            diagnostics.clearAll()
            showBanner("24-hour local diagnostic history cleared.", isError = false)
        }
    }

    fun cleanupOldCloudHistory() {
        viewModelScope.launch {
            repository.pruneOldHistory(olderThanMs = 0L)
                .onSuccess { count ->
                    showBanner("Cleaned up $count old session/pairing record(s).", isError = false)
                    logLocal("CLEANUP", "INFO", "Manual cleanup removed $count stale cloud record(s).")
                }
                .onFailure {
                    showBanner("Cleanup failed: ${it.localizedMessage}", isError = true)
                }
        }
    }

    fun showBanner(message: String, isError: Boolean) {
        _statusBanner.value = message to isError
    }

    fun dismissBanner() {
        _statusBanner.value = null
    }

    private fun pushSettingsToCloud() {
        if (Firebase.auth.currentUser == null) return
        viewModelScope.launch {
            repository.saveUserSettings(preferences.value)
        }
    }

    private fun pushLiveConfigToCaptureService() {
        if (!hostShareState.value.active) return
        val p = preferences.value
        val intent = ScreenShareForegroundService.createUpdateConfigIntent(
            context = appContext,
            quality = p.qualityPreset,
            targetFps = p.targetFps,
            audioEnabled = p.audioSharingEnabled
        )
        runCatching { appContext.startService(intent) }
    }

    fun setThemePreset(preset: ThemePreset) = viewModelScope.launch {
        prefsRepo.setThemePreset(preset)
        pushSettingsToCloud()
    }
    fun setAnimationMode(mode: AnimationMode) = viewModelScope.launch {
        prefsRepo.setAnimationMode(mode)
        pushSettingsToCloud()
    }
    fun setMatrixRainEnabled(enabled: Boolean) = viewModelScope.launch {
        prefsRepo.setMatrixRainEnabled(enabled)
        pushSettingsToCloud()
    }
    fun setQualityPreset(preset: StreamQualityPreset) = viewModelScope.launch {
        prefsRepo.setQualityPreset(preset)
        pushLiveConfigToCaptureService()
        pushSettingsToCloud()
    }
    fun setTargetFps(fps: Int) = viewModelScope.launch {
        prefsRepo.setTargetFps(fps)
        pushLiveConfigToCaptureService()
        pushSettingsToCloud()
    }
    fun setAutoReconnect(enabled: Boolean) = viewModelScope.launch {
        prefsRepo.setAutoReconnect(enabled)
        pushSettingsToCloud()
    }
    fun setAudioSharingEnabled(enabled: Boolean) = viewModelScope.launch {
        prefsRepo.setAudioSharingEnabled(enabled)
        refreshPermissions()
        pushLiveConfigToCaptureService()
        pushSettingsToCloud()
    }
    fun setNotificationsEnabled(enabled: Boolean) = viewModelScope.launch {
        prefsRepo.setNotificationsEnabled(enabled)
        pushSettingsToCloud()
    }
    fun setDiagnosticsOverlay(enabled: Boolean) = viewModelScope.launch {
        prefsRepo.setDiagnosticsOverlay(enabled)
        pushSettingsToCloud()
    }
    fun setStrictPairingOnly(enabled: Boolean) = viewModelScope.launch {
        prefsRepo.setStrictPairingOnly(enabled)
        pushSettingsToCloud()
        showBanner(
            if (enabled) "Strict Pairing-Only ON: viewers must enter 6-digit code first."
            else "Auto-Attach ON: your signed-in devices can watch instantly.",
            isError = false
        )
    }
    fun renameLocalDevice(newName: String) = viewModelScope.launch {
        val trimmed = newName.trim().take(80)
        if (trimmed.isBlank()) {
            showBanner("Device name cannot be empty.", isError = true)
            return@launch
        }
        prefsRepo.setCustomDeviceName(trimmed)
        pushSettingsToCloud()
        repository.registerOrHeartbeatDevice(localDeviceId, trimmed, DeviceRole.DUAL, hostShareState.value.active)
            .onSuccess { showBanner("Device renamed to '$trimmed'.", isError = false) }
            .onFailure { showBanner("Saved locally; cloud sync pending.", isError = false) }
    }
    fun setLauncherIconPreset(preset: LauncherIconPreset) = viewModelScope.launch { prefsRepo.setLauncherIconPreset(preset) }
    fun setCustomBadgeUri(uri: String?) = viewModelScope.launch { prefsRepo.setCustomBadgeUri(uri) }

    // --- Salted SHA-256 PIN App Lock (Stored in Android Keystore SecureTokenStore) ---

    fun setAppPin(pin: String): Boolean {
        val clean = pin.trim()
        if (clean.length !in 4..6 || !clean.all { it.isDigit() }) {
            showBanner("PIN must be 4 to 6 digits.", isError = true)
            return false
        }
        val salt = LanFrameCipher.generatePinSaltHex()
        val hash = LanFrameCipher.hashPin(clean, salt)
        tokenStore.putSecret(PIN_SALT_KEY, salt)
        tokenStore.putSecret(PIN_HASH_KEY, hash)
        _hasPinConfigured.value = true
        _isAppLocked.value = false
        viewModelScope.launch { prefsRepo.setAppLockEnabled(true) }
        showBanner("App PIN Lock enabled & protected with Android Keystore.", isError = false)
        logLocal("SECURITY", "INFO", "App PIN Lock configured.")
        return true
    }

    fun clearAppPin() {
        tokenStore.removeSecret(PIN_SALT_KEY)
        tokenStore.removeSecret(PIN_HASH_KEY)
        _hasPinConfigured.value = false
        _isAppLocked.value = false
        pinRateLimiter.reset("app_pin")
        viewModelScope.launch { prefsRepo.setAppLockEnabled(false) }
        showBanner("App PIN Lock disabled.", isError = false)
        logLocal("SECURITY", "WARNING", "App PIN Lock disabled by user.")
    }

    fun verifyAppPin(pin: String): String? {
        if (!pinRateLimiter.allowAttempt("app_pin")) {
            val wait = pinRateLimiter.remainingCooldownSeconds("app_pin")
            return "Too many tries. Wait ${wait}s."
        }
        val salt = tokenStore.getSecret(PIN_SALT_KEY) ?: return "PIN not configured."
        val expectedHash = tokenStore.getSecret(PIN_HASH_KEY) ?: return "PIN not configured."
        val actualHash = LanFrameCipher.hashPin(pin.trim(), salt)
        return if (CryptoUtils.constantTimeEquals(actualHash, expectedHash)) {
            pinRateLimiter.reset("app_pin")
            _isAppLocked.value = false
            null
        } else {
            "Incorrect PIN. Try again."
        }
    }

    fun lockAppNow() {
        if (_hasPinConfigured.value && preferences.value.appLockEnabled) {
            _isAppLocked.value = true
        }
    }

    fun prepareForSignOut() {
        stopViewerPresenceHeartbeat()
        hostPresenceObserverJob?.cancel()
        iceObserverJob?.cancel()
        cloudObserversJob?.cancel()
        cloudLogsJob?.cancel()
        telemetrySyncJob?.cancel()
        relayLifecycleJob?.cancel()
        relayUploadJob?.cancel()
        viewerStreamJob?.cancel()
        aiAuditJob?.cancel()
    }

    private fun registerNetworkMonitor() {
        val cm = appContext.getSystemService(ConnectivityManager::class.java) ?: return
        updateNetworkSnapshot(cm)
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                updateNetworkSnapshot(cm)
                logLocal("NETWORK", "INFO", "Network became available: ${_networkLabel.value}")
            }

            override fun onLost(network: Network) {
                _networkOnline.value = false
                _networkLabel.value = "Offline"
                logLocal("NETWORK", "WARNING", "Active network connection lost.")
            }

            override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
                updateNetworkSnapshot(cm)
            }
        }
        networkCallback = callback
        runCatching {
            cm.registerNetworkCallback(NetworkRequest.Builder().build(), callback)
        }
    }

    private fun updateNetworkSnapshot(cm: ConnectivityManager) {
        val active = cm.activeNetwork
        val caps = if (active != null) cm.getNetworkCapabilities(active) else null
        when {
            caps == null -> {
                _networkOnline.value = false
                _networkLabel.value = "Offline"
            }
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> {
                _networkOnline.value = true
                _networkLabel.value = "Wi-Fi (LAN Ready)"
            }
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> {
                _networkOnline.value = true
                _networkLabel.value = "Cellular Data"
            }
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> {
                _networkOnline.value = true
                _networkLabel.value = "Ethernet"
            }
            else -> {
                _networkOnline.value = true
                _networkLabel.value = "Connected"
            }
        }
    }

    override fun onCleared() {
        stopViewerPresenceHeartbeat()
        hostPresenceObserverJob?.cancel()
        iceObserverJob?.cancel()
        cloudObserversJob?.cancel()
        cloudLogsJob?.cancel()
        telemetrySyncJob?.cancel()
        relayLifecycleJob?.cancel()
        relayUploadJob?.cancel()
        viewerStreamJob?.cancel()
        aiAuditJob?.cancel()
        networkCallback?.let { cb ->
            val cm = appContext.getSystemService(ConnectivityManager::class.java)
            runCatching { cm?.unregisterNetworkCallback(cb) }
        }
        super.onCleared()
    }

    companion object {
        private const val CLOUD_LOGS_PAGE_SIZE = 20L
        private const val PIN_SALT_KEY = "app_lock_pin_salt_v1"
        private const val PIN_HASH_KEY = "app_lock_pin_hash_v1"
    }
}
