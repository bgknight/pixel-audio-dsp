package com.pixeldsp.audio.device

import android.content.Context
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import com.pixeldsp.audio.model.AudioDeviceCategory
import com.pixeldsp.audio.model.ConnectedAudioDevice
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Monitors active audio output routes via [AudioManager.registerAudioDeviceCallback].
 * Prioritizes external/headset routes over the built-in speaker so per-device DSP profiles
 * switch automatically on plug/unplug or Bluetooth connect/disconnect.
 */
class AudioDeviceMonitor(context: Context) {

    private val audioManager = context.getSystemService(AudioManager::class.java)
    private val mainHandler = Handler(Looper.getMainLooper())

    private val _activeDevice = MutableStateFlow(defaultSpeakerDevice())
    val activeDevice: StateFlow<ConnectedAudioDevice> = _activeDevice.asStateFlow()

    private val _rawActiveAndroidDevice = MutableStateFlow<AudioDeviceInfo?>(null)
    val rawActiveAndroidDevice: StateFlow<AudioDeviceInfo?> = _rawActiveAndroidDevice.asStateFlow()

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
        audioManager.registerAudioDeviceCallback(callback, mainHandler)
    }

    fun refreshDevices() {
        val outputs = audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
            .filter { it.isSink }

        val prioritized = outputs.maxByOrNull { routePriority(it.type) }
        _rawActiveAndroidDevice.value = prioritized
        _activeDevice.value = prioritized?.toConnectedDevice() ?: defaultSpeakerDevice()
    }

    private fun routePriority(type: Int): Int = when (type) {
        AudioDeviceInfo.TYPE_USB_HEADSET -> 100
        AudioDeviceInfo.TYPE_USB_DEVICE -> 95
        AudioDeviceInfo.TYPE_USB_ACCESSORY -> 90
        AudioDeviceInfo.TYPE_BLE_HEADSET -> 85
        AudioDeviceInfo.TYPE_BLE_SPEAKER -> 82
        AudioDeviceInfo.TYPE_BLUETOOTH_A2DP -> 80
        AudioDeviceInfo.TYPE_WIRED_HEADSET -> 70
        AudioDeviceInfo.TYPE_WIRED_HEADPHONES -> 65
        AudioDeviceInfo.TYPE_LINE_ANALOG -> 60
        AudioDeviceInfo.TYPE_HDMI, AudioDeviceInfo.TYPE_HDMI_ARC, AudioDeviceInfo.TYPE_HDMI_EARC -> 50
        AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> 10
        else -> 1
    }

    private fun AudioDeviceInfo.toConnectedDevice(): ConnectedAudioDevice {
        val category = when (type) {
            AudioDeviceInfo.TYPE_USB_HEADSET,
            AudioDeviceInfo.TYPE_USB_DEVICE,
            AudioDeviceInfo.TYPE_USB_ACCESSORY -> AudioDeviceCategory.USB_DAC

            AudioDeviceInfo.TYPE_BLE_HEADSET,
            AudioDeviceInfo.TYPE_BLE_SPEAKER,
            AudioDeviceInfo.TYPE_BLUETOOTH_A2DP -> AudioDeviceCategory.BLUETOOTH

            AudioDeviceInfo.TYPE_WIRED_HEADSET,
            AudioDeviceInfo.TYPE_WIRED_HEADPHONES -> AudioDeviceCategory.WIRED_HEADSET

            AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> AudioDeviceCategory.SPEAKER
            else -> AudioDeviceCategory.OTHER
        }

        val rawProduct = productName?.toString()?.trim().orEmpty()
            .removePrefix("USB-Audio - ")
            .trim()
        val rawAddress = address?.trim().orEmpty()
        val display = when {
            rawProduct.isNotBlank() -> rawProduct
            category == AudioDeviceCategory.SPEAKER -> "Pixel Speakers"
            else -> category.label
        }
        val keyIdentifier = when (category) {
            AudioDeviceCategory.BLUETOOTH -> rawAddress.ifBlank { display }
            else -> display
        }.lowercase().replace("\\s+".toRegex(), "_")
        val key = "${category.name}:$keyIdentifier"

        return ConnectedAudioDevice(
            id = id.toString(),
            deviceKey = key,
            displayName = display,
            productName = rawProduct.ifBlank { display },
            address = rawAddress,
            category = category,
            androidDeviceType = type,
            sampleRates = sampleRates.toList()
        )
    }

    private fun defaultSpeakerDevice() = ConnectedAudioDevice(
        id = "speaker",
        deviceKey = "${AudioDeviceCategory.SPEAKER.name}:pixel_speakers",
        displayName = "Pixel Speakers",
        productName = "Pixel Speakers",
        address = "",
        category = AudioDeviceCategory.SPEAKER,
        androidDeviceType = AudioDeviceInfo.TYPE_BUILTIN_SPEAKER,
        sampleRates = listOf(48000)
    )
}
