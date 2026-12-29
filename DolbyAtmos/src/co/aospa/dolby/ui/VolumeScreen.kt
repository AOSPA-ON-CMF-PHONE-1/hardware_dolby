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
import android.widget.Toast
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.AccessibilityNew
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.Assistant
import androidx.compose.material.icons.rounded.BluetoothAudio
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Dialpad
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.RingVolume
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Speaker
import androidx.compose.material.icons.rounded.Vibration
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import co.aospa.dolby.R
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Full-featured Volume Control hub inside Dolby Atmos:
 * - Active audio output device card + quick Master Mute / Mic Mute
 * - Ringer mode connected group (Ring / Vibrate / Silent)
 * - Built-in & Custom Volume Presets
 * - All 10 Android system audio streams with -/+ fine step buttons & tap-icon mute
 * - Loudness Volume Boost (+0..15 dB), Stereo L/R Balance, Mono Audio & Feedback Tone
 */
@Composable
fun VolumeScreen(
    state: VolumeUiState,
    scrollState: ScrollState = rememberScrollState(),
    onSetVolume: (streamType: Int, value: Int) -> Unit,
    onNudgeStream: (streamType: Int, delta: Int) -> Unit = { _, _ -> },
    onToggleMute: (streamType: Int) -> Unit,
    onToggleMuteAll: () -> Unit = {},
    onSetRingerMode: (mode: Int) -> Unit,
    onSetMicMuted: (Boolean) -> Unit = {},
    onSetMonoAudio: (Boolean) -> Unit = {},
    onSetPlayTone: (Boolean) -> Unit = {},
    onSetLoudnessBoost: (Int) -> Unit = {},
    onSetStereoBalance: (Float) -> Unit = {},
    onApplyPreset: (VolumePreset) -> Unit = {},
    onSavePreset: (String) -> Boolean = { false },
    onDeletePreset: (String) -> Unit = {},
) {
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val view = LocalView.current
    val context = LocalContext.current
    var showSavePresetDialog by remember { mutableStateOf(false) }

    val primaryStreams = remember(state.streams) { state.streams.filter { it.category == VolumeCategory.PRIMARY } }
    val commStreams = remember(state.streams) { state.streams.filter { it.category == VolumeCategory.COMMUNICATION } }
    val systemStreams = remember(state.streams) { state.streams.filter { it.category == VolumeCategory.SYSTEM } }

    Scaffold(
        modifier = Modifier.fillMaxSize().nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            DolbyTopAppBar(
                title = stringResource(R.string.dolby_volume_title),
                subtitle = "${state.outputDevice.name} · ${ringerModeLabel(state.ringerMode)}",
                scrollBehavior = scrollBehavior,
            )
        },
        containerColor = MaterialTheme.colorScheme.background,
    ) { paddingValues ->
        Box(
            modifier = Modifier.fillMaxSize().padding(paddingValues),
            contentAlignment = Alignment.TopCenter,
        ) {
            Column(
                modifier =
                    Modifier.widthIn(max = 640.dp)
                        .fillMaxWidth()
                        .verticalScroll(scrollState)
                        .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                // Active Audio Output + Master Quick Actions Card
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(28.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                modifier =
                                    Modifier.size(44.dp)
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(MaterialTheme.colorScheme.primary),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector =
                                        when {
                                            state.outputDevice.isWireless -> Icons.Rounded.BluetoothAudio
                                            state.outputDevice.isWired -> Icons.Rounded.Headphones
                                            else -> Icons.Rounded.Speaker
                                        },
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onPrimary,
                                )
                            }
                            Spacer(Modifier.width(14.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    text = state.outputDevice.name,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text =
                                        if (state.isVolumeFixed) "${state.outputDevice.details} · Fixed volume"
                                        else "${state.outputDevice.details} · ${state.streams.size} streams live",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f),
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            FilledTonalButton(
                                onClick = {
                                    view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                    onToggleMuteAll()
                                },
                                modifier = Modifier.weight(1f),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                            ) {
                                Icon(
                                    imageVector =
                                        if (state.allMuted) Icons.AutoMirrored.Rounded.VolumeUp
                                        else Icons.AutoMirrored.Rounded.VolumeOff,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = if (state.allMuted) "Restore All" else "Mute All",
                                    maxLines = 1,
                                )
                            }
                            FilledTonalButton(
                                onClick = {
                                    view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                    onSetMicMuted(!state.isMicMuted)
                                },
                                modifier = Modifier.weight(1f),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                            ) {
                                Icon(
                                    imageVector = if (state.isMicMuted) Icons.Rounded.MicOff else Icons.Rounded.Mic,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = if (state.isMicMuted) "Mic Muted" else "Mic Live",
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }

                // Quick Volume Presets
                SectionLabel(
                    title = "Volume Presets",
                    meta = "${VolumeViewModel.BUILT_IN_PRESETS.size + state.customPresets.size} profiles",
                )
                SettingsGroup {
                    Row(
                        modifier =
                            Modifier.fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        val allPresets = VolumeViewModel.BUILT_IN_PRESETS + state.customPresets
                        allPresets.forEach { preset ->
                            FilterChip(
                                selected = false,
                                onClick = {
                                    view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                    onApplyPreset(preset)
                                    Toast.makeText(context, "Applied '${preset.name}' volume preset", Toast.LENGTH_SHORT).show()
                                },
                                label = { Text(preset.name) },
                                trailingIcon =
                                    if (!preset.isBuiltIn) {
                                        {
                                            Icon(
                                                imageVector = Icons.Rounded.Delete,
                                                contentDescription = "Delete ${preset.name}",
                                                modifier = Modifier.size(16.dp).clickable { onDeletePreset(preset.name) },
                                            )
                                        }
                                    } else null,
                            )
                        }
                        FilledTonalButton(
                            onClick = { showSavePresetDialog = true },
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        ) {
                            Icon(Icons.Rounded.Save, null, Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Save Current", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }

                // Ringer Mode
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

                // Primary Streams
                if (primaryStreams.isNotEmpty()) {
                    SectionLabel(
                        title = stringResource(R.string.dolby_volume_section_main),
                        meta = "${primaryStreams.size} streams",
                    )
                    SettingsGroup {
                        primaryStreams.forEach { stream ->
                            VolumeStreamRow(
                                stream = stream,
                                enabled = !state.isVolumeFixed,
                                onVolumeChange = { onSetVolume(stream.streamType, it) },
                                onNudge = { delta -> onNudgeStream(stream.streamType, delta) },
                                onToggleMute = { onToggleMute(stream.streamType) },
                            )
                        }
                    }
                }

                // Communication Streams
                if (commStreams.isNotEmpty()) {
                    SectionLabel(
                        title = stringResource(R.string.dolby_volume_section_calls),
                        meta = "${commStreams.size} streams",
                    )
                    SettingsGroup {
                        commStreams.forEach { stream ->
                            VolumeStreamRow(
                                stream = stream,
                                enabled = !state.isVolumeFixed,
                                onVolumeChange = { onSetVolume(stream.streamType, it) },
                                onNudge = { delta -> onNudgeStream(stream.streamType, delta) },
                                onToggleMute = { onToggleMute(stream.streamType) },
                            )
                        }
                    }
                }

                // System & Extra Streams
                if (systemStreams.isNotEmpty()) {
                    SectionLabel(
                        title = stringResource(R.string.dolby_volume_section_system),
                        meta = "${systemStreams.size} streams",
                    )
                    SettingsGroup {
                        systemStreams.forEach { stream ->
                            VolumeStreamRow(
                                stream = stream,
                                enabled = !state.isVolumeFixed,
                                onVolumeChange = { onSetVolume(stream.streamType, it) },
                                onNudge = { delta -> onNudgeStream(stream.streamType, delta) },
                                onToggleMute = { onToggleMute(stream.streamType) },
                            )
                        }
                    }
                }

                // Extra Volume Boost, Stereo Balance, Mono Audio & Sound Feedback
                SectionLabel(title = "Audio Boost & Output Controls", meta = "Global")
                SettingsGroup {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        // Loudness Volume Boost
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text("Volume Booster (Loudness)", style = MaterialTheme.typography.titleSmall)
                                Text(
                                    "Extra clean output gain above 100%",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            ValuePill(String.format(Locale.US, "+%.1f dB", state.loudnessBoostMb / 100f))
                        }
                        ExpressiveSlider(
                            value = state.loudnessBoostMb.toFloat(),
                            onValueChange = { onSetLoudnessBoost((it / 50f).roundToInt() * 50) },
                            valueRange = 0f..1500f,
                            enabled = true,
                        )

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

                        // Stereo Balance
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("Left / Right Balance", style = MaterialTheme.typography.titleSmall)
                            ValuePill(
                                when {
                                    abs(state.stereoBalance) < 0.03f -> "Center"
                                    state.stereoBalance < 0f -> "L ${(-state.stereoBalance * 100).roundToInt()}%"
                                    else -> "R ${(state.stereoBalance * 100).roundToInt()}%"
                                }
                            )
                        }
                        ExpressiveSlider(
                            value = state.stereoBalance,
                            onValueChange = {
                                val snapped = if (abs(it) < 0.04f) 0f else (it * 20f).roundToInt() / 20f
                                onSetStereoBalance(snapped)
                            },
                            valueRange = -1f..1f,
                            enabled = true,
                        )

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text("Mono Audio Downmix", style = MaterialTheme.typography.titleSmall)
                                Text(
                                    "Combine stereo channels into both ears",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Switch(checked = state.isMonoAudio, onCheckedChange = onSetMonoAudio)
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text("Audible Volume Feedback", style = MaterialTheme.typography.titleSmall)
                                Text(
                                    "Play sample tone while adjusting volume sliders",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Switch(checked = state.playToneOnChange, onCheckedChange = onSetPlayTone)
                        }
                    }
                }

                Spacer(Modifier.height(104.dp).navigationBarsPadding())
            }
        }
    }

    if (showSavePresetDialog) {
        var name by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showSavePresetDialog = false },
            title = { Text("Save Volume Preset") },
            text = {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Preset name (e.g. Gaming, Office)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (onSavePreset(name)) {
                            Toast.makeText(context, "Saved '$name' volume preset", Toast.LENGTH_SHORT).show()
                            showSavePresetDialog = false
                        }
                    }
                ) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { showSavePresetDialog = false }) { Text("Cancel") }
            },
        )
    }
}

