package com.example.audio.output

import android.content.Context
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.os.Build
import com.example.core.model.OutputDeviceInfo
import com.example.core.model.OutputRouteType
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Live hardware audio output router & capability inspector backed by Android AudioManager.
 */
class OutputRouter(context: Context) {

    private val audioManager = context.getSystemService(AudioManager::class.java)

    private val _devices = MutableStateFlow<List<OutputDeviceInfo>>(emptyList())
    val devices: StateFlow<List<OutputDeviceInfo>> = _devices.asStateFlow()

    @Volatile
    private var _rawDevices: Map<Int, AudioDeviceInfo> = emptyMap()

    @Volatile
    private var onDevicesChangedListener: ((List<OutputDeviceInfo>) -> Unit)? = null

    @Volatile
    private var isReleased = false

    private val callback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) {
            refreshDevices()
        }

        override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) {
            refreshDevices()
        }
    }

    init {
        refreshDevices()
        audioManager?.registerAudioDeviceCallback(callback, null)
    }

    fun setOnDevicesChangedListener(listener: ((List<OutputDeviceInfo>) -> Unit)?) {
        onDevicesChangedListener = listener
    }

    fun refreshDevices() {
        if (isReleased) return
        val list = audioManager?.getDevices(AudioManager.GET_DEVICES_OUTPUTS).orEmpty()
        val nextRaw = LinkedHashMap<Int, AudioDeviceInfo>(list.size)
        val mapped = list.filter { it.isSink }.map { info ->
            nextRaw[info.id] = info
            info.toDomain()
        }
        _rawDevices = nextRaw
        _devices.value = mapped
        onDevicesChangedListener?.invoke(mapped)
    }

    fun getRawDevice(deviceId: Int): AudioDeviceInfo? {
        if (deviceId <= 0) return null
        return _rawDevices[deviceId] ?: audioManager?.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
            ?.firstOrNull { it.id == deviceId }
    }

    fun resolveActiveDevice(preferredId: Int): OutputDeviceInfo? {
        val list = _devices.value
        if (preferredId > 0) {
            list.firstOrNull { it.id == preferredId }?.let { return it }
        }
        // Heuristic matching Android default audio routing priority
        return list.firstOrNull { it.type == OutputRouteType.USB_DAC }
            ?: list.firstOrNull { it.type == OutputRouteType.WIRED }
            ?: list.firstOrNull { it.type == OutputRouteType.BLUETOOTH }
            ?: list.firstOrNull { it.type == OutputRouteType.HDMI }
            ?: list.firstOrNull { it.type == OutputRouteType.SPEAKER }
            ?: list.firstOrNull()
    }

    fun getNativeSampleRateHz(): Int {
        val prop = audioManager?.getProperty(AudioManager.PROPERTY_OUTPUT_SAMPLE_RATE)?.toIntOrNull()
        return prop ?: 48000
    }

    fun getNativeFramesPerBuffer(): Int {
        val prop = audioManager?.getProperty(AudioManager.PROPERTY_OUTPUT_FRAMES_PER_BUFFER)?.toIntOrNull()
        return prop ?: 256
    }

    fun release() {
        if (isReleased) return
        isReleased = true
        onDevicesChangedListener = null
        runCatching { audioManager?.unregisterAudioDeviceCallback(callback) }
        _rawDevices = emptyMap()
    }

    private fun AudioDeviceInfo.toDomain(): OutputDeviceInfo {
        val routeType = when (type) {
            AudioDeviceInfo.TYPE_BUILTIN_SPEAKER,
            AudioDeviceInfo.TYPE_BUILTIN_EARPIECE -> OutputRouteType.SPEAKER
            AudioDeviceInfo.TYPE_WIRED_HEADSET,
            AudioDeviceInfo.TYPE_WIRED_HEADPHONES -> OutputRouteType.WIRED
            AudioDeviceInfo.TYPE_USB_DEVICE,
            AudioDeviceInfo.TYPE_USB_HEADSET,
            AudioDeviceInfo.TYPE_USB_ACCESSORY -> OutputRouteType.USB_DAC
            AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
            AudioDeviceInfo.TYPE_BLUETOOTH_SCO -> OutputRouteType.BLUETOOTH
            AudioDeviceInfo.TYPE_HDMI,
            AudioDeviceInfo.TYPE_HDMI_ARC -> OutputRouteType.HDMI
            AudioDeviceInfo.TYPE_LINE_ANALOG,
            AudioDeviceInfo.TYPE_LINE_DIGITAL -> OutputRouteType.LINE_OUT
            else -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                    (type == AudioDeviceInfo.TYPE_BLE_HEADSET || type == AudioDeviceInfo.TYPE_BLE_SPEAKER)
                ) {
                    OutputRouteType.BLUETOOTH
                } else {
                    OutputRouteType.OTHER
                }
            }
        }

        val encLabels = encodings.map { enc ->
            when (enc) {
                AudioFormat.ENCODING_PCM_16BIT -> "PCM 16"
                AudioFormat.ENCODING_PCM_8BIT -> "PCM 8"
                AudioFormat.ENCODING_PCM_FLOAT -> "PCM Float32"
                AudioFormat.ENCODING_PCM_24BIT_PACKED -> "PCM 24"
                AudioFormat.ENCODING_PCM_32BIT -> "PCM 32"
                AudioFormat.ENCODING_IEC61937 -> "IEC61937"
                else -> "ENC#$enc"
            }
        }.distinct()

        return OutputDeviceInfo(
            id = id,
            productName = productName?.toString()?.takeIf { it.isNotBlank() } ?: routeType.label,
            type = routeType,
            typeCode = type,
            sampleRates = sampleRates.sorted(),
            channelCounts = channelCounts.sorted(),
            encodings = encLabels,
            isSink = isSink,
            supportsFloat = encodings.contains(AudioFormat.ENCODING_PCM_FLOAT),
            supports24Bit = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                encodings.contains(AudioFormat.ENCODING_PCM_24BIT_PACKED)
            } else false,
            supports32Bit = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                encodings.contains(AudioFormat.ENCODING_PCM_32BIT)
            } else false
        )
    }
}
