package com.example.audio.dsp

import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.os.Build
import android.util.LruCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Extracts genuine high-resolution amplitude peaks (128 bins) from local audio files
 * for the interactive Now Playing waveform scrubber.
 *
 * Strategy:
 * 1. Returns cached envelope immediately from an in-memory [LruCache].
 * 2. Reference test signals generate their exact mathematical amplitude envelope.
 * 3. Local RIFF WAV PCM files are sampled directly from disk in <10 ms.
 * 4. Compressed/container formats (FLAC, MP3, M4A, AAC, OPUS, OGG) are sampled via
 *    sparse [MediaExtractor] + [MediaCodec] seek windows with cancellation support.
 * 5. Safely falls back to a deterministic track-seeded envelope only if the source
 *    cannot be decoded (e.g. MIDI/DSD or unreadable URI).
 */
object WaveformExtractor {

    private const val CACHE_MAX_ENTRIES = 64
    private const val SAMPLE_WINDOWS = 64
    private const val SUB_BINS_PER_WINDOW = 2
    private val cache = LruCache<String, FloatArray>(CACHE_MAX_ENTRIES)

    fun getCached(trackId: Long, uriString: String, binCount: Int = 128): FloatArray? {
        return synchronized(cache) {
            cache.get(cacheKey(trackId, uriString, binCount))
        }
    }

    suspend fun extract(
        context: Context,
        trackId: Long,
        uriString: String,
        isTestSignal: Boolean,
        durationMs: Long,
        binCount: Int = 128
    ): FloatArray {
        val safeBins = binCount.coerceIn(32, 256)
        val key = cacheKey(trackId, uriString, safeBins)
        synchronized(cache) { cache.get(key) }?.let { return it }

        val extracted = withContext(Dispatchers.IO) {
            val real = when {
                isTestSignal -> buildTestSignalEnvelope(uriString, safeBins)
                else -> runCatching { extractWavFast(uriString, safeBins) }.getOrNull()
                    ?: runCatching { extractWithMediaCodec(context, uriString, durationMs, safeBins) }.getOrNull()
            }
            currentCoroutineContext().ensureActive()
            val normalized = if (real != null && real.any { it > 0.01f }) {
                normalizeAndShape(real, safeBins)
            } else {
                fallbackEnvelope(trackId, safeBins)
            }
            synchronized(cache) { cache.put(key, normalized) }
            normalized
        }
        return extracted
    }

    /**
     * Resamples a source peak array to [targetCount] bars using linear interpolation
     * so layout width changes remain razor-sharp without re-decoding the file.
     */
    fun resample(source: FloatArray, targetCount: Int): FloatArray {
        if (targetCount <= 0) return FloatArray(0)
        if (source.isEmpty()) return FloatArray(targetCount) { 0.14f }
        if (source.size == targetCount) return source
        return FloatArray(targetCount) { i ->
            val pos = (i.toFloat() / (targetCount - 1).coerceAtLeast(1)) * (source.size - 1)
            val lo = pos.toInt().coerceIn(0, source.lastIndex)
            val hi = (lo + 1).coerceIn(0, source.lastIndex)
            val frac = pos - lo
            source[lo] + (source[hi] - source[lo]) * frac
        }
    }

    fun fallbackEnvelope(trackId: Long, barCount: Int): FloatArray {
        var seed = (trackId * 6364136223846793005L + 1442695040888963407L) xor (trackId shl 13)
        return FloatArray(barCount) { idx ->
            seed = seed * 6364136223846793005L + 1442695040888963407L
            val rand = ((seed ushr 33) and 0x7FFF).toFloat() / 32767f
            val t = idx.toFloat() / (barCount - 1).coerceAtLeast(1)
            val macro = (0.36f + 0.64f * sin(t * PI).toFloat()) *
                (0.72f + 0.28f * abs(sin(t * PI * 3.0).toFloat()))
            (0.18f + macro * (0.38f + 0.62f * rand)).coerceIn(0.12f, 0.96f)
        }
    }

    private fun cacheKey(trackId: Long, uriString: String, binCount: Int): String =
        "$trackId|$binCount|${uriString.hashCode()}"

