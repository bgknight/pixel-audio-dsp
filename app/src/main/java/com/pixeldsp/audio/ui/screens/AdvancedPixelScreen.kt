package com.pixeldsp.audio.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.pixeldsp.audio.model.AttachmentMode
import com.pixeldsp.audio.model.LimiterConfig
import com.pixeldsp.audio.model.MbcBandConfig
import com.pixeldsp.audio.ui.MainUiState
import com.pixeldsp.audio.ui.components.HelpTopic
import com.pixeldsp.audio.ui.components.SectionHelpButton
import com.pixeldsp.audio.ui.theme.StudioColors
import java.util.Locale
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AdvancedPixelScreen(
    state: MainUiState,
    onAttachmentModeChange: (AttachmentMode) -> Unit,
    onSetDeviceDefault: (String, String) -> Unit,
    onRemoveKnownDevice: (String) -> Unit,
    onBalanceChange: (Float) -> Unit,
    onLimiterChange: (LimiterConfig) -> Unit,
    onMbcEnabledChange: (Boolean) -> Unit,
    onMbcBandChange: (MbcBandConfig) -> Unit,
    onSelectUsbMixer: (String) -> Unit,
    onClearUsbMixer: () -> Unit,
    onOpenBluetoothSettings: () -> Unit,
    onOpenDeveloperOptions: () -> Unit,
    onOpenSoundSettings: () -> Unit,
    onOpenAdaptiveSound: () -> Unit,
    onOpenSpatialAudioSettings: () -> Unit,
    onOpenAccessibilityAudio: () -> Unit,
    modifier: Modifier = Modifier
) {
    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        val isWideScreen = maxWidth >= 720.dp

        val attachmentSection: @Composable () -> Unit = {
            AttachmentModeCard(
                state = state,
                onAttachmentModeChange = onAttachmentModeChange
            )
        }
        val deviceDefaultsSection: @Composable () -> Unit = {
            PerDeviceDefaultsCard(
                state = state,
                onSetDeviceDefault = onSetDeviceDefault,
                onRemoveKnownDevice = onRemoveKnownDevice
            )
        }
        val limiterSection: @Composable () -> Unit = {
            BalanceAndLimiterCard(
                state = state,
                onBalanceChange = onBalanceChange,
                onLimiterChange = onLimiterChange
            )
        }
        val mbcSection: @Composable () -> Unit = {
            MbcCard(
                state = state,
                onMbcEnabledChange = onMbcEnabledChange,
                onMbcBandChange = onMbcBandChange
            )
        }
        val usbSection: @Composable () -> Unit = {
            UsbDacCard(
                state = state,
                onSelectUsbMixer = onSelectUsbMixer,
                onClearUsbMixer = onClearUsbMixer
            )
        }
        val pixelDashboardSection: @Composable () -> Unit = {
            PixelDashboardCard(
                state = state,
                onOpenBluetoothSettings = onOpenBluetoothSettings,
                onOpenDeveloperOptions = onOpenDeveloperOptions,
                onOpenAdaptiveSound = onOpenAdaptiveSound,
                onOpenSpatialAudioSettings = onOpenSpatialAudioSettings,
                onOpenAccessibilityAudio = onOpenAccessibilityAudio,
                onOpenSoundSettings = onOpenSoundSettings
            )
        }

        if (isWideScreen) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.Top
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    attachmentSection()
                    deviceDefaultsSection()
                    limiterSection()
                }
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    mbcSection()
                    usbSection()
                    pixelDashboardSection()
                }
            }
        } else {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                attachmentSection()
                deviceDefaultsSection()
                limiterSection()
                mbcSection()
                usbSection()
                pixelDashboardSection()
                Spacer(modifier = Modifier.height(8.dp))
            }
        }
    }
}

