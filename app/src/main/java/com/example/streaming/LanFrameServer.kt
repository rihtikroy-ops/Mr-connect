package com.example.streaming

import android.util.Log
import com.example.core.CryptoUtils
import com.example.core.LanFrameCipher
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference

private const val TAG = "LanFrameServer"
private const val MAGIC_HEADER_V2 = 0x4D524332 // "MRC2" (AES-256-GCM encrypted)
private const val FRAME_TYPE_JPEG = 1
private const val FRAME_TYPE_HEARTBEAT = 2
private const val FRAME_TYPE_AUDIO = 3
private const val FRAME_TYPE_H264 = 4
private const val MAX_FRAME_BYTES = 2 * 1024 * 1024 // 2 MB cap
private const val MAX_AUDIO_BYTES = 64 * 1024

/**
 * Authenticated, AES-256-GCM encrypted local-network TCP frame & audio server.
 * Protocol MRC2:
 *   1. Client sends MAGIC_HEADER_V2 (4 bytes).
 *   2. Server responds with byte(1) + 16-byte random connection salt.
 *   3. Client computes proof = SHA-256(SHA-256(sessionToken) + ":" + hex(salt)) and sends it.
 *      Neither the raw session token nor its bare hash crosses the wire.
 *   4. Server verifies proof in constant time and sends byte(1) on success.
 *   5. Every JPEG & PCM audio packet is encrypted with AES-256-GCM using a fresh 12-byte IV,
 *      with AAD binding (packetType, seq, timestampMs).
 */
