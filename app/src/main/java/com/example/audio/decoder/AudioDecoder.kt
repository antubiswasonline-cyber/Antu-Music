package com.example.audio.decoder

import android.content.Context
import com.example.core.model.AudioDecoderId
import com.example.core.model.AudioTrackItem

data class DecodedFormatInfo(
    val decoderId: AudioDecoderId,
    val implementationName: String,
    val container: String,
    val codec: String,
    val sampleRateHz: Int,
    val bitDepth: Int,
    val channels: Int,
    val durationMs: Long,
    val isDsd: Boolean = false,
    val dsdOutputModeLabel: String = "PCM Direct"
)

interface AudioDecoder {
    val id: AudioDecoderId
    fun canDecode(track: AudioTrackItem): Boolean
    fun open(context: Context, track: AudioTrackItem): DecodedFormatInfo

    /**
     * Reads up to [maxFrames] stereo (interleaved L, R) float samples in range [-1f, 1f]
     * into [outStereo], returning the number of frames written, or -1 on EOF.
     */
    fun readFrames(outStereo: FloatArray, maxFrames: Int): Int

    fun seekTo(positionMs: Long)
    fun close()
}
