/*
 * Copyright (C) 2026 Paranoid Android
 *
 * SPDX-License-Identifier: Apache-2.0
 */

@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package co.aospa.dolby.ui

import android.content.Intent
import android.view.HapticFeedbackConstants
import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DragIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.WideNavigationRail
import androidx.compose.material3.WideNavigationRailDefaults
import androidx.compose.material3.WideNavigationRailItem
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import co.aospa.dolby.R
import co.aospa.dolby.eq314.Eq314ViewModel
import co.aospa.dolby.geq.ui.EqualizerTab
import co.aospa.dolby.geq.ui.EqualizerViewModel
import kotlinx.coroutines.launch
import org.json.JSONObject
import kotlin.math.roundToInt

enum class DolbyTab(
    val displayName: String,
    val shortName: String,
    @param:StringRes val labelRes: Int,
    @param:DrawableRes val iconRes: Int,
    @param:DrawableRes val filledIconRes: Int,
) {
    Home("Home", "Home", R.string.dolby_home, R.drawable.ic_home, R.drawable.ic_home_filled),
    Equalizer("Equalizer & EQ314", "EQ", R.string.dolby_equalizer, R.drawable.ic_equalizer, R.drawable.ic_equalizer_filled),
    Volume("Volume Control", "Vol", R.string.dolby_volume, R.drawable.ic_volume, R.drawable.ic_volume_filled),
    Advanced("Advanced DSP", "Adv", R.string.dolby_advanced, R.drawable.ic_advanced, R.drawable.ic_advanced),
    More("Customize & About", "More", R.string.dolby_more, R.drawable.ic_more, R.drawable.ic_more_filled),
}

/**
 * Hosts Home, Equalizer (+ Equalizer314 Studio), Volume, Advanced, and Customize/About behind a
 * fully user-customizable floating navigation pill (9 screen anchors + Free Drag anywhere on
 * screen, horizontal/vertical orientation, reorderable & hideable tabs, and full JSON backup).
 */
