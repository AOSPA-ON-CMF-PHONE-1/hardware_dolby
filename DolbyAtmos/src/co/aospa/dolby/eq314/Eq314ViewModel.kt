/*
 * Copyright (C) 2026 Paranoid Android
 *
 * SPDX-License-Identifier: Apache-2.0
 */

package co.aospa.dolby.eq314

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.CreationExtras
import co.aospa.dolby.data.autoeq.AutoEqRepository
import co.aospa.dolby.data.autoeq.IndexEntry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import kotlin.math.roundToInt

class Eq314ViewModel(application: Application) : AndroidViewModel(application) {

    private val engine = Eq314AudioEngine.getInstance(application)
    private val autoEqRepo = AutoEqRepository(application)

    val state: StateFlow<Eq314State> = engine.state
    val telemetry: StateFlow<Eq314LiveTelemetry> = engine.telemetry

    private val _autoEqResults = MutableStateFlow<List<IndexEntry>>(emptyList())
    val autoEqResults: StateFlow<List<IndexEntry>> = _autoEqResults.asStateFlow()

    private val _autoEqLoading = MutableStateFlow(false)
    val autoEqLoading: StateFlow<Boolean> = _autoEqLoading.asStateFlow()

    private var autoEqInitialized = false

    fun setVisualizerVisible(visible: Boolean) = engine.setVisualizerActive(visible)

    fun setVisualizerEnabled(enabled: Boolean) {
        engine.updateState { it.copy(visualizerEnabled = enabled) }
        engine.setVisualizerActive(enabled)
    }

    fun setAutoReclaimSession0(enabled: Boolean) =
        engine.updateState { it.copy(autoReclaimSession0 = enabled) }

    fun setPerOutputAutoSwitch(enabled: Boolean) =
        engine.updateState { it.copy(perOutputAutoSwitch = enabled) }

    fun bindCurrentOutputToActivePreset() =
        engine.updateState { s ->
            val updated = s.outputPresets.toMutableMap()
            updated[s.currentOutputRoute.key] = s.activePresetName
            s.copy(outputPresets = updated)
        }

    fun setEnabled(enabled: Boolean) = engine.updateState { it.copy(enabled = enabled) }

    fun setMode(mode: Eq314Mode) = engine.updateState { it.copy(mode = mode) }

    fun setGraphicResolution(res: GraphicResolution) =
        engine.updateState { it.copy(graphicResolution = res) }

    fun setPreampDb(preampDb: Float) =
        engine.updateState { it.copy(preampDb = preampDb.coerceIn(-18f, 18f)) }

    fun autoPreamp() =
        engine.updateState { s ->
            val maxPeak = BiquadMath.sample64BandGains(s, parametricOnly = false).maxOrNull() ?: 0f
            val target = if (maxPeak > 0.2f) ((-maxPeak - 0.5f) * 2f).roundToInt() / 2f else 0f
            s.copy(preampDb = target.coerceIn(-18f, 0f))
        }

    fun switchSlot(target: Eq314Slot) =
        engine.updateState { s ->
            if (s.activeSlot == target) return@updateState s
            val currentSnapshot =
                Eq314SlotSnapshot(
                    mode = s.mode,
                    preampDb = s.preampDb,
                    parametricFilters = s.parametricFilters,
                    graphicGainsDb = s.graphicGainsDb,
                    activePresetName = s.activePresetName,
                )
            val incoming = s.slotB
            s.copy(
                activeSlot = target,
                mode = incoming.mode,
                preampDb = incoming.preampDb,
                parametricFilters = incoming.parametricFilters,
                graphicGainsDb = incoming.graphicGainsDb,
                activePresetName = incoming.activePresetName,
                slotB = currentSnapshot,
            )
        }

    fun copyActiveToOtherSlot() =
        engine.updateState { s ->
            s.copy(
                slotB =
                    Eq314SlotSnapshot(
                        mode = s.mode,
                        preampDb = s.preampDb,
                        parametricFilters = s.parametricFilters,
                        graphicGainsDb = s.graphicGainsDb,
                        activePresetName = s.activePresetName,
                    )
            )
        }

    fun setLoudnessGainMb(gainMb: Int) =
        engine.updateState { it.copy(loudnessGainMb = gainMb.coerceIn(0, 1500)) }

    fun setBassBoostStrength(strength: Int) =
        engine.updateState { it.copy(bassBoostStrength = strength.coerceIn(0, 1000)) }

