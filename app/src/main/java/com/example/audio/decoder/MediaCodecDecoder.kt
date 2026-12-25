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
    private var sampleRateHz = 44100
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
        val ext = MediaExtractor()
        val uri = Uri.parse(track.uriString)
        ext.setDataSource(context, uri, null)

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
            ext.release()
            throw IllegalStateException("No decodable audio stream found in ${track.fileName}")
        }

        ext.selectTrack(audioTrackIndex)
        val mime = format.getString(MediaFormat.KEY_MIME)!!
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            format.setInteger(MediaFormat.KEY_PCM_ENCODING, AudioFormat.ENCODING_PCM_FLOAT)
        }

        val mc = MediaCodec.createDecoderByType(mime)
        mc.configure(format, null, null, 0)
        mc.start()

        val outFmt = mc.outputFormat
        sampleRateHz = outFmt.getIntegerOrDefault(
            MediaFormat.KEY_SAMPLE_RATE,
            format.getIntegerOrDefault(MediaFormat.KEY_SAMPLE_RATE, 44100)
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
            format.getLong(MediaFormat.KEY_DURATION)
        } else track.durationMs * 1000L

        val bits = when {
            format.containsKey("bits-per-sample") -> format.getInteger("bits-per-sample")
            pcmEncoding == AudioFormat.ENCODING_PCM_FLOAT -> 32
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
        while (written < maxFrames && !outputEof && emptyLoops < 32) {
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
                            mc.queueInputBuffer(inIdx, 0, size, ext.sampleTime, 0)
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
                    val outBuf = mc.getOutputBuffer(outIdx)
                    if (outBuf != null && bufferInfo.size > 0) {
                        outBuf.position(bufferInfo.offset)
                        outBuf.limit(bufferInfo.offset + bufferInfo.size)
                        outBuf.order(ByteOrder.LITTLE_ENDIAN)
                        written += decodePcmOutput(outBuf, outStereo, written, maxFrames - written)
                    }
                    mc.releaseOutputBuffer(outIdx, false)
                    if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                        outputEof = true
                    }
                }
                outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                    val nf = mc.outputFormat
                    sampleRateHz = nf.getIntegerOrDefault(MediaFormat.KEY_SAMPLE_RATE, sampleRateHz)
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
        val bps = if (pcmEncoding == AudioFormat.ENCODING_PCM_FLOAT) 4 else 2
        val totalFrames = buf.remaining() / (bps * channels)
        if (totalFrames <= 0) return 0

        val neededCarry = max(0, totalFrames - dstSpaceFrames)
        if (neededCarry > 0 && carryStereo.size < neededCarry * 2) {
            carryStereo = FloatArray(neededCarry * 2 + 2048)
        }
        carryReadFrames = 0
        carryWriteFrames = 0

        var directWritten = 0
        for (f in 0 until totalFrames) {
            val l: Float
            val r: Float
            if (pcmEncoding == AudioFormat.ENCODING_PCM_FLOAT) {
                l = buf.float.coerceIn(-1f, 1f)
                r = if (channels >= 2) buf.float.coerceIn(-1f, 1f) else l
                for (c in 2 until channels) buf.float
            } else {
                l = buf.short / 32768f
                r = if (channels >= 2) buf.short / 32768f else l
                for (c in 2 until channels) buf.short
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
        ext.seekTo(positionMs * 1000L, MediaExtractor.SEEK_TO_CLOSEST_SYNC)
        mc.flush()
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
    }

    private fun MediaFormat.getIntegerOrDefault(key: String, default: Int): Int =
        if (containsKey(key)) getInteger(key) else default
}
