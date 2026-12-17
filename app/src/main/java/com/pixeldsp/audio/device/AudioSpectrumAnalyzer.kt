package com.pixeldsp.audio.device

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.audiofx.Visualizer
import android.util.Log
import androidx.core.content.ContextCompat
import com.pixeldsp.audio.model.DEFAULT_EQ_FREQUENCIES_HZ
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.hypot
import kotlin.math.log10
import kotlin.math.sqrt

/**
 * Real-time 10-band FFT spectrum analyzer backed by [android.media.audiofx.Visualizer].
 * Uses [Visualizer.SCALING_MODE_AS_PLAYED] so bar levels track actual playback volume,
 * applies perceptual pink-spectrum tilt compensation so 31 Hz – 16 kHz balance naturally,
 * and reflects the active EQ/Pre-Amp curve when audio is present.
 */
class AudioSpectrumAnalyzer(private val context: Context) {

    private var visualizer: Visualizer? = null

    @Volatile
    private var bandFrequenciesHz: List<Float> = DEFAULT_EQ_FREQUENCIES_HZ

    @Volatile
    private var bandGainsDb: List<Float> = List(10) { 0f }

    @Volatile
    private var preAmpDb: Float = 0f

    private val smoothedLevels = FloatArray(10)
    private val smoothedPeaks = FloatArray(10)

    private val _bandLevels = MutableStateFlow(List(10) { 0f })
    val bandLevels: StateFlow<List<Float>> = _bandLevels.asStateFlow()

    private val _peakLevels = MutableStateFlow(List(10) { 0f })
    val peakLevels: StateFlow<List<Float>> = _peakLevels.asStateFlow()

    private val _isCapturing = MutableStateFlow(false)
    val isCapturing: StateFlow<Boolean> = _isCapturing.asStateFlow()

    fun hasPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun updateEqState(
        frequenciesHz: List<Float>,
        gainsDb: List<Float>,
        preAmpDb: Float
    ) {
        if (frequenciesHz.size == 10) {
            bandFrequenciesHz = frequenciesHz
        }
        if (gainsDb.size == 10) {
            bandGainsDb = gainsDb
        }
        this.preAmpDb = preAmpDb
    }

    fun start(
        frequenciesHz: List<Float> = bandFrequenciesHz,
        gainsDb: List<Float> = bandGainsDb,
        preAmpDb: Float = this.preAmpDb
    ) {
        updateEqState(frequenciesHz, gainsDb, preAmpDb)
        if (!hasPermission()) {
            _isCapturing.value = false
            return
        }
        if (visualizer != null) return

        runCatching {
            val captureSize = Visualizer.getCaptureSizeRange()[1].coerceIn(256, 1024)
            val rate = (Visualizer.getMaxCaptureRate() / 2).coerceAtLeast(10000)

            val vis = Visualizer(0).apply {
                this.captureSize = captureSize
                // AS_PLAYED tracks actual playback volume (quiet = low, loud = high, silence = 0)
                scalingMode = Visualizer.SCALING_MODE_AS_PLAYED
                setDataCaptureListener(
                    object : Visualizer.OnDataCaptureListener {
                        override fun onWaveFormDataCapture(
                            visualizer: Visualizer?,
                            waveform: ByteArray?,
                            samplingRate: Int
                        ) = Unit

                        override fun onFftDataCapture(
                            visualizer: Visualizer?,
                            fft: ByteArray?,
                            samplingRate: Int
                        ) {
                            if (fft != null && fft.size >= 4) {
                                processFft(fft, samplingRate)
                            }
                        }
                    },
                    rate,
                    false,
                    true
                )
                enabled = true
            }
            visualizer = vis
            _isCapturing.value = true
        }.onFailure { t ->
            Log.w(TAG, "Unable to start Visualizer(0) for spectrum analysis", t)
            stop()
        }
    }

    fun stop() {
        runCatching {
            visualizer?.enabled = false
            visualizer?.release()
        }
        visualizer = null
        _isCapturing.value = false
        smoothedLevels.fill(0f)
        smoothedPeaks.fill(0f)
        _bandLevels.value = List(10) { 0f }
        _peakLevels.value = List(10) { 0f }
    }

    private fun processFft(fft: ByteArray, samplingRateMilliHz: Int) {
        val sampleRateHz = (samplingRateMilliHz / 1000.0).coerceAtLeast(8000.0)
        val n = fft.size
        val numBins = n / 2
        val freqs = bandFrequenciesHz
        val gains = bandGainsDb
        val preAmp = preAmpDb

        val nextLevels = FloatArray(10)
        val nextPeaks = FloatArray(10)

        for (band in 0 until 10) {
            val centerHz = freqs[band].toDouble().coerceIn(20.0, sampleRateHz / 2.0 - 1.0)
            val lowHz = if (band == 0) 20.0 else sqrt(freqs[band - 1].toDouble() * centerHz)
            val highHz = if (band == 9) (sampleRateHz / 2.0) else sqrt(centerHz * freqs[band + 1].toDouble())

            val startBin = ((lowHz * n) / sampleRateHz).toInt().coerceIn(1, numBins - 1)
            val endBin = ((highHz * n) / sampleRateHz).toInt().coerceIn(startBin, numBins - 1)

            var maxMag = 0.0
            var sumSq = 0.0
            var count = 0
            for (k in startBin..endBin) {
                val re = fft[2 * k].toDouble()
                val im = fft[2 * k + 1].toDouble()
                val mag = hypot(re, im)
                if (mag > maxMag) maxMag = mag
                sumSq += mag * mag
                count++
            }

            val rms = if (count > 0) sqrt(sumSq / count) else 0.0
            val blended = rms * 0.70 + maxMag * 0.30

            val target = if (blended < 0.75) {
                0f
            } else {
                // Convert magnitude (0..128) to dBFS
                val rawDb = 20.0 * log10(blended / 128.0)
                // Pink-spectrum perceptual tilt: -6.0 dB at 31 Hz rising +2.2 dB/band to +13.8 dB at 16 kHz
                val tiltDb = -6.0 + (band * 2.2)
                // Reflect active EQ & Pre-Amp curve proportionally while audio is playing
                val eqOffsetDb = gains[band] * 0.65 + preAmp * 0.45
                val displayDb = rawDb + tiltDb + eqOffsetDb
                // Map -52 dB .. -4 dB -> 0f .. 1f
                ((displayDb + 52.0) / 48.0).toFloat().coerceIn(0f, 1f)
            }

            val prev = smoothedLevels[band]
            val smoothed = if (target > prev) {
                prev + (target - prev) * 0.55f
            } else {
                prev * 0.80f
            }
            smoothedLevels[band] = if (smoothed < 0.015f) 0f else smoothed
            nextLevels[band] = smoothedLevels[band]

            val prevPeak = smoothedPeaks[band]
            val nextPeak = if (smoothedLevels[band] >= prevPeak) {
                smoothedLevels[band]
            } else {
                (prevPeak - 0.022f).coerceAtLeast(0f)
            }
            smoothedPeaks[band] = nextPeak
            nextPeaks[band] = nextPeak
        }

        _bandLevels.value = nextLevels.toList()
        _peakLevels.value = nextPeaks.toList()
    }

    companion object {
        private const val TAG = "AudioSpectrumAnalyzer"
    }
}
