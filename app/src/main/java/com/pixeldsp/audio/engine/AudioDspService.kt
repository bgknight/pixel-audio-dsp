package com.pixeldsp.audio.engine

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.media.audiofx.AudioEffect
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.lifecycleScope
import com.pixeldsp.audio.MainActivity
import com.pixeldsp.audio.PixelDspApplication
import com.pixeldsp.audio.R
import com.pixeldsp.audio.model.AttachmentMode
import com.pixeldsp.audio.model.BuiltInPresets
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class AudioDspService : LifecycleService() {

    private lateinit var app: PixelDspApplication
    private var lastLoadedDeviceKey: String? = null

    @Volatile
    private var isStopping = false

    private val audioSessionReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent == null || isStopping) return
            val sessionId = intent.getIntExtra(AudioEffect.EXTRA_AUDIO_SESSION, -1)
            val packageName = intent.getStringExtra(AudioEffect.EXTRA_PACKAGE_NAME) ?: "unknown"
            when (intent.action) {
                AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION -> {
                    Log.d(TAG, "Opened audio session=$sessionId pkg=$packageName")
                    app.serviceBridge.engine.onSessionOpened(sessionId)
                }

                AudioEffect.ACTION_CLOSE_AUDIO_EFFECT_CONTROL_SESSION -> {
                    Log.d(TAG, "Closed audio session=$sessionId pkg=$packageName")
                    app.serviceBridge.engine.onSessionClosed(sessionId)
                }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        isStopping = false
        app = application as PixelDspApplication
        createNotificationChannel()
        promoteToForeground()
        registerAudioSessionReceiver()
        app.serviceBridge.engine.setServiceRunning(true)

        lifecycleScope.launch {
            val initialMaster = app.repository.masterEnabled.first()
            val initialMode = app.repository.attachmentMode.first()
            app.serviceBridge.updateMasterEnabled(initialMaster)
            app.serviceBridge.updateAttachmentMode(initialMode)
            if (initialMode == AttachmentMode.GLOBAL_MIX) {
                app.serviceBridge.engine.ensureGlobalMixAttachedIfSelected()
            }

            // Record every connected device, rebind DSP to the new route, and auto-switch profile
            launch {
                app.deviceMonitor.activeDevice.collect { device ->
                    if (isStopping) return@collect
                    app.repository.rememberDevice(device)
                    if (device.deviceKey != lastLoadedDeviceKey) {
                        val isRouteSwitch = lastLoadedDeviceKey != null
                        lastLoadedDeviceKey = device.deviceKey
                        val profile = app.repository.getProfileForDevice(device.deviceKey)
                        app.serviceBridge.updateProfile(profile)
                        if (isRouteSwitch) {
                            app.serviceBridge.engine.rebindActiveSessions()
                        }
                    }
                }
            }

            // Keep foreground notification synchronized with live DSP state
            launch {
                combine(
                    app.deviceMonitor.activeDevice,
                    app.serviceBridge.activeProfile,
                    app.serviceBridge.engine.status
                ) { device, profile, status ->
                    Triple(device, profile, status)
                }.collect { (device, profile, status) ->
                    if (isStopping) return@collect
                    val manager = getSystemService(NotificationManager::class.java)
                    manager.notify(
                        NOTIFICATION_ID,
                        buildNotification(
                            deviceName = device.displayName,
                            profileName = profile.name,
                            masterEnabled = status.masterEnabled,
                            attachmentMode = status.attachmentMode,
                            sessionCount = status.activeSessionIds.size,
                            isGlobalAttached = status.isGlobalMixAttached
                        )
                    )
                }
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        when (intent?.action) {
            ACTION_TOGGLE_DSP -> {
                val next = !app.serviceBridge.masterEnabled.value
                app.serviceBridge.updateMasterEnabled(next)
                lifecycleScope.launch { app.repository.setMasterEnabled(next) }
            }

            ACTION_NEXT_PRESET -> {
                lifecycleScope.launch {
                    val custom = app.repository.customProfiles.first()
                    val all = BuiltInPresets.all + custom
                    if (all.isNotEmpty()) {
                        val currentId = app.serviceBridge.activeProfile.value.id
                        val currentIdx = all.indexOfFirst { it.id == currentId }
                        val nextProfile = all[(currentIdx + 1) % all.size]
                        app.serviceBridge.updateProfile(nextProfile)
                        app.repository.setProfileForDevice(
                            app.deviceMonitor.activeDevice.value.deviceKey,
                            nextProfile.id
                        )
                    }
                }
            }

            ACTION_STOP_SERVICE -> {
                isStopping = true
                app.serviceBridge.engine.releaseAll()
                app.serviceBridge.engine.setServiceRunning(false)
                stopForeground(STOP_FOREGROUND_REMOVE)
                getSystemService(NotificationManager::class.java).cancel(NOTIFICATION_ID)
                stopSelf()
                return START_NOT_STICKY
            }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        isStopping = true
        runCatching { unregisterReceiver(audioSessionReceiver) }
        app.serviceBridge.engine.releaseAll()
        app.serviceBridge.engine.setServiceRunning(false)
        super.onDestroy()
    }

    private fun registerAudioSessionReceiver() {
        val filter = IntentFilter().apply {
            addAction(AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION)
            addAction(AudioEffect.ACTION_CLOSE_AUDIO_EFFECT_CONTROL_SESSION)
        }
        ContextCompat.registerReceiver(
            this,
            audioSessionReceiver,
            filter,
            ContextCompat.RECEIVER_EXPORTED
        )
    }

    private fun promoteToForeground() {
        val initialNotification = buildNotification(
            deviceName = app.deviceMonitor.activeDevice.value.displayName,
            profileName = app.serviceBridge.activeProfile.value.name,
            masterEnabled = app.serviceBridge.masterEnabled.value,
            attachmentMode = app.serviceBridge.attachmentMode.value,
            sessionCount = 0,
            isGlobalAttached = false
        )
        ServiceCompat.startForeground(
            this,
            NOTIFICATION_ID,
            initialNotification,
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
        )
    }

    private fun buildNotification(
        deviceName: String,
        profileName: String,
        masterEnabled: Boolean,
        attachmentMode: AttachmentMode,
        sessionCount: Int,
        isGlobalAttached: Boolean
    ): Notification {
        val openAppIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val toggleIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, AudioDspService::class.java).apply { action = ACTION_TOGGLE_DSP },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val nextPresetIntent = PendingIntent.getService(
            this,
            2,
            Intent(this, AudioDspService::class.java).apply { action = ACTION_NEXT_PRESET },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = PendingIntent.getService(
            this,
            3,
            Intent(this, AudioDspService::class.java).apply { action = ACTION_STOP_SERVICE },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val modeLabel = when (attachmentMode) {
            AttachmentMode.SESSION -> if (sessionCount > 0) "$sessionCount app session(s)" else "Waiting for app session"
            AttachmentMode.GLOBAL_MIX -> if (isGlobalAttached) "All Apps (Global)" else "Global Mix Pending"
        }

        val title = if (masterEnabled) {
            "DSP Active • $profileName"
        } else {
            "DSP Bypassed • $profileName"
        }
        val contentText = "$deviceName • $modeLabel"

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_lock_silent_mode_off)
            .setContentTitle(title)
            .setContentText(contentText)
            .setContentIntent(openAppIntent)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .addAction(0, if (masterEnabled) "Bypass" else "Enable", toggleIntent)
            .addAction(0, "Next Preset", nextPresetIntent)
            .addAction(0, getString(R.string.action_stop_service), stopIntent)
            .build()
    }

    private fun createNotificationChannel() {
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.notification_channel_name),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = getString(R.string.notification_channel_description)
            setShowBadge(false)
        }
        getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    companion object {
        private const val TAG = "AudioDspService"
        private const val CHANNEL_ID = "pixel_dsp_service"
        private const val NOTIFICATION_ID = 1001
        const val ACTION_TOGGLE_DSP = "com.pixeldsp.audio.action.TOGGLE_DSP"
        const val ACTION_NEXT_PRESET = "com.pixeldsp.audio.action.NEXT_PRESET"
        const val ACTION_STOP_SERVICE = "com.pixeldsp.audio.action.STOP_SERVICE"
    }
}
