/*
 * Copyright (C) 2026 Paranoid Android
 *
 * SPDX-License-Identifier: Apache-2.0
 */

@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class,
)

package co.aospa.dolby.ui

import android.media.AudioManager
import android.view.HapticFeedbackConstants
import androidx.annotation.StringRes
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.rounded.AccessibilityNew
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.BluetoothAudio
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Dialpad
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.RingVolume
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Vibration
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import co.aospa.dolby.R
import kotlin.math.roundToInt

/**
 * Dedicated Volume tab inside Dolby Atmos controlling every Android system volume stream and the
 * device ringer mode, synced live with hardware volume keys.
 */
@Composable
fun VolumeScreen(
    state: VolumeUiState,
    scrollState: ScrollState = rememberScrollState(),
    onSetVolume: (streamType: Int, value: Int) -> Unit,
    onToggleMute: (streamType: Int) -> Unit,
    onSetRingerMode: (mode: Int) -> Unit,
) {
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val primaryStreams = remember(state.streams) {
        state.streams.filter { it.category == VolumeCategory.Primary }
    }
    val systemStreams = remember(state.streams) {
        state.streams.filter { it.category == VolumeCategory.System }
    }

    Scaffold(
        modifier = Modifier.fillMaxSize().nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            DolbyTopAppBar(
                title = stringResource(R.string.dolby_volume),
                scrollBehavior = scrollBehavior,
            )
        },
        containerColor = MaterialTheme.colorScheme.background,
    ) { paddingValues ->
        Box(
            modifier = Modifier.padding(paddingValues).fillMaxSize(),
            contentAlignment = Alignment.TopCenter,
        ) {
            Column(
                modifier =
                    Modifier.fillMaxHeight()
                        .widthIn(max = 640.dp)
                        .fillMaxWidth()
                        .verticalScroll(scrollState)
                        .padding(horizontal = 20.dp)
                        .padding(bottom = 104.dp),
            ) {
                SectionLabel(
                    title = stringResource(R.string.dolby_volume_section_ringer),
                    meta = ringerModeLabel(state.ringerMode),
                )
                SettingsGroup {
                    RingerModeRow(
                        ringerMode = state.ringerMode,
                        enabled = !state.isVolumeFixed,
                        onSelect = onSetRingerMode,
                    )
                }

                if (primaryStreams.isNotEmpty()) {
                    SectionLabel(
                        title = stringResource(R.string.dolby_volume_section_primary),
                        meta = stringResource(R.string.dolby_volume_streams_count, primaryStreams.size),
                    )
                    SettingsGroup {
                        primaryStreams.forEach { stream ->
                            VolumeStreamRow(
                                stream = stream,
                                enabled = !state.isVolumeFixed,
                                onVolumeChange = { value -> onSetVolume(stream.streamType, value) },
                                onToggleMute = { onToggleMute(stream.streamType) },
                            )
                        }
                    }
                }

                if (systemStreams.isNotEmpty()) {
                    SectionLabel(
                        title = stringResource(R.string.dolby_volume_section_system),
                        meta = stringResource(R.string.dolby_volume_streams_count, systemStreams.size),
                    )
                    SettingsGroup {
                        systemStreams.forEach { stream ->
                            VolumeStreamRow(
                                stream = stream,
                                enabled = !state.isVolumeFixed,
                                onVolumeChange = { value -> onSetVolume(stream.streamType, value) },
                                onToggleMute = { onToggleMute(stream.streamType) },
                            )
                        }
                    }
                }
            }
        }
    }
}

private data class RingerOption(
    val mode: Int,
    @param:StringRes val labelRes: Int,
    val icon: ImageVector,
)

private val RINGER_OPTIONS =
    listOf(
        RingerOption(
            AudioManager.RINGER_MODE_NORMAL,
            R.string.dolby_volume_ringer_normal,
            Icons.Rounded.NotificationsActive,
        ),
        RingerOption(
            AudioManager.RINGER_MODE_VIBRATE,
            R.string.dolby_volume_ringer_vibrate,
            Icons.Rounded.Vibration,
        ),
        RingerOption(
            AudioManager.RINGER_MODE_SILENT,
            R.string.dolby_volume_ringer_silent,
            Icons.Rounded.NotificationsOff,
        ),
    )

@Composable
private fun ringerModeLabel(mode: Int): String =
    when (mode) {
        AudioManager.RINGER_MODE_VIBRATE -> stringResource(R.string.dolby_volume_ringer_vibrate)
        AudioManager.RINGER_MODE_SILENT -> stringResource(R.string.dolby_volume_ringer_silent)
        else -> stringResource(R.string.dolby_volume_ringer_normal)
    }

