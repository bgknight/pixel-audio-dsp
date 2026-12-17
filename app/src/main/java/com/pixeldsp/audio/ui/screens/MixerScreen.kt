package com.pixeldsp.audio.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.BluetoothAudio
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Speaker
import androidx.compose.material.icons.rounded.Upload
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.pixeldsp.audio.model.AttachmentMode
import com.pixeldsp.audio.model.AudioDeviceCategory
import com.pixeldsp.audio.model.DspProfile
import com.pixeldsp.audio.model.EqBandConfig
import com.pixeldsp.audio.model.SavedDeviceDefault
import com.pixeldsp.audio.ui.MainUiState
import com.pixeldsp.audio.ui.components.HelpTopic
import com.pixeldsp.audio.ui.components.SectionHelpButton
import com.pixeldsp.audio.ui.components.StudioVerticalEqSlider
import com.pixeldsp.audio.ui.theme.StudioColors
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun MixerScreen(
    state: MainUiState,
    spectrumLevels: List<Float>,
    spectrumPeaks: List<Float>,
    hasSpectrumPermission: Boolean,
    onRequestSpectrumPermission: () -> Unit,
    onStartSpectrum: () -> Unit,
    onStopSpectrum: () -> Unit,
    onToggleMaster: (Boolean) -> Unit,
    onReconnectDsp: () -> Unit,
    onSelectPreset: (DspProfile) -> Unit,
    onSetDeviceDefault: (String, String) -> Unit,
    onRemoveKnownDevice: (String) -> Unit,
    onSaveChangesToCurrent: () -> Unit,
    onSaveAsNewPreset: (String, Boolean) -> Unit,
    onRenamePreset: (DspProfile, String) -> Unit,
    onDeletePreset: (DspProfile) -> Unit,
    onRevertChanges: () -> Unit,
    onExportPresets: () -> Unit,
    onImportPresets: () -> Unit,
    onPreAmpChange: (Float) -> Unit,
    onQuickBassBoostChange: (Float) -> Unit,
    onEqGainChange: (Int, Float) -> Unit,
    onEqCutoffChange: (Int, Float) -> Unit,
    onZeroEqSliders: () -> Unit,
    modifier: Modifier = Modifier
) {
    var showSaveAsDialog by remember { mutableStateOf(false) }
    var renamingProfile by remember { mutableStateOf<DspProfile?>(null) }
    var deletingProfile by remember { mutableStateOf<DspProfile?>(null) }
    var showDeviceDefaultsDialog by remember { mutableStateOf(false) }
    var editingBand by remember { mutableStateOf<EqBandConfig?>(null) }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, hasSpectrumPermission) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> onStartSpectrum()
                Lifecycle.Event.ON_PAUSE -> onStopSpectrum()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        if (lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
            onStartSpectrum()
        }
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            onStopSpectrum()
        }
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        val isWideScreen = maxWidth >= 720.dp

        if (isWideScreen) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.Top
            ) {
                Column(
                    modifier = Modifier.weight(0.45f),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    DeviceStatusCard(
                        state = state,
                        onToggleMaster = onToggleMaster,
                        onReconnectDsp = onReconnectDsp,
                        onOpenDeviceDefaults = { showDeviceDefaultsDialog = true }
                    )
                    PresetSelectorCard(
                        state = state,
                        onSelectPreset = onSelectPreset,
                        onSaveCurrent = onSaveChangesToCurrent,
                        onRequestSaveAsNew = { showSaveAsDialog = true },
                        onRequestRename = { renamingProfile = it },
                        onRequestDelete = { deletingProfile = it },
                        onRevertChanges = onRevertChanges,
                        onExportPresets = onExportPresets,
                        onImportPresets = onImportPresets
                    )
                    GainAndBassSlidersCard(
                        preAmpDb = state.activeProfile.preAmpDb,
                        bassBoostLevel = state.bassBoostLevel,
                        limiterEnabled = state.activeProfile.limiter.enabled,
                        enabled = state.masterEnabled,
                        onPreAmpChange = onPreAmpChange,
                        onBassBoostChange = onQuickBassBoostChange
                    )
                }

                Column(
                    modifier = Modifier.weight(0.55f),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    EqualizerDeckCard(
                        bands = state.activeProfile.eqBands,
                        enabled = state.masterEnabled,
                        isAudioPlaying = state.isAudioPlaying,
                        isSpectrumCapturing = state.isSpectrumCapturing,
                        hasSpectrumPermission = hasSpectrumPermission,
                        spectrumLevels = spectrumLevels,
                        spectrumPeaks = spectrumPeaks,
                        onRequestSpectrumPermission = onRequestSpectrumPermission,
                        onBandGainChange = onEqGainChange,
                        onBandLabelClick = { editingBand = it },
                        onZeroEqSliders = onZeroEqSliders
                    )
                }
            }
        } else {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                DeviceStatusCard(
                    state = state,
                    onToggleMaster = onToggleMaster,
                    onReconnectDsp = onReconnectDsp,
                    onOpenDeviceDefaults = { showDeviceDefaultsDialog = true }
                )

                PresetSelectorCard(
                    state = state,
                    onSelectPreset = onSelectPreset,
                    onSaveCurrent = onSaveChangesToCurrent,
                    onRequestSaveAsNew = { showSaveAsDialog = true },
                    onRequestRename = { renamingProfile = it },
                    onRequestDelete = { deletingProfile = it },
                    onRevertChanges = onRevertChanges,
                    onExportPresets = onExportPresets,
                    onImportPresets = onImportPresets
                )

                GainAndBassSlidersCard(
                    preAmpDb = state.activeProfile.preAmpDb,
                    bassBoostLevel = state.bassBoostLevel,
                    limiterEnabled = state.activeProfile.limiter.enabled,
                    enabled = state.masterEnabled,
                    onPreAmpChange = onPreAmpChange,
                    onBassBoostChange = onQuickBassBoostChange
                )

                EqualizerDeckCard(
                    bands = state.activeProfile.eqBands,
                    enabled = state.masterEnabled,
                    isAudioPlaying = state.isAudioPlaying,
                    isSpectrumCapturing = state.isSpectrumCapturing,
                    hasSpectrumPermission = hasSpectrumPermission,
                    spectrumLevels = spectrumLevels,
                    spectrumPeaks = spectrumPeaks,
                    onRequestSpectrumPermission = onRequestSpectrumPermission,
                    onBandGainChange = onEqGainChange,
                    onBandLabelClick = { editingBand = it },
                    onZeroEqSliders = onZeroEqSliders
                )

                Spacer(modifier = Modifier.height(8.dp))
            }
        }
    }

    if (showSaveAsDialog) {
        SaveAsPresetDialog(
            initialName = if (state.activeProfile.isBuiltIn) {
                "${state.activeProfile.name} Custom"
            } else {
                "${state.activeProfile.name} Copy"
            },
            deviceName = state.activeDevice.displayName,
            onDismiss = { showSaveAsDialog = false },
            onConfirm = { name, setAsDefault ->
                onSaveAsNewPreset(name, setAsDefault)
                showSaveAsDialog = false
            }
        )
    }

    renamingProfile?.let { profile ->
        RenamePresetDialog(
            currentName = profile.name,
            onDismiss = { renamingProfile = null },
            onConfirm = { newName ->
                onRenamePreset(profile, newName)
                renamingProfile = null
            }
        )
    }

    deletingProfile?.let { profile ->
        AlertDialog(
            onDismissRequest = { deletingProfile = null },
            title = { Text("Delete Profile?") },
            text = {
                Text(
                    "Delete \"${profile.name}\"? Any devices assigned to this profile will revert to Flat / Reference."
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDeletePreset(profile)
                        deletingProfile = null
                    }
                ) {
                    Text("Delete", color = StudioColors.RedPeak)
                }
            },
            dismissButton = {
                TextButton(onClick = { deletingProfile = null }) {
                    Text("Cancel")
                }
            }
        )
    }

    if (showDeviceDefaultsDialog) {
        DeviceDefaultsDialog(
            knownDevices = state.knownDevices,
            activeDeviceKey = state.activeDevice.deviceKey,
            presets = state.allPresets,
            onAssignDefault = onSetDeviceDefault,
            onRemoveDevice = onRemoveKnownDevice,
            onDismiss = { showDeviceDefaultsDialog = false }
        )
    }

    editingBand?.let { band ->
        EditCutoffDialog(
            band = band,
            onDismiss = { editingBand = null },
            onConfirm = { newHz ->
                onEqCutoffChange(band.index, newHz)
                editingBand = null
            }
        )
    }
}

