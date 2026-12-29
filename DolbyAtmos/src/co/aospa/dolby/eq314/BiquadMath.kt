/*
 * Copyright (C) 2026 Paranoid Android
 *
 * SPDX-License-Identifier: Apache-2.0
 */

package co.aospa.dolby.eq314

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Audio EQ Cookbook & Matched Biquad frequency response evaluation and dynamic-range transfer curve
 * mathematics for Equalizer 314 Studio DSP.
 */
object BiquadMath {

    private const val SAMPLE_RATE = 48000.0

    /**
     * Evaluates the magnitude response (in dB) of a single biquad filter at [freqHz].
     */
    fun filterMagnitudeDb(filter: ParametricFilter, freqHz: Float): Float {
        if (!filter.enabled) return 0f
        if (
            filter.type in setOf(FilterType.PEAKING, FilterType.LOW_SHELF, FilterType.HIGH_SHELF) &&
                abs(filter.gainDb) < 0.001f
        ) {
            return 0f
        }

        val f0 = filter.frequencyHz.toDouble().coerceIn(20.0, 20000.0)
        val q = filter.q.toDouble().coerceIn(0.1, 18.0)
        val aGain = 10.0.pow(filter.gainDb.toDouble() / 40.0)
        val w0 = 2.0 * PI * f0 / SAMPLE_RATE
        val cosW0 = cos(w0)
        val sinW0 = sin(w0)
        val alpha = sinW0 / (2.0 * q)

        val b0: Double
        val b1: Double
        val b2: Double
        val a0: Double
        val a1: Double
        val a2: Double

        when (filter.type) {
            FilterType.PEAKING -> {
                b0 = 1.0 + alpha * aGain
                b1 = -2.0 * cosW0
                b2 = 1.0 - alpha * aGain
                a0 = 1.0 + alpha / aGain
                a1 = -2.0 * cosW0
                a2 = 1.0 - alpha / aGain
            }
            FilterType.LOW_SHELF -> {
                val twoSqrtAAlpha = 2.0 * sqrt(aGain) * alpha
                b0 = aGain * ((aGain + 1.0) - (aGain - 1.0) * cosW0 + twoSqrtAAlpha)
                b1 = 2.0 * aGain * ((aGain - 1.0) - (aGain + 1.0) * cosW0)
                b2 = aGain * ((aGain + 1.0) - (aGain - 1.0) * cosW0 - twoSqrtAAlpha)
                a0 = (aGain + 1.0) + (aGain - 1.0) * cosW0 + twoSqrtAAlpha
                a1 = -2.0 * ((aGain - 1.0) + (aGain + 1.0) * cosW0)
                a2 = (aGain + 1.0) + (aGain - 1.0) * cosW0 - twoSqrtAAlpha
            }
            FilterType.HIGH_SHELF -> {
                val twoSqrtAAlpha = 2.0 * sqrt(aGain) * alpha
                b0 = aGain * ((aGain + 1.0) + (aGain - 1.0) * cosW0 + twoSqrtAAlpha)
                b1 = -2.0 * aGain * ((aGain - 1.0) + (aGain + 1.0) * cosW0)
                b2 = aGain * ((aGain + 1.0) + (aGain - 1.0) * cosW0 - twoSqrtAAlpha)
                a0 = (aGain + 1.0) - (aGain - 1.0) * cosW0 + twoSqrtAAlpha
                a1 = 2.0 * ((aGain - 1.0) - (aGain + 1.0) * cosW0)
                a2 = (aGain + 1.0) - (aGain - 1.0) * cosW0 - twoSqrtAAlpha
            }
            FilterType.LOW_PASS -> {
                b0 = (1.0 - cosW0) / 2.0
                b1 = 1.0 - cosW0
                b2 = (1.0 - cosW0) / 2.0
                a0 = 1.0 + alpha
                a1 = -2.0 * cosW0
                a2 = 1.0 - alpha
            }
            FilterType.HIGH_PASS -> {
                b0 = (1.0 + cosW0) / 2.0
                b1 = -(1.0 + cosW0)
                b2 = (1.0 + cosW0) / 2.0
                a0 = 1.0 + alpha
                a1 = -2.0 * cosW0
                a2 = 1.0 - alpha
            }
            FilterType.NOTCH -> {
                b0 = 1.0
                b1 = -2.0 * cosW0
                b2 = 1.0
                a0 = 1.0 + alpha
                a1 = -2.0 * cosW0
                a2 = 1.0 - alpha
            }
            FilterType.BAND_PASS -> {
                b0 = alpha
                b1 = 0.0
                b2 = -alpha
                a0 = 1.0 + alpha
                a1 = -2.0 * cosW0
                a2 = 1.0 - alpha
            }
        }

        val w = 2.0 * PI * freqHz.toDouble().coerceIn(20.0, 22000.0) / SAMPLE_RATE
        val cosW = cos(w)
        val cos2W = cos(2.0 * w)
        val sinW = sin(w)
        val sin2W = sin(2.0 * w)

        val numRe = b0 + b1 * cosW + b2 * cos2W
        val numIm = -(b1 * sinW + b2 * sin2W)
        val denRe = a0 + a1 * cosW + a2 * cos2W
        val denIm = -(a1 * sinW + a2 * sin2W)

        val numSq = numRe * numRe + numIm * numIm
        val denSq = max(1e-18, denRe * denRe + denIm * denIm)
        val magDb = 10.0 * log10(max(1e-12, numSq / denSq))
        return magDb.toFloat().coerceIn(-24f, 24f)
    }

