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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.CompareArrows
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Search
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
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ToggleButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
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
import androidx.compose.ui.text.input.KeyboardType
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
 * Full Equalizer 314 Studio screen:
 * - High-resolution 64-band Pre-EQ + 31-band Post-EQ DynamicsProcessing engine
 * - Real-time Visualizer FFT spectrum analyzer behind the interactive biquad frequency curve
 * - Individual selected filter curve preview + tap-to-type exact numeric Hz / dB / Q entry
 * - Instant A/B slot compare + Per-Output Auto-Profile switching + Session 0 Auto-Reclaim
 * - Integrated AutoEQ headphone library + Measurement-to-Target Custom Parametric EQ Generator
 * - EqualizerAPO, Wavelet GraphicEQ, and Poweramp EQ JSON import/export
 */
@Composable
fun Eq314StudioContent(
    viewModel: Eq314ViewModel,
    scrollState: ScrollState = rememberScrollState(),
    bottomPadding: Dp = 112.dp,
) {
    val state by viewModel.state.collectAsState()
    val telemetry by viewModel.telemetry.collectAsState()
    val context = LocalContext.current
    val view = LocalView.current

    DisposableEffect(state.visualizerEnabled) {
        viewModel.setVisualizerVisible(state.visualizerEnabled)
        onDispose { viewModel.setVisualizerVisible(false) }
    }

    var selectedFilterId by remember(state.parametricFilters) {
        mutableIntStateOf(state.parametricFilters.firstOrNull()?.id ?: 1)
    }
    var showSaveDialog by remember { mutableStateOf(false) }
    var showImportApoDialog by remember { mutableStateOf(false) }
    var showAutoEqDialog by remember { mutableStateOf(false) }
    var showCustomGeneratorDialog by remember { mutableStateOf(false) }
    var numericEditFilter by remember { mutableStateOf<ParametricFilter?>(null) }

    val exportApoLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
            if (uri != null) {
                runCatching {
                    context.contentResolver.openOutputStream(uri)?.use { out ->
                        out.write(viewModel.exportApoText().toByteArray(Charsets.UTF_8))
                    }
                    Toast.makeText(context, "Exported EqualizerAPO preset", Toast.LENGTH_SHORT).show()
                }.onFailure {
                    Toast.makeText(context, "Export failed: ${it.message}", Toast.LENGTH_SHORT).show()
                }
            }
        }

    val exportWaveletLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
            if (uri != null) {
                runCatching {
                    context.contentResolver.openOutputStream(uri)?.use { out ->
                        out.write(viewModel.exportWaveletText().toByteArray(Charsets.UTF_8))
                    }
                    Toast.makeText(context, "Exported Wavelet GraphicEQ file", Toast.LENGTH_SHORT).show()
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
                    if (viewModel.importApoText(content, "Imported Preset")) {
                        Toast.makeText(context, "Imported preset (APO / Wavelet / Poweramp)", Toast.LENGTH_SHORT).show()
                    } else {
                        Toast.makeText(context, "No valid EQ directives found", Toast.LENGTH_SHORT).show()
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
        // Master Studio Hero Card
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
                                if (state.enabled) MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.82f)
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

                // Live Route + A/B Compare + LUFS Telemetry Strip
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.65f),
                    ) {
                        Text(
                            text = "Out: ${state.currentOutputRoute.label}",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        )
                    }
                    if (telemetry.visualizerActive) {
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.65f),
                        ) {
                            Text(
                                text =
                                    String.format(
                                        Locale.US,
                                        "%.1f LUFS · Pk %.1f dB",
                                        telemetry.approxLufs,
                                        telemetry.inputPeakDb,
                                    ),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            )
                        }
                    }
                    FilterChip(
                        selected = state.activeSlot == Eq314Slot.A,
                        onClick = {
                            view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                            viewModel.switchSlot(Eq314Slot.A)
                        },
                        label = { Text("Slot A", style = MaterialTheme.typography.labelSmall) },
                    )
                    FilterChip(
                        selected = state.activeSlot == Eq314Slot.B,
                        onClick = {
                            view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                            viewModel.switchSlot(Eq314Slot.B)
                        },
                        label = { Text("Slot B", style = MaterialTheme.typography.labelSmall) },
                    )
                    OutlinedButton(
                        onClick = {
                            viewModel.copyActiveToOtherSlot()
                            val dest = if (state.activeSlot == Eq314Slot.A) "B" else "A"
                            Toast.makeText(context, "Copied Slot ${state.activeSlot.label} to Slot $dest", Toast.LENGTH_SHORT).show()
                        },
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.CompareArrows, null, Modifier.size(15.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Copy A↔B", style = MaterialTheme.typography.labelSmall)
                    }
                }

                // Studio Quick Actions
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FilledTonalButton(
                        onClick = { showAutoEqDialog = true },
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    ) {
                        Icon(Icons.Rounded.Headphones, null, Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("AutoEQ", style = MaterialTheme.typography.labelMedium)
                    }
                    FilledTonalButton(
                        onClick = { showCustomGeneratorDialog = true },
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    ) {
                        Icon(Icons.Rounded.Tune, null, Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Generate EQ", style = MaterialTheme.typography.labelMedium)
                    }
                    FilledTonalButton(
                        onClick = { showSaveDialog = true },
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    ) {
                        Icon(Icons.Rounded.Save, null, Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Save", style = MaterialTheme.typography.labelMedium)
                    }
                    FilledTonalButton(
                        onClick = {
                            viewModel.autoPreamp()
                            Toast.makeText(context, "Preamp matched to peak boost", Toast.LENGTH_SHORT).show()
                        },
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    ) {
                        Icon(Icons.Rounded.AutoFixHigh, null, Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Auto-Preamp", style = MaterialTheme.typography.labelMedium)
                    }
                    FilledTonalButton(
                        onClick = { importApoLauncher.launch(arrayOf("text/*", "application/json", "*/*")) },
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    ) {
                        Icon(Icons.Rounded.Upload, null, Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Import", style = MaterialTheme.typography.labelMedium)
                    }
                    FilledTonalButton(
                        onClick = { exportApoLauncher.launch("dolby_eq314_apo.txt") },
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    ) {
                        Icon(Icons.Rounded.Download, null, Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Export APO", style = MaterialTheme.typography.labelMedium)
                    }
                    OutlinedButton(
                        onClick = { exportWaveletLauncher.launch("dolby_eq314_wavelet.txt") },
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    ) {
                        Icon(Icons.Rounded.Download, null, Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Wavelet", style = MaterialTheme.typography.labelMedium)
                    }
                    OutlinedButton(
                        onClick = { showImportApoDialog = true },
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    ) {
                        Icon(Icons.Rounded.ContentCopy, null, Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Paste", style = MaterialTheme.typography.labelMedium)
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

        // EQ Architecture Mode Switcher: Parametric | Graphic 31 | Hybrid (Pre+Post)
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

        // Interactive Frequency Response + Live FFT Spectrum Analyzer
        SectionLabel(
            title = "Frequency Response & Spectrum",
            meta =
                String.format(
                    Locale.US,
                    "%d-Band · Preamp %+.1f dB",
                    state.activeBandResolution,
                    state.preampDb,
                ),
        )
        SettingsGroup {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Eq314FrequencyCurveCanvas(
                    state = state,
                    telemetry = telemetry,
                    selectedFilterId = selectedFilterId,
                    onSelectFilter = { selectedFilterId = it },
                    onDragFilter = { filter -> viewModel.updateParametricFilter(filter) },
                    modifier = Modifier.fillMaxWidth().height(220.dp),
                )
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
                meta = "${state.parametricFilters.size} bands · Drag curve or tap values",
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
                            Column(Modifier.weight(1f)) {
                                Text(
                                    text = "${activeFilter.type.displayName} (${activeFilter.type.shortLabel})",
                                    style = MaterialTheme.typography.titleSmall,
                                )
                                Text(
                                    text = "Tap Precision to enter exact Hz, dB & Q",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                TextButton(onClick = { numericEditFilter = activeFilter }) {
                                    Text("Precision")
                                }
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

                        ParamSliderRow(
                            label = "Frequency",
                            valueText = formatHz(activeFilter.frequencyHz),
                            value = BiquadMath.freqToNorm(activeFilter.frequencyHz),
                            range = 0f..1f,
                            enabled = activeFilter.enabled,
                            onValueClick = { numericEditFilter = activeFilter },
                            onChange = { norm ->
                                val hz = BiquadMath.normToFreq(norm)
                                val rounded = if (hz < 100f) hz.roundToInt().toFloat() else (hz / 5f).roundToInt() * 5f
                                viewModel.updateParametricFilter(activeFilter.copy(frequencyHz = rounded.coerceIn(20f, 20000f)))
                            },
                        )

                        ParamSliderRow(
                            label = "Gain",
                            valueText = String.format(Locale.US, "%+.1f dB", activeFilter.gainDb),
                            value = activeFilter.gainDb,
                            range = -20f..20f,
                            enabled = activeFilter.enabled,
                            onValueClick = { numericEditFilter = activeFilter },
                            onChange = { g ->
                                val rounded = (g * 2f).roundToInt() / 2f
                                viewModel.updateParametricFilter(activeFilter.copy(gainDb = rounded))
                            },
                        )

                        ParamSliderRow(
                            label = "Q Factor (Bandwidth)",
                            valueText = String.format(Locale.US, "Q %.2f", activeFilter.q),
                            value = activeFilter.q,
                            range = 0.2f..12.0f,
                            enabled = activeFilter.enabled,
                            onValueClick = { numericEditFilter = activeFilter },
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
                meta =
                    if (state.postEqActive) "${state.graphicResolution.label} · Post-EQ Stage"
                    else state.graphicResolution.label,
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

        // Studio Engine Preferences (Visualizer, Auto-Reclaim, Per-Output Auto-Switch)
        SectionLabel(title = "DSP Engine & Routing", meta = state.currentOutputRoute.label)
        SettingsGroup {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("Live Spectrum & GR Metering", style = MaterialTheme.typography.titleSmall)
                        Text(
                            "Real-time FFT spectrum, LUFS, and MBC/Limiter gain reduction",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = state.visualizerEnabled,
                        onCheckedChange = { viewModel.setVisualizerEnabled(it) },
                    )
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("Auto-Reclaim Session 0", style = MaterialTheme.typography.titleSmall)
                        Text(
                            "Automatically recover DSP control if another EQ app interrupts session 0",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = state.autoReclaimSession0,
                        onCheckedChange = { viewModel.setAutoReclaimSession0(it) },
                    )
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("Per-Output Auto-Switch", style = MaterialTheme.typography.titleSmall)
                        val bound = state.outputPresets[state.currentOutputRoute.key] ?: "Not bound"
                        Text(
                            "Switch presets automatically for Speaker, Wired, Bluetooth & USB (${state.currentOutputRoute.label}: $bound)",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = state.perOutputAutoSwitch,
                        onCheckedChange = { viewModel.setPerOutputAutoSwitch(it) },
                    )
                }
                if (state.perOutputAutoSwitch) {
                    FilledTonalButton(
                        onClick = {
                            viewModel.bindCurrentOutputToActivePreset()
                            Toast.makeText(
                                context,
                                "Bound ${state.currentOutputRoute.label} → ${state.activePresetName}",
                                Toast.LENGTH_SHORT,
                            ).show()
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("Link ${state.currentOutputRoute.label} to '${state.activePresetName}'")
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
            title = { Text("Import APO / Wavelet / Poweramp") },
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
                        label = { Text("Paste EqualizerAPO, Wavelet GraphicEQ, or Poweramp JSON") },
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
                        ) { Text("Paste") }
                        TextButton(
                            onClick = {
                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                cm.setPrimaryClip(ClipData.newPlainText("EqualizerAPO", viewModel.exportApoText()))
                                Toast.makeText(context, "Copied EqualizerAPO config", Toast.LENGTH_SHORT).show()
                            }
                        ) { Text("Copy APO") }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (viewModel.importApoText(apoText, presetName.ifBlank { "Imported Preset" })) {
                            Toast.makeText(context, "Applied imported preset", Toast.LENGTH_SHORT).show()
                            showImportApoDialog = false
                        } else {
                            Toast.makeText(context, "Could not parse preset directives", Toast.LENGTH_SHORT).show()
                        }
                    }
                ) { Text("Import") }
            },
            dismissButton = {
                TextButton(onClick = { showImportApoDialog = false }) { Text("Cancel") }
            },
        )
    }

    if (showAutoEqDialog) {
        Eq314AutoEqDialog(
            viewModel = viewModel,
            onDismiss = { showAutoEqDialog = false },
        )
    }

    if (showCustomGeneratorDialog) {
        Eq314CustomGeneratorDialog(
            viewModel = viewModel,
            onDismiss = { showCustomGeneratorDialog = false },
        )
    }

    numericEditFilter?.let { filter ->
        NumericFilterDialog(
            filter = filter,
            onDismiss = { numericEditFilter = null },
            onSave = { updated ->
                viewModel.updateParametricFilter(updated)
                numericEditFilter = null
            },
        )
    }
}

/**
 * Full DAW-Grade Dynamics & FX Studio screen:
 * - 4-Band Multiband Compressor (MBC) with live Visualizer input dot, GR meter, interactive
 *   threshold/ratio drag, and full crossover / pre-gain / expander / gate / attack / release sliders
 * - Brickwall Peak Limiter with live scrolling input/output waveform scope, draggable ceiling,
 *   live GR readout, and independent attack / release / ratio / post-gain controls
 * - Loudness Enhancer, Sub-Bass Enhancer, Spatial Virtualizer, Stereo L/R Balance & Trim, Reverb
 */
@Composable
fun Eq314DynamicsContent(
    viewModel: Eq314ViewModel,
    scrollState: ScrollState = rememberScrollState(),
    bottomPadding: Dp = 112.dp,
) {
    val state by viewModel.state.collectAsState()
    val telemetry by viewModel.telemetry.collectAsState()
    var selectedMbcIndex by remember { mutableIntStateOf(0) }
    val activeBand = state.mbcBands.getOrElse(selectedMbcIndex) { state.mbcBands.first() }
    val activeBandInDb = telemetry.mbcBandInputDb.getOrElse(selectedMbcIndex) { -60f }
    val activeBandGrDb = telemetry.mbcBandGrDb.getOrElse(selectedMbcIndex) { 0f }

    DisposableEffect(state.visualizerEnabled) {
        viewModel.setVisualizerVisible(state.visualizerEnabled)
        onDispose { viewModel.setVisualizerVisible(false) }
    }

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
            meta =
                if (state.mbcEnabled && state.enabled) {
                    if (telemetry.visualizerActive) String.format(Locale.US, "GR -%.1f dB", activeBandGrDb)
                    else "4 Bands Active"
                } else "Bypassed",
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
                            "Drag curve to tune Threshold & Ratio · Independent crossover bands",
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

                // Live Interactive Transfer Curve Canvas
                CompressorTransferCurveCanvas(
                    band = activeBand,
                    active = state.enabled && state.mbcEnabled && activeBand.enabled,
                    liveInputDb = if (telemetry.visualizerActive) activeBandInDb else null,
                    liveGrDb = activeBandGrDb,
                    onDragThresholdRatio = { newThresh, newRatio ->
                        viewModel.updateMbcBand(
                            activeBand.copy(
                                thresholdDb = newThresh.roundToInt().toFloat().coerceIn(-50f, 0f),
                                ratio = ((newRatio * 10f).roundToInt() / 10f).coerceIn(1f, 12f),
                            )
                        )
                    },
                    modifier = Modifier.fillMaxWidth().height(190.dp),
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

                // Crossover Cutoff Frequency (for bands 0..2; band 3 extends to 20 kHz)
                if (selectedMbcIndex < state.mbcBands.lastIndex) {
                    val minCut =
                        if (selectedMbcIndex == 0) 60f
                        else (state.mbcBands[selectedMbcIndex - 1].cutoffHz + 40f).coerceAtMost(12000f)
                    val maxCut =
                        if (selectedMbcIndex == state.mbcBands.lastIndex - 1) 14000f
                        else (state.mbcBands[selectedMbcIndex + 1].cutoffHz - 40f).coerceAtLeast(minCut + 40f)
                    ParamSliderRow(
                        label = "Crossover Upper Cutoff",
                        valueText = formatHz(activeBand.cutoffHz),
                        value = activeBand.cutoffHz.coerceIn(minCut, maxCut),
                        range = minCut..maxCut,
                        enabled = activeBand.enabled,
                        onChange = { hz ->
                            val rounded = if (hz < 300f) (hz / 5f).roundToInt() * 5f else (hz / 25f).roundToInt() * 25f
                            viewModel.updateMbcBand(activeBand.copy(cutoffHz = rounded.coerceIn(minCut, maxCut)))
                        },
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
                    label = "Expander Ratio",
                    valueText = String.format(Locale.US, "%.1f:1", activeBand.expanderRatio),
                    value = activeBand.expanderRatio,
                    range = 1f..8f,
                    enabled = activeBand.enabled,
                    onChange = { viewModel.updateMbcBand(activeBand.copy(expanderRatio = (it * 10f).roundToInt() / 10f)) },
                )
                ParamSliderRow(
                    label = "Band Pre-Gain",
                    valueText = String.format(Locale.US, "%+.1f dB", activeBand.preGainDb),
                    value = activeBand.preGainDb,
                    range = -12f..12f,
                    enabled = activeBand.enabled,
                    onChange = { viewModel.updateMbcBand(activeBand.copy(preGainDb = (it * 2f).roundToInt() / 2f)) },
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

        // Brickwall Peak Limiter with Live Waveform Scope
        SectionLabel(
            title = "Master Limiter",
            meta =
                if (state.limiter.enabled && state.enabled) {
                    if (telemetry.visualizerActive) {
                        String.format(Locale.US, "%.1f dB · GR -%.1f dB", state.limiter.thresholdDb, telemetry.limiterGrDb)
                    } else {
                        String.format(Locale.US, "%.1f dB ceiling", state.limiter.thresholdDb)
                    }
                } else "Off",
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
                            "Drag ceiling line directly on scope · Prevents digital clipping",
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

                LimiterScopeCanvas(
                    limiter = state.limiter,
                    telemetry = telemetry,
                    active = state.enabled && state.limiter.enabled,
                    onDragCeiling = { ceilingDb ->
                        viewModel.updateLimiter(
                            state.limiter.copy(thresholdDb = ((ceilingDb * 2f).roundToInt() / 2f).coerceIn(-24f, 0f))
                        )
                    },
                    modifier = Modifier.fillMaxWidth().height(165.dp),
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
                    label = "Attack Time",
                    valueText = String.format(Locale.US, "%.1f ms", state.limiter.attackMs),
                    value = state.limiter.attackMs,
                    range = 0.5f..30f,
                    enabled = state.limiter.enabled,
                    onChange = { viewModel.updateLimiter(state.limiter.copy(attackMs = (it * 2f).roundToInt() / 2f)) },
                )
                ParamSliderRow(
                    label = "Release Time",
                    valueText = String.format(Locale.US, "%.0f ms", state.limiter.releaseMs),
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
private fun Eq314AutoEqDialog(
    viewModel: Eq314ViewModel,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val results by viewModel.autoEqResults.collectAsState()
    val loading by viewModel.autoEqLoading.collectAsState()
    var query by remember { mutableStateOf("") }

    LaunchedEffect(Unit) {
        viewModel.initAutoEq("")
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Rounded.Headphones, contentDescription = null) },
        title = { Text("AutoEQ Headphone Library") },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth().heightIn(max = 420.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedTextField(
                    value = query,
                    onValueChange = {
                        query = it
                        viewModel.searchAutoEq(it)
                    },
                    placeholder = { Text("Search headphones or IEMs...") },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
                if (loading) {
                    Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                        LoadingIndicator(Modifier.size(32.dp))
                    }
                } else if (results.isEmpty()) {
                    Text(
                        text = "No AutoEQ profiles found. Check internet connection or broaden your search.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxWidth().heightIn(max = 320.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        items(results, key = { it.id }) { entry ->
                            Column(
                                modifier =
                                    Modifier.fillMaxWidth()
                                        .clip(RoundedCornerShape(12.dp))
                                        .clickable {
                                            viewModel.applyAutoEqEntry(entry) { ok, msg ->
                                                Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                                                if (ok) onDismiss()
                                            }
                                        }
                                        .padding(horizontal = 10.dp, vertical = 8.dp),
                            ) {
                                Text(
                                    text = entry.name,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = "${entry.source} · ${entry.measurementRig}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f))
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        },
    )
}

@Composable
private fun Eq314CustomGeneratorDialog(
    viewModel: Eq314ViewModel,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    var presetName by remember { mutableStateOf("Custom AutoEQ") }
    var target by remember { mutableStateOf(TargetCurveKind.HARMAN_IE_2019) }
    var measurementText by remember { mutableStateOf("") }
    var bandCount by remember { mutableIntStateOf(8) }
    var bassPref by remember { mutableFloatStateOf(0f) }
    var treblePref by remember { mutableFloatStateOf(0f) }

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Rounded.Tune, contentDescription = null) },
        title = { Text("Generate Custom Parametric EQ") },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = "Paste a Squig.link / AutoEq / REW frequency response curve (Hz dB) and pick a reference target to synthesize optimal biquad filters.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = presetName,
                    onValueChange = { presetName = it },
                    label = { Text("Generated Preset Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Text("Target Curve", style = MaterialTheme.typography.labelLarge)
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    TargetCurveKind.entries.forEach { t ->
                        FilterChip(
                            selected = target == t,
                            onClick = { target = t },
                            label = { Text(t.label, style = MaterialTheme.typography.labelSmall) },
                        )
                    }
                }
                ParamSliderRow(
                    label = "Filter Count",
                    valueText = "$bandCount bands",
                    value = bandCount.toFloat(),
                    range = 4f..12f,
                    enabled = true,
                    onChange = { bandCount = it.roundToInt().coerceIn(4, 12) },
                )
                ParamSliderRow(
                    label = "Bass Tilt Preference",
                    valueText = String.format(Locale.US, "%+.1f dB", bassPref),
                    value = bassPref,
                    range = -6f..6f,
                    enabled = true,
                    onChange = { bassPref = (it * 2f).roundToInt() / 2f },
                )
                ParamSliderRow(
                    label = "Treble Tilt Preference",
                    valueText = String.format(Locale.US, "%+.1f dB", treblePref),
                    value = treblePref,
                    range = -6f..6f,
                    enabled = true,
                    onChange = { treblePref = (it * 2f).roundToInt() / 2f },
                )
                OutlinedTextField(
                    value = measurementText,
                    onValueChange = { measurementText = it },
                    label = { Text("Measurement FR (Hz dB lines)") },
                    minLines = 4,
                    maxLines = 7,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(
                        onClick = {
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            measurementText = cm.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString() ?: ""
                        }
                    ) { Text("Paste Curve") }
                    TextButton(
                        onClick = { measurementText = Eq314CustomGenerator.SAMPLE_MEASUREMENT_TEXT }
                    ) { Text("Load Example") }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val ok =
                        viewModel.generateAndApplyCustomEq(
                            rawMeasurement = measurementText,
                            target = target,
                            presetName = presetName,
                            bandCount = bandCount,
                            maxGainDb = 9.0f,
                            bassPrefDb = bassPref,
                            treblePrefDb = treblePref,
                        )
                    if (ok) {
                        Toast.makeText(context, "Generated $bandCount-band EQ for ${target.label}", Toast.LENGTH_SHORT).show()
                        onDismiss()
                    } else {
                        Toast.makeText(context, "Need at least 3 valid 'Hz dB' points", Toast.LENGTH_SHORT).show()
                    }
                }
            ) { Text("Generate") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}

@Composable
private fun NumericFilterDialog(
    filter: ParametricFilter,
    onDismiss: () -> Unit,
    onSave: (ParametricFilter) -> Unit,
) {
    var hzText by remember(filter) { mutableStateOf(String.format(Locale.US, "%.1f", filter.frequencyHz)) }
    var gainText by remember(filter) { mutableStateOf(String.format(Locale.US, "%.2f", filter.gainDb)) }
    var qText by remember(filter) { mutableStateOf(String.format(Locale.US, "%.2f", filter.q)) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Precision Filter Entry") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = hzText,
                    onValueChange = { hzText = it },
                    label = { Text("Frequency (20 – 20000 Hz)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = gainText,
                    onValueChange = { gainText = it },
                    label = { Text("Gain (-20.0 – +20.0 dB)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = qText,
                    onValueChange = { qText = it },
                    label = { Text("Q Factor (0.10 – 18.00)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val hz = hzText.toFloatOrNull()?.coerceIn(20f, 20000f) ?: filter.frequencyHz
                    val gain = gainText.toFloatOrNull()?.coerceIn(-20f, 20f) ?: filter.gainDb
                    val q = qText.toFloatOrNull()?.coerceIn(0.1f, 18f) ?: filter.q
                    onSave(filter.copy(frequencyHz = hz, gainDb = gain, q = q))
                }
            ) { Text("Apply") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}

@Composable
private fun ParamSliderRow(
    label: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    enabled: Boolean,
    onValueClick: (() -> Unit)? = null,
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
            Box(
                modifier =
                    if (onValueClick != null) Modifier.clip(RoundedCornerShape(50)).clickable { onValueClick() }
                    else Modifier
            ) {
                ValuePill(valueText)
            }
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
    telemetry: Eq314LiveTelemetry,
    selectedFilterId: Int,
    onSelectFilter: (Int) -> Unit,
    onDragFilter: (ParametricFilter) -> Unit,
    modifier: Modifier = Modifier,
) {
    val primary = MaterialTheme.colorScheme.primary
    val secondary = MaterialTheme.colorScheme.secondary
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

            // Real-time Visualizer FFT Spectrum Bars behind grid
            if (telemetry.visualizerActive && telemetry.spectrumBars.isNotEmpty()) {
                val barCount = telemetry.spectrumBars.size
                val slotW = w / barCount
                val barW = (slotW * 0.68f).coerceAtLeast(2f)
                val barColor = secondary.copy(alpha = 0.24f)
                telemetry.spectrumBars.forEachIndexed { idx, amp ->
                    val barH = (amp.coerceIn(0f, 1f) * h * 0.85f)
                    if (barH > 1f) {
                        drawRoundRect(
                            color = barColor,
                            topLeft = Offset(idx * slotW + (slotW - barW) / 2f, h - barH),
                            size = Size(barW, barH),
                            cornerRadius = CornerRadius(3f, 3f),
                        )
                    }
                }
            }

            // Vertical log-frequency grid lines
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

            // Individual selected filter biquad curve preview
            val selectedFilter =
                if (state.mode != Eq314Mode.GRAPHIC) {
                    state.parametricFilters.find { it.id == selectedFilterId && it.enabled }
                } else null
            if (selectedFilter != null) {
                val singlePath = Path()
                val samples = 96
                for (i in 0..samples) {
                    val t = i.toFloat() / samples
                    val freq = BiquadMath.normToFreq(t)
                    val db = BiquadMath.filterMagnitudeDb(selectedFilter, freq).coerceIn(-maxDb, maxDb)
                    val x = t * w
                    val y = ((maxDb - db) / (2f * maxDb)) * h
                    if (i == 0) singlePath.moveTo(x, y) else singlePath.lineTo(x, y)
                }
                drawPath(
                    path = singlePath,
                    color = tertiary.copy(alpha = 0.65f),
                    style =
                        Stroke(
                            width = 2.dp.toPx(),
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f)),
                        ),
                )
            }

            // Combined frequency response curve
            val samples = 140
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
    liveInputDb: Float?,
    liveGrDb: Float,
    onDragThresholdRatio: (Float, Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    val primary = MaterialTheme.colorScheme.primary
    val tertiary = MaterialTheme.colorScheme.tertiary
    val errorCol = MaterialTheme.colorScheme.error
    val grid = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
    val bg = MaterialTheme.colorScheme.surfaceContainerLowest

    Box(
        modifier =
            modifier
                .clip(RoundedCornerShape(18.dp))
                .background(bg)
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f), RoundedCornerShape(18.dp))
    ) {
        Canvas(
            Modifier.fillMaxSize()
                .padding(12.dp)
                .pointerInput(band.index, band.enabled) {
                    if (!band.enabled) return@pointerInput
                    detectDragGestures { change, _ ->
                        change.consume()
                        val nx = (change.position.x / size.width.toFloat()).coerceIn(0f, 1f)
                        val ny = (change.position.y / size.height.toFloat()).coerceIn(0f, 1f)
                        val newThresh = -50f + nx * 50f
                        val newRatio = 1f + ny * 11f
                        onDragThresholdRatio(newThresh, newRatio)
                    }
                }
        ) {
            val w = size.width
            val h = size.height
            val minDb = -60f
            val maxDb = 0f

            fun xOf(db: Float) = ((db - minDb) / (maxDb - minDb)).coerceIn(0f, 1f) * w
            fun yOf(db: Float) = (1f - ((db - minDb) / (maxDb - minDb)).coerceIn(0f, 1f)) * h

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

            // Threshold & noise gate markers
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

            // Live Visualizer input dot & gain reduction drop-line
            if (liveInputDb != null && liveInputDb > -59f) {
                val liveOut = BiquadMath.compressorOutputDb(band, liveInputDb)
                val lx = xOf(liveInputDb)
                val lyUnity = yOf(liveInputDb)
                val lyOut = yOf(liveOut)
                if (liveGrDb > 0.2f && active) {
                    drawLine(errorCol.copy(alpha = 0.8f), Offset(lx, lyUnity), Offset(lx, lyOut), strokeWidth = 2.5.dp.toPx())
                }
                drawCircle(primary.copy(alpha = 0.28f), radius = 11.dp.toPx(), center = Offset(lx, lyOut))
                drawCircle(if (liveGrDb > 0.5f) errorCol else primary, radius = 5.dp.toPx(), center = Offset(lx, lyOut))
            }
        }
        Row(
            modifier = Modifier.align(Alignment.TopCenter).fillMaxWidth().padding(10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = "Transfer (-60..0 dBFS)",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (liveInputDb != null) {
                Text(
                    text = String.format(Locale.US, "In %.0f · GR -%.1f dB", liveInputDb, liveGrDb),
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = if (liveGrDb > 0.5f) errorCol else MaterialTheme.colorScheme.primary,
                )
            }
        }
    }
}

@Composable
private fun LimiterScopeCanvas(
    limiter: LimiterConfig,
    telemetry: Eq314LiveTelemetry,
    active: Boolean,
    onDragCeiling: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    val errorCol = MaterialTheme.colorScheme.error
    val primary = MaterialTheme.colorScheme.primary
    val secondary = MaterialTheme.colorScheme.secondary
    val grid = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
    val bg = MaterialTheme.colorScheme.surfaceContainerLowest

    Box(
        modifier =
            modifier
                .clip(RoundedCornerShape(18.dp))
                .background(bg)
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f), RoundedCornerShape(18.dp))
    ) {
        Canvas(
            Modifier.fillMaxSize()
                .padding(12.dp)
                .pointerInput(limiter.enabled) {
                    if (!limiter.enabled) return@pointerInput
                    detectDragGestures { change, _ ->
                        change.consume()
                        val ny = (change.position.y / size.height.toFloat()).coerceIn(0f, 1f)
                        val newCeiling = -(ny * 24f)
                        onDragCeiling(newCeiling)
                    }
                }
        ) {
            val w = size.width
            val h = size.height
            val minDb = -36f
            val maxDb = 0f

            fun yOf(db: Float) = (1f - ((db - minDb) / (maxDb - minDb)).coerceIn(0f, 1f)) * h

            // Grid lines at -24, -12, -6 dBFS
            listOf(-24f, -12f, -6f).forEach { db ->
                drawLine(
                    grid,
                    Offset(0f, yOf(db)),
                    Offset(w, yOf(db)),
                    strokeWidth = 1f,
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f)),
                )
            }

            if (telemetry.visualizerActive && telemetry.limiterHistoryInDb.size > 2) {
                val n = telemetry.limiterHistoryInDb.size
                val inPath = Path()
                val outPath = Path()
                for (i in 0 until n) {
                    val x = (i.toFloat() / (n - 1)) * w
                    val yIn = yOf(telemetry.limiterHistoryInDb[i])
                    val yOut = yOf(telemetry.limiterHistoryOutDb[i])
                    if (i == 0) {
                        inPath.moveTo(x, yIn)
                        outPath.moveTo(x, yOut)
                    } else {
                        inPath.lineTo(x, yIn)
                        outPath.lineTo(x, yOut)
                    }
                }
                drawPath(inPath, color = secondary.copy(alpha = 0.45f), style = Stroke(width = 2.dp.toPx()))
                drawPath(outPath, color = if (active) primary else primary.copy(alpha = 0.45f), style = Stroke(width = 2.8.dp.toPx(), cap = StrokeCap.Round))
            } else {
                // Static transfer curve fallback when Visualizer is inactive
                val path = Path()
                for (i in 0..60) {
                    val t = i / 60f
                    val inDb = minDb + (maxDb - minDb) * t
                    val outDb = BiquadMath.limiterOutputDb(limiter, inDb)
                    val px = t * w
                    val py = yOf(outDb)
                    if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
                }
                drawPath(
                    path = path,
                    color = if (active) primary else primary.copy(alpha = 0.4f),
                    style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round),
                )
            }

            // Draggable ceiling threshold line
            val cy = yOf(limiter.thresholdDb)
            drawLine(errorCol.copy(alpha = 0.8f), Offset(0f, cy), Offset(w, cy), strokeWidth = 2.dp.toPx())
            drawCircle(errorCol, radius = 5.dp.toPx(), center = Offset(w - 8.dp.toPx(), cy))
        }
        Row(
            modifier = Modifier.align(Alignment.TopCenter).fillMaxWidth().padding(10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = String.format(Locale.US, "Ceiling %.1f dB · %.0f:1", limiter.thresholdDb, limiter.ratio),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (telemetry.visualizerActive) {
                Text(
                    text = String.format(Locale.US, "GR -%.1f dB", telemetry.limiterGrDb),
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = if (telemetry.limiterGrDb > 0.3f) errorCol else primary,
                )
            }
        }
    }
}

private fun formatHz(hz: Float): String =
    if (hz >= 1000f) String.format(Locale.US, "%.1fkHz", hz / 1000f)
    else "${hz.roundToInt()}Hz"
