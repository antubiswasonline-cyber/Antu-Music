package com.example.audio.decoder

import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.os.Build
import com.example.core.model.AudioDecoderId
import com.example.core.model.AudioTrackItem
import java.nio.ByteOrder
import kotlin.math.max
import kotlin.math.min

/**
 * Real Android MediaExtractor + MediaCodec PCM decoder supporting FLAC, MP3, AAC, M4A,
 * OGG Vorbis, Opus, WAV, AMR, and device-supported ALAC.
 */
class MediaCodecDecoder : AudioDecoder {

    override val id: AudioDecoderId = AudioDecoderId.ANDROID_MEDIACODEC

    private var extractor: MediaExtractor? = null
    private var codec: MediaCodec? = null
    private val bufferInfo = MediaCodec.BufferInfo()

    private var inputEof = false
    private var outputEof = false
    @Volatile
    private var sampleRateHz = 44100
    val currentSampleRateHz: Int
        get() = sampleRateHz
    private var channels = 2
    private var pcmEncoding = AudioFormat.ENCODING_PCM_16BIT

    // Leftover stereo float buffer
    private var carryStereo = FloatArray(16384)
    private var carryReadFrames = 0
    private var carryWriteFrames = 0

    override fun canDecode(track: AudioTrackItem): Boolean {
        if (track.isTestSignal || track.isDsd) return false
        val ext = track.fileName.substringAfterLast('.', "").lowercase()
        return ext !in setOf("dsf", "dff", "ape", "wv", "caf", "w64", "mod", "xm", "s3m", "it", "mptm", "mid", "midi")
    }

    override fun open(context: Context, track: AudioTrackItem): DecodedFormatInfo {
        close()
        var ext: MediaExtractor? = null
        var mc: MediaCodec? = null
        try {
            ext = MediaExtractor()
            val uri = Uri.parse(track.uriString)
            if (uri.scheme.isNullOrBlank() && track.uriString.startsWith("/")) {
                ext.setDataSource(track.uriString)
            } else {
                ext.setDataSource(context, uri, null)
            }

            var audioTrackIndex = -1
            var format: MediaFormat? = null
            for (i in 0 until ext.trackCount) {
                val f = ext.getTrackFormat(i)
                val mime = f.getString(MediaFormat.KEY_MIME) ?: continue
                if (mime.startsWith("audio/")) {
                    audioTrackIndex = i
                    format = f
                    break
                }
            }
            if (audioTrackIndex < 0 || format == null) {
                throw IllegalStateException("No decodable audio stream found in ${track.fileName}")
            }

            ext.selectTrack(audioTrackIndex)
            val mime = format.getString(MediaFormat.KEY_MIME)
                ?: throw IllegalStateException("Missing audio MIME type in ${track.fileName}")

            mc = configureDecoderWithFallback(mime, format)
            mc.start()

            val outFmt = mc.outputFormat
            sampleRateHz = max(
                8000,
                outFmt.getIntegerOrDefault(
                    MediaFormat.KEY_SAMPLE_RATE,
                    format.getIntegerOrDefault(MediaFormat.KEY_SAMPLE_RATE, 44100)
                )
            )
            channels = max(
                1,
                outFmt.getIntegerOrDefault(
                    MediaFormat.KEY_CHANNEL_COUNT,
                    format.getIntegerOrDefault(MediaFormat.KEY_CHANNEL_COUNT, 2)
                )
            )
            pcmEncoding = if (outFmt.containsKey(MediaFormat.KEY_PCM_ENCODING)) {
                outFmt.getInteger(MediaFormat.KEY_PCM_ENCODING)
            } else AudioFormat.ENCODING_PCM_16BIT

            val durationUs = if (format.containsKey(MediaFormat.KEY_DURATION)) {
                format.getLong(MediaFormat.KEY_DURATION).coerceAtLeast(0L)
            } else (track.durationMs * 1000L).coerceAtLeast(0L)

            val bits = when {
                format.containsKey("bits-per-sample") -> format.getInteger("bits-per-sample").coerceAtLeast(8)
                pcmEncoding == AudioFormat.ENCODING_PCM_FLOAT -> 32
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && pcmEncoding == AudioFormat.ENCODING_PCM_32BIT -> 32
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && pcmEncoding == AudioFormat.ENCODING_PCM_24BIT_PACKED -> 24
                pcmEncoding == AudioFormat.ENCODING_PCM_8BIT -> 8
                track.bitDepth > 0 -> track.bitDepth
                else -> 16
            }

            extractor = ext
            codec = mc
            inputEof = false
            outputEof = false
            carryReadFrames = 0
            carryWriteFrames = 0

            val codecShort = mime.substringAfter("audio/").uppercase().take(8)
            return DecodedFormatInfo(
                decoderId = id,
                implementationName = mc.name,
                container = track.container.ifBlank { track.fileName.substringAfterLast('.', "AUDIO").uppercase() },
                codec = codecShort,
                sampleRateHz = sampleRateHz,
                bitDepth = bits,
                channels = channels,
                durationMs = durationUs / 1000L,
                isDsd = false,
                dsdOutputModeLabel = "PCM Direct"
            )
        } catch (t: Throwable) {
            runCatching { mc?.stop() }
            runCatching { mc?.release() }
            runCatching { ext?.release() }
            throw t
        }
    }

