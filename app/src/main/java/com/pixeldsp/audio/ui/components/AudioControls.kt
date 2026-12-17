package com.pixeldsp.audio.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.dp
import com.pixeldsp.audio.ui.theme.StudioColors
import kotlin.math.roundToInt

data class HelpTopic(
    val title: String,
    val summary: String,
    val bullets: List<String> = emptyList()
)

@Composable
fun SectionHelpButton(
    topic: HelpTopic,
    modifier: Modifier = Modifier
) {
    var showDialog by remember { mutableStateOf(false) }

    IconButton(
        onClick = { showDialog = true },
        modifier = modifier.size(32.dp)
    ) {
        Icon(
            imageVector = Icons.AutoMirrored.Rounded.HelpOutline,
            contentDescription = "Help: ${topic.title}",
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(18.dp)
        )
    }

    if (showDialog) {
        HelpInfoDialog(topic = topic, onDismiss = { showDialog = false })
    }
}

@Composable
fun HelpInfoDialog(
    topic: HelpTopic,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(topic.title) },
        text = {
            Column {
                Text(
                    text = topic.summary,
                    style = MaterialTheme.typography.bodyMedium
                )
                if (topic.bullets.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(10.dp))
                    topic.bullets.forEach { bullet ->
                        Text(
                            text = "• $bullet",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Got it")
            }
        }
    )
}

/**
 * Studio-grade vertical EQ fader with recessed channel, glowing boost/cut fill,
 * hardware-style fader cap, and a live illuminating LED meter when audio is playing.
 */
