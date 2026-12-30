package com.example.streaming

import android.content.Context
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import org.webrtc.DataChannel
import org.webrtc.DefaultVideoDecoderFactory
import org.webrtc.DefaultVideoEncoderFactory
import org.webrtc.EglBase
import org.webrtc.IceCandidate
import org.webrtc.MediaConstraints
import org.webrtc.MediaStream
import org.webrtc.PeerConnection
import org.webrtc.PeerConnectionFactory
import org.webrtc.RtpReceiver
import org.webrtc.SdpObserver
import org.webrtc.SessionDescription
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.nio.ByteBuffer
import java.security.SecureRandom
import kotlin.coroutines.resume

private const val TAG = "WebRtcPeerEngine"

data class TurnServerConfig(
    val turnUrl: String = "",
    val username: String = "",
    val password: String = ""
)

data class WebRtcDiagnosticsState(
    val nativeLoaded: Boolean = false,
    val iceConnectionState: String = "NEW",
    val signalingState: String = "STABLE",
    val publicMappedEndpoint: String? = null,
    val turnConfigured: Boolean = false,
    val gatheredCandidatesCount: Int = 0
)

/**
 * Lightweight RFC 5389 STUN Binding probe so MR Connect can verify real NAT reflexive
 * IP:Port reachability across cellular/Wi-Fi networks even before native media streams start.
 */
object StunBindingProbe {
    private val MAGIC_COOKIE = 0x2112A442

    suspend fun discoverMappedAddress(
        stunHost: String = "stun.l.google.com",
        stunPort: Int = 19302
    ): String? = withContext(Dispatchers.IO) {
        var socket: DatagramSocket? = null
        try {
            socket = DatagramSocket()
            socket.soTimeout = 2_500
            val txId = ByteArray(12).also { SecureRandom().nextBytes(it) }
            val req = ByteBuffer.allocate(20).apply {
                putShort(0x0001) // Binding Request
                putShort(0)      // Message Length
                putInt(MAGIC_COOKIE)
                put(txId)
            }.array()
            val addr = InetAddress.getByName(stunHost)
            socket.send(DatagramPacket(req, req.size, addr, stunPort))

            val respBuf = ByteArray(512)
            val respPacket = DatagramPacket(respBuf, respBuf.size)
            socket.receive(respPacket)
            parseMappedAddress(respBuf, respPacket.length, txId)
        } catch (e: Exception) {
            Log.w(TAG, "STUN probe failed: ${e.message}")
            null
        } finally {
            runCatching { socket?.close() }
        }
    }

    internal fun parseMappedAddress(buf: ByteArray, len: Int, expectedTxId: ByteArray): String? {
        if (len < 20) return null
        val bb = ByteBuffer.wrap(buf, 0, len)
        val msgType = bb.short.toInt() and 0xFFFF
        val msgLen = bb.short.toInt() and 0xFFFF
        val cookie = bb.int
        if (msgType != 0x0101 || cookie != MAGIC_COOKIE) return null
        val rxTxId = ByteArray(12)
        bb.get(rxTxId)
        if (!rxTxId.contentEquals(expectedTxId)) return null

        val endOffset = minOf(len, 20 + msgLen)
        while (bb.position() + 4 <= endOffset) {
            val attrType = bb.short.toInt() and 0xFFFF
            val attrLen = bb.short.toInt() and 0xFFFF
            if (bb.position() + attrLen > endOffset) break
            if ((attrType == 0x0020 || attrType == 0x0001) && attrLen >= 8) {
                bb.get() // reserved
                val family = bb.get().toInt() and 0xFF
                val rawPort = bb.short.toInt() and 0xFFFF
                if (family == 0x01) {
                    val port = if (attrType == 0x0020) rawPort xor (MAGIC_COOKIE ushr 16) else rawPort
                    val ipBytes = ByteArray(4)
                    bb.get(ipBytes)
                    if (attrType == 0x0020) {
                        val cookieBytes = ByteBuffer.allocate(4).putInt(MAGIC_COOKIE).array()
                        for (i in 0..3) ipBytes[i] = (ipBytes[i].toInt() xor cookieBytes[i].toInt()).toByte()
                    }
                    val ip = ipBytes.joinToString(".") { (it.toInt() and 0xFF).toString() }
                    return "$ip:$port"
                }
            } else {
                val padded = (attrLen + 3) and 3.inv()
                bb.position(minOf(endOffset, bb.position() + padded))
            }
        }
        return null
    }
}

/**
 * Native WebRTC PeerConnection engine (using io.getstream:stream-webrtc-android)
 * with STUN + configurable TURN ICE servers, SDP offer/answer generation, ICE gathering,
 * and safe fallback guards for Robolectric JVM test runs.
 */
