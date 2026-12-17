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
import kotlin.math.abs

/**
 * Thread-safe, self-healing wrapper around Android's [DynamicsProcessing] audio effect.
 *
 * Pipeline per channel:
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

    /**
     * Releases all active [DynamicsProcessing] handles and re-attaches them fresh.
     * Essential when Android switches output routes (e.g., USB-C -> Phone Speakers)
     * so AudioFlinger binds the effect to the new mixer without invalid parameter errors.
     */
    fun rebindActiveSessions() {
        synchronized(lock) {
            val sessionIdsToRebind = if (attachmentMode == AttachmentMode.GLOBAL_MIX) {
                listOf(GLOBAL_MIX_SESSION_ID)
            } else {
                activeEffects.keys.filter { it > 0 }.toList()
            }
            releaseAllLocked()
            sessionIdsToRebind.forEach { sessionId ->
                attachSessionLocked(sessionId)
            }
            publishStatusLocked()
        }
    }

    fun applyProfile(profile: DspProfile) {
        synchronized(lock) {
            currentProfile = profile
            val entries = activeEffects.entries.toList()
            for ((sessionId, effect) in entries) {
                val applied = applyProfileToEffectLocked(effect, profile)
                if (!applied) {
                    // Self-heal stale handle (common after audio route switch to Phone Speakers)
                    Log.w(TAG, "Rebinding stale DynamicsProcessing for session=$sessionId")
                    activeEffects.remove(sessionId)
                    releaseSafely(effect, sessionId)
                    attachSessionLocked(sessionId)
                }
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
            if (!applyProfileToEffectLocked(activeEffects.getValue(sessionId), currentProfile)) {
                val stale = activeEffects.remove(sessionId)
                stale?.let { releaseSafely(it, sessionId) }
            } else {
                return
            }
        }

        try {
            val config = buildConfig(currentProfile)
            val effect = DynamicsProcessing(PRIORITY, sessionId, config)
            val applied = applyProfileToEffectLocked(effect, currentProfile)
            if (applied) {
                effect.enabled = masterEnabled
                activeEffects[sessionId] = effect
                lastError = null
                Log.i(TAG, "Attached DynamicsProcessing to audioSession=$sessionId")
            } else {
                releaseSafely(effect, sessionId)
            }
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

        val eqCutoffs = safeAscendingCutoffs(
            raw = profile.eqBands.take(EQ_BAND_COUNT).map { it.cutoffFrequencyHz },
            minHz = 20f,
            maxHz = 19900f
        )
        val preEq = DynamicsProcessing.Eq(true, profile.preEqEnabled, EQ_BAND_COUNT)
        profile.eqBands.take(EQ_BAND_COUNT).forEachIndexed { index, band ->
            preEq.getBand(index).apply {
                isEnabled = profile.preEqEnabled
                cutoffFrequency = eqCutoffs[index]
                gain = band.gainDb.coerceIn(-15f, 15f)
            }
        }
        config.setPreEqAllChannelsTo(preEq)

        val mbcCutoffs = safeAscendingCutoffs(
            raw = profile.mbcBands.take(MBC_BAND_COUNT).map { it.cutoffFrequencyHz },
            minHz = 40f,
            maxHz = 19900f
        )
        val mbc = DynamicsProcessing.Mbc(true, profile.mbcEnabled, MBC_BAND_COUNT)
        profile.mbcBands.take(MBC_BAND_COUNT).forEachIndexed { index, band ->
            mbc.getBand(index).apply {
                isEnabled = profile.mbcEnabled && band.enabled
                cutoffFrequency = mbcCutoffs[index]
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
        config.setMbcAllChannelsTo(mbc)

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
        config.setLimiterAllChannelsTo(limiter)

        return config
    }

    private fun applyProfileToEffectLocked(effect: DynamicsProcessing, profile: DspProfile): Boolean {
        return try {
            val balance = profile.channelBalance.coerceIn(-1f, 1f)
            if (abs(balance) < 0.01f) {
                effect.setInputGainAllChannelsTo(profile.preAmpDb.coerceIn(-15f, 15f))
            } else {
                val leftOffset = if (balance > 0f) -balance * 12f else 0f
                val rightOffset = if (balance < 0f) balance * 12f else 0f
                runCatching {
                    effect.setInputGainbyChannel(0, (profile.preAmpDb + leftOffset).coerceIn(-27f, 15f))
                    effect.setInputGainbyChannel(1, (profile.preAmpDb + rightOffset).coerceIn(-27f, 15f))
                }.onFailure {
                    effect.setInputGainAllChannelsTo(profile.preAmpDb.coerceIn(-15f, 15f))
                }
            }

            // 10-band Pre-EQ with strictly ascending cutoffs safe for 44.1/48 kHz mixers
            val eqCutoffs = safeAscendingCutoffs(
                raw = profile.eqBands.take(EQ_BAND_COUNT).map { it.cutoffFrequencyHz },
                minHz = 20f,
                maxHz = 19900f
            )
            val preEq = DynamicsProcessing.Eq(true, profile.preEqEnabled, EQ_BAND_COUNT)
            profile.eqBands.take(EQ_BAND_COUNT).forEachIndexed { index, band ->
                preEq.getBand(index).apply {
                    isEnabled = profile.preEqEnabled
                    cutoffFrequency = eqCutoffs[index]
                    gain = band.gainDb.coerceIn(-15f, 15f)
                }
            }
            effect.setPreEqAllChannelsTo(preEq)

            // 4-band Multi-Band Compressor
            val mbcCutoffs = safeAscendingCutoffs(
                raw = profile.mbcBands.take(MBC_BAND_COUNT).map { it.cutoffFrequencyHz },
                minHz = 40f,
                maxHz = 19900f
            )
            val mbc = DynamicsProcessing.Mbc(true, profile.mbcEnabled, MBC_BAND_COUNT)
            profile.mbcBands.take(MBC_BAND_COUNT).forEachIndexed { index, band ->
                mbc.getBand(index).apply {
                    isEnabled = profile.mbcEnabled && band.enabled
                    cutoffFrequency = mbcCutoffs[index]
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
            true
        } catch (t: Throwable) {
            lastError = "DSP update error: ${t.message ?: t.javaClass.simpleName}"
            Log.w(TAG, "Error applying profile to DynamicsProcessing", t)
            false
        }
    }

    private fun safeAscendingCutoffs(raw: List<Float>, minHz: Float, maxHz: Float): List<Float> {
        if (raw.isEmpty()) return emptyList()
        val result = MutableList(raw.size) { minHz }
        var prev = minHz - 1f
        for (i in raw.indices) {
            val clamped = raw[i].coerceIn(minHz, maxHz)
            val safe = if (clamped <= prev) (prev + 1f).coerceAtMost(maxHz) else clamped
            result[i] = safe
            prev = safe
        }
        return result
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
