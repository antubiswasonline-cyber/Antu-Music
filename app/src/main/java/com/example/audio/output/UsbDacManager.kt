package com.example.audio.output

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.usb.UsbConstants
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import android.os.Build
import androidx.core.content.ContextCompat
import com.example.core.model.UsbDacDeviceInfo
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Real USB Audio Class / DAC detector backed by Android UsbManager.
 */
class UsbDacManager(private val context: Context) {

    private val usbManager = context.getSystemService(UsbManager::class.java)
    private val _usbDevices = MutableStateFlow<List<UsbDacDeviceInfo>>(emptyList())
    val usbDevices: StateFlow<List<UsbDacDeviceInfo>> = _usbDevices.asStateFlow()

    private val _lastEvent = MutableStateFlow<String?>(null)
    val lastEvent: StateFlow<String?> = _lastEvent.asStateFlow()

    private val actionPermission = "${context.packageName}.USB_PERMISSION"

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context?, intent: Intent?) {
            when (intent?.action) {
                UsbManager.ACTION_USB_DEVICE_ATTACHED,
                UsbManager.ACTION_USB_DEVICE_DETACHED -> {
                    _lastEvent.value = if (intent.action == UsbManager.ACTION_USB_DEVICE_ATTACHED) {
                        "USB device attached"
                    } else {
                        "USB device detached"
                    }
                    refresh()
                }
                actionPermission -> {
                    val granted = intent.getBooleanExtra(UsbManager.EXTRA_PERMISSION_GRANTED, false)
                    _lastEvent.value = if (granted) "USB DAC permission granted" else "USB permission denied"
                    refresh()
                }
            }
        }
    }

    init {
        val filter = IntentFilter().apply {
            addAction(UsbManager.ACTION_USB_DEVICE_ATTACHED)
            addAction(UsbManager.ACTION_USB_DEVICE_DETACHED)
            addAction(actionPermission)
        }
        ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        refresh()
    }

    fun refresh() {
        val map = usbManager?.deviceList.orEmpty()
        _usbDevices.value = map.values.map { d ->
            val hasAudioInterface = (0 until d.interfaceCount).any { idx ->
                d.getInterface(idx).interfaceClass == UsbConstants.USB_CLASS_AUDIO
            }
            val isAudio = d.deviceClass == UsbConstants.USB_CLASS_AUDIO || hasAudioInterface
            UsbDacDeviceInfo(
                deviceId = d.deviceId,
                deviceName = d.deviceName,
                manufacturerName = runCatching { d.manufacturerName }.getOrNull()?.takeIf { it.isNotBlank() } ?: "Unknown Manufacturer",
                productName = runCatching { d.productName }.getOrNull()?.takeIf { it.isNotBlank() } ?: "USB Device ${d.vendorId}:${d.productId}",
                vendorId = d.vendorId,
                productId = d.productId,
                hasPermission = usbManager?.hasPermission(d) == true,
                interfaceCount = d.interfaceCount,
                isAudioClass = isAudio,
                usbVersion = d.version
            )
        }.sortedByDescending { it.isAudioClass }
    }

    fun requestPermission(deviceId: Int) {
        val manager = usbManager ?: return
        val device: UsbDevice = manager.deviceList.values.firstOrNull { it.deviceId == deviceId } ?: return
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0
        val intent = Intent(actionPermission).setPackage(context.packageName)
        val pi = PendingIntent.getBroadcast(context, deviceId, intent, flags)
        manager.requestPermission(device, pi)
    }

    fun release() {
        runCatching { context.unregisterReceiver(receiver) }
    }
}
