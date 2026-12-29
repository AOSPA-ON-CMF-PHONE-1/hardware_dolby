/*
 * Copyright (C) 2024-2026 Paranoid Android
 *
 * SPDX-License-Identifier: Apache-2.0
 */

@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class,
)

package co.aospa.dolby.geq.ui

import android.view.HapticFeedbackConstants
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import co.aospa.dolby.eq314.Eq314DynamicsContent
import co.aospa.dolby.eq314.Eq314StudioContent
import co.aospa.dolby.eq314.Eq314ViewModel

private enum class EqualizerEngineTab(val label: String) {
    DOLBY_GEQ("Dolby GEQ"),
    EQ314_STUDIO("Equalizer 314"),
    DYNAMICS_FX("Dynamics & FX"),
}

/**
 * Unified Equalizer destination hosting Dolby's native GEQ + Equalizer314 Studio (Parametric PEQ,
 * 10/15/31-band ISO Graphic EQ, APO import/export) + Dynamics & FX (4-band MBC, Limiter, Loudness,
 * Bass Boost, Virtualizer, Stereo Balance, Environmental Reverb) in Material 3 Expressive style.
 */
@Composable
@Suppress("UNUSED_PARAMETER")
fun EqualizerTab(
    viewModel: EqualizerViewModel,
    eq314ViewModel: Eq314ViewModel? = null,
    profileName: String,
    enabled: Boolean = true,
    scrollState: ScrollState = rememberScrollState(),
    modifier: Modifier = Modifier,
) {
    val view = LocalView.current
    var activeTab by rememberSaveable { mutableStateOf(EqualizerEngineTab.DOLBY_GEQ) }
    val studioScroll = rememberScrollState()
    val dynamicsScroll = rememberScrollState()

    Column(modifier = modifier.fillMaxSize()) {
        if (eq314ViewModel != null) {
            Box(
                modifier = Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 16.dp, vertical = 8.dp),
                contentAlignment = Alignment.Center,
            ) {
                Row(
                    modifier = Modifier.widthIn(max = 640.dp).fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
                ) {
                    val entries = EqualizerEngineTab.entries
                    entries.forEachIndexed { idx, tab ->
                        ToggleButton(
                            checked = activeTab == tab,
                            onCheckedChange = {
                                view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                activeTab = tab
                            },
                            modifier = Modifier.weight(1f).semantics { role = Role.RadioButton },
                            shapes =
                                when (idx) {
                                    0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                                    entries.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                                    else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                                },
                        ) {
                            Text(
                                text = tab.label,
                                style = MaterialTheme.typography.labelMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }

        Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
            when (activeTab) {
                EqualizerEngineTab.DOLBY_GEQ ->
                    ModernEqualizerScreen(
                        viewModel = viewModel,
                        enabled = enabled,
                        scrollState = scrollState,
                        bottomPadding = 104.dp,
                    )
                EqualizerEngineTab.EQ314_STUDIO ->
                    if (eq314ViewModel != null) {
                        Eq314StudioContent(
                            viewModel = eq314ViewModel,
                            scrollState = studioScroll,
                            bottomPadding = 112.dp,
                        )
                    }
                EqualizerEngineTab.DYNAMICS_FX ->
                    if (eq314ViewModel != null) {
                        Eq314DynamicsContent(
                            viewModel = eq314ViewModel,
                            scrollState = dynamicsScroll,
                            bottomPadding = 112.dp,
                        )
                    }
            }
        }
    }
}
