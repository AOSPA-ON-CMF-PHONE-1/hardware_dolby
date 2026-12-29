/*
 * Copyright (C) 2026 Paranoid Android
 *
 * SPDX-License-Identifier: Apache-2.0
 */

package co.aospa.dolby.eq314

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.roundToInt

/**
 * Custom AutoEQ-style Parametric Filter Generator for Equalizer 314 Studio.
 * Fits N parametric biquad filters (Low Shelf + Peaking Bells + High Shelf) to match a headphone
 * frequency-response measurement to a selectable studio/Harman target curve, then computes a safe
 * zero-clipping preamp.
 */
object Eq314CustomGenerator {

    private val GRID_FREQS: FloatArray =
        FloatArray(96) { i ->
            val t = i.toDouble() / 95.0
            exp(ln(20.0) + t * (ln(18000.0) - ln(20.0))).toFloat()
        }

    /**
     * Parses raw measurement text (`freq, dB` or `freq dB` lines from Squig.link, AutoEq, or REW)
     * into sorted (Hz, dB) pairs. Returns empty list if fewer than 3 valid points were found.
     */
    fun parseFrequencyCurve(raw: String): List<Pair<Float, Float>> {
        val points = mutableListOf<Pair<Float, Float>>()
        val regex = Regex("""^\s*(\d+(?:\.\d+)?)\s*[,;\t ]+\s*([+-]?\d+(?:\.\d+)?)""")
        for (line in raw.lineSequence()) {
            val trimmed = line.trim()
            if (trimmed.isEmpty() || trimmed.startsWith("#") || trimmed.startsWith("*")) continue
            val m = regex.find(trimmed) ?: continue
            val hz = m.groupValues[1].toFloatOrNull() ?: continue
            val db = m.groupValues[2].toFloatOrNull() ?: continue
            if (hz in 15f..22000f && db in -60f..140f) {
                points.add(hz to db)
            }
        }
        return if (points.size >= 3) points.sortedBy { it.first } else emptyList()
    }

    /** Evaluates built-in studio/consumer target curves normalized to 0 dB at 1 kHz. */
    fun targetCurveDb(target: TargetCurveKind, freqHz: Float): Float {
        val anchors: List<Pair<Float, Float>> =
            when (target) {
                TargetCurveKind.HARMAN_IE_2019 ->
                    listOf(
                        20f to 6.5f, 40f to 7.2f, 80f to 5.4f, 150f to 2.2f, 300f to 0.2f,
                        1000f to 0.0f, 2000f to 3.4f, 3100f to 8.2f, 5000f to 5.6f,
                        8000f to 1.5f, 12000f to -1.5f, 18000f to -5.5f,
                    )
                TargetCurveKind.HARMAN_OE_2018 ->
                    listOf(
                        20f to 5.5f, 45f to 5.8f, 90f to 4.2f, 180f to 1.5f, 350f to 0.0f,
                        1000f to 0.0f, 2000f to 2.6f, 3200f to 6.4f, 5000f to 4.5f,
                        8000f to 1.0f, 12000f to -1.2f, 18000f to -4.5f,
                    )
                TargetCurveKind.IEF_NEUTRAL ->
                    listOf(
                        20f to 1.5f, 60f to 1.0f, 150f to 0.2f, 500f to 0.0f,
                        1000f to 0.0f, 2000f to 2.8f, 3000f to 6.5f, 5000f to 4.2f,
                        8000f to 0.5f, 12000f to -2.0f, 18000f to -5.0f,
                    )
                TargetCurveKind.DIFFUSE_FIELD_TILT ->
                    listOf(
                        20f to 4.2f, 60f to 3.0f, 150f to 1.8f, 400f to 0.8f,
                        1000f to 0.0f, 2000f to 2.4f, 3000f to 5.8f, 5500f to 2.8f,
                        9000f to -0.8f, 14000f to -3.8f, 18000f to -6.5f,
                    )
                TargetCurveKind.JM1_META ->
                    listOf(
                        20f to 4.8f, 50f to 4.5f, 120f to 2.2f, 300f to 0.4f,
                        1000f to 0.0f, 2200f to 2.8f, 3200f to 6.0f, 5500f to 3.5f,
                        8500f to 0.8f, 13000f to -1.8f, 18000f to -4.8f,
                    )
            }
        return interpolateCurve(anchors, freqHz)
    }

