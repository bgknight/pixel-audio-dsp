package com.pixeldsp.audio.model

object BuiltInPresets {

    fun defaultMbcBands(
        enabled: Boolean = false,
        subThreshold: Float = -18f,
        subRatio: Float = 2.0f,
        subPostGain: Float = 0f,
        lowMidThreshold: Float = -18f,
        lowMidRatio: Float = 2.0f,
        lowMidPostGain: Float = 0f,
        highMidThreshold: Float = -18f,
        highMidRatio: Float = 2.0f,
        highMidPostGain: Float = 0f,
        trebleThreshold: Float = -18f,
        trebleRatio: Float = 2.0f,
        treblePostGain: Float = 0f
    ): List<MbcBandConfig> = listOf(
        MbcBandConfig(
            index = 0,
            label = "Sub / Bass",
            cutoffFrequencyHz = 120f,
            enabled = enabled,
            thresholdDb = subThreshold,
            ratio = subRatio,
            attackTimeMs = 15f,
            releaseTimeMs = 140f,
            postGainDb = subPostGain
        ),
        MbcBandConfig(
            index = 1,
            label = "Low-Mid",
            cutoffFrequencyHz = 500f,
            enabled = enabled,
            thresholdDb = lowMidThreshold,
            ratio = lowMidRatio,
            attackTimeMs = 10f,
            releaseTimeMs = 110f,
            postGainDb = lowMidPostGain
        ),
        MbcBandConfig(
            index = 2,
            label = "High-Mid",
            cutoffFrequencyHz = 2500f,
            enabled = enabled,
            thresholdDb = highMidThreshold,
            ratio = highMidRatio,
            attackTimeMs = 6f,
            releaseTimeMs = 90f,
            postGainDb = highMidPostGain
        ),
        MbcBandConfig(
            index = 3,
            label = "Treble",
            cutoffFrequencyHz = 20000f,
            enabled = enabled,
            thresholdDb = trebleThreshold,
            ratio = trebleRatio,
            attackTimeMs = 4f,
            releaseTimeMs = 75f,
            postGainDb = treblePostGain
        )
    )

    private fun eqBands(gainsDb: List<Float>): List<EqBandConfig> {
        return DEFAULT_EQ_FREQUENCIES_HZ.mapIndexed { index, freq ->
            EqBandConfig(
                index = index,
                cutoffFrequencyHz = freq,
                gainDb = gainsDb.getOrElse(index) { 0f }
            )
        }
    }

    val flat = DspProfile(
        id = "builtin_flat",
        name = "Flat / Reference",
        isBuiltIn = true,
        preAmpDb = 0f,
        channelBalance = 0f,
        preEqEnabled = true,
        eqBands = eqBands(listOf(0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f)),
        mbcEnabled = false,
        mbcBands = defaultMbcBands(enabled = false),
        limiter = LimiterConfig(
            enabled = true,
            thresholdDb = -0.5f,
            ratio = 10f,
            attackTimeMs = 2f,
            releaseTimeMs = 60f,
            postGainDb = 0f
        )
    )

    val bassBoost = DspProfile(
        id = "builtin_bass_boost",
        name = "Bass Boost",
        isBuiltIn = true,
        preAmpDb = -4.5f, // Headroom compensation to prevent clipping
        channelBalance = 0f,
        preEqEnabled = true,
        eqBands = eqBands(listOf(5.5f, 6.0f, 4.0f, 1.5f, 0f, 0f, 0.5f, 1.0f, 1.0f, 0.5f)),
        mbcEnabled = false,
        mbcBands = defaultMbcBands(enabled = false),
        limiter = LimiterConfig(
            enabled = true,
            thresholdDb = -1.0f,
            ratio = 12f,
            attackTimeMs = 1.5f,
            releaseTimeMs = 70f,
            postGainDb = 0f
        )
    )

    val vocalPodcast = DspProfile(
        id = "builtin_vocal_podcast",
        name = "Vocal / Podcast",
        isBuiltIn = true,
        preAmpDb = 0f,
        channelBalance = 0f,
        preEqEnabled = true,
        eqBands = eqBands(listOf(-4.5f, -3.0f, -1.0f, 0.5f, 1.5f, 3.0f, 3.5f, 2.5f, 1.0f, -0.5f)),
        mbcEnabled = false,
        mbcBands = defaultMbcBands(enabled = false),
        limiter = LimiterConfig(
            enabled = true,
            thresholdDb = -1.5f,
            ratio = 8f,
            attackTimeMs = 3f,
            releaseTimeMs = 80f,
            postGainDb = 0f
        )
    )

    val lateNight = DspProfile(
        id = "builtin_late_night",
        name = "Late Night",
        isBuiltIn = true,
        preAmpDb = 2.0f,
        channelBalance = 0f,
        preEqEnabled = true,
        eqBands = eqBands(listOf(-3.0f, -1.5f, 0f, 0.5f, 1.5f, 2.5f, 2.5f, 1.5f, 0.5f, -1.0f)),
        mbcEnabled = true,
        mbcBands = defaultMbcBands(
            enabled = true,
            subThreshold = -24f,
            subRatio = 4.0f,
            subPostGain = 1.5f,
            lowMidThreshold = -22f,
            lowMidRatio = 3.2f,
            lowMidPostGain = 2.5f,
            highMidThreshold = -22f,
            highMidRatio = 3.0f,
            highMidPostGain = 3.0f,
            trebleThreshold = -24f,
            trebleRatio = 3.5f,
            treblePostGain = 2.0f
        ),
        limiter = LimiterConfig(
            enabled = true,
            thresholdDb = -2.5f,
            ratio = 16f,
            attackTimeMs = 1.0f,
            releaseTimeMs = 90f,
            postGainDb = 0f
        )
    )

    val trebleDetail = DspProfile(
        id = "builtin_treble_detail",
        name = "Treble / Detail",
        isBuiltIn = true,
        preAmpDb = -2.0f,
        channelBalance = 0f,
        preEqEnabled = true,
        eqBands = eqBands(listOf(0f, 0f, 0f, 0f, 0f, 0.5f, 1.5f, 3.0f, 4.0f, 3.5f)),
        mbcEnabled = false,
        mbcBands = defaultMbcBands(enabled = false),
        limiter = LimiterConfig(
            enabled = true,
            thresholdDb = -1.0f,
            ratio = 10f,
            attackTimeMs = 1.5f,
            releaseTimeMs = 60f,
            postGainDb = 0f
        )
    )

    val vShape = DspProfile(
        id = "builtin_v_shape",
        name = "V-Shape (Fun)",
        isBuiltIn = true,
        preAmpDb = -3.5f,
        channelBalance = 0f,
        preEqEnabled = true,
        eqBands = eqBands(listOf(4.5f, 4.0f, 2.0f, 0f, -1.5f, -1.5f, 0.5f, 2.5f, 3.5f, 3.0f)),
        mbcEnabled = false,
        mbcBands = defaultMbcBands(enabled = false),
        limiter = LimiterConfig(
            enabled = true,
            thresholdDb = -1.0f,
            ratio = 12f,
            attackTimeMs = 1.5f,
            releaseTimeMs = 65f,
            postGainDb = 0f
        )
    )

    val all: List<DspProfile> = listOf(
        flat,
        bassBoost,
        vocalPodcast,
        lateNight,
        trebleDetail,
        vShape
    )

    fun byId(id: String): DspProfile? = all.firstOrNull { it.id == id }
}
