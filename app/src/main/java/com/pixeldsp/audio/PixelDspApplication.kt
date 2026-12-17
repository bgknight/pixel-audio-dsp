package com.pixeldsp.audio

import android.app.Application
import com.pixeldsp.audio.data.DspRepository
import com.pixeldsp.audio.device.AudioDeviceMonitor
import com.pixeldsp.audio.device.AudioPlaybackMonitor
import com.pixeldsp.audio.device.AudioSpectrumAnalyzer
import com.pixeldsp.audio.device.BluetoothCodecMonitor
import com.pixeldsp.audio.device.SpatialAudioMonitor
import com.pixeldsp.audio.device.UsbDacMixerManager
import com.pixeldsp.audio.engine.DspServiceBridge
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

class PixelDspApplication : Application() {

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    lateinit var repository: DspRepository
        private set
    lateinit var deviceMonitor: AudioDeviceMonitor
        private set
    lateinit var playbackMonitor: AudioPlaybackMonitor
        private set
    lateinit var spectrumAnalyzer: AudioSpectrumAnalyzer
        private set
    lateinit var usbMixerManager: UsbDacMixerManager
        private set
    lateinit var bluetoothCodecMonitor: BluetoothCodecMonitor
        private set
    lateinit var spatialAudioMonitor: SpatialAudioMonitor
        private set
    lateinit var serviceBridge: DspServiceBridge
        private set

    override fun onCreate() {
        super.onCreate()
        repository = DspRepository(this)
        deviceMonitor = AudioDeviceMonitor(this)
        playbackMonitor = AudioPlaybackMonitor(this)
        spectrumAnalyzer = AudioSpectrumAnalyzer(this)
        usbMixerManager = UsbDacMixerManager(this)
        bluetoothCodecMonitor = BluetoothCodecMonitor(this)
        spatialAudioMonitor = SpatialAudioMonitor(this)
        serviceBridge = DspServiceBridge()

        // Keep USB DAC, Bluetooth codec, Spatializer, and remembered devices synchronized
        appScope.launch {
            combine(
                deviceMonitor.activeDevice,
                deviceMonitor.rawActiveAndroidDevice
            ) { connected, raw -> connected to raw }.collect { (connected, raw) ->
                repository.rememberDevice(connected)
                usbMixerManager.refresh(raw)
                bluetoothCodecMonitor.refresh(connected)
                spatialAudioMonitor.refresh()
            }
        }
    }
}
