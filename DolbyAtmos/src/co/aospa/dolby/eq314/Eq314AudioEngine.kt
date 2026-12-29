/*
 * Copyright (C) 2026 Paranoid Android
 *
 * SPDX-License-Identifier: Apache-2.0
 */

package co.aospa.dolby.eq314

import android.content.Context
import android.media.audiofx.BassBoost
import android.media.audiofx.DynamicsProcessing
import android.media.audiofx.EnvironmentalReverb
import android.media.audiofx.LoudnessEnhancer
import android.media.audiofx.Virtualizer
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject

/**
 * Clean-room Android DynamicsProcessing + AudioEffect DSP engine powering Equalizer314 Studio
 * inside Dolby Atmos on session 0 (global output mix).
 */
class Eq314AudioEngine private constructor(context: Context) {

    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private var dynamicsProcessing: DynamicsProcessing? = null
    private var loudnessEnhancer: LoudnessEnhancer? = null
    private var bassBoost: BassBoost? = null
    private var virtualizer: Virtualizer? = null
    private var environmentalReverb: EnvironmentalReverb? = null

    private val _state = MutableStateFlow(loadPersistedState())
    val state: StateFlow<Eq314State> = _state.asStateFlow()

    init {
        if (_state.value.enabled || _state.value.loudnessGainMb > 0) {
            applyToHardware(_state.value)
        }
    }

    @Synchronized
    fun updateState(transform: (Eq314State) -> Eq314State) {
        val next = transform(_state.value)
        _state.value = next
        persistState(next)
        applyToHardware(next)
    }

    @Synchronized
    fun replaceState(newState: Eq314State) {
        _state.value = newState
        persistState(newState)
        applyToHardware(newState)
    }

    @Synchronized
    fun reapplyOnBoot() {
        val current = _state.value
        if (current.enabled || current.loudnessGainMb > 0) {
            applyToHardware(current)
        }
    }

    private fun loadPersistedState(): Eq314State {
        val raw = prefs.getString(KEY_STATE_JSON, null) ?: return Eq314State()
        return runCatching { Eq314ApoCodec.fromJson(JSONObject(raw)) }
            .onFailure { Log.w(TAG, "Failed to parse persisted Eq314 state", it) }
            .getOrDefault(Eq314State())
    }

    private fun persistState(state: Eq314State) {
        runCatching {
            prefs.edit().putString(KEY_STATE_JSON, Eq314ApoCodec.toJson(state).toString()).apply()
        }.onFailure { Log.w(TAG, "Failed to persist Eq314 state", it) }
    }

