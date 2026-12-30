package com.example.streaming

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.ImageReader
import android.media.MediaRecorder
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.util.DisplayMetrics
import android.util.Log
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.core.CryptoUtils
import com.example.data.local.DiagnosticDatabase
import com.example.data.local.DiagnosticRepository
import com.example.data.model.ConnectionQuality
import com.example.data.model.StreamQualityPreset
import com.example.data.model.safeEnum
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.io.ByteArrayOutputStream
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.abs

private const val TAG = "ScreenShareService"
private const val CHANNEL_ID = "mr_connect_screen_share"
private const val NOTIFICATION_ID = 4109
private const val AUDIO_SAMPLE_RATE = 16_000

/**
 * Visible ongoing Foreground Service strictly for user-consented MediaProjection screen capture.
 * Features:
 *  - AES-256-GCM encrypted LAN Turbo streaming (MRC2) + automatic cross-network Cloud Relay frames
 *  - Dynamic portrait/landscape orientation rebuild via DisplayManager.DisplayListener
 *  - Optional real AudioRecord PCM16 streaming (only when enabled AND RECORD_AUDIO granted)
 *  - Live quality/FPS/audio config updates via ACTION_UPDATE_CONFIG and ACTION_TOGGLE_MUTE
 *  - Draggable floating Stop Sharing overlay pill when SYSTEM_ALERT_WINDOW is granted
 */
class ScreenShareForegroundService : Service() {

    companion object {
        const val ACTION_START = "com.example.action.START_SCREEN_SHARE"
        const val ACTION_STOP = "com.example.action.STOP_SCREEN_SHARE"
        const val ACTION_UPDATE_CONFIG = "com.example.action.UPDATE_CONFIG"
        const val ACTION_TOGGLE_MUTE = "com.example.action.TOGGLE_MUTE"
        const val EXTRA_RESULT_CODE = "extra_result_code"
        const val EXTRA_RESULT_DATA = "extra_result_data"
        const val EXTRA_QUALITY = "extra_quality"
        const val EXTRA_TARGET_FPS = "extra_target_fps"
        const val EXTRA_AUDIO_ENABLED = "extra_audio_enabled"
        const val EXTRA_SESSION_ID = "extra_session_id"
        const val EXTRA_HW_CODEC = "extra_hw_codec"
        const val EXTRA_ABR_ENABLED = "extra_abr_enabled"

        fun createStartIntent(
            context: Context,
            resultCode: Int,
            data: Intent,
            quality: StreamQualityPreset,
            targetFps: Int,
            audioEnabled: Boolean = false,
            sessionId: String? = null,
            hardwareCodecEnabled: Boolean = true,
            adaptiveBitrateEnabled: Boolean = true
        ): Intent = Intent(context, ScreenShareForegroundService::class.java).apply {
            action = ACTION_START
            putExtra(EXTRA_RESULT_CODE, resultCode)
            putExtra(EXTRA_RESULT_DATA, data)
            putExtra(EXTRA_QUALITY, quality.name)
            putExtra(EXTRA_TARGET_FPS, targetFps)
            putExtra(EXTRA_AUDIO_ENABLED, audioEnabled)
            putExtra(EXTRA_SESSION_ID, sessionId)
            putExtra(EXTRA_HW_CODEC, hardwareCodecEnabled)
            putExtra(EXTRA_ABR_ENABLED, adaptiveBitrateEnabled)
        }

        fun createUpdateConfigIntent(
            context: Context,
            quality: StreamQualityPreset,
            targetFps: Int,
            audioEnabled: Boolean,
            hardwareCodecEnabled: Boolean = true,
            adaptiveBitrateEnabled: Boolean = true
        ): Intent = Intent(context, ScreenShareForegroundService::class.java).apply {
            action = ACTION_UPDATE_CONFIG
            putExtra(EXTRA_QUALITY, quality.name)
            putExtra(EXTRA_TARGET_FPS, targetFps)
            putExtra(EXTRA_AUDIO_ENABLED, audioEnabled)
            putExtra(EXTRA_HW_CODEC, hardwareCodecEnabled)
            putExtra(EXTRA_ABR_ENABLED, adaptiveBitrateEnabled)
        }

        fun createToggleMuteIntent(context: Context): Intent =
            Intent(context, ScreenShareForegroundService::class.java).apply {
                action = ACTION_TOGGLE_MUTE
            }

        fun createStopIntent(context: Context): Intent =
            Intent(context, ScreenShareForegroundService::class.java).apply {
                action = ACTION_STOP
            }
    }

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private lateinit var diagnostics: DiagnosticRepository
    private val mainHandler = Handler(Looper.getMainLooper())

