package com.example.core.repository

import com.example.core.database.AntuAudioDatabase
import com.example.core.database.DiagnosticLogEntity
import com.example.core.database.DspPresetEntity
import com.example.core.database.PlaybackHistoryEntity
import com.example.core.database.PlaylistEntity
import com.example.core.database.PlaylistTrackCrossRef
import com.example.core.database.PlaylistWithCount
import com.example.core.database.TrackEntity
import com.example.core.model.AudioTrackItem
import com.example.core.model.DspPresetItem
import com.example.core.model.EqMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class LibraryRepository(private val db: AntuAudioDatabase) {

    val allTracks: Flow<List<AudioTrackItem>> = db.trackDao().observeAllTracks().map { list ->
        list.map { it.toModel() }
    }

    val favoriteTracks: Flow<List<AudioTrackItem>> = db.trackDao().observeFavorites().map { list ->
        list.map { it.toModel() }
    }

    val recentlyPlayed: Flow<List<AudioTrackItem>> = db.trackDao().observeRecentlyPlayed().map { list ->
        list.map { it.toModel() }
    }

    val recentlyAdded: Flow<List<AudioTrackItem>> = db.trackDao().observeRecentlyAdded().map { list ->
        list.map { it.toModel() }
    }

    val playlists: Flow<List<PlaylistWithCount>> = db.playlistDao().observePlaylists()

    val dspPresets: Flow<List<DspPresetItem>> = db.dspPresetDao().observePresets().map { list ->
        list.map { it.toModel() }
    }

    val playbackHistory: Flow<List<PlaybackHistoryEntity>> = db.historyDao().observeHistory()

    val diagnosticLogs: Flow<List<DiagnosticLogEntity>> = db.diagnosticLogDao().observeLogs()

    fun observePlaylistTracks(playlistId: Long): Flow<List<AudioTrackItem>> =
        db.playlistDao().observeTracksForPlaylist(playlistId).map { list -> list.map { it.toModel() } }

    suspend fun ensureSeeded() = db.ensureSeeded()

    suspend fun upsertTrack(entity: TrackEntity): Long {
        val existing = db.trackDao().getByUri(entity.uriString)
        return if (existing != null) {
            db.trackDao().update(
                entity.copy(
                    id = existing.id,
                    isFavorite = existing.isFavorite,
                    playCount = existing.playCount,
                    lastPlayedMs = existing.lastPlayedMs
                )
            )
            existing.id
        } else {
            db.trackDao().upsert(entity)
        }
    }

    suspend fun insertTracks(entities: List<TrackEntity>): Int {
        val ids = db.trackDao().insertAll(entities)
        return ids.count { it > 0 }
    }

    suspend fun setFavorite(trackId: Long, favorite: Boolean) {
        if (trackId > 0) db.trackDao().setFavorite(trackId, favorite)
    }

    suspend fun updateMetadata(
        trackId: Long,
        title: String,
        artist: String,
        album: String,
        genre: String,
        composer: String,
        year: Int
    ) {
        if (trackId > 0) {
            db.trackDao().updateMetadata(trackId, title, artist, album, genre, composer, year)
        }
    }

    suspend fun recordPlayback(track: AudioTrackItem, engine: String, decoder: String) {
        if (track.id > 0) {
            db.trackDao().recordPlayback(track.id, System.currentTimeMillis())
        }
        db.historyDao().insert(
            PlaybackHistoryEntity(
                trackId = track.id,
                title = track.title,
                artist = track.artist,
                formatBadge = track.qualityBadge,
                engineUsed = engine,
                decoderUsed = decoder
            )
        )
    }

    suspend fun deleteTrack(trackId: Long) {
        if (trackId > 0) db.trackDao().deleteById(trackId)
    }

    suspend fun createPlaylist(name: String, description: String = ""): Long =
        db.playlistDao().insertPlaylist(PlaylistEntity(name = name.trim(), description = description.trim()))

    suspend fun addTrackToPlaylist(playlistId: Long, trackId: Long) {
        if (trackId > 0) {
            db.playlistDao().addTrackToPlaylist(PlaylistTrackCrossRef(playlistId = playlistId, trackId = trackId))
        }
    }

    suspend fun removeTrackFromPlaylist(playlistId: Long, trackId: Long) {
        db.playlistDao().removeTrackFromPlaylist(playlistId, trackId)
    }

    suspend fun deletePlaylist(playlistId: Long) {
        db.playlistDao().deletePlaylist(playlistId)
    }

    suspend fun saveDspPreset(
        name: String,
        description: String,
        eqMode: EqMode,
        gainsDb: List<Float>,
        preampDb: Float,
        crossfeedEnabled: Boolean,
        stereoWidth: Float
    ) {
        db.dspPresetDao().insert(
            DspPresetEntity(
                name = name.trim(),
                description = description.trim(),
                eqModeName = eqMode.name,
                gainsCsv = gainsDb.joinToString(",") { String.format(java.util.Locale.US, "%.1f", it) },
                preampDb = preampDb,
                crossfeedEnabled = crossfeedEnabled,
                stereoWidth = stereoWidth,
                isBuiltIn = false
            )
        )
    }

    suspend fun deleteUserPreset(id: Long) = db.dspPresetDao().deleteUserPreset(id)

    suspend fun logDiagnostic(category: String, level: String, message: String) {
        db.diagnosticLogDao().insert(
            DiagnosticLogEntity(category = category, level = level, message = message)
        )
        db.diagnosticLogDao().prune()
    }

    suspend fun getRecentLogs(): List<DiagnosticLogEntity> = db.diagnosticLogDao().getRecentLogs()

    suspend fun clearLogs() = db.diagnosticLogDao().clear()
    suspend fun clearHistory() = db.historyDao().clear()
}
