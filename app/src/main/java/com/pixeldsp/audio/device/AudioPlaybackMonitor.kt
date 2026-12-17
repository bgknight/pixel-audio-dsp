package com.pixeldsp.audio.device

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.AudioPlaybackConfiguration
import android.os.Handler
import android.os.Looper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Monitors active media/game audio playback via [AudioManager.registerAudioPlaybackCallback]
 * (zero microphone permissions required) so the EQ visualizer illuminates only while audio is playing.
 */
class AudioPlaybackMonitor(context: Context) {

    private val audioManager = context.getSystemService(AudioManager::class.java)
    private val mainHandler = Handler(Looper.getMainLooper())

    private val _isAudioPlaying = MutableStateFlow(audioManager.isMusicActive)
    val isAudioPlaying: StateFlow<Boolean> = _isAudioPlaying.asStateFlow()

    private val playbackCallback = object : AudioManager.AudioPlaybackCallback() {
        override fun onPlaybackConfigChanged(configs: MutableList<AudioPlaybackConfiguration>?) {
            val hasMedia = configs.orEmpty().any { cfg ->
                val usage = cfg.audioAttributes.usage
                usage == AudioAttributes.USAGE_MEDIA ||
                    usage == AudioAttributes.USAGE_GAME ||
                    usage == AudioAttributes.USAGE_UNKNOWN
            }
            _isAudioPlaying.value = hasMedia || audioManager.isMusicActive
        }
    }

    init {
        audioManager.registerAudioPlaybackCallback(playbackCallback, mainHandler)
        refresh()
    }

    fun refresh() {
        val configs = runCatching { audioManager.activePlaybackConfigurations }.getOrDefault(emptyList())
        val hasMedia = configs.any { cfg ->
            val usage = cfg.audioAttributes.usage
            usage == AudioAttributes.USAGE_MEDIA ||
                usage == AudioAttributes.USAGE_GAME ||
                usage == AudioAttributes.USAGE_UNKNOWN
        }
        _isAudioPlaying.value = hasMedia || audioManager.isMusicActive
    }
}
