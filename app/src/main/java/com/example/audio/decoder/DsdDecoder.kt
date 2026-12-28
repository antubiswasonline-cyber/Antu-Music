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
 * Pure-Kotlin DSF and DSDIFF (.dff) container parser + 1-bit DSD-to-PCM decimation filter.
 * Outputs real decoded PCM audio (e.g., 44.1 kHz / 88.2 kHz) and honestly reports DSD -> PCM conversion.
 */
class DsdDecoder : AudioDecoder {

    override val id: AudioDecoderId = AudioDecoderId.DSD_DECIMATOR

    private var stream: InputStream? = null
    private var contextRef: Context? = null
    private var trackUri: Uri? = null

    private var dsdSampleRate = 2822400
    private var outputPcmRate = 88200
    private var decimationFactor = 32
    private var channels = 2
    private var blockSizePerChannel = 4096
    private var lsbFirst = true
    private var isDsf = true
    private var dataOffset = 0L
    private var dataLength = 0L
    private var totalPcmFrames = 0L
    private var pcmFramesRead = 0L

    // DC blocker state per channel
    private var dcPrevInL = 0f
    private var dcPrevOutL = 0f
    private var dcPrevInR = 0f
    private var dcPrevOutR = 0f

    // Block buffer for DSF interleaved channel blocks
    private var dsfBlock = ByteArray(0)
    private var dsfBitPosInBlock = 0
    private var dsfBytesValidInBlock = 0

    // Byte buffer for DFF interleaved bytes
    private var dffBuf = ByteArray(8192)
    private var dffPos = 0
    private var dffLen = 0

    override fun canDecode(track: AudioTrackItem): Boolean {
        if (track.isTestSignal) return false
        val ext = track.fileName.substringAfterLast('.', "").lowercase()
        return track.isDsd || ext in setOf("dsf", "dff")
    }

    override fun open(context: Context, track: AudioTrackItem): DecodedFormatInfo {
        close()
        contextRef = context.applicationContext
        val uri = Uri.parse(track.uriString)
        trackUri = uri

        val header = readHeader(context, uri)
            ?: throw IllegalArgumentException("Unsupported or corrupt DSD file: ${track.fileName}")

        dsdSampleRate = header.dsdSampleRate
        channels = max(1, header.channels)
        blockSizePerChannel = max(1, header.blockSizePerChannel)
        lsbFirst = header.lsbFirst
        isDsf = header.isDsf
        dataOffset = header.dataOffset
        dataLength = header.dataLength

        // Decimate to 88.2 kHz (or 96 kHz equivalent multiple) for clean playback & CPU efficiency
        decimationFactor = when {
            dsdSampleRate >= 22579200 -> 256 // DSD512 -> 88.2 kHz
            dsdSampleRate >= 11289600 -> 128 // DSD256 -> 88.2 kHz
            dsdSampleRate >= 5644800 -> 64   // DSD128 -> 88.2 kHz
            else -> 32                        // DSD64 -> 88.2 kHz
        }
        outputPcmRate = max(44100, dsdSampleRate / decimationFactor)
        val totalDsdBitsPerCh = (dataLength * 8L) / channels
        totalPcmFrames = totalDsdBitsPerCh / decimationFactor
        pcmFramesRead = 0L

        if (isDsf) {
            dsfBlock = ByteArray(blockSizePerChannel * channels)
        }
        dsfBitPosInBlock = 0
        dsfBytesValidInBlock = 0
        dffPos = 0
        dffLen = 0
        dcPrevInL = 0f; dcPrevOutL = 0f; dcPrevInR = 0f; dcPrevOutR = 0f

        openDataStream(0L)

        val dsdLabel = dsdLabelForRate(dsdSampleRate)
        val durationMs = if (outputPcmRate > 0) (totalPcmFrames * 1000L) / outputPcmRate else 0L

        return DecodedFormatInfo(
            decoderId = id,
            implementationName = "Antu DSD Decimator ($dsdLabel → PCM ${outputPcmRate / 1000}kHz)",
            container = if (isDsf) "DSF" else "DSDIFF",
            codec = dsdLabel,
            sampleRateHz = outputPcmRate,
            bitDepth = 32,
            channels = channels,
            durationMs = durationMs,
            isDsd = true,
            dsdOutputModeLabel = "Converted PCM ($dsdLabel → ${outputPcmRate / 1000} kHz)"
        )
    }

