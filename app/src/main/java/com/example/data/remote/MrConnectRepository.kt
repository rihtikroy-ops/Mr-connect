package com.example.data.remote

import android.content.Context
import android.os.Build
import android.util.Base64
import com.example.BuildConfig
import com.example.R
import com.example.core.CryptoUtils
import com.example.core.DiagnosticSanitizer
import com.example.data.local.LocalAppPreferences
import com.example.data.model.AuditSeverity
import com.example.data.model.ConnectionAuditLog
import com.example.data.model.ConnectionQuality
import com.example.data.model.DeviceRole
import com.example.data.model.DeviceStatus
import com.example.data.model.IceCandidateRecord
import com.example.data.model.PairingCodeRecord
import com.example.data.model.PairingCodeStatus
import com.example.data.model.RegisteredDevice
import com.example.data.model.RelayedFrame
import com.example.data.model.ScreenSession
import com.example.data.model.SessionStatus
import com.example.data.model.StreamQualityPreset
import com.example.data.model.TransportMode
import com.example.data.model.UserSettingsCloud
import com.example.data.model.ViewerPresence
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.WriteBatch
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import java.util.Date
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

data class CloudLogsPage(
    val items: List<ConnectionAuditLog>,
    val lastSnapshot: DocumentSnapshot?,
    val hasMore: Boolean
)

/**
 * Authenticated Firestore repository for MR Connect.
 * Always connects to the provisioned named database (`R.string.firestore_database_id`),
 * enforces strict owner scoping via `requireUserId()`, never writes `@DocumentId` fields,
 * bounds and indexes all queries, batches multi-document writes, and wraps every mutation
 * in `Result<T>` while rethrowing `CancellationException`.
 */
