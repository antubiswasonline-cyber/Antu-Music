package com.example.core.database

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.example.core.model.AudioTrackItem
import com.example.core.model.DspPresetItem
import com.example.core.model.EqMode

@Entity(
    tableName = "tracks",
    indices = [
        Index(value = ["uriString"], unique = true),
        Index(value = ["album"]),
        Index(value = ["artist"]),
        Index(value = ["genre"]),
        Index(value = ["folderPath"]),
        Index(value = ["isFavorite"])
    ]
)
data class TrackEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val uriString: String,
    val title: String,
    val artist: String,
    val album: String,
    val albumArtist: String = "",
    val genre: String = "",
    val composer: String = "",
    val year: Int = 0,
    val trackNumber: Int = 0,
    val folderPath: String = "",
    val fileName: String = "",
    val container: String = "",
    val codec: String = "",
    val mimeType: String = "",
    val sampleRateHz: Int = 0,
    val bitDepth: Int = 0,
    val channels: Int = 2,
    val bitrateKbps: Int = 0,
    val durationMs: Long = 0L,
    val fileSizeBytes: Long = 0L,
    val isDsd: Boolean = false,
    val dsdRateLabel: String = "",
    val replayGainDb: Float = 0f,
    val artworkPath: String? = null,
    val isFavorite: Boolean = false,
    val playCount: Int = 0,
    val lastPlayedMs: Long = 0L,
    val dateAddedMs: Long = System.currentTimeMillis()
) {
    fun toModel() = AudioTrackItem(
        id = id,
        uriString = uriString,
        title = title,
        artist = artist,
        album = album,
        albumArtist = albumArtist,
        genre = genre,
        composer = composer,
        year = year,
        trackNumber = trackNumber,
        folderPath = folderPath,
        fileName = fileName,
        container = container,
        codec = codec,
        mimeType = mimeType,
        sampleRateHz = sampleRateHz,
        bitDepth = bitDepth,
        channels = channels,
        bitrateKbps = bitrateKbps,
        durationMs = durationMs,
        fileSizeBytes = fileSizeBytes,
        isDsd = isDsd,
        dsdRateLabel = dsdRateLabel,
        replayGainDb = replayGainDb,
        artworkPath = artworkPath,
        isFavorite = isFavorite,
        playCount = playCount,
        lastPlayedMs = lastPlayedMs,
        dateAddedMs = dateAddedMs
    )
}

@Entity(tableName = "playlists")
data class PlaylistEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val description: String = "",
    val createdAtMs: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "playlist_tracks",
    primaryKeys = ["playlistId", "trackId"],
    foreignKeys = [
        ForeignKey(
            entity = PlaylistEntity::class,
            parentColumns = ["id"],
            childColumns = ["playlistId"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = TrackEntity::class,
            parentColumns = ["id"],
            childColumns = ["trackId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("trackId")]
)
data class PlaylistTrackCrossRef(
    val playlistId: Long,
    val trackId: Long,
    val position: Int = 0,
    val addedAtMs: Long = System.currentTimeMillis()
)

@Entity(tableName = "dsp_presets")
data class DspPresetEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val description: String,
    val eqModeName: String = EqMode.BAND_10.name,
    val gainsCsv: String,
    val preampDb: Float = 0f,
    val crossfeedEnabled: Boolean = false,
    val stereoWidth: Float = 1.0f,
    val isBuiltIn: Boolean = false
) {
    fun toModel() = DspPresetItem(
        id = id,
        name = name,
        description = description,
        eqMode = runCatching { EqMode.valueOf(eqModeName) }.getOrDefault(EqMode.BAND_10),
        gainsDb = gainsCsv.split(",").mapNotNull { it.trim().toFloatOrNull() },
        preampDb = preampDb,
        crossfeedEnabled = crossfeedEnabled,
        stereoWidth = stereoWidth,
        isBuiltIn = isBuiltIn
    )
}

@Entity(tableName = "playback_history")
data class PlaybackHistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val trackId: Long,
    val title: String,
    val artist: String,
    val formatBadge: String,
    val engineUsed: String,
    val decoderUsed: String,
    val playedAtMs: Long = System.currentTimeMillis()
)

@Entity(tableName = "diagnostic_logs")
data class DiagnosticLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val timestampMs: Long = System.currentTimeMillis(),
    val category: String,
    val level: String,
    val message: String
)
