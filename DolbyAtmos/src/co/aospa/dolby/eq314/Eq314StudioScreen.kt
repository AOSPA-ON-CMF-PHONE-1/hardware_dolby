/*
 * Copyright (C) 2026 Paranoid Android
 *
 * SPDX-License-Identifier: Apache-2.0
 */

@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class,
)

package co.aospa.dolby.eq314

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.view.HapticFeedbackConstants
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Upload
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ToggleButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import co.aospa.dolby.ui.ExpressiveSlider
import co.aospa.dolby.ui.SectionLabel
import co.aospa.dolby.ui.SettingsGroup
import co.aospa.dolby.ui.ValuePill
import java.util.Locale
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * Material 3 Expressive Equalizer314 Studio screen (Parametric PEQ + 10/15/31-band Graphic EQ +
 * Interactive Frequency Curve + Presets + EqualizerAPO Import/Export).
 */
@Composable
fun Eq314StudioContent(
    viewModel: Eq314ViewModel,
    scrollState: ScrollState = rememberScrollState(),
    bottomPadding: Dp = 112.dp,
) {
    val state by viewModel.state.collectAsState()
    val context = LocalContext.current
    val view = LocalView.current

    var selectedFilterId by remember(state.parametricFilters) {
        mutableIntStateOf(state.parametricFilters.firstOrNull()?.id ?: 1)
    }
    var showSaveDialog by remember { mutableStateOf(false) }
    var showImportApoDialog by remember { mutableStateOf(false) }

    val exportApoLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
            if (uri != null) {
                runCatching {
                    context.contentResolver.openOutputStream(uri)?.use { out ->
                        out.write(viewModel.exportApoText().toByteArray(Charsets.UTF_8))
                    }
                    Toast.makeText(context, "Exported EqualizerAPO file", Toast.LENGTH_SHORT).show()
                }.onFailure {
                    Toast.makeText(context, "Export failed: ${it.message}", Toast.LENGTH_SHORT).show()
                }
            }
        }

    val importApoLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) {
                runCatching {
                    val content =
                        context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                            ?: ""
                    if (viewModel.importApoText(content, "APO Import")) {
                        Toast.makeText(context, "Imported EqualizerAPO preset", Toast.LENGTH_SHORT).show()
                    } else {
                        Toast.makeText(context, "No valid EqualizerAPO directives found", Toast.LENGTH_SHORT).show()
                    }
                }.onFailure {
                    Toast.makeText(context, "Import failed: ${it.message}", Toast.LENGTH_SHORT).show()
                }
            }
        }

    Column(
        modifier =
            Modifier.fillMaxSize()
                .verticalScroll(scrollState)
                .padding(horizontal = 16.dp)
                .widthIn(max = 640.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        // Master Hero Card
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(28.dp),
            colors =
                CardDefaults.cardColors(
                    containerColor =
                        if (state.enabled) MaterialTheme.colorScheme.primaryContainer
                        else MaterialTheme.colorScheme.surfaceContainerHigh,
                ),
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier =
                            Modifier.size(44.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(
                                    if (state.enabled) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.surfaceContainerHighest
                                ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.GraphicEq,
                            contentDescription = null,
                            tint =
                                if (state.enabled) MaterialTheme.colorScheme.onPrimary
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = "Equalizer 314 Studio",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color =
                                if (state.enabled) MaterialTheme.colorScheme.onPrimaryContainer
                                else MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = "${state.engineStatus} · ${state.activePresetName}",
                            style = MaterialTheme.typography.bodySmall,
                            color =
                                if (state.enabled) MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Switch(
                        checked = state.enabled,
                        onCheckedChange = {
                            view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                            viewModel.setEnabled(it)
                        },
                    )
                }

                // Quick action chips: Save, Auto-Preamp, Import APO, Export APO, Reset
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FilledTonalButton(
                        onClick = { showSaveDialog = true },
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    ) {
                        Icon(Icons.Rounded.Save, null, Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Save Preset", style = MaterialTheme.typography.labelMedium)
                    }
                    FilledTonalButton(
                        onClick = {
                            viewModel.autoPreamp()
                            Toast.makeText(context, "Preamp matched to peak gain", Toast.LENGTH_SHORT).show()
                        },
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    ) {
                        Icon(Icons.Rounded.AutoFixHigh, null, Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Auto-Preamp", style = MaterialTheme.typography.labelMedium)
                    }
                    FilledTonalButton(
                        onClick = { importApoLauncher.launch(arrayOf("text/*", "*/*")) },
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    ) {
                        Icon(Icons.Rounded.Upload, null, Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Import APO", style = MaterialTheme.typography.labelMedium)
                    }
                    FilledTonalButton(
                        onClick = { exportApoLauncher.launch("dolby_eq314_preset.txt") },
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    ) {
                        Icon(Icons.Rounded.Download, null, Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Export APO", style = MaterialTheme.typography.labelMedium)
                    }
                    OutlinedButton(
                        onClick = { showImportApoDialog = true },
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    ) {
                        Icon(Icons.Rounded.ContentCopy, null, Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Paste APO", style = MaterialTheme.typography.labelMedium)
                    }
                    OutlinedButton(
                        onClick = { viewModel.resetEqGains() },
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    ) {
                        Icon(Icons.Rounded.RestartAlt, null, Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Flat", style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }

        // EQ Architecture Mode Switcher: Parametric | Graphic | Hybrid
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
        ) {
            val modes = listOf(
                Eq314Mode.PARAMETRIC to "Parametric",
                Eq314Mode.GRAPHIC to "Graphic 31",
                Eq314Mode.HYBRID to "Hybrid",
            )
            modes.forEachIndexed { idx, (mode, label) ->
                ToggleButton(
                    checked = state.mode == mode,
                    onCheckedChange = {
                        view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                        viewModel.setMode(mode)
                    },
                    modifier = Modifier.weight(1f).semantics { role = Role.RadioButton },
                    shapes =
                        when (idx) {
                            0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                            modes.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                            else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                        },
                ) {
                    Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }

        // Interactive Frequency Response Curve Canvas
        SectionLabel(
            title = "Frequency Response",
            meta = String.format(Locale.US, "Preamp %+.1f dB", state.preampDb),
        )
        SettingsGroup {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Eq314FrequencyCurveCanvas(
                    state = state,
                    selectedFilterId = selectedFilterId,
                    onSelectFilter = { selectedFilterId = it },
                    onDragFilter = { filter -> viewModel.updateParametricFilter(filter) },
                    modifier = Modifier.fillMaxWidth().height(210.dp),
                )
                // Preamp Slider
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "Master Preamp Gain",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    ValuePill(String.format(Locale.US, "%+.1f dB", state.preampDb))
                }
                ExpressiveSlider(
                    value = state.preampDb,
                    onValueChange = { viewModel.setPreampDb((it * 2f).roundToInt() / 2f) },
                    valueRange = -18f..18f,
                    steps = 71,
                    enabled = true,
                )
            }
        }

        // Built-in & Custom Presets Strip
        SectionLabel(title = "Studio Presets", meta = "${builtInEq314Presets().size + state.customPresets.size}")
        SettingsGroup {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val allPresets = remember(state.customPresets) { builtInEq314Presets() + state.customPresets }
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    allPresets.forEach { preset ->
                        FilterChip(
                            selected = state.activePresetName == preset.name,
                            onClick = {
                                view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                viewModel.applyPreset(preset)
                            },
                            label = { Text(preset.name) },
                            trailingIcon =
                                if (!preset.isBuiltIn) {
                                    {
                                        Icon(
                                            imageVector = Icons.Rounded.Delete,
                                            contentDescription = "Delete ${preset.name}",
                                            modifier =
                                                Modifier.size(16.dp).clickable {
                                                    viewModel.deleteCustomPreset(preset.name)
                                                },
                                        )
                                    }
                                } else null,
                        )
                    }
                }
            }
        }

        // Parametric EQ Filter Editor
        if (state.mode == Eq314Mode.PARAMETRIC || state.mode == Eq314Mode.HYBRID) {
            SectionLabel(
                title = "Parametric Filters",
                meta = "${state.parametricFilters.size} bands · Drag curve nodes or tune below",
            )
            SettingsGroup {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        state.parametricFilters.forEachIndexed { idx, filter ->
                            FilterChip(
                                selected = filter.id == selectedFilterId,
                                onClick = { selectedFilterId = filter.id },
                                label = {
                                    Text(
                                        "${idx + 1} · ${formatHz(filter.frequencyHz)} (${String.format(Locale.US, "%+.1f", filter.gainDb)})",
                                        style = MaterialTheme.typography.labelMedium,
                                    )
                                },
                            )
                        }
                        if (state.parametricFilters.size < 16) {
                            FilledTonalIconButton(
                                onClick = {
                                    viewModel.addParametricFilter()
                                    val nextId = (state.parametricFilters.maxOfOrNull { it.id } ?: 0) + 1
                                    selectedFilterId = nextId
                                },
                                modifier = Modifier.size(34.dp),
                            ) {
                                Icon(Icons.Rounded.Add, contentDescription = "Add Filter", modifier = Modifier.size(18.dp))
                            }
                        }
                    }

                    val activeFilter =
                        state.parametricFilters.find { it.id == selectedFilterId }
                            ?: state.parametricFilters.firstOrNull()

                    if (activeFilter != null) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = "Filter Enabled (${activeFilter.type.displayName})",
                                style = MaterialTheme.typography.titleSmall,
                            )
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (state.parametricFilters.size > 1) {
                                    IconButton(
                                        onClick = {
                                            val fallbackId =
                                                state.parametricFilters.firstOrNull { it.id != activeFilter.id }?.id ?: 1
                                            selectedFilterId = fallbackId
                                            viewModel.removeParametricFilter(activeFilter.id)
                                        }
                                    ) {
                                        Icon(
                                            Icons.Rounded.Delete,
                                            contentDescription = "Remove Filter",
                                            tint = MaterialTheme.colorScheme.error,
                                        )
                                    }
                                }
                                Switch(
                                    checked = activeFilter.enabled,
                                    onCheckedChange = {
                                        viewModel.updateParametricFilter(activeFilter.copy(enabled = it))
                                    },
                                )
                            }
                        }

                        // Filter type chips
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            FilterType.entries.forEach { ft ->
                                FilterChip(
                                    selected = activeFilter.type == ft,
                                    onClick = {
                                        viewModel.updateParametricFilter(activeFilter.copy(type = ft))
                                    },
                                    label = { Text(ft.displayName, style = MaterialTheme.typography.labelSmall) },
                                )
                            }
                        }

                        // Frequency slider (log scale 20Hz..20kHz)
                        ParamSliderRow(
                            label = "Frequency",
                            valueText = formatHz(activeFilter.frequencyHz),
                            value = BiquadMath.freqToNorm(activeFilter.frequencyHz),
                            range = 0f..1f,
                            enabled = activeFilter.enabled,
                            onChange = { norm ->
                                val hz = BiquadMath.normToFreq(norm)
                                val rounded = if (hz < 100f) hz.roundToInt().toFloat() else (hz / 5f).roundToInt() * 5f
                                viewModel.updateParametricFilter(activeFilter.copy(frequencyHz = rounded.coerceIn(20f, 20000f)))
                            },
                        )

                        // Gain slider (-20..+20 dB)
                        ParamSliderRow(
                            label = "Gain",
                            valueText = String.format(Locale.US, "%+.1f dB", activeFilter.gainDb),
                            value = activeFilter.gainDb,
                            range = -20f..20f,
                            enabled = activeFilter.enabled,
                            onChange = { g ->
                                val rounded = (g * 2f).roundToInt() / 2f
                                viewModel.updateParametricFilter(activeFilter.copy(gainDb = rounded))
                            },
                        )

                        // Q factor slider (0.1..12.0)
                        ParamSliderRow(
                            label = "Q Factor (Bandwidth)",
                            valueText = String.format(Locale.US, "Q %.2f", activeFilter.q),
                            value = activeFilter.q,
                            range = 0.2f..10.0f,
                            enabled = activeFilter.enabled,
                            onChange = { q ->
                                val rounded = (q * 20f).roundToInt() / 20f
                                viewModel.updateParametricFilter(activeFilter.copy(q = rounded))
                            },
                        )
                    }
                }
            }
        }

        // Graphic 10 / 15 / 31-Band ISO Equalizer
        if (state.mode == Eq314Mode.GRAPHIC || state.mode == Eq314Mode.HYBRID) {
            SectionLabel(
                title = "ISO Graphic Equalizer",
                meta = state.graphicResolution.label,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
            ) {
                GraphicResolution.entries.forEachIndexed { idx, res ->
                    ToggleButton(
                        checked = state.graphicResolution == res,
                        onCheckedChange = { viewModel.setGraphicResolution(res) },
                        modifier = Modifier.weight(1f).semantics { role = Role.RadioButton },
                        shapes =
                            when (idx) {
                                0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                                GraphicResolution.entries.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                                else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                            },
                    ) {
                        Text(res.label)
                    }
                }
            }
            SettingsGroup {
                val activeIndices =
                    when (state.graphicResolution) {
                        GraphicResolution.BANDS_10 -> ISO_10_INDICES
                        GraphicResolution.BANDS_15 -> ISO_15_INDICES
                        GraphicResolution.BANDS_31 -> ISO_31_FREQUENCIES.indices.toList()
                    }
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    activeIndices.forEachIndexed { pos, idx31 ->
                        val freq = ISO_31_FREQUENCIES[idx31]
                        val gain = state.graphicGainsDb.getOrElse(idx31) { 0f }
                        ParamSliderRow(
                            label = formatHz(freq),
                            valueText = String.format(Locale.US, "%+.1f dB", gain),
                            value = gain,
                            range = -15f..15f,
                            enabled = true,
                            onChange = { g ->
                                viewModel.setGraphicBandGain(idx31, (g * 2f).roundToInt() / 2f)
                            },
                        )
                        if (pos < activeIndices.lastIndex) {
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(bottomPadding).navigationBarsPadding())
    }

    if (showSaveDialog) {
        var name by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showSaveDialog = false },
            title = { Text("Save Studio Preset") },
            text = {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Preset name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (viewModel.saveCustomPreset(name)) {
                            Toast.makeText(context, "Saved preset '$name'", Toast.LENGTH_SHORT).show()
                            showSaveDialog = false
                        }
                    }
                ) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { showSaveDialog = false }) { Text("Cancel") }
            },
        )
    }

    if (showImportApoDialog) {
        var apoText by remember { mutableStateOf("") }
        var presetName by remember { mutableStateOf("APO Custom") }
        AlertDialog(
            onDismissRequest = { showImportApoDialog = false },
            title = { Text("Import EqualizerAPO Text") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = presetName,
                        onValueChange = { presetName = it },
                        label = { Text("Preset Name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = apoText,
                        onValueChange = { apoText = it },
                        label = { Text("Paste Preamp / Filter / GraphicEQ lines") },
                        minLines = 5,
                        maxLines = 9,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(
                            onClick = {
                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                apoText = cm.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString() ?: ""
                            }
                        ) { Text("Paste Clipboard") }
                        TextButton(
                            onClick = {
                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                cm.setPrimaryClip(ClipData.newPlainText("EqualizerAPO", viewModel.exportApoText()))
                                Toast.makeText(context, "Copied current APO config", Toast.LENGTH_SHORT).show()
                            }
                        ) { Text("Copy Current") }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (viewModel.importApoText(apoText, presetName.ifBlank { "APO Import" })) {
                            Toast.makeText(context, "Applied EqualizerAPO preset", Toast.LENGTH_SHORT).show()
                            showImportApoDialog = false
                        } else {
                            Toast.makeText(context, "Could not parse APO directives", Toast.LENGTH_SHORT).show()
                        }
                    }
                ) { Text("Import") }
            },
            dismissButton = {
                TextButton(onClick = { showImportApoDialog = false }) { Text("Cancel") }
            },
        )
    }
}