@Composable
fun DolbyApp(
    dolbyViewModel: DolbyViewModel,
    equalizerViewModel: EqualizerViewModel,
    eq314ViewModel: Eq314ViewModel,
    volumeViewModel: VolumeViewModel,
    customizationViewModel: CustomizationViewModel,
    aboutViewModel: AboutViewModel,
    initialTab: DolbyTab = DolbyTab.Home,
) {
    val state by dolbyViewModel.uiState.collectAsState()
    val volumeState by volumeViewModel.uiState.collectAsState()
    val customState by customizationViewModel.state.collectAsState()
    val isRefreshing by dolbyViewModel.isRefreshing.collectAsState()
    val context = LocalContext.current

    val tabs = customState.visibleTabs
    val effectiveInitialTab =
        if (initialTab != DolbyTab.Home && initialTab in tabs) initialTab
        else if (customState.defaultTab in tabs) customState.defaultTab
        else tabs.first()
    val pagerState =
        rememberPagerState(
            initialPage = tabs.indexOf(effectiveInitialTab).coerceAtLeast(0),
        ) { tabs.size }
    val safePage = pagerState.currentPage.coerceIn(0, (tabs.size - 1).coerceAtLeast(0))
    val tab = tabs[safePage]

    val homeScroll = rememberScrollState()
    val equalizerScroll = rememberScrollState()
    val volumeScroll = rememberScrollState()
    val advancedScroll = rememberScrollState()
    val moreScroll = rememberScrollState()
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val resetMessage = stringResource(R.string.dolby_profile_reset)
    val useRail = LocalConfiguration.current.screenWidthDp >= 840
    val activeScrollState =
        when (tab) {
            DolbyTab.Home -> homeScroll
            DolbyTab.Equalizer -> equalizerScroll
            DolbyTab.Volume -> volumeScroll
            DolbyTab.Advanced -> advancedScroll
            DolbyTab.More -> moreScroll
        }
    var navigationExpanded by remember { mutableStateOf(true) }

    LaunchedEffect(activeScrollState, customState.autoHideOnScroll) {
        navigationExpanded = true
        if (!customState.autoHideOnScroll) return@LaunchedEffect
        var previousValue = activeScrollState.value
        var directionDistance = 0
        snapshotFlow { activeScrollState.value }.collect { currentValue ->
            val delta = currentValue - previousValue
            if ((delta > 0 && directionDistance < 0) || (delta < 0 && directionDistance > 0)) {
                directionDistance = 0
            }
            directionDistance += delta
            when {
                currentValue == 0 || directionDistance < -24 -> navigationExpanded = true
                directionDistance > 24 && currentValue > 48 -> navigationExpanded = false
            }
            previousValue = currentValue
        }
    }

    fun selectTab(target: DolbyTab) {
        val idx = tabs.indexOf(target)
        if (idx >= 0) {
            scope.launch { pagerState.animateScrollToPage(idx) }
        }
    }

    fun exportFullConfigJson(): String {
        val bundle =
            JSONObject().apply {
                put("format", "dolby_atmos_aospa_tetris_bundle")
                put("version", 2)
                put("uiCustomization", customizationViewModel.exportJson())
                put("eq314", eq314ViewModel.exportJson())
                put("volume", volumeViewModel.exportJson())
            }
        return bundle.toString(2)
    }

    fun importFullConfigJson(raw: String): Boolean =
        runCatching {
            val obj = JSONObject(raw)
            var applied = false
            obj.optJSONObject("uiCustomization")?.let {
                customizationViewModel.importJson(it)
                applied = true
            }
            obj.optJSONObject("eq314")?.let {
                eq314ViewModel.importJson(it)
                applied = true
            }
            obj.optJSONObject("volume")?.let {
                volumeViewModel.importJson(it)
                applied = true
            }
            // Also accept a standalone Eq314 JSON directly
            if (!applied && obj.has("parametricFilters")) {
                eq314ViewModel.importJson(obj)
                applied = true
            }
            applied
        }.getOrDefault(false)

    LaunchedEffect(state.profile) { equalizerViewModel.reload() }

    LaunchedEffect(safePage, state.profile) {
        when (tab) {
            DolbyTab.Home -> dolbyViewModel.refresh()
            DolbyTab.Volume -> volumeViewModel.refresh()
            DolbyTab.Advanced, DolbyTab.Equalizer, DolbyTab.More -> Unit
        }
    }

    BackHandler(enabled = tab != DolbyTab.Home && DolbyTab.Home in tabs) {
        selectTab(DolbyTab.Home)
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background,
    ) {
        Row(Modifier.fillMaxSize()) {
            if (useRail) {
                WideNavRail(
                    tabs = tabs,
                    selected = tab,
                    hapticsEnabled = customState.hapticsEnabled,
                    onSelect = { selectTab(it) },
                )
            }

            BoxWithConstraints(Modifier.weight(1f).fillMaxHeight()) {
                val containerWidthPx = with(LocalDensity.current) { maxWidth.toPx() }
                val containerHeightPx = with(LocalDensity.current) { maxHeight.toPx() }

                HorizontalPager(
                    state = pagerState,
                    modifier = Modifier.fillMaxSize(),
                    beyondViewportPageCount = 1,
                    key = { tabs.getOrElse(it) { DolbyTab.Home }.name },
                ) { page ->
                    val pageTab = tabs.getOrElse(page) { DolbyTab.Home }
                    CompositionLocalProvider(
                        LocalDolbyPageVisibility provides (tab == pageTab)
                    ) {
                        when (pageTab) {
                            DolbyTab.Home ->
                                HomeScreen(
                                    state = state,
                                    scrollState = homeScroll,
                                    onToggle = dolbyViewModel::setDsOn,
                                    onProfile = dolbyViewModel::setProfile,
                                    onIeq = dolbyViewModel::setIeq,
                                    onDialogue = dolbyViewModel::setDialogue,
                                    onBass = dolbyViewModel::setBass,
                                    onVolumeLeveler = dolbyViewModel::setVolumeLeveler,
                                    onSpeakerVirtualizer = dolbyViewModel::setSpeakerVirtualizer,
                                    onHeadphoneVirtualizer = dolbyViewModel::setHeadphoneVirtualizer,
                                    onStereo = dolbyViewModel::setStereo,
                                    onOpenEqualizer = { selectTab(DolbyTab.Equalizer) },
                                    onOpenAppProfiles = {
                                        context.startActivity(
                                            Intent(context, AppProfileActivity::class.java)
                                        )
                                    },
                                    onReset = {
                                        dolbyViewModel.resetProfile()
                                        equalizerViewModel.reload()
                                        scope.launch { snackbarHostState.showSnackbar(resetMessage) }
                                    },
                                    isRefreshing = isRefreshing,
                                    onRefresh = dolbyViewModel::refreshFromUser,
                                )
                            DolbyTab.Equalizer ->
                                EqualizerTab(
                                    viewModel = equalizerViewModel,
                                    eq314ViewModel = eq314ViewModel,
                                    profileName = state.profileName,
                                    enabled = state.enabled,
                                    scrollState = equalizerScroll,
                                )
                            DolbyTab.Volume ->
                                VolumeScreen(
                                    state = volumeState,
                                    scrollState = volumeScroll,
                                    onSetVolume = volumeViewModel::setStreamVolume,
                                    onNudgeStream = volumeViewModel::nudgeStream,
                                    onToggleMute = volumeViewModel::toggleMute,
                                    onToggleMuteAll = volumeViewModel::toggleMuteAll,
                                    onSetRingerMode = volumeViewModel::setRingerMode,
                                    onSetMicMuted = volumeViewModel::setMicMuted,
                                    onSetMonoAudio = volumeViewModel::setMonoAudio,
                                    onSetPlayTone = volumeViewModel::setPlayToneOnChange,
                                    onSetLoudnessBoost = volumeViewModel::setLoudnessBoostMb,
                                    onSetStereoBalance = volumeViewModel::setStereoBalance,
                                    onApplyPreset = volumeViewModel::applyVolumePreset,
                                    onSavePreset = volumeViewModel::saveCustomPreset,
                                    onDeletePreset = volumeViewModel::deleteCustomPreset,
                                )
                            DolbyTab.Advanced ->
                                AdvancedScreen(
                                    state = state,
                                    scrollState = advancedScroll,
                                    onBassLevel = dolbyViewModel::setBassLevel,
                                    onBassCurve = dolbyViewModel::setBassCurve,
                                    onMidLevel = dolbyViewModel::setMidLevel,
                                    onTrebleLevel = dolbyViewModel::setTrebleLevel,
                                    onVolumeLevelerAmount = dolbyViewModel::setVolumeLevelerAmount,
                                    onIeqAmount = dolbyViewModel::setIeqAmount,
                                    onDialogueDucking = dolbyViewModel::setDialogueDucking,
                                    onVirtualBass = dolbyViewModel::setVirtualBass,
                                    onReverbSuppression = dolbyViewModel::setReverbSuppression,
                                    onReverbAmount = dolbyViewModel::setReverbAmount,
                                    onReset = {
                                        dolbyViewModel.resetProfile()
                                        equalizerViewModel.reload()
                                        scope.launch { snackbarHostState.showSnackbar(resetMessage) }
                                    },
                                )
                            DolbyTab.More ->
                                MoreScreen(
                                    customizationViewModel = customizationViewModel,
                                    aboutViewModel = aboutViewModel,
                                    onExportFullConfigJson = ::exportFullConfigJson,
                                    onImportFullConfigJson = ::importFullConfigJson,
                                    scrollState = moreScroll,
                                )
                        }
                    }
                }

                if (!useRail) {
                    CustomizableFloatingNavBar(
                        tabs = tabs,
                        selected = tab,
                        expanded = navigationExpanded || !customState.autoHideOnScroll,
                        customState = customState,
                        containerWidthPx = containerWidthPx,
                        containerHeightPx = containerHeightPx,
                        onSelect = { selectTab(it) },
                        onDragCommit = { xFrac, yFrac ->
                            customizationViewModel.updateDragPosition(xFrac, yFrac)
                        },
                    )
                }

                SnackbarHost(
                    hostState = snackbarHostState,
                    modifier =
                        Modifier.align(Alignment.BottomCenter)
                            .padding(bottom = if (useRail) 24.dp else 96.dp),
                )
            }
        }
    }
}

