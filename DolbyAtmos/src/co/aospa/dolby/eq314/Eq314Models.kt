/*
 * Copyright (C) 2026 Paranoid Android
 *
 * SPDX-License-Identifier: Apache-2.0
 */

package co.aospa.dolby.eq314

import kotlin.math.exp
import kotlin.math.ln

enum class Eq314Mode {
    PARAMETRIC,
    GRAPHIC,
    HYBRID,
}

enum class GraphicResolution(val bandCount: Int, val label: String) {
    BANDS_10(10, "10-Band"),
    BANDS_15(15, "15-Band"),
    BANDS_31(31, "31-Band"),
}

enum class FilterType(val shortLabel: String, val apoCode: String, val displayName: String) {
    PEAKING("PK", "PK", "Peaking Bell"),
    LOW_SHELF("LS", "LSC", "Low Shelf"),
    HIGH_SHELF("HS", "HSC", "High Shelf"),
    LOW_PASS("LP", "LPQ", "Low Pass"),
    HIGH_PASS("HP", "HPQ", "High Pass"),
    NOTCH("NO", "NO", "Notch"),
    BAND_PASS("BP", "BP", "Band Pass"),
}

enum class AudioOutputRoute(val key: String, val label: String) {
    SPEAKER("speaker", "Speaker"),
    WIRED("wired", "Wired"),
    BLUETOOTH("bluetooth", "Bluetooth"),
    USB("usb", "USB DAC"),
}

enum class Eq314Slot(val label: String) {
    A("A"),
    B("B"),
}

enum class TargetCurveKind(val label: String, val subtitle: String) {
    HARMAN_IE_2019("Harman IE 2019", "Popular in-ear consumer reference"),
    HARMAN_OE_2018("Harman OE 2018", "Over-ear studio/consumer reference"),
    IEF_NEUTRAL("IEF Neutral", "Flat midrange with clean sub-bass"),
    DIFFUSE_FIELD_TILT("Diffuse Field -0.8", "Studio neutral with gentle downward tilt"),
    JM1_META("JM-1 New Meta", "Modern 5128-style balanced neutral"),
}

data class ParametricFilter(
    val id: Int,
    val enabled: Boolean = true,
    val type: FilterType = FilterType.PEAKING,
    val frequencyHz: Float = 1000f,
    val gainDb: Float = 0f,
    val q: Float = 1.41f,
)

data class MbcBandConfig(
    val index: Int,
    val name: String,
    val enabled: Boolean = true,
    val cutoffHz: Float,
    val attackMs: Float = 10f,
    val releaseMs: Float = 100f,
    val ratio: Float = 2.0f,
    val thresholdDb: Float = -18f,
    val kneeWidthDb: Float = 6f,
    val noiseGateThresholdDb: Float = -70f,
    val expanderRatio: Float = 1.0f,
    val preGainDb: Float = 0f,
    val postGainDb: Float = 0f,
)

data class LimiterConfig(
    val enabled: Boolean = false,
    val attackMs: Float = 1.0f,
    val releaseMs: Float = 60.0f,
    val ratio: Float = 10.0f,
    val thresholdDb: Float = -1.5f,
    val postGainDb: Float = 0.0f,
)

data class ReverbConfig(
    val enabled: Boolean = false,
    val roomLevelMb: Int = -1200,
    val decayTimeMs: Int = 900,
    val diffusionPermille: Int = 700,
    val densityPermille: Int = 700,
)

data class ChannelBalanceConfig(
    val balance: Float = 0f, // -1f = full left, 0f = center, +1f = full right
    val leftTrimDb: Float = 0f,
    val rightTrimDb: Float = 0f,
)

data class Eq314Preset(
    val name: String,
    val isBuiltIn: Boolean,
    val preampDb: Float = 0f,
    val filters: List<ParametricFilter> = emptyList(),
    val graphicGainsDb: List<Float> = List(ISO_31_FREQUENCIES.size) { 0f },
)

data class Eq314SlotSnapshot(
    val mode: Eq314Mode = Eq314Mode.PARAMETRIC,
    val preampDb: Float = 0f,
    val parametricFilters: List<ParametricFilter> = defaultParametricFilters(),
    val graphicGainsDb: List<Float> = List(ISO_31_FREQUENCIES.size) { 0f },
    val activePresetName: String = "Flat",
)

data class Eq314LiveTelemetry(
    val visualizerActive: Boolean = false,
    val spectrumBars: List<Float> = List(48) { 0f }, // normalized 0..1 across 20Hz..20kHz
    val inputPeakDb: Float = -60f,
    val inputRmsDb: Float = -60f,
    val approxLufs: Float = -60f,
    val mbcBandInputDb: List<Float> = listOf(-60f, -60f, -60f, -60f),
    val mbcBandGrDb: List<Float> = listOf(0f, 0f, 0f, 0f),
    val limiterGrDb: Float = 0f,
    val limiterHistoryInDb: List<Float> = List(48) { -40f },
    val limiterHistoryOutDb: List<Float> = List(48) { -40f },
)

