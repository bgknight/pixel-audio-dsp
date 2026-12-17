package com.pixeldsp.audio.ui

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.rounded.ColorLens
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.pixeldsp.audio.ui.components.HelpInfoDialog
import com.pixeldsp.audio.ui.components.HelpTopic
import com.pixeldsp.audio.ui.screens.AdvancedPixelScreen
import com.pixeldsp.audio.ui.screens.MixerScreen
import com.pixeldsp.audio.ui.theme.PixelAudioDspTheme
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PixelDspApp(viewModel: MainViewModel = viewModel()) {
    val context = LocalContext.current
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val spectrumLevels by viewModel.spectrumLevels.collectAsStateWithLifecycle()
    val spectrumPeaks by viewModel.spectrumPeaks.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    var showQuickGuide by remember { mutableStateOf(false) }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
        viewModel.refreshPermissionsAndMonitors()
    }

    LaunchedEffect(Unit) {
        val needed = listOf(
            Manifest.permission.POST_NOTIFICATIONS,
            Manifest.permission.BLUETOOTH_CONNECT,
            Manifest.permission.RECORD_AUDIO
        ).filter { perm ->
            ContextCompat.checkSelfPermission(context, perm) != PackageManager.PERMISSION_GRANTED
        }
        if (needed.isNotEmpty()) {
            permissionLauncher.launch(needed.toTypedArray())
        }
    }

    LaunchedEffect(Unit) {
        viewModel.messages.collect { message ->
            snackbarHostState.showSnackbar(message)
        }
    }

    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            scope.launch {
                runCatching {
                    val json = viewModel.exportPresetsJson(includeBuiltIn = false)
                    context.contentResolver.openOutputStream(uri)?.use { stream ->
                        stream.write(json.toByteArray(Charsets.UTF_8))
                    }
                }.onSuccess {
                    snackbarHostState.showSnackbar("Exported presets to JSON")
                }.onFailure { err ->
                    snackbarHostState.showSnackbar("Export failed: ${err.message}")
                }
            }
        }
    }

    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val raw = runCatching {
                    context.contentResolver.openInputStream(uri)?.use { stream ->
                        stream.bufferedReader(Charsets.UTF_8).readText()
                    }.orEmpty()
                }.getOrDefault("")
                if (raw.isNotBlank()) {
                    viewModel.importPresetsJson(raw)
                } else {
                    snackbarHostState.showSnackbar("Selected file is empty")
                }
            }
        }
    }

    PixelAudioDspTheme(useSystemDynamic = state.useDynamicTheme) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = {
                        Text(if (selectedTab == 0) "Pixel Audio DSP" else "Advanced & Pixel Audio")
                    },
                    actions = {
                        IconButton(onClick = viewModel::toggleThemeMode) {
                            Icon(
                                imageVector = Icons.Rounded.ColorLens,
                                contentDescription = "Toggle Studio / System Theme"
                            )
                        }
                        IconButton(onClick = { showQuickGuide = true }) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.HelpOutline,
                                contentDescription = "Quick Guide"
                            )
                        }
                    }
                )
            },
            snackbarHost = { SnackbarHost(snackbarHostState) },
            bottomBar = {
                NavigationBar {
                    NavigationBarItem(
                        selected = selectedTab == 0,
                        onClick = { selectedTab = 0 },
                        icon = { Icon(Icons.Rounded.Equalizer, contentDescription = null) },
                        label = { Text("Mixer") }
                    )
                    NavigationBarItem(
                        selected = selectedTab == 1,
                        onClick = { selectedTab = 1 },
                        icon = { Icon(Icons.Rounded.Tune, contentDescription = null) },
                        label = { Text("Advanced / Pixel") }
                    )
                }
            }
        ) { innerPadding ->
            when (selectedTab) {
                0 -> MixerScreen(
                    state = state,
                    spectrumLevels = spectrumLevels,
                    spectrumPeaks = spectrumPeaks,
                    hasSpectrumPermission = viewModel.hasSpectrumPermission(),
                    onRequestSpectrumPermission = {
                        permissionLauncher.launch(arrayOf(Manifest.permission.RECORD_AUDIO))
                    },
                    onStartSpectrum = viewModel::startSpectrumAnalyzer,
                    onStopSpectrum = viewModel::stopSpectrumAnalyzer,
                    onToggleMaster = viewModel::setMasterEnabled,
                    onReconnectDsp = viewModel::rebindDspEngine,
                    onSelectPreset = viewModel::selectPreset,
                    onSetDeviceDefault = viewModel::setDefaultProfileForDevice,
                    onRemoveKnownDevice = viewModel::removeKnownDevice,
                    onSaveChangesToCurrent = viewModel::saveChangesToCurrentCustomProfile,
                    onSaveAsNewPreset = viewModel::saveAsNewCustomProfile,
                    onRenamePreset = viewModel::renameCustomProfile,
                    onDeletePreset = viewModel::deleteCustomProfile,
                    onRevertChanges = viewModel::revertUnsavedChanges,
                    onExportPresets = { exportLauncher.launch("pixel_dsp_presets.json") },
                    onImportPresets = { importLauncher.launch(arrayOf("application/json", "text/plain")) },
                    onPreAmpChange = viewModel::updatePreAmp,
                    onQuickBassBoostChange = viewModel::applyQuickBassBoost,
                    onEqGainChange = viewModel::updateEqBandGain,
                    onEqCutoffChange = viewModel::updateEqBandCutoff,
                    onZeroEqSliders = viewModel::zeroEqSliders,
                    modifier = Modifier.padding(innerPadding)
                )

                else -> AdvancedPixelScreen(
                    state = state,
                    onAttachmentModeChange = viewModel::setAttachmentMode,
                    onSetDeviceDefault = viewModel::setDefaultProfileForDevice,
                    onRemoveKnownDevice = viewModel::removeKnownDevice,
                    onBalanceChange = viewModel::updateChannelBalance,
                    onLimiterChange = viewModel::updateLimiter,
                    onMbcEnabledChange = viewModel::setMbcEnabled,
                    onMbcBandChange = viewModel::updateMbcBand,
                    onSelectUsbMixer = viewModel::selectUsbMixerOption,
                    onClearUsbMixer = viewModel::clearUsbMixerPreference,
                    onOpenBluetoothSettings = viewModel::openBluetoothSettings,
                    onOpenDeveloperOptions = viewModel::openDeveloperOptions,
                    onOpenSoundSettings = viewModel::openSystemSoundSettings,
                    onOpenAdaptiveSound = viewModel::openAdaptiveSoundSettings,
                    onOpenSpatialAudioSettings = viewModel::openSpatialAudioSettings,
                    onOpenAccessibilityAudio = viewModel::openAccessibilityAudioSettings,
                    modifier = Modifier.padding(innerPadding)
                )
            }
        }

        if (showQuickGuide) {
            HelpInfoDialog(
                topic = HelpTopic(
                    title = "Pixel Audio DSP — Quick Guide",
                    summary = "System-wide equalizer and sound processor for Android phones and Chromebooks.",
                    bullets = listOf(
                        "All Apps Mode (Default): Processes all audio automatically without needing per-app setup.",
                        "Per-Device Defaults: Every USB-C DAC, Bluetooth car stereo, or speaker you connect remembers its own default preset automatically.",
                        "Notification Shade Widget: Lets you Bypass/Enable DSP, cycle to the Next Preset without opening the app, or Stop the engine cleanly.",
                        "Look for the (?) icon on any card for plain-English explanations of each control."
                    )
                ),
                onDismiss = { showQuickGuide = false }
            )
        }
    }
}
