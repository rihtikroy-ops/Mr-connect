package com.example.streaming

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.ImageFormat
import android.media.Image
import android.media.ImageReader
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.os.Bundle
import android.util.Log
import java.nio.ByteBuffer

private const val TAG = "H264StreamCodec"
private const val MIME_AVC = MediaFormat.MIMETYPE_VIDEO_AVC

/**
 * Pure Kotlin ARGB Bitmap <-> NV12/YUV420 conversion and hardware MediaCodec H.264 wrapper.
 * Supports safe automatic fallback to JPEG whenever hardware AVC encoding/decoding is unavailable.
 */
object YuvColorConverter {

    fun bitmapToNv12(bitmap: Bitmap): ByteArray {
        val w = bitmap.width
        val h = bitmap.height
        val argb = IntArray(w * h)
        bitmap.getPixels(argb, 0, w, 0, 0, w, h)
        return argbToNv12(argb, w, h)
    }

    fun argbToNv12(argb: IntArray, width: Int, height: Int): ByteArray {
        val ySize = width * height
        val uvSize = (width * height) / 2
        val nv12 = ByteArray(ySize + uvSize)
        var yIndex = 0
        var uvIndex = ySize

        for (j in 0 until height) {
            for (i in 0 until width) {
                val c = argb[j * width + i]
                val r = (c shr 16) and 0xFF
                val g = (c shr 8) and 0xFF
                val b = c and 0xFF

                val y = ((66 * r + 129 * g + 25 * b + 128) shr 8) + 16
                nv12[yIndex++] = y.coerceIn(0, 255).toByte()

                if ((j and 1) == 0 && (i and 1) == 0 && uvIndex + 1 < nv12.size) {
                    val u = ((-38 * r - 74 * g + 112 * b + 128) shr 8) + 128
                    val v = ((112 * r - 94 * g - 18 * b + 128) shr 8) + 128
                    nv12[uvIndex++] = u.coerceIn(0, 255).toByte()
                    nv12[uvIndex++] = v.coerceIn(0, 255).toByte()
                }
            }
        }
        return nv12
    }

    fun yuv420ImageToBitmap(image: Image): Bitmap? {
        val width = image.width
        val height = image.height
        if (width <= 0 || height <= 0 || image.planes.size < 3) return null

        val yPlane = image.planes[0]
        val uPlane = image.planes[1]
        val vPlane = image.planes[2]

        val yBuf = yPlane.buffer
        val uBuf = uPlane.buffer
        val vBuf = vPlane.buffer

        val yRowStride = yPlane.rowStride
        val yPixStride = yPlane.pixelStride
        val uvRowStride = uPlane.rowStride
        val uvPixStride = uPlane.pixelStride

        val argb = IntArray(width * height)
        for (j in 0 until height) {
            val yRowOffset = j * yRowStride
            val uvRowOffset = (j / 2) * uvRowStride
            for (i in 0 until width) {
                val yVal = (yBuf.get(yRowOffset + i * yPixStride).toInt() and 0xFF) - 16
                val uvOffset = uvRowOffset + (i / 2) * uvPixStride
                val uVal = (uBuf.get(uvOffset).toInt() and 0xFF) - 128
                val vVal = (vBuf.get(uvOffset).toInt() and 0xFF) - 128

                val yC = if (yVal < 0) 0 else 1192 * yVal
                val r = (yC + 1634 * vVal) shr 10
                val g = (yC - 833 * vVal - 400 * uVal) shr 10
                val b = (yC + 2066 * uVal) shr 10

                argb[j * width + i] = Color.rgb(
                    r.coerceIn(0, 255),
                    g.coerceIn(0, 255),
                    b.coerceIn(0, 255)
                )
            }
        }
        return Bitmap.createBitmap(argb, width, height, Bitmap.Config.ARGB_8888)
    }
}

/**
 * Hardware/Platform AVC (H.264) byte-buffer encoder emitting Annex-B frames.
 * Automatically captures SPS/PPS codec config and prepends it to IDR keyframes so
 * newly connected LAN viewers can decode immediately.
 */