@Composable
private fun androidx.compose.foundation.layout.BoxScope.CustomizableFloatingNavBar(
    tabs: List<DolbyTab>,
    selected: DolbyTab,
    expanded: Boolean,
    customState: UiCustomizationState,
    containerWidthPx: Float,
    containerHeightPx: Float,
    onSelect: (DolbyTab) -> Unit,
    onDragCommit: (xFrac: Float, yFrac: Float) -> Unit,
) {
    val view = LocalView.current
    var pillSize by remember { mutableStateOf(IntSize.Zero) }
    var dragX by remember(customState.pillDragXFraction, containerWidthPx) {
        mutableFloatStateOf(customState.pillDragXFraction * containerWidthPx)
    }
    var dragY by remember(customState.pillDragYFraction, containerHeightPx) {
        mutableFloatStateOf(customState.pillDragYFraction * containerHeightPx)
    }

    val isFreeDrag = customState.pillAnchor == PillAnchor.FREE_DRAG || customState.pillDragUnlocked

    val anchorModifier =
        if (isFreeDrag) {
            Modifier.align(Alignment.TopStart)
                .offset {
                    val left =
                        (dragX - pillSize.width / 2f)
                            .coerceIn(12f, (containerWidthPx - pillSize.width - 12f).coerceAtLeast(12f))
                    val top =
                        (dragY - pillSize.height / 2f)
                            .coerceIn(64f, (containerHeightPx - pillSize.height - 24f).coerceAtLeast(64f))
                    IntOffset(left.roundToInt(), top.roundToInt())
                }
        } else {
            val alignment =
                when (customState.pillAnchor) {
                    PillAnchor.TOP_LEFT -> Alignment.TopStart
                    PillAnchor.TOP_CENTER -> Alignment.TopCenter
                    PillAnchor.TOP_RIGHT -> Alignment.TopEnd
                    PillAnchor.MIDDLE_LEFT -> Alignment.CenterStart
                    PillAnchor.CENTER -> Alignment.Center
                    PillAnchor.MIDDLE_RIGHT -> Alignment.CenterEnd
                    PillAnchor.BOTTOM_LEFT -> Alignment.BottomStart
                    PillAnchor.BOTTOM_RIGHT -> Alignment.BottomEnd
                    else -> Alignment.BottomCenter
                }
            val basePad =
                when (customState.pillAnchor) {
                    PillAnchor.TOP_LEFT, PillAnchor.TOP_CENTER, PillAnchor.TOP_RIGHT ->
                        Modifier.statusBarsPadding().padding(top = 12.dp, start = 12.dp, end = 12.dp)
                    PillAnchor.BOTTOM_LEFT, PillAnchor.BOTTOM_CENTER, PillAnchor.BOTTOM_RIGHT ->
                        Modifier.navigationBarsPadding().padding(bottom = 16.dp, start = 12.dp, end = 12.dp)
                    else -> Modifier.padding(horizontal = 12.dp, vertical = 12.dp)
                }
            Modifier.align(alignment).then(basePad)
        }

    val dragGestureModifier =
        if (customState.pillDragUnlocked) {
            Modifier.pointerInput(containerWidthPx, containerHeightPx) {
                detectDragGestures(
                    onDrag = { change, dragAmount ->
                        change.consume()
                        dragX = (dragX + dragAmount.x).coerceIn(24f, (containerWidthPx - 24f).coerceAtLeast(24f))
                        dragY = (dragY + dragAmount.y).coerceIn(80f, (containerHeightPx - 36f).coerceAtLeast(80f))
                    },
                    onDragEnd = {
                        if (containerWidthPx > 0f && containerHeightPx > 0f) {
                            onDragCommit(dragX / containerWidthPx, dragY / containerHeightPx)
                        }
                    },
                )
            }
        } else {
            Modifier
        }

    val pillShape =
        if (customState.pillCornerStyle == PillCornerStyle.PILL) RoundedCornerShape(50)
        else RoundedCornerShape(customState.pillCornerStyle.radiusDp.dp)

    val containerAlpha = if (expanded) 0.98f else 0.88f

    Box(
        modifier =
            anchorModifier
                .onSizeChanged { pillSize = it }
                .graphicsLayer {
                    scaleX = customState.pillScale
                    scaleY = customState.pillScale
                }
                .then(dragGestureModifier)
                .shadow(elevation = 8.dp, shape = pillShape)
                .clip(pillShape)
                .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = containerAlpha))
                .then(
                    if (customState.pillDragUnlocked) {
                        Modifier.border(2.dp, MaterialTheme.colorScheme.tertiary, pillShape)
                    } else Modifier
                )
                .padding(horizontal = 8.dp, vertical = 6.dp),
    ) {
        val itemsContent: @Composable () -> Unit = {
            if (customState.pillDragUnlocked) {
                Icon(
                    imageVector = Icons.Rounded.DragIndicator,
                    contentDescription = "Drag navigation pill",
                    tint = MaterialTheme.colorScheme.tertiary,
                    modifier = Modifier.size(18.dp).padding(2.dp),
                )
            }
            tabs.forEach { tab ->
                val isSelected = selected == tab
                val showLabel =
                    when (customState.pillLabelMode) {
                        PillLabelMode.ALWAYS -> customState.pillOrientation == PillOrientation.HORIZONTAL && expanded
                        PillLabelMode.ICONS_ONLY -> false
                        PillLabelMode.SELECTED_ONLY ->
                            isSelected && customState.pillOrientation == PillOrientation.HORIZONTAL && expanded
                    }
                NavToolbarItem(
                    tab = tab,
                    labelRes = tab.labelRes,
                    iconRes = tab.iconRes,
                    filledIconRes = tab.filledIconRes,
                    selected = isSelected,
                    showLabel = showLabel,
                    onClick = {
                        if (customState.hapticsEnabled) {
                            view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                        }
                        onSelect(tab)
                    },
                )
            }
        }

        if (customState.pillOrientation == PillOrientation.VERTICAL) {
            Column(
                modifier = Modifier.selectableGroup(),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                itemsContent()
            }
        } else {
            Row(
                modifier = Modifier.selectableGroup(),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                itemsContent()
            }
        }
    }
}