    /** Evaluates only the parametric filter bank at [freqHz]. */
    fun parametricResponseDb(filters: List<ParametricFilter>, freqHz: Float): Float {
        var total = 0f
        for (filter in filters) {
            total += filterMagnitudeDb(filter, freqHz)
        }
        return total.coerceIn(-24f, 24f)
    }

    /**
     * Evaluates the combined frequency response (in dB) for the active [Eq314State] at [freqHz],
     * optionally including [includePreamp].
     */
    fun combinedResponseDb(
        state: Eq314State,
        freqHz: Float,
        includePreamp: Boolean = false,
    ): Float {
        var total = if (includePreamp) state.preampDb else 0f
        if (state.mode == Eq314Mode.PARAMETRIC || state.mode == Eq314Mode.HYBRID) {
            total += parametricResponseDb(state.parametricFilters, freqHz)
        }
        if (state.mode == Eq314Mode.GRAPHIC || state.mode == Eq314Mode.HYBRID) {
            total += interpolateGraphicGainDb(state.graphicGainsDb, freqHz)
        }
        return total.coerceIn(-24f, 24f)
    }

    /**
     * Smooth log-frequency interpolation across the 31 ISO graphic EQ bands.
     */
    fun interpolateGraphicGainDb(gains: List<Float>, freqHz: Float): Float {
        if (gains.isEmpty()) return 0f
        val clamped = freqHz.coerceIn(ISO_31_FREQUENCIES.first(), ISO_31_FREQUENCIES.last())
        val logF = ln(clamped.toDouble())
        for (i in 0 until ISO_31_FREQUENCIES.lastIndex) {
            val f0 = ISO_31_FREQUENCIES[i]
            val f1 = ISO_31_FREQUENCIES[i + 1]
            if (clamped <= f1) {
                val g0 = gains.getOrElse(i) { 0f }
                val g1 = gains.getOrElse(i + 1) { 0f }
                val t = ((logF - ln(f0.toDouble())) / (ln(f1.toDouble()) - ln(f0.toDouble()))).toFloat()
                return g0 + (g1 - g0) * t.coerceIn(0f, 1f)
            }
        }
        return gains.last()
    }

    /**
     * Samples the active EQ response across arbitrary target [frequencies] (e.g., 64-band Pre-EQ or
     * 31-band ISO fallback).
     */
    fun sampleGainsAt(
        state: Eq314State,
        frequencies: List<Float>,
        parametricOnly: Boolean = false,
    ): FloatArray {
        return FloatArray(frequencies.size) { idx ->
            val f = frequencies[idx]
            val db =
                if (parametricOnly) parametricResponseDb(state.parametricFilters, f)
                else combinedResponseDb(state, f, includePreamp = false)
            db.coerceIn(-20f, 20f)
        }
    }

    /** Computes the 31-band target gain array (dB). */
    fun sample31BandGains(state: Eq314State): FloatArray =
        sampleGainsAt(state, ISO_31_FREQUENCIES, parametricOnly = false)

    /** Computes the high-resolution 64-band Pre-EQ target gain array (dB). */
    fun sample64BandGains(state: Eq314State, parametricOnly: Boolean = false): FloatArray =
        sampleGainsAt(state, DP_64_FREQUENCIES, parametricOnly = parametricOnly)

    /**
     * Soft-knee compressor & noise-gate transfer curve (Giannoulis et al., JAES 2012):
     * maps input level in dBFS (-60..0) to output level in dBFS.
     */
    fun compressorOutputDb(band: MbcBandConfig, inputDb: Float): Float {
        val x = inputDb + band.preGainDb
        val t = band.thresholdDb
        val r = max(1f, band.ratio)
        val w = max(0f, band.kneeWidthDb)

        var y =
            when {
                2f * (x - t) < -w -> x
                2f * abs(x - t) <= w && w > 0.01f -> {
                    val delta = x - t + w / 2f
                    x + (1f / r - 1f) * (delta * delta) / (2f * w)
                }
                else -> t + (x - t) / r
            }

        // Noise gate / downward expander below gate threshold
        if (x < band.noiseGateThresholdDb && band.expanderRatio > 1.01f) {
            val below = band.noiseGateThresholdDb - x
            y -= below * (band.expanderRatio - 1f)
        }

        return (y + band.postGainDb).coerceIn(-60f, 0f)
    }

    /**
     * Brickwall / ratio limiter transfer curve mapping input dBFS (-40..0) to output dBFS.
     */
    fun limiterOutputDb(limiter: LimiterConfig, inputDb: Float): Float {
        val t = limiter.thresholdDb
        val r = max(1f, limiter.ratio)
        val limited = if (inputDb <= t) inputDb else t + (inputDb - t) / r
        return min(0f, limited + limiter.postGainDb).coerceIn(-40f, 0f)
    }

    /** Converts logarithmic normalized position [0..1] to Hz [20..20000]. */
    fun normToFreq(norm: Float): Float {
        val clamped = norm.coerceIn(0f, 1f).toDouble()
        val logMin = ln(20.0)
        val logMax = ln(20000.0)
        return exp(logMin + clamped * (logMax - logMin)).toFloat()
    }

    /** Converts Hz [20..20000] to logarithmic normalized position [0..1]. */
    fun freqToNorm(freqHz: Float): Float {
        val clamped = freqHz.coerceIn(20f, 20000f).toDouble()
        val logMin = ln(20.0)
        val logMax = ln(20000.0)
        return ((ln(clamped) - logMin) / (logMax - logMin)).toFloat().coerceIn(0f, 1f)
    }
}