class H264VideoEncoder(
    val width: Int,
    val height: Int,
    private val initialBitrateBps: Int,
    private val fps: Int
) {
    private var codec: MediaCodec? = null
    private var spsPpsConfig: ByteArray? = null
    private var ptsUs: Long = 0L
    private var frameCount: Long = 0L
    var isInitialized: Boolean = false
        private set

    init {
        isInitialized = initializeCodec()
    }

    private fun initializeCodec(): Boolean {
        return try {
            val format = MediaFormat.createVideoFormat(MIME_AVC, width, height).apply {
                setInteger(
                    MediaFormat.KEY_COLOR_FORMAT,
                    MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible
                )
                setInteger(MediaFormat.KEY_BIT_RATE, initialBitrateBps.coerceIn(250_000, 8_000_000))
                setInteger(MediaFormat.KEY_FRAME_RATE, fps.coerceIn(10, 60))
                setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 2)
                setInteger(MediaFormat.KEY_BITRATE_MODE, MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_VBR)
            }
            val c = MediaCodec.createEncoderByType(MIME_AVC)
            c.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            c.start()
            codec = c
            true
        } catch (e: Exception) {
            Log.w(TAG, "Hardware H.264 encoder unavailable (${width}x${height}): ${e.message}")
            release()
            false
        }
    }

    fun updateBitrate(newBitrateBps: Int) {
        val c = codec ?: return
        runCatching {
            val params = Bundle().apply {
                putInt(MediaCodec.PARAMETER_KEY_VIDEO_BITRATE, newBitrateBps.coerceIn(250_000, 8_000_000))
            }
            c.setParameters(params)
        }
    }

    fun requestKeyFrame() {
        val c = codec ?: return
        runCatching {
            val params = Bundle().apply {
                putInt(MediaCodec.PARAMETER_KEY_REQUEST_SYNC_FRAME, 0)
            }
            c.setParameters(params)
        }
    }

    fun encodeFrame(bitmap: Bitmap): ByteArray? {
        val c = codec ?: return null
        if (!isInitialized || bitmap.width != width || bitmap.height != height) return null
        return try {
            val nv12 = YuvColorConverter.bitmapToNv12(bitmap)
            val inputIdx = c.dequeueInputBuffer(8_000L)
            if (inputIdx >= 0) {
                val inputBuf = c.getInputBuffer(inputIdx)
                if (inputBuf != null) {
                    inputBuf.clear()
                    val toCopy = minOf(nv12.size, inputBuf.remaining())
                    inputBuf.put(nv12, 0, toCopy)
                    c.queueInputBuffer(inputIdx, 0, toCopy, ptsUs, 0)
                    ptsUs += (1_000_000L / fps.coerceIn(10, 60))
                    frameCount++
                    if (frameCount % (fps.coerceIn(10, 60) * 2L) == 0L) {
                        requestKeyFrame()
                    }
                }
            }

            val info = MediaCodec.BufferInfo()
            val outChunks = mutableListOf<ByteArray>()
            while (true) {
                val outIdx = c.dequeueOutputBuffer(info, 4_000L)
                when {
                    outIdx == MediaCodec.INFO_TRY_AGAIN_LATER -> break
                    outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        val fmt = c.outputFormat
                        val csd0 = fmt.getByteBuffer("csd-0")
                        val csd1 = fmt.getByteBuffer("csd-1")
                        spsPpsConfig = combineCsd(csd0, csd1)
                    }
                    outIdx >= 0 -> {
                        val outBuf = c.getOutputBuffer(outIdx)
                        if (outBuf != null && info.size > 0) {
                            val bytes = ByteArray(info.size)
                            outBuf.position(info.offset)
                            outBuf.limit(info.offset + info.size)
                            outBuf.get(bytes)

                            if ((info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0) {
                                spsPpsConfig = bytes
                            } else if ((info.flags and MediaCodec.BUFFER_FLAG_KEY_FRAME) != 0 && spsPpsConfig != null) {
                                val cfg = spsPpsConfig!!
                                val combined = ByteArray(cfg.size + bytes.size)
                                System.arraycopy(cfg, 0, combined, 0, cfg.size)
                                System.arraycopy(bytes, 0, combined, cfg.size, bytes.size)
                                outChunks.add(combined)
                            } else {
                                outChunks.add(bytes)
                            }
                        }
                        c.releaseOutputBuffer(outIdx, false)
                    }
                }
            }
            if (outChunks.isEmpty()) null else outChunks.reduce { acc, b -> acc + b }
        } catch (e: Exception) {
            Log.w(TAG, "H.264 encode frame error: ${e.message}")
            null
        }
    }

    private fun combineCsd(csd0: ByteBuffer?, csd1: ByteBuffer?): ByteArray? {
        val b0 = csd0?.let { buf ->
            val dup = buf.duplicate()
            ByteArray(dup.remaining()).also { dup.get(it) }
        }
        val b1 = csd1?.let { buf ->
            val dup = buf.duplicate()
            ByteArray(dup.remaining()).also { dup.get(it) }
        }
        return when {
            b0 != null && b1 != null -> b0 + b1
            b0 != null -> b0
            b1 != null -> b1
            else -> null
        }
    }

    fun release() {
        isInitialized = false
        runCatching {
            codec?.stop()
            codec?.release()
        }
        codec = null
        spsPpsConfig = null
    }
}