data class Eq314State(
    val enabled: Boolean = false,
    val mode: Eq314Mode = Eq314Mode.PARAMETRIC,
    val graphicResolution: GraphicResolution = GraphicResolution.BANDS_10,
    val preampDb: Float = 0f,
    val loudnessGainMb: Int = 0, // 0..1500 mB (0..+15 dB)
    val bassBoostStrength: Int = 0, // 0..1000
    val virtualizerStrength: Int = 0, // 0..1000
    val parametricFilters: List<ParametricFilter> = defaultParametricFilters(),
    val graphicGainsDb: List<Float> = List(ISO_31_FREQUENCIES.size) { 0f },
    val mbcEnabled: Boolean = false,
    val mbcBands: List<MbcBandConfig> = defaultMbcBands(),
    val limiter: LimiterConfig = LimiterConfig(),
    val reverb: ReverbConfig = ReverbConfig(),
    val balance: ChannelBalanceConfig = ChannelBalanceConfig(),
    val activePresetName: String = "Flat",
    val customPresets: List<Eq314Preset> = emptyList(),
    val engineStatus: String = "Standby",
    val activeSlot: Eq314Slot = Eq314Slot.A,
    val slotB: Eq314SlotSnapshot = Eq314SlotSnapshot(),
    val visualizerEnabled: Boolean = true,
    val autoReclaimSession0: Boolean = true,
    val perOutputAutoSwitch: Boolean = false,
    val currentOutputRoute: AudioOutputRoute = AudioOutputRoute.SPEAKER,
    val outputPresets: Map<String, String> = emptyMap(), // AudioOutputRoute.key -> preset name
    val activeBandResolution: Int = 64,
    val postEqActive: Boolean = false,
)

val ISO_31_FREQUENCIES: List<Float> =
    listOf(
        20f, 25f, 31.5f, 40f, 50f, 63f, 80f, 100f, 125f, 160f,
        200f, 250f, 315f, 400f, 500f, 630f, 800f, 1000f, 1250f, 1600f,
        2000f, 2500f, 3150f, 4000f, 5000f, 6300f, 8000f, 10000f, 12500f, 16000f,
        20000f,
    )

/** High-density 64-band logarithmically spaced cutoff frequencies (20 Hz .. 20 kHz) for Pre-EQ. */
val DP_64_FREQUENCIES: List<Float> =
    List(64) { i ->
        val t = i.toDouble() / 63.0
        exp(ln(20.0) + t * (ln(20000.0) - ln(20.0))).toFloat()
    }

val ISO_10_INDICES: List<Int> = listOf(2, 5, 8, 11, 14, 17, 20, 23, 26, 29)
val ISO_15_INDICES: List<Int> = listOf(1, 3, 5, 7, 9, 11, 13, 15, 17, 19, 21, 23, 25, 27, 29)

fun defaultParametricFilters(): List<ParametricFilter> =
    listOf(
        ParametricFilter(1, true, FilterType.LOW_SHELF, 65f, 0f, 0.71f),
        ParametricFilter(2, true, FilterType.PEAKING, 160f, 0f, 1.2f),
        ParametricFilter(3, true, FilterType.PEAKING, 400f, 0f, 1.41f),
        ParametricFilter(4, true, FilterType.PEAKING, 1000f, 0f, 1.41f),
        ParametricFilter(5, true, FilterType.PEAKING, 2500f, 0f, 1.41f),
        ParametricFilter(6, true, FilterType.PEAKING, 5500f, 0f, 1.6f),
        ParametricFilter(7, true, FilterType.HIGH_SHELF, 10000f, 0f, 0.71f),
    )

fun defaultMbcBands(): List<MbcBandConfig> =
    listOf(
        MbcBandConfig(0, "Sub-Bass", true, 120f, attackMs = 15f, releaseMs = 120f, ratio = 2.2f, thresholdDb = -16f),
        MbcBandConfig(1, "Low-Mid", true, 650f, attackMs = 10f, releaseMs = 100f, ratio = 2.0f, thresholdDb = -18f),
        MbcBandConfig(2, "High-Mid", true, 3200f, attackMs = 6f, releaseMs = 80f, ratio = 2.0f, thresholdDb = -18f),
        MbcBandConfig(3, "Treble", true, 20000f, attackMs = 4f, releaseMs = 65f, ratio = 1.8f, thresholdDb = -20f),
    )