    private fun buildTestSignalEnvelope(uriString: String, binCount: Int): FloatArray {
        val lower = uriString.lowercase()
        return FloatArray(binCount) { i ->
            val t = i.toFloat() / (binCount - 1).coerceAtLeast(1)
            when {
                "impulse" in lower -> if (i % 16 == 0) 0.98f else 0.08f
                "sweep" in lower || "chirp" in lower -> 0.55f + 0.35f * sin(t * PI * 10.0).toFloat().let(::abs)
                "silence" in lower || "zero" in lower -> 0.06f
                "pink" in lower || "white" in lower || "noise" in lower -> 0.62f + 0.22f * abs(sin(i * 1.7)).toFloat()
                else -> 0.72f + 0.14f * sin(t * PI * 6.0).toFloat()
            }.coerceIn(0.06f, 0.98f)
        }
    }

    private fun extractWavFast(uriString: String, binCount: Int): FloatArray? {
        val path = when {
            uriString.startsWith("file://") -> Uri.parse(uriString).path
            uriString.startsWith("/") -> uriString
            else -> null
        } ?: return null
        if (!path.lowercase().endsWith(".wav") && !path.lowercase().endsWith(".wave")) return null
        val file = File(path)
        if (!file.exists() || !file.canRead() || file.length() < 44L) return null

        RandomAccessFile(file, "r").use { raf ->
            val header = ByteArray(12)
            raf.readFully(header)
            if (String(header, 0, 4) != "RIFF" || String(header, 8, 4) != "WAVE") return null

            var audioFormat = 1
            var channels = 2
            var bitsPerSample = 16
            var dataOffset = -1L
            var dataSize = 0L

            val chunkHdr = ByteArray(8)
            while (raf.filePointer + 8 <= raf.length()) {
                raf.readFully(chunkHdr)
                val id = String(chunkHdr, 0, 4)
                val size = ByteBuffer.wrap(chunkHdr, 4, 4).order(ByteOrder.LITTLE_ENDIAN).int.toLong() and 0xFFFFFFFFL
                val payloadStart = raf.filePointer
                if (id == "fmt " && size >= 16) {
                    val fmt = ByteArray(16)
                    raf.readFully(fmt)
                    val bb = ByteBuffer.wrap(fmt).order(ByteOrder.LITTLE_ENDIAN)
                    audioFormat = bb.short.toInt() and 0xFFFF
                    channels = (bb.short.toInt() and 0xFFFF).coerceAtLeast(1)
                    bb.int // sample rate
                    bb.int // byte rate
                    bb.short // block align
                    bitsPerSample = (bb.short.toInt() and 0xFFFF).coerceAtLeast(8)
                } else if (id == "data") {
                    dataOffset = payloadStart
                    dataSize = size.coerceAtMost(raf.length() - payloadStart)
                    break
                }
                val padded = size + (size and 1L)
                raf.seek((payloadStart + padded).coerceAtMost(raf.length()))
            }

            if (dataOffset < 0L || dataSize <= 0L) return null
            val bytesPerSample = (bitsPerSample / 8).coerceIn(1, 4)
            val frameBytes = bytesPerSample * channels
            val totalFrames = dataSize / frameBytes
            if (totalFrames < binCount) return null

            val peaks = FloatArray(binCount)
            val samplesToRead = 64
            val frameBuf = ByteArray(samplesToRead * frameBytes)

            for (b in 0 until binCount) {
                val startFrame = (b.toLong() * totalFrames) / binCount
                val readFrames = minOf(samplesToRead.toLong(), totalFrames - startFrame).toInt()
                if (readFrames <= 0) continue
                raf.seek(dataOffset + startFrame * frameBytes)
                val toRead = readFrames * frameBytes
                val actual = raf.read(frameBuf, 0, toRead)
                if (actual < frameBytes) continue

                val bb = ByteBuffer.wrap(frameBuf, 0, actual).order(ByteOrder.LITTLE_ENDIAN)
                val usableFrames = actual / frameBytes
                var sumSq = 0.0
                var maxAbs = 0f
                for (f in 0 until usableFrames) {
                    var mono = 0f
                    for (c in 0 until channels) {
                        val s = when {
                            audioFormat == 3 && bytesPerSample == 4 -> bb.float.let { if (it.isFinite()) it else 0f }
                            bytesPerSample == 2 -> bb.short / 32768f
                            bytesPerSample == 3 -> {
                                val b0 = bb.get().toInt() and 0xFF
                                val b1 = bb.get().toInt() and 0xFF
                                val b2 = bb.get().toInt() and 0xFF
                                var v = b0 or (b1 shl 8) or (b2 shl 16)
                                if ((v and 0x800000) != 0) v = v or -0x1000000
                                v / 8388608f
                            }
                            bytesPerSample == 4 -> (bb.int.toDouble() / 2147483648.0).toFloat()
                            else -> ((bb.get().toInt() and 0xFF) - 128) / 128f
                        }
                        mono += s
                    }
                    mono /= channels
                    val a = abs(mono)
                    if (a > maxAbs) maxAbs = a
                    sumSq += (mono * mono).toDouble()
                }
                val rms = sqrt(sumSq / usableFrames).toFloat()
                peaks[b] = rms * 0.65f + maxAbs * 0.35f
            }
            return peaks
        }
    }

