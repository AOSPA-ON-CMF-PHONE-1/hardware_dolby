/*
 * Copyright (C) 2026 Paranoid Android
 *
 * SPDX-License-Identifier: Apache-2.0
 */

package co.aospa.dolby.eq314

import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ln

/**
 * EqualizerAPO (.txt), Wavelet (GraphicEQ), Poweramp EQ JSON, and full DSP JSON codec for
 * Equalizer 314 Studio. Compatible with AutoEq, Squig.link, Peace/EqualizerAPO, Wavelet, and
 * Poweramp EQ presets.
 */
object Eq314ApoCodec {

    private val PREAMP_REGEX = Regex("""(?i)^Preamp:\s*([+-]?\d+(?:\.\d+)?)\s*dB""")
    private val FILTER_REGEX =
        Regex(
            """(?i)^Filter\s+\d+:\s*(ON|OFF)\s+(PK|LSC|LS|HSC|HS|LPQ|LP|HPQ|HP|NO|BP)\s+Fc\s+(\d+(?:\.\d+)?)\s*Hz(?:\s+Gain\s+([+-]?\d+(?:\.\d+)?)\s*dB)?(?:\s+Q\s+(\d+(?:\.\d+)?))?"""
        )

    /** Exports parametric filters + preamp into standard EqualizerAPO `.txt` format. */
    fun exportApo(state: Eq314State): String {
        val sb = StringBuilder()
        sb.appendLine("# Exported by Dolby Atmos · Equalizer 314 Studio (Paranoid Android)")
        sb.appendLine(String.format(Locale.US, "Preamp: %.2f dB", state.preampDb))
        state.parametricFilters.forEachIndexed { idx, f ->
            val onOff = if (f.enabled) "ON" else "OFF"
            sb.appendLine(
                String.format(
                    Locale.US,
                    "Filter %d: %s %s Fc %.1f Hz Gain %.2f dB Q %.2f",
                    idx + 1,
                    onOff,
                    f.type.apoCode,
                    f.frequencyHz,
                    f.gainDb,
                    f.q,
                )
            )
        }
        return sb.toString()
    }

    /** Exports active response as Wavelet / AutoEq `GraphicEQ:` 31-band string. */
    fun exportWaveletGraphicEq(state: Eq314State): String {
        val gains = BiquadMath.sample31BandGains(state)
        val pairs =
            ISO_31_FREQUENCIES.indices.joinToString("; ") { idx ->
                val f = ISO_31_FREQUENCIES[idx]
                val fStr = if (f % 1f == 0f) f.toInt().toString() else String.format(Locale.US, "%.1f", f)
                String.format(Locale.US, "%s %.2f", fStr, gains[idx])
            }
        return "GraphicEQ: $pairs\n"
    }

