/*
 * Copyright (C) 2026 Paranoid Android
 *
 * SPDX-License-Identifier: Apache-2.0
 */

package co.aospa.dolby.eq314

import android.content.Context
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.audiofx.BassBoost
import android.media.audiofx.DynamicsProcessing
import android.media.audiofx.EnvironmentalReverb
import android.media.audiofx.LoudnessEnhancer
import android.media.audiofx.Virtualizer
import android.os.Handler
import android.os.Looper
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject
import kotlin.math.abs

/**
 * Full Equalizer 314 DSP engine powering Dolby Atmos on global output session 0:
 * - High-resolution 64-band Pre-EQ (with automatic 31-band HAL fallback)
 * - 31-band Post-EQ stage (dedicated post-MBC Graphic EQ stage in Hybrid mode)
 * - 4-Band Multiband Compressor (MBC) with adjustable crossovers, gate & pre/post gain
 * - Brickwall Peak Limiter + per-channel L/R balance & trim
 * - Loudness Enhancer, Sub-Bass Boost, Spatial Virtualizer, Environmental Reverb
 * - Automatic Session 0 Control Reclaim + Per-Output Auto-Profile Switching
 * - Integrated real-time Visualizer FFT spectrum & GR telemetry engine
 */
class Eq314AudioEngine private constructor(context: Context) {

    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val audioManager = appContext.getSystemService(AudioManager::class.java)
    private val mainHandler = Handler(Looper.getMainLooper())

    private var dynamicsProcessing: DynamicsProcessing? = null
    private var preEqBandCount: Int = DP_64_FREQUENCIES.size
    private var postEqSupported: Boolean = true
    private var loudnessEnhancer: LoudnessEnhancer? = null
    private var bassBoost: BassBoost? = null
    private var virtualizer: Virtualizer? = null
    private var environmentalReverb: EnvironmentalReverb? = null

    private val _state = MutableStateFlow(loadPersistedState())
    val state: StateFlow<Eq314State> = _state.asStateFlow()

    private val spectrumMeter = Eq314SpectrumMeter { _state.value }
    val telemetry: StateFlow<Eq314LiveTelemetry> = spectrumMeter.telemetry

    private var reclaimScheduled = false
    private val reclaimRunnable = Runnable {
        reclaimScheduled = false
        synchronized(this) {
            val cur = _state.value
            if (cur.autoReclaimSession0 && cur.enabled) {
                Log.i(TAG, "Auto-reclaiming Session 0 DynamicsProcessing control")
                releaseDynamicsProcessing()
                applyToHardware(cur, reclaimed = true)
            }
        }
    }

    private val audioDeviceCallback =
        object : AudioDeviceCallback() {
            override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) {
                refreshOutputRoute()
            }