private data class RingerOption(
    val mode: Int,
    @param:androidx.annotation.StringRes val labelRes: Int,
    val icon: ImageVector,
)

private val RINGER_OPTIONS =
    listOf(
        RingerOption(AudioManager.RINGER_MODE_NORMAL, R.string.dolby_volume_ringer_normal, Icons.Rounded.NotificationsActive),
        RingerOption(AudioManager.RINGER_MODE_VIBRATE, R.string.dolby_volume_ringer_vibrate, Icons.Rounded.Vibration),
        RingerOption(AudioManager.RINGER_MODE_SILENT, R.string.dolby_volume_ringer_silent, Icons.Rounded.NotificationsOff),
    )

@Composable
private fun ringerModeLabel(mode: Int): String =
    when (mode) {
        AudioManager.RINGER_MODE_SILENT -> stringResource(R.string.dolby_volume_ringer_silent)
        AudioManager.RINGER_MODE_VIBRATE -> stringResource(R.string.dolby_volume_ringer_vibrate)
        else -> stringResource(R.string.dolby_volume_ringer_normal)
    }

@Composable
private fun RingerModeRow(
    ringerMode: Int,
    enabled: Boolean,
    onSelect: (Int) -> Unit,
) {
    val view = LocalView.current
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
    ) {
        RINGER_OPTIONS.forEachIndexed { index, option ->
            val selected = ringerMode == option.mode
            val shapes =
                when (index) {
                    0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                    RINGER_OPTIONS.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                    else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                }
            ToggleButton(
                checked = selected,
                onCheckedChange = {
                    if (enabled && !selected) {
                        view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                        onSelect(option.mode)
                    }
                },
                enabled = enabled,
                shapes = shapes,
                colors =
                    ToggleButtonDefaults.toggleButtonColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        checkedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                        checkedContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    ),
                modifier = Modifier.weight(1f).semantics { role = Role.RadioButton },
            ) {
                Icon(option.icon, null, Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(
                    text = stringResource(option.labelRes),
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun VolumeStreamRow(
    stream: VolumeStreamState,
    enabled: Boolean,
    onVolumeChange: (Int) -> Unit,
    onNudge: (Int) -> Unit,
    onToggleMute: () -> Unit,
) {
    val view = LocalView.current
    val title = streamTitle(stream.streamType)
    val icon = if (stream.isMuted) Icons.AutoMirrored.Rounded.VolumeOff else streamIcon(stream.streamType)

    var sliderValue by remember(stream.streamType, stream.volume) {
        mutableFloatStateOf(stream.volume.toFloat())
    }
    var lastHapticStep by remember(stream.streamType, stream.volume) {
        mutableStateOf(stream.volume)
    }

    val span = (stream.maxVolume - stream.minVolume).coerceAtLeast(1)
    val displayed = sliderValue.roundToInt().coerceIn(stream.minVolume, stream.maxVolume)
    val displayedPercent = (((displayed - stream.minVolume) * 100f) / span).roundToInt().coerceIn(0, 100)

    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier =
                    Modifier.size(40.dp)
                        .clip(CircleShape)
                        .background(
                            if (stream.isMuted) MaterialTheme.colorScheme.surfaceContainerHighest
                            else MaterialTheme.colorScheme.primaryContainer
                        )
                        .clickable(enabled = enabled) {
                            view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                            onToggleMute()
                        },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = title,
                    tint =
                        if (stream.isMuted) MaterialTheme.colorScheme.onSurfaceVariant
                        else MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(20.dp),
                )
            }

            Spacer(Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color =
                        if (enabled) MaterialTheme.colorScheme.onSurface
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = if (stream.isMuted) "Muted · tap icon to restore" else "Step $displayed / ${stream.maxVolume}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            FilledTonalIconButton(
                onClick = {
                    view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                    onNudge(-1)
                },
                enabled = enabled && displayed > stream.minVolume,
                modifier = Modifier.size(30.dp),
            ) {
                Icon(Icons.Rounded.Remove, contentDescription = "Decrease $title", modifier = Modifier.size(16.dp))
            }
            Spacer(Modifier.width(6.dp))
            ValuePill("$displayedPercent%")
            Spacer(Modifier.width(6.dp))
            FilledTonalIconButton(
                onClick = {
                    view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                    onNudge(+1)
                },
                enabled = enabled && displayed < stream.maxVolume,
                modifier = Modifier.size(30.dp),
            ) {
                Icon(Icons.Rounded.Add, contentDescription = "Increase $title", modifier = Modifier.size(16.dp))
            }
        }

        ExpressiveSlider(
            value = sliderValue.coerceIn(stream.minVolume.toFloat(), stream.maxVolume.toFloat()),
            onValueChange = { raw ->
                sliderValue = raw
                val step = raw.roundToInt().coerceIn(stream.minVolume, stream.maxVolume)
                if (step != lastHapticStep) {
                    lastHapticStep = step
                    view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                    onVolumeChange(step)
                }
            },
            valueRange = stream.minVolume.toFloat()..stream.maxVolume.toFloat(),
            steps = (span - 1).coerceAtLeast(0),
            enabled = enabled,
            onValueChangeFinished = {
                val finalStep = sliderValue.roundToInt().coerceIn(stream.minVolume, stream.maxVolume)
                if (finalStep != stream.volume) onVolumeChange(finalStep)
            },
        )
    }
}

