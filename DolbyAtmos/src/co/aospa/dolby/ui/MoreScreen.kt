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

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.view.HapticFeedbackConstants
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.OpenWith
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Upload
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import co.aospa.dolby.R
import kotlin.math.roundToInt

private enum class MoreSubTab(val label: String) {
    CUSTOMIZE("Customize UI"),
    ABOUT("About & Updates"),
}

/**
 * Unified Customize + About destination:
 * - Customize UI: place the navigation pill literally anywhere (9 anchor grid + Free Drag mode),
 *   orientation, label style, shape, scale, tab order/visibility, startup tab, and full JSON
 *   Import/Export of all user settings (UI + EQ314 + Volume presets).
 * - About & Updates: Maintainer bio (Anshuman Ahirwar), Credits, Auto-Update Checker, and live
 *   in-app organization Changelog viewer.
 */
@Composable
fun MoreScreen(
    customizationViewModel: CustomizationViewModel,
    aboutViewModel: AboutViewModel,
    onExportFullConfigJson: () -> String,
    onImportFullConfigJson: (String) -> Boolean,
    scrollState: ScrollState = rememberScrollState(),
) {
    val customState by customizationViewModel.state.collectAsState()
    val aboutState by aboutViewModel.uiState.collectAsState()
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    var subTab by rememberSaveable { mutableStateOf(MoreSubTab.CUSTOMIZE) }
    val view = LocalView.current

    Scaffold(
        modifier = Modifier.fillMaxSize().nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            DolbyTopAppBar(
                title = if (subTab == MoreSubTab.CUSTOMIZE) "Customize & Backup" else "About & Updates",
                subtitle =
                    if (subTab == MoreSubTab.CUSTOMIZE) "Pill: ${customState.pillAnchor.label}"
                    else "${AboutViewModel.APP_VERSION} · ${AboutViewModel.MAINTAINER_NAME}",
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
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
                ) {
                    val tabs = MoreSubTab.entries
                    tabs.forEachIndexed { idx, t ->
                        ToggleButton(
                            checked = subTab == t,
                            onCheckedChange = {
                                view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                subTab = t
                            },
                            modifier = Modifier.weight(1f).semantics { role = Role.RadioButton },
                            shapes =
                                when (idx) {
                                    0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                                    else -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                                },
                        ) {
                            Text(t.label)
                        }
                    }
                }

                Crossfade(
                    targetState = subTab,
                    animationSpec = tween(durationMillis = 200),
                    label = "moreSubTabCrossfade",
                ) { activeSubTab ->
                    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        when (activeSubTab) {
                            MoreSubTab.CUSTOMIZE ->
                                CustomizeSection(
                                    state = customState,
                                    viewModel = customizationViewModel,
                                    onExportFullConfigJson = onExportFullConfigJson,
                                    onImportFullConfigJson = onImportFullConfigJson,
                                )
                            MoreSubTab.ABOUT ->
                                AboutSection(
                                    state = aboutState,
                                    viewModel = aboutViewModel,
                                )
                        }
                    }
                }

                Spacer(Modifier.height(112.dp).navigationBarsPadding())
            }
        }
    }
}