    private var mediaProjection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null
    private var captureThread: HandlerThread? = null
    private var captureHandler: Handler? = null
    private var lanServer: LanFrameServer? = null
    private var audioRecord: AudioRecord? = null
    private var audioThread: Thread? = null
    private var floatingOverlayView: View? = null
    private var h264Encoder: H264VideoEncoder? = null
    private var abrController: AdaptiveBitrateController? = null
    private var nsdLanDiscovery: NsdLanDiscovery? = null

    private val isCapturing = AtomicBoolean(false)
    private val isAudioCapturing = AtomicBoolean(false)
    private val isAudioMuted = AtomicBoolean(false)
    private val useHardwareCodec = AtomicBoolean(true)
    private val useAdaptiveBitrate = AtomicBoolean(true)
    private val currentQuality = AtomicReference(StreamQualityPreset.P720)
    private val currentTargetFps = AtomicInteger(24)
    private val currentJpegQuality = AtomicInteger(StreamQualityPreset.P720.jpegQuality)

    @Volatile
    private var currentCaptureW: Int = 720
    @Volatile
    private var currentCaptureH: Int = 1280
    @Volatile
    private var currentOrientationLabel: String = "PORTRAIT"
    private var lastDisplayRotation: Int = -1

    private var lastFrameEncodedAtMs = 0L
    private var lastRelayFrameAtMs = 0L
    private var relayFrameSeq = 0L
    private var fpsCounterStartMs = 0L
    private var framesInWindow = 0
    private var bytesInWindow = 0L

    private val projectionCallback = object : MediaProjection.Callback() {
        override fun onStop() {
            Log.i(TAG, "MediaProjection stopped by user or system; tearing down immediately.")
            serviceScope.launch {
                diagnostics.record("SCREEN_SHARE", "WARNING", "Screen capture stopped by system or user revocation.")
            }
            stopCaptureInternal("Screen sharing consent revoked by Android.")
            stopSelf()
        }
    }

