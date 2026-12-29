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
import android.media.AudioManager
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.CreationExtras
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

enum class VolumeCategory {
    Primary,
    System,
}

data class VolumeStreamState(
    val streamType: Int,
    val category: VolumeCategory,
    val volume: Int,
    val minVolume: Int,
    val maxVolume: Int,
    val isMuted: Boolean,
) {
    val span: Int
        get() = (maxVolume - minVolume).coerceAtLeast(1)

    val percent: Int
        get() =
            if (isMuted || volume <= minVolume) {
                0
            } else {
                (((volume - minVolume).toFloat() / span.toFloat()) * 100f).toInt().coerceIn(0, 100)
            }
}

data class VolumeUiState(
    val ringerMode: Int = AudioManager.RINGER_MODE_NORMAL,
    val isVolumeFixed: Boolean = false,
    val streams: List<VolumeStreamState> = emptyList(),
)

/**
 * Live controller for all Android system audio streams and ringer mode.
 *
 * Listens for system volume, mute, and ringer mode broadcasts so hardware keys and Quick Settings
 * stay in sync with the Dolby Atmos Volume tab.
 */
class VolumeViewModel(application: Application) : AndroidViewModel(application) {

    private val audioManager =
        application.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val lastNonZeroVolume = mutableMapOf<Int, Int>()

    private val _uiState = MutableStateFlow(readState())
    val uiState: StateFlow<VolumeUiState> = _uiState.asStateFlow()

    private val volumeReceiver =
        object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                refresh()
            }
        }

    init {
        val filter =
            IntentFilter().apply {
                addAction(AudioManager.VOLUME_CHANGED_ACTION)
                addAction(AudioManager.RINGER_MODE_CHANGED_ACTION)
                addAction(AudioManager.STREAM_MUTE_CHANGED_ACTION)
            }
        application.registerReceiver(volumeReceiver, filter, Context.RECEIVER_EXPORTED)
    }

    override fun onCleared() {
        runCatching { getApplication<Application>().unregisterReceiver(volumeReceiver) }
        super.onCleared()
    }

    fun refresh() {
        _uiState.value = readState()
    }

    fun setStreamVolume(streamType: Int, value: Int) {
        if (audioManager.isVolumeFixed) return
        val min = runCatching { audioManager.getStreamMinVolumeInt(streamType) }.getOrDefault(0)
        val max = runCatching { audioManager.getStreamMaxVolume(streamType) }.getOrDefault(0)
        if (max <= min) return
        val clamped = value.coerceIn(min, max)
        if (clamped > min) {
            lastNonZeroVolume[streamType] = clamped
        }
        runCatching {
            if (clamped > min && audioManager.isStreamMute(streamType)) {
                audioManager.adjustStreamVolume(
                    streamType,
                    AudioManager.ADJUST_UNMUTE,
                    0,
                )
            }
            audioManager.setStreamVolume(streamType, clamped, 0)
        }.onFailure { error ->
            Log.w(TAG, "Failed to set volume for stream $streamType to $clamped", error)
        }
        _uiState.update { current ->
            current.copy(
                ringerMode = audioManager.ringerMode,
                streams =
                    current.streams.map { item ->
                        if (item.streamType == streamType) {
                            item.copy(
                                volume = clamped,
                                isMuted = clamped <= min && isMutableStream(streamType),
                            )
                        } else {
                            item
                        }
                    },
            )
        }
        refresh()
    }

    fun toggleMute(streamType: Int) {
        if (audioManager.isVolumeFixed) return
        val current = _uiState.value.streams.find { it.streamType == streamType } ?: return
        val min = current.minVolume
        val max = current.maxVolume
        if (max <= min) return

        val currentlySilent = current.isMuted || current.volume <= min
        if (currentlySilent) {
            val restored =
                (lastNonZeroVolume[streamType] ?: ((min + max) / 2).coerceAtLeast(min + 1))
                    .coerceIn(min + 1, max)
            runCatching {
                audioManager.adjustStreamVolume(streamType, AudioManager.ADJUST_UNMUTE, 0)
            }
            setStreamVolume(streamType, restored)
        } else {
            lastNonZeroVolume[streamType] = current.volume
            if (min == 0) {
                setStreamVolume(streamType, 0)
            } else {
                runCatching {
                    audioManager.adjustStreamVolume(streamType, AudioManager.ADJUST_MUTE, 0)
                }.onFailure {
                    setStreamVolume(streamType, min)
                }
                refresh()
            }
        }
    }

    fun setRingerMode(mode: Int) {
        if (audioManager.isVolumeFixed) return
        runCatching {
            audioManager.setRingerModeInternal(mode)
        }.onFailure {
            runCatching { audioManager.setRingerMode(mode) }
                .onFailure { error -> Log.w(TAG, "Failed to change ringer mode to $mode", error) }
        }
        refresh()
    }

    private fun readState(): VolumeUiState {
        val fixed = audioManager.isVolumeFixed
        val streams =
            TRACKED_STREAMS.mapNotNull { (streamType, category) ->
                val max = runCatching { audioManager.getStreamMaxVolume(streamType) }.getOrDefault(0)
                if (max <= 0) return@mapNotNull null
                val min =
                    runCatching { audioManager.getStreamMinVolumeInt(streamType) }
                        .getOrDefault(0)
                        .coerceAtMost(max)
                val vol =
                    runCatching { audioManager.getStreamVolume(streamType) }
                        .getOrDefault(min)
                        .coerceIn(min, max)
                val muted = runCatching { audioManager.isStreamMute(streamType) }.getOrDefault(false)
                if (vol > min) {
                    lastNonZeroVolume[streamType] = vol
                }
                VolumeStreamState(
                    streamType = streamType,
                    category = category,
                    volume = vol,
                    minVolume = min,
                    maxVolume = max,
                    isMuted = muted || (min == 0 && vol == 0),
                )
            }
        return VolumeUiState(
            ringerMode = audioManager.ringerMode,
            isVolumeFixed = fixed,
            streams = streams,
        )
    }

    private fun isMutableStream(streamType: Int): Boolean =
        streamType != AudioManager.STREAM_VOICE_CALL &&
            streamType != AudioManager.STREAM_BLUETOOTH_SCO

    companion object {
        private const val TAG = "DolbyVolumeVM"

        private val TRACKED_STREAMS =
            listOf(
                AudioManager.STREAM_MUSIC to VolumeCategory.Primary,
                AudioManager.STREAM_RING to VolumeCategory.Primary,
                AudioManager.STREAM_NOTIFICATION to VolumeCategory.Primary,
                AudioManager.STREAM_ALARM to VolumeCategory.Primary,
                AudioManager.STREAM_VOICE_CALL to VolumeCategory.Primary,
                AudioManager.STREAM_ACCESSIBILITY to VolumeCategory.System,
                AudioManager.STREAM_SYSTEM to VolumeCategory.System,
                AudioManager.STREAM_DTMF to VolumeCategory.System,
                AudioManager.STREAM_BLUETOOTH_SCO to VolumeCategory.System,
            )

        val Factory: ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(
                    modelClass: Class<T>,
                    extras: CreationExtras,
                ): T {
                    val application =
                        checkNotNull(
                            extras[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY]
                        )
                    return VolumeViewModel(application) as T
                }
            }
    }
}
