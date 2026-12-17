package com.pixeldsp.audio.engine

import android.media.audiofx.DynamicsProcessing
import android.util.Log
import com.pixeldsp.audio.model.AttachmentMode
import com.pixeldsp.audio.model.BuiltInPresets
import com.pixeldsp.audio.model.DspEngineStatus
import com.pixeldsp.audio.model.DspProfile
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * Thread-safe wrapper around Android's [DynamicsProcessing] audio effect.
 *
 * Pipeline per stereo channel:
 *   Input Gain (Pre-Amp + L/R Balance) -> 10-band Pre-EQ -> 4-band MBC -> Limiter
 */
class DynamicsProcessingEngine {

    private val lock = Any()
    private val activeEffects = mutableMapOf<Int, DynamicsProcessing>()

    private var currentProfile: DspProfile = BuiltInPresets.flat
    private var masterEnabled: Boolean = true
    private var attachmentMode: AttachmentMode = AttachmentMode.GLOBAL_MIX
    private var lastError: String? = null

    private val _status = MutableStateFlow(DspEngineStatus())
    val status: StateFlow<DspEngineStatus> = _status.asStateFlow()

    fun setServiceRunning(running: Boolean) {
        _status.update { it.copy(isServiceRunning = running) }
    }

    fun setMasterEnabled(enabled: Boolean) {
        synchronized(lock) {
            masterEnabled = enabled
            activeEffects.values.forEach { effect ->
                runCatching { effect.enabled = enabled }
                    .onFailure { e -> Log.w(TAG, "Failed toggling effect enabled=$enabled", e) }
            }
            publishStatusLocked()
        }
    }

    fun setAttachmentMode(mode: AttachmentMode) {
        synchronized(lock) {
            if (attachmentMode == mode) return
            attachmentMode = mode
            releaseAllLocked()
            if (mode == AttachmentMode.GLOBAL_MIX) {
                attachSessionLocked(GLOBAL_MIX_SESSION_ID)
            }
            publishStatusLocked()
        }
    }

    fun applyProfile(profile: DspProfile) {
        synchronized(lock) {
            currentProfile = profile
            activeEffects.values.forEach { effect ->
                applyProfileToEffectLocked(effect, profile)
            }
            publishStatusLocked()
        }
    }

    fun onSessionOpened(sessionId: Int) {
        if (sessionId <= 0) return
        synchronized(lock) {
            if (attachmentMode != AttachmentMode.SESSION) return
            attachSessionLocked(sessionId)
            publishStatusLocked()
        }
    }

    fun onSessionClosed(sessionId: Int) {
        if (sessionId <= 0) return
        synchronized(lock) {
            val removed = activeEffects.remove(sessionId)
            removed?.let { releaseSafely(it, sessionId) }
            publishStatusLocked()
        }
    }

    fun ensureGlobalMixAttachedIfSelected() {
        synchronized(lock) {
            if (attachmentMode == AttachmentMode.GLOBAL_MIX &&
                !activeEffects.containsKey(GLOBAL_MIX_SESSION_ID)
            ) {
                attachSessionLocked(GLOBAL_MIX_SESSION_ID)
                publishStatusLocked()
            }
        }
    }

    fun releaseAll() {
        synchronized(lock) {
            releaseAllLocked()
            publishStatusLocked()
        }
    }

    private fun attachSessionLocked(sessionId: Int) {
        if (activeEffects.containsKey(sessionId)) {
            applyProfileToEffectLocked(activeEffects.getValue(sessionId), currentProfile)
            return
        }

        try {
            val config = buildConfig(currentProfile)
            val effect = DynamicsProcessing(PRIORITY, sessionId, config)
            applyProfileToEffectLocked(effect, currentProfile)
            effect.enabled = masterEnabled
            activeEffects[sessionId] = effect
            lastError = null
            Log.i(TAG, "Attached DynamicsProcessing to audioSession=$sessionId")
        } catch (t: Throwable) {
            val message = if (sessionId == GLOBAL_MIX_SESSION_ID) {
                "Global mix (session 0) rejected by system: ${t.javaClass.simpleName}"
            } else {
                "Failed attaching to session $sessionId: ${t.javaClass.simpleName}"
            }
            lastError = message
            Log.w(TAG, message, t)
        }
    }

    private fun buildConfig(profile: DspProfile): DynamicsProcessing.Config {
        val builder = DynamicsProcessing.Config.Builder(
            DynamicsProcessing.VARIANT_FAVOR_FREQUENCY_RESOLUTION,
            CHANNEL_COUNT,
            true,
            EQ_BAND_COUNT,
            true,
            MBC_BAND_COUNT,
            false,
            0,
            true
        )
        builder.setPreferredFrameDuration(PREFERRED_FRAME_DURATION_MS)
        val config = builder.build()

        // Seed Pre-EQ and MBC bands in initial config
        val preEq = DynamicsProcessing.Eq(true, profile.preEqEnabled, EQ_BAND_COUNT)
        profile.eqBands.take(EQ_BAND_COUNT).forEachIndexed { index, band ->
            preEq.getBand(index).apply {
                isEnabled = profile.preEqEnabled
                cutoffFrequency = band.cutoffFrequencyHz
                gain = band.gainDb
            }
        }
        config.setPreEqAllChannelsTo(preEq)

        val mbc = DynamicsProcessing.Mbc(true, profile.mbcEnabled, MBC_BAND_COUNT)
        profile.mbcBands.take(MBC_BAND_COUNT).forEachIndexed { index, band ->
            mbc.getBand(index).apply {
                isEnabled = profile.mbcEnabled && band.enabled
                cutoffFrequency = band.cutoffFrequencyHz
                attackTime = band.attackTimeMs
                releaseTime = band.releaseTimeMs
                ratio = band.ratio
                threshold = band.thresholdDb
                kneeWidth = band.kneeWidthDb
                noiseGateThreshold = band.noiseGateThresholdDb
                expanderRatio = band.expanderRatio
                preGain = band.preGainDb
                postGain = band.postGainDb
            }
        }
        config.setMbcAllChannelsTo(mbc)

        val limiter = DynamicsProcessing.Limiter(
            true,
            profile.limiter.enabled,
            0,
            profile.limiter.attackTimeMs,
            profile.limiter.releaseTimeMs,
            profile.limiter.ratio,
            profile.limiter.thresholdDb,
            profile.limiter.postGainDb
        )
        config.setLimiterAllChannelsTo(limiter)

        return config
    }