@Composable
private fun RingerModeRow(
    ringerMode: Int,
    enabled: Boolean,
    onSelect: (Int) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val view = LocalView.current

    Column(Modifier.fillMaxWidth().background(colors.surfaceContainer)) {
        Row(
            modifier =
                Modifier.fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 14.dp)
                    .selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
        ) {
            RINGER_OPTIONS.forEachIndexed { index, option ->
                val selected = ringerMode == option.mode
                ToggleButton(
                    checked = selected,
                    enabled = enabled,
                    onCheckedChange = { checked ->
                        if (checked && !selected) {
                            view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                            onSelect(option.mode)
                        }
                    },
                    modifier = Modifier.weight(1f).height(68.dp),
                    shapes =
                        when (index) {
                            0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                            RINGER_OPTIONS.lastIndex ->
                                ButtonGroupDefaults.connectedTrailingButtonShapes()
                            else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                        },
                    colors =
                        ToggleButtonDefaults.toggleButtonColors(
                            containerColor = colors.surface,
                            contentColor = colors.onSurfaceVariant,
                            checkedContainerColor = colors.primaryContainer,
                            checkedContentColor = colors.onPrimaryContainer,
                        ),
                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 8.dp),
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            imageVector = option.icon,
                            contentDescription = null,
                            tint = if (selected) colors.primary else colors.onSurfaceVariant,
                            modifier = Modifier.size(22.dp),
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = stringResource(id = option.labelRes),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun VolumeStreamRow(
    stream: VolumeStreamState,
    enabled: Boolean,
    onVolumeChange: (Int) -> Unit,
    onToggleMute: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val view = LocalView.current
    val title = stringResource(id = streamTitleRes(stream.streamType))
    val active = !stream.isMuted && stream.volume > stream.minVolume
    val icon = if (active) streamIcon(stream.streamType) else Icons.AutoMirrored.Rounded.VolumeOff
    val sliderSteps = (stream.maxVolume - stream.minVolume - 1).coerceAtLeast(0)
    var sliderPosition by remember(stream.streamType, stream.volume) {
        mutableFloatStateOf(stream.volume.toFloat())
    }
    val valueText =
        if (stream.isMuted) {
            stringResource(R.string.dolby_volume_muted)
        } else {
            stringResource(R.string.dolby_volume_percent, stream.percent)
        }

    Column(
        modifier =
            Modifier.fillMaxWidth()
                .background(colors.surfaceContainer)
                .padding(horizontal = 16.dp, vertical = 14.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier =
                    Modifier.size(40.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(
                            if (active) colors.primaryContainer else colors.surfaceContainerHighest
                        )
                        .clickable(
                            enabled = enabled,
                            role = Role.Button,
                            onClickLabel = stringResource(R.string.dolby_volume_toggle_mute),
                        ) {
                            view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                            onToggleMute()
                        },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = title,
                    tint = if (active) colors.onPrimaryContainer else colors.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
            }

            Spacer(Modifier.width(13.dp))

            Column(Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text =
                        stringResource(
                            R.string.dolby_volume_level_fraction,
                            stream.volume,
                            stream.maxVolume,
                        ),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Spacer(Modifier.width(8.dp))
            ValuePill(text = valueText)
        }

        Spacer(Modifier.height(6.dp))

        ExpressiveSlider(
            value = sliderPosition,
            onValueChange = { raw ->
                sliderPosition = raw
                val target = raw.roundToInt().coerceIn(stream.minVolume, stream.maxVolume)
                if (target != stream.volume) {
                    view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                    onVolumeChange(target)
                }
            },
            modifier = Modifier.fillMaxWidth(),
            enabled = enabled,
            valueRange = stream.minVolume.toFloat()..stream.maxVolume.toFloat(),
            steps = if (sliderSteps <= 20) sliderSteps else 0,
            colors =
                SliderDefaults.colors(
                    thumbColor = colors.primary,
                    activeTrackColor = colors.primary,
                    inactiveTrackColor = colors.surfaceContainerHighest,
                ),
        )
    }
}

@StringRes
private fun streamTitleRes(streamType: Int): Int =
    when (streamType) {
        AudioManager.STREAM_MUSIC -> R.string.dolby_volume_stream_media
        AudioManager.STREAM_RING -> R.string.dolby_volume_stream_ring
        AudioManager.STREAM_NOTIFICATION -> R.string.dolby_volume_stream_notification
        AudioManager.STREAM_ALARM -> R.string.dolby_volume_stream_alarm
        AudioManager.STREAM_VOICE_CALL -> R.string.dolby_volume_stream_call
        AudioManager.STREAM_ACCESSIBILITY -> R.string.dolby_volume_stream_accessibility
        AudioManager.STREAM_SYSTEM -> R.string.dolby_volume_stream_system
        AudioManager.STREAM_DTMF -> R.string.dolby_volume_stream_dtmf
        AudioManager.STREAM_BLUETOOTH_SCO -> R.string.dolby_volume_stream_bluetooth_call
        else -> R.string.dolby_volume
    }

private fun streamIcon(streamType: Int): ImageVector =
    when (streamType) {
        AudioManager.STREAM_MUSIC -> Icons.Rounded.MusicNote
        AudioManager.STREAM_RING -> Icons.Rounded.RingVolume
        AudioManager.STREAM_NOTIFICATION -> Icons.Rounded.Notifications
        AudioManager.STREAM_ALARM -> Icons.Rounded.Alarm
        AudioManager.STREAM_VOICE_CALL -> Icons.Rounded.Call
        AudioManager.STREAM_ACCESSIBILITY -> Icons.Rounded.AccessibilityNew
        AudioManager.STREAM_SYSTEM -> Icons.Rounded.Tune
        AudioManager.STREAM_DTMF -> Icons.Rounded.Dialpad
        AudioManager.STREAM_BLUETOOTH_SCO -> Icons.Rounded.BluetoothAudio
        else -> Icons.Rounded.MusicNote
    }