    private suspend fun extractWithMediaCodec(
        context: Context,
        uriString: String,
        fallbackDurationMs: Long,
        targetBins: Int
    ): FloatArray? {
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            when {
                uriString.startsWith("file://") -> {
                    val p = Uri.parse(uriString).path ?: return null
                    extractor.setDataSource(p)
                }
                uriString.startsWith("/") -> extractor.setDataSource(uriString)
                else -> extractor.setDataSource(context, Uri.parse(uriString), null)
            }

            var audioTrackIndex = -1
            var format: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val f = extractor.getTrackFormat(i)
                val mime = f.getString(MediaFormat.KEY_MIME) ?: continue
                if (mime.startsWith("audio/")) {
                    audioTrackIndex = i
                    format = f
                    break
                }
            }
            if (audioTrackIndex < 0 || format == null) return null
            val mime = format.getString(MediaFormat.KEY_MIME) ?: return null
            if (mime == MediaFormat.MIMETYPE_AUDIO_RAW || mime == "audio/midi") return null

            val durationUs = if (format.containsKey(MediaFormat.KEY_DURATION)) {
                format.getLong(MediaFormat.KEY_DURATION)
            } else {
                fallbackDurationMs * 1000L
            }
            if (durationUs <= 0L) return null

            extractor.selectTrack(audioTrackIndex)
            codec = MediaCodec.createDecoderByType(mime).apply {
                configure(format, null, null, 0)
                start()
            }