/**
 * Hardware/Platform AVC (H.264) Annex-B decoder rendering into a YUV ImageReader
 * and producing ARGB Bitmaps compatible with MR Connect's pinch-to-zoom & AR viewer.
 */
class H264VideoDecoder(
    val width: Int,
    val height: Int
) {
    private var codec: MediaCodec? = null
    private var imageReader: ImageReader? = null
    private var ptsUs: Long = 0L
    var isInitialized: Boolean = false
        private set

    init {
        isInitialized = initializeDecoder()
    }

    private fun initializeDecoder(): Boolean {
        return try {
            val reader = ImageReader.newInstance(width, height, ImageFormat.YUV_420_888, 2)
            imageReader = reader
            val format = MediaFormat.createVideoFormat(MIME_AVC, width, height)
            val c = MediaCodec.createDecoderByType(MIME_AVC)
            c.configure(format, reader.surface, null, 0)
            c.start()
            codec = c
            true
        } catch (e: Exception) {
            Log.w(TAG, "Hardware H.264 decoder unavailable (${width}x${height}): ${e.message}")
            release()
            false
        }
    }

    fun decodeFrame(naluBytes: ByteArray): Bitmap? {
        val c = codec ?: return null
        val reader = imageReader ?: return null
        if (!isInitialized || naluBytes.isEmpty()) return null
        return try {
            val inputIdx = c.dequeueInputBuffer(8_000L)
            if (inputIdx >= 0) {
                val buf = c.getInputBuffer(inputIdx)
                if (buf != null) {
                    buf.clear()
                    val len = minOf(naluBytes.size, buf.remaining())
                    buf.put(naluBytes, 0, len)
                    c.queueInputBuffer(inputIdx, 0, len, ptsUs, 0)
                    ptsUs += 33_333L
                }
            }

            val info = MediaCodec.BufferInfo()
            var decodedBitmap: Bitmap? = null
            var loops = 0
            while (loops++ < 6) {
                val outIdx = c.dequeueOutputBuffer(info, 6_000L)
                if (outIdx == MediaCodec.INFO_TRY_AGAIN_LATER) break
                if (outIdx >= 0) {
                    val doRender = info.size > 0
                    c.releaseOutputBuffer(outIdx, doRender)
                    if (doRender) {
                        val img = reader.acquireLatestImage()
                        if (img != null) {
                            try {
                                decodedBitmap = YuvColorConverter.yuv420ImageToBitmap(img)
                            } finally {
                                img.close()
                            }
                        }
                    }
                }
            }
            decodedBitmap
        } catch (e: Exception) {
            Log.w(TAG, "H.264 decode error: ${e.message}")
            null
        }
    }

    fun release() {
        isInitialized = false
        runCatching {
            codec?.stop()
            codec?.release()
        }
        codec = null
        runCatching { imageReader?.close() }
        imageReader = null
    }
}