    /**
     * Universal preset parser supporting:
     * 1) EqualizerAPO `Preamp:` + `Filter N:` lines
     * 2) Wavelet / AutoEq `GraphicEQ: f1 g1; f2 g2; ...`
     * 3) Poweramp EQ JSON preset arrays/objects (`bands` with `frequency`, `gain`, `q`, `type`)
     */
    fun importApo(text: String, presetName: String = "Imported Preset"): Eq314Preset? {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return null

        // Try Poweramp EQ JSON format first if input looks like JSON
        if (trimmed.startsWith("{") || trimmed.startsWith("[")) {
            parsePowerampJson(trimmed, presetName)?.let { return it }
        }

        var preamp = 0f
        var foundDirective = false
        val filters = mutableListOf<ParametricFilter>()
        val graphicPairs = mutableListOf<Pair<Float, Float>>()

        for (rawLine in trimmed.lineSequence()) {
            val line = rawLine.trim()
            if (line.isEmpty() || line.startsWith("#")) continue

            PREAMP_REGEX.find(line)?.let { match ->
                preamp = match.groupValues[1].toFloatOrNull()?.coerceIn(-18f, 18f) ?: 0f
                foundDirective = true
                continue
            }

            if (line.startsWith("GraphicEQ:", ignoreCase = true)) {
                val body = line.substringAfter(":").trim()
                for (token in body.split(";")) {
                    val parts = token.trim().split(Regex("""\s+"""))
                    if (parts.size >= 2) {
                        val f = parts[0].toFloatOrNull()
                        val g = parts[1].toFloatOrNull()
                        if (f != null && g != null) {
                            graphicPairs.add(f to g)
                        }
                    }
                }
                if (graphicPairs.isNotEmpty()) {
                    foundDirective = true
                }
                continue
            }

            FILTER_REGEX.find(line)?.let { match ->
                val enabled = match.groupValues[1].equals("ON", ignoreCase = true)
                val typeCode = match.groupValues[2].uppercase(Locale.US)
                val fc = match.groupValues[3].toFloatOrNull()?.coerceIn(20f, 20000f) ?: 1000f
                val gain = match.groupValues[4].toFloatOrNull()?.coerceIn(-20f, 20f) ?: 0f
                val q = match.groupValues[5].toFloatOrNull()?.coerceIn(0.1f, 18f) ?: 1.41f
                val filterType =
                    when (typeCode) {
                        "PK" -> FilterType.PEAKING
                        "LSC", "LS" -> FilterType.LOW_SHELF
                        "HSC", "HS" -> FilterType.HIGH_SHELF
                        "LPQ", "LP" -> FilterType.LOW_PASS
                        "HPQ", "HP" -> FilterType.HIGH_PASS
                        "NO" -> FilterType.NOTCH
                        "BP" -> FilterType.BAND_PASS
                        else -> FilterType.PEAKING
                    }
                filters.add(
                    ParametricFilter(
                        id = filters.size + 1,
                        enabled = enabled,
                        type = filterType,
                        frequencyHz = fc,
                        gainDb = gain,
                        q = q,
                    )
                )
                foundDirective = true
            }
        }

        if (!foundDirective) return null

        val graphic31 =
            if (graphicPairs.isNotEmpty()) {
                val sorted = graphicPairs.sortedBy { it.first }
                ISO_31_FREQUENCIES.map { targetHz ->
                    interpolatePairs(sorted, targetHz).coerceIn(-20f, 20f)
                }
            } else {
                List(ISO_31_FREQUENCIES.size) { 0f }
            }

        // If Wavelet GraphicEQ was imported without explicit Preamp, compute safe anti-clipping preamp
        val finalPreamp =
            if (filters.isEmpty() && graphicPairs.isNotEmpty() && abs(preamp) < 0.01f) {
                val maxG = graphic31.maxOrNull() ?: 0f
                if (maxG > 0.2f) (-maxG - 0.5f).coerceIn(-18f, 0f) else 0f
            } else {
                preamp
            }

        return Eq314Preset(
            name = presetName,
            isBuiltIn = false,
            preampDb = finalPreamp,
            filters = if (filters.isNotEmpty()) filters.take(16) else defaultParametricFilters(),
            graphicGainsDb = graphic31,
        )
    }

    private fun parsePowerampJson(raw: String, fallbackName: String): Eq314Preset? =
        runCatching {
            val rootObj =
                if (raw.startsWith("[")) JSONArray(raw).optJSONObject(0) ?: return null
                else JSONObject(raw)
            val bands = rootObj.optJSONArray("bands") ?: return null
            if (bands.length() == 0) return null

            var preamp = 0f
            val filters = mutableListOf<ParametricFilter>()
            for (i in 0 until bands.length()) {
                val b = bands.optJSONObject(i) ?: continue
                val typeInt = b.optInt("type", 3)
                val freq = b.optDouble("frequency", 1000.0).toFloat()
                val gain = b.optDouble("gain", 0.0).toFloat().coerceIn(-20f, 20f)
                val q = b.optDouble("q", 1.41).toFloat().coerceIn(0.1f, 18f)
                // Poweramp type 0 = Preamp / global gain; 3 = Peaking, 4 = LowPass, 5 = HighPass, 6 = LowShelf, 7 = HighShelf
                if (b.optString("type").equals("preamp", ignoreCase = true) || (typeInt == 0 && freq <= 1f)) {
                    preamp = gain.coerceIn(-18f, 18f)
                    continue
                }
                if (freq < 20f || freq > 20000f) continue
                val ft =
                    when (typeInt) {
                        6 -> FilterType.LOW_SHELF
                        7 -> FilterType.HIGH_SHELF
                        4 -> FilterType.LOW_PASS
                        5 -> FilterType.HIGH_PASS
                        else -> FilterType.PEAKING
                    }
                filters.add(
                    ParametricFilter(
                        id = filters.size + 1,
                        enabled = true,
                        type = ft,
                        frequencyHz = freq,
                        gainDb = gain,
                        q = q,
                    )
                )
            }
            if (filters.isEmpty()) return null
            val name = rootObj.optString("name", fallbackName).ifBlank { fallbackName }
            Eq314Preset(
                name = name,
                isBuiltIn = false,
                preampDb = preamp,
                filters = filters.take(16),
                graphicGainsDb = List(ISO_31_FREQUENCIES.size) { 0f },
            )
        }.getOrNull()