    @Synchronized
    private fun applyToHardware(state: Eq314State) {
        var status = if (state.enabled) "Active · Session 0" else "Standby"
        val dpNeeded =
            state.enabled ||
                kotlin.math.abs(state.balance.balance) > 0.01f ||
                kotlin.math.abs(state.balance.leftTrimDb) > 0.01f ||
                kotlin.math.abs(state.balance.rightTrimDb) > 0.01f

        if (dpNeeded) {
            try {
                val dp = ensureDynamicsProcessing()
                val gains31 = BiquadMath.sample31BandGains(state)
                val eq =
                    DynamicsProcessing.Eq(
                        /* inUse = */ true,
                        /* enabled = */ state.enabled,
                        /* bandCount = */ ISO_31_FREQUENCIES.size,
                    )
                for (i in ISO_31_FREQUENCIES.indices) {
                    val band =
                        DynamicsProcessing.EqBand(
                            /* enabled = */ state.enabled,
                            /* cutoffFrequency = */ ISO_31_FREQUENCIES[i],
                            /* gain = */ if (state.enabled) gains31[i] else 0f,
                        )
                    eq.setBand(i, band)
                }

                val mbc =
                    DynamicsProcessing.Mbc(
                        /* inUse = */ true,
                        /* enabled = */ state.enabled && state.mbcEnabled,
                        /* bandCount = */ state.mbcBands.size,
                    )
                state.mbcBands.forEachIndexed { idx, b ->
                    mbc.setBand(
                        idx,
                        DynamicsProcessing.MbcBand(
                            /* enabled = */ state.enabled && state.mbcEnabled && b.enabled,
                            /* cutoffFrequency = */ b.cutoffHz,
                            /* attackTime = */ b.attackMs,
                            /* releaseTime = */ b.releaseMs,
                            /* ratio = */ b.ratio,
                            /* threshold = */ b.thresholdDb,
                            /* kneeWidth = */ b.kneeWidthDb,
                            /* noiseGateThreshold = */ b.noiseGateThresholdDb,
                            /* expanderRatio = */ b.expanderRatio,
                            /* preGain = */ b.preGainDb,
                            /* postGain = */ b.postGainDb,
                        ),
                    )
                }

                val lim =
                    DynamicsProcessing.Limiter(
                        /* inUse = */ true,
                        /* enabled = */ state.enabled && state.limiter.enabled,
                        /* linkGroup = */ 0,
                        /* attackTime = */ state.limiter.attackMs,
                        /* releaseTime = */ state.limiter.releaseMs,
                        /* ratio = */ state.limiter.ratio,
                        /* threshold = */ state.limiter.thresholdDb,
                        /* postGain = */ state.limiter.postGainDb,
                    )

                // Compute per-channel input gain (preamp + L/R balance + channel trim)
                val bal = state.balance.balance.coerceIn(-1f, 1f)
                val leftBalanceCut = if (bal > 0f) -24f * bal else 0f
                val rightBalanceCut = if (bal < 0f) 24f * bal else 0f
                val basePreamp = if (state.enabled) state.preampDb else 0f
                val leftGain = (basePreamp + leftBalanceCut + state.balance.leftTrimDb).coerceIn(-30f, 18f)
                val rightGain = (basePreamp + rightBalanceCut + state.balance.rightTrimDb).coerceIn(-30f, 18f)

                dp.setInputGainbyChannel(0, leftGain)
                dp.setInputGainbyChannel(1, rightGain)
                dp.setPreEqAllChannelsTo(eq)
                dp.setMbcAllChannelsTo(mbc)
                dp.setLimiterAllChannelsTo(lim)
                dp.enabled = true
                status =
                    buildString {
                        append(if (state.enabled) "Active · DynamicsProcessing" else "Balance Active")
                        if (state.enabled && state.mbcEnabled) append(" + MBC")
                        if (state.enabled && state.limiter.enabled) append(" + Limiter")
                    }
            } catch (e: Throwable) {
                Log.w(TAG, "DynamicsProcessing apply failed", e)
                releaseDynamicsProcessing()
                status = "DSP unavailable (${e.javaClass.simpleName})"
            }
        } else {
            runCatching { dynamicsProcessing?.enabled = false }
        }

        // Loudness Enhancer (works both with EQ314 Studio and Volume tab boost)
        if (state.loudnessGainMb > 0) {
            runCatching {
                val le = loudnessEnhancer ?: LoudnessEnhancer(0).also { loudnessEnhancer = it }
                le.setTargetGain(state.loudnessGainMb.coerceIn(0, 1500))
                le.enabled = true
            }.onFailure {
                Log.w(TAG, "LoudnessEnhancer failed", it)
                runCatching { loudnessEnhancer?.release() }
                loudnessEnhancer = null
            }
        } else {
            runCatching { loudnessEnhancer?.enabled = false }
        }

        // Bass Boost
        if (state.enabled && state.bassBoostStrength > 0) {
            runCatching {
                val bb = bassBoost ?: BassBoost(0, 0).also { bassBoost = it }
                bb.setStrength(state.bassBoostStrength.coerceIn(0, 1000).toShort())
                bb.enabled = true
            }.onFailure {
                Log.w(TAG, "BassBoost failed", it)
                runCatching { bassBoost?.release() }
                bassBoost = null
            }
        } else {
            runCatching { bassBoost?.enabled = false }
        }

        // Virtualizer
        if (state.enabled && state.virtualizerStrength > 0) {
            runCatching {
                val v = virtualizer ?: Virtualizer(0, 0).also { virtualizer = it }
                v.setStrength(state.virtualizerStrength.coerceIn(0, 1000).toShort())
                v.enabled = true
            }.onFailure {
                Log.w(TAG, "Virtualizer failed", it)
                runCatching { virtualizer?.release() }
                virtualizer = null
            }
        } else {
            runCatching { virtualizer?.enabled = false }
        }

        // Environmental Reverb
        if (state.enabled && state.reverb.enabled) {
            runCatching {
                val rv = environmentalReverb ?: EnvironmentalReverb(0, 0).also { environmentalReverb = it }
                rv.roomLevel = state.reverb.roomLevelMb.coerceIn(-6000, 0).toShort()
                rv.decayTime = state.reverb.decayTimeMs.coerceIn(100, 6000)
                rv.diffusion = state.reverb.diffusionPermille.coerceIn(0, 1000).toShort()
                rv.density = state.reverb.densityPermille.coerceIn(0, 1000).toShort()
                rv.enabled = true
            }.onFailure {
                Log.w(TAG, "EnvironmentalReverb failed", it)
                runCatching { environmentalReverb?.release() }
                environmentalReverb = null
            }
        } else {
            runCatching { environmentalReverb?.enabled = false }
        }

        if (_state.value.engineStatus != status) {
            _state.value = _state.value.copy(engineStatus = status)
        }
    }

    private fun ensureDynamicsProcessing(): DynamicsProcessing {
        dynamicsProcessing?.let { return it }
        val config =
            DynamicsProcessing.Config.Builder(
                    DynamicsProcessing.VARIANT_FAVOR_FREQUENCY_RESOLUTION,
                    /* channelCount = */ 2,
                    /* preEqInUse = */ true,
                    /* preEqBandCount = */ ISO_31_FREQUENCIES.size,
                    /* mbcInUse = */ true,
                    /* mbcBandCount = */ 4,
                    /* postEqInUse = */ false,
                    /* postEqBandCount = */ 0,
                    /* limiterInUse = */ true,
                )
                .build()
        return DynamicsProcessing(0, 0, config).also { dynamicsProcessing = it }
    }

    private fun releaseDynamicsProcessing() {
        runCatching { dynamicsProcessing?.release() }
        dynamicsProcessing = null
    }

    companion object {
        private const val TAG = "Eq314AudioEngine"
        private const val PREFS_NAME = "eq314_studio_prefs"
        private const val KEY_STATE_JSON = "eq314_state_json"

        @Volatile private var instance: Eq314AudioEngine? = null

        fun getInstance(context: Context): Eq314AudioEngine =
            instance ?: synchronized(this) {
                instance ?: Eq314AudioEngine(context).also { instance = it }
            }
    }
}