@Composable
private fun DeviceStatusCard(
    state: MainUiState,
    onToggleMaster: (Boolean) -> Unit,
    onReconnectDsp: () -> Unit,
    onOpenDeviceDefaults: () -> Unit
) {
    val device = state.activeDevice
    val deviceIcon = when (device.category) {
        AudioDeviceCategory.USB_DAC -> Icons.Rounded.Usb
        AudioDeviceCategory.BLUETOOTH -> Icons.Rounded.BluetoothAudio
        AudioDeviceCategory.WIRED_HEADSET -> Icons.Rounded.Headphones
        AudioDeviceCategory.SPEAKER -> Icons.Rounded.Speaker
        AudioDeviceCategory.OTHER -> Icons.Rounded.GraphicEq
    }

    val routeDetail = when (device.category) {
        AudioDeviceCategory.BLUETOOTH -> buildString {
            append(state.bluetoothCodecInfo.codecName)
            if (state.bluetoothCodecInfo.sampleRateLabel != "--") {
                append(" • ${state.bluetoothCodecInfo.sampleRateLabel}")
            }
        }

        AudioDeviceCategory.USB_DAC -> buildString {
            val rate = state.usbMixerInfo.activeSampleRateHz
            if (rate != null) {
                append(String.format(Locale.US, "%.1f kHz", rate / 1000f).replace(".0 ", " "))
            } else {
                append("USB-C Audio")
            }
            state.usbMixerInfo.activeBitDepthLabel?.let { append(" • $it") }
            if (state.usbMixerInfo.isBitPerfectActive) append(" • Bit-Perfect")
        }

        else -> {
            val rate = device.sampleRates.maxOrNull() ?: 48000
            "${device.category.label} • ${rate / 1000} kHz"
        }
    }

    val engineSummary = when {
        !state.masterEnabled -> "DSP Bypassed (Clean Signal)"
        state.engineStatus.lastError != null -> state.engineStatus.lastError
        state.attachmentMode == AttachmentMode.GLOBAL_MIX ->
            if (state.engineStatus.isGlobalMixAttached) "All Apps (Global Mix) Active" else "Global Mix Pending"
        state.engineStatus.activeSessionIds.isNotEmpty() ->
            "Active on ${state.engineStatus.activeSessionIds.size} media app(s)"
        else -> "Per-App Session Mode (Waiting for media)"
    }

    val currentDefaultName = state.knownDevices
        .firstOrNull { it.deviceKey == device.deviceKey }
        ?.let { saved -> state.allPresets.firstOrNull { it.id == saved.defaultProfileId }?.name }
        ?: state.savedBaselineProfile.name

    ElevatedCard(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.elevatedCardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
        )
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)),
                    modifier = Modifier.size(46.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = deviceIcon,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                }

                Spacer(modifier = Modifier.width(12.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = device.displayName,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = routeDetail,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = engineSummary,
                        style = MaterialTheme.typography.labelSmall,
                        color = when {
                            state.engineStatus.lastError != null -> StudioColors.RedPeak
                            state.masterEnabled -> StudioColors.EmeraldActive
                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (state.engineStatus.lastError != null) {
                        TextButton(
                            onClick = onReconnectDsp,
                            contentPadding = PaddingValues(horizontal = 0.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = "Reconnect DSP",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }

                Switch(
                    checked = state.masterEnabled,
                    onCheckedChange = onToggleMaster
                )
            }

            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Device Default: $currentDefaultName",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                AssistChip(
                    onClick = onOpenDeviceDefaults,
                    label = { Text("Device Defaults") },
                    leadingIcon = {
                        Icon(
                            Icons.Rounded.Devices,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PresetSelectorCard(
    state: MainUiState,
    onSelectPreset: (DspProfile) -> Unit,
    onSaveCurrent: () -> Unit,
    onRequestSaveAsNew: () -> Unit,
    onRequestRename: (DspProfile) -> Unit,
    onRequestDelete: (DspProfile) -> Unit,
    onRevertChanges: () -> Unit,
    onExportPresets: () -> Unit,
    onImportPresets: () -> Unit
) {
    val activeProfile = state.activeProfile
    val deviceName = state.activeDevice.displayName

    ElevatedCard(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(vertical = 12.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Sound Profiles",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "Tap a preset to use & set as default for $deviceName",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                SectionHelpButton(
                    topic = HelpTopic(
                        title = "Sound Profiles & Safe Editing",
                        summary = "Tweaking sliders previews your sound live without overwriting your saved presets.",
                        bullets = listOf(
                            "Selecting a preset sets it as the default for your current device.",
                            "When you adjust sliders, an 'Unsaved changes' bar appears so you can Save, Save As New, or Revert.",
                            "Custom presets can be renamed or deleted with confirmation."
                        )
                    )
                )
                IconButton(onClick = onRequestSaveAsNew, modifier = Modifier.size(34.dp)) {
                    Icon(Icons.Rounded.Add, contentDescription = "Save As New Preset")
                }
                if (!activeProfile.isBuiltIn) {
                    IconButton(
                        onClick = { onRequestRename(activeProfile) },
                        modifier = Modifier.size(34.dp)
                    ) {
                        Icon(Icons.Rounded.Edit, contentDescription = "Rename Preset")
                    }
                    IconButton(
                        onClick = { onRequestDelete(activeProfile) },
                        modifier = Modifier.size(34.dp)
                    ) {
                        Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete Preset")
                    }
                }
                IconButton(onClick = onExportPresets, modifier = Modifier.size(34.dp)) {
                    Icon(Icons.Rounded.Upload, contentDescription = "Export JSON")
                }
                IconButton(onClick = onImportPresets, modifier = Modifier.size(34.dp)) {
                    Icon(Icons.Rounded.Download, contentDescription = "Import JSON")
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(state.allPresets, key = { it.id }) { preset ->
                    FilterChip(
                        selected = preset.id == activeProfile.id,
                        onClick = { onSelectPreset(preset) },
                        label = { Text(preset.name) }
                    )
                }
            }

            if (state.hasUnsavedChanges) {
                Spacer(modifier = Modifier.height(10.dp))
                Surface(
                    color = StudioColors.AmberWarn.copy(alpha = 0.12f),
                    border = BorderStroke(1.dp, StudioColors.AmberWarn.copy(alpha = 0.4f)),
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                ) {
                    Column(modifier = Modifier.padding(10.dp)) {
                        Text(
                            text = "Modified \"${activeProfile.name}\" (unsaved draft)",
                            style = MaterialTheme.typography.labelMedium,
                            color = StudioColors.AmberWarn,
                            fontWeight = FontWeight.SemiBold
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            if (!activeProfile.isBuiltIn) {
                                OutlinedButton(onClick = onSaveCurrent) {
                                    Icon(
                                        Icons.Rounded.Save,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Save")
                                }
                            }
                            OutlinedButton(onClick = onRequestSaveAsNew) {
                                Icon(
                                    Icons.Rounded.Add,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Save As New")
                            }
                            TextButton(onClick = onRevertChanges) {
                                Icon(
                                    Icons.AutoMirrored.Rounded.Undo,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Revert")
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun GainAndBassSlidersCard(
    preAmpDb: Float,
    bassBoostLevel: Float,
    limiterEnabled: Boolean,
    enabled: Boolean,
    onPreAmpChange: (Float) -> Unit,
    onBassBoostChange: (Float) -> Unit
) {
    ElevatedCard(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Pre-Amp & Bass Boost",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = if (limiterEnabled) {
                            "Output Limiter active — clipping protection on"
                        } else {
                            "Limiter off — lower Pre-Amp if audio distorts"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = if (limiterEnabled) StudioColors.EmeraldActive else StudioColors.AmberWarn
                    )
                }
                SectionHelpButton(
                    topic = HelpTopic(
                        title = "Pre-Amp & Bass Boost Sliders",
                        summary = "Quick master controls for loudness headroom and low-end punch.",
                        bullets = listOf(
                            "Pre-Amp (-15 to +15 dB): Adjusts overall signal level before the EQ. Lowering it (e.g. -4 dB) prevents distortion when boosting EQ bands.",
                            "Bass Boost (0% to 100%): Smoothly boosts 31–250 Hz while automatically lowering Pre-Amp for clean headroom."
                        )
                    )
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Pre-Amp (Input Gain)",
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = formatDb(preAmpDb),
                    style = MaterialTheme.typography.labelLarge,
                    color = if (preAmpDb > 4f) StudioColors.AmberWarn else MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Bold
                )
            }
            Slider(
                value = preAmpDb,
                onValueChange = onPreAmpChange,
                valueRange = -15f..15f,
                enabled = enabled
            )

            Spacer(modifier = Modifier.height(4.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Bass Boost",
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = "${(bassBoostLevel * 100).roundToInt()}%",
                    style = MaterialTheme.typography.labelLarge,
                    color = StudioColors.EmeraldActive,
                    fontWeight = FontWeight.Bold
                )
            }
            Slider(
                value = bassBoostLevel,
                onValueChange = onBassBoostChange,
                valueRange = 0f..1f,
                enabled = enabled
            )
        }
    }
}

@Composable
private fun EqualizerDeckCard(
    bands: List<EqBandConfig>,
    enabled: Boolean,
    isAudioPlaying: Boolean,
    isSpectrumCapturing: Boolean,
    hasSpectrumPermission: Boolean,
    spectrumLevels: List<Float>,
    spectrumPeaks: List<Float>,
    onRequestSpectrumPermission: () -> Unit,
    onBandGainChange: (Int, Float) -> Unit,
    onBandLabelClick: (EqBandConfig) -> Unit,
    onZeroEqSliders: () -> Unit
) {
    val showLiveMeters = enabled && isSpectrumCapturing &&
        (isAudioPlaying || spectrumLevels.any { it > 0.02f } || spectrumPeaks.any { it > 0.02f })

    ElevatedCard(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "10-Band Studio EQ",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        if (showLiveMeters) {
                            Spacer(modifier = Modifier.width(8.dp))
                            Surface(
                                color = StudioColors.EmeraldActive.copy(alpha = 0.18f),
                                border = BorderStroke(1.dp, StudioColors.EmeraldActive.copy(alpha = 0.5f)),
                                shape = MaterialTheme.shapes.extraSmall
                            ) {
                                Text(
                                    text = "LIVE FFT",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = StudioColors.EmeraldActive,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                                )
                            }
                        }
                    }
                    Text(
                        text = if (!hasSpectrumPermission) {
                            "Tap 'Live FFT' to enable real-time music meters"
                        } else {
                            "Tap any frequency label below to customize Hz"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                SectionHelpButton(
                    topic = HelpTopic(
                        title = "10-Band Graphic Equalizer & Live FFT",
                        summary = "Adjusts volume across 10 frequency bands from deep sub-bass (31 Hz) to crisp air/treble (16 kHz).",
                        bullets = listOf(
                            "Live FFT Meters: Uses Android's Visualizer API to measure real-time energy in each of the 10 EQ frequency bands while music plays (never records microphone audio).",
                            "Zero EQ only resets the sliders temporarily—your saved presets and device defaults stay untouched."
                        )
                    )
                )
                Spacer(modifier = Modifier.width(4.dp))
                if (!hasSpectrumPermission) {
                    AssistChip(
                        onClick = onRequestSpectrumPermission,
                        label = { Text("Live FFT") }
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                }
                AssistChip(
                    onClick = onZeroEqSliders,
                    label = { Text("Zero EQ") },
                    leadingIcon = {
                        Icon(
                            Icons.Rounded.Refresh,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                bands.forEachIndexed { idx, band ->
                    Column(
                        modifier = Modifier.weight(1f),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = formatShortDb(band.gainDb),
                            style = MaterialTheme.typography.labelSmall,
                            color = if (enabled) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            textAlign = TextAlign.Center,
                            maxLines = 1
                        )

                        Spacer(modifier = Modifier.height(6.dp))

                        StudioVerticalEqSlider(
                            value = band.gainDb,
                            onValueChange = { newGain -> onBandGainChange(band.index, newGain) },
                            enabled = enabled,
                            isAudioPlaying = showLiveMeters,
                            activityLevel = spectrumLevels.getOrElse(idx) { 0f },
                            peakLevel = spectrumPeaks.getOrElse(idx) { 0f },
                            modifier = Modifier
                                .height(220.dp)
                                .fillMaxWidth()
                        )

                        Spacer(modifier = Modifier.height(6.dp))

                        Text(
                            text = formatHz(band.cutoffFrequencyHz),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            modifier = Modifier
                                .clickable { onBandLabelClick(band) }
                                .padding(vertical = 4.dp)
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DeviceDefaultsDialog(
    knownDevices: List<SavedDeviceDefault>,
    activeDeviceKey: String,
    presets: List<DspProfile>,
    onAssignDefault: (String, String) -> Unit,
    onRemoveDevice: (String) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Per-Device Default Profiles") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Each time you connect a device (USB-C, Bluetooth Car, Headphones, Speakers), Pixel Audio DSP automatically switches to its assigned default profile.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                if (knownDevices.isEmpty()) {
                    Text(
                        text = "No devices recorded yet. Connect any audio device to configure its default.",
                        style = MaterialTheme.typography.bodySmall
                    )
                } else {
                    knownDevices.forEach { device ->
                        val isCurrent = device.deviceKey == activeDeviceKey
                        Surface(
                            shape = MaterialTheme.shapes.medium,
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(10.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = device.displayName + if (isCurrent) " (Connected)" else "",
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
                                            onClick = { onRemoveDevice(device.deviceKey) },
                                            modifier = Modifier.size(28.dp)
                                        ) {
                                            Icon(
                                                Icons.Rounded.DeleteOutline,
                                                contentDescription = "Forget Device",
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
                                    presets.forEach { preset ->
                                        FilterChip(
                                            selected = preset.id == device.defaultProfileId,
                                            onClick = { onAssignDefault(device.deviceKey, preset.id) },
                                            label = { Text(preset.name, style = MaterialTheme.typography.labelSmall) }
                                        )
                                    }
                                }
                            }
                        }
                        HorizontalDivider()
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Done")
            }
        }
    )
}

@Composable
private fun SaveAsPresetDialog(
    initialName: String,
    deviceName: String,
    onDismiss: () -> Unit,
    onConfirm: (String, Boolean) -> Unit
) {
    var name by remember { mutableStateOf(initialName) }
    var setAsDefault by remember { mutableStateOf(true) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Save As New Profile") },
        text = {
            Column {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Profile Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { setAsDefault = !setAsDefault }
                ) {
                    Checkbox(
                        checked = setAsDefault,
                        onCheckedChange = { setAsDefault = it }
                    )
                    Text(
                        text = "Set as default for $deviceName",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(name, setAsDefault) },
                enabled = name.isNotBlank()
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

@Composable
private fun RenamePresetDialog(
    currentName: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var name by remember { mutableStateOf(currentName) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Rename Profile") },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("Profile Name") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(name) },
                enabled = name.isNotBlank()
            ) {
                Text("Rename")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

@Composable
private fun EditCutoffDialog(
    band: EqBandConfig,
    onDismiss: () -> Unit,
    onConfirm: (Float) -> Unit
) {
    var text by remember { mutableStateOf(band.cutoffFrequencyHz.toInt().toString()) }
    val parsed = text.toFloatOrNull()
    val valid = parsed != null && parsed in 20f..20000f

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Band ${band.index + 1} Cutoff Frequency") },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                label = { Text("Frequency (20 - 20000 Hz)") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                singleLine = true,
                isError = !valid,
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            TextButton(
                onClick = { parsed?.let(onConfirm) },
                enabled = valid
            ) {
                Text("Apply")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

private fun formatDb(value: Float): String {
    val sign = if (value > 0.05f) "+" else ""
    return String.format(Locale.US, "%s%.1f dB", sign, value)
}

private fun formatShortDb(value: Float): String {
    val sign = if (value > 0.05f) "+" else ""
    return String.format(Locale.US, "%s%.1f", sign, value)
}

private fun formatHz(hz: Float): String {
    return if (hz >= 1000f) {
        val k = hz / 1000f
        if (k % 1f == 0f) "${k.toInt()}k" else String.format(Locale.US, "%.1fk", k)
    } else {
        hz.toInt().toString()
    }
}
