package com.example.core.database

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import com.example.core.model.EqMode

@Database(
    entities = [
        TrackEntity::class,
        PlaylistEntity::class,
        PlaylistTrackCrossRef::class,
        DspPresetEntity::class,
        PlaybackHistoryEntity::class,
        DiagnosticLogEntity::class
    ],
    version = 1,
    exportSchema = false
)
abstract class AntuAudioDatabase : RoomDatabase() {
    abstract fun trackDao(): TrackDao
    abstract fun playlistDao(): PlaylistDao
    abstract fun dspPresetDao(): DspPresetDao
    abstract fun historyDao(): HistoryDao
    abstract fun diagnosticLogDao(): DiagnosticLogDao

    suspend fun ensureSeeded() {
        if (dspPresetDao().count() == 0) {
            dspPresetDao().insertAll(defaultPresets())
        }
    }

    companion object {
        @Volatile
        private var INSTANCE: AntuAudioDatabase? = null

        fun getInstance(context: Context): AntuAudioDatabase =
            INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AntuAudioDatabase::class.java,
                    "antu_audio.db"
                )
                    .fallbackToDestructiveMigration(dropAllTables = true)
                    .build()
                    .also { INSTANCE = it }
            }

        private fun defaultPresets(): List<DspPresetEntity> = listOf(
            DspPresetEntity(
                name = "Flat Reference",
                description = "Neutral studio target — 0 dB across all bands",
                eqModeName = EqMode.BAND_10.name,
                gainsCsv = "0,0,0,0,0,0,0,0,0,0",
                preampDb = 0f,
                isBuiltIn = true
            ),
            DspPresetEntity(
                name = "Harman Over-Ear",
                description = "Sub-bass warmth with smooth upper-mid presence",
                eqModeName = EqMode.BAND_10.name,
                gainsCsv = "4.0,3.0,1.0,-0.5,0.0,0.5,1.5,2.5,1.5,0.5",
                preampDb = -4.0f,
                isBuiltIn = true
            ),
            DspPresetEntity(
                name = "Warm Tube",
                description = "Gentle low-mid body and relaxed treble sheen",
                eqModeName = EqMode.BAND_10.name,
                gainsCsv = "1.5,2.5,2.0,1.0,0.0,-0.5,-1.0,-1.5,-2.0,-2.5",
                preampDb = -2.5f,
                crossfeedEnabled = true,
                stereoWidth = 0.95f,
                isBuiltIn = true
            ),
            DspPresetEntity(
                name = "Vocal Clarity",
                description = "Open midrange presence for acoustic & jazz recordings",
                eqModeName = EqMode.BAND_10.name,
                gainsCsv = "-1.5,-1.0,-0.5,0.5,1.5,2.5,3.0,2.0,1.0,0.0",
                preampDb = -3.0f,
                isBuiltIn = true
            ),
            DspPresetEntity(
                name = "Sub-Bass Shelf",
                description = "Clean extended foundation for open-back planar cans",
                eqModeName = EqMode.BAND_10.name,
                gainsCsv = "5.0,4.0,2.0,0.5,0.0,0.0,0.0,0.5,1.0,1.0",
                preampDb = -5.0f,
                isBuiltIn = true
            ),
            DspPresetEntity(
                name = "Late-Night Intimate",
                description = "Gentle crossfeed with low-volume Fletcher-Munson contour",
                eqModeName = EqMode.BAND_10.name,
                gainsCsv = "3.0,2.0,0.5,0.0,-0.5,-0.5,0.0,0.5,1.5,2.0",
                preampDb = -3.0f,
                crossfeedEnabled = true,
                stereoWidth = 0.85f,
                isBuiltIn = true
            )
        )
    }
}
