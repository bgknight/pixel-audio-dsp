package com.pixeldsp.audio.device

import android.Manifest
import android.bluetooth.BluetoothA2dp
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.media.AudioDeviceInfo
import android.provider.Settings
import android.util.Log
import androidx.core.content.ContextCompat
import com.pixeldsp.audio.model.AudioDeviceCategory
import com.pixeldsp.audio.model.BluetoothCodecInfo
import com.pixeldsp.audio.model.ConnectedAudioDevice
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Monitors active Bluetooth audio codecs (SBC, AAC, aptX, LDAC, LE Audio LC3, and Android 17 LHDC v5).
 * Uses public LE Audio detection plus guarded reflection on [BluetoothA2dp.getCodecStatus],
 * falling back cleanly if hidden-API restrictions block codec inspection.
 */
class BluetoothCodecMonitor(private val context: Context) {

    private val bluetoothManager = context.getSystemService(BluetoothManager::class.java)
    private val adapter: BluetoothAdapter? = bluetoothManager?.adapter

    private val _codecInfo = MutableStateFlow(BluetoothCodecInfo())
    val codecInfo: StateFlow<BluetoothCodecInfo> = _codecInfo.asStateFlow()

    private var a2dpProxy: BluetoothA2dp? = null
    private var lastConnectedDevice: ConnectedAudioDevice? = null