@Composable
private fun AttachmentModeCard(
    state: MainUiState,
    onAttachmentModeChange: (AttachmentMode) -> Unit
) {
    CollapsibleSection(
        title = "Audio Engine Mode",
        subtitle = if (state.attachmentMode == AttachmentMode.GLOBAL_MIX) {
            "All Apps (Global Mix — Recommended)"
        } else {
            "Per-App Session (${state.engineStatus.activeSessionIds.size} active)"
        },
        helpTopic = HelpTopic(
            title = "All Apps vs. Per-App Session",
            summary = "Controls how Pixel Audio DSP attaches to the audio playing on your phone or Chromebook.",
            bullets = listOf(
                "All Apps (Global Mix): Processes ALL audio leaving your device (Spotify, YouTube, browsers, ChromeOS apps) on session 0. Recommended because many modern apps don't broadcast individual session IDs.",
                "Per-App Session: Only attaches to apps that explicitly announce an Android audio session ID (like Spotify or Poweramp). If EQ seems to have no effect in Session mode, switch back to All Apps."
            )
        ),
        initiallyExpanded = true
    ) {
        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
            SegmentedButton(
                selected = state.attachmentMode == AttachmentMode.GLOBAL_MIX,
                onClick = { onAttachmentModeChange(AttachmentMode.GLOBAL_MIX) },
                shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2)
            ) {
                Text("All Apps (Global)")
            }
            SegmentedButton(
                selected = state.attachmentMode == AttachmentMode.SESSION,
                onClick = { onAttachmentModeChange(AttachmentMode.SESSION) },
                shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2)
            ) {
                Text("Per-App Session")
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = "All Apps (Global Mix) processes all system audio at once. Per-App Session only affects players that broadcast an Android audio session ID.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        state.engineStatus.lastError?.let { error ->
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = error,
                style = MaterialTheme.typography.labelSmall,
                color = StudioColors.RedPeak
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PerDeviceDefaultsCard(
    state: MainUiState,
    onSetDeviceDefault: (String, String) -> Unit,
    onRemoveKnownDevice: (String) -> Unit
) {
    CollapsibleSection(
        title = "Per-Device Default Profiles",
        subtitle = "${state.knownDevices.size} remembered device(s)",
        helpTopic = HelpTopic(
            title = "Per-Device Default Profiles",
            summary = "Automatically loads a different sound profile for each output device.",
            bullets = listOf(
                "For example, assign 'Vocal / Podcast' to your Phone Speakers, 'Bass Boost' to your USB-C earphones, and 'V-Shape' to your Bluetooth car stereo.",
                "Every device you connect is remembered here automatically."
            )
        ),
        initiallyExpanded = false
    ) {
        if (state.knownDevices.isEmpty()) {
            Text(
                text = "Connect headphones, Bluetooth, or USB-C audio to record devices here.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                state.knownDevices.forEach { device ->
                    val isCurrent = device.deviceKey == state.activeDevice.deviceKey
                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(10.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = device.displayName + if (isCurrent) " • Active" else "",
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.SemiBold,
                                        color = if (isCurrent) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            MaterialTheme.colorScheme.onSurface
                                        }
                                    )
                                    Text(
                                        text = device.categoryName,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                if (!isCurrent) {
                                    IconButton(
                                        onClick = { onRemoveKnownDevice(device.deviceKey) },
                                        modifier = Modifier.size(28.dp)
                                    ) {
                                        Icon(
                                            Icons.Rounded.DeleteOutline,
                                            contentDescription = "Remove Device",
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            }
                            Spacer(modifier = Modifier.height(6.dp))
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                state.allPresets.forEach { preset ->
                                    FilterChip(
                                        selected = preset.id == device.defaultProfileId,
                                        onClick = { onSetDeviceDefault(device.deviceKey, preset.id) },
                                        label = {
                                            Text(preset.name, style = MaterialTheme.typography.labelSmall)
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BalanceAndLimiterCard(
    state: MainUiState,
    onBalanceChange: (Float) -> Unit,
    onLimiterChange: (LimiterConfig) -> Unit
) {
    CollapsibleSection(
        title = "Channel Balance & Output Limiter",
        subtitle = if (state.activeProfile.limiter.enabled) {
            "Limiter ${String.format(Locale.US, "%.1f dB", state.activeProfile.limiter.thresholdDb)}"
        } else {
            "Limiter Bypassed"
        },
        helpTopic = HelpTopic(
            title = "Balance & Output Limiter",
            summary = "Protects your ears and speakers from distortion when boosting EQ bands.",
            bullets = listOf(
                "L/R Balance: Shifts volume toward the left or right ear if one side sounds quieter.",
                "Threshold: Maximum volume ceiling (e.g., -1.0 dB prevents harsh digital clipping).",
                "Ratio: How aggressively peaks above the threshold are squashed (10:1 = brick-wall limiting).",
                "Attack / Release: How fast the limiter reacts (ms) and recovers after a loud peak."
            )
        ),
        initiallyExpanded = false
    ) {
        val balance = state.activeProfile.channelBalance
        val balanceLabel = when {
            kotlin.math.abs(balance) < 0.04f -> "Center"
            balance < 0f -> "Left ${(-balance * 100).roundToInt()}%"
            else -> "Right ${(balance * 100).roundToInt()}%"
        }
        LabeledSlider(
            label = "L / R Balance",
            valueText = balanceLabel,
            value = balance,
            range = -1f..1f,
            onValueChange = { raw ->
                onBalanceChange(if (kotlin.math.abs(raw) < 0.05f) 0f else raw)
            }
        )

        HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))

        val limiter = state.activeProfile.limiter
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Output Limiter",
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.weight(1f)
            )
            Switch(
                checked = limiter.enabled,
                onCheckedChange = { onLimiterChange(limiter.copy(enabled = it)) }
            )
        }

        if (limiter.enabled) {
            LabeledSlider(
                label = "Threshold",
                valueText = String.format(Locale.US, "%.1f dB", limiter.thresholdDb),
                value = limiter.thresholdDb,
                range = -24f..0f,
                onValueChange = { onLimiterChange(limiter.copy(thresholdDb = it)) }
            )
            LabeledSlider(
                label = "Ratio",
                valueText = String.format(Locale.US, "%.1f : 1", limiter.ratio),
                value = limiter.ratio,
                range = 1f..20f,
                onValueChange = { onLimiterChange(limiter.copy(ratio = it)) }
            )
            LabeledSlider(
                label = "Attack",
                valueText = String.format(Locale.US, "%.1f ms", limiter.attackTimeMs),
                value = limiter.attackTimeMs,
                range = 0.5f..50f,
                onValueChange = { onLimiterChange(limiter.copy(attackTimeMs = it)) }
            )
            LabeledSlider(
                label = "Release",
                valueText = "${limiter.releaseTimeMs.roundToInt()} ms",
                value = limiter.releaseTimeMs,
                range = 10f..500f,
                onValueChange = { onLimiterChange(limiter.copy(releaseTimeMs = it)) }
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MbcCard(
    state: MainUiState,
    onMbcEnabledChange: (Boolean) -> Unit,
    onMbcBandChange: (MbcBandConfig) -> Unit
) {
    CollapsibleSection(
        title = "Multi-Band Compressor (MBC)",
        subtitle = if (state.activeProfile.mbcEnabled) "4-Band Active" else "Bypassed",
        helpTopic = HelpTopic(
            title = "Multi-Band Compressor (MBC)",
            summary = "Automatically evens out volume across 4 frequency ranges—great for movies and late-night listening.",
            bullets = listOf(
                "Threshold: Loudness level where compression starts.",
                "Ratio: How much loud sounds are reduced (e.g., 3:1).",
                "Make-up Gain: Boosts quiet sounds (like whispered dialogue) after loud peaks are tamed.",
                "Tip: Try the 'Late Night' preset on the Mixer tab for a pre-tuned MBC curve."
            )
        ),
        initiallyExpanded = false
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Enable 4-Band MBC",
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.weight(1f)
            )
            Switch(
                checked = state.activeProfile.mbcEnabled,
                onCheckedChange = onMbcEnabledChange
            )
        }

        if (state.activeProfile.mbcEnabled && state.activeProfile.mbcBands.isNotEmpty()) {
            var selectedBandIdx by remember { mutableIntStateOf(0) }
            val bands = state.activeProfile.mbcBands
            val activeBand = bands.getOrElse(selectedBandIdx) { bands.first() }

            Spacer(modifier = Modifier.height(8.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                bands.forEachIndexed { idx, band ->
                    FilterChip(
                        selected = idx == selectedBandIdx,
                        onClick = { selectedBandIdx = idx },
                        label = { Text(band.label) }
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))
            LabeledSlider(
                label = "Threshold",
                valueText = String.format(Locale.US, "%.1f dB", activeBand.thresholdDb),
                value = activeBand.thresholdDb,
                range = -48f..0f,
                onValueChange = { onMbcBandChange(activeBand.copy(thresholdDb = it)) }
            )
            LabeledSlider(
                label = "Ratio",
                valueText = String.format(Locale.US, "%.1f : 1", activeBand.ratio),
                value = activeBand.ratio,
                range = 1f..12f,
                onValueChange = { onMbcBandChange(activeBand.copy(ratio = it)) }
            )
            LabeledSlider(
                label = "Make-up Gain",
                valueText = String.format(Locale.US, "%+.1f dB", activeBand.postGainDb),
                value = activeBand.postGainDb,
                range = -12f..12f,
                onValueChange = { onMbcBandChange(activeBand.copy(postGainDb = it)) }
            )
            LabeledSlider(
                label = "Attack",
                valueText = "${activeBand.attackTimeMs.roundToInt()} ms",
                value = activeBand.attackTimeMs,
                range = 1f..100f,
                onValueChange = { onMbcBandChange(activeBand.copy(attackTimeMs = it)) }
            )
            LabeledSlider(
                label = "Release",
                valueText = "${activeBand.releaseTimeMs.roundToInt()} ms",
                value = activeBand.releaseTimeMs,
                range = 10f..500f,
                onValueChange = { onMbcBandChange(activeBand.copy(releaseTimeMs = it)) }
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun UsbDacCard(
    state: MainUiState,
    onSelectUsbMixer: (String) -> Unit,
    onClearUsbMixer: () -> Unit
) {
    CollapsibleSection(
        title = "USB-C DAC & High-Res Audio",
        subtitle = if (state.usbMixerInfo.isUsbConnected) {
            state.usbMixerInfo.deviceName
        } else {
            "No USB-C DAC connected"
        },
        helpTopic = HelpTopic(
            title = "USB-C DAC & Bit-Perfect Mode",
            summary = "Inspects and configures high-resolution audio output for plugged-in USB-C DACs or earphones.",
            bullets = listOf(
                "Sample Rate & Bit Depth: Higher rates (96 kHz / 24-bit) preserve high-res detail if your DAC and music source support them.",
                "Bit-Perfect Mode: Sends raw, untouched audio directly to compatible DACs—note that Android bypasses all software EQ when Bit-Perfect is active."
            )
        ),
        initiallyExpanded = state.usbMixerInfo.isUsbConnected
    ) {
        val usb = state.usbMixerInfo
        Text(
            text = usb.statusNote,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        if (usb.isUsbConnected) {
            Spacer(modifier = Modifier.height(8.dp))
            KeyValueRow(
                "Active Sample Rate",
                usb.activeSampleRateHz?.let { "${it / 1000f} kHz".replace(".0 ", " ") } ?: "--"
            )
            KeyValueRow("Bit Depth / Format", usb.activeBitDepthLabel ?: "--")
            KeyValueRow(
                "Bit-Perfect Mode",
                if (usb.isBitPerfectActive) "Active (Hardware Bypass)" else "Standard Mixer"
            )

            if (usb.supportedOptions.isNotEmpty()) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "Supported Mixer Attributes",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(modifier = Modifier.height(6.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    usb.supportedOptions.forEach { option ->
                        val rateLabel = "${option.sampleRateHz / 1000f}k".replace(".0k", "k")
                        val bpTag = if (option.isBitPerfect) " • Bit-Perfect" else ""
                        FilterChip(
                            selected = option.isActive,
                            onClick = { onSelectUsbMixer(option.id) },
                            label = { Text("$rateLabel ${option.encodingLabel}$bpTag") }
                        )
                    }
                }
                TextButton(onClick = onClearUsbMixer) {
                    Text("Reset to Default Mixer")
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PixelDashboardCard(
    state: MainUiState,
    onOpenBluetoothSettings: () -> Unit,
    onOpenDeveloperOptions: () -> Unit,
    onOpenAdaptiveSound: () -> Unit,
    onOpenSpatialAudioSettings: () -> Unit,
    onOpenAccessibilityAudio: () -> Unit,
    onOpenSoundSettings: () -> Unit
) {
    CollapsibleSection(
        title = "Pixel / Android Audio Dashboard",
        subtitle = buildString {
            append(if (state.spatialAudioInfo.isEnabled) "Spatial On" else "Spatial Off")
            if (state.bluetoothCodecInfo.isBluetoothConnected) {
                append(" • ${state.bluetoothCodecInfo.codecName}")
            }
        },
        helpTopic = HelpTopic(
            title = "Spatial Audio, Bluetooth Codecs & Shortcuts",
            summary = "Live status of your Pixel's hardware audio features and quick links to system settings.",
            bullets = listOf(
                "Spatial Audio: 3D surround virtualizer & head tracking for supported headphones.",
                "Bluetooth Codec: Shows the wireless audio quality in use (SBC/AAC = standard, aptX/LDAC/LHDC v5 = high-res, LC3 = LE Audio).",
                "Shortcuts: One-tap jumps to Pixel's Adaptive Sound, Spatial Audio, and Mono Audio settings."
            )
        ),
        initiallyExpanded = true
    ) {
        Text(
            text = "Spatial Audio (Spatializer API)",
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold
        )
        Spacer(modifier = Modifier.height(4.dp))
        KeyValueRow("Available", if (state.spatialAudioInfo.isAvailable) "Yes" else "No")
        KeyValueRow("Enabled", if (state.spatialAudioInfo.isEnabled) "Active" else "Off")
        KeyValueRow("Immersive Level", state.spatialAudioInfo.immersiveLevelLabel)
        KeyValueRow(
            "Head Tracking",
            if (state.spatialAudioInfo.isHeadTrackerAvailable) "Supported" else "Unavailable"
        )
        KeyValueRow(
            "Stereo / 5.1 Spatialize",
            "${if (state.spatialAudioInfo.canSpatializeStereo) "Yes" else "No"} / " +
                if (state.spatialAudioInfo.canSpatializeMultichannel) "Yes" else "No"
        )

        HorizontalDivider(modifier = Modifier.padding(vertical = 10.dp))

        Text(
            text = "Bluetooth Codec Monitor",
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold
        )
        Spacer(modifier = Modifier.height(4.dp))
        val bt = state.bluetoothCodecInfo
        if (bt.isBluetoothConnected) {
            KeyValueRow("Device", bt.deviceName)
            KeyValueRow("Active Codec", bt.codecName)
            KeyValueRow("Sample Rate", bt.sampleRateLabel)
            KeyValueRow("Bit Depth", bt.bitsPerSampleLabel)
            KeyValueRow("Bitrate / Mode", bt.bitrateLabel)
        }
        Text(
            text = bt.statusNote,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(modifier = Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                onClick = onOpenBluetoothSettings,
                modifier = Modifier.weight(1f)
            ) {
                Text("BT Settings")
            }
            OutlinedButton(
                onClick = onOpenDeveloperOptions,
                modifier = Modifier.weight(1f)
            ) {
                Text("Dev Options")
            }
        }

        HorizontalDivider(modifier = Modifier.padding(vertical = 10.dp))

        Text(
            text = "Pixel System Sound Shortcuts",
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold
        )
        Spacer(modifier = Modifier.height(8.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedButton(onClick = onOpenAdaptiveSound) {
                Text("Adaptive Sound")
            }
            OutlinedButton(onClick = onOpenSpatialAudioSettings) {
                Text("Spatial Audio")
            }
            OutlinedButton(onClick = onOpenAccessibilityAudio) {
                Text("Mono / Audio Adj.")
            }
            OutlinedButton(onClick = onOpenSoundSettings) {
                Text("Sound Settings")
            }
        }
    }
}

@Composable
private fun CollapsibleSection(
    title: String,
    subtitle: String,
    helpTopic: HelpTopic,
    initiallyExpanded: Boolean,
    content: @Composable () -> Unit
) {
    var expanded by remember { mutableStateOf(initiallyExpanded) }
    ElevatedCard(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { expanded = !expanded },
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                SectionHelpButton(topic = helpTopic)
                Spacer(modifier = Modifier.width(4.dp))
                Icon(
                    imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    contentDescription = if (expanded) "Collapse" else "Expand"
                )
            }

            AnimatedVisibility(visible = expanded) {
                Column(modifier = Modifier.padding(top = 12.dp)) {
                    content()
                }
            }
        }
    }
}

@Composable
private fun LabeledSlider(
    label: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = valueText,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.SemiBold
            )
        }
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onValueChange,
            valueRange = range
        )
    }
}

@Composable
private fun KeyValueRow(key: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp)
    ) {
        Text(
            text = key,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f)
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.Medium
        )
    }
}