    /**
     * Generates a complete [Eq314Preset] by iteratively fitting up to [bandCount] parametric
     * filters against `(target - measurement)` normalized at 1 kHz, with optional bass/treble
     * tilt preferences and max gain clamp.
     */
    fun generatePreset(
        measurementPoints: List<Pair<Float, Float>>,
        target: TargetCurveKind,
        presetName: String,
        bandCount: Int = 8,
        maxGainDb: Float = 9.0f,
        bassPreferenceDb: Float = 0f,
        treblePreferenceDb: Float = 0f,
    ): Eq314Preset? {
        if (measurementPoints.size < 3) return null

        val measAt1k = interpolateCurve(measurementPoints, 1000f)
        val targAt1k = targetCurveDb(target, 1000f)

        // Residual error curve = desired target - normalized measurement
        val residual =
            FloatArray(GRID_FREQS.size) { i ->
                val f = GRID_FREQS[i]
                val m = interpolateCurve(measurementPoints, f) - measAt1k
                var t = targetCurveDb(target, f) - targAt1k
                if (f < 180f) {
                    val weight = ((ln(180.0) - ln(f.toDouble())) / (ln(180.0) - ln(20.0))).toFloat().coerceIn(0f, 1f)
                    t += bassPreferenceDb * weight
                }
                if (f > 4000f) {
                    val weight = ((ln(f.toDouble()) - ln(4000.0)) / (ln(18000.0) - ln(4000.0))).toFloat().coerceIn(0f, 1f)
                    t += treblePreferenceDb * weight
                }
                (t - m).coerceIn(-maxGainDb, maxGainDb)
            }

        val filters = mutableListOf<ParametricFilter>()
        val count = bandCount.coerceIn(3, 14)
        val candidateQs = floatArrayOf(0.71f, 1.1f, 1.6f, 2.4f, 3.8f, 5.5f)

        for (step in 0 until count) {
            // Find frequency with highest weighted absolute residual error
            var bestIdx = 0
            var bestAbs = 0f
            for (i in GRID_FREQS.indices) {
                val freq = GRID_FREQS[i]
                // Gently de-emphasize >12kHz measurement artifacts
                val weight = if (freq > 12000f) 0.45f else 1.0f
                val score = abs(residual[i]) * weight
                if (score > bestAbs) {
                    bestAbs = score
                    bestIdx = i
                }
            }
            if (bestAbs < 0.35f) break

            val f0 = GRID_FREQS[bestIdx]
            val targetGain = residual[bestIdx].coerceIn(-maxGainDb, maxGainDb)
            val type =
                when {
                    step == 0 && f0 <= 115f -> FilterType.LOW_SHELF
                    step == 1 && f0 >= 8500f -> FilterType.HIGH_SHELF
                    else -> FilterType.PEAKING
                }

            // Pick Q minimizing total squared error across GRID_FREQS
            var bestQ = if (type == FilterType.PEAKING) 1.41f else 0.71f
            var bestErr = Double.MAX_VALUE
            val qs = if (type == FilterType.PEAKING) candidateQs else floatArrayOf(0.65f, 0.71f, 0.85f)
            for (q in qs) {
                val trial = ParametricFilter(step + 1, true, type, f0, targetGain, q)
                var sse = 0.0
                for (i in GRID_FREQS.indices) {
                    val rem = residual[i] - BiquadMath.filterMagnitudeDb(trial, GRID_FREQS[i])
                    sse += rem * rem
                }
                if (sse < bestErr) {
                    bestErr = sse
                    bestQ = q
                }
            }

            val roundedHz = if (f0 < 100f) f0.roundToInt().toFloat() else (f0 / 5f).roundToInt() * 5f
            val roundedGain = (targetGain * 10f).roundToInt() / 10f
            val chosen =
                ParametricFilter(
                    id = step + 1,
                    enabled = true,
                    type = type,
                    frequencyHz = roundedHz.coerceIn(20f, 18000f),
                    gainDb = roundedGain,
                    q = bestQ,
                )
            filters.add(chosen)
            for (i in GRID_FREQS.indices) {
                residual[i] -= BiquadMath.filterMagnitudeDb(chosen, GRID_FREQS[i])
            }
        }

        val sorted = filters.sortedBy { it.frequencyHz }.mapIndexed { idx, f -> f.copy(id = idx + 1) }
        val peakBoost =
            GRID_FREQS.maxOfOrNull { f -> BiquadMath.parametricResponseDb(sorted, f) } ?: 0f
        val preamp = if (peakBoost > 0.2f) ((-peakBoost - 0.5f) * 2f).roundToInt() / 2f else 0f

        return Eq314Preset(
            name = presetName.ifBlank { "Custom ${target.label}" },
            isBuiltIn = false,
            preampDb = preamp.coerceIn(-18f, 0f),
            filters = sorted,
        )
    }

    /** Sample measurement curve (V-shaped IEM) so users can test Custom EQ generation in one tap. */
    val SAMPLE_MEASUREMENT_TEXT: String =
        """
        # Example FR measurement (Hz, dB)
        20 98.5
        40 99.8
        80 98.2
        160 95.0
        300 92.8
        600 91.5
        1000 92.0
        2000 96.5
        3000 101.2
        5000 99.5
        8000 98.0
        12000 90.0
        16000 84.0
        """.trimIndent()

    private fun interpolateCurve(points: List<Pair<Float, Float>>, freqHz: Float): Float {
        if (points.isEmpty()) return 0f
        if (freqHz <= points.first().first) return points.first().second
        if (freqHz >= points.last().first) return points.last().second
        val logF = ln(freqHz.toDouble())
        for (i in 0 until points.lastIndex) {
            val (f0, g0) = points[i]
            val (f1, g1) = points[i + 1]
            if (freqHz <= f1) {
                val denom = ln(f1.toDouble()) - ln(f0.toDouble())
                val t = if (abs(denom) < 1e-6) 0f else ((logF - ln(f0.toDouble())) / denom).toFloat().coerceIn(0f, 1f)
                return g0 + (g1 - g0) * t
            }
        }
        return points.last().second
    }
}