/**
 * Material 3 Expressive Dynamics & FX Studio screen:
 * - 4-Band Multiband Compressor (MBC) with live Transfer Curve Canvas
 * - Brickwall Limiter with live Ceiling Curve Canvas
 * - Loudness Enhancer, Bass Boost, Virtualizer, Stereo L/R Balance & Trim, Environmental Reverb
 */
@Composable
fun Eq314DynamicsContent(
    viewModel: Eq314ViewModel,
    scrollState: ScrollState = rememberScrollState(),
    bottomPadding: Dp = 112.dp,
) {
    val state by viewModel.state.collectAsState()
    var selectedMbcIndex by remember { mutableIntStateOf(0) }
    val activeBand = state.mbcBands.getOrElse(selectedMbcIndex) { state.mbcBands.first() }

    Column(
        modifier =
            Modifier.fillMaxSize()
                .verticalScroll(scrollState)
                .padding(horizontal = 16.dp)
                .widthIn(max = 640.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        // Multiband Compressor (4-Band MBC)
        SectionLabel(
            title = "Multiband Compressor (MBC)",
            meta = if (state.mbcEnabled && state.enabled) "4 Bands Active" else "Bypassed",
        )
        SettingsGroup {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("Enable 4-Band Compressor", style = MaterialTheme.typography.titleSmall)
                        Text(
                            "Independent dynamics per frequency band",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = state.mbcEnabled,
                        onCheckedChange = {
                            if (it && !state.enabled) viewModel.setEnabled(true)
                            viewModel.setMbcEnabled(it)
                        },
                    )
                }

                // Band Selector
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
                ) {
                    state.mbcBands.forEachIndexed { idx, band ->
                        ToggleButton(
                            checked = selectedMbcIndex == idx,
                            onCheckedChange = { selectedMbcIndex = idx },
                            modifier = Modifier.weight(1f).semantics { role = Role.RadioButton },
                            shapes =
                                when (idx) {
                                    0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                                    state.mbcBands.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                                    else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                                },
                        ) {
                            Text(band.name, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }

                // Live Transfer Curve Canvas
                CompressorTransferCurveCanvas(
                    band = activeBand,
                    active = state.enabled && state.mbcEnabled && activeBand.enabled,
                    modifier = Modifier.fillMaxWidth().height(175.dp),
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text("${activeBand.name} Band Enabled", style = MaterialTheme.typography.labelLarge)
                    Switch(
                        checked = activeBand.enabled,
                        onCheckedChange = { viewModel.updateMbcBand(activeBand.copy(enabled = it)) },
                    )
                }

                ParamSliderRow(
                    label = "Threshold",
                    valueText = String.format(Locale.US, "%.1f dB", activeBand.thresholdDb),
                    value = activeBand.thresholdDb,
                    range = -50f..0f,
                    enabled = activeBand.enabled,
                    onChange = { viewModel.updateMbcBand(activeBand.copy(thresholdDb = it.roundToInt().toFloat())) },
                )
                ParamSliderRow(
                    label = "Ratio",
                    valueText = String.format(Locale.US, "%.1f:1", activeBand.ratio),
                    value = activeBand.ratio,
                    range = 1f..12f,
                    enabled = activeBand.enabled,
                    onChange = { viewModel.updateMbcBand(activeBand.copy(ratio = (it * 10f).roundToInt() / 10f)) },
                )
                ParamSliderRow(
                    label = "Soft Knee Width",
                    valueText = String.format(Locale.US, "%.0f dB", activeBand.kneeWidthDb),
                    value = activeBand.kneeWidthDb,
                    range = 0f..24f,
                    enabled = activeBand.enabled,
                    onChange = { viewModel.updateMbcBand(activeBand.copy(kneeWidthDb = it.roundToInt().toFloat())) },
                )
                ParamSliderRow(
                    label = "Attack Time",
                    valueText = String.format(Locale.US, "%.0f ms", activeBand.attackMs),
                    value = activeBand.attackMs,
                    range = 1f..120f,
                    enabled = activeBand.enabled,
                    onChange = { viewModel.updateMbcBand(activeBand.copy(attackMs = it.roundToInt().toFloat())) },
                )
                ParamSliderRow(
                    label = "Release Time",
                    valueText = String.format(Locale.US, "%.0f ms", activeBand.releaseMs),
                    value = activeBand.releaseMs,
                    range = 10f..500f,
                    enabled = activeBand.enabled,
                    onChange = { viewModel.updateMbcBand(activeBand.copy(releaseMs = (it / 5f).roundToInt() * 5f)) },
                )
                ParamSliderRow(
                    label = "Noise Gate Threshold",
                    valueText = String.format(Locale.US, "%.0f dB", activeBand.noiseGateThresholdDb),
                    value = activeBand.noiseGateThresholdDb,
                    range = -85f..-25f,
                    enabled = activeBand.enabled,
                    onChange = { viewModel.updateMbcBand(activeBand.copy(noiseGateThresholdDb = it.roundToInt().toFloat())) },
                )
                ParamSliderRow(
                    label = "Band Post-Gain",
                    valueText = String.format(Locale.US, "%+.1f dB", activeBand.postGainDb),
                    value = activeBand.postGainDb,
                    range = -12f..12f,
                    enabled = activeBand.enabled,
                    onChange = { viewModel.updateMbcBand(activeBand.copy(postGainDb = (it * 2f).roundToInt() / 2f)) },
                )
            }
        }

        // Brickwall Limiter
        SectionLabel(
            title = "Master Limiter",
            meta = if (state.limiter.enabled && state.enabled) String.format(Locale.US, "%.1f dB ceiling", state.limiter.thresholdDb) else "Off",
        )
        SettingsGroup {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("Brickwall Peak Limiter", style = MaterialTheme.typography.titleSmall)
                        Text(
                            "Prevents clipping when boosting bass or loudness",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = state.limiter.enabled,
                        onCheckedChange = {
                            if (it && !state.enabled) viewModel.setEnabled(true)
                            viewModel.updateLimiter(state.limiter.copy(enabled = it))
                        },
                    )
                }

                LimiterCeilingCanvas(
                    limiter = state.limiter,
                    active = state.enabled && state.limiter.enabled,
                    modifier = Modifier.fillMaxWidth().height(145.dp),
                )

                ParamSliderRow(
                    label = "Ceiling Threshold",
                    valueText = String.format(Locale.US, "%.1f dB", state.limiter.thresholdDb),
                    value = state.limiter.thresholdDb,
                    range = -24f..0f,
                    enabled = state.limiter.enabled,
                    onChange = {
                        viewModel.updateLimiter(state.limiter.copy(thresholdDb = (it * 2f).roundToInt() / 2f))
                    },
                )
                ParamSliderRow(
                    label = "Limiter Ratio",
                    valueText = String.format(Locale.US, "%.0f:1", state.limiter.ratio),
                    value = state.limiter.ratio,
                    range = 1f..20f,
                    enabled = state.limiter.enabled,
                    onChange = { viewModel.updateLimiter(state.limiter.copy(ratio = it.roundToInt().toFloat())) },
                )
                ParamSliderRow(
                    label = "Attack / Release",
                    valueText = String.format(Locale.US, "%.1f ms / %.0f ms", state.limiter.attackMs, state.limiter.releaseMs),
                    value = state.limiter.releaseMs,
                    range = 10f..300f,
                    enabled = state.limiter.enabled,
                    onChange = { viewModel.updateLimiter(state.limiter.copy(releaseMs = (it / 5f).roundToInt() * 5f)) },
                )
                ParamSliderRow(
                    label = "Makeup Post-Gain",
                    valueText = String.format(Locale.US, "%+.1f dB", state.limiter.postGainDb),
                    value = state.limiter.postGainDb,
                    range = -6f..12f,
                    enabled = state.limiter.enabled,
                    onChange = {
                        viewModel.updateLimiter(state.limiter.copy(postGainDb = (it * 2f).roundToInt() / 2f))
                    },
                )
            }
        }

        // Loudness, Bass Boost, Virtualizer & Channel Balance
        SectionLabel(title = "Stage, Boost & Balance", meta = "Session 0 FX")
        SettingsGroup {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                ParamSliderRow(
                    label = "Loudness Enhancer Boost",
                    valueText = String.format(Locale.US, "+%.1f dB", state.loudnessGainMb / 100f),
                    value = state.loudnessGainMb.toFloat(),
                    range = 0f..1500f,
                    enabled = true,
                    onChange = { viewModel.setLoudnessGainMb((it / 50f).roundToInt() * 50) },
                )
                ParamSliderRow(
                    label = "Sub-Bass Enhancer",
                    valueText = "${(state.bassBoostStrength / 10)}%",
                    value = state.bassBoostStrength.toFloat(),
                    range = 0f..1000f,
                    enabled = true,
                    onChange = {
                        if (it > 0 && !state.enabled) viewModel.setEnabled(true)
                        viewModel.setBassBoostStrength((it / 25f).roundToInt() * 25)
                    },
                )
                ParamSliderRow(
                    label = "Spatial Virtualizer",
                    valueText = "${(state.virtualizerStrength / 10)}%",
                    value = state.virtualizerStrength.toFloat(),
                    range = 0f..1000f,
                    enabled = true,
                    onChange = {
                        if (it > 0 && !state.enabled) viewModel.setEnabled(true)
                        viewModel.setVirtualizerStrength((it / 25f).roundToInt() * 25)
                    },
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                ParamSliderRow(
                    label = "Stereo L / R Balance",
                    valueText =
                        when {
                            abs(state.balance.balance) < 0.03f -> "Center"
                            state.balance.balance < 0f -> "Left ${(-state.balance.balance * 100).roundToInt()}%"
                            else -> "Right ${(state.balance.balance * 100).roundToInt()}%"
                        },
                    value = state.balance.balance,
                    range = -1f..1f,
                    enabled = true,
                    onChange = {
                        val snapped = if (abs(it) < 0.04f) 0f else (it * 20f).roundToInt() / 20f
                        viewModel.updateBalance(state.balance.copy(balance = snapped))
                    },
                )
                ParamSliderRow(
                    label = "Left Channel Trim",
                    valueText = String.format(Locale.US, "%+.1f dB", state.balance.leftTrimDb),
                    value = state.balance.leftTrimDb,
                    range = -12f..6f,
                    enabled = true,
                    onChange = {
                        viewModel.updateBalance(state.balance.copy(leftTrimDb = (it * 2f).roundToInt() / 2f))
                    },
                )
                ParamSliderRow(
                    label = "Right Channel Trim",
                    valueText = String.format(Locale.US, "%+.1f dB", state.balance.rightTrimDb),
                    value = state.balance.rightTrimDb,
                    range = -12f..6f,
                    enabled = true,
                    onChange = {
                        viewModel.updateBalance(state.balance.copy(rightTrimDb = (it * 2f).roundToInt() / 2f))
                    },
                )
            }
        }

        // Environmental Reverb
        SectionLabel(
            title = "Environmental Reverb",
            meta = if (state.reverb.enabled && state.enabled) "${state.reverb.decayTimeMs} ms" else "Off",
        )
        SettingsGroup {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text("Acoustic Room Reverb", style = MaterialTheme.typography.titleSmall)
                    Switch(
                        checked = state.reverb.enabled,
                        onCheckedChange = {
                            if (it && !state.enabled) viewModel.setEnabled(true)
                            viewModel.updateReverb(state.reverb.copy(enabled = it))
                        },
                    )
                }
                ParamSliderRow(
                    label = "Room Level",
                    valueText = String.format(Locale.US, "%.1f dB", state.reverb.roomLevelMb / 100f),
                    value = state.reverb.roomLevelMb.toFloat(),
                    range = -4000f..0f,
                    enabled = state.reverb.enabled,
                    onChange = { viewModel.updateReverb(state.reverb.copy(roomLevelMb = (it / 100f).roundToInt() * 100)) },
                )
                ParamSliderRow(
                    label = "Decay Time",
                    valueText = "${state.reverb.decayTimeMs} ms",
                    value = state.reverb.decayTimeMs.toFloat(),
                    range = 100f..4000f,
                    enabled = state.reverb.enabled,
                    onChange = { viewModel.updateReverb(state.reverb.copy(decayTimeMs = (it / 50f).roundToInt() * 50)) },
                )
                ParamSliderRow(
                    label = "Diffusion",
                    valueText = "${state.reverb.diffusionPermille / 10}%",
                    value = state.reverb.diffusionPermille.toFloat(),
                    range = 0f..1000f,
                    enabled = state.reverb.enabled,
                    onChange = { viewModel.updateReverb(state.reverb.copy(diffusionPermille = (it / 25f).roundToInt() * 25)) },
                )
                ParamSliderRow(
                    label = "Density",
                    valueText = "${state.reverb.densityPermille / 10}%",
                    value = state.reverb.densityPermille.toFloat(),
                    range = 0f..1000f,
                    enabled = state.reverb.enabled,
                    onChange = { viewModel.updateReverb(state.reverb.copy(densityPermille = (it / 25f).roundToInt() * 25)) },
                )
            }
        }

        Spacer(Modifier.height(bottomPadding).navigationBarsPadding())
    }
}