class WebRtcPeerEngine(
    private val appContext: Context,
    private val onLocalIceCandidate: (sdpMid: String, sdpMLineIndex: Int, candidate: String) -> Unit
) {
    private val _diagnostics = MutableStateFlow(WebRtcDiagnosticsState())
    val diagnostics: StateFlow<WebRtcDiagnosticsState> = _diagnostics.asStateFlow()

    private var eglBase: EglBase? = null
    private var factory: PeerConnectionFactory? = null
    private var peerConnection: PeerConnection? = null
    private var dataChannel: DataChannel? = null

    fun ensureInitialized(): Boolean {
        if (factory != null) return true
        return try {
            val egl = EglBase.create()
            eglBase = egl
            PeerConnectionFactory.initialize(
                PeerConnectionFactory.InitializationOptions.builder(appContext)
                    .setEnableInternalTracer(false)
                    .createInitializationOptions()
            )
            factory = PeerConnectionFactory.builder()
                .setVideoEncoderFactory(DefaultVideoEncoderFactory(egl.eglBaseContext, true, true))
                .setVideoDecoderFactory(DefaultVideoDecoderFactory(egl.eglBaseContext))
                .createPeerConnectionFactory()
            _diagnostics.value = _diagnostics.value.copy(nativeLoaded = true)
            true
        } catch (t: Throwable) {
            Log.w(TAG, "Native libwebrtc factory unavailable in this runtime: ${t.message}")
            _diagnostics.value = _diagnostics.value.copy(nativeLoaded = false)
            false
        }
    }

    private fun openPeerConnection(turnConfig: TurnServerConfig): PeerConnection? {
        if (!ensureInitialized()) return null
        val f = factory ?: return null
        runCatching { peerConnection?.close() }

        val iceServers = mutableListOf(
            PeerConnection.IceServer.builder("stun:stun.l.google.com:19302").createIceServer(),
            PeerConnection.IceServer.builder("stun:stun1.l.google.com:19302").createIceServer()
        )
        val cleanTurn = turnConfig.turnUrl.trim()
        val hasTurn = cleanTurn.startsWith("turn:", ignoreCase = true) ||
            cleanTurn.startsWith("turns:", ignoreCase = true) ||
            cleanTurn.startsWith("stun:", ignoreCase = true)
        if (hasTurn) {
            val builder = PeerConnection.IceServer.builder(cleanTurn)
            if (turnConfig.username.isNotBlank()) builder.setUsername(turnConfig.username.trim())
            if (turnConfig.password.isNotBlank()) builder.setPassword(turnConfig.password)
            iceServers.add(builder.createIceServer())
        }
        _diagnostics.value = _diagnostics.value.copy(turnConfigured = hasTurn, gatheredCandidatesCount = 0)

        val rtcConfig = PeerConnection.RTCConfiguration(iceServers).apply {
            sdpSemantics = PeerConnection.SdpSemantics.UNIFIED_PLAN
            continualGatheringPolicy = PeerConnection.ContinualGatheringPolicy.GATHER_CONTINUALLY
        }

        val observer = object : PeerConnection.Observer {
            override fun onSignalingChange(state: PeerConnection.SignalingState?) {
                _diagnostics.value = _diagnostics.value.copy(signalingState = state?.name ?: "UNKNOWN")
            }

            override fun onIceConnectionChange(state: PeerConnection.IceConnectionState?) {
                _diagnostics.value = _diagnostics.value.copy(iceConnectionState = state?.name ?: "UNKNOWN")
            }

            override fun onIceConnectionReceivingChange(receiving: Boolean) = Unit
            override fun onIceGatheringChange(state: PeerConnection.IceGatheringState?) = Unit
            override fun onIceCandidate(candidate: IceCandidate?) {
                if (candidate == null) return
                _diagnostics.value = _diagnostics.value.copy(
                    gatheredCandidatesCount = _diagnostics.value.gatheredCandidatesCount + 1
                )
                onLocalIceCandidate(
                    candidate.sdpMid ?: "0",
                    candidate.sdpMLineIndex,
                    candidate.sdp
                )
            }

            override fun onIceCandidatesRemoved(candidates: Array<out IceCandidate>?) = Unit
            override fun onAddStream(stream: MediaStream?) = Unit
            override fun onRemoveStream(stream: MediaStream?) = Unit
            override fun onDataChannel(dc: DataChannel?) {
                dataChannel = dc
            }
            override fun onRenegotiationNeeded() = Unit
            override fun onAddTrack(receiver: RtpReceiver?, streams: Array<out MediaStream>?) = Unit
        }

        return f.createPeerConnection(rtcConfig, observer)?.also { pc ->
            peerConnection = pc
            runCatching {
                dataChannel = pc.createDataChannel("mrconnect-control", DataChannel.Init().apply { ordered = true })
            }
        }
    }

    suspend fun createHostOfferSdp(turnConfig: TurnServerConfig): String? = withContext(Dispatchers.IO) {
        val pc = openPeerConnection(turnConfig) ?: return@withContext null
        val constraints = MediaConstraints().apply {
            mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveVideo", "false"))
            mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveAudio", "false"))
        }
        val offer = suspendCancellableCoroutine<SessionDescription?> { cont ->
            pc.createOffer(object : SdpObserver {
                override fun onCreateSuccess(sdp: SessionDescription?) { cont.resume(sdp) }
                override fun onCreateFailure(err: String?) { cont.resume(null) }
                override fun onSetSuccess() = Unit
                override fun onSetFailure(err: String?) = Unit
            }, constraints)
        } ?: return@withContext null

        val setOk = suspendCancellableCoroutine<Boolean> { cont ->
            pc.setLocalDescription(object : SdpObserver {
                override fun onCreateSuccess(sdp: SessionDescription?) = Unit
                override fun onCreateFailure(err: String?) = Unit
                override fun onSetSuccess() { cont.resume(true) }
                override fun onSetFailure(err: String?) { cont.resume(false) }
            }, offer)
        }
        if (setOk) offer.description else null
    }

    suspend fun acceptOfferAndCreateAnswerSdp(
        offerSdp: String,
        turnConfig: TurnServerConfig
    ): String? = withContext(Dispatchers.IO) {
        val pc = openPeerConnection(turnConfig) ?: return@withContext null
        val remoteOk = suspendCancellableCoroutine<Boolean> { cont ->
            pc.setRemoteDescription(object : SdpObserver {
                override fun onCreateSuccess(sdp: SessionDescription?) = Unit
                override fun onCreateFailure(err: String?) = Unit
                override fun onSetSuccess() { cont.resume(true) }
                override fun onSetFailure(err: String?) { cont.resume(false) }
            }, SessionDescription(SessionDescription.Type.OFFER, offerSdp))
        }
        if (!remoteOk) return@withContext null

        val answer = suspendCancellableCoroutine<SessionDescription?> { cont ->
            pc.createAnswer(object : SdpObserver {
                override fun onCreateSuccess(sdp: SessionDescription?) { cont.resume(sdp) }
                override fun onCreateFailure(err: String?) { cont.resume(null) }
                override fun onSetSuccess() = Unit
                override fun onSetFailure(err: String?) = Unit
            }, MediaConstraints())
        } ?: return@withContext null

        val localOk = suspendCancellableCoroutine<Boolean> { cont ->
            pc.setLocalDescription(object : SdpObserver {
                override fun onCreateSuccess(sdp: SessionDescription?) = Unit
                override fun onCreateFailure(err: String?) = Unit
                override fun onSetSuccess() { cont.resume(true) }
                override fun onSetFailure(err: String?) { cont.resume(false) }
            }, answer)
        }
        if (localOk) answer.description else null
    }

    fun applyRemoteAnswerSdp(answerSdp: String) {
        val pc = peerConnection ?: return
        runCatching {
            pc.setRemoteDescription(object : SdpObserver {
                override fun onCreateSuccess(sdp: SessionDescription?) = Unit
                override fun onCreateFailure(err: String?) = Unit
                override fun onSetSuccess() = Unit
                override fun onSetFailure(err: String?) = Unit
            }, SessionDescription(SessionDescription.Type.ANSWER, answerSdp))
        }
    }

    fun addRemoteIceCandidate(sdpMid: String, sdpMLineIndex: Int, candidate: String) {
        val pc = peerConnection ?: return
        runCatching {
            pc.addIceCandidate(IceCandidate(sdpMid, sdpMLineIndex, candidate))
        }
    }

    suspend fun probePublicEndpoint(): String? {
        val mapped = StunBindingProbe.discoverMappedAddress()
        _diagnostics.value = _diagnostics.value.copy(publicMappedEndpoint = mapped)
        return mapped
    }

    fun close() {
        runCatching { dataChannel?.close() }
        dataChannel = null
        runCatching { peerConnection?.close() }
        peerConnection = null
    }

    fun release() {
        close()
        runCatching { factory?.dispose() }
        factory = null
        runCatching { eglBase?.release() }
        eglBase = null
    }
}