    private val codecChangeReceiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context?, intent: Intent?) {
            if (intent?.action == ACTION_CODEC_CONFIG_CHANGED) {
                refresh(lastConnectedDevice)
            }
        }
    }

    private val profileListener = object : BluetoothProfile.ServiceListener {
        override fun onServiceConnected(profile: Int, proxy: BluetoothProfile?) {
            if (profile == BluetoothProfile.A2DP && proxy is BluetoothA2dp) {
                a2dpProxy = proxy
                refresh(lastConnectedDevice)
            }
        }

        override fun onServiceDisconnected(profile: Int) {
            if (profile == BluetoothProfile.A2DP) {
                a2dpProxy = null
            }
        }
    }

    init {
        ContextCompat.registerReceiver(
            context,
            codecChangeReceiver,
            IntentFilter(ACTION_CODEC_CONFIG_CHANGED),
            ContextCompat.RECEIVER_EXPORTED
        )
        bindA2dpProxyIfPermitted()
    }

    fun bindA2dpProxyIfPermitted() {
        if (!hasBluetoothConnectPermission()) return
        if (a2dpProxy != null) return
        runCatching {
            adapter?.getProfileProxy(context, profileListener, BluetoothProfile.A2DP)
        }
    }

    fun refresh(device: ConnectedAudioDevice?) {
        lastConnectedDevice = device
        if (device == null || device.category != AudioDeviceCategory.BLUETOOTH) {
            _codecInfo.value = BluetoothCodecInfo()
            return
        }

        if (!hasBluetoothConnectPermission()) {
            _codecInfo.value = BluetoothCodecInfo(
                isBluetoothConnected = true,
                deviceName = device.displayName,
                codecName = "Permission Needed",
                statusNote = "Grant Bluetooth permission to inspect active codec."
            )
            return
        }

        bindA2dpProxyIfPermitted()

        if (device.androidDeviceType == AudioDeviceInfo.TYPE_BLE_HEADSET ||
            device.androidDeviceType == AudioDeviceInfo.TYPE_BLE_SPEAKER
        ) {
            val rate = device.sampleRates.maxOrNull()?.let { "${it / 1000f} kHz".replace(".0 ", " ") } ?: "48 kHz"
            _codecInfo.value = BluetoothCodecInfo(
                isBluetoothConnected = true,
                deviceName = device.displayName,
                isLeAudio = true,
                codecName = "LC3 (LE Audio)",
                sampleRateLabel = rate,
                bitsPerSampleLabel = "16 / 24-bit",
                bitrateLabel = "Adaptive",
                statusNote = "LE Audio active via LC3."
            )
            return
        }

        val proxy = a2dpProxy
        val btDevice = findMatchingBluetoothDevice(proxy, device)
        if (proxy == null || btDevice == null) {
            _codecInfo.value = BluetoothCodecInfo(
                isBluetoothConnected = true,
                deviceName = device.displayName,
                codecName = "A2DP Active",
                statusNote = "Waiting for A2DP profile proxy..."
            )
            return
        }

        _codecInfo.value = inspectA2dpCodecViaReflection(proxy, btDevice, device.displayName)
    }

    private fun findMatchingBluetoothDevice(
        proxy: BluetoothA2dp?,
        connected: ConnectedAudioDevice
    ): BluetoothDevice? {
        if (!hasBluetoothConnectPermission() || proxy == null) return null
        return try {
            val devices = proxy.connectedDevices
            devices.firstOrNull { bt ->
                connected.address.isNotBlank() && bt.address.equals(connected.address, ignoreCase = true)
            } ?: devices.firstOrNull()
        } catch (t: Throwable) {
            Log.w(TAG, "Unable to list connected A2DP devices", t)
            null
        }
    }

    private fun inspectA2dpCodecViaReflection(
        proxy: BluetoothA2dp,
        btDevice: BluetoothDevice,
        displayName: String
    ): BluetoothCodecInfo {
        return try {
            val getCodecStatus = BluetoothA2dp::class.java
                .getMethod("getCodecStatus", BluetoothDevice::class.java)
            val codecStatus = getCodecStatus.invoke(proxy, btDevice)
                ?: return fallbackRestricted(displayName, "Codec status unavailable.")

            val getCodecConfig = codecStatus.javaClass.getMethod("getCodecConfig")
            val codecConfig = getCodecConfig.invoke(codecStatus)
                ?: return fallbackRestricted(displayName, "Codec config unavailable.")

            val codecName = resolveCodecName(codecConfig)
            val sampleRateBits = (codecConfig.javaClass.getMethod("getSampleRate").invoke(codecConfig) as? Int) ?: 0
            val bitsPerSampleBits = (codecConfig.javaClass.getMethod("getBitsPerSample").invoke(codecConfig) as? Int) ?: 0
            val codecSpecific1 = (codecConfig.javaClass.getMethod("getCodecSpecific1").invoke(codecConfig) as? Long) ?: 0L

            BluetoothCodecInfo(
                isBluetoothConnected = true,
                deviceName = displayName,
                isLeAudio = false,
                codecName = codecName,
                sampleRateLabel = formatSampleRateFlag(sampleRateBits),
                bitsPerSampleLabel = formatBitsPerSampleFlag(bitsPerSampleBits),
                bitrateLabel = formatBitrateHint(codecName, codecSpecific1),
                isReflectionRestricted = false,
                statusNote = "Live A2DP codec reported by Android Bluetooth stack."
            )
        } catch (t: Throwable) {
            Log.w(TAG, "Hidden Bluetooth codec API restricted on this build", t)
            fallbackRestricted(
                displayName,
                "Codec details restricted by Android — open Developer Options to view or switch."
            )
        }
    }

    private fun resolveCodecName(codecConfig: Any): String {
        // Android 14+ / 17 exposes BluetoothCodecType via getExtendedCodecType()
        val extendedName = runCatching {
            val extMethod = codecConfig.javaClass.getMethod("getExtendedCodecType")
            val extType = extMethod.invoke(codecConfig)
            extType?.javaClass?.getMethod("getCodecName")?.invoke(extType) as? String
        }.getOrNull()

        if (!extendedName.isNullOrBlank()) {
            return when {
                extendedName.contains("LHDC", ignoreCase = true) -> "LHDC v5"
                else -> extendedName
            }
        }

        val codecType = (codecConfig.javaClass.getMethod("getCodecType").invoke(codecConfig) as? Int) ?: -1
        return when (codecType) {
            0 -> "SBC"
            1 -> "AAC"
            2 -> "aptX"
            3 -> "aptX HD"
            4 -> "LDAC"
            5 -> "LC3"
            6 -> "Opus"
            7, 8, 9 -> "LHDC v5"
            else -> "A2DP ($codecType)"
        }
    }

    private fun formatSampleRateFlag(flag: Int): String = when {
        flag and 0x01 != 0 -> "44.1 kHz"
        flag and 0x02 != 0 -> "48 kHz"
        flag and 0x04 != 0 -> "88.2 kHz"
        flag and 0x08 != 0 -> "96 kHz"
        flag and 0x10 != 0 -> "176.4 kHz"
        flag and 0x20 != 0 -> "192 kHz"
        else -> "Auto"
    }

    private fun formatBitsPerSampleFlag(flag: Int): String = when {
        flag and 0x01 != 0 -> "16-bit"
        flag and 0x02 != 0 -> "24-bit"
        flag and 0x04 != 0 -> "32-bit"
        else -> "Auto"
    }

    private fun formatBitrateHint(codecName: String, specific1: Long): String {
        if (codecName.contains("LDAC", ignoreCase = true)) {
            return when (specific1) {
                1000L -> "990 kbps (HQ)"
                1001L -> "660 kbps (Standard)"
                1002L -> "330 kbps (Mobile)"
                else -> "Adaptive (ABR)"
            }
        }
        if (codecName.contains("LHDC", ignoreCase = true)) {
            return "Up to 900+ kbps"
        }
        return "Standard"
    }

    private fun fallbackRestricted(displayName: String, note: String) = BluetoothCodecInfo(
        isBluetoothConnected = true,
        deviceName = displayName,
        codecName = "A2DP (Restricted)",
        isReflectionRestricted = true,
        statusNote = note
    )

    private fun hasBluetoothConnectPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.BLUETOOTH_CONNECT
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun openBluetoothSettings() {
        runCatching {
            context.startActivity(
                Intent(Settings.ACTION_BLUETOOTH_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
    }

    fun openDeveloperOptions() {
        val devIntent = Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching {
            context.startActivity(devIntent)
        }.onFailure {
            openBluetoothSettings()
        }
    }

    companion object {
        private const val TAG = "BluetoothCodecMonitor"
        private const val ACTION_CODEC_CONFIG_CHANGED =
            "android.bluetooth.a2dp.profile.action.CODEC_CONFIG_CHANGED"
    }
}