    private fun interpolatePairs(sorted: List<Pair<Float, Float>>, freqHz: Float): Float {
        if (freqHz <= sorted.first().first) return sorted.first().second
        if (freqHz >= sorted.last().first) return sorted.last().second
        val logF = ln(freqHz.toDouble())
        for (i in 0 until sorted.lastIndex) {
            val (f0, g0) = sorted[i]
            val (f1, g1) = sorted[i + 1]
            if (freqHz <= f1) {
                val denom = ln(f1.toDouble()) - ln(f0.toDouble())
                val t = if (abs(denom) < 1e-6) 0f else ((logF - ln(f0.toDouble())) / denom).toFloat().coerceIn(0f, 1f)
                return g0 + (g1 - g0) * t
            }
        }
        return sorted.last().second
    }

    fun toJson(state: Eq314State): JSONObject =
        JSONObject().apply {
            put("enabled", state.enabled)
            put("mode", state.mode.name)
            put("graphicResolution", state.graphicResolution.name)
            put("preampDb", state.preampDb.toDouble())
            put("loudnessGainMb", state.loudnessGainMb)
            put("bassBoostStrength", state.bassBoostStrength)
            put("virtualizerStrength", state.virtualizerStrength)
            put("activePresetName", state.activePresetName)
            put("mbcEnabled", state.mbcEnabled)
            put("activeSlot", state.activeSlot.name)
            put("visualizerEnabled", state.visualizerEnabled)
            put("autoReclaimSession0", state.autoReclaimSession0)
            put("perOutputAutoSwitch", state.perOutputAutoSwitch)

            put("parametricFilters", filtersToJson(state.parametricFilters))
            put(
                "graphicGainsDb",
                JSONArray().apply { state.graphicGainsDb.forEach { put(it.toDouble()) } },
            )

            put(
                "slotB",
                JSONObject().apply {
                    put("mode", state.slotB.mode.name)
                    put("preampDb", state.slotB.preampDb.toDouble())
                    put("activePresetName", state.slotB.activePresetName)
                    put("parametricFilters", filtersToJson(state.slotB.parametricFilters))
                    put(
                        "graphicGainsDb",
                        JSONArray().apply { state.slotB.graphicGainsDb.forEach { put(it.toDouble()) } },
                    )
                },
            )

            put(
                "outputPresets",
                JSONObject().apply {
                    state.outputPresets.forEach { (k, v) -> put(k, v) }
                },
            )

            put(
                "mbcBands",
                JSONArray().apply {
                    state.mbcBands.forEach { b ->
                        put(
                            JSONObject().apply {
                                put("index", b.index)
                                put("name", b.name)
                                put("enabled", b.enabled)
                                put("cutoffHz", b.cutoffHz.toDouble())
                                put("attackMs", b.attackMs.toDouble())
                                put("releaseMs", b.releaseMs.toDouble())
                                put("ratio", b.ratio.toDouble())
                                put("thresholdDb", b.thresholdDb.toDouble())
                                put("kneeWidthDb", b.kneeWidthDb.toDouble())
                                put("noiseGateThresholdDb", b.noiseGateThresholdDb.toDouble())
                                put("expanderRatio", b.expanderRatio.toDouble())
                                put("preGainDb", b.preGainDb.toDouble())
                                put("postGainDb", b.postGainDb.toDouble())
                            }
                        )
                    }
                },
            )

            put(
                "limiter",
                JSONObject().apply {
                    put("enabled", state.limiter.enabled)
                    put("attackMs", state.limiter.attackMs.toDouble())
                    put("releaseMs", state.limiter.releaseMs.toDouble())
                    put("ratio", state.limiter.ratio.toDouble())
                    put("thresholdDb", state.limiter.thresholdDb.toDouble())
                    put("postGainDb", state.limiter.postGainDb.toDouble())
                },
            )

            put(
                "reverb",
                JSONObject().apply {
                    put("enabled", state.reverb.enabled)
                    put("roomLevelMb", state.reverb.roomLevelMb)
                    put("decayTimeMs", state.reverb.decayTimeMs)
                    put("diffusionPermille", state.reverb.diffusionPermille)
                    put("densityPermille", state.reverb.densityPermille)
                },
            )

            put(
                "balance",
                JSONObject().apply {
                    put("balance", state.balance.balance.toDouble())
                    put("leftTrimDb", state.balance.leftTrimDb.toDouble())
                    put("rightTrimDb", state.balance.rightTrimDb.toDouble())
                },
            )

            put(
                "customPresets",
                JSONArray().apply {
                    state.customPresets.forEach { p ->
                        put(
                            JSONObject().apply {
                                put("name", p.name)
                                put("preampDb", p.preampDb.toDouble())
                                put("filters", filtersToJson(p.filters))
                                put(
                                    "graphicGainsDb",
                                    JSONArray().apply { p.graphicGainsDb.forEach { put(it.toDouble()) } },
                                )
                            }
                        )
                    }
                },
            )
        }

