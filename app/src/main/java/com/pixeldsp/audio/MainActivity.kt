package com.pixeldsp.audio

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.core.content.ContextCompat
import com.pixeldsp.audio.engine.AudioDspService
import com.pixeldsp.audio.ui.PixelDspApp
import com.pixeldsp.audio.ui.theme.PixelAudioDspTheme

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        ContextCompat.startForegroundService(
            this,
            Intent(this, AudioDspService::class.java)
        )

        setContent {
            PixelDspApp()
        }
    }
}