@Composable
private fun ParamSliderRow(
    label: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    enabled: Boolean,
    onChange: (Float) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                color =
                    if (enabled) MaterialTheme.colorScheme.onSurface
                    else MaterialTheme.colorScheme.onSurfaceVariant,
            )
            ValuePill(valueText)
        }
        ExpressiveSlider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onChange,
            valueRange = range,
            enabled = enabled,
        )
    }
}

@Composable
private fun Eq314FrequencyCurveCanvas(
    state: Eq314State,
    selectedFilterId: Int,
    onSelectFilter: (Int) -> Unit,
    onDragFilter: (ParametricFilter) -> Unit,
    modifier: Modifier = Modifier,
) {
    val primary = MaterialTheme.colorScheme.primary
    val tertiary = MaterialTheme.colorScheme.tertiary
    val gridColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
    val zeroLineColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f)
    val bgColor = MaterialTheme.colorScheme.surfaceContainerLowest
    val onPrimary = MaterialTheme.colorScheme.onPrimary

    val maxDb = 18f

    Box(
        modifier =
            modifier
                .clip(RoundedCornerShape(20.dp))
                .background(bgColor)
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f), RoundedCornerShape(20.dp))
    ) {
        Canvas(
            modifier =
                Modifier.fillMaxSize()
                    .pointerInput(state.parametricFilters, state.mode) {
                        detectTapGestures { offset ->
                            if (state.mode == Eq314Mode.GRAPHIC) return@detectTapGestures
                            val w = size.width.toFloat()
                            val h = size.height.toFloat()
                            val hit =
                                state.parametricFilters.minByOrNull { f ->
                                    val fx = BiquadMath.freqToNorm(f.frequencyHz) * w
                                    val fy = ((maxDb - f.gainDb) / (2f * maxDb)) * h
                                    hypot(offset.x - fx, offset.y - fy)
                                }
                            if (hit != null) onSelectFilter(hit.id)
                        }
                    }
                    .pointerInput(state.parametricFilters, state.mode, selectedFilterId) {
                        var draggingId: Int? = null
                        detectDragGestures(
                            onDragStart = { offset ->
                                if (state.mode == Eq314Mode.GRAPHIC) return@detectDragGestures
                                val w = size.width.toFloat()
                                val h = size.height.toFloat()
                                val nearest =
                                    state.parametricFilters.minByOrNull { f ->
                                        val fx = BiquadMath.freqToNorm(f.frequencyHz) * w
                                        val fy = ((maxDb - f.gainDb) / (2f * maxDb)) * h
                                        hypot(offset.x - fx, offset.y - fy)
                                    }
                                draggingId = nearest?.id
                                if (nearest != null) onSelectFilter(nearest.id)
                            },
                            onDrag = { change, _ ->
                                val id = draggingId ?: return@detectDragGestures
                                val current = state.parametricFilters.find { it.id == id } ?: return@detectDragGestures
                                change.consume()
                                val normX = (change.position.x / size.width.toFloat()).coerceIn(0f, 1f)
                                val normY = (change.position.y / size.height.toFloat()).coerceIn(0f, 1f)
                                val newHz = BiquadMath.normToFreq(normX)
                                val newDb = (((1f - normY) * 2f * maxDb - maxDb) * 2f).roundToInt() / 2f
                                onDragFilter(
                                    current.copy(
                                        frequencyHz = newHz.coerceIn(20f, 20000f),
                                        gainDb = newDb.coerceIn(-20f, 20f),
                                    )
                                )
                            },
                            onDragEnd = { draggingId = null },
                            onDragCancel = { draggingId = null },
                        )
                    }
        ) {
            val w = size.width
            val h = size.height
            val midY = h / 2f

            // Vertical log-frequency grid lines (50, 100, 250, 500, 1k, 2k, 5k, 10k)
            val gridFreqs = listOf(50f, 100f, 250f, 500f, 1000f, 2000f, 5000f, 10000f)
            gridFreqs.forEach { gf ->
                val x = BiquadMath.freqToNorm(gf) * w
                drawLine(gridColor, Offset(x, 0f), Offset(x, h), strokeWidth = 1f)
            }

            // Horizontal dB lines (-12, -6, 0, +6, +12)
            listOf(-12f, -6f, 6f, 12f).forEach { db ->
                val y = ((maxDb - db) / (2f * maxDb)) * h
                drawLine(
                    gridColor,
                    Offset(0f, y),
                    Offset(w, y),
                    strokeWidth = 1f,
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f)),
                )
            }
            drawLine(zeroLineColor, Offset(0f, midY), Offset(w, midY), strokeWidth = 1.6f)

            // Frequency response curve
            val samples = 120
            val curvePath = Path()
            val fillPath = Path()
            for (i in 0..samples) {
                val t = i.toFloat() / samples
                val freq = BiquadMath.normToFreq(t)
                val db = BiquadMath.combinedResponseDb(state, freq, includePreamp = false).coerceIn(-maxDb, maxDb)
                val x = t * w
                val y = ((maxDb - db) / (2f * maxDb)) * h
                if (i == 0) {
                    curvePath.moveTo(x, y)
                    fillPath.moveTo(x, midY)
                    fillPath.lineTo(x, y)
                } else {
                    curvePath.lineTo(x, y)
                    fillPath.lineTo(x, y)
                }
            }
            fillPath.lineTo(w, midY)
            fillPath.close()

            val curveTint = if (state.enabled) primary else primary.copy(alpha = 0.45f)
            drawPath(
                path = fillPath,
                brush =
                    Brush.verticalGradient(
                        colors = listOf(curveTint.copy(alpha = 0.30f), curveTint.copy(alpha = 0.04f)),
                        startY = 0f,
                        endY = h,
                    ),
            )
            drawPath(
                path = curvePath,
                color = curveTint,
                style = Stroke(width = 3.2.dp.toPx(), cap = StrokeCap.Round),
            )

            // Draggable parametric nodes
            if (state.mode == Eq314Mode.PARAMETRIC || state.mode == Eq314Mode.HYBRID) {
                state.parametricFilters.forEach { f ->
                    val fx = BiquadMath.freqToNorm(f.frequencyHz) * w
                    val fy = (((maxDb - f.gainDb.coerceIn(-maxDb, maxDb)) / (2f * maxDb)) * h)
                    val isSel = f.id == selectedFilterId
                    val nodeColor =
                        when {
                            !f.enabled -> gridColor
                            isSel -> tertiary
                            else -> primary
                        }
                    if (isSel) {
                        drawCircle(nodeColor.copy(alpha = 0.24f), radius = 16.dp.toPx(), center = Offset(fx, fy))
                    }
                    drawCircle(nodeColor, radius = if (isSel) 9.dp.toPx() else 6.5.dp.toPx(), center = Offset(fx, fy))
                    drawCircle(onPrimary, radius = if (isSel) 3.5.dp.toPx() else 2.2.dp.toPx(), center = Offset(fx, fy))
                }
            }
        }

        // Subtle axis labels overlay
        Row(
            modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(horizontal = 10.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            listOf("20Hz", "100Hz", "500Hz", "1kHz", "5kHz", "20kHz").forEach {
                Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f))
            }
        }
    }
}