    fun fromJson(obj: JSONObject, fallback: Eq314State = Eq314State()): Eq314State {
        val mode = runCatching { Eq314Mode.valueOf(obj.optString("mode", fallback.mode.name)) }.getOrDefault(fallback.mode)
        val res =
            runCatching {
                GraphicResolution.valueOf(obj.optString("graphicResolution", fallback.graphicResolution.name))
            }.getOrDefault(fallback.graphicResolution)
        val activeSlot =
            runCatching { Eq314Slot.valueOf(obj.optString("activeSlot", fallback.activeSlot.name)) }
                .getOrDefault(fallback.activeSlot)

        val filters = parseFilters(obj.optJSONArray("parametricFilters"), fallback.parametricFilters)
        val graphic = parseGraphic(obj.optJSONArray("graphicGainsDb"), fallback.graphicGainsDb)

        val slotB =
            obj.optJSONObject("slotB")?.let { sb ->
                Eq314SlotSnapshot(
                    mode = runCatching { Eq314Mode.valueOf(sb.optString("mode", Eq314Mode.PARAMETRIC.name)) }
                        .getOrDefault(Eq314Mode.PARAMETRIC),
                    preampDb = sb.optDouble("preampDb", 0.0).toFloat().coerceIn(-18f, 18f),
                    parametricFilters = parseFilters(sb.optJSONArray("parametricFilters"), defaultParametricFilters()),
                    graphicGainsDb = parseGraphic(sb.optJSONArray("graphicGainsDb"), List(ISO_31_FREQUENCIES.size) { 0f }),
                    activePresetName = sb.optString("activePresetName", "Flat"),
                )
            } ?: fallback.slotB

        val outputPresets =
            obj.optJSONObject("outputPresets")?.let { op ->
                buildMap {
                    val keys = op.keys()
                    while (keys.hasNext()) {
                        val k = keys.next()
                        val v = op.optString(k, "")
                        if (v.isNotBlank()) put(k, v)
                    }
                }
            } ?: fallback.outputPresets

        val mbcArr = obj.optJSONArray("mbcBands")
        val mbcBands =
            if (mbcArr != null && mbcArr.length() == 4) {
                (0 until 4).map { idx ->
                    val o = mbcArr.getJSONObject(idx)
                    val def = defaultMbcBands()[idx]
                    MbcBandConfig(
                        index = idx,
                        name = o.optString("name", def.name),
                        enabled = o.optBoolean("enabled", def.enabled),
                        cutoffHz = o.optDouble("cutoffHz", def.cutoffHz.toDouble()).toFloat().coerceIn(40f, 20000f),
                        attackMs = o.optDouble("attackMs", def.attackMs.toDouble()).toFloat().coerceIn(1f, 200f),
                        releaseMs = o.optDouble("releaseMs", def.releaseMs.toDouble()).toFloat().coerceIn(10f, 1000f),
                        ratio = o.optDouble("ratio", def.ratio.toDouble()).toFloat().coerceIn(1f, 20f),
                        thresholdDb = o.optDouble("thresholdDb", def.thresholdDb.toDouble()).toFloat().coerceIn(-60f, 0f),
                        kneeWidthDb = o.optDouble("kneeWidthDb", def.kneeWidthDb.toDouble()).toFloat().coerceIn(0f, 24f),
                        noiseGateThresholdDb = o.optDouble("noiseGateThresholdDb", def.noiseGateThresholdDb.toDouble()).toFloat().coerceIn(-90f, -20f),
                        expanderRatio = o.optDouble("expanderRatio", def.expanderRatio.toDouble()).toFloat().coerceIn(1f, 10f),
                        preGainDb = o.optDouble("preGainDb", def.preGainDb.toDouble()).toFloat().coerceIn(-12f, 12f),
                        postGainDb = o.optDouble("postGainDb", def.postGainDb.toDouble()).toFloat().coerceIn(-12f, 12f),
                    )
                }
            } else {
                fallback.mbcBands
            }

        val limObj = obj.optJSONObject("limiter")
        val limiter =
            if (limObj != null) {
                LimiterConfig(
                    enabled = limObj.optBoolean("enabled", fallback.limiter.enabled),
                    attackMs = limObj.optDouble("attackMs", fallback.limiter.attackMs.toDouble()).toFloat().coerceIn(0.1f, 50f),
                    releaseMs = limObj.optDouble("releaseMs", fallback.limiter.releaseMs.toDouble()).toFloat().coerceIn(10f, 500f),
                    ratio = limObj.optDouble("ratio", fallback.limiter.ratio.toDouble()).toFloat().coerceIn(1f, 20f),
                    thresholdDb = limObj.optDouble("thresholdDb", fallback.limiter.thresholdDb.toDouble()).toFloat().coerceIn(-24f, 0f),
                    postGainDb = limObj.optDouble("postGainDb", fallback.limiter.postGainDb.toDouble()).toFloat().coerceIn(-12f, 12f),
                )
            } else {
                fallback.limiter
            }

        val revObj = obj.optJSONObject("reverb")
        val reverb =
            if (revObj != null) {
                ReverbConfig(
                    enabled = revObj.optBoolean("enabled", fallback.reverb.enabled),
                    roomLevelMb = revObj.optInt("roomLevelMb", fallback.reverb.roomLevelMb).coerceIn(-6000, 0),
                    decayTimeMs = revObj.optInt("decayTimeMs", fallback.reverb.decayTimeMs).coerceIn(100, 6000),
                    diffusionPermille = revObj.optInt("diffusionPermille", fallback.reverb.diffusionPermille).coerceIn(0, 1000),
                    densityPermille = revObj.optInt("densityPermille", fallback.reverb.densityPermille).coerceIn(0, 1000),
                )
            } else {
                fallback.reverb
            }

        val balObj = obj.optJSONObject("balance")
        val balance =
            if (balObj != null) {
                ChannelBalanceConfig(
                    balance = balObj.optDouble("balance", fallback.balance.balance.toDouble()).toFloat().coerceIn(-1f, 1f),
                    leftTrimDb = balObj.optDouble("leftTrimDb", fallback.balance.leftTrimDb.toDouble()).toFloat().coerceIn(-12f, 6f),
                    rightTrimDb = balObj.optDouble("rightTrimDb", fallback.balance.rightTrimDb.toDouble()).toFloat().coerceIn(-12f, 6f),
                )
            } else {
                fallback.balance
            }

        val customArr = obj.optJSONArray("customPresets")
        val customPresets =
            if (customArr != null) {
                (0 until customArr.length()).mapNotNull { i ->
                    val po = customArr.optJSONObject(i) ?: return@mapNotNull null
                    val pname = po.optString("name", "").trim()
                    if (pname.isEmpty()) return@mapNotNull null
                    Eq314Preset(
                        name = pname,
                        isBuiltIn = false,
                        preampDb = po.optDouble("preampDb", 0.0).toFloat().coerceIn(-18f, 18f),
                        filters = parseFilters(po.optJSONArray("filters"), defaultParametricFilters()),
                        graphicGainsDb = parseGraphic(po.optJSONArray("graphicGainsDb"), List(ISO_31_FREQUENCIES.size) { 0f }),
                    )
                }
            } else {
                fallback.customPresets
            }

        return fallback.copy(
            enabled = obj.optBoolean("enabled", fallback.enabled),
            mode = mode,
            graphicResolution = res,
            preampDb = obj.optDouble("preampDb", fallback.preampDb.toDouble()).toFloat().coerceIn(-18f, 18f),
            loudnessGainMb = obj.optInt("loudnessGainMb", fallback.loudnessGainMb).coerceIn(0, 1500),
            bassBoostStrength = obj.optInt("bassBoostStrength", fallback.bassBoostStrength).coerceIn(0, 1000),
            virtualizerStrength = obj.optInt("virtualizerStrength", fallback.virtualizerStrength).coerceIn(0, 1000),
            parametricFilters = filters,
            graphicGainsDb = graphic,
            mbcEnabled = obj.optBoolean("mbcEnabled", fallback.mbcEnabled),
            mbcBands = mbcBands,
            limiter = limiter,
            reverb = reverb,
            balance = balance,
            activePresetName = obj.optString("activePresetName", fallback.activePresetName),
            customPresets = customPresets,
            activeSlot = activeSlot,
            slotB = slotB,
            visualizerEnabled = obj.optBoolean("visualizerEnabled", fallback.visualizerEnabled),
            autoReclaimSession0 = obj.optBoolean("autoReclaimSession0", fallback.autoReclaimSession0),
            perOutputAutoSwitch = obj.optBoolean("perOutputAutoSwitch", fallback.perOutputAutoSwitch),
            outputPresets = outputPresets,
        )
    }

