package com.example.audio.engine

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.core.model.AudioEngineId
import com.example.core.model.BitPerfectStatus
import com.example.core.model.EngineRuntimeStatus
import com.example.core.model.OutputDeviceInfo
import com.example.core.model.OutputRouteType
import com.example.core.model.ResamplerMethod
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class EngineManagerFallbackTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        AudioEngineManager.detectAllEngines(context)
    }

    @Test
    fun `fallback chain excludes unbundled engines and ends with available backends`() {
        val chain = AudioEngineManager.buildFallbackChain(
            preferred = AudioEngineId.FFMPEG_CUSTOM,
            fileExtension = "flac",
            isTestSignal = false,
            speed = 1.0f
        )
        assertFalse(chain.contains(AudioEngineId.FFMPEG_CUSTOM))
        assertFalse(chain.contains(AudioEngineId.LIBVLC_BACKEND))
        assertTrue(chain.isNotEmpty())
        assertTrue(chain.contains(AudioEngineId.AUDIOTRACK_PRO))
    }

    @Test
    fun `fallback chain prioritizes simulated available native engine and keeps AudioTrack backup`() {
        AudioEngineManager.updateEngineStatus(
            AudioEngineId.OBOE_NATIVE,
            EngineRuntimeStatus.AVAILABLE,
            "Test probe"
        )
        val chain = AudioEngineManager.buildFallbackChain(
            preferred = AudioEngineId.AUTO,
            fileExtension = "wav",
            isTestSignal = false,
            speed = 1.0f
        )
        assertEquals(AudioEngineId.OBOE_NATIVE, chain.first())
        assertTrue(chain.contains(AudioEngineId.AUDIOTRACK_PRO))
        assertTrue(chain.contains(AudioEngineId.PLATFORM_MEDIA))
    }

    @Test
    fun `midi files route strictly to Platform MediaPlayer`() {
        val chain = AudioEngineManager.buildFallbackChain(
            preferred = AudioEngineId.AUTO,
            fileExtension = "mid",
            isTestSignal = false,
            speed = 1.0f
        )
        assertEquals(listOf(AudioEngineId.PLATFORM_MEDIA), chain)
    }

    @Test
    fun `direct native engines can pass bit-perfect software checks on USB DAC`() {
        val dac = OutputDeviceInfo(
            id = 42,
            productName = "USB Reference DAC",
            type = OutputRouteType.USB_DAC,
            typeCode = 22,
            sampleRates = listOf(44100, 48000, 96000, 192000),
            channelCounts = listOf(2),
            encodings = listOf("PCM 32-bit Float"),
            isSink = true,
            supportsFloat = true,
            supports24Bit = true,
            supports32Bit = true
        )
        val oboeReport = AudioEngineManager.evaluateBitPerfect(
            bitPerfectModeEnabled = true,
            activeEngine = AudioEngineId.OBOE_NATIVE,
            isDsdSource = false,
            dspProcessingActive = false,
            resamplerMethod = ResamplerMethod.NONE,
            sourceSampleRateHz = 96000,
            outputSampleRateHz = 96000,
            sourceBitDepth = 24,
            outputEncodingLabel = "PCM 32-bit Float (AAudio/Exclusive)",
            volume = 1.0f,
            playbackSpeed = 1.0f,
            outputDevice = dac,
            androidMixerRateHz = 48000
        )
        assertEquals(BitPerfectStatus.VERIFIED, oboeReport.status)

        val aaudioReport = AudioEngineManager.evaluateBitPerfect(
            bitPerfectModeEnabled = true,
            activeEngine = AudioEngineId.AAUDIO_NATIVE,
            isDsdSource = false,
            dspProcessingActive = false,
            resamplerMethod = ResamplerMethod.NONE,
            sourceSampleRateHz = 96000,
            outputSampleRateHz = 96000,
            sourceBitDepth = 24,
            outputEncodingLabel = "PCM 32-bit Float (AAudio/Exclusive)",
            volume = 1.0f,
            playbackSpeed = 1.0f,
            outputDevice = dac,
            androidMixerRateHz = 48000
        )
        assertEquals(BitPerfectStatus.VERIFIED, aaudioReport.status)
    }

    @Test
    fun `native engines never claim bit-perfect verified over internal speaker`() {
        val speaker = OutputDeviceInfo(
            id = 1,
            productName = "Internal Speaker",
            type = OutputRouteType.SPEAKER,
            typeCode = 2,
            sampleRates = listOf(48000),
            channelCounts = listOf(2),
            encodings = listOf("PCM 16-bit"),
            isSink = true,
            supportsFloat = false,
            supports24Bit = false,
            supports32Bit = false
        )
        val report = AudioEngineManager.evaluateBitPerfect(
            bitPerfectModeEnabled = true,
            activeEngine = AudioEngineId.OBOE_NATIVE,
            isDsdSource = false,
            dspProcessingActive = false,
            resamplerMethod = ResamplerMethod.NONE,
            sourceSampleRateHz = 48000,
            outputSampleRateHz = 48000,
            sourceBitDepth = 16,
            outputEncodingLabel = "PCM 32-bit Float (AAudio/Shared)",
            volume = 1.0f,
            playbackSpeed = 1.0f,
            outputDevice = speaker,
            androidMixerRateHz = 48000
        )
        assertEquals(BitPerfectStatus.HARDWARE_CONVERSION, report.status)
        assertFalse(report.status.isVerified)
    }
}