    private fun openDataStream(targetPcmFrame: Long) {
        stream?.close()
        val ctx = contextRef ?: return
        val uri = trackUri ?: return
        val raw = openInputStreamCompat(ctx, uri)
            ?: throw IllegalStateException("Unable to open DSD stream for $uri")
        val input = BufferedInputStream(raw, 65536)

        val bytesPerChTarget = (targetPcmFrame * decimationFactor) / 8L
        val actualPcmFrame: Long
        val skipBytes = if (isDsf) {
            val blockIdx = bytesPerChTarget / blockSizePerChannel
            actualPcmFrame = (blockIdx * blockSizePerChannel * 8L) / decimationFactor
            dataOffset + blockIdx * blockSizePerChannel * channels
        } else {
            actualPcmFrame = (bytesPerChTarget * 8L) / decimationFactor
            dataOffset + bytesPerChTarget * channels
        }

        var skipped = 0L
        while (skipped < skipBytes) {
            val s = input.skip(skipBytes - skipped)
            if (s <= 0) {
                if (input.read() == -1) break
                skipped += 1
            } else skipped += s
        }
        stream = input
        dsfBitPosInBlock = 0
        dsfBytesValidInBlock = 0
        dffPos = 0
        dffLen = 0
        pcmFramesRead = actualPcmFrame
    }

    override fun readFrames(outStereo: FloatArray, maxFrames: Int): Int {
        val input = stream ?: return -1
        if (pcmFramesRead >= totalPcmFrames && totalPcmFrames > 0) return -1

        val dec = decimationFactor
        val invScale = 2.0f / dec
        var framesWritten = 0

        for (f in 0 until maxFrames) {
            var sumL = 0
            var sumR = 0
            var gotBits = true

            if (isDsf) {
                for (b in 0 until dec) {
                    if (dsfBitPosInBlock >= dsfBytesValidInBlock * 8) {
                        val n = readDsfBlock(input)
                        if (n <= 0) {
                            gotBits = false
                            break
                        }
                        dsfBytesValidInBlock = n / channels
                        dsfBitPosInBlock = 0
                    }
                    val byteIdx = dsfBitPosInBlock ushr 3
                    val bitIdx = dsfBitPosInBlock and 7
                    val shift = if (lsbFirst) bitIdx else (7 - bitIdx)
                    val lBit = ((dsfBlock[byteIdx].toInt() ushr shift) and 1)
                    sumL += if (lBit == 1) 1 else -1
                    if (channels >= 2) {
                        val rBase = dsfBytesValidInBlock.coerceAtMost(blockSizePerChannel)
                        val rBit = ((dsfBlock[rBase + byteIdx].toInt() ushr shift) and 1)
                        sumR += if (rBit == 1) 1 else -1
                    } else {
                        sumR = sumL
                    }
                    dsfBitPosInBlock++
                }
            } else {
                val bytesPerDec = max(1, dec / 8)
                for (byteStep in 0 until bytesPerDec) {
                    if (dffPos + channels > dffLen) {
                        val leftover = (dffLen - dffPos).coerceAtLeast(0)
                        if (leftover > 0 && dffPos > 0) {
                            System.arraycopy(dffBuf, dffPos, dffBuf, 0, leftover)
                        }
                        dffPos = 0
                        val read = input.read(dffBuf, leftover, dffBuf.size - leftover)
                        dffLen = if (read > 0) leftover + read else leftover
                        if (dffPos + channels > dffLen) {
                            gotBits = false
                            break
                        }
                    }
                    val lByte = dffBuf[dffPos].toInt() and 0xFF
                    val rByte = if (channels >= 2 && dffPos + 1 < dffLen) dffBuf[dffPos + 1].toInt() and 0xFF else lByte
                    dffPos += channels
                    for (bit in 0 until 8) {
                        val lb = (lByte ushr (7 - bit)) and 1
                        val rb = (rByte ushr (7 - bit)) and 1
                        sumL += if (lb == 1) 1 else -1
                        sumR += if (rb == 1) 1 else -1
                    }
                }
            }

            if (!gotBits) break

            // Normalize + simple 1st-order DC blocker (R = 0.995)
            val rawL = (sumL * invScale).coerceIn(-1f, 1f)
            val rawR = (sumR * invScale).coerceIn(-1f, 1f)
            val outL = rawL - dcPrevInL + 0.995f * dcPrevOutL
            val outR = rawR - dcPrevInR + 0.995f * dcPrevOutR
            dcPrevInL = rawL; dcPrevOutL = outL
            dcPrevInR = rawR; dcPrevOutR = outR

            outStereo[framesWritten * 2] = outL.coerceIn(-1f, 1f)
            outStereo[framesWritten * 2 + 1] = outR.coerceIn(-1f, 1f)
            framesWritten++
        }

        if (framesWritten == 0) return -1
        pcmFramesRead += framesWritten
        return framesWritten
    }

