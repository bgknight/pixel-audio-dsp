package com.pixeldsp.audio.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

object StudioColors {
    val CyanGlow = Color(0xFF22D3EE)
    val SkyAccent = Color(0xFF38BDF8)
    val EmeraldActive = Color(0xFF34D399)
    val AmberWarn = Color(0xFFFBBF24)
    val RedPeak = Color(0xFFF87171)
    val ConsoleWell = Color(0xFF1E2532)
    val ConsoleBorder = Color(0xFF2B3547)
}

private val StudioDarkColors = darkColorScheme(
    primary = Color(0xFF22D3EE),
    onPrimary = Color(0xFF00252C),
    primaryContainer = Color(0xFF0E3A4A),
    onPrimaryContainer = Color(0xFFA5F3FC),
    secondary = Color(0xFF38BDF8),
    onSecondary = Color(0xFF00263A),
    secondaryContainer = Color(0xFF1B3046),
    onSecondaryContainer = Color(0xFFBAE6FD),
    tertiary = Color(0xFF34D399),
    onTertiary = Color(0xFF00291B),
    background = Color(0xFF0B0E14),
    onBackground = Color(0xFFE6EDF5),
    surface = Color(0xFF11161F),
    onSurface = Color(0xFFE6EDF5),
    surfaceVariant = Color(0xFF1A2230),
    onSurfaceVariant = Color(0xFF94A3B8),
    surfaceContainerLow = Color(0xFF151A23),
    surfaceContainer = Color(0xFF181F2A),
    surfaceContainerHigh = Color(0xFF1E2634),
    outline = Color(0xFF334155),
    outlineVariant = Color(0xFF253042),
    error = Color(0xFFF87171)
)

private val FallbackLightColors = lightColorScheme(
    primary = Color(0xFF00677F),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFB5EBFF),
    onPrimaryContainer = Color(0xFF001F28),
    secondary = Color(0xFF335F7A),
    onSecondary = Color(0xFFFFFFFF),
    tertiary = Color(0xFF196C4E),
    background = Color(0xFFF5F8FC),
    surface = Color(0xFFF5F8FC)
)

@Composable
fun PixelAudioDspTheme(
    useSystemDynamic: Boolean = false,
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val colorScheme = when {
        useSystemDynamic && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }

        useSystemDynamic && !darkTheme -> FallbackLightColors
        else -> StudioDarkColors
    }

    MaterialTheme(
        colorScheme = colorScheme,
        content = content
    )
}