@Composable
private fun CompressorTransferCurveCanvas(
    band: MbcBandConfig,
    active: Boolean,
    modifier: Modifier = Modifier,
) {
    val primary = MaterialTheme.colorScheme.primary
    val tertiary = MaterialTheme.colorScheme.tertiary
    val grid = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
    val bg = MaterialTheme.colorScheme.surfaceContainerLowest

    Box(
        modifier =
            modifier
                .clip(RoundedCornerShape(18.dp))
                .background(bg)
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f), RoundedCornerShape(18.dp))
    ) {
        Canvas(Modifier.fillMaxSize().padding(12.dp)) {
            val w = size.width
            val h = size.height
            val minDb = -60f
            val maxDb = 0f

            fun xOf(db: Float) = ((db - minDb) / (maxDb - minDb)).coerceIn(0f, 1f) * w
            fun yOf(db: Float) = (1f - ((db - minDb) / (maxDb - minDb)).coerceIn(0f, 1f)) * h

            // Grid
            listOf(-45f, -30f, -15f).forEach { db ->
                drawLine(grid, Offset(xOf(db), 0f), Offset(xOf(db), h), 1f)
                drawLine(grid, Offset(0f, yOf(db)), Offset(w, yOf(db)), 1f)
            }
            // Unity 1:1 reference diagonal
            drawLine(
                grid,
                Offset(0f, h),
                Offset(w, 0f),
                strokeWidth = 1.4f,
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f)),
            )

            // Threshold marker
            val tx = xOf(band.thresholdDb)
            drawLine(tertiary.copy(alpha = 0.65f), Offset(tx, 0f), Offset(tx, h), strokeWidth = 1.6f)

            // Transfer curve
            val path = Path()
            val steps = 80
            for (i in 0..steps) {
                val inDb = minDb + (maxDb - minDb) * (i.toFloat() / steps)
                val outDb = BiquadMath.compressorOutputDb(band, inDb)
                val px = xOf(inDb)
                val py = yOf(outDb)
                if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
            }
            drawPath(
                path = path,
                color = if (active) primary else primary.copy(alpha = 0.4f),
                style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round),
            )
            drawCircle(
                color = tertiary,
                radius = 5.5.dp.toPx(),
                center = Offset(tx, yOf(BiquadMath.compressorOutputDb(band, band.thresholdDb))),
            )
        }
        Text(
            text = "Input -> Output Transfer (-60 to 0 dBFS)",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.align(Alignment.TopStart).padding(10.dp),
        )
    }
}

