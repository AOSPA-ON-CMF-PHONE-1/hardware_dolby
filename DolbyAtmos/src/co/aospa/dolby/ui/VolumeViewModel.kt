/*
 * Copyright (C) 2026 Paranoid Android
 *
 * SPDX-License-Identifier: Apache-2.0
 */

package co.aospa.dolby.ui

import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.CreationExtras
import co.aospa.dolby.eq314.Eq314AudioEngine
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.roundToInt

enum class VolumeCategory {
    PRIMARY,
    COMMUNICATION,
    SYSTEM,
}

data class VolumeStreamState(
    val streamType: Int,
    val category: VolumeCategory,
    val volume: Int,
    val minVolume: Int,
    val maxVolume: Int,
    val isMuted: Boolean,
) {
    val percent: Int
        get() {
            val span = (maxVolume - minVolume).coerceAtLeast(1)
            return (((volume - minVolume).coerceAtLeast(0) * 100f) / span).roundToInt().coerceIn(0, 100)
        }
}

data class VolumePreset(
    val name: String,
    val isBuiltIn: Boolean,
    val ringerMode: Int,
    val percentages: Map<Int, Int>, // streamType -> 0..100%
)

data class OutputDeviceSummary(
    val name: String = "Built-in Speaker",
    val details: String = "48 kHz · Stereo",
    val isWireless: Boolean = false,
    val isWired: Boolean = false,
)

data class VolumeUiState(
    val ringerMode: Int = AudioManager.RINGER_MODE_NORMAL,
    val isVolumeFixed: Boolean = false,
    val isMicMuted: Boolean = false,
    val isMonoAudio: Boolean = false,
    val playToneOnChange: Boolean = false,
    val allMuted: Boolean = false,
    val loudnessBoostMb: Int = 0,
    val stereoBalance: Float = 0f,
    val outputDevice: OutputDeviceSummary = OutputDeviceSummary(),
    val streams: List<VolumeStreamState> = emptyList(),
    val customPresets: List<VolumePreset> = emptyList(),
)

/**
 * Full-featured live controller for every Android system audio stream, ringer mode, output device
 * telemetry, master mute/restore, mic mute, mono audio, loudness boost, stereo balance, and
 * customizable volume presets.
 */
class VolumeViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    private val audioManager = appContext.getSystemService(AudioManager::class.java)
    private val eq314Engine = Eq314AudioEngine.getInstance(appContext)
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val previousNonZeroVolume = mutableMapOf<Int, Int>()
    private val preMuteAllSnapshot = mutableMapOf<Int, Int>()

    private val _uiState = MutableStateFlow(VolumeUiState())
    val uiState: StateFlow<VolumeUiState> = _uiState.asStateFlow()

    private val receiver =
        object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                refresh()
            }
        }

    private val audioDeviceCallback =
        object : AudioDeviceCallback() {
            override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) = refresh()
            override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) = refresh()
        }

    private var receiverRegistered = false

    init {
        val filter =
            IntentFilter().apply {
                addAction(ACTION_VOLUME_CHANGED)
                addAction(ACTION_STREAM_MUTE_CHANGED)
                addAction(AudioManager.RINGER_MODE_CHANGED_ACTION)
                addAction(AudioManager.ACTION_MICROPHONE_MUTE_CHANGED)
            }
        try {
            appContext.registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED)
            receiverRegistered = true
        } catch (e: Exception) {
            Log.w(TAG, "Failed to register volume broadcast receiver", e)
        }
        runCatching {
            audioManager.registerAudioDeviceCallback(audioDeviceCallback, Handler(Looper.getMainLooper()))
        }
        refresh()
    }

    override fun onCleared() {
        if (receiverRegistered) {
            runCatching { appContext.unregisterReceiver(receiver) }
            receiverRegistered = false
        }
        runCatching { audioManager.unregisterAudioDeviceCallback(audioDeviceCallback) }
        super.onCleared()
    }

    fun refresh() {
        val streams =
            STREAM_SPECS.mapNotNull { spec ->
                try {
                    val maxVol = audioManager.getStreamMaxVolume(spec.streamType)
                    val minVol = audioManager.getStreamMinVolume(spec.streamType).coerceAtLeast(0)
                    if (maxVol <= minVol) return@mapNotNull null
                    val current = audioManager.getStreamVolume(spec.streamType).coerceIn(minVol, maxVol)
                    val muted = audioManager.isStreamMute(spec.streamType) || (minVol == 0 && current == 0)
                    if (current > minVol) {
                        previousNonZeroVolume[spec.streamType] = current
                    }
                    VolumeStreamState(
                        streamType = spec.streamType,
                        category = spec.category,
                        volume = current,
                        minVolume = minVol,
                        maxVolume = maxVol,
                        isMuted = muted,
                    )
                } catch (e: Exception) {
                    Log.d(TAG, "Skipping unsupported stream ${spec.streamType}: ${e.message}")
                    null
                }
            }

        val eqState = eq314Engine.state.value
        val monoAudio =
            runCatching {
                Settings.System.getInt(appContext.contentResolver, "master_mono", 0) == 1
            }.getOrDefault(false)

        val allMuted =
            streams.filter { it.minVolume == 0 }.all { it.isMuted || it.volume == 0 }

        _uiState.update {
            it.copy(
                ringerMode = audioManager.ringerMode,
                isVolumeFixed = audioManager.isVolumeFixed,
                isMicMuted = runCatching { audioManager.isMicrophoneMute }.getOrDefault(false),
                isMonoAudio = monoAudio,
                playToneOnChange = prefs.getBoolean(KEY_PLAY_TONE, false),
                allMuted = allMuted,
                loudnessBoostMb = eqState.loudnessGainMb,
                stereoBalance = eqState.balance.balance,
                outputDevice = detectOutputDevice(),
                streams = streams,
                customPresets = loadCustomPresets(),
            )
        }
    }

    fun setStreamVolume(streamType: Int, value: Int) {
        val maxVol = runCatching { audioManager.getStreamMaxVolume(streamType) }.getOrNull() ?: return
        val minVol = runCatching { audioManager.getStreamMinVolume(streamType) }.getOrDefault(0).coerceAtLeast(0)
        val clamped = value.coerceIn(minVol, maxVol)
        if (clamped > minVol) {
            previousNonZeroVolume[streamType] = clamped
        }
        val flags = if (_uiState.value.playToneOnChange) AudioManager.FLAG_PLAY_SOUND else 0
        runCatching {
            audioManager.setStreamVolume(streamType, clamped, flags)
        }.onFailure { e ->
            Log.w(TAG, "Unable to set volume for stream $streamType", e)
        }
        refresh()
    }

    fun nudgeStream(streamType: Int, delta: Int) {
        val stream = _uiState.value.streams.find { it.streamType == streamType } ?: return
        setStreamVolume(streamType, stream.volume + delta)
    }

    fun toggleMute(streamType: Int) {
        val stream = _uiState.value.streams.find { it.streamType == streamType } ?: return
        if (stream.isMuted) {
            val restored =
                previousNonZeroVolume[streamType]
                    ?.coerceIn((stream.minVolume + 1).coerceAtMost(stream.maxVolume), stream.maxVolume)
                    ?: ((stream.maxVolume * 0.5f).roundToInt().coerceAtLeast(stream.minVolume + 1))
            runCatching {
                audioManager.adjustStreamVolume(streamType, AudioManager.ADJUST_UNMUTE, 0)
            }
            setStreamVolume(streamType, restored)
        } else {
            if (stream.volume > stream.minVolume) {
                previousNonZeroVolume[streamType] = stream.volume
            }
            runCatching {
                audioManager.adjustStreamVolume(streamType, AudioManager.ADJUST_MUTE, 0)
            }
            if (stream.minVolume == 0) {
                setStreamVolume(streamType, 0)
            } else {
                refresh()
            }
        }
    }

    fun toggleMuteAll() {
        val current = _uiState.value
        if (!current.allMuted) {
            preMuteAllSnapshot.clear()
            current.streams.forEach { s ->
                if (s.volume > s.minVolume) preMuteAllSnapshot[s.streamType] = s.volume
                if (s.minVolume == 0) {
                    runCatching { audioManager.setStreamVolume(s.streamType, 0, 0) }
                }
            }
        } else {
            current.streams.forEach { s ->
                val target =
                    preMuteAllSnapshot[s.streamType]
                        ?: previousNonZeroVolume[s.streamType]
                        ?: (s.maxVolume * 0.5f).roundToInt().coerceAtLeast(s.minVolume + 1)
                runCatching {
                    audioManager.adjustStreamVolume(s.streamType, AudioManager.ADJUST_UNMUTE, 0)
                    audioManager.setStreamVolume(s.streamType, target.coerceIn(s.minVolume, s.maxVolume), 0)
                }
            }
        }
        refresh()
    }

    fun setRingerMode(mode: Int) {
        runCatching { audioManager.ringerMode = mode }
            .onFailure { Log.w(TAG, "Unable to set ringer mode $mode", it) }
        refresh()
    }

    fun setMicMuted(muted: Boolean) {
        runCatching { audioManager.isMicrophoneMute = muted }
            .onFailure { Log.w(TAG, "Unable to toggle mic mute", it) }
        refresh()
    }

    fun setMonoAudio(enabled: Boolean) {
        runCatching {
            Settings.System.putInt(appContext.contentResolver, "master_mono", if (enabled) 1 else 0)
        }.onFailure { Log.w(TAG, "Unable to toggle master_mono", it) }
        refresh()
    }

    fun setPlayToneOnChange(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_PLAY_TONE, enabled).apply()
        _uiState.update { it.copy(playToneOnChange = enabled) }
    }

    fun setLoudnessBoostMb(gainMb: Int) {
        eq314Engine.updateState { it.copy(loudnessGainMb = gainMb.coerceIn(0, 1500)) }
        _uiState.update { it.copy(loudnessBoostMb = gainMb.coerceIn(0, 1500)) }
    }

    fun setStereoBalance(balance: Float) {
        val clamped = balance.coerceIn(-1f, 1f)
        eq314Engine.updateState { it.copy(balance = it.balance.copy(balance = clamped)) }
        runCatching {
            Settings.System.putFloat(appContext.contentResolver, "master_balance", clamped)
        }
        _uiState.update { it.copy(stereoBalance = clamped) }
    }

    fun applyVolumePreset(preset: VolumePreset) {
        runCatching { audioManager.ringerMode = preset.ringerMode }
        _uiState.value.streams.forEach { s ->
            val pct = preset.percentages[s.streamType] ?: return@forEach
            val span = (s.maxVolume - s.minVolume).coerceAtLeast(1)
            val target = (s.minVolume + (span * pct / 100f)).roundToInt().coerceIn(s.minVolume, s.maxVolume)
            runCatching { audioManager.setStreamVolume(s.streamType, target, 0) }
        }
        refresh()
    }

    fun saveCustomPreset(name: String): Boolean {
        val clean = name.trim()
        if (clean.isEmpty()) return false
        val current = _uiState.value
        val preset =
            VolumePreset(
                name = clean,
                isBuiltIn = false,
                ringerMode = current.ringerMode,
                percentages = current.streams.associate { it.streamType to it.percent },
            )
        val updated = current.customPresets.filterNot { it.name.equals(clean, ignoreCase = true) } + preset
        persistCustomPresets(updated)
        _uiState.update { it.copy(customPresets = updated) }
        return true
    }

    fun deleteCustomPreset(name: String) {
        val updated = _uiState.value.customPresets.filterNot { it.name == name }
        persistCustomPresets(updated)
        _uiState.update { it.copy(customPresets = updated) }
    }

    fun exportJson(): JSONObject =
        JSONObject().apply {
            put("playToneOnChange", _uiState.value.playToneOnChange)
            put("customPresets", serializePresets(_uiState.value.customPresets))
        }

    fun importJson(obj: JSONObject) {
        prefs.edit().putBoolean(KEY_PLAY_TONE, obj.optBoolean("playToneOnChange", false)).apply()
        val arr = obj.optJSONArray("customPresets")
        if (arr != null) {
            persistCustomPresets(parsePresets(arr))
        }
        refresh()
    }

    private fun detectOutputDevice(): OutputDeviceSummary {
        val outputs = runCatching { audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS) }.getOrNull()
            ?: return OutputDeviceSummary()
        val priorityOrder =
            listOf(
                AudioDeviceInfo.TYPE_BLE_HEADSET,
                AudioDeviceInfo.TYPE_BLE_SPEAKER,
                AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
                AudioDeviceInfo.TYPE_BLUETOOTH_SCO,
                AudioDeviceInfo.TYPE_USB_HEADSET,
                AudioDeviceInfo.TYPE_USB_DEVICE,
                AudioDeviceInfo.TYPE_WIRED_HEADSET,
                AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
                AudioDeviceInfo.TYPE_HEARING_AID,
                AudioDeviceInfo.TYPE_BUILTIN_SPEAKER,
            )
        val chosen =
            priorityOrder.firstNotNullOfOrNull { t -> outputs.firstOrNull { it.type == t } }
                ?: return OutputDeviceSummary()

        val label =
            when (chosen.type) {
                AudioDeviceInfo.TYPE_BLE_HEADSET, AudioDeviceInfo.TYPE_BLE_SPEAKER ->
                    chosen.productName?.toString()?.takeIf { it.isNotBlank() } ?: "LE Audio Device"
                AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, AudioDeviceInfo.TYPE_BLUETOOTH_SCO ->
                    chosen.productName?.toString()?.takeIf { it.isNotBlank() } ?: "Bluetooth Audio"
                AudioDeviceInfo.TYPE_USB_HEADSET, AudioDeviceInfo.TYPE_USB_DEVICE ->
                    chosen.productName?.toString()?.takeIf { it.isNotBlank() } ?: "USB-C Audio DAC"
                AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_WIRED_HEADPHONES ->
                    "Wired Headphones"
                AudioDeviceInfo.TYPE_HEARING_AID -> "Hearing Aid"
                else -> "Built-in Speaker"
            }

        val maxRateKhz = (chosen.sampleRates.maxOrNull() ?: 48000) / 1000
        val channels = chosen.channelCounts.maxOrNull() ?: 2
        val chLabel = if (channels <= 1) "Mono" else if (channels == 2) "Stereo" else "${channels}ch"
        val wireless =
            chosen.type in
                setOf(
                    AudioDeviceInfo.TYPE_BLE_HEADSET,
                    AudioDeviceInfo.TYPE_BLE_SPEAKER,
                    AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
                    AudioDeviceInfo.TYPE_BLUETOOTH_SCO,
                )
        val wired =
            chosen.type in
                setOf(
                    AudioDeviceInfo.TYPE_USB_HEADSET,
                    AudioDeviceInfo.TYPE_USB_DEVICE,
                    AudioDeviceInfo.TYPE_WIRED_HEADSET,
                    AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
                )
        return OutputDeviceSummary(
            name = label,
            details = "${maxRateKhz} kHz · $chLabel",
            isWireless = wireless,
            isWired = wired,
        )
    }

    private fun serializePresets(presets: List<VolumePreset>): JSONArray =
        JSONArray().apply {
            presets.forEach { p ->
                put(
                    JSONObject().apply {
                        put("name", p.name)
                        put("ringerMode", p.ringerMode)
                        put(
                            "percentages",
                            JSONObject().apply {
                                p.percentages.forEach { (k, v) -> put(k.toString(), v) }
                            },
                        )
                    }
                )
            }
        }

    private fun parsePresets(arr: JSONArray): List<VolumePreset> =
        buildList {
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val name = obj.optString("name", "").trim()
                if (name.isEmpty()) continue
                val pctObj = obj.optJSONObject("percentages")
                val map = mutableMapOf<Int, Int>()
                if (pctObj != null) {
                    val keys = pctObj.keys()
                    while (keys.hasNext()) {
                        val k = keys.next()
                        val st = k.toIntOrNull() ?: continue
                        map[st] = pctObj.optInt(k, 50).coerceIn(0, 100)
                    }
                }
                add(
                    VolumePreset(
                        name = name,
                        isBuiltIn = false,
                        ringerMode = obj.optInt("ringerMode", AudioManager.RINGER_MODE_NORMAL),
                        percentages = map,
                    )
                )
            }
        }

    private fun loadCustomPresets(): List<VolumePreset> {
        val raw = prefs.getString(KEY_CUSTOM_PRESETS, null) ?: return emptyList()
        return runCatching { parsePresets(JSONArray(raw)) }.getOrDefault(emptyList())
    }

    private fun persistCustomPresets(presets: List<VolumePreset>) {
        prefs.edit().putString(KEY_CUSTOM_PRESETS, serializePresets(presets).toString()).apply()
    }

    private data class StreamSpec(
        val streamType: Int,
        val category: VolumeCategory,
    )

    companion object {
        private const val TAG = "DolbyVolumeVM"
        private const val PREFS_NAME = "dolby_volume_prefs"
        private const val KEY_PLAY_TONE = "play_tone_on_change"
        private const val KEY_CUSTOM_PRESETS = "custom_volume_presets"
        private const val ACTION_VOLUME_CHANGED = "android.media.VOLUME_CHANGED_ACTION"
        private const val ACTION_STREAM_MUTE_CHANGED = "android.media.STREAM_MUTE_CHANGED_ACTION"

        private val STREAM_SPECS =
            listOf(
                StreamSpec(AudioManager.STREAM_MUSIC, VolumeCategory.PRIMARY),
                StreamSpec(AudioManager.STREAM_RING, VolumeCategory.PRIMARY),
                StreamSpec(AudioManager.STREAM_NOTIFICATION, VolumeCategory.PRIMARY),
                StreamSpec(AudioManager.STREAM_ALARM, VolumeCategory.PRIMARY),
                StreamSpec(AudioManager.STREAM_VOICE_CALL, VolumeCategory.COMMUNICATION),
                StreamSpec(AudioManager.STREAM_BLUETOOTH_SCO, VolumeCategory.COMMUNICATION),
                StreamSpec(AudioManager.STREAM_ACCESSIBILITY, VolumeCategory.SYSTEM),
                StreamSpec(AudioManager.STREAM_SYSTEM, VolumeCategory.SYSTEM),
                StreamSpec(AudioManager.STREAM_DTMF, VolumeCategory.SYSTEM),
                StreamSpec(AudioManager.STREAM_ASSISTANT, VolumeCategory.SYSTEM),
            )

        val BUILT_IN_PRESETS: List<VolumePreset> =
            listOf(
                VolumePreset(
                    name = "Normal",
                    isBuiltIn = true,
                    ringerMode = AudioManager.RINGER_MODE_NORMAL,
                    percentages =
                        mapOf(
                            AudioManager.STREAM_MUSIC to 65,
                            AudioManager.STREAM_RING to 75,
                            AudioManager.STREAM_NOTIFICATION to 70,
                            AudioManager.STREAM_ALARM to 85,
                            AudioManager.STREAM_VOICE_CALL to 75,
                            AudioManager.STREAM_SYSTEM to 50,
                        ),
                ),
                VolumePreset(
                    name = "Cinema Max",
                    isBuiltIn = true,
                    ringerMode = AudioManager.RINGER_MODE_VIBRATE,
                    percentages =
                        mapOf(
                            AudioManager.STREAM_MUSIC to 100,
                            AudioManager.STREAM_RING to 0,
                            AudioManager.STREAM_NOTIFICATION to 0,
                            AudioManager.STREAM_ALARM to 80,
                            AudioManager.STREAM_SYSTEM to 0,
                        ),
                ),
                VolumePreset(
                    name = "Night Quiet",
                    isBuiltIn = true,
                    ringerMode = AudioManager.RINGER_MODE_VIBRATE,
                    percentages =
                        mapOf(
                            AudioManager.STREAM_MUSIC to 20,
                            AudioManager.STREAM_RING to 15,
                            AudioManager.STREAM_NOTIFICATION to 10,
                            AudioManager.STREAM_ALARM to 75,
                            AudioManager.STREAM_SYSTEM to 0,
                        ),
                ),
                VolumePreset(
                    name = "Work",
                    isBuiltIn = true,
                    ringerMode = AudioManager.RINGER_MODE_VIBRATE,
                    percentages =
                        mapOf(
                            AudioManager.STREAM_MUSIC to 40,
                            AudioManager.STREAM_RING to 0,
                            AudioManager.STREAM_NOTIFICATION to 0,
                            AudioManager.STREAM_ALARM to 75,
                            AudioManager.STREAM_VOICE_CALL to 80,
                            AudioManager.STREAM_SYSTEM to 0,
                        ),
                ),
                VolumePreset(
                    name = "Silent",
                    isBuiltIn = true,
                    ringerMode = AudioManager.RINGER_MODE_SILENT,
                    percentages =
                        mapOf(
                            AudioManager.STREAM_MUSIC to 0,
                            AudioManager.STREAM_RING to 0,
                            AudioManager.STREAM_NOTIFICATION to 0,
                            AudioManager.STREAM_SYSTEM to 0,
                            AudioManager.STREAM_DTMF to 0,
                        ),
                ),
            )

        val Factory: ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>, extras: CreationExtras): T {
                    val app =
                        checkNotNull(
                            extras[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY]
                        )
                    return VolumeViewModel(app) as T
                }
            }
    }
}
