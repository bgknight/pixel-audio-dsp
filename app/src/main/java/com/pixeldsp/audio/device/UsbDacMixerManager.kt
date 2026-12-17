package com.pixeldsp.audio.device

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioMixerAttributes
import android.os.Build
import android.util.Log
import androidx.annotation.RequiresApi
import com.pixeldsp.audio.model.UsbMixerInfo
import com.pixeldsp.audio.model.UsbMixerOption
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Inspects and configures USB-C DAC mixer attributes (sample rate, bit depth, bit-perfect mode)
 * via [AudioManager.getSupportedMixerAttributes] and [AudioManager.setPreferredMixerAttributes] (API 34+).
 */
class UsbDacMixerManager(context: Context) {

    private val audioManager = context.getSystemService(AudioManager::class.java)

    private val _usbMixerInfo = MutableStateFlow(UsbMixerInfo())
    val usbMixerInfo: StateFlow<UsbMixerInfo> = _usbMixerInfo.asStateFlow()

    private var currentUsbDevice: AudioDeviceInfo? = null
    private var cachedOptions: Map<String, AudioMixerAttributes> = emptyMap()

    private val mediaAttributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
        .build()

    fun refresh(activeDevice: AudioDeviceInfo?) {
        val isUsb = activeDevice != null && (
            activeDevice.type == AudioDeviceInfo.TYPE_USB_HEADSET ||
                activeDevice.type == AudioDeviceInfo.TYPE_USB_DEVICE ||
                activeDevice.type == AudioDeviceInfo.TYPE_USB_ACCESSORY
            )

        if (!isUsb || activeDevice == null) {
            currentUsbDevice = null
            cachedOptions = emptyMap()
            _usbMixerInfo.value = UsbMixerInfo(
                isUsbConnected = false,
                isApiSupported = Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE
            )
            return
        }

        currentUsbDevice = activeDevice
        val deviceName = activeDevice.productName?.toString()?.ifBlank { "USB-C Audio" } ?: "USB-C Audio"

        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val maxRate = activeDevice.sampleRates.maxOrNull()
            _usbMixerInfo.value = UsbMixerInfo(
                isUsbConnected = true,
                isApiSupported = false,
                deviceName = deviceName,
                activeSampleRateHz = maxRate,
                statusNote = "USB mixer attribute selection requires Android 14 (API 34)+."
            )
            return
        }

        refreshApi34(activeDevice, deviceName)
    }

    @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    private fun refreshApi34(device: AudioDeviceInfo, deviceName: String) {
        try {
            val supported = audioManager.getSupportedMixerAttributes(device)
            val preferred = audioManager.getPreferredMixerAttributes(mediaAttributes, device)

            val map = mutableMapOf<String, AudioMixerAttributes>()
            val options = supported.map { attrs ->
                val format = attrs.format
                val isBitPerfect = attrs.mixerBehavior == AudioMixerAttributes.MIXER_BEHAVIOR_BIT_PERFECT
                val optionId = "${format.sampleRate}_${format.encoding}_${format.channelMask}_$isBitPerfect"
                map[optionId] = attrs
                val isActive = preferred != null &&
                    preferred.format.sampleRate == format.sampleRate &&
                    preferred.format.encoding == format.encoding &&
                    preferred.mixerBehavior == attrs.mixerBehavior

                UsbMixerOption(
                    id = optionId,
                    sampleRateHz = format.sampleRate,
                    encoding = format.encoding,
                    encodingLabel = formatEncoding(format.encoding),
                    channelMask = format.channelMask,
                    channelCount = format.channelCount,
                    isBitPerfect = isBitPerfect,
                    isActive = isActive
                )
            }
            cachedOptions = map

            val activeOption = options.firstOrNull { it.isActive }
            val fallbackRate = device.sampleRates.maxOrNull() ?: 48000

            _usbMixerInfo.value = UsbMixerInfo(
                isUsbConnected = true,
                isApiSupported = true,
                deviceName = deviceName,
                activeSampleRateHz = activeOption?.sampleRateHz ?: preferred?.format?.sampleRate ?: fallbackRate,
                activeBitDepthLabel = activeOption?.encodingLabel
                    ?: preferred?.format?.encoding?.let(::formatEncoding)
                    ?: "Default Mixer",
                isBitPerfectActive = activeOption?.isBitPerfect
                    ?: (preferred?.mixerBehavior == AudioMixerAttributes.MIXER_BEHAVIOR_BIT_PERFECT),
                supportedOptions = options,
                statusNote = when {
                    options.isEmpty() -> "Connected DAC reports standard Android mixer routing."
                    activeOption?.isBitPerfect == true ->
                        "Bit-Perfect USB routing active (bypasses Android software DSP)."
                    else -> "Select a preferred mixer format or Bit-Perfect mode if supported by your DAC."
                }
            )
        } catch (t: Throwable) {
            Log.w(TAG, "Failed querying USB mixer attributes", t)
            _usbMixerInfo.value = UsbMixerInfo(
                isUsbConnected = true,
                isApiSupported = true,
                deviceName = deviceName,
                activeSampleRateHz = device.sampleRates.maxOrNull(),
                statusNote = "Unable to query mixer attributes: ${t.javaClass.simpleName}"
            )
        }
    }

    fun selectMixerOption(optionId: String): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) return false
        val device = currentUsbDevice ?: return false
        val attrs = cachedOptions[optionId] ?: return false
        return try {
            val result = audioManager.setPreferredMixerAttributes(mediaAttributes, device, attrs)
            refresh(device)
            result
        } catch (t: Throwable) {
            Log.w(TAG, "setPreferredMixerAttributes failed", t)
            false
        }
    }

    fun clearPreferredMixer(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) return false
        val device = currentUsbDevice ?: return false
        return try {
            val result = audioManager.clearPreferredMixerAttributes(mediaAttributes, device)
            refresh(device)
            result
        } catch (t: Throwable) {
            Log.w(TAG, "clearPreferredMixerAttributes failed", t)
            false
        }
    }

    private fun formatEncoding(encoding: Int): String = when (encoding) {
        AudioFormat.ENCODING_PCM_16BIT -> "16-bit PCM"
        AudioFormat.ENCODING_PCM_24BIT_PACKED -> "24-bit PCM"
        AudioFormat.ENCODING_PCM_32BIT -> "32-bit PCM"
        AudioFormat.ENCODING_PCM_FLOAT -> "32-bit Float"
        AudioFormat.ENCODING_PCM_8BIT -> "8-bit PCM"
        else -> "PCM ($encoding)"
    }

    companion object {
        private const val TAG = "UsbDacMixerManager"
    }
}