class MrConnectRepository(
    private val db: FirebaseFirestore
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private val auth = Firebase.auth
    private val initializedProfiles = ConcurrentHashMap.newKeySet<String>()
    private val initializedDevices = ConcurrentHashMap.newKeySet<String>()
    private val initializedSettings = ConcurrentHashMap.newKeySet<String>()

    private fun requireUserId(): String {
        val uid = auth.currentUser?.uid
        if (uid.isNullOrBlank()) {
            throw IllegalStateException("Please sign in with Google before accessing MR Connect cloud services.")
        }
        return uid
    }

    private fun userDoc(uid: String) = db.collection("users").document(uid)

    private fun <T> Flow<T>.logFirestoreErrors(
        uid: String,
        operationType: OperationType,
        path: String
    ): Flow<T> = catch { error ->
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) throw error
        val ex = firestoreError ?: (error as? Exception)
        if (ex != null && auth.currentUser?.uid == uid) {
            handleFirestoreError(ex, operationType, path)
        }
        throw error
    }

    private fun addAuditLogToBatch(
        batch: WriteBatch,
        uid: String,
        deviceId: String,
        sessionId: String?,
        eventType: String,
        severity: AuditSeverity,
        message: String
    ) {
        val logId = "log-" + UUID.randomUUID().toString().replace("-", "").take(16)
        val logRef = userDoc(uid).collection("connectionLogs").document(logId)
        val sanitized = DiagnosticSanitizer.sanitize(message, maxLength = 380)
        val payload = mapOf(
            "userId" to uid,
            "deviceId" to deviceId.take(128),
            "sessionId" to sessionId?.take(128),
            "eventType" to eventType.take(64),
            "severity" to severity.name,
            "message" to sanitized,
            "createdAt" to FieldValue.serverTimestamp()
        ).filterValues { it != null }
        batch.set(logRef, payload)
    }

    suspend fun upsertUserProfile(): Result<Unit> {
        var path = "users/unauthenticated"
        return try {
            val user = auth.currentUser ?: return Result.failure(IllegalStateException("Not signed in."))
            val uid = user.uid
            val ref = userDoc(uid)
            path = ref.path
            val displayName = (user.displayName?.takeIf { it.isNotBlank() } ?: "MR Connect Owner").take(100)
            val email = (user.email?.takeIf { it.isNotBlank() } ?: "hidden@local.invalid").take(200)
            val photoUrl = user.photoUrl?.toString()?.take(500)
            val updates = mapOf(
                "displayName" to displayName,
                "email" to email,
                "photoUrl" to photoUrl,
                "lastSeenAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null }

            val exists = if (initializedProfiles.contains(uid)) {
                try {
                    ref.update(updates).await()
                    true
                } catch (e: FirebaseFirestoreException) {
                    if (e.code == FirebaseFirestoreException.Code.NOT_FOUND) {
                        initializedProfiles.remove(uid)
                        false
                    } else throw e
                }
            } else {
                val snapshot = ref.get().await()
                if (snapshot.exists()) {
                    ref.update(updates).await()
                    initializedProfiles.add(uid)
                    true
                } else false
            }

            if (!exists) {
                val payload = mapOf(
                    "userId" to uid,
                    "displayName" to displayName,
                    "email" to email,
                    "photoUrl" to photoUrl,
                    "lastSeenAt" to FieldValue.serverTimestamp(),
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                ).filterValues { it != null }
                ref.set(payload).await()
                initializedProfiles.add(uid)
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun registerOrHeartbeatDevice(
        deviceId: String,
        customName: String? = null,
        role: DeviceRole = DeviceRole.DUAL,
        sharingActive: Boolean = false
    ): Result<Unit> {
        var path = "users/unauthenticated/devices/$deviceId"
        return try {
            val uid = requireUserId()
            val ref = userDoc(uid).collection("devices").document(deviceId)
            path = ref.path
            val cacheKey = "$uid/$deviceId"
            val safeName = (customName?.takeIf { it.isNotBlank() }
                ?: "${Build.MANUFACTURER.replaceFirstChar { it.uppercase() }} ${Build.MODEL}")
                .take(80)
            val manufacturer = Build.MANUFACTURER.ifBlank { "Android" }.take(60)
            val model = Build.MODEL.ifBlank { "Device" }.take(80)
            val androidVersion = "Android ${Build.VERSION.RELEASE}".take(30)
            val status = if (sharingActive) DeviceStatus.SHARING.name else DeviceStatus.ONLINE.name
            val capabilities = listOf("media_projection", "lan_stream", "webrtc_signaling")
            val updates = mapOf(
                "deviceName" to safeName,
                "androidVersion" to androidVersion,
                "sdkInt" to Build.VERSION.SDK_INT.toLong(),
                "appVersion" to BuildConfig.VERSION_NAME.take(30),
                "role" to role.name,
                "status" to status,
                "sharingActive" to sharingActive,
                "capabilities" to capabilities,
                "lastHeartbeatAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )

            val updatedExisting = if (initializedDevices.contains(cacheKey)) {
                try {
                    ref.update(updates).await()
                    true
                } catch (e: FirebaseFirestoreException) {
                    if (e.code == FirebaseFirestoreException.Code.NOT_FOUND) {
                        initializedDevices.remove(cacheKey)
                        false
                    } else throw e
                }
            } else {
                val snapshot = ref.get().await()
                if (snapshot.exists()) {
                    ref.update(updates).await()
                    initializedDevices.add(cacheKey)
                    true
                } else false
            }

            if (!updatedExisting) {
                val payload = mapOf(
                    "userId" to uid,
                    "deviceName" to safeName,
                    "manufacturer" to manufacturer,
                    "model" to model,
                    "androidVersion" to androidVersion,
                    "sdkInt" to Build.VERSION.SDK_INT.toLong(),
                    "appVersion" to BuildConfig.VERSION_NAME.take(30),
                    "role" to role.name,
                    "status" to status,
                    "sharingActive" to sharingActive,
                    "capabilities" to capabilities,
                    "lastHeartbeatAt" to FieldValue.serverTimestamp(),
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                ref.set(payload).await()
                initializedDevices.add(cacheKey)
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun removeDevice(deviceId: String): Result<Unit> {
        var path = "users/unauthenticated/devices/$deviceId"
        return try {
            val uid = requireUserId()
            val ref = userDoc(uid).collection("devices").document(deviceId)
            path = ref.path
            ref.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    fun observeDevices(): Flow<List<RegisteredDevice>> = flow {
        val uid = requireUserId()
        val path = "users/$uid/devices"
        emitAll(
            userDoc(uid).collection("devices")
                .orderBy("lastHeartbeatAt", Query.Direction.DESCENDING)
                .limit(25)
                .snapshots()
                .map { snap ->
                    snap.toObjects(
                        RegisteredDevice::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .logFirestoreErrors(uid, OperationType.LIST, path)
        )
    }

    fun observePairingCodes(): Flow<List<PairingCodeRecord>> = flow {
        val uid = requireUserId()
        val path = "users/$uid/pairingCodes"
        emitAll(
            userDoc(uid).collection("pairingCodes")
                .whereEqualTo("status", PairingCodeStatus.ACTIVE.name)
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .limit(10)
                .snapshots()
                .map { snap ->
                    snap.toObjects(
                        PairingCodeRecord::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .logFirestoreErrors(uid, OperationType.LIST, path)
        )
    }

    suspend fun generatePairingCode(
        hostDeviceId: String,
        hostDeviceName: String,
        ttlMinutes: Long = 5L
    ): Result<PairingCodeRecord> {
        val code = CryptoUtils.generateSixDigitCode()
        var path = "users/unauthenticated/pairingCodes/$code"
        return try {
            val uid = requireUserId()
            val ref = userDoc(uid).collection("pairingCodes").document(code)
            path = ref.path
            val expiresAtDate = Date(System.currentTimeMillis() + ttlMinutes * 60_000L)
            val expiresAt = Timestamp(expiresAtDate)
            val payload = mapOf(
                "userId" to uid,
                "hostDeviceId" to hostDeviceId,
                "hostDeviceName" to hostDeviceName.take(80),
                "code" to code,
                "status" to PairingCodeStatus.ACTIVE.name,
                "expiresAt" to expiresAt,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            db.batch().apply {
                set(ref, payload)
                addAuditLogToBatch(
                    batch = this,
                    uid = uid,
                    deviceId = hostDeviceId,
                    sessionId = null,
                    eventType = "PAIRING_CODE_CREATED",
                    severity = AuditSeverity.INFO,
                    message = "Generated 6-digit expiring pairing code ($ttlMinutes min TTL)."
                )
            }.commit().await()
            Result.success(
                PairingCodeRecord(
                    id = code,
                    userId = uid,
                    hostDeviceId = hostDeviceId,
                    hostDeviceName = hostDeviceName.take(80),
                    code = code,
                    status = PairingCodeStatus.ACTIVE.name,
                    expiresAt = expiresAt
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun revokePairingCode(code: String, deviceId: String): Result<Unit> {
        var path = "users/unauthenticated/pairingCodes/$code"
        return try {
            val uid = requireUserId()
            require(CryptoUtils.isValidPairingCode(code)) { "Invalid pairing code format." }
            val ref = userDoc(uid).collection("pairingCodes").document(code)
            path = ref.path
            db.batch().apply {
                update(
                    ref,
                    mapOf(
                        "status" to PairingCodeStatus.REVOKED.name,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                addAuditLogToBatch(
                    batch = this,
                    uid = uid,
                    deviceId = deviceId,
                    sessionId = null,
                    eventType = "PAIRING_CODE_REVOKED",
                    severity = AuditSeverity.SECURITY,
                    message = "Pairing code revoked by host."
                )
            }.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun requestSessionWithPairingCode(
        code: String,
        viewerDeviceId: String,
        viewerDeviceName: String,
        qualityPreset: StreamQualityPreset,
        targetFps: Int
    ): Result<Pair<ScreenSession, String>> {
        var path = "users/unauthenticated/pairingCodes/$code"
        return try {
            val uid = requireUserId()
            require(CryptoUtils.isValidPairingCode(code)) { "Enter a valid 6-digit pairing code." }
            val codeRef = userDoc(uid).collection("pairingCodes").document(code)
            path = codeRef.path
            val codeSnap = codeRef.get().await()
            if (!codeSnap.exists()) {
                return Result.failure(IllegalArgumentException("Pairing code not found under your Google account."))
            }
            val codeRecord = codeSnap.toObject(
                PairingCodeRecord::class.java,
                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
            ) ?: return Result.failure(IllegalStateException("Malformed pairing code record."))

            if (codeRecord.status != PairingCodeStatus.ACTIVE.name) {
                return Result.failure(IllegalStateException("Pairing code is ${codeRecord.status.lowercase()}. Generate a new code."))
            }
            val expiresAtMillis = codeRecord.expiresAt?.toDate()?.time ?: 0L
            if (expiresAtMillis <= System.currentTimeMillis()) {
                codeRef.update(
                    mapOf(
                        "status" to PairingCodeStatus.EXPIRED.name,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
                return Result.failure(IllegalStateException("Pairing code expired. Generate a fresh code on Give Access."))
            }

            val sessionId = "ses-" + UUID.randomUUID().toString().replace("-", "").take(18)
            val rawSessionToken = CryptoUtils.generateEphemeralSessionToken()
            val tokenHash = CryptoUtils.sha256Hex(rawSessionToken)
            val sessionRef = userDoc(uid).collection("sessions").document(sessionId)
            path = sessionRef.path

            val payload = mapOf(
                "userId" to uid,
                "hostDeviceId" to codeRecord.hostDeviceId,
                "hostDeviceName" to codeRecord.hostDeviceName,
                "viewerDeviceId" to viewerDeviceId,
                "viewerDeviceName" to viewerDeviceName.take(80),
                "pairingCode" to code,
                "status" to SessionStatus.REQUESTED.name,
                "resolution" to qualityPreset.shortLabel,
                "targetFps" to targetFps.toLong().coerceIn(5L, 60L),
                "actualFps" to 0L,
                "bitrateKbps" to 0L,
                "latencyMs" to 0L,
                "connectionQuality" to ConnectionQuality.IDLE.name,
                "transportMode" to TransportMode.CLOUD_RELAY.name,
                "sessionTokenHash" to tokenHash,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )

            // Atomic batch: claim OTP + create consent session + log audit event
            db.batch().apply {
                update(
                    codeRef,
                    mapOf(
                        "status" to PairingCodeStatus.CLAIMED.name,
                        "claimedByDeviceId" to viewerDeviceId,
                        "claimedByDeviceName" to viewerDeviceName.take(80),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                set(sessionRef, payload)
                addAuditLogToBatch(
                    batch = this,
                    uid = uid,
                    deviceId = viewerDeviceId,
                    sessionId = sessionId,
                    eventType = "SESSION_REQUESTED",
                    severity = AuditSeverity.INFO,
                    message = "Requested consent-based viewing from ${codeRecord.hostDeviceName} (Cloud Relay ready)."
                )
            }.commit().await()

            val created = ScreenSession(
                id = sessionId,
                userId = uid,
                hostDeviceId = codeRecord.hostDeviceId,
                hostDeviceName = codeRecord.hostDeviceName,
                viewerDeviceId = viewerDeviceId,
                viewerDeviceName = viewerDeviceName.take(80),
                pairingCode = code,
                status = SessionStatus.REQUESTED.name,
                resolution = qualityPreset.shortLabel,
                targetFps = targetFps.toLong(),
                transportMode = TransportMode.CLOUD_RELAY.name,
                sessionTokenHash = tokenHash
            )
            Result.success(created to rawSessionToken)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun createHostSessionForCapture(
        hostDeviceId: String,
        hostDeviceName: String,
        qualityPreset: StreamQualityPreset,
        targetFps: Int,
        hostEndpoint: String?,
        sessionTokenHash: String
    ): Result<String> {
        val sessionId = "ses-" + UUID.randomUUID().toString().replace("-", "").take(18)
        var path = "users/unauthenticated/sessions/$sessionId"
        return try {
            val uid = requireUserId()
            val ref = userDoc(uid).collection("sessions").document(sessionId)
            path = ref.path
            val payload = mapOf(
                "userId" to uid,
                "hostDeviceId" to hostDeviceId,
                "hostDeviceName" to hostDeviceName.take(80),
                "status" to SessionStatus.STREAMING.name,
                "resolution" to qualityPreset.shortLabel,
                "targetFps" to targetFps.toLong().coerceIn(5L, 60L),
                "actualFps" to 0L,
                "bitrateKbps" to 0L,
                "latencyMs" to 0L,
                "connectionQuality" to ConnectionQuality.GOOD.name,
                "transportMode" to TransportMode.CLOUD_RELAY.name,
                "hostEndpoint" to hostEndpoint?.take(120),
                "sessionTokenHash" to sessionTokenHash,
                "startedAt" to FieldValue.serverTimestamp(),
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null }
            db.batch().apply {
                set(ref, payload)
                addAuditLogToBatch(
                    batch = this,
                    uid = uid,
                    deviceId = hostDeviceId,
                    sessionId = sessionId,
                    eventType = "SESSION_STARTED",
                    severity = AuditSeverity.INFO,
                    message = "Host started MediaProjection capture via Cloud Relay (${qualityPreset.shortLabel})."
                )
            }.commit().await()
            Result.success(sessionId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateSessionConsent(
        sessionId: String,
        newStatus: SessionStatus,
        deviceId: String
    ): Result<Unit> {
        var path = "users/unauthenticated/sessions/$sessionId"
        return try {
            val uid = requireUserId()
            val ref = userDoc(uid).collection("sessions").document(sessionId)
            path = ref.path
            val updates = mutableMapOf<String, Any>(
                "status" to newStatus.name,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            when (newStatus) {
                SessionStatus.APPROVED, SessionStatus.STREAMING -> updates["startedAt"] = FieldValue.serverTimestamp()
                SessionStatus.DENIED, SessionStatus.ENDED, SessionStatus.REVOKED -> updates["endedAt"] = FieldValue.serverTimestamp()
                else -> {}
            }
            db.batch().apply {
                update(ref, updates)
                addAuditLogToBatch(
                    batch = this,
                    uid = uid,
                    deviceId = deviceId,
                    sessionId = sessionId,
                    eventType = "SESSION_${newStatus.name}",
                    severity = AuditSeverity.SECURITY,
                    message = "Session status changed to ${newStatus.name}."
                )
            }.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateSessionTelemetry(
        sessionId: String,
        actualFps: Int,
        bitrateKbps: Int,
        latencyMs: Int,
        hostEndpoint: String?,
        quality: ConnectionQuality,
        status: SessionStatus = SessionStatus.STREAMING,
        transportMode: TransportMode? = null
    ): Result<Unit> {
        var path = "users/unauthenticated/sessions/$sessionId"
        return try {
            val uid = requireUserId()
            val ref = userDoc(uid).collection("sessions").document(sessionId)
            path = ref.path
            val updates = mutableMapOf<String, Any>(
                "status" to status.name,
                "actualFps" to actualFps.toLong().coerceIn(0L, 120L),
                "bitrateKbps" to bitrateKbps.toLong().coerceIn(0L, 50_000L),
                "latencyMs" to latencyMs.toLong().coerceIn(0L, 60_000L),
                "connectionQuality" to quality.name,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (transportMode != null) {
                updates["transportMode"] = transportMode.name
            }
            if (!hostEndpoint.isNullOrBlank()) {
                updates["hostEndpoint"] = hostEndpoint.take(120)
            }
            if (status == SessionStatus.ENDED || status == SessionStatus.REVOKED) {
                updates["endedAt"] = FieldValue.serverTimestamp()
            }
            ref.update(updates).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun publishSignalingOfferWithCandidate(
        sessionId: String,
        offerSdp: String,
        hostEndpoint: String?,
        senderDeviceId: String,
        sdpMid: String,
        sdpMLineIndex: Int,
        candidate: String
    ): Result<Unit> {
        var path = "users/unauthenticated/sessions/$sessionId"
        return try {
            val uid = requireUserId()
            val sessionRef = userDoc(uid).collection("sessions").document(sessionId)
            val candidateId = "ice-" + UUID.randomUUID().toString().replace("-", "").take(16)
            val iceRef = sessionRef.collection("iceCandidates").document(candidateId)
            path = sessionRef.path

            val updates = mutableMapOf<String, Any>(
                "signalingOfferSdp" to offerSdp.take(16_000),
                "transportMode" to if (!hostEndpoint.isNullOrBlank()) TransportMode.LAN_STREAM.name else TransportMode.WEBRTC_SIGNALING.name,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (!hostEndpoint.isNullOrBlank()) {
                updates["hostEndpoint"] = hostEndpoint.take(120)
            }
            val icePayload = mapOf(
                "userId" to uid,
                "senderDeviceId" to senderDeviceId.take(128),
                "sdpMid" to sdpMid.take(64),
                "sdpMLineIndex" to sdpMLineIndex.toLong().coerceIn(0L, 32L),
                "candidate" to candidate.take(2048),
                "createdAt" to FieldValue.serverTimestamp()
            )
            db.batch().apply {
                update(sessionRef, updates)
                set(iceRef, icePayload)
            }.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    fun observeSessions(): Flow<List<ScreenSession>> = flow {
        val uid = requireUserId()
        val path = "users/$uid/sessions"
        emitAll(
            userDoc(uid).collection("sessions")
                .whereIn(
                    "status",
                    listOf(
                        SessionStatus.REQUESTED.name,
                        SessionStatus.APPROVED.name,
                        SessionStatus.STREAMING.name
                    )
                )
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .limit(15)
                .snapshots()
                .map { snap ->
                    snap.toObjects(
                        ScreenSession::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .logFirestoreErrors(uid, OperationType.LIST, path)
        )
    }

    suspend fun publishRelayFrame(
        sessionId: String,
        hostDeviceId: String,
        frameSeq: Long,
        jpegBytes: ByteArray,
        width: Int,
        height: Int,
        capturedAtMs: Long
    ): Result<Int> {
        var path = "users/unauthenticated/sessions/$sessionId/frames/latest"
        return try {
            if (jpegBytes.isEmpty() || jpegBytes.size > 400_000) {
                return Result.failure(IllegalArgumentException("Relay frame size (${jpegBytes.size}) outside safe bounds."))
            }
            val encoded = Base64.encodeToString(jpegBytes, Base64.NO_WRAP)
            if (encoded.length > 500_000) {
                return Result.failure(IllegalArgumentException("Encoded frame exceeds relay limit."))
            }
            val uid = requireUserId()
            val ref = userDoc(uid)
                .collection("sessions")
                .document(sessionId)
                .collection("frames")
                .document("latest")
            path = ref.path
            val payload = mapOf(
                "userId" to uid,
                "hostDeviceId" to hostDeviceId.take(128),
                "frameSeq" to frameSeq.coerceIn(0L, 2_000_000_000L),
                "resolution" to "${width}×${height}".take(30),
                "jpegBase64" to encoded,
                "byteSize" to jpegBytes.size.toLong(),
                "width" to width.toLong().coerceIn(64L, 1920L),
                "height" to height.toLong().coerceIn(64L, 1920L),
                "capturedAtMs" to capturedAtMs.coerceAtLeast(0L),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            ref.set(payload).await()
            Result.success(jpegBytes.size)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun clearRelayFrame(sessionId: String): Result<Unit> {
        var path = "users/unauthenticated/sessions/$sessionId/frames/latest"
        return try {
            val uid = requireUserId()
            val ref = userDoc(uid)
                .collection("sessions")
                .document(sessionId)
                .collection("frames")
                .document("latest")
            path = ref.path
            ref.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    fun observeLatestRelayFrame(sessionId: String): Flow<RelayedFrame?> = flow {
        val uid = requireUserId()
        val path = "users/$uid/sessions/$sessionId/frames/latest"
        emitAll(
            userDoc(uid)
                .collection("sessions")
                .document(sessionId)
                .collection("frames")
                .document("latest")
                .snapshots()
                .map { snap ->
                    if (!snap.exists()) null
                    else snap.toObject(
                        RelayedFrame::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .logFirestoreErrors(uid, OperationType.GET, path)
        )
    }

    suspend fun logCloudEvent(
        deviceId: String,
        sessionId: String?,
        eventType: String,
        severity: AuditSeverity,
        message: String
    ): Result<Unit> {
        val logId = "log-" + UUID.randomUUID().toString().replace("-", "").take(16)
        var path = "users/unauthenticated/connectionLogs/$logId"
        return try {
            val uid = requireUserId()
            val ref = userDoc(uid).collection("connectionLogs").document(logId)
            path = ref.path
            val sanitized = DiagnosticSanitizer.sanitize(message, maxLength = 380)
            val payload = mapOf(
                "userId" to uid,
                "deviceId" to deviceId.take(128),
                "sessionId" to sessionId?.take(128),
                "eventType" to eventType.take(64),
                "severity" to severity.name,
                "message" to sanitized,
                "createdAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null }
            ref.set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    private fun buildCloudLogsQuery(uid: String, severityFilter: String?): Query {
        val base = userDoc(uid).collection("connectionLogs")
        val filtered = if (!severityFilter.isNullOrBlank() && severityFilter != "ALL") {
            base.whereEqualTo("severity", severityFilter)
        } else {
            base
        }
        return filtered.orderBy("createdAt", Query.Direction.DESCENDING)
    }

    fun observeCloudLogs(
        severityFilter: String? = null,
        pageSize: Long = 20L
    ): Flow<CloudLogsPage> = flow {
        val uid = requireUserId()
        val path = "users/$uid/connectionLogs"
        emitAll(
            buildCloudLogsQuery(uid, severityFilter)
                .limit(pageSize)
                .snapshots()
                .map { snap ->
                    val items = snap.toObjects(
                        ConnectionAuditLog::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                    CloudLogsPage(
                        items = items,
                        lastSnapshot = snap.documents.lastOrNull(),
                        hasMore = snap.documents.size >= pageSize
                    )
                }
                .logFirestoreErrors(uid, OperationType.LIST, path)
        )
    }

    suspend fun fetchOlderCloudLogs(
        lastSnapshot: DocumentSnapshot,
        severityFilter: String? = null,
        pageSize: Long = 20L
    ): Result<CloudLogsPage> {
        var path = "users/unauthenticated/connectionLogs"
        return try {
            val uid = requireUserId()
            path = "users/$uid/connectionLogs"
            val snap = buildCloudLogsQuery(uid, severityFilter)
                .startAfter(lastSnapshot)
                .limit(pageSize)
                .get()
                .await()
            val items = snap.toObjects(
                ConnectionAuditLog::class.java,
                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
            )
            Result.success(
                CloudLogsPage(
                    items = items,
                    lastSnapshot = snap.documents.lastOrNull(),
                    hasMore = snap.documents.size >= pageSize
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.LIST, path)
            Result.failure(e)
        }
    }

    // --- Cloud Relay Viewer Presence ---

    suspend fun upsertViewerPresence(
        sessionId: String,
        viewerDeviceId: String,
        viewerDeviceName: String,
        transportMode: TransportMode = TransportMode.CLOUD_RELAY
    ): Result<Unit> {
        var path = "users/unauthenticated/sessions/$sessionId/viewers/$viewerDeviceId"
        return try {
            val uid = requireUserId()
            val ref = userDoc(uid)
                .collection("sessions")
                .document(sessionId)
                .collection("viewers")
                .document(viewerDeviceId)
            path = ref.path
            val safeMode = if (transportMode == TransportMode.LAN_STREAM) "LAN_STREAM" else "CLOUD_RELAY"
            val payload = mapOf(
                "userId" to uid,
                "viewerDeviceId" to viewerDeviceId.take(128),
                "viewerDeviceName" to viewerDeviceName.ifBlank { "Viewer" }.take(80),
                "transportMode" to safeMode,
                "lastSeenAt" to FieldValue.serverTimestamp()
            )
            ref.set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun removeViewerPresence(sessionId: String, viewerDeviceId: String): Result<Unit> {
        var path = "users/unauthenticated/sessions/$sessionId/viewers/$viewerDeviceId"
        return try {
            val uid = requireUserId()
            val ref = userDoc(uid)
                .collection("sessions")
                .document(sessionId)
                .collection("viewers")
                .document(viewerDeviceId)
            path = ref.path
            ref.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    fun observeViewerPresenceCount(sessionId: String): Flow<Int> = flow {
        val uid = requireUserId()
        val path = "users/$uid/sessions/$sessionId/viewers"
        emitAll(
            userDoc(uid)
                .collection("sessions")
                .document(sessionId)
                .collection("viewers")
                .orderBy("lastSeenAt", Query.Direction.DESCENDING)
                .limit(20)
                .snapshots()
                .map { snap ->
                    val cutoffMs = System.currentTimeMillis() - 45_000L
                    snap.toObjects(
                        ViewerPresence::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).count { (it.lastSeenAt?.toDate()?.time ?: System.currentTimeMillis()) >= cutoffMs }
                }
                .logFirestoreErrors(uid, OperationType.LIST, path)
        )
    }

    // --- WebRTC Signaling Exchange ---

    suspend fun publishSignalingAnswerWithCandidate(
        sessionId: String,
        answerSdp: String,
        senderDeviceId: String,
        sdpMid: String,
        sdpMLineIndex: Int,
        candidate: String
    ): Result<Unit> {
        var path = "users/unauthenticated/sessions/$sessionId"
        return try {
            val uid = requireUserId()
            val sessionRef = userDoc(uid).collection("sessions").document(sessionId)
            val candidateId = "ice-" + UUID.randomUUID().toString().replace("-", "").take(16)
            val iceRef = sessionRef.collection("iceCandidates").document(candidateId)
            path = sessionRef.path
            val icePayload = mapOf(
                "userId" to uid,
                "senderDeviceId" to senderDeviceId.take(128),
                "sdpMid" to sdpMid.take(64),
                "sdpMLineIndex" to sdpMLineIndex.toLong().coerceIn(0L, 32L),
                "candidate" to candidate.take(2048),
                "createdAt" to FieldValue.serverTimestamp()
            )
            db.batch().apply {
                update(
                    sessionRef,
                    mapOf(
                        "signalingAnswerSdp" to answerSdp.take(16_000),
                        "transportMode" to TransportMode.WEBRTC_SIGNALING.name,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                set(iceRef, icePayload)
            }.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun publishIceCandidate(
        sessionId: String,
        senderDeviceId: String,
        sdpMid: String,
        sdpMLineIndex: Int,
        candidate: String
    ): Result<Unit> {
        var path = "users/unauthenticated/sessions/$sessionId/iceCandidates"
        return try {
            val uid = requireUserId()
            val candidateId = "ice-" + UUID.randomUUID().toString().replace("-", "").take(16)
            val iceRef = userDoc(uid).collection("sessions").document(sessionId)
                .collection("iceCandidates").document(candidateId)
            path = iceRef.path
            val payload = mapOf(
                "userId" to uid,
                "senderDeviceId" to senderDeviceId.take(128),
                "sdpMid" to sdpMid.take(64),
                "sdpMLineIndex" to sdpMLineIndex.toLong().coerceIn(0L, 32L),
                "candidate" to candidate.take(2048),
                "createdAt" to FieldValue.serverTimestamp()
            )
            iceRef.set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    fun observeIceCandidates(sessionId: String): Flow<List<IceCandidateRecord>> = flow {
        val uid = requireUserId()
        val path = "users/$uid/sessions/$sessionId/iceCandidates"
        emitAll(
            userDoc(uid)
                .collection("sessions")
                .document(sessionId)
                .collection("iceCandidates")
                .orderBy("createdAt", Query.Direction.ASCENDING)
                .limit(50)
                .snapshots()
                .map { snap ->
                    snap.toObjects(
                        IceCandidateRecord::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .logFirestoreErrors(uid, OperationType.LIST, path)
        )
    }

    // --- Cloud Settings Sync ---

    suspend fun saveUserSettings(prefs: LocalAppPreferences): Result<Unit> {
        var path = "users/unauthenticated/settings/preferences"
        return try {
            val uid = requireUserId()
            val ref = userDoc(uid).collection("settings").document("preferences")
            path = ref.path
            val updates = mapOf(
                "preferredQuality" to prefs.qualityPreset.name,
                "targetFps" to prefs.targetFps.toLong().coerceIn(15L, 60L),
                "matrixRainEnabled" to prefs.matrixRainEnabled,
                "animationMode" to prefs.animationMode.name,
                "themePreset" to prefs.themePreset.name,
                "notificationsEnabled" to prefs.notificationsEnabled,
                "autoReconnectEnabled" to prefs.autoReconnect,
                "audioSharingEnabled" to prefs.audioSharingEnabled,
                "diagnosticsOverlayEnabled" to prefs.diagnosticsOverlay,
                "strictPairingOnly" to prefs.strictPairingOnly,
                "customDeviceName" to prefs.customDeviceName.take(80),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            val updatedExisting = if (initializedSettings.contains(uid)) {
                try {
                    ref.update(updates).await()
                    true
                } catch (e: FirebaseFirestoreException) {
                    if (e.code == FirebaseFirestoreException.Code.NOT_FOUND) {
                        initializedSettings.remove(uid)
                        false
                    } else throw e
                }
            } else {
                val snap = ref.get().await()
                if (snap.exists()) {
                    ref.update(updates).await()
                    initializedSettings.add(uid)
                    true
                } else false
            }
            if (!updatedExisting) {
                val payload = updates + mapOf(
                    "userId" to uid,
                    "createdAt" to FieldValue.serverTimestamp()
                )
                ref.set(payload).await()
                initializedSettings.add(uid)
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    fun observeUserSettings(): Flow<UserSettingsCloud?> = flow {
        val uid = requireUserId()
        val path = "users/$uid/settings/preferences"
        emitAll(
            userDoc(uid)
                .collection("settings")
                .document("preferences")
                .snapshots()
                .map { snap ->
                    if (!snap.exists()) null
                    else snap.toObject(
                        UserSettingsCloud::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .logFirestoreErrors(uid, OperationType.GET, path)
        )
    }

    // --- Cloud History Auto-Cleanup ---

    suspend fun pruneOldHistory(olderThanMs: Long = 24L * 60L * 60L * 1000L): Result<Int> {
        var path = "users/unauthenticated/sessions"
        return try {
            val uid = requireUserId()
            val cutoffMs = System.currentTimeMillis() - olderThanMs
            val refsToDelete = mutableListOf<DocumentReference>()
            var prunedPrimaryDocs = 0

            val sessionsRef = userDoc(uid).collection("sessions")
            path = sessionsRef.path
            val baseSessionsQuery = sessionsRef.whereIn(
                "status",
                listOf(
                    SessionStatus.ENDED.name,
                    SessionStatus.DENIED.name,
                    SessionStatus.REVOKED.name
                )
            )
            val sessionsQuery = if (olderThanMs > 0L) {
                baseSessionsQuery.whereLessThan("updatedAt", Timestamp(Date(cutoffMs)))
            } else {
                baseSessionsQuery.orderBy("updatedAt", Query.Direction.ASCENDING)
            }
            val sessionsSnap = sessionsQuery.limit(100).get().await()
            for (doc in sessionsSnap.documents) {
                refsToDelete += doc.reference.collection("frames").document("latest")
                refsToDelete += doc.reference.collection("annotations").document("live")
                refsToDelete += doc.reference
                prunedPrimaryDocs++
            }

            val codesRef = userDoc(uid).collection("pairingCodes")
            path = codesRef.path
            val codesSnap = codesRef
                .whereIn(
                    "status",
                    listOf(
                        PairingCodeStatus.EXPIRED.name,
                        PairingCodeStatus.REVOKED.name,
                        PairingCodeStatus.CLAIMED.name
                    )
                )
                .orderBy("expiresAt", Query.Direction.ASCENDING)
                .limit(100)
                .get()
                .await()
            for (doc in codesSnap.documents) {
                val status = doc.getString("status") ?: continue
                val expiresMs = doc.getTimestamp("expiresAt")?.toDate()?.time ?: Long.MAX_VALUE
                val isStale = status == PairingCodeStatus.EXPIRED.name ||
                    status == PairingCodeStatus.REVOKED.name ||
                    (status == PairingCodeStatus.CLAIMED.name && expiresMs < cutoffMs)
                if (isStale) {
                    refsToDelete += doc.reference
                    prunedPrimaryDocs++
                }
            }

            if (refsToDelete.isNotEmpty()) {
                refsToDelete.chunked(400).forEach { chunk ->
                    val batch = db.batch()
                    chunk.forEach { batch.delete(it) }
                    batch.commit().await()
                }
            }

            Result.success(prunedPrimaryDocs)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    // --- Live AR Laser Pointer & Drawing Annotations ---

    suspend fun publishArAnnotations(
        sessionId: String,
        senderDeviceId: String,
        payloadJson: String
    ): Result<Unit> {
        var path = "users/unauthenticated/sessions/$sessionId/annotations/live"
        return try {
            val uid = requireUserId()
            val ref = userDoc(uid)
                .collection("sessions")
                .document(sessionId)
                .collection("annotations")
                .document("live")
            path = ref.path
            val payload = mapOf(
                "userId" to uid,
                "senderDeviceId" to senderDeviceId.take(128),
                "payloadJson" to payloadJson.take(24_000),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            ref.set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun clearArAnnotations(sessionId: String): Result<Unit> {
        var path = "users/unauthenticated/sessions/$sessionId/annotations/live"
        return try {
            val uid = requireUserId()
            val ref = userDoc(uid)
                .collection("sessions")
                .document(sessionId)
                .collection("annotations")
                .document("live")
            path = ref.path
            ref.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    fun observeArAnnotations(sessionId: String): Flow<com.example.streaming.ArAnnotationPayload> = flow {
        val uid = requireUserId()
        val path = "users/$uid/sessions/$sessionId/annotations/live"
        emitAll(
            userDoc(uid)
                .collection("sessions")
                .document(sessionId)
                .collection("annotations")
                .document("live")
                .snapshots()
                .map { snap ->
                    if (!snap.exists()) com.example.streaming.ArAnnotationPayload()
                    else com.example.streaming.ArAnnotationCodec.decode(snap.getString("payloadJson"))
                }
                .logFirestoreErrors(uid, OperationType.GET, path)
        )
    }
}