    private fun applyProfileToEffectLocked(effect: DynamicsProcessing, profile: DspProfile) {
        try {
            // Stereo channel balance: attenuate opposite channel up to 12 dB
            val balance = profile.channelBalance.coerceIn(-1f, 1f)
            val leftOffset = if (balance > 0f) -balance * 12f else 0f
            val rightOffset = if (balance < 0f) balance * 12f else 0f
            effect.setInputGainbyChannel(0, profile.preAmpDb + leftOffset)
            effect.setInputGainbyChannel(1, profile.preAmpDb + rightOffset)

            // 10-band Pre-EQ
            val preEq = DynamicsProcessing.Eq(true, profile.preEqEnabled, EQ_BAND_COUNT)
            profile.eqBands.take(EQ_BAND_COUNT).forEachIndexed { index, band ->
                preEq.getBand(index).apply {
                    isEnabled = profile.preEqEnabled
                    cutoffFrequency = band.cutoffFrequencyHz.coerceIn(20f, 22000f)
                    gain = band.gainDb.coerceIn(-15f, 15f)
                }
            }
            effect.setPreEqAllChannelsTo(preEq)

            // 4-band Multi-Band Compressor
            val mbc = DynamicsProcessing.Mbc(true, profile.mbcEnabled, MBC_BAND_COUNT)
            profile.mbcBands.take(MBC_BAND_COUNT).forEachIndexed { index, band ->
                mbc.getBand(index).apply {
                    isEnabled = profile.mbcEnabled && band.enabled
                    cutoffFrequency = band.cutoffFrequencyHz.coerceIn(40f, 22000f)
                    attackTime = band.attackTimeMs.coerceIn(0.5f, 200f)
                    releaseTime = band.releaseTimeMs.coerceIn(5f, 1000f)
                    ratio = band.ratio.coerceIn(1f, 20f)
                    threshold = band.thresholdDb.coerceIn(-60f, 0f)
                    kneeWidth = band.kneeWidthDb.coerceIn(0f, 24f)
                    noiseGateThreshold = band.noiseGateThresholdDb
                    expanderRatio = band.expanderRatio
                    preGain = band.preGainDb.coerceIn(-15f, 15f)
                    postGain = band.postGainDb.coerceIn(-15f, 15f)
                }
            }
            effect.setMbcAllChannelsTo(mbc)

            // Output Limiter
            val limiter = DynamicsProcessing.Limiter(
                true,
                profile.limiter.enabled,
                0,
                profile.limiter.attackTimeMs.coerceIn(0.1f, 100f),
                profile.limiter.releaseTimeMs.coerceIn(5f, 1000f),
                profile.limiter.ratio.coerceIn(1f, 30f),
                profile.limiter.thresholdDb.coerceIn(-30f, 0f),
                profile.limiter.postGainDb.coerceIn(-12f, 12f)
            )
            effect.setLimiterAllChannelsTo(limiter)
            effect.enabled = masterEnabled
            lastError = null
        } catch (t: Throwable) {
            lastError = "DSP update error: ${t.message ?: t.javaClass.simpleName}"
            Log.w(TAG, "Error applying profile to DynamicsProcessing", t)
        }
    }

    private fun releaseAllLocked() {
        activeEffects.forEach { (sessionId, effect) ->
            releaseSafely(effect, sessionId)
        }
        activeEffects.clear()
    }

    private fun releaseSafely(effect: DynamicsProcessing, sessionId: Int) {
        runCatching {
            effect.enabled = false
            effect.release()
        }.onFailure { e ->
            Log.w(TAG, "Error releasing DynamicsProcessing for session=$sessionId", e)
        }
    }

    private fun publishStatusLocked() {
        _status.value = DspEngineStatus(
            isServiceRunning = _status.value.isServiceRunning,
            masterEnabled = masterEnabled,
            attachmentMode = attachmentMode,
            activeSessionIds = activeEffects.keys.filter { it > 0 }.sorted(),
            isGlobalMixAttached = activeEffects.containsKey(GLOBAL_MIX_SESSION_ID),
            lastError = lastError
        )
    }

    companion object {
        private const val TAG = "DynamicsProcessingEng"
        private const val PRIORITY = 0
        private const val CHANNEL_COUNT = 2
        private const val EQ_BAND_COUNT = 10
        private const val MBC_BAND_COUNT = 4
        private const val PREFERRED_FRAME_DURATION_MS = 10.0f
        const val GLOBAL_MIX_SESSION_ID = 0
    }
}
