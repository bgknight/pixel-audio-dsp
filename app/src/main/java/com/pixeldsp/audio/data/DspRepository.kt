package com.pixeldsp.audio.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.pixeldsp.audio.model.AttachmentMode
import com.pixeldsp.audio.model.BuiltInPresets
import com.pixeldsp.audio.model.ConnectedAudioDevice
import com.pixeldsp.audio.model.DEFAULT_EQ_FREQUENCIES_HZ
import com.pixeldsp.audio.model.DspProfile
import com.pixeldsp.audio.model.EqBandConfig
import com.pixeldsp.audio.model.LimiterConfig
import com.pixeldsp.audio.model.MbcBandConfig
import com.pixeldsp.audio.model.PresetExportBundle
import com.pixeldsp.audio.model.SavedDeviceDefault
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.UUID

private val Context.dspDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "pixel_audio_dsp_prefs"
)

class DspRepository(private val context: Context) {

    private val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    val masterEnabled: Flow<Boolean> = context.dspDataStore.data.map { prefs ->
        prefs[KEY_MASTER_ENABLED] ?: true
    }

    val attachmentMode: Flow<AttachmentMode> = context.dspDataStore.data.map { prefs ->
        val raw = prefs[KEY_ATTACHMENT_MODE]
        runCatching {
            if (raw != null) AttachmentMode.valueOf(raw) else AttachmentMode.GLOBAL_MIX
        }.getOrDefault(AttachmentMode.GLOBAL_MIX)
    }

    val useDynamicTheme: Flow<Boolean> = context.dspDataStore.data.map { prefs ->
        prefs[KEY_USE_DYNAMIC_THEME] ?: false
    }

    val customProfiles: Flow<List<DspProfile>> = context.dspDataStore.data.map { prefs ->
        decodeCustomProfiles(prefs[KEY_CUSTOM_PROFILES]).map(::sanitizeProfile)
    }

    val deviceProfileMap: Flow<Map<String, String>> = context.dspDataStore.data.map { prefs ->
        decodeDeviceMap(prefs[KEY_DEVICE_PROFILE_MAP])
    }

    val knownDevices: Flow<List<SavedDeviceDefault>> = context.dspDataStore.data.map { prefs ->
        decodeKnownDevices(prefs[KEY_KNOWN_DEVICES])
    }

    suspend fun setMasterEnabled(enabled: Boolean) {
        context.dspDataStore.edit { prefs ->
            prefs[KEY_MASTER_ENABLED] = enabled
        }
    }

    suspend fun setAttachmentMode(mode: AttachmentMode) {
        context.dspDataStore.edit { prefs ->
            prefs[KEY_ATTACHMENT_MODE] = mode.name
        }
    }

    suspend fun setUseDynamicTheme(useDynamic: Boolean) {
        context.dspDataStore.edit { prefs ->
            prefs[KEY_USE_DYNAMIC_THEME] = useDynamic
        }
    }

    suspend fun rememberDevice(device: ConnectedAudioDevice) {
        context.dspDataStore.edit { prefs ->
            val known = decodeKnownDevices(prefs[KEY_KNOWN_DEVICES]).toMutableList()
            val deviceMap = decodeDeviceMap(prefs[KEY_DEVICE_PROFILE_MAP]).toMutableMap()
            val mappedProfileId = deviceMap[device.deviceKey] ?: BuiltInPresets.flat.id
            val idx = known.indexOfFirst { it.deviceKey == device.deviceKey }
            if (idx >= 0) {
                val existing = known[idx]
                known[idx] = existing.copy(
                    displayName = device.displayName,
                    categoryName = device.category.label
                )
            } else {
                known.add(
                    SavedDeviceDefault(
                        deviceKey = device.deviceKey,
                        displayName = device.displayName,
                        categoryName = device.category.label,
                        defaultProfileId = mappedProfileId
                    )
                )
            }
            prefs[KEY_KNOWN_DEVICES] = json.encodeToString(known)
        }
    }