@Composable
private fun LimiterCeilingCanvas(
    limiter: LimiterConfig,
    active: Boolean,
    modifier: Modifier = Modifier,
) {
    val errorCol = MaterialTheme.colorScheme.error
    val primary = MaterialTheme.colorScheme.primary
    val grid = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
    val bg = MaterialTheme.colorScheme.surfaceContainerLowest

    Box(
        modifier =
            modifier
                .clip(RoundedCornerShape(18.dp))
                .background(bg)
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f), RoundedCornerShape(18.dp))
    ) {
        Canvas(Modifier.fillMaxSize().padding(12.dp)) {
            val w = size.width
            val h = size.height
            val minDb = -30f
            val maxDb = 0f

            fun xOf(db: Float) = ((db - minDb) / (maxDb - minDb)).coerceIn(0f, 1f) * w
            fun yOf(db: Float) = (1f - ((db - minDb) / (maxDb - minDb)).coerceIn(0f, 1f)) * h

            drawLine(
                grid,
                Offset(0f, h),
                Offset(w, 0f),
                strokeWidth = 1.4f,
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f)),
            )

            // Ceiling line
            val cy = yOf(limiter.thresholdDb)
            drawLine(errorCol.copy(alpha = 0.65f), Offset(0f, cy), Offset(w, cy), strokeWidth = 1.8f)

            val path = Path()
            for (i in 0..60) {
                val inDb = minDb + (maxDb - minDb) * (i.toFloat() / 60f)
                val outDb = BiquadMath.limiterOutputDb(limiter, inDb)
                val px = xOf(inDb)
                val py = yOf(outDb)
                if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
            }
            drawPath(
                path = path,
                color = if (active) primary else primary.copy(alpha = 0.4f),
                style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round),
            )
        }
        Text(
            text = String.format(Locale.US, "Ceiling %.1f dB · Ratio %.0f:1", limiter.thresholdDb, limiter.ratio),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.align(Alignment.TopStart).padding(10.dp),
        )
    }
}

private fun formatHz(hz: Float): String =
    if (hz >= 1000f) String.format(Locale.US, "%.1fkHz", hz / 1000f)
    else "${hz.roundToInt()}Hz"