    fun setVirtualizerStrength(strength: Int) =
        engine.updateState { it.copy(virtualizerStrength = strength.coerceIn(0, 1000)) }

    fun updateParametricFilter(filter: ParametricFilter) =
        engine.updateState { s ->
            s.copy(
                parametricFilters = s.parametricFilters.map { if (it.id == filter.id) filter else it },
                activePresetName = "Custom",
            )
        }

    fun addParametricFilter() =
        engine.updateState { s ->
            if (s.parametricFilters.size >= 16) return@updateState s
            val nextId = (s.parametricFilters.maxOfOrNull { it.id } ?: 0) + 1
            s.copy(
                parametricFilters =
                    s.parametricFilters +
                        ParametricFilter(
                            id = nextId,
                            enabled = true,
                            type = FilterType.PEAKING,
                            frequencyHz = 1000f,
                            gainDb = 0f,
                            q = 1.41f,
                        ),
                activePresetName = "Custom",
            )
        }

    fun removeParametricFilter(id: Int) =
        engine.updateState { s ->
            if (s.parametricFilters.size <= 1) return@updateState s
            s.copy(
                parametricFilters = s.parametricFilters.filterNot { it.id == id },
                activePresetName = "Custom",
            )
        }

    fun setGraphicBandGain(index31: Int, gainDb: Float) =
        engine.updateState { s ->
            if (index31 !in ISO_31_FREQUENCIES.indices) return@updateState s
            val mutable = s.graphicGainsDb.toMutableList()
            mutable[index31] = gainDb.coerceIn(-20f, 20f)
            s.copy(graphicGainsDb = mutable, activePresetName = "Custom")
        }

    fun resetEqGains() =
        engine.updateState { s ->
            s.copy(
                preampDb = 0f,
                parametricFilters = s.parametricFilters.map { it.copy(gainDb = 0f) },
                graphicGainsDb = List(ISO_31_FREQUENCIES.size) { 0f },
                activePresetName = "Flat",
            )
        }

    fun applyPreset(preset: Eq314Preset) =
        engine.updateState { s ->
            val updatedOutputs =
                if (s.perOutputAutoSwitch) s.outputPresets + (s.currentOutputRoute.key to preset.name)
                else s.outputPresets
            s.copy(
                preampDb = preset.preampDb,
                parametricFilters =
                    if (preset.filters.isNotEmpty()) preset.filters else s.parametricFilters,
                graphicGainsDb =
                    if (preset.graphicGainsDb.size == ISO_31_FREQUENCIES.size) preset.graphicGainsDb
                    else List(ISO_31_FREQUENCIES.size) { 0f },
                activePresetName = preset.name,
                outputPresets = updatedOutputs,
            )
        }

    fun saveCustomPreset(name: String): Boolean {
        val clean = name.trim()
        if (clean.isEmpty()) return false
        engine.updateState { s ->
            val preset =
                Eq314Preset(
                    name = clean,
                    isBuiltIn = false,
                    preampDb = s.preampDb,
                    filters = s.parametricFilters,
                    graphicGainsDb = s.graphicGainsDb,
                )
            val updated = s.customPresets.filterNot { it.name.equals(clean, ignoreCase = true) } + preset
            val updatedOutputs =
                if (s.perOutputAutoSwitch) s.outputPresets + (s.currentOutputRoute.key to clean)
                else s.outputPresets
            s.copy(customPresets = updated, activePresetName = clean, outputPresets = updatedOutputs)
        }
        return true
    }

    fun deleteCustomPreset(name: String) =
        engine.updateState { s ->
            s.copy(
                customPresets = s.customPresets.filterNot { it.name == name },
                activePresetName = if (s.activePresetName == name) "Custom" else s.activePresetName,
            )
        }

    fun setMbcEnabled(enabled: Boolean) = engine.updateState { it.copy(mbcEnabled = enabled) }

    fun updateMbcBand(band: MbcBandConfig) =
        engine.updateState { s ->
            s.copy(mbcBands = s.mbcBands.map { if (it.index == band.index) band else it })
        }

    fun updateLimiter(limiter: LimiterConfig) = engine.updateState { it.copy(limiter = limiter) }

    fun updateReverb(reverb: ReverbConfig) = engine.updateState { it.copy(reverb = reverb) }

    fun updateBalance(balance: ChannelBalanceConfig) =
        engine.updateState { it.copy(balance = balance) }