    suspend fun setProfileForDevice(
        deviceKey: String,
        profileId: String,
        device: ConnectedAudioDevice? = null
    ) {
        context.dspDataStore.edit { prefs ->
            val current = decodeDeviceMap(prefs[KEY_DEVICE_PROFILE_MAP]).toMutableMap()
            current[deviceKey] = profileId
            prefs[KEY_DEVICE_PROFILE_MAP] = json.encodeToString(current)

            val known = decodeKnownDevices(prefs[KEY_KNOWN_DEVICES]).toMutableList()
            val idx = known.indexOfFirst { it.deviceKey == deviceKey }
            if (idx >= 0) {
                known[idx] = known[idx].copy(
                    displayName = device?.displayName ?: known[idx].displayName,
                    categoryName = device?.category?.label ?: known[idx].categoryName,
                    defaultProfileId = profileId
                )
            } else {
                known.add(
                    SavedDeviceDefault(
                        deviceKey = deviceKey,
                        displayName = device?.displayName ?: deviceKey.substringAfter(':'),
                        categoryName = device?.category?.label ?: "Audio Output",
                        defaultProfileId = profileId
                    )
                )
            }
            prefs[KEY_KNOWN_DEVICES] = json.encodeToString(known)
        }
    }

    suspend fun removeKnownDevice(deviceKey: String) {
        context.dspDataStore.edit { prefs ->
            val known = decodeKnownDevices(prefs[KEY_KNOWN_DEVICES])
                .filterNot { it.deviceKey == deviceKey }
            prefs[KEY_KNOWN_DEVICES] = json.encodeToString(known)

            val map = decodeDeviceMap(prefs[KEY_DEVICE_PROFILE_MAP]).toMutableMap()
            map.remove(deviceKey)
            prefs[KEY_DEVICE_PROFILE_MAP] = json.encodeToString(map)
        }
    }

    suspend fun getProfileForDevice(deviceKey: String): DspProfile {
        val prefs = context.dspDataStore.data.first()
        val deviceMap = decodeDeviceMap(prefs[KEY_DEVICE_PROFILE_MAP])
        val known = decodeKnownDevices(prefs[KEY_KNOWN_DEVICES])
        val profileId = deviceMap[deviceKey]
            ?: known.firstOrNull { it.deviceKey == deviceKey }?.defaultProfileId
            ?: return BuiltInPresets.flat
        val custom = decodeCustomProfiles(prefs[KEY_CUSTOM_PROFILES]).map(::sanitizeProfile)
        return BuiltInPresets.byId(profileId)
            ?: custom.firstOrNull { it.id == profileId }
            ?: BuiltInPresets.flat
    }

    /**
     * Always creates a brand-new custom profile with a unique ID. Never overwrites existing profiles.
     */
    suspend fun createCustomProfile(
        name: String,
        baseProfile: DspProfile,
        assignToDeviceKey: String? = null,
        assignToDevice: ConnectedAudioDevice? = null
    ): Result<DspProfile> = runCatching {
        val cleanName = name.trim()
        require(cleanName.isNotEmpty()) { "Profile name cannot be blank" }

        val newProfile = sanitizeProfile(
            baseProfile.copy(
                id = "custom_${UUID.randomUUID().toString().take(8)}",
                name = cleanName,
                isBuiltIn = false
            )
        )

        context.dspDataStore.edit { prefs ->
            val list = decodeCustomProfiles(prefs[KEY_CUSTOM_PROFILES]).toMutableList()
            list.add(newProfile)
            prefs[KEY_CUSTOM_PROFILES] = json.encodeToString(list)

            val targetKey = assignToDevice?.deviceKey ?: assignToDeviceKey
            if (targetKey != null) {
                val map = decodeDeviceMap(prefs[KEY_DEVICE_PROFILE_MAP]).toMutableMap()
                map[targetKey] = newProfile.id
                prefs[KEY_DEVICE_PROFILE_MAP] = json.encodeToString(map)

                val known = decodeKnownDevices(prefs[KEY_KNOWN_DEVICES]).toMutableList()
                val kIdx = known.indexOfFirst { it.deviceKey == targetKey }
                if (kIdx >= 0) {
                    known[kIdx] = known[kIdx].copy(defaultProfileId = newProfile.id)
                } else {
                    known.add(
                        SavedDeviceDefault(
                            deviceKey = targetKey,
                            displayName = assignToDevice?.displayName ?: targetKey.substringAfter(':'),
                            categoryName = assignToDevice?.category?.label ?: "Audio Output",
                            defaultProfileId = newProfile.id
                        )
                    )
                }
                prefs[KEY_KNOWN_DEVICES] = json.encodeToString(known)
            }
        }
        newProfile
    }