    private val displayListener = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(displayId: Int) = Unit
        override fun onDisplayRemoved(displayId: Int) = Unit
        override fun onDisplayChanged(displayId: Int) {
            if (!isCapturing.get()) return
            val rotation = getCurrentDisplayRotation()
            if (rotation != lastDisplayRotation) {
                lastDisplayRotation = rotation
                captureHandler?.post {
                    rebuildVirtualDisplay(currentQuality.get())
                }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        diagnostics = DiagnosticRepository(DiagnosticDatabase.getInstance(this).diagnosticDao())
        ensureNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                serviceScope.launch {
                    diagnostics.record("SCREEN_SHARE", "INFO", "User tapped Stop Sharing.")
                }
                stopCaptureInternal(null)
                stopSelf()
                return START_NOT_STICKY
            }

            ACTION_TOGGLE_MUTE -> {
                if (isCapturing.get()) {
                    val muted = !isAudioMuted.get()
                    isAudioMuted.set(muted)
                    ScreenShareRuntimeHolder.update { it.copy(audioMuted = muted) }
                }
                return START_NOT_STICKY
            }

            ACTION_UPDATE_CONFIG -> {
                if (isCapturing.get()) {
                    val newQuality = safeEnum(intent.getStringExtra(EXTRA_QUALITY), currentQuality.get())
                    val newFps = intent.getIntExtra(EXTRA_TARGET_FPS, currentTargetFps.get()).coerceIn(15, 60)
                    val audioEnabled = intent.getBooleanExtra(EXTRA_AUDIO_ENABLED, isAudioCapturing.get())
                    val hwCodec = intent.getBooleanExtra(EXTRA_HW_CODEC, useHardwareCodec.get())
                    val abrEnabled = intent.getBooleanExtra(EXTRA_ABR_ENABLED, useAdaptiveBitrate.get())
                    val qualityChanged = newQuality != currentQuality.get() || hwCodec != useHardwareCodec.get()
                    currentQuality.set(newQuality)
                    currentTargetFps.set(newFps)
                    currentJpegQuality.set(newQuality.jpegQuality)
                    useHardwareCodec.set(hwCodec)
                    useAdaptiveBitrate.set(abrEnabled)
                    abrController?.updateCeilings(newQuality, newFps)
                    ScreenShareRuntimeHolder.update {
                        it.copy(
                            targetFps = newFps,
                            abrTierLabel = if (abrEnabled) "ABR AUTO · ${newQuality.shortLabel}" else "MANUAL · ${newQuality.shortLabel}"
                        )
                    }
                    if (qualityChanged) {
                        captureHandler?.post { rebuildVirtualDisplay(newQuality) }
                    }
                    if (audioEnabled && !isAudioCapturing.get()) {
                        startAudioCaptureIfPermitted()
                    } else if (!audioEnabled && isAudioCapturing.get()) {
                        stopAudioCapture()
                    }
                    updateNotification("Cloud Relay Active (${newQuality.shortLabel} @ ${newFps}fps)")
                }
                return START_NOT_STICKY
            }

            ACTION_START -> {
                val resultCode = intent.getIntExtra(EXTRA_RESULT_CODE, Activity.RESULT_CANCELED)
                @Suppress("DEPRECATION")
                val resultData = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(EXTRA_RESULT_DATA, Intent::class.java)
                } else {
                    intent.getParcelableExtra(EXTRA_RESULT_DATA)
                }
                if (resultCode != Activity.RESULT_OK || resultData == null) {
                    ScreenShareRuntimeHolder.reset("Screen capture consent was not granted.")
                    stopSelf()
                    return START_NOT_STICKY
                }
                val quality = safeEnum(intent.getStringExtra(EXTRA_QUALITY), StreamQualityPreset.P720)
                val targetFps = intent.getIntExtra(EXTRA_TARGET_FPS, 24).coerceIn(15, 60)
                val audioEnabled = intent.getBooleanExtra(EXTRA_AUDIO_ENABLED, false)
                val sessionId = intent.getStringExtra(EXTRA_SESSION_ID)
                useHardwareCodec.set(intent.getBooleanExtra(EXTRA_HW_CODEC, true))
                useAdaptiveBitrate.set(intent.getBooleanExtra(EXTRA_ABR_ENABLED, true))
                val includeMicType = audioEnabled && hasRecordAudioPermission()

                startForegroundWithNotification("Preparing secure capture (${quality.shortLabel})...", includeMicType)
                startCapture(resultCode, resultData, quality, targetFps, audioEnabled, sessionId)
                return START_NOT_STICKY
            }