    private fun configureDecoderWithFallback(mime: String, format: MediaFormat): MediaCodec {
        val originalPcmEncoding = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N &&
            format.containsKey(MediaFormat.KEY_PCM_ENCODING)
        ) {
            format.getInteger(MediaFormat.KEY_PCM_ENCODING)
        } else {
            null
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            val floatAttempt = runCatching {
                val candidate = MediaCodec.createDecoderByType(mime)
                try {
                    format.setInteger(MediaFormat.KEY_PCM_ENCODING, AudioFormat.ENCODING_PCM_FLOAT)
                    candidate.configure(format, null, null, 0)
                    candidate
                } catch (t: Throwable) {
                    runCatching { candidate.release() }
                    throw t
                }
            }.getOrNull()
            if (floatAttempt != null) return floatAttempt

            // Retry with explicit 16-bit PCM when OEM codecs reject float output
            val pcm16Attempt = runCatching {
                val candidate = MediaCodec.createDecoderByType(mime)
                try {
                    format.setInteger(MediaFormat.KEY_PCM_ENCODING, AudioFormat.ENCODING_PCM_16BIT)
                    candidate.configure(format, null, null, 0)
                    candidate
                } catch (t: Throwable) {
                    runCatching { candidate.release() }
                    throw t
                }
            }.getOrNull()
            if (pcm16Attempt != null) return pcm16Attempt

            // Some OEM codecs reject any explicit KEY_PCM_ENCODING; restore original or unset it
            if (originalPcmEncoding != null) {
                runCatching { format.setInteger(MediaFormat.KEY_PCM_ENCODING, originalPcmEncoding) }
            } else {
                runCatching { format.removeKey(MediaFormat.KEY_PCM_ENCODING) }
            }
        }
        val fallbackCodec = MediaCodec.createDecoderByType(mime)
        try {
            fallbackCodec.configure(format, null, null, 0)
            return fallbackCodec
        } catch (t: Throwable) {
            runCatching { fallbackCodec.release() }
            throw t
        }
    }

    override fun readFrames(outStereo: FloatArray, maxFrames: Int): Int {
        val mc = codec ?: return -1
        val ext = extractor ?: return -1

        // Drain any leftover frames first
        if (carryReadFrames < carryWriteFrames) {
            return drainCarry(outStereo, maxFrames)
        }

        var written = 0
        var emptyLoops = 0
        while (written < maxFrames && !outputEof && emptyLoops < 80) {
            // Feed input buffers
            if (!inputEof) {
                val inIdx = mc.dequeueInputBuffer(4000L)
                if (inIdx >= 0) {
                    val inBuf = mc.getInputBuffer(inIdx)
                    if (inBuf != null) {
                        val size = ext.readSampleData(inBuf, 0)
                        if (size < 0) {
                            mc.queueInputBuffer(inIdx, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputEof = true
                        } else {
                            val sampleTime = ext.sampleTime.coerceAtLeast(0L)
                            mc.queueInputBuffer(inIdx, 0, size, sampleTime, 0)
                            ext.advance()
                        }
                    }
                }
            }

            // Pull decoded PCM output
            val outIdx = mc.dequeueOutputBuffer(bufferInfo, 6000L)
            when {
                outIdx >= 0 -> {
                    emptyLoops = 0
                    val isCodecConfig = (bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0
                    if (!isCodecConfig && bufferInfo.size > 0) {
                        val outBuf = mc.getOutputBuffer(outIdx)
                        if (outBuf != null) {
                            outBuf.position(bufferInfo.offset)
                            outBuf.limit(bufferInfo.offset + bufferInfo.size)
                            outBuf.order(ByteOrder.LITTLE_ENDIAN)
                            written += decodePcmOutput(outBuf, outStereo, written, maxFrames - written)
                        }
                    }
                    mc.releaseOutputBuffer(outIdx, false)
                    if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                        outputEof = true
                    }
                }
                outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                    val nf = mc.outputFormat
                    sampleRateHz = max(8000, nf.getIntegerOrDefault(MediaFormat.KEY_SAMPLE_RATE, sampleRateHz))
                    channels = max(1, nf.getIntegerOrDefault(MediaFormat.KEY_CHANNEL_COUNT, channels))
                    if (nf.containsKey(MediaFormat.KEY_PCM_ENCODING)) {
                        pcmEncoding = nf.getInteger(MediaFormat.KEY_PCM_ENCODING)
                    }
                }
                else -> emptyLoops++
            }
        }

        return if (written == 0 && outputEof) -1 else written
    }

    private fun decodePcmOutput(
        buf: java.nio.ByteBuffer,
        outStereo: FloatArray,
        dstOffsetFrames: Int,
        dstSpaceFrames: Int
    ): Int {
        val bps = when {
            pcmEncoding == AudioFormat.ENCODING_PCM_FLOAT -> 4
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && pcmEncoding == AudioFormat.ENCODING_PCM_32BIT -> 4
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && pcmEncoding == AudioFormat.ENCODING_PCM_24BIT_PACKED -> 3
            pcmEncoding == AudioFormat.ENCODING_PCM_8BIT -> 1
            else -> 2
        }
        val frameBytes = bps * channels
        if (frameBytes <= 0) return 0
        val totalFrames = buf.remaining() / frameBytes
        if (totalFrames <= 0) return 0

        val neededCarry = max(0, totalFrames - dstSpaceFrames)
        if (neededCarry > 0 && carryStereo.size < neededCarry * 2) {
            carryStereo = FloatArray(neededCarry * 2 + 2048)
        }
        carryReadFrames = 0
        carryWriteFrames = 0

        var directWritten = 0
        for (f in 0 until totalFrames) {
            var l = 0f
            var r = 0f
            if (channels == 1) {
                val s = readSampleAsFloat(buf)
                l = s
                r = s
            } else if (channels == 2) {
                l = readSampleAsFloat(buf)
                r = readSampleAsFloat(buf)
            } else {
                // ITU-style stereo fold-down for 3.0 / 5.1 / 7.1 FLAC & Opus streams
                val fl = readSampleAsFloat(buf)
                val fr = readSampleAsFloat(buf)
                val fc = if (channels >= 3) readSampleAsFloat(buf) else 0f
                val lfe = if (channels >= 4) readSampleAsFloat(buf) else 0f
                var remL = 0f
                var remR = 0f
                for (c in 4 until channels) {
                    val s = readSampleAsFloat(buf)
                    if (c % 2 == 0) remL += s else remR += s
                }
                val norm = 1f / (1f + 0.707f + if (channels > 4) 0.5f else 0f)
                l = ((fl + fc * 0.707f + lfe * 0.25f + remL * 0.5f) * norm).coerceIn(-1f, 1f)
                r = ((fr + fc * 0.707f + lfe * 0.25f + remR * 0.5f) * norm).coerceIn(-1f, 1f)
            }

            if (directWritten < dstSpaceFrames) {
                val i = (dstOffsetFrames + directWritten) * 2
                outStereo[i] = l
                outStereo[i + 1] = r
                directWritten++
            } else {
                val ci = carryWriteFrames * 2
                carryStereo[ci] = l
                carryStereo[ci + 1] = r
                carryWriteFrames++
            }
        }
        return directWritten
    }

    private fun readSampleAsFloat(buf: java.nio.ByteBuffer): Float = when {
        pcmEncoding == AudioFormat.ENCODING_PCM_FLOAT -> {
            val v = buf.float
            if (v.isFinite()) v.coerceIn(-1f, 1f) else 0f
        }
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && pcmEncoding == AudioFormat.ENCODING_PCM_32BIT -> {
            (buf.int.toDouble() / 2147483648.0).toFloat()
        }
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && pcmEncoding == AudioFormat.ENCODING_PCM_24BIT_PACKED -> {
            val b0 = buf.get().toInt() and 0xFF
            val b1 = buf.get().toInt() and 0xFF
            val b2 = buf.get().toInt() and 0xFF
            var v = b0 or (b1 shl 8) or (b2 shl 16)
            if ((v and 0x800000) != 0) v = v or -0x1000000
            v / 8388608f
        }
        pcmEncoding == AudioFormat.ENCODING_PCM_8BIT -> ((buf.get().toInt() and 0xFF) - 128) / 128f
        else -> buf.short / 32768f
    }

    private fun drainCarry(outStereo: FloatArray, maxFrames: Int): Int {
        val avail = carryWriteFrames - carryReadFrames
        val take = min(avail, maxFrames)
        System.arraycopy(carryStereo, carryReadFrames * 2, outStereo, 0, take * 2)
        carryReadFrames += take
        return take
    }

    override fun seekTo(positionMs: Long) {
        val ext = extractor ?: return
        val mc = codec ?: return
        ext.seekTo(positionMs.coerceAtLeast(0L) * 1000L, MediaExtractor.SEEK_TO_CLOSEST_SYNC)
        runCatching { mc.flush() }
        inputEof = false
        outputEof = false
        carryReadFrames = 0
        carryWriteFrames = 0
    }

    override fun close() {
        runCatching { codec?.stop() }
        runCatching { codec?.release() }
        codec = null
        runCatching { extractor?.release() }
        extractor = null
        carryReadFrames = 0
        carryWriteFrames = 0
    }

    private fun MediaFormat.getIntegerOrDefault(key: String, default: Int): Int =
        if (containsKey(key)) getInteger(key) else default
}
