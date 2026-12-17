package com.pixeldsp.audio.engine

import com.pixeldsp.audio.model.AttachmentMode
import com.pixeldsp.audio.model.BuiltInPresets
import com.pixeldsp.audio.model.DspProfile
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Process-local bridge connecting UI/ViewModel state with [AudioDspService] and [DynamicsProcessingEngine].
 */
class DspServiceBridge {

    val engine = DynamicsProcessingEngine()

    private val _activeProfile = MutableStateFlow(BuiltInPresets.flat)
    val activeProfile: StateFlow<DspProfile> = _activeProfile.asStateFlow()

    private val _masterEnabled = MutableStateFlow(true)
    val masterEnabled: StateFlow<Boolean> = _masterEnabled.asStateFlow()

    private val _attachmentMode = MutableStateFlow(AttachmentMode.GLOBAL_MIX)
    val attachmentMode: StateFlow<AttachmentMode> = _attachmentMode.asStateFlow()

    fun updateProfile(profile: DspProfile) {
        _activeProfile.value = profile
        engine.applyProfile(profile)
    }

    fun updateMasterEnabled(enabled: Boolean) {
        _masterEnabled.value = enabled
        engine.setMasterEnabled(enabled)
    }

    fun updateAttachmentMode(mode: AttachmentMode) {
        _attachmentMode.value = mode
        engine.setAttachmentMode(mode)
    }
}