            else -> {
                stopSelf()
                return START_NOT_STICKY
            }
        }
    }

    private fun startForegroundWithNotification(contentText: String, includeMicType: Boolean) {
        val notification = buildNotification(contentText)
        when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && includeMicType -> {
                startForeground(
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION or
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
                )
            }
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q -> {
                startForeground(
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
                )
            }
            else -> {
                startForeground(NOTIFICATION_ID, notification)
            }
        }
    }

    private fun startCapture(
        resultCode: Int,
        resultData: Intent,
        quality: StreamQualityPreset,
        targetFps: Int,
        audioEnabled: Boolean,
        sessionId: String?
    ) {
        stopCaptureInternal(null)
        try {
            currentQuality.set(quality)
            currentTargetFps.set(targetFps)
            currentJpegQuality.set(quality.jpegQuality)
            abrController = AdaptiveBitrateController(quality, targetFps)
            isAudioMuted.set(false)

            val projectionManager = getSystemService(MediaProjectionManager::class.java)
                ?: throw IllegalStateException("MediaProjectionManager unavailable.")

            val projection = projectionManager.getMediaProjection(resultCode, resultData)
                ?: throw IllegalStateException("Unable to acquire MediaProjection session.")
            mediaProjection = projection

            val thread = HandlerThread("MRConnect-Capture").apply { start() }
            captureThread = thread
            val handler = Handler(thread.looper)
            captureHandler = handler
            projection.registerCallback(projectionCallback, handler)

            val ephemeralToken = CryptoUtils.generateEphemeralSessionToken()
            val tokenHash = CryptoUtils.sha256Hex(ephemeralToken)
            val server = LanFrameServer(
                expectedTokenHash = tokenHash,
                onViewerCountChanged = { count ->
                    ScreenShareRuntimeHolder.update { it.copy(lanViewers = count) }
                }
            )
            lanServer = server
            val endpoint = server.start()
            if (server.port in 1..65535) {
                val nsd = nsdLanDiscovery ?: NsdLanDiscovery(this).also { nsdLanDiscovery = it }
                val deviceId = com.example.core.SecureTokenStore(this).getOrCreateDeviceId()
                val label = "MR-${Build.MODEL.replace(" ", "").take(12)}"
                nsd.registerHostService(label, server.port, deviceId)
            }

            fpsCounterStartMs = System.currentTimeMillis()
            framesInWindow = 0
            bytesInWindow = 0L
            lastDisplayRotation = getCurrentDisplayRotation()

            isCapturing.set(true)
            rebuildVirtualDisplay(quality)

            getSystemService(DisplayManager::class.java)?.registerDisplayListener(displayListener, handler)

            if (audioEnabled) {
                startAudioCaptureIfPermitted()
            }
            val overlayShown = showFloatingStopOverlayIfAllowed()

            ScreenShareRuntimeHolder.update {
                it.copy(
                    active = true,
                    sessionId = sessionId,
                    resolutionLabel = "${currentCaptureW}×${currentCaptureH}",
                    abrTierLabel = if (useAdaptiveBitrate.get()) "ABR AUTO · ${quality.shortLabel}" else "MANUAL · ${quality.shortLabel}",
                    targetFps = targetFps,
                    hostEndpoint = endpoint,
                    ephemeralToken = ephemeralToken,
                    isEncryptedLan = true,
                    audioStreamingActive = isAudioCapturing.get(),
                    audioMuted = false,
                    overlayActive = overlayShown,
                    orientationLabel = currentOrientationLabel,
                    startedAtMs = System.currentTimeMillis(),
                    quality = ConnectionQuality.GOOD,
                    lastError = null
                )
            }

            updateNotification("Cloud Relay Active (${currentCaptureW}×${currentCaptureH}) — Tap Stop to end")
            serviceScope.launch {
                diagnostics.record(
                    "SCREEN_SHARE",
                    "INFO",
                    "MediaProjection started (${currentCaptureW}x${currentCaptureH} @ ${targetFps}fps, AES-256-GCM LAN, audio=${isAudioCapturing.get()}, overlay=$overlayShown)."
                )
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to start screen capture", e)
            serviceScope.launch {
                diagnostics.record("SCREEN_SHARE", "ERROR", "Capture start failed: ${e.message}")
            }
            stopCaptureInternal(e.localizedMessage ?: "Failed to start screen capture.")
            stopSelf()
        }
    }

    private fun rebuildVirtualDisplay(quality: StreamQualityPreset) {
        val projection = mediaProjection ?: return
        val handler = captureHandler ?: return
        if (!isCapturing.get()) return

        val (captureW, captureH, densityDpi) = resolveCaptureDimensions(quality)
        currentCaptureW = captureW
        currentCaptureH = captureH
        currentOrientationLabel = if (captureW > captureH) "LANDSCAPE" else "PORTRAIT"

        runCatching { virtualDisplay?.release() }
        virtualDisplay = null
        runCatching { imageReader?.close() }
        imageReader = null
        runCatching { h264Encoder?.release() }
        h264Encoder = null

        val codecLabel = if (useHardwareCodec.get()) {
            val enc = H264VideoEncoder(
                width = captureW,
                height = captureH,
                initialBitrateBps = quality.targetBitrateKbps * 1000,
                fps = currentTargetFps.get()
            )
            if (enc.isInitialized) {
                h264Encoder = enc
                "H.264 HW"
            } else {
                enc.release()
                "JPEG"
            }
        } else {
            "JPEG"
        }

        val reader = ImageReader.newInstance(captureW, captureH, PixelFormat.RGBA_8888, 2)
        imageReader = reader
        reader.setOnImageAvailableListener({ ir ->
            processAvailableImage(ir, captureW, captureH, quality)
        }, handler)

        virtualDisplay = projection.createVirtualDisplay(
            "MRConnectDisplay",
            captureW,
            captureH,
            densityDpi,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            reader.surface,
            null,
            handler
        )

        ScreenShareRuntimeHolder.update {
            it.copy(
                resolutionLabel = "${captureW}×${captureH}",
                orientationLabel = currentOrientationLabel,
                codecLabel = codecLabel
            )
        }
    }

    private fun processAvailableImage(
        ir: ImageReader,
        captureW: Int,
        captureH: Int,
        quality: StreamQualityPreset
    ) {
        if (!isCapturing.get()) return
        val image = ir.acquireLatestImage() ?: return
        try {
            val targetFps = currentTargetFps.get().coerceIn(15, 60)
            val minFrameIntervalMs = (1000L / targetFps).coerceAtLeast(16L)
            val now = System.currentTimeMillis()
            if (now - lastFrameEncodedAtMs < minFrameIntervalMs) {
                return
            }
            lastFrameEncodedAtMs = now

            val planes = image.planes
            val buffer = planes[0].buffer
            buffer.rewind()
            val pixelStride = planes[0].pixelStride.coerceAtLeast(1)
            val rowStride = planes[0].rowStride
            val rowPadding = (rowStride - pixelStride * captureW).coerceAtLeast(0)

            val paddedBitmap = Bitmap.createBitmap(
                captureW + rowPadding / pixelStride,
                captureH,
                Bitmap.Config.ARGB_8888
            )
            paddedBitmap.copyPixelsFromBuffer(buffer)
            val croppedBitmap = if (rowPadding > 0) {
                Bitmap.createBitmap(paddedBitmap, 0, 0, captureW, captureH).also {
                    paddedBitmap.recycle()
                }
            } else {
                paddedBitmap
            }
            val blackOrProtected = isLikelyBlackFrame(croppedBitmap)

            val out = ByteArrayOutputStream()
            val jpegQuality = currentJpegQuality.get().coerceIn(30, 85)
            croppedBitmap.compress(Bitmap.CompressFormat.JPEG, jpegQuality, out)
            val jpegBytes = out.toByteArray()

            // Prefer Hardware H.264 NALU broadcast on LAN when available; fall back cleanly to JPEG
            val enc = h264Encoder
            val nalu = if (useHardwareCodec.get() && enc?.isInitialized == true) {
                enc.encodeFrame(croppedBitmap)
            } else null
            if (nalu != null && nalu.isNotEmpty()) {
                lanServer?.broadcastH264Frame(nalu, captureW, captureH, now)
            } else {
                lanServer?.broadcastFrame(jpegBytes, now)
            }
            val encodeLatencyMs = (System.currentTimeMillis() - now).coerceAtLeast(0L)

            // Emit throttled downscaled frame for automatic cross-network Cloud Relay
            if (now - lastRelayFrameAtMs >= 650L) {
                lastRelayFrameAtMs = now
                val maxSide = 480f
                val scale = (maxSide / maxOf(captureW, captureH).toFloat()).coerceAtMost(1f)
                val relayW = ((captureW * scale).toInt() / 2 * 2).coerceAtLeast(160)
                val relayH = ((captureH * scale).toInt() / 2 * 2).coerceAtLeast(160)
                val relayBmp = Bitmap.createScaledBitmap(croppedBitmap, relayW, relayH, true)
                val relayOut = ByteArrayOutputStream()
                relayBmp.compress(Bitmap.CompressFormat.JPEG, 46, relayOut)
                var relayBytes = relayOut.toByteArray()
                if (relayBytes.size > 200_000) {
                    relayOut.reset()
                    relayBmp.compress(Bitmap.CompressFormat.JPEG, 30, relayOut)
                    relayBytes = relayOut.toByteArray()
                }
                relayBmp.recycle()
                relayFrameSeq++
                if (relayBytes.size in 1..380_000) {
                    ScreenShareRuntimeHolder.emitRelayFrame(
                        RelayFramePacket(
                            seq = relayFrameSeq,
                            jpegBytes = relayBytes,
                            width = relayW,
                            height = relayH,
                            capturedAtMs = now
                        )
                    )
                }
            }

            // Downsampled preview thumbnail (do not manually recycle previous while Compose draws it)
            val thumb = Bitmap.createScaledBitmap(
                croppedBitmap,
                (captureW / 2).coerceAtLeast(160),
                (captureH / 2).coerceAtLeast(160),
                true
            )
            croppedBitmap.recycle()

            framesInWindow++
            bytesInWindow += jpegBytes.size
            val elapsed = now - fpsCounterStartMs
            val prev = ScreenShareRuntimeHolder.state.value
            var newFps = prev.measuredFps
            var newBitrate = prev.bitrateKbps
            var newAbrTier = prev.abrTierLabel
            if (elapsed >= 1_000L) {
                newFps = ((framesInWindow * 1000L) / elapsed).toInt()
                newBitrate = (((bytesInWindow * 8L) / 1000L) * 1000L / elapsed).toInt()
                framesInWindow = 0
                bytesInWindow = 0L
                fpsCounterStartMs = now

                if (useAdaptiveBitrate.get()) {
                    val decision = abrController?.evaluate(
                        measuredFps = newFps,
                        frameEncodeLatencyMs = encodeLatencyMs,
                        onCellular = isOnCellularNetwork()
                    )
                    if (decision != null) {
                        newAbrTier = decision.tierLabel
                        currentJpegQuality.set(decision.jpegQuality)
                        currentTargetFps.set(decision.targetFps)
                        h264Encoder?.updateBitrate(decision.h264BitrateBps)
                        if (decision.resolutionChanged && decision.preset != currentQuality.get()) {
                            currentQuality.set(decision.preset)
                            captureHandler?.post { rebuildVirtualDisplay(decision.preset) }
                        }
                    }
                } else {
                    newAbrTier = "MANUAL · ${currentQuality.get().shortLabel}"
                }
            }
            val linkQuality = when {
                newFps >= targetFps * 0.8 -> ConnectionQuality.EXCELLENT
                newFps >= targetFps * 0.5 -> ConnectionQuality.GOOD
                newFps > 0 -> ConnectionQuality.FAIR
                else -> ConnectionQuality.GOOD
            }
            ScreenShareRuntimeHolder.update {
                it.copy(
                    active = true,
                    measuredFps = newFps,
                    bitrateKbps = newBitrate,
                    abrTierLabel = newAbrTier,
                    targetFps = currentTargetFps.get(),
                    totalFrames = it.totalFrames + 1L,
                    isBlackOrProtectedFrame = blackOrProtected,
                    quality = linkQuality,
                    lastFramePreview = thumb
                )
            }
        } catch (e: Exception) {
            Log.w(TAG, "Frame capture skipped: ${e.message}")
        } finally {
            image.close()
        }
    }

    @SuppressLint("MissingPermission")
    private fun startAudioCaptureIfPermitted() {
        if (isAudioCapturing.get()) return
        if (!hasRecordAudioPermission()) {
            ScreenShareRuntimeHolder.update { it.copy(audioStreamingActive = false) }
            return
        }
        try {
            val minBuf = AudioRecord.getMinBufferSize(
                AUDIO_SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            ).coerceAtLeast(3200)
            val recorder = AudioRecord(
                MediaRecorder.AudioSource.MIC,
                AUDIO_SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                minBuf * 2
            )
            if (recorder.state != AudioRecord.STATE_INITIALIZED) {
                recorder.release()
                return
            }
            audioRecord = recorder
            recorder.startRecording()
            isAudioCapturing.set(true)
            ScreenShareRuntimeHolder.update { it.copy(audioStreamingActive = true, audioMuted = isAudioMuted.get()) }
            audioThread = Thread({
                val buffer = ByteArray(minBuf)
                while (isCapturing.get() && isAudioCapturing.get()) {
                    val read = recorder.read(buffer, 0, buffer.size)
                    if (read > 0 && !isAudioMuted.get()) {
                        val payload = if (read == buffer.size) buffer.copyOf() else buffer.copyOfRange(0, read)
                        lanServer?.broadcastAudio(payload, System.currentTimeMillis())
                    }
                }
            }, "MRConnect-AudioCapture").apply {
                isDaemon = true
                start()
            }
        } catch (e: Exception) {
            Log.w(TAG, "AudioRecord start skipped: ${e.message}")
            stopAudioCapture()
        }
    }

    private fun stopAudioCapture() {
        isAudioCapturing.set(false)
        runCatching {
            audioRecord?.stop()
            audioRecord?.release()
        }
        audioRecord = null
        audioThread = null
        ScreenShareRuntimeHolder.update { it.copy(audioStreamingActive = false) }
    }

    private fun hasRecordAudioPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun showFloatingStopOverlayIfAllowed(): Boolean {
        if (!Settings.canDrawOverlays(this)) return false
        return try {
            removeFloatingStopOverlay()
            val wm = getSystemService(WindowManager::class.java) ?: return false
            val layoutType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            } else {
                @Suppress("DEPRECATION")
                WindowManager.LayoutParams.TYPE_PHONE
            }
            val params = WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                layoutType,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.TOP or Gravity.END
                x = 24
                y = 180
            }

            val pill = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(28, 18, 28, 18)
                background = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = 60f
                    setColor(Color.parseColor("#E606130B"))
                    setStroke(3, Color.parseColor("#FFFF4D6D"))
                }
            }
            val dot = TextView(this).apply {
                text = "● "
                setTextColor(Color.parseColor("#FFFF4D6D"))
                textSize = 13f
            }
            val label = TextView(this).apply {
                text = "LIVE · STOP"
                setTextColor(Color.parseColor("#FFF0FFF5"))
                textSize = 12f
                letterSpacing = 0.08f
            }
            pill.addView(dot)
            pill.addView(label)

            var initialX = 0
            var initialY = 0
            var touchX = 0f
            var touchY = 0f
            var moved = false

            pill.setOnTouchListener { _, event ->
                when (event.action) {
                    MotionEvent.ACTION_DOWN -> {
                        initialX = params.x
                        initialY = params.y
                        touchX = event.rawX
                        touchY = event.rawY
                        moved = false
                        true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        val dx = (touchX - event.rawX).toInt()
                        val dy = (event.rawY - touchY).toInt()
                        if (abs(dx) > 8 || abs(dy) > 8) moved = true
                        params.x = (initialX + dx).coerceAtLeast(0)
                        params.y = (initialY + dy).coerceAtLeast(40)
                        runCatching { wm.updateViewLayout(pill, params) }
                        true
                    }
                    MotionEvent.ACTION_UP -> {
                        if (!moved) {
                            serviceScope.launch {
                                diagnostics.record("SCREEN_SHARE", "INFO", "User tapped floating Stop overlay pill.")
                            }
                            stopCaptureInternal(null)
                            stopSelf()
                        }
                        true
                    }
                    else -> false
                }
            }

            mainHandler.post {
                runCatching {
                    wm.addView(pill, params)
                    floatingOverlayView = pill
                }
            }
            true
        } catch (e: Exception) {
            Log.w(TAG, "Floating overlay unavailable: ${e.message}")
            false
        }
    }

    private fun removeFloatingStopOverlay() {
        val view = floatingOverlayView ?: return
        floatingOverlayView = null
        mainHandler.post {
            runCatching {
                getSystemService(WindowManager::class.java)?.removeView(view)
            }
        }
    }

    private fun getCurrentDisplayRotation(): Int {
        val dm = getSystemService(DisplayManager::class.java)
        return dm?.getDisplay(android.view.Display.DEFAULT_DISPLAY)?.rotation ?: android.view.Surface.ROTATION_0
    }

    private fun resolveCaptureDimensions(quality: StreamQualityPreset): Triple<Int, Int, Int> {
        val wm = getSystemService(WindowManager::class.java)
        val metrics = DisplayMetrics()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bounds = wm?.currentWindowMetrics?.bounds
            metrics.widthPixels = bounds?.width() ?: quality.width
            metrics.heightPixels = bounds?.height() ?: quality.height
            metrics.densityDpi = resources.configuration.densityDpi
        } else {
            @Suppress("DEPRECATION")
            wm?.defaultDisplay?.getRealMetrics(metrics)
        }
        val screenW = metrics.widthPixels.coerceAtLeast(360)
        val screenH = metrics.heightPixels.coerceAtLeast(640)
        val isLandscape = screenW > screenH
        val targetLong = quality.height.toFloat()
        val longSide = maxOf(screenW, screenH).toFloat()
        val scale = (targetLong / longSide).coerceAtMost(1f)
        val w = ((screenW * scale).toInt() / 2) * 2
        val h = ((screenH * scale).toInt() / 2) * 2
        val finalW = if (isLandscape) maxOf(w, h) else minOf(w, h)
        val finalH = if (isLandscape) minOf(w, h) else maxOf(w, h)
        return Triple(finalW.coerceAtLeast(320), finalH.coerceAtLeast(320), metrics.densityDpi.coerceAtLeast(160))
    }

    private fun stopCaptureInternal(errorMessage: String?) {
        isCapturing.set(false)
        stopAudioCapture()
        removeFloatingStopOverlay()
        runCatching { getSystemService(DisplayManager::class.java)?.unregisterDisplayListener(displayListener) }
        runCatching { nsdLanDiscovery?.unregisterHostService() }
        runCatching { lanServer?.stop() }
        lanServer = null
        runCatching { h264Encoder?.release() }
        h264Encoder = null
        runCatching { virtualDisplay?.release() }
        virtualDisplay = null
        runCatching { imageReader?.close() }
        imageReader = null
        runCatching {
            mediaProjection?.unregisterCallback(projectionCallback)
            mediaProjection?.stop()
        }
        mediaProjection = null
        runCatching { captureThread?.quitSafely() }
        captureThread = null
        captureHandler = null
        abrController = null
        ScreenShareRuntimeHolder.reset(errorMessage)
    }

    private fun isOnCellularNetwork(): Boolean {
        val cm = getSystemService(ConnectivityManager::class.java) ?: return false
        val caps = cm.activeNetwork?.let { cm.getNetworkCapabilities(it) } ?: return false
        return caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) &&
            !caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
    }

    private fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val mgr = getSystemService(NotificationManager::class.java) ?: return
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.notification_channel_name),
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = getString(R.string.notification_channel_desc)
                setShowBadge(true)
            }
            mgr.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(text: String): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val stopIntent = PendingIntent.getService(
            this,
            1,
            createStopIntent(this),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("MR Connect — Screen Sharing Active")
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setContentIntent(openIntent)
            .addAction(
                android.R.drawable.ic_menu_close_clear_cancel,
                getString(R.string.stop_sharing),
                stopIntent
            )
            .build()
    }

    private fun isLikelyBlackFrame(bitmap: Bitmap): Boolean {
        val w = bitmap.width
        val h = bitmap.height
        if (w <= 0 || h <= 0) return true
        val stepX = (w / 10).coerceAtLeast(1)
        val stepY = (h / 10).coerceAtLeast(1)
        var darkCount = 0
        var total = 0
        var y = stepY / 2
        while (y < h) {
            var x = stepX / 2
            while (x < w) {
                val pixel = bitmap.getPixel(x, y)
                val r = (pixel shr 16) and 0xFF
                val g = (pixel shr 8) and 0xFF
                val b = pixel and 0xFF
                if (r < 12 && g < 12 && b < 12) darkCount++
                total++
                x += stepX
            }
            y += stepY
        }
        return total > 0 && darkCount >= (total * 95) / 100
    }

    private fun updateNotification(text: String) {
        val mgr = getSystemService(NotificationManager::class.java) ?: return
        mgr.notify(NOTIFICATION_ID, buildNotification(text))
    }

    override fun onDestroy() {
        stopCaptureInternal(null)
        runCatching { nsdLanDiscovery?.release() }
        nsdLanDiscovery = null
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