            override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) {
                refreshOutputRoute()
            }
        }

    init {
        val initialRoute = detectOutputRoute()
        _state.value = _state.value.copy(currentOutputRoute = initialRoute)
        runCatching {
            audioManager?.registerAudioDeviceCallback(audioDeviceCallback, mainHandler)
        }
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
        val withRoute = newState.copy(currentOutputRoute = detectOutputRoute())
        _state.value = withRoute
        persistState(withRoute)
        applyToHardware(withRoute)
    }

    @Synchronized
    fun reapplyOnBoot() {
        val current = _state.value
        if (current.enabled || current.loudnessGainMb > 0) {
            applyToHardware(current)
        }
    }

    fun setVisualizerActive(visible: Boolean) {
        if (visible && _state.value.visualizerEnabled) {
            spectrumMeter.start()
        } else {
            spectrumMeter.stop()
        }
    }

    @Synchronized
    fun refreshOutputRoute() {
        val newRoute = detectOutputRoute()
        val cur = _state.value
        if (newRoute == cur.currentOutputRoute) return

        var updated = cur.copy(currentOutputRoute = newRoute)
        if (cur.perOutputAutoSwitch) {
            val mappedPresetName = cur.outputPresets[newRoute.key]
            if (!mappedPresetName.isNullOrBlank()) {
                val allPresets = builtInEq314Presets() + cur.customPresets
                val match = allPresets.find { it.name.equals(mappedPresetName, ignoreCase = true) }
                if (match != null) {
                    updated =
                        updated.copy(
                            preampDb = match.preampDb,
                            parametricFilters =
                                if (match.filters.isNotEmpty()) match.filters else updated.parametricFilters,
                            graphicGainsDb =
                                if (match.graphicGainsDb.size == ISO_31_FREQUENCIES.size) match.graphicGainsDb
                                else List(ISO_31_FREQUENCIES.size) { 0f },
                            activePresetName = match.name,
                        )
                }
            }
        }
        _state.value = updated
        persistState(updated)
        if (updated.enabled) {
            applyToHardware(updated)
        }
    }

    private fun detectOutputRoute(): AudioOutputRoute {
        val devices = runCatching { audioManager?.getDevices(AudioManager.GET_DEVICES_OUTPUTS) }.getOrNull()
            ?: return AudioOutputRoute.SPEAKER
        if (devices.any {
                it.type == AudioDeviceInfo.TYPE_USB_DEVICE ||
                    it.type == AudioDeviceInfo.TYPE_USB_HEADSET ||
                    it.type == AudioDeviceInfo.TYPE_USB_ACCESSORY
            }
        ) {
            return AudioOutputRoute.USB
        }
        if (devices.any {
                it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
                    it.type == AudioDeviceInfo.TYPE_BLE_HEADSET ||
                    it.type == AudioDeviceInfo.TYPE_BLE_SPEAKER ||
                    it.type == AudioDeviceInfo.TYPE_HEARING_AID
            }
        ) {
            return AudioOutputRoute.BLUETOOTH
        }
        if (devices.any {
                it.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES ||
                    it.type == AudioDeviceInfo.TYPE_WIRED_HEADSET ||
                    it.type == AudioDeviceInfo.TYPE_LINE_ANALOG
            }
        ) {
            return AudioOutputRoute.WIRED
        }
        return AudioOutputRoute.SPEAKER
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
    private fun applyToHardware(state: Eq314State, reclaimed: Boolean = false) {
        var status = if (state.enabled) "Active · Session 0" else "Standby"
        var postEqActive = false
        val dpNeeded =
            state.enabled ||
                abs(state.balance.balance) > 0.01f ||
                abs(state.balance.leftTrimDb) > 0.01f ||
                abs(state.balance.rightTrimDb) > 0.01f

        if (dpNeeded) {
            try {
                val dp = ensureDynamicsProcessing()
                val preFreqs = if (preEqBandCount == DP_64_FREQUENCIES.size) DP_64_FREQUENCIES else ISO_31_FREQUENCIES
                val useSplitStages = postEqSupported && state.mode == Eq314Mode.HYBRID

                val preGains = BiquadMath.sampleGainsAt(state, preFreqs, parametricOnly = useSplitStages)
                val preEq =
                    DynamicsProcessing.Eq(
                        /* inUse = */ true,
                        /* enabled = */ state.enabled,
                        /* bandCount = */ preFreqs.size,
                    )
                for (i in preFreqs.indices) {
                    preEq.setBand(
                        i,
                        DynamicsProcessing.EqBand(
                            /* enabled = */ state.enabled,
                            /* cutoffFrequency = */ preFreqs[i],
                            /* gain = */ if (state.enabled) preGains[i] else 0f,
                        ),
                    )
                }

                // Enforce monotonically ascending MBC cutoffs so DynamicsProcessing never rejects them
                val sortedMbc = enforceAscendingCutoffs(state.mbcBands)
                val mbc =
                    DynamicsProcessing.Mbc(
                        /* inUse = */ true,
                        /* enabled = */ state.enabled && state.mbcEnabled,
                        /* bandCount = */ sortedMbc.size,
                    )
                sortedMbc.forEachIndexed { idx, b ->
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
                dp.setPreEqAllChannelsTo(preEq)
                dp.setMbcAllChannelsTo(mbc)

                if (postEqSupported) {
                    postEqActive = state.enabled && useSplitStages
                    val postEq =
                        DynamicsProcessing.Eq(
                            /* inUse = */ true,
                            /* enabled = */ postEqActive,
                            /* bandCount = */ ISO_31_FREQUENCIES.size,
                        )
                    for (i in ISO_31_FREQUENCIES.indices) {
                        val g = if (postEqActive) state.graphicGainsDb.getOrElse(i) { 0f } else 0f
                        postEq.setBand(
                            i,
                            DynamicsProcessing.EqBand(
                                /* enabled = */ postEqActive,
                                /* cutoffFrequency = */ ISO_31_FREQUENCIES[i],
                                /* gain = */ g.coerceIn(-20f, 20f),
                            ),
                        )
                    }
                    dp.setPostEqAllChannelsTo(postEq)
                }

                dp.setLimiterAllChannelsTo(lim)
                dp.enabled = true
                status =
                    buildString {
                        if (reclaimed) append("Reclaimed · ")
                        append(if (state.enabled) "Active · ${preEqBandCount}-Band DP" else "Balance Active")
                        if (postEqActive) append(" + Post-EQ")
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

        if (_state.value.engineStatus != status ||
            _state.value.activeBandResolution != preEqBandCount ||
            _state.value.postEqActive != postEqActive
        ) {
            _state.value =
                _state.value.copy(
                    engineStatus = status,
                    activeBandResolution = preEqBandCount,
                    postEqActive = postEqActive,
                )
        }
    }

    private fun enforceAscendingCutoffs(bands: List<MbcBandConfig>): List<MbcBandConfig> {
        var floor = 40f
        return bands.mapIndexed { idx, b ->
            val cutoff =
                if (idx == bands.lastIndex) 20000f
                else b.cutoffHz.coerceIn(floor + 20f, 16000f)
            floor = cutoff
            b.copy(cutoffHz = cutoff)
        }
    }

    private fun ensureDynamicsProcessing(): DynamicsProcessing {
        dynamicsProcessing?.let { return it }
        // Attempt full 64-band Pre-EQ + 31-band Post-EQ first; gracefully fall back to 31-band if HAL rejects 64
        val dp =
            runCatching {
                val cfg64 =
                    DynamicsProcessing.Config.Builder(
                            DynamicsProcessing.VARIANT_FAVOR_FREQUENCY_RESOLUTION,
                            /* channelCount = */ 2,
                            /* preEqInUse = */ true,
                            /* preEqBandCount = */ DP_64_FREQUENCIES.size,
                            /* mbcInUse = */ true,
                            /* mbcBandCount = */ 4,
                            /* postEqInUse = */ true,
                            /* postEqBandCount = */ ISO_31_FREQUENCIES.size,
                            /* limiterInUse = */ true,
                        )
                        .build()
                preEqBandCount = DP_64_FREQUENCIES.size
                postEqSupported = true
                DynamicsProcessing(0, 0, cfg64)
            }.getOrElse { err ->
                Log.w(TAG, "64-band DP init failed (${err.message}); falling back to 31-band", err)
                val cfg31 =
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
                preEqBandCount = ISO_31_FREQUENCIES.size
                postEqSupported = false
                DynamicsProcessing(0, 0, cfg31)
            }

        runCatching {
            dp.setControlStatusListener { _, controlGranted ->
                if (!controlGranted && _state.value.autoReclaimSession0 && _state.value.enabled && !reclaimScheduled) {
                    reclaimScheduled = true
                    mainHandler.postDelayed(reclaimRunnable, 600L)
                }
            }
        }
        dynamicsProcessing = dp
        return dp
    }

    private fun releaseDynamicsProcessing() {
        runCatching { dynamicsProcessing?.release() }
        dynamicsProcessing = null
    }

    companion object {
        private const val TAG = "Eq314AudioEngine"
        private const val PREFS_NAME = "dolby_eq314_studio"
        private const val KEY_STATE_JSON = "eq314_state_v1"

        @Volatile private var instance: Eq314AudioEngine? = null

        fun getInstance(context: Context): Eq314AudioEngine =
            instance ?: synchronized(this) {
                instance ?: Eq314AudioEngine(context).also { instance = it }
            }
    }
}
