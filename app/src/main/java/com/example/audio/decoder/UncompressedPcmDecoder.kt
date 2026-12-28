package com.example.audio.decoder

import android.content.Context
import android.net.Uri
import com.example.core.model.AudioDecoderId
import com.example.core.model.AudioTrackItem
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.InputStream
import kotlin.math.max
import kotlin.math.min

/**
 * Pure-Kotlin lossless parser & decoder for RIFF/WAVE (WAV, BWF, RF64) and AIFF/AIFC PCM files.
 * Preserves exact source sample values (8, 16, 24, 32-bit integer and 32-bit IEEE float).
 */
class UncompressedPcmDecoder : AudioDecoder {

    override val id: AudioDecoderId = AudioDecoderId.UNCOMPRESSED_PCM

    private var stream: InputStream? = null
    private var contextRef: Context? = null
    private var trackUri: Uri? = null

    private var sampleRateHz = 44100
    private var bitDepth = 16
    private var channels = 2
    private var audioFormat = 1 // 1=PCM, 3=IEEE Float
    private var bigEndian = false
    private var dataOffset = 0L
    private var dataLength = 0L
    private var bytesPerFrame = 4
    private var framesRead = 0L
    private var totalFrames = 0L
    private var readScratch = ByteArray(16384)

    override fun canDecode(track: AudioTrackItem): Boolean {
        if (track.isTestSignal) return false
        val ext = track.fileName.substringAfterLast('.', "").lowercase()
        val mime = track.mimeType.lowercase()
        return ext in setOf("wav", "wave", "bwf", "rf64", "aiff", "aif", "aifc") ||
            mime in setOf("audio/wav", "audio/x-wav", "audio/wave", "audio/aiff", "audio/x-aiff")
    }

    override fun open(context: Context, track: AudioTrackItem): DecodedFormatInfo {
        close()
        contextRef = context.applicationContext
        val uri = Uri.parse(track.uriString)
        trackUri = uri

        val header = readHeader(context, uri)
            ?: throw IllegalArgumentException("Unable to read WAV/AIFF header for ${track.fileName}")

        sampleRateHz = header.sampleRateHz
        bitDepth = header.bitDepth
        channels = max(1, header.channels)
        audioFormat = header.audioFormat
        bigEndian = header.bigEndian
        dataOffset = header.dataOffset
        dataLength = header.dataLength
        bytesPerFrame = max(1, (bitDepth / 8) * channels)
        totalFrames = if (dataLength > 0) dataLength / bytesPerFrame else 0L
        framesRead = 0L

        openDataStream(0L)

        val durationMs = if (sampleRateHz > 0 && totalFrames > 0) {
            (totalFrames * 1000L) / sampleRateHz
        } else track.durationMs

        val codecLabel = when {
            audioFormat == 3 -> "PCM Float"
            else -> "PCM ${bitDepth}-bit"
        }

        return DecodedFormatInfo(
            decoderId = id,
            implementationName = "Antu Direct RIFF/AIFF Decoder",
            container = header.container,
            codec = codecLabel,
            sampleRateHz = sampleRateHz,
            bitDepth = bitDepth,
            channels = channels,
            durationMs = durationMs,
            isDsd = false,
            dsdOutputModeLabel = "PCM Direct"
        )
    }

    private fun openDataStream(frameOffset: Long) {
        stream?.close()
        val ctx = contextRef ?: return
        val uri = trackUri ?: return
        val raw = openInputStreamCompat(ctx, uri)
            ?: throw IllegalStateException("Unable to open audio stream for $uri")
        val input = BufferedInputStream(raw, 65536)
        val skipTarget = dataOffset + frameOffset * bytesPerFrame
        var skipped = 0L
        while (skipped < skipTarget) {
            val s = input.skip(skipTarget - skipped)
            if (s <= 0) {
                if (input.read() == -1) break
                skipped += 1
            } else {
                skipped += s
            }
        }
        stream = input
        framesRead = frameOffset
    }

