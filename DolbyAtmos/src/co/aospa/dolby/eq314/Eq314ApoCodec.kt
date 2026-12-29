/*
 * Copyright (C) 2026 Paranoid Android
 *
 * SPDX-License-Identifier: Apache-2.0
 */

package co.aospa.dolby.eq314

import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

/**
 * EqualizerAPO (.txt) and JSON serializer/parser for Equalizer314 Studio presets and full DSP
 * configurations. Compatible with AutoEq, Squig.link, Peace/EqualizerAPO, and desktop APO files.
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
        sb.appendLine("# Exported by Dolby Atmos · Equalizer314 Studio (AOSPA CMF Phone 1)")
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

    /**
     * Parses an EqualizerAPO `.txt` string (both parametric `Filter N:` and `GraphicEQ:` lines)
     * into an updated [Eq314Preset]. Returns null if no valid directives were found.
     */
    fun importApo(text: String, presetName: String = "Imported APO"): Eq314Preset? {
        var preamp = 0f
        val filters = mutableListOf<ParametricFilter>()
        val graphicGains = MutableList(ISO_31_FREQUENCIES.size) { 0f }
        var foundAnything = false

        for (rawLine in text.lineSequence()) {
            val line = rawLine.trim()
            if (line.isEmpty() || line.startsWith("#")) continue

            PREAMP_REGEX.find(line)?.let { m ->
                preamp = m.groupValues[1].toFloatOrNull()?.coerceIn(-18f, 18f) ?: 0f
                foundAnything = true
                continue
            }

            FILTER_REGEX.find(line)?.let { m ->
                val enabled = m.groupValues[1].equals("ON", ignoreCase = true)
                val code = m.groupValues[2].uppercase(Locale.US)
                val type =
                    when (code) {
                        "LSC", "LS" -> FilterType.LOW_SHELF
                        "HSC", "HS" -> FilterType.HIGH_SHELF
                        "LPQ", "LP" -> FilterType.LOW_PASS
                        "HPQ", "HP" -> FilterType.HIGH_PASS
                        "NO" -> FilterType.NOTCH
                        "BP" -> FilterType.BAND_PASS
                        else -> FilterType.PEAKING
                    }
                val fc = m.groupValues[3].toFloatOrNull()?.coerceIn(20f, 20000f) ?: 1000f
                val gain = m.groupValues[4].toFloatOrNull()?.coerceIn(-20f, 20f) ?: 0f
                val q = m.groupValues[5].toFloatOrNull()?.coerceIn(0.1f, 12f) ?: 1.41f
                filters.add(
                    ParametricFilter(
                        id = filters.size + 1,
                        enabled = enabled,
                        type = type,
                        frequencyHz = fc,
                        gainDb = gain,
                        q = q,
                    )
                )
                foundAnything = true
                continue
            }

            if (line.startsWith("GraphicEQ:", ignoreCase = true)) {
                val pairs =
                    line.substringAfter(":")
                        .split(";")
                        .mapNotNull { entry ->
                            val parts = entry.trim().split(Regex("\\s+"))
                            if (parts.size >= 2) {
                                val f = parts[0].toFloatOrNull()
                                val g = parts[1].toFloatOrNull()
                                if (f != null && g != null) f to g else null
                            } else null
                        }
                        .sortedBy { it.first }
                if (pairs.isNotEmpty()) {
                    for (i in ISO_31_FREQUENCIES.indices) {
                        val targetF = ISO_31_FREQUENCIES[i]
                        // Nearest/linear interpolation from GraphicEQ pairs
                        val nearest =
                            when {
                                targetF <= pairs.first().first -> pairs.first().second
                                targetF >= pairs.last().first -> pairs.last().second
                                else -> {
                                    var res = 0f
                                    for (j in 0 until pairs.lastIndex) {
                                        val (f0, g0) = pairs[j]
                                        val (f1, g1) = pairs[j + 1]
                                        if (targetF <= f1) {
                                            val t = if (f1 > f0) (targetF - f0) / (f1 - f0) else 0f
                                            res = g0 + (g1 - g0) * t
                                            break
                                        }
                                    }
                                    res
                                }
                            }
                        graphicGains[i] = nearest.coerceIn(-20f, 20f)
                    }
                    foundAnything = true
                }
            }
        }

        if (!foundAnything) return null
        return Eq314Preset(
            name = presetName,
            isBuiltIn = false,
            preampDb = preamp,
            filters = if (filters.isNotEmpty()) filters else defaultParametricFilters(),
            graphicGainsDb = graphicGains,
        )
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

            put(
                "parametricFilters",
                JSONArray().apply {
                    state.parametricFilters.forEach { f ->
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
                },
            )

            put(
                "graphicGainsDb",
                JSONArray().apply {
                    state.graphicGainsDb.forEach { put(it.toDouble()) }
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
                                put(
                                    "filters",
                                    JSONArray().apply {
                                        p.filters.forEach { f ->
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
                                    },
                                )
                                put(
                                    "graphicGainsDb",
                                    JSONArray().apply {
                                        p.graphicGainsDb.forEach { put(it.toDouble()) }
                                    },
                                )
                            }
                        )
                    }
                },
            )
        }

    fun fromJson(obj: JSONObject, fallback: Eq314State = Eq314State()): Eq314State {
        fun parseFilters(arr: JSONArray?): List<ParametricFilter> {
            if (arr == null || arr.length() == 0) return fallback.parametricFilters
            return buildList {
                for (i in 0 until arr.length()) {
                    val f = arr.optJSONObject(i) ?: continue
                    val type =
                        runCatching { FilterType.valueOf(f.optString("type", "PEAKING")) }
                            .getOrDefault(FilterType.PEAKING)
                    add(
                        ParametricFilter(
                            id = f.optInt("id", i + 1),
                            enabled = f.optBoolean("enabled", true),
                            type = type,
                            frequencyHz = f.optDouble("frequencyHz", 1000.0).toFloat().coerceIn(20f, 20000f),
                            gainDb = f.optDouble("gainDb", 0.0).toFloat().coerceIn(-20f, 20f),
                            q = f.optDouble("q", 1.41).toFloat().coerceIn(0.1f, 12f),
                        )
                    )
                }
            }
        }

        fun parseGains(arr: JSONArray?): List<Float> {
            if (arr == null || arr.length() != ISO_31_FREQUENCIES.size) {
                return List(ISO_31_FREQUENCIES.size) { 0f }
            }
            return List(ISO_31_FREQUENCIES.size) { idx ->
                arr.optDouble(idx, 0.0).toFloat().coerceIn(-20f, 20f)
            }
        }

        val mbcArr = obj.optJSONArray("mbcBands")
        val mbcBands =
            if (mbcArr != null && mbcArr.length() == 4) {
                List(4) { i ->
                    val b = mbcArr.optJSONObject(i)
                    val def = defaultMbcBands()[i]
                    if (b == null) def
                    else MbcBandConfig(
                        index = i,
                        name = b.optString("name", def.name),
                        enabled = b.optBoolean("enabled", def.enabled),
                        cutoffHz = b.optDouble("cutoffHz", def.cutoffHz.toDouble()).toFloat().coerceIn(40f, 20000f),
                        attackMs = b.optDouble("attackMs", def.attackMs.toDouble()).toFloat().coerceIn(1f, 200f),
                        releaseMs = b.optDouble("releaseMs", def.releaseMs.toDouble()).toFloat().coerceIn(10f, 1000f),
                        ratio = b.optDouble("ratio", def.ratio.toDouble()).toFloat().coerceIn(1f, 20f),
                        thresholdDb = b.optDouble("thresholdDb", def.thresholdDb.toDouble()).toFloat().coerceIn(-60f, 0f),
                        kneeWidthDb = b.optDouble("kneeWidthDb", def.kneeWidthDb.toDouble()).toFloat().coerceIn(0f, 24f),
                        noiseGateThresholdDb = b.optDouble("noiseGateThresholdDb", def.noiseGateThresholdDb.toDouble()).toFloat().coerceIn(-90f, -20f),
                        expanderRatio = b.optDouble("expanderRatio", def.expanderRatio.toDouble()).toFloat().coerceIn(1f, 8f),
                        preGainDb = b.optDouble("preGainDb", def.preGainDb.toDouble()).toFloat().coerceIn(-12f, 12f),
                        postGainDb = b.optDouble("postGainDb", def.postGainDb.toDouble()).toFloat().coerceIn(-12f, 12f),
                    )
                }
            } else {
                fallback.mbcBands
            }

        val limObj = obj.optJSONObject("limiter")
        val limiter =
            if (limObj != null) {
                LimiterConfig(
                    enabled = limObj.optBoolean("enabled", false),
                    attackMs = limObj.optDouble("attackMs", 1.0).toFloat().coerceIn(0.5f, 50f),
                    releaseMs = limObj.optDouble("releaseMs", 60.0).toFloat().coerceIn(10f, 500f),
                    ratio = limObj.optDouble("ratio", 10.0).toFloat().coerceIn(1f, 20f),
                    thresholdDb = limObj.optDouble("thresholdDb", -1.5).toFloat().coerceIn(-30f, 0f),
                    postGainDb = limObj.optDouble("postGainDb", 0.0).toFloat().coerceIn(-12f, 12f),
                )
            } else fallback.limiter

        val revObj = obj.optJSONObject("reverb")
        val reverb =
            if (revObj != null) {
                ReverbConfig(
                    enabled = revObj.optBoolean("enabled", false),
                    roomLevelMb = revObj.optInt("roomLevelMb", -1200).coerceIn(-6000, 0),
                    decayTimeMs = revObj.optInt("decayTimeMs", 900).coerceIn(100, 6000),
                    diffusionPermille = revObj.optInt("diffusionPermille", 700).coerceIn(0, 1000),
                    densityPermille = revObj.optInt("densityPermille", 700).coerceIn(0, 1000),
                )
            } else fallback.reverb

        val balObj = obj.optJSONObject("balance")
        val balance =
            if (balObj != null) {
                ChannelBalanceConfig(
                    balance = balObj.optDouble("balance", 0.0).toFloat().coerceIn(-1f, 1f),
                    leftTrimDb = balObj.optDouble("leftTrimDb", 0.0).toFloat().coerceIn(-12f, 12f),
                    rightTrimDb = balObj.optDouble("rightTrimDb", 0.0).toFloat().coerceIn(-12f, 12f),
                )
            } else fallback.balance

        val presetsArr = obj.optJSONArray("customPresets")
        val customPresets =
            if (presetsArr != null) {
                buildList {
                    for (i in 0 until presetsArr.length()) {
                        val p = presetsArr.optJSONObject(i) ?: continue
                        val name = p.optString("name", "").trim()
                        if (name.isNotEmpty()) {
                            add(
                                Eq314Preset(
                                    name = name,
                                    isBuiltIn = false,
                                    preampDb = p.optDouble("preampDb", 0.0).toFloat().coerceIn(-18f, 18f),
                                    filters = parseFilters(p.optJSONArray("filters")),
                                    graphicGainsDb = parseGains(p.optJSONArray("graphicGainsDb")),
                                )
                            )
                        }
                    }
                }
            } else fallback.customPresets

        return Eq314State(
            enabled = obj.optBoolean("enabled", fallback.enabled),
            mode = runCatching { Eq314Mode.valueOf(obj.optString("mode", fallback.mode.name)) }.getOrDefault(fallback.mode),
            graphicResolution =
                runCatching { GraphicResolution.valueOf(obj.optString("graphicResolution", fallback.graphicResolution.name)) }
                    .getOrDefault(fallback.graphicResolution),
            preampDb = obj.optDouble("preampDb", fallback.preampDb.toDouble()).toFloat().coerceIn(-18f, 18f),
            loudnessGainMb = obj.optInt("loudnessGainMb", fallback.loudnessGainMb).coerceIn(0, 1500),
            bassBoostStrength = obj.optInt("bassBoostStrength", fallback.bassBoostStrength).coerceIn(0, 1000),
            virtualizerStrength = obj.optInt("virtualizerStrength", fallback.virtualizerStrength).coerceIn(0, 1000),
            parametricFilters = parseFilters(obj.optJSONArray("parametricFilters")),
            graphicGainsDb = parseGains(obj.optJSONArray("graphicGainsDb")),
            mbcEnabled = obj.optBoolean("mbcEnabled", fallback.mbcEnabled),
            mbcBands = mbcBands,
            limiter = limiter,
            reverb = reverb,
            balance = balance,
            activePresetName = obj.optString("activePresetName", fallback.activePresetName),
            customPresets = customPresets,
        )
    }
}