@Composable
private fun NavToolbarItem(
    tab: DolbyTab,
    @StringRes labelRes: Int,
    @DrawableRes iconRes: Int,
    @DrawableRes filledIconRes: Int,
    selected: Boolean,
    showLabel: Boolean,
    onClick: () -> Unit,
) {
    val label = stringResource(id = labelRes)
    val motionScheme = MaterialTheme.motionScheme
    val container by
        animateColorAsState(
            targetValue = if (selected) MaterialTheme.colorScheme.primary else Color.Transparent,
            label = "nav_item_container",
        )
    val content by
        animateColorAsState(
            targetValue =
                if (selected) {
                    MaterialTheme.colorScheme.onPrimary
                } else {
                    MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
                },
            label = "nav_item_content",
        )
    val iconScale by
        animateFloatAsState(
            targetValue = if (selected) 1f else 0.92f,
            animationSpec = motionScheme.fastSpatialSpec(),
            label = "nav_icon_scale",
        )

    Row(
        modifier =
            Modifier
                .clip(RoundedCornerShape(50))
                .background(container)
                .selectable(
                    selected = selected,
                    role = Role.Tab,
                    onClick = onClick,
                )
                .padding(horizontal = if (showLabel) 14.dp else 11.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        NavGlyph(
            tab = tab,
            iconRes = iconRes,
            filledIconRes = filledIconRes,
            selected = selected,
            label = label,
            content = content,
            iconScale = iconScale,
        )

        AnimatedVisibility(
            visible = showLabel,
            enter =
                expandHorizontally(
                    animationSpec = motionScheme.defaultSpatialSpec(),
                    expandFrom = Alignment.Start,
                ) + fadeIn(animationSpec = motionScheme.fastEffectsSpec()),
            exit =
                shrinkHorizontally(
                    animationSpec = motionScheme.defaultSpatialSpec(),
                    shrinkTowards = Alignment.Start,
                ) + fadeOut(animationSpec = motionScheme.fastEffectsSpec()),
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMediumEmphasized,
                fontWeight = FontWeight.SemiBold,
                color = content,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Clip,
                modifier = Modifier.padding(start = 6.dp),
            )
        }
    }
}