    override fun readFrames(outStereo: FloatArray, maxFrames: Int): Int {
        val input = stream ?: return -1
        val remaining = if (totalFrames > 0) totalFrames - framesRead else Long.MAX_VALUE
        if (remaining <= 0) return -1

        val framesToRead = min(maxFrames.toLong(), remaining).toInt()
        val bytesNeeded = framesToRead * bytesPerFrame
        if (readScratch.size < bytesNeeded) {
            readScratch = ByteArray(bytesNeeded)
        }

        var filled = 0
        while (filled < bytesNeeded) {
            val n = input.read(readScratch, filled, bytesNeeded - filled)
            if (n <= 0) break
            filled += n
        }
        val actualFrames = filled / bytesPerFrame
        if (actualFrames <= 0) return -1

        val bytesPerSample = max(1, bitDepth / 8)
        for (f in 0 until actualFrames) {
            val frameBase = f * bytesPerFrame
            val left = decodeSample(readScratch, frameBase, bytesPerSample)
            val right = if (channels >= 2) {
                decodeSample(readScratch, frameBase + bytesPerSample, bytesPerSample)
            } else left
            outStereo[f * 2] = left
            outStereo[f * 2 + 1] = right
        }

        framesRead += actualFrames
        return actualFrames
    }

    private fun decodeSample(buf: ByteArray, offset: Int, bps: Int): Float {
        return when (bps) {
            1 -> ((buf[offset].toInt() and 0xFF) - 128) / 128f
            2 -> {
                val s = if (bigEndian) {
                    ((buf[offset].toInt() and 0xFF) shl 8) or (buf[offset + 1].toInt() and 0xFF)
                } else {
                    (buf[offset].toInt() and 0xFF) or ((buf[offset + 1].toInt() and 0xFF) shl 8)
                }
                s.toShort() / 32768f
            }
            3 -> {
                var v = if (bigEndian) {
                    ((buf[offset].toInt() and 0xFF) shl 16) or
                        ((buf[offset + 1].toInt() and 0xFF) shl 8) or
                        (buf[offset + 2].toInt() and 0xFF)
                } else {
                    (buf[offset].toInt() and 0xFF) or
                        ((buf[offset + 1].toInt() and 0xFF) shl 8) or
                        ((buf[offset + 2].toInt() and 0xFF) shl 16)
                }
                if ((v and 0x800000) != 0) v = v or -0x1000000
                v / 8388608f
            }
            4 -> {
                val bits = if (bigEndian) {
                    ((buf[offset].toInt() and 0xFF) shl 24) or
                        ((buf[offset + 1].toInt() and 0xFF) shl 16) or
                        ((buf[offset + 2].toInt() and 0xFF) shl 8) or
                        (buf[offset + 3].toInt() and 0xFF)
                } else {
                    (buf[offset].toInt() and 0xFF) or
                        ((buf[offset + 1].toInt() and 0xFF) shl 8) or
                        ((buf[offset + 2].toInt() and 0xFF) shl 16) or
                        ((buf[offset + 3].toInt() and 0xFF) shl 24)
                }
                if (audioFormat == 3) {
                    val v = java.lang.Float.intBitsToFloat(bits)
                    if (v.isFinite()) v.coerceIn(-1f, 1f) else 0f
                } else {
                    (bits.toDouble() / 2147483648.0).toFloat()
                }
            }
            else -> 0f
        }
    }

    override fun seekTo(positionMs: Long) {
        val rawFrame = ((positionMs.coerceAtLeast(0L) * sampleRateHz) / 1000L)
        val targetFrame = if (totalFrames > 0L) rawFrame.coerceIn(0L, totalFrames) else rawFrame
        runCatching { openDataStream(targetFrame) }
    }

    override fun close() {
        runCatching { stream?.close() }
        stream = null
    }

