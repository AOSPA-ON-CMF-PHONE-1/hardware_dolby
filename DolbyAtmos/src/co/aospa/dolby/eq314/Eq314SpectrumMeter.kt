/*
 * Copyright (C) 2026 Paranoid Android
 *
 * SPDX-License-Identifier: Apache-2.0
 */

package co.aospa.dolby.eq314

import android.media.audiofx.Visualizer
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min

/**
 * Real-time Android Visualizer API spectrum & dynamics telemetry engine for Equalizer 314 Studio.
 * Captures global output session 0 FFT and waveform data at ~20 Hz while the Studio/Dynamics
 * screen is visible, computing:
 * - 48 log-spaced FFT spectrum bars (20 Hz .. 20 kHz) with smooth peak-hold decay
 * - Input Peak, RMS, and ITU-R BS.1770-inspired loudness estimate (dBFS / LUFS)
 * - Per-band MBC input energy & real-time Gain Reduction (dB)
 * - Scrolling Limiter input/output waveform history & live ceiling Gain Reduction (dB)
 */
class Eq314SpectrumMeter(
    private val stateProvider: () -> Eq314State,
) {
    private val _telemetry = MutableStateFlow(Eq314LiveTelemetry())
    val telemetry: StateFlow<Eq314LiveTelemetry> = _telemetry.asStateFlow()

    private var visualizer: Visualizer? = null
    private val smoothBars = FloatArray(BAR_COUNT)
    private val limiterInRing = FloatArray(HISTORY_LEN) { -40f }
    private val limiterOutRing = FloatArray(HISTORY_LEN) { -40f }
    private var ringCursor = 0
    private var lastWavePeakDb = -60f
    private var lastWaveRmsDb = -60f

    @Synchronized
    fun start() {
        if (visualizer != null) return
        runCatching {
            val v = Visualizer(0)
            v.enabled = false
            val range = Visualizer.getCaptureSizeRange()
            val captureSize = 1024.coerceIn(range[0], range[1])
            v.captureSize = captureSize
            v.scalingMode = Visualizer.SCALING_MODE_NORMALIZED
            val rate = min(Visualizer.getMaxCaptureRate(), 20_000) // ~20 Hz
            v.setDataCaptureListener(
                object : Visualizer.OnDataCaptureListener {
                    override fun onWaveFormDataCapture(
                        visualizer: Visualizer?,
                        waveform: ByteArray?,
                        samplingRate: Int,
                    ) {
                        if (waveform != null && waveform.isNotEmpty()) {
                            processWaveform(waveform)
                        }
                    }

                    override fun onFftDataCapture(
                        visualizer: Visualizer?,
                        fft: ByteArray?,
                        samplingRate: Int,
                    ) {
                        if (fft != null && fft.size >= 4) {
                            processFft(fft, samplingRate / 1000.0)
                        }
                    }
                },
                rate,
                /* waveform = */ true,
                /* fft = */ true,
            )
            v.enabled = true
            visualizer = v
            _telemetry.value = _telemetry.value.copy(visualizerActive = true)
        }.onFailure { err ->
            Log.w(TAG, "Visualizer session 0 unavailable: ${err.message}")
            stop()
        }
    }

    @Synchronized
    fun stop() {
        visualizer?.let { v ->
            runCatching { v.enabled = false }
            runCatching { v.release() }
        }
        visualizer = null
        smoothBars.fill(0f)
        _telemetry.value = Eq314LiveTelemetry(visualizerActive = false)
    }

    private fun processWaveform(waveform: ByteArray) {
        var peak = 0f
        var sumSq = 0.0
        for (b in waveform) {
            val sample = ((b.toInt() and 0xFF) - 128) / 128f
            val a = abs(sample)
            if (a > peak) peak = a
            sumSq += sample * sample
        }
        val rms = kotlin.math.sqrt(sumSq / waveform.size).toFloat()
        lastWavePeakDb = (20.0 * log10(max(1e-4, peak.toDouble()))).toFloat().coerceIn(-60f, 0f)
        lastWaveRmsDb = (20.0 * log10(max(1e-4, rms.toDouble()))).toFloat().coerceIn(-60f, 0f)
    }

    private fun processFft(fft: ByteArray, sampleRateHz: Double) {
        val sr = if (sampleRateHz in 8000.0..192000.0) sampleRateHz else 48000.0
        val nBins = fft.size / 2
        if (nBins < 4) return
        val binHz = (sr / 2.0) / nBins

        val magnitudesDb = FloatArray(nBins)
        magnitudesDb[0] = (20.0 * log10(max(1e-4, abs(fft[0].toInt()) / 128.0))).toFloat()
        for (k in 1 until nBins) {
            val re = fft[2 * k].toDouble() / 128.0
            val im = fft[2 * k + 1].toDouble() / 128.0
            val mag = hypot(re, im)
            magnitudesDb[k] = (20.0 * log10(max(1e-4, mag))).toFloat().coerceIn(-72f, 0f)
        }

        // Map FFT bins logarithmically onto BAR_COUNT spectrum bars (20 Hz .. 20 kHz)
        val logMin = ln(20.0)
        val logMax = ln(20000.0)
        for (i in 0 until BAR_COUNT) {
            val fLo = exp(logMin + (i.toDouble() / BAR_COUNT) * (logMax - logMin))
            val fHi = exp(logMin + ((i + 1).toDouble() / BAR_COUNT) * (logMax - logMin))
            val kLo = (fLo / binHz).toInt().coerceIn(1, nBins - 1)
            val kHi = max(kLo, (fHi / binHz).toInt().coerceIn(1, nBins - 1))
            var maxDb = -72f
            for (k in kLo..kHi) {
                if (magnitudesDb[k] > maxDb) maxDb = magnitudesDb[k]
            }
            val targetNorm = ((maxDb + 64f) / 64f).coerceIn(0f, 1f)
            smoothBars[i] =
                if (targetNorm >= smoothBars[i]) smoothBars[i] * 0.35f + targetNorm * 0.65f
                else smoothBars[i] * 0.80f + targetNorm * 0.20f
        }

        val state = stateProvider()

        // Compute per-band MBC input energy & real-time gain reduction
        val mbcInputs = MutableList(state.mbcBands.size) { -60f }
        val mbcGr = MutableList(state.mbcBands.size) { 0f }
        var prevCutoff = 20.0
        state.mbcBands.forEachIndexed { idx, band ->
            val hiCutoff = band.cutoffHz.toDouble().coerceIn(prevCutoff + 10.0, 20000.0)
            val kLo = (prevCutoff / binHz).toInt().coerceIn(1, nBins - 1)
            val kHi = max(kLo, (hiCutoff / binHz).toInt().coerceIn(1, nBins - 1))
            var peakBandDb = -60f
            for (k in kLo..kHi) {
                if (magnitudesDb[k] > peakBandDb) peakBandDb = magnitudesDb[k]
            }
            // Calibrate FFT bin peak relative to broadband RMS so curve hits naturally
            val calibratedIn = max(peakBandDb, lastWaveRmsDb - 6f).coerceIn(-60f, 0f)
            mbcInputs[idx] = calibratedIn
            if (state.enabled && state.mbcEnabled && band.enabled) {
                val outDb = BiquadMath.compressorOutputDb(band, calibratedIn)
                val reduction = (calibratedIn + band.preGainDb + band.postGainDb - outDb).coerceAtLeast(0f)
                mbcGr[idx] = reduction
            } else {
                mbcGr[idx] = 0f
            }
            prevCutoff = hiCutoff
        }

        // Limiter input/output scrolling history & live gain reduction
        val limIn = (lastWavePeakDb + if (state.enabled) state.preampDb else 0f).coerceIn(-40f, 0f)
        val limOut =
            if (state.enabled && state.limiter.enabled) BiquadMath.limiterOutputDb(state.limiter, limIn)
            else limIn
        val limGr = (limIn - limOut).coerceAtLeast(0f)
        limiterInRing[ringCursor] = limIn
        limiterOutRing[ringCursor] = limOut
        ringCursor = (ringCursor + 1) % HISTORY_LEN

        val histIn = List(HISTORY_LEN) { idx -> limiterInRing[(ringCursor + idx) % HISTORY_LEN] }
        val histOut = List(HISTORY_LEN) { idx -> limiterOutRing[(ringCursor + idx) % HISTORY_LEN] }

        // K-weighted loudness approximation (~RMS - 0.7 dB offset)
        val approxLufs = (lastWaveRmsDb - 0.7f).coerceIn(-60f, 0f)

        _telemetry.value =
            Eq314LiveTelemetry(
                visualizerActive = true,
                spectrumBars = smoothBars.toList(),
                inputPeakDb = lastWavePeakDb,
                inputRmsDb = lastWaveRmsDb,
                approxLufs = approxLufs,
                mbcBandInputDb = mbcInputs,
                mbcBandGrDb = mbcGr,
                limiterGrDb = limGr,
                limiterHistoryInDb = histIn,
                limiterHistoryOutDb = histOut,
            )
    }

    companion object {
        private const val TAG = "Eq314SpectrumMeter"
        private const val BAR_COUNT = 48
        private const val HISTORY_LEN = 48
    }
}