@Composable
private fun CustomizeSection(
    state: UiCustomizationState,
    viewModel: CustomizationViewModel,
    onExportFullConfigJson: () -> String,
    onImportFullConfigJson: (String) -> Boolean,
) {
    val context = LocalContext.current
    val view = LocalView.current
    var showPasteJsonDialog by remember { mutableStateOf(false) }

    val exportLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
            if (uri != null) {
                runCatching {
                    context.contentResolver.openOutputStream(uri)?.use { out ->
                        out.write(onExportFullConfigJson().toByteArray(Charsets.UTF_8))
                    }
                    Toast.makeText(context, "Exported full Dolby + EQ314 + UI backup", Toast.LENGTH_SHORT).show()
                }.onFailure {
                    Toast.makeText(context, "Export failed: ${it.message}", Toast.LENGTH_SHORT).show()
                }
            }
        }

    val importLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) {
                runCatching {
                    val content =
                        context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                            ?: ""
                    if (onImportFullConfigJson(content)) {
                        Toast.makeText(context, "Restored full configuration", Toast.LENGTH_SHORT).show()
                    } else {
                        Toast.makeText(context, "Invalid configuration JSON", Toast.LENGTH_SHORT).show()
                    }
                }.onFailure {
                    Toast.makeText(context, "Import failed: ${it.message}", Toast.LENGTH_SHORT).show()
                }
            }
        }

    // 1. Pill Placement Anywhere on Screen (3x3 Screen Anchor Pad + Free Drag Mode)
    SectionLabel(title = "Navigation Pill Placement", meta = state.pillAnchor.label)
    SettingsGroup {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                text = "Tap any position on the screen grid or enable Free Drag to place the pill anywhere.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            // 3x3 Visual Screen Placement Grid
            val gridRows =
                listOf(
                    listOf(PillAnchor.TOP_LEFT to "Top Left", PillAnchor.TOP_CENTER to "Top", PillAnchor.TOP_RIGHT to "Top Right"),
                    listOf(PillAnchor.MIDDLE_LEFT to "Mid Left", PillAnchor.CENTER to "Center", PillAnchor.MIDDLE_RIGHT to "Mid Right"),
                    listOf(PillAnchor.BOTTOM_LEFT to "Bot Left", PillAnchor.BOTTOM_CENTER to "Bottom", PillAnchor.BOTTOM_RIGHT to "Bot Right"),
                )
            Column(
                modifier =
                    Modifier.fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerLowest)
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f), RoundedCornerShape(20.dp))
                        .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                gridRows.forEach { row ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        row.forEach { (anchor, shortLabel) ->
                            val selected = state.pillAnchor == anchor
                            Box(
                                modifier =
                                    Modifier.weight(1f)
                                        .height(44.dp)
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(
                                            if (selected) MaterialTheme.colorScheme.primary
                                            else MaterialTheme.colorScheme.surfaceContainerHigh
                                        )
                                        .clickable {
                                            view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                            viewModel.setPillAnchor(anchor)
                                        },
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = shortLabel,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                    color =
                                        if (selected) MaterialTheme.colorScheme.onPrimary
                                        else MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }
            }

            // Free Drag Anywhere Toggle
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Rounded.OpenWith, null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text("Free Drag Pill Anywhere", style = MaterialTheme.typography.titleSmall)
                        Text(
                            if (state.pillDragUnlocked)
                                "Drag the floating pill directly anywhere on screen (${(state.pillDragXFraction * 100).roundToInt()}%, ${(state.pillDragYFraction * 100).roundToInt()}%)"
                            else "Unlock to drag the pill freely to any X/Y coordinate",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Switch(
                    checked = state.pillDragUnlocked,
                    onCheckedChange = { viewModel.setPillDragUnlocked(it) },
                )
            }
        }
    }

    // 2. Pill Appearance & Behavior
    SectionLabel(title = "Pill Style & Behavior", meta = state.pillOrientation.label)
    SettingsGroup {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Orientation", style = MaterialTheme.typography.labelLarge)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
            ) {
                PillOrientation.entries.forEachIndexed { idx, ori ->
                    ToggleButton(
                        checked = state.pillOrientation == ori,
                        onCheckedChange = { viewModel.setPillOrientation(ori) },
                        modifier = Modifier.weight(1f).semantics { role = Role.RadioButton },
                        shapes =
                            if (idx == 0) ButtonGroupDefaults.connectedLeadingButtonShapes()
                            else ButtonGroupDefaults.connectedTrailingButtonShapes(),
                    ) { Text(ori.label) }
                }
            }

            Text("Tab Labels", style = MaterialTheme.typography.labelLarge)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
            ) {
                PillLabelMode.entries.forEachIndexed { idx, lm ->
                    ToggleButton(
                        checked = state.pillLabelMode == lm,
                        onCheckedChange = { viewModel.setPillLabelMode(lm) },
                        modifier = Modifier.weight(1f).semantics { role = Role.RadioButton },
                        shapes =
                            when (idx) {
                                0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                                PillLabelMode.entries.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                                else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                            },
                    ) { Text(lm.label, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                }
            }

            Text("Corner Shape", style = MaterialTheme.typography.labelLarge)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
            ) {
                PillCornerStyle.entries.forEachIndexed { idx, cs ->
                    ToggleButton(
                        checked = state.pillCornerStyle == cs,
                        onCheckedChange = { viewModel.setPillCornerStyle(cs) },
                        modifier = Modifier.weight(1f).semantics { role = Role.RadioButton },
                        shapes =
                            when (idx) {
                                0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                                PillCornerStyle.entries.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                                else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                            },
                    ) { Text(cs.label, maxLines = 1) }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text("Pill Scale", style = MaterialTheme.typography.titleSmall)
                ValuePill("${(state.pillScale * 100).roundToInt()}%")
            }
            ExpressiveSlider(
                value = state.pillScale,
                onValueChange = { viewModel.setPillScale((it * 20f).roundToInt() / 20f) },
                valueRange = 0.85f..1.15f,
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Auto-Collapse on Scroll", style = MaterialTheme.typography.titleSmall)
                    Text(
                        "Compact the floating pill while scrolling down",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(checked = state.autoHideOnScroll, onCheckedChange = viewModel::setAutoHideOnScroll)
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Haptic Feedback", style = MaterialTheme.typography.titleSmall)
                    Text(
                        "Crisp tactile ticks on navigation & controls",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(checked = state.hapticsEnabled, onCheckedChange = viewModel::setHapticsEnabled)
            }
        }
    }

    // 3. Reorder & Show/Hide Tabs + Default Launch Tab
    SectionLabel(title = "Tab Order & Visibility", meta = "${state.visibleTabs.size} active")
    SettingsGroup {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            state.tabOrder.forEachIndexed { idx, tab ->
                val isVisible = tab !in state.hiddenTabs
                val isLocked = tab == DolbyTab.Home || tab == DolbyTab.More
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(tab.displayName, style = MaterialTheme.typography.titleSmall)
                        Text(
                            if (isLocked) "Always visible" else if (isVisible) "Shown in pill" else "Hidden",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    IconButton(
                        onClick = { viewModel.moveTab(tab, -1) },
                        enabled = idx > 0,
                    ) {
                        Icon(Icons.Rounded.ArrowUpward, contentDescription = "Move up")
                    }
                    IconButton(
                        onClick = { viewModel.moveTab(tab, +1) },
                        enabled = idx < state.tabOrder.lastIndex,
                    ) {
                        Icon(Icons.Rounded.ArrowDownward, contentDescription = "Move down")
                    }
                    Switch(
                        checked = isVisible,
                        enabled = !isLocked,
                        onCheckedChange = { viewModel.setTabVisible(tab, it) },
                    )
                }
                if (idx < state.tabOrder.lastIndex) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
            Text("Default Launch Tab", style = MaterialTheme.typography.labelLarge)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                state.visibleTabs.forEach { tab ->
                    FilterChip(
                        selected = state.defaultTab == tab,
                        onClick = { viewModel.setDefaultTab(tab) },
                        label = { Text(tab.shortName, style = MaterialTheme.typography.labelSmall) },
                    )
                }
            }
        }
    }

    // 4. Full App Backup: Import & Export Everything
    SectionLabel(title = "Import / Export Everything", meta = "JSON Bundle")
    SettingsGroup {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                text = "Export or restore your entire setup in one file: UI layout, pill coordinates, tab order, Equalizer 314 filters/presets/MBC/Limiter, and custom Volume presets.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilledTonalButton(
                    onClick = { exportLauncher.launch("dolby_atmos_full_config.json") },
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(Icons.Rounded.Download, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Export JSON")
                }
                FilledTonalButton(
                    onClick = { importLauncher.launch(arrayOf("application/json", "text/*", "*/*")) },
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(Icons.Rounded.Upload, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Import JSON")
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(
                    onClick = {
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        cm.setPrimaryClip(ClipData.newPlainText("DolbyAtmosConfig", onExportFullConfigJson()))
                        Toast.makeText(context, "Copied full config JSON to clipboard", Toast.LENGTH_SHORT).show()
                    },
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(Icons.Rounded.ContentCopy, null, Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Copy JSON")
                }
                OutlinedButton(
                    onClick = { showPasteJsonDialog = true },
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(Icons.Rounded.Code, null, Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Paste JSON")
                }
            }
            OutlinedButton(
                onClick = {
                    viewModel.resetLayout()
                    Toast.makeText(context, "Reset UI layout to defaults", Toast.LENGTH_SHORT).show()
                },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(Icons.Rounded.RestartAlt, null, Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Reset UI Layout to Defaults")
            }
        }
    }

    if (showPasteJsonDialog) {
        var jsonText by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showPasteJsonDialog = false },
            title = { Text("Import Configuration JSON") },
            text = {
                OutlinedTextField(
                    value = jsonText,
                    onValueChange = { jsonText = it },
                    label = { Text("Paste exported JSON bundle") },
                    minLines = 5,
                    maxLines = 10,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (onImportFullConfigJson(jsonText)) {
                            Toast.makeText(context, "Imported configuration", Toast.LENGTH_SHORT).show()
                            showPasteJsonDialog = false
                        } else {
                            Toast.makeText(context, "Invalid JSON format", Toast.LENGTH_SHORT).show()
                        }
                    }
                ) { Text("Restore") }
            },
            dismissButton = {
                TextButton(onClick = { showPasteJsonDialog = false }) { Text("Cancel") }
            },
        )
    }
}