@Composable
private fun NavGlyph(
    tab: DolbyTab,
    @DrawableRes iconRes: Int,
    @DrawableRes filledIconRes: Int,
    selected: Boolean,
    label: String,
    content: Color,
    iconScale: Float,
    describeIcon: Boolean = true,
) {
    if (tab == DolbyTab.Equalizer) {
        AnimatedEqualizerIcon(
            color = content,
            animated = selected,
            modifier =
                Modifier.semantics {
                    if (describeIcon && !selected) contentDescription = label
                }.graphicsLayer {
                    scaleX = iconScale
                    scaleY = iconScale
                },
        )
    } else {
        val bob: Float
        val tilt: Float
        if (!selected || rememberReducedMotion()) {
            bob = 0f
            tilt = 0f
        } else {
            val idle = rememberInfiniteTransition(label = "nav_idle")
            val animatedBob by
                idle.animateFloat(
                    initialValue = 0f,
                    targetValue = -2.5f,
                    animationSpec =
                        infiniteRepeatable(
                            animation = tween(durationMillis = 1600, easing = FastOutSlowInEasing),
                            repeatMode = RepeatMode.Reverse,
                        ),
                    label = "nav_bob",
                )
            val animatedTilt by
                idle.animateFloat(
                    initialValue = -4f,
                    targetValue = 4f,
                    animationSpec =
                        infiniteRepeatable(
                            animation = tween(durationMillis = 2100, easing = LinearEasing),
                            repeatMode = RepeatMode.Reverse,
                        ),
                    label = "nav_tilt",
                )
            bob = animatedBob
            tilt = animatedTilt
        }
        Icon(
            painter = painterResource(id = if (selected) filledIconRes else iconRes),
            contentDescription = if (describeIcon && !selected) label else null,
            tint = content,
            modifier =
                Modifier.size(20.dp)
                    .offset(y = bob.dp)
                    .graphicsLayer {
                        scaleX = iconScale
                        scaleY = iconScale
                        rotationZ = tilt
                    },
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun WideNavRail(
    tabs: List<DolbyTab>,
    selected: DolbyTab,
    hapticsEnabled: Boolean,
    onSelect: (DolbyTab) -> Unit,
) {
    WideNavigationRail(
        modifier = Modifier.fillMaxHeight(),
        colors =
            WideNavigationRailDefaults.colors().copy(
                containerColor = MaterialTheme.colorScheme.background,
                contentColor = MaterialTheme.colorScheme.onSurface,
            ),
        arrangement = Arrangement.Center,
    ) {
        tabs.forEach { tab ->
            WideNavItem(
                tab = tab,
                labelRes = tab.labelRes,
                iconRes = tab.iconRes,
                filledIconRes = tab.filledIconRes,
                selected = selected == tab,
                hapticsEnabled = hapticsEnabled,
                onSelect = onSelect,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun WideNavItem(
    tab: DolbyTab,
    @StringRes labelRes: Int,
    @DrawableRes iconRes: Int,
    @DrawableRes filledIconRes: Int,
    selected: Boolean,
    hapticsEnabled: Boolean,
    onSelect: (DolbyTab) -> Unit,
) {
    val view = LocalView.current
    val label = stringResource(id = labelRes)

    WideNavigationRailItem(
        selected = selected,
        onClick = {
            if (hapticsEnabled) {
                view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
            }
            onSelect(tab)
        },
        icon = {
            NavGlyph(
                tab = tab,
                iconRes = iconRes,
                filledIconRes = filledIconRes,
                selected = selected,
                label = label,
                content = LocalContentColor.current,
                iconScale = 1f,
                describeIcon = false,
            )
        },
        label = {
            Text(
                text = label,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
            )
        },
        railExpanded = false,
    )
}