@Composable
private fun streamTitle(streamType: Int): String =
    when (streamType) {
        AudioManager.STREAM_MUSIC -> stringResource(R.string.dolby_volume_stream_media)
        AudioManager.STREAM_RING -> stringResource(R.string.dolby_volume_stream_ring)
        AudioManager.STREAM_NOTIFICATION -> stringResource(R.string.dolby_volume_stream_notification)
        AudioManager.STREAM_ALARM -> stringResource(R.string.dolby_volume_stream_alarm)
        AudioManager.STREAM_VOICE_CALL -> stringResource(R.string.dolby_volume_stream_call)
        AudioManager.STREAM_ACCESSIBILITY -> stringResource(R.string.dolby_volume_stream_accessibility)
        AudioManager.STREAM_SYSTEM -> stringResource(R.string.dolby_volume_stream_system)
        AudioManager.STREAM_DTMF -> stringResource(R.string.dolby_volume_stream_dtmf)
        AudioManager.STREAM_BLUETOOTH_SCO -> stringResource(R.string.dolby_volume_stream_bluetooth_call)
        AudioManager.STREAM_ASSISTANT -> "Voice Assistant"
        else -> stringResource(R.string.dolby_volume_stream_media)
    }

private fun streamIcon(streamType: Int): ImageVector =
    when (streamType) {
        AudioManager.STREAM_MUSIC -> Icons.Rounded.MusicNote
        AudioManager.STREAM_RING -> Icons.Rounded.RingVolume
        AudioManager.STREAM_NOTIFICATION -> Icons.Rounded.Notifications
        AudioManager.STREAM_ALARM -> Icons.Rounded.Alarm
        AudioManager.STREAM_VOICE_CALL -> Icons.Rounded.Call
        AudioManager.STREAM_ACCESSIBILITY -> Icons.Rounded.AccessibilityNew
        AudioManager.STREAM_SYSTEM -> Icons.Rounded.Settings
        AudioManager.STREAM_DTMF -> Icons.Rounded.Dialpad
        AudioManager.STREAM_BLUETOOTH_SCO -> Icons.Rounded.BluetoothAudio
        AudioManager.STREAM_ASSISTANT -> Icons.Rounded.Assistant
        else -> Icons.AutoMirrored.Rounded.VolumeUp
    }
