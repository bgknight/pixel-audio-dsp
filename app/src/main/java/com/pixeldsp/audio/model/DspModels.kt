package com.pixeldsp.audio.model

import kotlinx.serialization.Serializable

val DEFAULT_EQ_FREQUENCIES_HZ = listOf(
    31f,
    62f,
    125f,
    250f,
    500f,
    1000f,
    2000f,
    4000f,
    8000f,
    16000f
)

@Serializable
data class EqBandConfig(
    val index: Int,
    val cutoffFrequencyHz: Float,
    val gainDb: Float = 0f
)

@Serializable
data class MbcBandConfig(
    val index: Int,
    val label: String,
    val cutoffFrequencyHz: Float,
    val enabled: Boolean = true,
    val thresholdDb: Float = -18f,
    val ratio: Float = 2.0f,
    val attackTimeMs: Float = 10f,
    val releaseTimeMs: Float = 100f,
    val kneeWidthDb: Float = 6f,
    val noiseGateThresholdDb: Float = -90f,
    val expanderRatio: Float = 1.0f,
    val preGainDb: Float = 0f,
    val postGainDb: Float = 0f
)

@Serializable
data class LimiterConfig(
    val enabled: Boolean = true,
    val thresholdDb: Float = -1.0f,
    val ratio: Float = 10.0f,
    val attackTimeMs: Float = 2.0f,
    val releaseTimeMs: Float = 60.0f,
    val postGainDb: Float = 0.0f
)

@Serializable
data class DspProfile(
    val id: String,
    val name: String,
    val isBuiltIn: Boolean = false,
    val preAmpDb: Float = 0f,
    val channelBalance: Float = 0f, // -1.0f (full left) .. 0f (center) .. +1.0f (full right)
    val preEqEnabled: Boolean = true,
    val eqBands: List<EqBandConfig>,
    val mbcEnabled: Boolean = false,
    val mbcBands: List<MbcBandConfig>,
    val limiter: LimiterConfig = LimiterConfig()
)

@Serializable
enum class AttachmentMode {
    SESSION,
    GLOBAL_MIX
}

@Serializable
data class PresetExportBundle(
    val schemaVersion: Int = 1,
    val exportedAtEpochMs: Long = 0L,
    val profiles: List<DspProfile>
)

@Serializable
data class SavedDeviceDefault(
    val deviceKey: String,
    val displayName: String,
    val categoryName: String,
    val defaultProfileId: String
)

enum class AudioDeviceCategory(val label: String) {
    USB_DAC("USB-C DAC / Headset"),
    BLUETOOTH("Bluetooth Audio"),
    WIRED_HEADSET("Wired Headset"),
    SPEAKER("Phone Speakers"),
    OTHER("Audio Output")
}

data class ConnectedAudioDevice(
    val id: String,
    val deviceKey: String,
    val displayName: String,
    val productName: String,
    val address: String,
    val category: AudioDeviceCategory,
    val androidDeviceType: Int,
    val sampleRates: List<Int> = emptyList()
)

data class UsbMixerOption(
    val id: String,
    val sampleRateHz: Int,
    val encoding: Int,
    val encodingLabel: String,
    val channelMask: Int,
    val channelCount: Int,
    val isBitPerfect: Boolean,
    val isActive: Boolean
)

data class UsbMixerInfo(
    val isUsbConnected: Boolean = false,
    val isApiSupported: Boolean = false,
    val deviceName: String = "",
    val activeSampleRateHz: Int? = null,
    val activeBitDepthLabel: String? = null,
    val isBitPerfectActive: Boolean = false,
    val supportedOptions: List<UsbMixerOption> = emptyList(),
    val statusNote: String = "Connect a USB-C DAC or headset to inspect high-res mixer attributes."
)

data class BluetoothCodecInfo(
    val isBluetoothConnected: Boolean = false,
    val deviceName: String = "",
    val isLeAudio: Boolean = false,
    val codecName: String = "N/A",
    val sampleRateLabel: String = "--",
    val bitsPerSampleLabel: String = "--",
    val bitrateLabel: String = "--",
    val isReflectionRestricted: Boolean = false,
    val statusNote: String = "No Bluetooth audio device connected."
)

data class SpatialAudioInfo(
    val isAvailable: Boolean = false,
    val isEnabled: Boolean = false,
    val immersiveLevelLabel: String = "None",
    val isHeadTrackerAvailable: Boolean = false,
    val canSpatializeStereo: Boolean = false,
    val canSpatializeMultichannel: Boolean = false
)

data class DspEngineStatus(
    val isServiceRunning: Boolean = false,
    val masterEnabled: Boolean = true,
    val attachmentMode: AttachmentMode = AttachmentMode.SESSION,
    val activeSessionIds: List<Int> = emptyList(),
    val isGlobalMixAttached: Boolean = false,
    val lastError: String? = null
)