    private fun readDsfBlock(input: InputStream): Int {
        var filled = 0
        while (filled < dsfBlock.size) {
            val n = input.read(dsfBlock, filled, dsfBlock.size - filled)
            if (n <= 0) break
            filled += n
        }
        return filled
    }

    override fun seekTo(positionMs: Long) {
        val rawTarget = (positionMs.coerceAtLeast(0L) * outputPcmRate) / 1000L
        val target = if (totalPcmFrames > 0L) rawTarget.coerceIn(0L, totalPcmFrames) else rawTarget
        runCatching { openDataStream(target) }
    }

    override fun close() {
        runCatching { stream?.close() }
        stream = null
    }

    data class DsdHeader(
        val isDsf: Boolean,
        val dsdSampleRate: Int,
        val channels: Int,
        val blockSizePerChannel: Int,
        val lsbFirst: Boolean,
        val dataOffset: Long,
        val dataLength: Long
    )

    companion object {
        fun dsdLabelForRate(rateHz: Int): String = when {
            rateHz >= 22579200 -> "DSD512"
            rateHz >= 11289600 -> "DSD256"
            rateHz >= 5644800 -> "DSD128"
            else -> "DSD64"
        }

        private fun openInputStreamCompat(context: Context, uri: Uri): InputStream? {
            return when {
                uri.scheme == "file" -> uri.path?.let { FileInputStream(File(it)) }
                uri.scheme.isNullOrBlank() && uri.toString().startsWith("/") -> FileInputStream(File(uri.toString()))
                else -> context.contentResolver.openInputStream(uri)
            }
        }

        fun readHeader(context: Context, uri: Uri): DsdHeader? = runCatching {
            openInputStreamCompat(context, uri)?.use { input ->
                val head = ByteArray(12)
                if (!readExact(input, head, 12)) return null
                val magic = String(head, 0, 4, Charsets.US_ASCII)
                when (magic) {
                    "DSD " -> parseDsf(input)
                    "FRM8" -> parseDff(input)
                    else -> null
                }
            }
        }.getOrNull()

        private fun parseDsf(input: InputStream): DsdHeader? {
            // Remaining bytes of DSD chunk (total 28 bytes; 12 read -> 16 left)
            val rest = ByteArray(16)
            if (!readExact(input, rest, 16)) return null
            // fmt chunk header (12) + body
            val fmt = ByteArray(52)
            if (!readExact(input, fmt, 52)) return null
            if (String(fmt, 0, 4, Charsets.US_ASCII) != "fmt ") return null
            val channels = readLeU32(fmt, 24).toInt()
            val sampleRate = readLeU32(fmt, 28).toInt()
            val bitsPerSample = readLeU32(fmt, 32).toInt()
            val blockSize = readLeU32(fmt, 44).toInt().coerceAtLeast(1)
            if (channels !in 1..8 || sampleRate <= 0) return null
            val dataHdr = ByteArray(12)
            if (!readExact(input, dataHdr, 12)) return null
            if (String(dataHdr, 0, 4, Charsets.US_ASCII) != "data") return null
            val dataChunkSize = readLeU64(dataHdr, 4)
            return DsdHeader(
                isDsf = true,
                dsdSampleRate = sampleRate,
                channels = channels,
                blockSizePerChannel = blockSize,
                lsbFirst = bitsPerSample == 1,
                dataOffset = 28L + 52L + 12L,
                dataLength = max(0L, dataChunkSize - 12L)
            )
        }

        private fun parseDff(input: InputStream): DsdHeader? {
            // Already read 12 bytes ("FRM8" + 8-byte size). Next 4 bytes = "DSD "
            val formType = ByteArray(4)
            if (!readExact(input, formType, 4)) return null
            if (String(formType, 0, 4, Charsets.US_ASCII) != "DSD ") return null

            var pos = 16L
            var sampleRate = 2822400
            var channels = 2
            val hdr = ByteArray(12)

            while (pos < 16_000_000L) {
                if (!readExact(input, hdr, 12)) break
                val id = String(hdr, 0, 4, Charsets.US_ASCII)
                val size = readBeU64(hdr, 4)
                pos += 12

                when (id) {
                    "PROP" -> {
                        val propBuf = ByteArray(min(size, 512L).toInt())
                        if (!readExact(input, propBuf, propBuf.size)) break
                        var p = 4 // skip "SND "
                        while (p + 12 <= propBuf.size) {
                            val subId = String(propBuf, p, 4, Charsets.US_ASCII)
                            val subSizeRaw = readBeU64(propBuf, p + 4)
                            if (subSizeRaw < 0L || subSizeRaw > propBuf.size.toLong()) break
                            val subSize = subSizeRaw.toInt()
                            p += 12
                            if (subId == "FS  " && p + 4 <= propBuf.size) {
                                sampleRate = readBeU32(propBuf, p).toInt()
                            } else if (subId == "CHNL" && p + 2 <= propBuf.size) {
                                channels = ((propBuf[p].toInt() and 0xFF) shl 8) or (propBuf[p + 1].toInt() and 0xFF)
                            }
                            p += subSize + (subSize and 1)
                        }
                        pos += propBuf.size
                        val rem = size - propBuf.size
                        if (rem > 0) pos += skipAll(input, rem)
                    }
                    "DSD " -> {
                        return DsdHeader(
                            isDsf = false,
                            dsdSampleRate = sampleRate,
                            channels = channels,
                            blockSizePerChannel = 1,
                            lsbFirst = false,
                            dataOffset = pos,
                            dataLength = size
                        )
                    }
                    else -> {
                        pos += skipAll(input, size)
                    }
                }
            }
            return null
        }

        private fun readExact(input: InputStream, b: ByteArray, len: Int): Boolean {
            var r = 0
            while (r < len) {
                val n = input.read(b, r, len - r)
                if (n <= 0) return false
                r += n
            }
            return true
        }

        private fun skipAll(input: InputStream, bytes: Long): Long {
            var done = 0L
            while (done < bytes) {
                val s = input.skip(bytes - done)
                if (s <= 0) {
                    if (input.read() == -1) break
                    done += 1
                } else done += s
            }
            return done
        }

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

        private fun readBeU64(b: ByteArray, o: Int): Long {
            var r = 0L
            for (i in 0 until 8) r = (r shl 8) or (b[o + i].toLong() and 0xFF)
            return r
        }
    }
}
