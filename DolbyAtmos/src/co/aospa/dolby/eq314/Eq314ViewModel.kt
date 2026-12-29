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
import androidx.lifecycle.viewmodel.CreationExtras
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONObject

class Eq314ViewModel(application: Application) : AndroidViewModel(application) {

    private val engine = Eq314AudioEngine.getInstance(application)
    val state: StateFlow<Eq314State> = engine.state

    fun setEnabled(enabled: Boolean) = engine.updateState { it.copy(enabled = enabled) }

    fun setMode(mode: Eq314Mode) = engine.updateState { it.copy(mode = mode) }

    fun setGraphicResolution(res: GraphicResolution) =
        engine.updateState { it.copy(graphicResolution = res) }

    fun setPreampDb(preampDb: Float) =
        engine.updateState { it.copy(preampDb = preampDb.coerceIn(-18f, 18f)) }

    fun autoPreamp() =
        engine.updateState { s ->
            val maxPeak = BiquadMath.sample31BandGains(s).maxOrNull() ?: 0f
            val target = if (maxPeak > 0.2f) (-maxPeak - 0.5f).coerceIn(-18f, 0f) else 0f
            s.copy(preampDb = target)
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
            s.copy(
                preampDb = preset.preampDb,
                parametricFilters =
                    if (preset.filters.isNotEmpty()) preset.filters else s.parametricFilters,
                graphicGainsDb =
                    if (preset.graphicGainsDb.size == ISO_31_FREQUENCIES.size) preset.graphicGainsDb
                    else List(ISO_31_FREQUENCIES.size) { 0f },
                activePresetName = preset.name,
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
            s.copy(customPresets = updated, activePresetName = clean)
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

    fun importApoText(text: String, name: String = "Imported APO"): Boolean {
        val preset = Eq314ApoCodec.importApo(text, name) ?: return false
        engine.updateState { s ->
            val updatedPresets =
                s.customPresets.filterNot { it.name.equals(preset.name, ignoreCase = true) } + preset
            s.copy(
                enabled = true,
                preampDb = preset.preampDb,
                parametricFilters = preset.filters,
                graphicGainsDb = preset.graphicGainsDb,
                activePresetName = preset.name,
                customPresets = updatedPresets,
            )
        }
        return true
    }

    fun exportJson(): JSONObject = Eq314ApoCodec.toJson(state.value)

    fun importJson(obj: JSONObject) {
        val parsed = Eq314ApoCodec.fromJson(obj, state.value)
        engine.replaceState(parsed)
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