class LanFrameServer(
    private val expectedTokenHash: String,
    private val onViewerCountChanged: (Int) -> Unit
) {
    private val running = AtomicBoolean(false)
    private var serverSocket: ServerSocket? = null
    private val clients = CopyOnWriteArrayList<ClientSession>()
    private val latestFrame = AtomicReference<ByteArray?>(null)
    private val seqGenerator = AtomicLong(0L)
    private var acceptThread: Thread? = null

    var port: Int = -1
        private set

    fun start(): String? {
        if (!running.compareAndSet(false, true)) return localEndpoint()
        return try {
            val socket = ServerSocket(0)
            serverSocket = socket
            port = socket.localPort
            acceptThread = Thread({
                while (running.get()) {
                    try {
                        val clientSocket = socket.accept()
                        clientSocket.tcpNoDelay = true
                        handleIncomingClient(clientSocket)
                    } catch (e: Exception) {
                        if (running.get()) {
                            Log.w(TAG, "Accept error: ${e.message}")
                        }
                    }
                }
            }, "MRConnect-LanAccept").apply {
                isDaemon = true
                start()
            }
            localEndpoint()
        } catch (e: Exception) {
            running.set(false)
            Log.e(TAG, "Failed to start LAN frame server", e)
            null
        }
    }

    private fun handleIncomingClient(socket: Socket) {
        Thread({
            var session: ClientSession? = null
            try {
                socket.soTimeout = 10_000
                val input = DataInputStream(BufferedInputStream(socket.getInputStream()))
                val output = DataOutputStream(BufferedOutputStream(socket.getOutputStream()))

                val magic = input.readInt()
                if (magic != MAGIC_HEADER_V2) {
                    socket.close()
                    return@Thread
                }

                // Challenge-response handshake with per-connection random 16-byte salt
                val salt = LanFrameCipher.generateSalt()
                val saltHex = bytesToHex(salt)
                output.writeByte(1)
                output.write(salt)
                output.flush()

                val proofLen = input.readInt()
                if (proofLen != 64) {
                    output.writeByte(0)
                    output.flush()
                    socket.close()
                    return@Thread
                }
                val proofBytes = ByteArray(proofLen)
                input.readFully(proofBytes)
                val providedProof = String(proofBytes, Charsets.UTF_8)
                val expectedProof = CryptoUtils.sha256Hex("$expectedTokenHash:$saltHex")

                if (!CryptoUtils.constantTimeEquals(providedProof, expectedProof)) {
                    output.writeByte(0) // Unauthorized
                    output.flush()
                    socket.close()
                    Log.w(TAG, "Rejected unauthorized LAN viewer connection.")
                    return@Thread
                }

                output.writeByte(1) // Authorized & AES-256-GCM active
                output.flush()

                val cipher = LanFrameCipher(expectedTokenHash, salt)
                session = ClientSession(socket, output, cipher)
                clients.add(session)
                onViewerCountChanged(clients.size)

                // Immediately send most recent captured frame if present
                latestFrame.get()?.let { frame ->
                    sendEncryptedPacket(session, FRAME_TYPE_JPEG, seqGenerator.incrementAndGet(), System.currentTimeMillis(), frame)
                }

                // Wait for EOF / heartbeat ack from viewer
                socket.soTimeout = 20_000
                while (running.get() && !socket.isClosed) {
                    val ping = input.read()
                    if (ping == -1) break
                    if (ping == FRAME_TYPE_HEARTBEAT) {
                        synchronized(session.lock) {
                            output.writeByte(FRAME_TYPE_HEARTBEAT)
                            output.flush()
                        }
                    }
                }
            } catch (_: Exception) {
                // Client disconnected or timed out
            } finally {
                session?.let {
                    clients.remove(it)
                    onViewerCountChanged(clients.size)
                }
                runCatching { socket.close() }
            }
        }, "MRConnect-LanClient").apply {
            isDaemon = true
            start()
        }
    }

    fun broadcastFrame(jpegBytes: ByteArray, timestampMs: Long) {
        if (!running.get() || jpegBytes.isEmpty() || jpegBytes.size > MAX_FRAME_BYTES) return
        latestFrame.set(jpegBytes)
        val seq = seqGenerator.incrementAndGet()
        for (client in clients) {
            if (!sendEncryptedPacket(client, FRAME_TYPE_JPEG, seq, timestampMs, jpegBytes)) {
                clients.remove(client)
                runCatching { client.socket.close() }
                onViewerCountChanged(clients.size)
            }
        }
    }

    fun broadcastH264Frame(naluBytes: ByteArray, width: Int, height: Int, timestampMs: Long) {
        if (!running.get() || clients.isEmpty() || naluBytes.isEmpty() || naluBytes.size + 4 > MAX_FRAME_BYTES) return
        val packed = ByteArray(4 + naluBytes.size)
        packed[0] = ((width ushr 8) and 0xFF).toByte()
        packed[1] = (width and 0xFF).toByte()
        packed[2] = ((height ushr 8) and 0xFF).toByte()
        packed[3] = (height and 0xFF).toByte()
        System.arraycopy(naluBytes, 0, packed, 4, naluBytes.size)
        val seq = seqGenerator.incrementAndGet()
        for (client in clients) {
            if (!sendEncryptedPacket(client, FRAME_TYPE_H264, seq, timestampMs, packed)) {
                clients.remove(client)
                runCatching { client.socket.close() }
                onViewerCountChanged(clients.size)
            }
        }
    }

    fun broadcastAudio(pcmBytes: ByteArray, timestampMs: Long) {
        if (!running.get() || clients.isEmpty() || pcmBytes.isEmpty() || pcmBytes.size > MAX_AUDIO_BYTES) return
        val seq = seqGenerator.incrementAndGet()
        for (client in clients) {
            if (!sendEncryptedPacket(client, FRAME_TYPE_AUDIO, seq, timestampMs, pcmBytes)) {
                clients.remove(client)
                runCatching { client.socket.close() }
                onViewerCountChanged(clients.size)
            }
        }
    }

    private fun sendEncryptedPacket(
        client: ClientSession,
        packetType: Int,
        seq: Long,
        timestampMs: Long,
        plaintext: ByteArray
    ): Boolean {
        return try {
            val (iv, ciphertext) = client.cipher.encrypt(packetType, seq, timestampMs, plaintext)
            synchronized(client.lock) {
                client.output.writeByte(packetType)
                client.output.writeLong(seq)
                client.output.writeLong(timestampMs)
                client.output.write(iv)
                client.output.writeInt(ciphertext.size)
                client.output.write(ciphertext)
                client.output.flush()
            }
            true
        } catch (_: Exception) {
            false
        }
    }

    fun stop() {
        running.set(false)
        for (client in clients) {
            runCatching { client.socket.close() }
        }
        clients.clear()
        onViewerCountChanged(0)
        runCatching { serverSocket?.close() }
        serverSocket = null
        latestFrame.set(null)
    }

    fun localEndpoint(): String? {
        if (port <= 0) return null
        val ip = findLocalIpv4() ?: return null
        return "$ip:$port"
    }

    private fun findLocalIpv4(): String? {
        return try {
            val interfaces = NetworkInterface.getNetworkInterfaces() ?: return null
            for (iface in interfaces) {
                if (!iface.isUp || iface.isLoopback) continue
                for (addr in iface.inetAddresses) {
                    if (addr is Inet4Address && !addr.isLoopbackAddress) {
                        val ip = addr.hostAddress ?: continue
                        if (ip.startsWith("192.168.") || ip.startsWith("10.") || ip.startsWith("172.")) {
                            return ip
                        }
                    }
                }
            }
            null
        } catch (_: Exception) {
            null
        }
    }

    private fun bytesToHex(bytes: ByteArray): String {
        val hexChars = "0123456789abcdef"
        val chars = CharArray(bytes.size * 2)
        for (i in bytes.indices) {
            val v = bytes[i].toInt() and 0xFF
            chars[i * 2] = hexChars[v ushr 4]
            chars[i * 2 + 1] = hexChars[v and 0x0F]
        }
        return String(chars)
    }

    private class ClientSession(
        val socket: Socket,
        val output: DataOutputStream,
        val cipher: LanFrameCipher,
        val lock: Any = Any()
    )
}