    private fun filtersToJson(filters: List<ParametricFilter>): JSONArray =
        JSONArray().apply {
            filters.forEach { f ->
                put(
                    JSONObject().apply {
                        put("id", f.id)
                        put("enabled", f.enabled)
                        put("type", f.type.name)
                        put("frequencyHz", f.frequencyHz.toDouble())
                        put("gainDb", f.gainDb.toDouble())
                        put("q", f.q.toDouble())
                    }
                )
            }
        }

    private fun parseFilters(arr: JSONArray?, fallback: List<ParametricFilter>): List<ParametricFilter> {
        if (arr == null || arr.length() == 0) return fallback
        return (0 until arr.length()).mapNotNull { i ->
            val fo = arr.optJSONObject(i) ?: return@mapNotNull null
            ParametricFilter(
                id = fo.optInt("id", i + 1),
                enabled = fo.optBoolean("enabled", true),
                type = runCatching { FilterType.valueOf(fo.optString("type", FilterType.PEAKING.name)) }
                    .getOrDefault(FilterType.PEAKING),
                frequencyHz = fo.optDouble("frequencyHz", 1000.0).toFloat().coerceIn(20f, 20000f),
                gainDb = fo.optDouble("gainDb", 0.0).toFloat().coerceIn(-20f, 20f),
                q = fo.optDouble("q", 1.41).toFloat().coerceIn(0.1f, 18f),
            )
        }.ifEmpty { fallback }
    }

    private fun parseGraphic(arr: JSONArray?, fallback: List<Float>): List<Float> {
        if (arr == null || arr.length() != ISO_31_FREQUENCIES.size) return fallback
        return List(ISO_31_FREQUENCIES.size) { i ->
            arr.optDouble(i, 0.0).toFloat().coerceIn(-20f, 20f)
        }
    }
}