    fun exportApoText(): String = Eq314ApoCodec.exportApo(state.value)

    fun exportWaveletText(): String = Eq314ApoCodec.exportWaveletGraphicEq(state.value)

    fun importApoText(text: String, name: String = "Imported APO"): Boolean {
        val preset = Eq314ApoCodec.importApo(text, name) ?: return false
        val hasOnlyGraphic =
            text.contains("GraphicEQ:", ignoreCase = true) && !text.contains("Filter ", ignoreCase = true)
        engine.updateState { s ->
            val updatedPresets =
                s.customPresets.filterNot { it.name.equals(preset.name, ignoreCase = true) } + preset
            s.copy(
                enabled = true,
                mode = if (hasOnlyGraphic) Eq314Mode.GRAPHIC else Eq314Mode.PARAMETRIC,
                graphicResolution = if (hasOnlyGraphic) GraphicResolution.BANDS_31 else s.graphicResolution,
                preampDb = preset.preampDb,
                parametricFilters = preset.filters,
                graphicGainsDb = preset.graphicGainsDb,
                activePresetName = preset.name,
                customPresets = updatedPresets,
            )
        }
        return true
    }

    fun generateAndApplyCustomEq(
        rawMeasurement: String,
        target: TargetCurveKind,
        presetName: String,
        bandCount: Int,
        maxGainDb: Float,
        bassPrefDb: Float,
        treblePrefDb: Float,
    ): Boolean {
        val pts = Eq314CustomGenerator.parseFrequencyCurve(rawMeasurement)
        val generated =
            Eq314CustomGenerator.generatePreset(
                measurementPoints = pts,
                target = target,
                presetName = presetName,
                bandCount = bandCount,
                maxGainDb = maxGainDb,
                bassPreferenceDb = bassPrefDb,
                treblePreferenceDb = treblePrefDb,
            ) ?: return false
        engine.updateState { s ->
            val updatedPresets =
                s.customPresets.filterNot { it.name.equals(generated.name, ignoreCase = true) } + generated
            s.copy(
                enabled = true,
                mode = Eq314Mode.PARAMETRIC,
                preampDb = generated.preampDb,
                parametricFilters = generated.filters,
                activePresetName = generated.name,
                customPresets = updatedPresets,
            )
        }
        return true
    }

    fun initAutoEq(query: String = "") {
        viewModelScope.launch {
            _autoEqLoading.value = true
            runCatching {
                if (!autoEqInitialized) {
                    autoEqRepo.initialize()
                    autoEqInitialized = true
                }
                val hits = withContext(Dispatchers.IO) { autoEqRepo.search(query) }
                _autoEqResults.value = hits.take(80)
            }
            _autoEqLoading.value = false
        }
    }

    fun searchAutoEq(query: String) {
        viewModelScope.launch(Dispatchers.IO) {
            val hits = autoEqRepo.search(query)
            _autoEqResults.value = hits.take(80)
        }
    }

    fun applyAutoEqEntry(entry: IndexEntry, onComplete: (Boolean, String) -> Unit) {
        viewModelScope.launch {
            _autoEqLoading.value = true
            val profile = runCatching { autoEqRepo.getProfile(entry.id) }.getOrNull()
            _autoEqLoading.value = false
            if (profile == null || profile.graphicEq.isBlank()) {
                onComplete(false, "Failed to download ${entry.name}")
                return@launch
            }
            val raw =
                buildString {
                    profile.preamp?.let { appendLine("Preamp: $it dB") }
                    val geq = profile.graphicEq.trim()
                    if (geq.startsWith("GraphicEQ:", ignoreCase = true)) appendLine(geq)
                    else appendLine("GraphicEQ: $geq")
                }
            val ok = importApoText(raw, "AutoEq · ${profile.name}")
            onComplete(ok, if (ok) "Applied ${profile.name}" else "Invalid AutoEq curve")
        }
    }

    fun exportJson(): JSONObject = Eq314ApoCodec.toJson(state.value)

    fun importJson(obj: JSONObject) {
        val parsed = Eq314ApoCodec.fromJson(obj, state.value)
        engine.replaceState(parsed)
    }

    override fun onCleared() {
        engine.setVisualizerActive(false)
        super.onCleared()
    }

    companion object {
        val Factory: ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>, extras: CreationExtras): T {
                    val app =
                        checkNotNull(
                            extras[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY]
                        )
                    return Eq314ViewModel(app) as T
                }
            }
    }
}