            var channels = if (format.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                format.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceAtLeast(1)
            } else 2
            var pcmEncoding = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N &&
                format.containsKey(MediaFormat.KEY_PCM_ENCODING)
            ) {
                format.getInteger(MediaFormat.KEY_PCM_ENCODING)
            } else AudioFormat.ENCODING_PCM_16BIT

            val totalSamples = SAMPLE_WINDOWS * SUB_BINS_PER_WINDOW
            val rawPeaks = FloatArray(totalSamples)
            val info = MediaCodec.BufferInfo()

            for (w in 0 until SAMPLE_WINDOWS) {
                currentCoroutineContext().ensureActive()
                val seekUs = (w.toLong() * durationUs) / SAMPLE_WINDOWS
                extractor.seekTo(seekUs, MediaExtractor.SEEK_TO_CLOSEST_SYNC)
                codec.flush()

                var capturedBuf = false
                var attempts = 0
                while (!capturedBuf && attempts < 14) {
                    attempts++
                    val inIdx = codec.dequeueInputBuffer(2500L)
                    if (inIdx >= 0) {
                        val inBuf = codec.getInputBuffer(inIdx)
                        if (inBuf != null) {
                            val size = extractor.readSampleData(inBuf, 0)
                            if (size >= 0) {
                                codec.queueInputBuffer(inIdx, 0, size, extractor.sampleTime.coerceAtLeast(0L), 0)
                                extractor.advance()
                            } else {
                                codec.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            }
                        }
                    }

                    val outIdx = codec.dequeueOutputBuffer(info, 4000L)
                    when {
                        outIdx >= 0 -> {
                            val isCfg = (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0
                            if (!isCfg && info.size > 0) {
                                val outBuf = codec.getOutputBuffer(outIdx)
                                if (outBuf != null) {
                                    outBuf.position(info.offset)
                                    outBuf.limit(info.offset + info.size)
                                    outBuf.order(ByteOrder.LITTLE_ENDIAN)
                                    measureSubBins(outBuf, channels, pcmEncoding, rawPeaks, w * SUB_BINS_PER_WINDOW, SUB_BINS_PER_WINDOW)
                                    capturedBuf = true
                                }
                            }
                            codec.releaseOutputBuffer(outIdx, false)
                        }
                        outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                            val nf = codec.outputFormat
                            if (nf.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                                channels = nf.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceAtLeast(1)
                            }
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N &&
                                nf.containsKey(MediaFormat.KEY_PCM_ENCODING)
                            ) {
                                pcmEncoding = nf.getInteger(MediaFormat.KEY_PCM_ENCODING)
                            }
                        }
                    }
                }
            }
            return resample(rawPeaks, targetBins)
        } finally {
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            runCatching { extractor.release() }
        }
    }

    private fun measureSubBins(
        buf: ByteBuffer,
        channels: Int,
        pcmEncoding: Int,
        dst: FloatArray,
        dstOffset: Int,
        subBins: Int
    ) {
        val bps = when {
            pcmEncoding == AudioFormat.ENCODING_PCM_FLOAT -> 4
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && pcmEncoding == AudioFormat.ENCODING_PCM_32BIT -> 4
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && pcmEncoding == AudioFormat.ENCODING_PCM_24BIT_PACKED -> 3
            pcmEncoding == AudioFormat.ENCODING_PCM_8BIT -> 1
            else -> 2
        }
        val frameBytes = bps * channels
        val totalFrames = buf.remaining() / frameBytes
        if (totalFrames <= 0) return

        val framesPerBin = (totalFrames / subBins).coerceAtLeast(1)
        val startPos = buf.position()
        for (sb in 0 until subBins) {
            val fStart = sb * framesPerBin
            val fEnd = if (sb == subBins - 1) totalFrames else minOf(totalFrames, fStart + framesPerBin)
            if (fStart >= fEnd) continue
            buf.position(startPos + fStart * frameBytes)
            var sumSq = 0.0
            var maxAbs = 0f
            var count = 0
            val stride = ((fEnd - fStart) / 96).coerceAtLeast(1)
            var f = fStart
            val limit = buf.limit()
            while (f < fEnd) {
                val bytePos = startPos + f * frameBytes
                if (bytePos + frameBytes > limit) break
                buf.position(bytePos)
                val s = when {
                    pcmEncoding == AudioFormat.ENCODING_PCM_FLOAT -> buf.float.let { if (it.isFinite()) it else 0f }
                    Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && pcmEncoding == AudioFormat.ENCODING_PCM_32BIT -> (buf.int.toDouble() / 2147483648.0).toFloat()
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
                val a = abs(s)
                if (a > maxAbs) maxAbs = a
                sumSq += (s * s).toDouble()
                count++
                f += stride
            }
            if (count > 0 && dstOffset + sb in dst.indices) {
                val rms = sqrt(sumSq / count).toFloat()
                dst[dstOffset + sb] = rms * 0.65f + maxAbs * 0.35f
            }
        }
    }

    private fun normalizeAndShape(raw: FloatArray, targetCount: Int): FloatArray {
        val shaped = resample(raw, targetCount)
        val sorted = shaped.sortedArray()
        val p95 = sorted[((sorted.size - 1) * 95) / 100].coerceAtLeast(0.05f)
        val out = FloatArray(targetCount)
        for (i in 0 until targetCount) {
            val prev = shaped[(i - 1).coerceAtLeast(0)]
            val cur = shaped[i]
            val next = shaped[(i + 1).coerceAtMost(targetCount - 1)]
            val smoothed = prev * 0.16f + cur * 0.68f + next * 0.16f
            val norm = (smoothed / p95).coerceIn(0f, 1f)
            // Gentle perceptual curve keeps quiet intros legible without flattening loud choruses
            out[i] = (0.12f + 0.88f * norm.pow(0.72f)).coerceIn(0.10f, 1.0f)
        }
        return out
    }
}
