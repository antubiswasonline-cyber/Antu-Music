package com.example.audio.scanner

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import com.example.audio.decoder.DsdDecoder
import com.example.audio.decoder.UncompressedPcmDecoder
import com.example.core.database.TrackEntity
import java.io.File
import java.io.FileOutputStream

/**
 * Extracts real audio metadata, format specifications, and embedded album artwork.
 */
object AudioMetadataParser {

    fun parseUri(
        context: Context,
        uri: Uri,
        fallbackFolder: String = "",
        fallbackFileName: String = ""
    ): TrackEntity? {
        var displayName = fallbackFileName
        var sizeBytes = 0L

        runCatching {
            context.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (nameIdx >= 0) displayName = cursor.getString(nameIdx) ?: displayName
                    if (sizeIdx >= 0) sizeBytes = cursor.getLong(sizeIdx)
                }
            }
        }

        val mimeType = context.contentResolver.getType(uri).orEmpty()
        val ext = displayName.substringAfterLast('.', "").lowercase()
        val titleFallback = displayName.substringBeforeLast('.').ifBlank { "Untitled Track" }

        // 1. Check DSD container (.dsf / .dff) directly
        if (ext in setOf("dsf", "dff")) {
            val hdr = DsdDecoder.readHeader(context, uri)
            if (hdr != null) {
                val label = DsdDecoder.dsdLabelForRate(hdr.dsdSampleRate)
                val bitsPerCh = (hdr.dataLength * 8L) / hdr.channels.coerceAtLeast(1)
                val durMs = if (hdr.dsdSampleRate > 0) (bitsPerCh * 1000L) / hdr.dsdSampleRate else 0L
                val bitrate = (hdr.dsdSampleRate * hdr.channels) / 1000
                return TrackEntity(
                    uriString = uri.toString(),
                    title = titleFallback,
                    artist = "Unknown Artist",
                    album = "DSD Archive",
                    genre = "Hi-Res DSD",
                    folderPath = fallbackFolder,
                    fileName = displayName,
                    container = if (hdr.isDsf) "DSF" else "DSDIFF",
                    codec = label,
                    mimeType = mimeType.ifBlank { "audio/dsd" },
                    sampleRateHz = hdr.dsdSampleRate,
                    bitDepth = 1,
                    channels = hdr.channels,
                    bitrateKbps = bitrate,
                    durationMs = durMs,
                    fileSizeBytes = sizeBytes,
                    isDsd = true,
                    dsdRateLabel = label
                )
            }
        }

        // 2. Check uncompressed WAV/RF64/BWF/AIFF headers directly
        val pcmHdr = if (ext in setOf("wav", "wave", "bwf", "rf64", "aiff", "aif", "aifc")) {
            UncompressedPcmDecoder.readHeader(context, uri)
        } else null

        // 3. Extract tags & artwork via MediaMetadataRetriever
        val mmr = MediaMetadataRetriever()
        var title = titleFallback
        var artist = "Unknown Artist"
        var album = "Unknown Album"
        var albumArtist = ""
        var genre = ""
        var composer = ""
        var year = 0
        var trackNum = 0
        var durationMs = 0L
        var bitrateKbps = 0
        var sampleRateHz = pcmHdr?.sampleRateHz ?: 0
        var bitDepth = pcmHdr?.bitDepth ?: 0
        var channels = pcmHdr?.channels ?: 2
        var artworkPath: String? = null

        runCatching {
            mmr.setDataSource(context, uri)
            mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)?.takeIf { it.isNotBlank() }?.let { title = it }
            mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)?.takeIf { it.isNotBlank() }?.let { artist = it }
            mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM)?.takeIf { it.isNotBlank() }?.let { album = it }
            mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST)?.let { albumArtist = it }
            mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_GENRE)?.let { genre = it }
            mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_COMPOSER)?.let { composer = it }
            mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_YEAR)?.toIntOrNull()?.let { year = it }
            mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_CD_TRACK_NUMBER)?.substringBefore('/')?.toIntOrNull()?.let { trackNum = it }
            mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()?.let { durationMs = it }
            mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE)?.toIntOrNull()?.let { bitrateKbps = it / 1000 }
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S && sampleRateHz == 0) {
                mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_SAMPLERATE)?.toIntOrNull()?.let { sampleRateHz = it }
            }
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S && bitDepth == 0) {
                mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITS_PER_SAMPLE)?.toIntOrNull()?.let { bitDepth = it }
            }
            // Cache embedded cover art
            val artBytes = mmr.embeddedPicture
            if (artBytes != null && artBytes.isNotEmpty()) {
                val artDir = File(context.cacheDir, "artwork").apply { mkdirs() }
                val artFile = File(artDir, "art_${uri.toString().hashCode().toUInt()}.jpg")
                if (!artFile.exists()) {
                    FileOutputStream(artFile).use { it.write(artBytes) }
                }
                artworkPath = artFile.absolutePath
            }
        }
        runCatching { mmr.release() }

        if (pcmHdr != null && durationMs == 0L && pcmHdr.sampleRateHz > 0) {
            val bpf = (pcmHdr.bitDepth / 8) * pcmHdr.channels.coerceAtLeast(1)
            if (bpf > 0) durationMs = ((pcmHdr.dataLength / bpf) * 1000L) / pcmHdr.sampleRateHz
        }
        if (pcmHdr != null && bitrateKbps == 0) {
            bitrateKbps = (pcmHdr.sampleRateHz * pcmHdr.bitDepth * pcmHdr.channels) / 1000
        }

        val container = pcmHdr?.container ?: ext.uppercase().ifBlank { "AUDIO" }
        val codec = when {
            pcmHdr != null && pcmHdr.audioFormat == 3 -> "PCM Float"
            pcmHdr != null -> "PCM"
            ext == "flac" -> "FLAC"
            ext == "alac" -> "ALAC"
            ext == "ape" -> "APE"
            ext == "wv" -> "WV"
            ext == "caf" -> "CAF"
            ext == "w64" -> "W64"
            ext == "mp3" -> "MP3"
            ext in setOf("aac", "m4a", "mp4") -> "AAC"
            ext == "ogg" -> "VORBIS"
            ext == "opus" -> "OPUS"
            ext == "amr" -> "AMR"
            ext in setOf("mid", "midi") -> "MIDI"
            ext in setOf("mod", "xm", "s3m", "it", "mptm", "mtm", "stm", "669", "med", "okt", "umx") -> ext.uppercase()
            else -> ext.uppercase().ifBlank { "AUDIO" }
        }

        return TrackEntity(
            uriString = uri.toString(),
            title = title,
            artist = artist,
            album = album,
            albumArtist = albumArtist,
            genre = genre,
            composer = composer,
            year = year,
            trackNumber = trackNum,
            folderPath = fallbackFolder,
            fileName = displayName,
            container = container,
            codec = codec,
            mimeType = mimeType,
            sampleRateHz = sampleRateHz,
            bitDepth = bitDepth,
            channels = channels,
            bitrateKbps = bitrateKbps,
            durationMs = durationMs,
            fileSizeBytes = sizeBytes,
            artworkPath = artworkPath
        )
    }
}