fun builtInEq314Presets(): List<Eq314Preset> =
    listOf(
        Eq314Preset(
            name = "Flat",
            isBuiltIn = true,
            preampDb = 0f,
            filters = defaultParametricFilters(),
        ),
        Eq314Preset(
            name = "Harman 2019 IE",
            isBuiltIn = true,
            preampDb = -3.5f,
            filters =
                listOf(
                    ParametricFilter(1, true, FilterType.LOW_SHELF, 105f, 3.8f, 0.71f),
                    ParametricFilter(2, true, FilterType.PEAKING, 220f, -1.4f, 1.1f),
                    ParametricFilter(3, true, FilterType.PEAKING, 1200f, 0.6f, 1.4f),
                    ParametricFilter(4, true, FilterType.PEAKING, 3100f, 2.6f, 1.8f),
                    ParametricFilter(5, true, FilterType.PEAKING, 6500f, -1.2f, 2.4f),
                    ParametricFilter(6, true, FilterType.HIGH_SHELF, 11000f, 1.5f, 0.71f),
                ),
        ),
        Eq314Preset(
            name = "Studio Reference",
            isBuiltIn = true,
            preampDb = -1.5f,
            filters =
                listOf(
                    ParametricFilter(1, true, FilterType.LOW_SHELF, 75f, 1.2f, 0.71f),
                    ParametricFilter(2, true, FilterType.PEAKING, 280f, -0.8f, 1.3f),
                    ParametricFilter(3, true, FilterType.PEAKING, 1800f, 0.8f, 1.6f),
                    ParametricFilter(4, true, FilterType.PEAKING, 4500f, 1.0f, 2.0f),
                    ParametricFilter(5, true, FilterType.HIGH_SHELF, 12000f, 0.8f, 0.71f),
                ),
        ),
        Eq314Preset(
            name = "Deep Sub-Bass",
            isBuiltIn = true,
            preampDb = -5.0f,
            filters =
                listOf(
                    ParametricFilter(1, true, FilterType.LOW_SHELF, 85f, 5.5f, 0.75f),
                    ParametricFilter(2, true, FilterType.PEAKING, 140f, 2.0f, 1.2f),
                    ParametricFilter(3, true, FilterType.PEAKING, 350f, -1.5f, 1.2f),
                    ParametricFilter(4, true, FilterType.PEAKING, 2800f, 1.2f, 1.6f),
                    ParametricFilter(5, true, FilterType.HIGH_SHELF, 9500f, 1.8f, 0.71f),
                ),
        ),
        Eq314Preset(
            name = "Vocal Clarity",
            isBuiltIn = true,
            preampDb = -2.5f,
            filters =
                listOf(
                    ParametricFilter(1, true, FilterType.LOW_SHELF, 110f, -2.2f, 0.71f),
                    ParametricFilter(2, true, FilterType.PEAKING, 900f, 1.8f, 1.2f),
                    ParametricFilter(3, true, FilterType.PEAKING, 2400f, 3.0f, 1.4f),
                    ParametricFilter(4, true, FilterType.PEAKING, 5200f, 1.4f, 2.0f),
                    ParametricFilter(5, true, FilterType.HIGH_SHELF, 11000f, -0.8f, 0.71f),
                ),
        ),
        Eq314Preset(
            name = "V-Shape Fun",
            isBuiltIn = true,
            preampDb = -4.5f,
            filters =
                listOf(
                    ParametricFilter(1, true, FilterType.LOW_SHELF, 95f, 4.5f, 0.71f),
                    ParametricFilter(2, true, FilterType.PEAKING, 700f, -2.0f, 0.9f),
                    ParametricFilter(3, true, FilterType.PEAKING, 3800f, 2.8f, 1.5f),
                    ParametricFilter(4, true, FilterType.HIGH_SHELF, 10000f, 3.6f, 0.71f),
                ),
        ),
        Eq314Preset(
            name = "Warm Analog",
            isBuiltIn = true,
            preampDb = -3.0f,
            filters =
                listOf(
                    ParametricFilter(1, true, FilterType.LOW_SHELF, 130f, 3.0f, 0.65f),
                    ParametricFilter(2, true, FilterType.PEAKING, 380f, 1.4f, 1.1f),
                    ParametricFilter(3, true, FilterType.PEAKING, 3400f, -1.5f, 1.5f),
                    ParametricFilter(4, true, FilterType.HIGH_SHELF, 8500f, -2.4f, 0.71f),
                ),
        ),
        Eq314Preset(
            name = "Late Night",
            isBuiltIn = true,
            preampDb = -2.0f,
            filters =
                listOf(
                    ParametricFilter(1, true, FilterType.LOW_SHELF, 80f, 2.2f, 0.71f),
                    ParametricFilter(2, true, FilterType.PEAKING, 1600f, 1.5f, 1.2f),
                    ParametricFilter(3, true, FilterType.PEAKING, 6200f, -2.2f, 1.8f),
                    ParametricFilter(4, true, FilterType.HIGH_SHELF, 12000f, -1.8f, 0.71f),
                ),
        ),
    )
