package com.pixeldsp.audio.device

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.Spatializer
import android.util.Log
import androidx.core.content.ContextCompat
import com.pixeldsp.audio.model.SpatialAudioInfo
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Monitors Android's [Spatializer] API for live spatial audio availability, head-tracking,
 * and format compatibility on the active output route.
 */
class SpatialAudioMonitor(context: Context) {

    private val audioManager = context.getSystemService(AudioManager::class.java)
    private val spatializer: Spatializer? = runCatching { audioManager.spatializer }.getOrNull()
    private val mainExecutor = ContextCompat.getMainExecutor(context)

    private val _spatialInfo = MutableStateFlow(SpatialAudioInfo())
    val spatialInfo: StateFlow<SpatialAudioInfo> = _spatialInfo.asStateFlow()

    private val mediaAttributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_MOVIE)
        .build()

    private val stereoFormat = AudioFormat.Builder()
        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
        .setSampleRate(48000)
        .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
        .build()

    private val surround51Format = AudioFormat.Builder()
        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
        .setSampleRate(48000)
        .setChannelMask(AudioFormat.CHANNEL_OUT_5POINT1)
        .build()

    private val stateListener = object : Spatializer.OnSpatializerStateChangedListener {
        override fun onSpatializerEnabledChanged(spat: Spatializer, enabled: Boolean) {
            refresh()
        }

        override fun onSpatializerAvailableChanged(spat: Spatializer, available: Boolean) {
            refresh()
        }
    }

    private val headTrackerListener = Spatializer.OnHeadTrackerAvailableListener { _, _ ->
        refresh()
    }

    init {
        spatializer?.let { spat ->
            runCatching {
                spat.addOnSpatializerStateChangedListener(mainExecutor, stateListener)
                spat.addOnHeadTrackerAvailableListener(mainExecutor, headTrackerListener)
            }.onFailure { t ->
                Log.w(TAG, "Failed registering Spatializer listeners", t)
            }
        }
        refresh()
    }

    fun refresh() {
        val spat = spatializer ?: run {
            _spatialInfo.value = SpatialAudioInfo()
            return
        }

        val levelLabel = when (spat.immersiveAudioLevel) {
            Spatializer.SPATIALIZER_IMMERSIVE_LEVEL_MULTICHANNEL -> "Multichannel"
            Spatializer.SPATIALIZER_IMMERSIVE_LEVEL_OTHER -> "Spatial / Other"
            else -> "None"
        }

        _spatialInfo.value = SpatialAudioInfo(
            isAvailable = spat.isAvailable,
            isEnabled = spat.isEnabled,
            immersiveLevelLabel = levelLabel,
            isHeadTrackerAvailable = spat.isHeadTrackerAvailable,
            canSpatializeStereo = runCatching {
                spat.canBeSpatialized(mediaAttributes, stereoFormat)
            }.getOrDefault(false),
            canSpatializeMultichannel = runCatching {
                spat.canBeSpatialized(mediaAttributes, surround51Format)
            }.getOrDefault(false)
        )
    }

    companion object {
        private const val TAG = "SpatialAudioMonitor"
    }
}