    data class PcmHeader(
        val container: String,
        val sampleRateHz: Int,
        val bitDepth: Int,
        val channels: Int,
        val audioFormat: Int,
        val bigEndian: Boolean,
        val dataOffset: Long,
        val dataLength: Long
    )

    companion object {
        private fun openInputStreamCompat(context: Context, uri: Uri): InputStream? {
            return when {
                uri.scheme == "file" -> uri.path?.let { FileInputStream(File(it)) }
                uri.scheme.isNullOrBlank() && uri.toString().startsWith("/") -> FileInputStream(File(uri.toString()))
                else -> context.contentResolver.openInputStream(uri)
            }
        }

        fun readHeader(context: Context, uri: Uri): PcmHeader? = runCatching {
            openInputStreamCompat(context, uri)?.use { raw ->
                val buf = ByteArray(12)
                if (!readExact(raw, buf, 12)) return null
                val magic = String(buf, 0, 4, Charsets.US_ASCII)
                val form = String(buf, 8, 4, Charsets.US_ASCII)
                when {
                    (magic == "RIFF" || magic == "RF64") && form == "WAVE" ->
                        parseWave(raw, magic)
                    magic == "FORM" && (form == "AIFF" || form == "AIFC") ->
                        parseAiff(raw, form)
                    else -> null
                }
            }
        }.getOrNull()

        private fun parseWave(raw: InputStream, container: String): PcmHeader? {
            var pos = 12L
            var sampleRate = 44100
            var bits = 16
            var channels = 2
            var format = 1
            var rf64DataSize = -1L
            val chunkHdr = ByteArray(8)
            var foundFmt = false

            while (pos < 16_000_000L) {
                if (!readExact(raw, chunkHdr, 8)) break
                val id = String(chunkHdr, 0, 4, Charsets.US_ASCII)
                val size = readLeU32(chunkHdr, 4)
                pos += 8

                when (id) {
                    "ds64" -> {
                        val b = ByteArray(min(size, 64L).toInt())
                        if (!readExact(raw, b, b.size)) break
                        if (b.size >= 16) rf64DataSize = readLeU64(b, 8)
                        pos += b.size
                        skipRemainder(raw, size - b.size + (size and 1L)).also { pos += it }
                    }
                    "fmt " -> {
                        val readSize = min(size, 64L).toInt()
                        val b = ByteArray(readSize)
                        if (!readExact(raw, b, readSize)) break
                        if (readSize >= 16) {
                            format = readLeU16(b, 0)
                            channels = readLeU16(b, 2)
                            sampleRate = readLeU32(b, 4).toInt()
                            bits = readLeU16(b, 14)
                            if (format == 0xFFFE && readSize >= 26) {
                                // WAVE_FORMAT_EXTENSIBLE: check SubFormat GUID first 2 bytes
                                val subFormat = readLeU16(b, 24)
                                format = if (subFormat == 3) 3 else 1
                            }
                            foundFmt = true
                        }
                        pos += readSize
                        skipRemainder(raw, size - readSize + (size and 1L)).also { pos += it }
                    }
                    "data" -> {
                        if (!foundFmt) return null
                        if (sampleRate !in 8000..768000 || channels !in 1..32 || bits !in setOf(8, 16, 24, 32)) {
                            return null
                        }
                        val actualSize = if (rf64DataSize > 0 && size == 0xFFFFFFFFL) rf64DataSize else size
                        return PcmHeader(container, sampleRate, bits, channels, format, false, pos, actualSize)
                    }
                    else -> {
                        val skipped = skipRemainder(raw, size + (size and 1L))
                        pos += skipped
                        if (skipped <= 0) break
                    }
                }
            }
            return null
        }

        private fun parseAiff(raw: InputStream, container: String): PcmHeader? {
            var pos = 12L
            var sampleRate = 44100
            var bits = 16
            var channels = 2
            var foundComm = false
            val chunkHdr = ByteArray(8)

            while (pos < 16_000_000L) {
                if (!readExact(raw, chunkHdr, 8)) break
                val id = String(chunkHdr, 0, 4, Charsets.US_ASCII)
                val size = readBeU32(chunkHdr, 4)
                pos += 8

                when (id) {
                    "COMM" -> {
                        val readSize = min(size, 64L).toInt()
                        val b = ByteArray(readSize)
                        if (!readExact(raw, b, readSize)) break
                        if (readSize >= 18) {
                            channels = readBeU16(b, 0)
                            bits = readBeU16(b, 6)
                            sampleRate = decodeIeee80Extended(b, 8).toInt().coerceAtLeast(8000)
                            foundComm = true
                        }
                        pos += readSize
                        skipRemainder(raw, size - readSize + (size and 1L)).also { pos += it }
                    }
                    "SSND" -> {
                        if (!foundComm) return null
                        if (sampleRate !in 8000..768000 || channels !in 1..32 || bits !in setOf(8, 16, 24, 32)) {
                            return null
                        }
                        val ssndHdr = ByteArray(8)
                        if (!readExact(raw, ssndHdr, 8)) return null
                        val ssndOffset = readBeU32(ssndHdr, 0)
                        val dataStart = pos + 8L + ssndOffset
                        val dataLen = max(0L, size - 8L - ssndOffset)
                        return PcmHeader(container, sampleRate, bits, channels, 1, true, dataStart, dataLen)
                    }
                    else -> {
                        val skipped = skipRemainder(raw, size + (size and 1L))
                        pos += skipped
                        if (skipped <= 0) break
                    }
                }
            }
            return null
        }

        private fun readExact(input: InputStream, buf: ByteArray, count: Int): Boolean {
            var read = 0
            while (read < count) {
                val n = input.read(buf, read, count - read)
                if (n <= 0) return false
                read += n
            }
            return true
        }

        private fun skipRemainder(input: InputStream, bytes: Long): Long {
            if (bytes <= 0) return 0L
            var total = 0L
            while (total < bytes) {
                val s = input.skip(bytes - total)
                if (s <= 0) {
                    if (input.read() == -1) break
                    total += 1
                } else total += s
            }
            return total
        }

        private fun readLeU16(b: ByteArray, o: Int): Int =
            (b[o].toInt() and 0xFF) or ((b[o + 1].toInt() and 0xFF) shl 8)

        private fun readBeU16(b: ByteArray, o: Int): Int =
            ((b[o].toInt() and 0xFF) shl 8) or (b[o + 1].toInt() and 0xFF)

        private fun readLeU32(b: ByteArray, o: Int): Long =
            (b[o].toLong() and 0xFF) or
                ((b[o + 1].toLong() and 0xFF) shl 8) or
                ((b[o + 2].toLong() and 0xFF) shl 16) or
                ((b[o + 3].toLong() and 0xFF) shl 24)

        private fun readBeU32(b: ByteArray, o: Int): Long =
            ((b[o].toLong() and 0xFF) shl 24) or
                ((b[o + 1].toLong() and 0xFF) shl 16) or
                ((b[o + 2].toLong() and 0xFF) shl 8) or
                (b[o + 3].toLong() and 0xFF)

        private fun readLeU64(b: ByteArray, o: Int): Long {
            var r = 0L
            for (i in 0 until 8) r = r or ((b[o + i].toLong() and 0xFF) shl (i * 8))
            return r
        }

        private fun decodeIeee80Extended(b: ByteArray, o: Int): Double {
            val exp = (((b[o].toInt() and 0x7F) shl 8) or (b[o + 1].toInt() and 0xFF)) - 16383
            var mant = 0L
            for (i in 0 until 8) {
                mant = (mant shl 8) or (b[o + 2 + i].toLong() and 0xFF)
            }
            return (mant.toDouble() / Math.pow(2.0, 63.0)) * Math.pow(2.0, exp.toDouble())
        }
    }
}