@Composable
private fun AboutSection(
    state: AboutUiState,
    viewModel: AboutViewModel,
) {
    val context = LocalContext.current
    var showAllChangelog by rememberSaveable { mutableStateOf(false) }

    fun openUrl(url: String) {
        runCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        }
    }

    // 1. Flagship Dolby Atmos App Identity Hero Card
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(28.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier =
                        Modifier.size(54.dp)
                            .clip(RoundedCornerShape(18.dp))
                            .background(MaterialTheme.colorScheme.primary),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_dolby),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(28.dp),
                    )
                }
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        text = "Dolby Atmos",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                    Text(
                        text = "Equalizer 314 Studio · Paranoid Android",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f),
                    )
                }
                Surface(
                    shape = RoundedCornerShape(50),
                    color = MaterialTheme.colorScheme.primary,
                ) {
                    Text(
                        text = AboutViewModel.APP_SHORT_VERSION,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                }
            }

            // Structured Device & Audio Stack Metadata Grid
            Column(
                modifier =
                    Modifier.fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.55f))
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                AboutMetaRow(label = "Device", value = state.deviceInfo.deviceName)
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
                AboutMetaRow(label = "Platform", value = "${state.deviceInfo.androidRelease} · calcite")
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
                AboutMetaRow(label = "Audio Stack", value = state.deviceInfo.dspStack)
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
                AboutMetaRow(label = "Package", value = state.deviceInfo.packageName, mono = true)
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilledTonalButton(
                    onClick = {
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        cm.setPrimaryClip(ClipData.newPlainText("DolbyDiagnostics", viewModel.buildDiagnosticsSummary()))
                        Toast.makeText(context, "Copied audio stack diagnostics", Toast.LENGTH_SHORT).show()
                    },
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                ) {
                    Icon(Icons.Rounded.BugReport, null, Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Diagnostics", maxLines = 1)
                }
                FilledTonalButton(
                    onClick = { openUrl(AboutViewModel.REPO_DOLBY_URL) },
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                ) {
                    Icon(Icons.AutoMirrored.Rounded.OpenInNew, null, Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Source Code", maxLines = 1)
                }
            }
        }
    }

    // 2. Maintainer Card
    SectionLabel(title = "Maintainer", meta = "CMF Phone 1")
    SettingsGroup {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier =
                        Modifier.size(46.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.secondaryContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = AboutViewModel.MAINTAINER_INITIALS,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = AboutViewModel.MAINTAINER_NAME,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Icon(
                            imageVector = Icons.Rounded.Verified,
                            contentDescription = "Verified Maintainer",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                    Text(
                        text = "${AboutViewModel.MAINTAINER_HANDLE} · Device & Audio Maintainer",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            Text(
                text =
                    "AOSPA / PenguinOS (calcite) bring-up for Nothing CMF Phone 1 (Tetris · MT6878), " +
                        "integrating Dolby Atmos, Equalizer 314 Studio DSP, and system audio tuning.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilledTonalButton(
                    onClick = { openUrl(AboutViewModel.MAINTAINER_GITHUB_URL) },
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                ) {
                    Icon(Icons.AutoMirrored.Rounded.OpenInNew, null, Modifier.size(15.dp))
                    Spacer(Modifier.width(5.dp))
                    Text("GitHub", style = MaterialTheme.typography.labelMedium, maxLines = 1)
                }
                FilledTonalButton(
                    onClick = { openUrl(AboutViewModel.ORG_URL) },
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                ) {
                    Icon(Icons.AutoMirrored.Rounded.OpenInNew, null, Modifier.size(15.dp))
                    Spacer(Modifier.width(5.dp))
                    Text("Org", style = MaterialTheme.typography.labelMedium, maxLines = 1)
                }
                FilledTonalButton(
                    onClick = { openUrl(AboutViewModel.REPO_CHANGELOGS_URL) },
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                ) {
                    Icon(Icons.AutoMirrored.Rounded.OpenInNew, null, Modifier.size(15.dp))
                    Spacer(Modifier.width(5.dp))
                    Text("Logs", style = MaterialTheme.typography.labelMedium, maxLines = 1)
                }
            }
        }
    }

    // 3. Software Updates Card
    SectionLabel(title = "Software Updates", meta = state.update.currentVersion)
    SettingsGroup {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier =
                        Modifier.size(40.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(
                                when {
                                    state.update.updateAvailable -> MaterialTheme.colorScheme.tertiaryContainer
                                    state.update.isOffline -> MaterialTheme.colorScheme.surfaceContainerHighest
                                    else -> MaterialTheme.colorScheme.primaryContainer
                                }
                            ),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector =
                            when {
                                state.update.updateAvailable -> Icons.Rounded.CloudDownload
                                state.update.isOffline -> Icons.Rounded.CloudOff
                                else -> Icons.Rounded.CloudDone
                            },
                        contentDescription = null,
                        tint =
                            when {
                                state.update.updateAvailable -> MaterialTheme.colorScheme.onTertiaryContainer
                                state.update.isOffline -> MaterialTheme.colorScheme.onSurfaceVariant
                                else -> MaterialTheme.colorScheme.onPrimaryContainer
                            },
                        modifier = Modifier.size(22.dp),
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = state.update.statusMessage,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                        )
                        if (state.update.latestCommitSha.isNotBlank() && !state.update.isChecking) {
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerHighest,
                            ) {
                                Text(
                                    text = state.update.latestCommitSha,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontFamily = FontFamily.Monospace,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                )
                            }
                        }
                    }
                    if (state.update.latestCommitMessage.isNotBlank()) {
                        Text(
                            text = state.update.latestCommitMessage,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                if (state.update.isChecking) {
                    LoadingIndicator(modifier = Modifier.size(24.dp))
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Auto-Check on Launch", style = MaterialTheme.typography.bodyMedium)
                    Text(
                        "Verify latest commits on hardware_dolby",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(
                    checked = state.update.autoCheckEnabled,
                    onCheckedChange = viewModel::setAutoCheckEnabled,
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilledTonalButton(
                    onClick = { viewModel.checkForUpdates() },
                    enabled = !state.update.isChecking,
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(Icons.Rounded.Refresh, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Check Now")
                }
                OutlinedButton(
                    onClick = { openUrl(state.update.releaseUrl) },
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(Icons.AutoMirrored.Rounded.OpenInNew, null, Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("View Commit")
                }
            }
        }
    }

    // 4. Structured Changelog Card
    SectionLabel(
        title = "Recent Changes",
        meta =
            if (state.changelogOffline) "Cached · ${state.changelogEntries.size}"
            else "${state.changelogEntries.size} updates",
    )
    SettingsGroup {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text =
                        if (state.changelogOffline) "Showing cached release notes"
                        else "Synced with AOSPA-ON-CMF-PHONE-1/changelogs",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                if (state.isLoadingChangelog) {
                    LoadingIndicator(modifier = Modifier.size(20.dp))
                } else {
                    TextButton(onClick = { viewModel.refreshChangelog() }) {
                        Icon(Icons.Rounded.Refresh, null, Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Refresh")
                    }
                }
            }

            val visibleEntries =
                if (showAllChangelog) state.changelogEntries.take(20)
                else state.changelogEntries.take(5)

            visibleEntries.forEachIndexed { idx, entry ->
                Column(
                    modifier =
                        Modifier.fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { openUrl(entry.url) }
                            .padding(vertical = 6.dp, horizontal = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f),
                            ) {
                                Text(
                                    text = entry.repo,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                )
                            }
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerHighest,
                            ) {
                                Text(
                                    text = entry.sha,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontFamily = FontFamily.Monospace,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                )
                            }
                        }
                        Text(
                            text = entry.date,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Text(
                        text = entry.summary,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
                if (idx < visibleEntries.lastIndex) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
                }
            }

            if (state.changelogEntries.size > 5) {
                TextButton(
                    onClick = { showAllChangelog = !showAllChangelog },
                    modifier = Modifier.align(Alignment.CenterHorizontally),
                ) {
                    Icon(
                        imageVector = if (showAllChangelog) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        if (showAllChangelog) "Show Less"
                        else "Show All (${minOf(20, state.changelogEntries.size)})"
                    )
                }
            }
        }
    }

    // 5. Credits & Open-Source Acknowledgments
    SectionLabel(title = "Credits & Open-Source", meta = "Apache-2.0")
    SettingsGroup {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            val credits =
                listOf(
                    "Paranoid Android & Project-PenguinOS" to "Dolby Atmos platform foundation & Material 3 Expressive design system",
                    "Anshuman Ahirwar (@anshumanahirwar)" to "CMF Phone 1 (Tetris) bring-up, Equalizer 314 Studio, Volume & UI customization",
                    "Equalizer 314 (bearinmindcat)" to "DynamicsProcessing parametric EQ, Visualizer metering, MBC/Limiter & APO architecture",
                    "AutoEq (Jaakko Pasanen)" to "Headphone frequency-response target database & compensation curves",
                    "Audio EQ Cookbook & Giannoulis et al." to "Biquad filter transfer functions & soft-knee dynamic range compression math",
                    "LineageOS, Lucy, Sreelekshman & Roronoa ZORO" to "CMF Phone 1 (MT6878) hardware bring-up, testing & community contributions",
                )
            credits.forEachIndexed { idx, (who, role) ->
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(who, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Text(role, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (idx < credits.lastIndex) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
            Text(
                text = "Copyright (C) 2026 Paranoid Android · SPDX-License-Identifier: Apache-2.0",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun AboutMetaRow(
    label: String,
    value: String,
    mono: Boolean = false,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.Medium,
            fontFamily = if (mono) FontFamily.Monospace else FontFamily.Default,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