@Composable
fun StudioVerticalEqSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    enabled: Boolean,
    isAudioPlaying: Boolean = false,
    activityLevel: Float = 0f,
    peakLevel: Float = 0f,
    modifier: Modifier = Modifier,
    valueRange: ClosedFloatingPointRange<Float> = -15f..15f
) {
    var heightPx by remember { mutableFloatStateOf(1f) }
    val boostColor = if (enabled) StudioColors.CyanGlow else Color(0xFF475569)
    val cutColor = if (enabled) StudioColors.SkyAccent else Color(0xFF475569)

    fun updateFromY(y: Float) {
        val fraction = 1f - (y / heightPx).coerceIn(0f, 1f)
        val raw = valueRange.start + fraction * (valueRange.endInclusive - valueRange.start)
        val snapped = (raw * 2f).roundToInt() / 2f
        onValueChange(snapped.coerceIn(valueRange.start, valueRange.endInclusive))
    }

    Canvas(
        modifier = modifier
            .onSizeChanged { size -> heightPx = size.height.toFloat().coerceAtLeast(1f) }
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                detectTapGestures { offset -> updateFromY(offset.y) }
            }
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                detectDragGestures { change, _ ->
                    change.consume()
                    updateFromY(change.position.y)
                }
            }
    ) {
        val centerX = size.width / 2f
        val trackWidth = 6.dp.toPx()
        val capWidth = 18.dp.toPx()
        val capHeight = 11.dp.toPx()
        val padY = capHeight / 2f + 2.dp.toPx()
        val usableHeight = (size.height - padY * 2f).coerceAtLeast(1f)

        val zeroY = padY + usableHeight * 0.5f
        val norm = ((value - valueRange.start) / (valueRange.endInclusive - valueRange.start))
            .coerceIn(0f, 1f)
        val thumbY = padY + usableHeight * (1f - norm)

        // Illuminating segmented LED bar meter + peak-hold cap behind the fader when music is playing
        if (enabled && isAudioPlaying && (activityLevel > 0.01f || peakLevel > 0.01f)) {
            val segments = 16
            val segGap = 2.dp.toPx()
            val segHeight = (usableHeight - segGap * (segments - 1)) / segments
            val segWidth = 14.dp.toPx()
            val litCount = (activityLevel.coerceIn(0f, 1f) * segments).roundToInt()
            val peakIdx = (peakLevel.coerceIn(0f, 1f) * (segments - 1)).roundToInt()

            for (i in 0 until segments) {
                val isLit = i < litCount
                val isPeakHold = i == peakIdx && peakLevel > 0.05f
                val segY = padY + usableHeight - (i + 1) * segHeight - i * segGap
                val segColor = when {
                    isPeakHold -> if (i >= 14) StudioColors.RedPeak else Color.White.copy(alpha = 0.92f)
                    !isLit -> StudioColors.ConsoleWell.copy(alpha = 0.18f)
                    i >= 14 -> StudioColors.RedPeak.copy(alpha = 0.78f)
                    i >= 11 -> StudioColors.AmberWarn.copy(alpha = 0.65f)
                    i >= 6 -> StudioColors.EmeraldActive.copy(alpha = 0.55f)
                    else -> StudioColors.CyanGlow.copy(alpha = 0.48f)
                }
                drawRoundRect(
                    color = segColor,
                    topLeft = Offset(centerX - segWidth / 2f, segY),
                    size = Size(segWidth, segHeight),
                    cornerRadius = CornerRadius(2.dp.toPx())
                )
            }
        }

        // Recessed channel
        drawRoundRect(
            color = StudioColors.ConsoleWell,
            topLeft = Offset(centerX - trackWidth / 2f, padY),
            size = Size(trackWidth, usableHeight),
            cornerRadius = CornerRadius(trackWidth / 2f)
        )

        // 0 dB center reference tick
        drawLine(
            color = Color(0xFF475569),
            start = Offset(centerX - 11.dp.toPx(), zeroY),
            end = Offset(centerX + 11.dp.toPx(), zeroY),
            strokeWidth = 1.5.dp.toPx()
        )

        // Active fill from 0 dB to thumb
        val fillTop = minOf(zeroY, thumbY)
        val fillHeight = kotlin.math.abs(thumbY - zeroY)
        val fillColor = if (value >= 0f) boostColor else cutColor
        if (fillHeight > 0.5f) {
            if (enabled && isAudioPlaying) {
                drawRoundRect(
                    color = fillColor.copy(alpha = 0.35f),
                    topLeft = Offset(centerX - trackWidth, fillTop),
                    size = Size(trackWidth * 2f, fillHeight),
                    cornerRadius = CornerRadius(trackWidth)
                )
            }
            drawRoundRect(
                color = fillColor,
                topLeft = Offset(centerX - trackWidth / 2f, fillTop),
                size = Size(trackWidth, fillHeight),
                cornerRadius = CornerRadius(trackWidth / 2f)
            )
        }

        // Hardware fader cap with subtle glow when playing
        val capTopLeft = Offset(centerX - capWidth / 2f, thumbY - capHeight / 2f)
        if (enabled && isAudioPlaying) {
            drawRoundRect(
                color = fillColor.copy(alpha = 0.25f),
                topLeft = Offset(capTopLeft.x - 2.dp.toPx(), capTopLeft.y - 2.dp.toPx()),
                size = Size(capWidth + 4.dp.toPx(), capHeight + 4.dp.toPx()),
                cornerRadius = CornerRadius(6.dp.toPx())
            )
        }
        drawRoundRect(
            color = Color(0xFF2B3547),
            topLeft = capTopLeft,
            size = Size(capWidth, capHeight),
            cornerRadius = CornerRadius(4.dp.toPx())
        )
        drawRoundRect(
            color = if (enabled) fillColor else Color(0xFF475569),
            topLeft = capTopLeft,
            size = Size(capWidth, capHeight),
            cornerRadius = CornerRadius(4.dp.toPx()),
            style = Stroke(width = 1.2.dp.toPx())
        )
        // Center indicator line on cap
        drawLine(
            color = if (enabled) Color.White.copy(alpha = 0.9f) else Color(0xFF64748B),
            start = Offset(centerX - capWidth * 0.3f, thumbY),
            end = Offset(centerX + capWidth * 0.3f, thumbY),
            strokeWidth = 1.4.dp.toPx()
        )
    }
}