    /**
     * Updates an existing custom profile by exact ID. Refuses built-in or missing profiles.
     */
    suspend fun updateCustomProfile(profile: DspProfile): Result<DspProfile> = runCatching {
        require(!profile.isBuiltIn) { "Built-in presets cannot be overwritten; use Save As New" }
        val cleanName = profile.name.trim()
        require(cleanName.isNotEmpty()) { "Profile name cannot be blank" }

        val sanitized = sanitizeProfile(profile.copy(name = cleanName, isBuiltIn = false))
        context.dspDataStore.edit { prefs ->
            val list = decodeCustomProfiles(prefs[KEY_CUSTOM_PROFILES]).toMutableList()
            val idx = list.indexOfFirst { it.id == sanitized.id }
            require(idx >= 0) { "Custom profile not found" }
            list[idx] = sanitized
            prefs[KEY_CUSTOM_PROFILES] = json.encodeToString(list)
        }
        sanitized
    }

    suspend fun renameCustomProfile(profileId: String, newName: String): Result<DspProfile> = runCatching {
        val cleanName = newName.trim()
        require(cleanName.isNotEmpty()) { "Profile name cannot be blank" }

        var renamed: DspProfile? = null
        context.dspDataStore.edit { prefs ->
            val list = decodeCustomProfiles(prefs[KEY_CUSTOM_PROFILES]).toMutableList()
            val idx = list.indexOfFirst { it.id == profileId }
            require(idx >= 0) { "Custom profile not found" }
            val updated = sanitizeProfile(list[idx].copy(name = cleanName, isBuiltIn = false))
            list[idx] = updated
            renamed = updated
            prefs[KEY_CUSTOM_PROFILES] = json.encodeToString(list)
        }
        renamed ?: error("Custom profile not found")
    }

    suspend fun deleteCustomProfile(profileId: String) {
        context.dspDataStore.edit { prefs ->
            val list = decodeCustomProfiles(prefs[KEY_CUSTOM_PROFILES])
                .filterNot { it.id == profileId }
            prefs[KEY_CUSTOM_PROFILES] = json.encodeToString(list)

            val map = decodeDeviceMap(prefs[KEY_DEVICE_PROFILE_MAP]).toMutableMap()
            val keysToRemove = map.filterValues { it == profileId }.keys
            keysToRemove.forEach { map.remove(it) }
            prefs[KEY_DEVICE_PROFILE_MAP] = json.encodeToString(map)

            val known = decodeKnownDevices(prefs[KEY_KNOWN_DEVICES]).map { item ->
                if (item.defaultProfileId == profileId) {
                    item.copy(defaultProfileId = BuiltInPresets.flat.id)
                } else {
                    item
                }
            }
            prefs[KEY_KNOWN_DEVICES] = json.encodeToString(known)
        }
    }

    suspend fun exportPresetsToJson(includeBuiltIn: Boolean = false): String {
        val custom = customProfiles.first()
        val profiles = if (includeBuiltIn) BuiltInPresets.all + custom else custom
        val bundle = PresetExportBundle(
            schemaVersion = 1,
            exportedAtEpochMs = System.currentTimeMillis(),
            profiles = profiles
        )
        return json.encodeToString(bundle)
    }

    suspend fun importPresetsFromJson(rawJson: String): Result<Int> = runCatching {
        val trimmed = rawJson.trim()
        val importedProfiles: List<DspProfile> = if (trimmed.startsWith("[")) {
            json.decodeFromString<List<DspProfile>>(trimmed)
        } else {
            json.decodeFromString<PresetExportBundle>(trimmed).profiles
        }

        if (importedProfiles.isEmpty()) {
            return@runCatching 0
        }

        var importedCount = 0
        context.dspDataStore.edit { prefs ->
            val current = decodeCustomProfiles(prefs[KEY_CUSTOM_PROFILES]).toMutableList()
            importedProfiles.forEach { incoming ->
                val cleanName = incoming.name.trim().ifBlank { "Imported Preset" }
                val sanitized = sanitizeProfile(
                    incoming.copy(
                        id = if (incoming.id.isBlank() || incoming.isBuiltIn) {
                            "custom_${UUID.randomUUID().toString().take(8)}"
                        } else {
                            incoming.id
                        },
                        name = cleanName,
                        isBuiltIn = false
                    )
                )
                val idx = current.indexOfFirst { it.id == sanitized.id }
                if (idx >= 0) {
                    current[idx] = sanitized
                } else {
                    current.add(sanitized)
                }
                importedCount++
            }
            prefs[KEY_CUSTOM_PROFILES] = json.encodeToString(current)
        }
        importedCount
    }

