package com.pixeldsp.audio.ui

import android.app.Application
import android.content.Intent
import android.provider.Settings
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.pixeldsp.audio.PixelDspApplication
import com.pixeldsp.audio.model.AttachmentMode
import com.pixeldsp.audio.model.AudioDeviceCategory
import com.pixeldsp.audio.model.BluetoothCodecInfo
import com.pixeldsp.audio.model.BuiltInPresets
import com.pixeldsp.audio.model.ConnectedAudioDevice
import com.pixeldsp.audio.model.DspEngineStatus
import com.pixeldsp.audio.model.DspProfile
import com.pixeldsp.audio.model.LimiterConfig
import com.pixeldsp.audio.model.MbcBandConfig
import com.pixeldsp.audio.model.SavedDeviceDefault
import com.pixeldsp.audio.model.SpatialAudioInfo
import com.pixeldsp.audio.model.UsbMixerInfo
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class MainUiState(
    val activeDevice: ConnectedAudioDevice = ConnectedAudioDevice(
        id = "speaker",
        deviceKey = "SPEAKER:pixel_speakers",
        displayName = "Pixel Speakers",
        productName = "Pixel Speakers",
        address = "",
        category = AudioDeviceCategory.SPEAKER,
        androidDeviceType = 0
    ),
    val activeProfile: DspProfile = BuiltInPresets.flat,
    val savedBaselineProfile: DspProfile = BuiltInPresets.flat,
    val hasUnsavedChanges: Boolean = false,
    val allPresets: List<DspProfile> = BuiltInPresets.all,
    val knownDevices: List<SavedDeviceDefault> = emptyList(),
    val masterEnabled: Boolean = true,
    val useDynamicTheme: Boolean = false,
    val isAudioPlaying: Boolean = false,
    val isSpectrumCapturing: Boolean = false,
    val attachmentMode: AttachmentMode = AttachmentMode.GLOBAL_MIX,
    val engineStatus: DspEngineStatus = DspEngineStatus(),
    val usbMixerInfo: UsbMixerInfo = UsbMixerInfo(),
    val bluetoothCodecInfo: BluetoothCodecInfo = BluetoothCodecInfo(),
    val spatialAudioInfo: SpatialAudioInfo = SpatialAudioInfo()
) {
    /** Approximate 0..1 Bass Boost slider position derived from the 31/62/125 Hz bands. */
    val bassBoostLevel: Float
        get() {
            val lowAvg = activeProfile.eqBands.take(3).map { it.gainDb }.average().toFloat()
            return (lowAvg / 8.0f).coerceIn(0f, 1f)
        }
}

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as PixelDspApplication

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val messages = _messages.asSharedFlow()

    val spectrumLevels: StateFlow<List<Float>> = app.spectrumAnalyzer.bandLevels
    val spectrumPeaks: StateFlow<List<Float>> = app.spectrumAnalyzer.peakLevels

    val uiState: StateFlow<MainUiState> = combine(
        app.deviceMonitor.activeDevice,
        app.serviceBridge.activeProfile,
        app.repository.customProfiles,
        app.repository.knownDevices,
        app.serviceBridge.masterEnabled,
        app.repository.useDynamicTheme,
        app.playbackMonitor.isAudioPlaying,
        app.spectrumAnalyzer.isCapturing,
        app.serviceBridge.attachmentMode,
        app.serviceBridge.engine.status,
        app.usbMixerManager.usbMixerInfo,
        app.bluetoothCodecMonitor.codecInfo,
        app.spatialAudioMonitor.spatialInfo
    ) { values ->
        val device = values[0] as ConnectedAudioDevice
        val profile = values[1] as DspProfile
        @Suppress("UNCHECKED_CAST")
        val customPresets = values[2] as List<DspProfile>
        @Suppress("UNCHECKED_CAST")
        val knownDevices = values[3] as List<SavedDeviceDefault>
        val master = values[4] as Boolean
        val dynamicTheme = values[5] as Boolean
        val audioPlaying = values[6] as Boolean
        val spectrumCapturing = values[7] as Boolean
        val mode = values[8] as AttachmentMode
        val status = values[9] as DspEngineStatus
        val usb = values[10] as UsbMixerInfo
        val bt = values[11] as BluetoothCodecInfo
        val spatial = values[12] as SpatialAudioInfo

        val all = BuiltInPresets.all + customPresets
        val baseline = all.firstOrNull { it.id == profile.id } ?: profile
        val dirty = profile != baseline

        MainUiState(
            activeDevice = device,
            activeProfile = profile,
            savedBaselineProfile = baseline,
            hasUnsavedChanges = dirty,
            allPresets = all,
            knownDevices = knownDevices,
            masterEnabled = master,
            useDynamicTheme = dynamicTheme,
            isAudioPlaying = audioPlaying,
            isSpectrumCapturing = spectrumCapturing,
            attachmentMode = mode,
            engineStatus = status,
            usbMixerInfo = usb,
            bluetoothCodecInfo = bt,
            spatialAudioInfo = spatial
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = MainUiState()
    )

    fun setMasterEnabled(enabled: Boolean) {
        app.serviceBridge.updateMasterEnabled(enabled)
        viewModelScope.launch { app.repository.setMasterEnabled(enabled) }
    }

    fun rebindDspEngine() {
        app.serviceBridge.engine.rebindActiveSessions()
        app.serviceBridge.updateProfile(uiState.value.activeProfile)
        _messages.tryEmit("Reconnected DSP to ${uiState.value.activeDevice.displayName}")
    }

    fun toggleThemeMode() {
        val next = !uiState.value.useDynamicTheme
        viewModelScope.launch { app.repository.setUseDynamicTheme(next) }
    }

    fun setAttachmentMode(mode: AttachmentMode) {
        app.serviceBridge.updateAttachmentMode(mode)
        viewModelScope.launch { app.repository.setAttachmentMode(mode) }
    }

    fun selectPreset(profile: DspProfile) {
        app.serviceBridge.updateProfile(profile)
        syncSpectrumEq(profile)
        val device = uiState.value.activeDevice
        viewModelScope.launch {
            app.repository.setProfileForDevice(device.deviceKey, profile.id, device)
        }
        _messages.tryEmit("${profile.name} set as default for ${device.displayName}")
    }

    fun setDefaultProfileForDevice(deviceKey: String, profileId: String) {
        val profile = uiState.value.allPresets.firstOrNull { it.id == profileId } ?: return
        val activeDevice = uiState.value.activeDevice
        viewModelScope.launch {
            app.repository.setProfileForDevice(
                deviceKey = deviceKey,
                profileId = profileId,
                device = if (deviceKey == activeDevice.deviceKey) activeDevice else null
            )
            if (deviceKey == activeDevice.deviceKey) {
                app.serviceBridge.updateProfile(profile)
                syncSpectrumEq(profile)
            }
            _messages.tryEmit("Default updated to ${profile.name}")
        }
    }

    fun removeKnownDevice(deviceKey: String) {
        viewModelScope.launch {
            app.repository.removeKnownDevice(deviceKey)
            _messages.tryEmit("Removed saved device")
        }
    }

    fun updatePreAmp(preAmpDb: Float) {
        applyLiveDraft(uiState.value.activeProfile.copy(preAmpDb = preAmpDb.coerceIn(-15f, 15f)))
    }

    /**
     * Smoothly scales the sub-bass and bass bands (31, 62, 125 Hz) with automatic
     * negative pre-amp headroom compensation so boosting bass doesn't clip.
     */
    fun applyQuickBassBoost(amount: Float) {
        val clamped = amount.coerceIn(0f, 1f)
        val current = uiState.value.activeProfile
        val updatedBands = current.eqBands.map { band ->
            when (band.index) {
                0 -> band.copy(gainDb = clamped * 8.0f)
                1 -> band.copy(gainDb = clamped * 8.5f)
                2 -> band.copy(gainDb = clamped * 5.5f)
                3 -> band.copy(gainDb = clamped * 2.0f)
                else -> band
            }
        }
        val safePreAmp = -(clamped * 5.5f)
        applyLiveDraft(
            current.copy(
                preAmpDb = safePreAmp,
                eqBands = updatedBands,
                limiter = current.limiter.copy(enabled = true)
            )
        )
    }

    fun updateChannelBalance(balance: Float) {
        applyLiveDraft(uiState.value.activeProfile.copy(channelBalance = balance.coerceIn(-1f, 1f)))
    }

    fun updateEqBandGain(bandIndex: Int, gainDb: Float) {
        val current = uiState.value.activeProfile
        val updatedBands = current.eqBands.map { band ->
            if (band.index == bandIndex) band.copy(gainDb = gainDb.coerceIn(-15f, 15f)) else band
        }
        applyLiveDraft(current.copy(eqBands = updatedBands))
    }

    fun updateEqBandCutoff(bandIndex: Int, cutoffHz: Float) {
        val current = uiState.value.activeProfile
        val updatedBands = current.eqBands.map { band ->
            if (band.index == bandIndex) {
                band.copy(cutoffFrequencyHz = cutoffHz.coerceIn(20f, 20000f))
            } else {
                band
            }
        }
        applyLiveDraft(current.copy(eqBands = updatedBands))
    }

    /**
     * Zeroes the 10-band EQ sliders and Pre-Amp ONLY in the live working draft.
     * Does NOT overwrite any saved custom preset or device default.
     */
    fun zeroEqSliders() {
        val current = uiState.value.activeProfile
        val flatBands = current.eqBands.map { it.copy(gainDb = 0f) }
        applyLiveDraft(current.copy(preAmpDb = 0f, eqBands = flatBands))
        _messages.tryEmit("EQ sliders zeroed (unsaved — tap Revert to restore)")
    }

    fun revertUnsavedChanges() {
        val baseline = uiState.value.savedBaselineProfile
        app.serviceBridge.updateProfile(baseline)
        syncSpectrumEq(baseline)
        _messages.tryEmit("Reverted changes to ${baseline.name}")
    }

    fun saveChangesToCurrentCustomProfile() {
        val current = uiState.value.activeProfile
        if (current.isBuiltIn) return
        viewModelScope.launch {
            app.repository.updateCustomProfile(current)
                .onSuccess { saved ->
                    app.serviceBridge.updateProfile(saved)
                    _messages.tryEmit("Updated \"${saved.name}\"")
                }
                .onFailure { err ->
                    _messages.tryEmit("Save failed: ${err.message}")
                }
        }
    }

    fun saveAsNewCustomProfile(name: String, setAsDeviceDefault: Boolean) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return
        val device = uiState.value.activeDevice
        viewModelScope.launch {
            app.repository.createCustomProfile(
                name = trimmed,
                baseProfile = uiState.value.activeProfile,
                assignToDeviceKey = if (setAsDeviceDefault) device.deviceKey else null,
                assignToDevice = if (setAsDeviceDefault) device else null
            ).onSuccess { saved ->
                app.serviceBridge.updateProfile(saved)
                val suffix = if (setAsDeviceDefault) " & set as default for ${device.displayName}" else ""
                _messages.tryEmit("Saved \"${saved.name}\"$suffix")
            }.onFailure { err ->
                _messages.tryEmit("Save failed: ${err.message}")
            }
        }
    }

    fun renameCustomProfile(profile: DspProfile, newName: String) {
        if (profile.isBuiltIn) return
        viewModelScope.launch {
            app.repository.renameCustomProfile(profile.id, newName)
                .onSuccess { renamed ->
                    if (uiState.value.activeProfile.id == renamed.id) {
                        app.serviceBridge.updateProfile(
                            uiState.value.activeProfile.copy(name = renamed.name)
                        )
                    }
                    _messages.tryEmit("Renamed to \"${renamed.name}\"")
                }
                .onFailure { err ->
                    _messages.tryEmit("Rename failed: ${err.message}")
                }
        }
    }

    fun deleteCustomProfile(profile: DspProfile) {
        if (profile.isBuiltIn) return
        viewModelScope.launch {
            app.repository.deleteCustomProfile(profile.id)
            if (uiState.value.activeProfile.id == profile.id) {
                selectPreset(BuiltInPresets.flat)
            }
            _messages.tryEmit("Deleted \"${profile.name}\"")
        }
    }

    fun updateLimiter(limiter: LimiterConfig) {
        applyLiveDraft(uiState.value.activeProfile.copy(limiter = limiter))
    }

    fun setMbcEnabled(enabled: Boolean) {
        val current = uiState.value.activeProfile
        applyLiveDraft(
            current.copy(
                mbcEnabled = enabled,
                mbcBands = current.mbcBands.map { it.copy(enabled = enabled) }
            )
        )
    }

    fun updateMbcBand(updatedBand: MbcBandConfig) {
        val current = uiState.value.activeProfile
        val updated = current.mbcBands.map { band ->
            if (band.index == updatedBand.index) updatedBand else band
        }
        applyLiveDraft(current.copy(mbcBands = updated))
    }

    fun selectUsbMixerOption(optionId: String) {
        val ok = app.usbMixerManager.selectMixerOption(optionId)
        _messages.tryEmit(if (ok) "Updated USB-C mixer format" else "DAC rejected mixer change")
    }

    fun clearUsbMixerPreference() {
        val ok = app.usbMixerManager.clearPreferredMixer()
        _messages.tryEmit(if (ok) "Restored default USB mixer" else "Unable to reset USB mixer")
    }

    suspend fun exportPresetsJson(includeBuiltIn: Boolean = false): String {
        return app.repository.exportPresetsToJson(includeBuiltIn)
    }

    fun importPresetsJson(rawJson: String) {
        viewModelScope.launch {
            val result = app.repository.importPresetsFromJson(rawJson)
            result.onSuccess { count ->
                _messages.tryEmit("Imported $count preset(s)")
            }.onFailure { err ->
                _messages.tryEmit("Import failed: ${err.message ?: "Invalid JSON"}")
            }
        }
    }

    fun startSpectrumAnalyzer() {
        val profile = uiState.value.activeProfile
        app.spectrumAnalyzer.start(
            frequenciesHz = profile.eqBands.map { it.cutoffFrequencyHz },
            gainsDb = profile.eqBands.map { it.gainDb },
            preAmpDb = profile.preAmpDb
        )
    }

    fun stopSpectrumAnalyzer() {
        app.spectrumAnalyzer.stop()
    }

    fun hasSpectrumPermission(): Boolean = app.spectrumAnalyzer.hasPermission()

    fun refreshPermissionsAndMonitors() {
        app.deviceMonitor.refreshDevices()
        app.playbackMonitor.refresh()
        app.bluetoothCodecMonitor.bindA2dpProxyIfPermitted()
        app.bluetoothCodecMonitor.refresh(uiState.value.activeDevice)
        app.spatialAudioMonitor.refresh()
        startSpectrumAnalyzer()
    }

    fun openBluetoothSettings() = app.bluetoothCodecMonitor.openBluetoothSettings()

    fun openDeveloperOptions() = app.bluetoothCodecMonitor.openDeveloperOptions()

    fun openSystemSoundSettings() {
        launchSettingsSafe(Settings.ACTION_SOUND_SETTINGS)
    }

    fun openAdaptiveSoundSettings() {
        val intent = Intent("com.google.android.settings.sound.ADAPTIVE_SOUND")
        launchSettingsSafe(intent, fallbackAction = Settings.ACTION_SOUND_SETTINGS)
    }

    fun openSpatialAudioSettings() {
        val intent = Intent("android.settings.SPATIAL_AUDIO_SETTINGS")
        launchSettingsSafe(intent, fallbackAction = Settings.ACTION_SOUND_SETTINGS)
    }

    fun openAccessibilityAudioSettings() {
        launchSettingsSafe(Settings.ACTION_ACCESSIBILITY_SETTINGS)
    }

    private fun launchSettingsSafe(action: String) {
        launchSettingsSafe(Intent(action), fallbackAction = Settings.ACTION_SOUND_SETTINGS)
    }

    private fun launchSettingsSafe(intent: Intent, fallbackAction: String) {
        val ctx = getApplication<Application>()
        runCatching {
            ctx.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }.onFailure {
            runCatching {
                ctx.startActivity(Intent(fallbackAction).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
        }
    }

    /**
     * Updates the live DSP engine immediately without overwriting saved presets in DataStore.
     */
    private fun applyLiveDraft(updated: DspProfile) {
        app.serviceBridge.updateProfile(updated)
        syncSpectrumEq(updated)
    }

    private fun syncSpectrumEq(profile: DspProfile) {
        app.spectrumAnalyzer.updateEqState(
            frequenciesHz = profile.eqBands.map { it.cutoffFrequencyHz },
            gainsDb = profile.eqBands.map { it.gainDb },
            preAmpDb = profile.preAmpDb
        )
    }
}