    private fun sanitizeProfile(profile: DspProfile): DspProfile {
        fun Float.safeIn(min: Float, max: Float, fallback: Float): Float {
            return if (isFinite()) coerceIn(min, max) else fallback
        }

        val normalizedEq = (0 until 10).map { idx ->
            val existing = profile.eqBands.firstOrNull { it.index == idx }
                ?: profile.eqBands.getOrNull(idx)
            val defaultFreq = DEFAULT_EQ_FREQUENCIES_HZ[idx]
            EqBandConfig(
                index = idx,
                cutoffFrequencyHz = existing?.cutoffFrequencyHz?.safeIn(20f, 20000f, defaultFreq) ?: defaultFreq,
                gainDb = existing?.gainDb?.safeIn(-15f, 15f, 0f) ?: 0f
            )
        }

        val defaultMbc = BuiltInPresets.defaultMbcBands(enabled = profile.mbcEnabled)
        val normalizedMbc = (0 until 4).map { idx ->
            val fallback = defaultMbc[idx]
            val existing = profile.mbcBands.firstOrNull { it.index == idx }
                ?: profile.mbcBands.getOrNull(idx)
            if (existing == null) {
                fallback
            } else {
                MbcBandConfig(
                    index = idx,
                    label = existing.label.ifBlank { fallback.label },
                    cutoffFrequencyHz = existing.cutoffFrequencyHz.safeIn(40f, 22000f, fallback.cutoffFrequencyHz),
                    enabled = existing.enabled,
                    thresholdDb = existing.thresholdDb.safeIn(-60f, 0f, fallback.thresholdDb),
                    ratio = existing.ratio.safeIn(1f, 20f, fallback.ratio),
                    attackTimeMs = existing.attackTimeMs.safeIn(0.5f, 200f, fallback.attackTimeMs),
                    releaseTimeMs = existing.releaseTimeMs.safeIn(5f, 1000f, fallback.releaseTimeMs),
                    kneeWidthDb = existing.kneeWidthDb.safeIn(0f, 24f, fallback.kneeWidthDb),
                    noiseGateThresholdDb = existing.noiseGateThresholdDb.safeIn(-96f, 0f, fallback.noiseGateThresholdDb),
                    expanderRatio = existing.expanderRatio.safeIn(1f, 10f, fallback.expanderRatio),
                    preGainDb = existing.preGainDb.safeIn(-15f, 15f, fallback.preGainDb),
                    postGainDb = existing.postGainDb.safeIn(-15f, 15f, fallback.postGainDb)
                )
            }
        }

        val lim = profile.limiter
        val normalizedLimiter = LimiterConfig(
            enabled = lim.enabled,
            thresholdDb = lim.thresholdDb.safeIn(-30f, 0f, -1f),
            ratio = lim.ratio.safeIn(1f, 30f, 10f),
            attackTimeMs = lim.attackTimeMs.safeIn(0.1f, 100f, 2f),
            releaseTimeMs = lim.releaseTimeMs.safeIn(5f, 1000f, 60f),
            postGainDb = lim.postGainDb.safeIn(-12f, 12f, 0f)
        )

        return profile.copy(
            name = profile.name.trim().ifBlank { "Custom Profile" },
            preAmpDb = profile.preAmpDb.safeIn(-15f, 15f, 0f),
            channelBalance = profile.channelBalance.safeIn(-1f, 1f, 0f),
            eqBands = normalizedEq,
            mbcBands = normalizedMbc,
            limiter = normalizedLimiter
        )
    }

    private fun decodeCustomProfiles(raw: String?): List<DspProfile> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching { json.decodeFromString<List<DspProfile>>(raw) }
            .getOrDefault(emptyList())
    }

    private fun decodeDeviceMap(raw: String?): Map<String, String> {
        if (raw.isNullOrBlank()) return emptyMap()
        return runCatching { json.decodeFromString<Map<String, String>>(raw) }
            .getOrDefault(emptyMap())
    }

    private fun decodeKnownDevices(raw: String?): List<SavedDeviceDefault> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching { json.decodeFromString<List<SavedDeviceDefault>>(raw) }
            .getOrDefault(emptyList())
    }

    companion object {
        private val KEY_MASTER_ENABLED = booleanPreferencesKey("master_enabled")
        private val KEY_ATTACHMENT_MODE = stringPreferencesKey("attachment_mode")
        private val KEY_USE_DYNAMIC_THEME = booleanPreferencesKey("use_dynamic_theme")
        private val KEY_CUSTOM_PROFILES = stringPreferencesKey("custom_profiles_json")
        private val KEY_DEVICE_PROFILE_MAP = stringPreferencesKey("device_profile_map_json")
        private val KEY_KNOWN_DEVICES = stringPreferencesKey("known_devices_json")
    }
}
