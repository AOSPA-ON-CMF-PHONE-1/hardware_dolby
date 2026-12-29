/*
 * Copyright (C) 2026 Paranoid Android
 *
 * SPDX-License-Identifier: Apache-2.0
 */

package co.aospa.dolby.ui

import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.CreationExtras
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import org.json.JSONArray
import org.json.JSONObject

enum class PillAnchor(val label: String) {
    BOTTOM_CENTER("Bottom Center"),
    BOTTOM_LEFT("Bottom Left"),
    BOTTOM_RIGHT("Bottom Right"),
    TOP_CENTER("Top Center"),
    TOP_LEFT("Top Left"),
    TOP_RIGHT("Top Right"),
    MIDDLE_LEFT("Middle Left"),
    MIDDLE_RIGHT("Middle Right"),
    CENTER("Center"),
    FREE_DRAG("Free Drag Anywhere"),
}

enum class PillOrientation(val label: String) {
    HORIZONTAL("Horizontal"),
    VERTICAL("Vertical"),
}

enum class PillLabelMode(val label: String) {
    SELECTED_ONLY("Active Only"),
    ALWAYS("Always"),
    ICONS_ONLY("Icons Only"),
}

enum class PillCornerStyle(val label: String, val radiusDp: Int) {
    PILL("Full Pill", 50),
    ROUNDED("Rounded", 22),
    SQUIRCLE("Squircle", 14),
}

data class UiCustomizationState(
    val pillAnchor: PillAnchor = PillAnchor.BOTTOM_CENTER,
    val pillOrientation: PillOrientation = PillOrientation.HORIZONTAL,
    val pillLabelMode: PillLabelMode = PillLabelMode.SELECTED_ONLY,
    val pillCornerStyle: PillCornerStyle = PillCornerStyle.PILL,
    val pillScale: Float = 1.0f,
    val pillDragXFraction: Float = 0.5f,
    val pillDragYFraction: Float = 0.90f,
    val pillDragUnlocked: Boolean = false,
    val autoHideOnScroll: Boolean = true,
    val hapticsEnabled: Boolean = true,
    val defaultTab: DolbyTab = DolbyTab.Home,
    val tabOrder: List<DolbyTab> = DolbyTab.entries,
    val hiddenTabs: Set<DolbyTab> = emptySet(),
) {
    val visibleTabs: List<DolbyTab>
        get() {
            val ordered = tabOrder.filter { it !in hiddenTabs }
            return if (ordered.isEmpty()) listOf(DolbyTab.Home, DolbyTab.More) else ordered
        }
}

/**
 * Persists and manages full user UI/layout customization (navigation pill position anywhere on
 * screen, free-drag coordinates, orientation, labels, shape, scale, tab order, tab visibility,
 * startup tab, and full JSON import/export).
 */
class CustomizationViewModel(application: Application) : AndroidViewModel(application) {

    private val prefs = application.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val _state = MutableStateFlow(loadState())
    val state: StateFlow<UiCustomizationState> = _state.asStateFlow()

    fun setPillAnchor(anchor: PillAnchor) =
        mutate {
            val autoOrientation =
                when (anchor) {
                    PillAnchor.MIDDLE_LEFT, PillAnchor.MIDDLE_RIGHT -> PillOrientation.VERTICAL
                    PillAnchor.FREE_DRAG -> it.pillOrientation
                    else -> PillOrientation.HORIZONTAL
                }
            it.copy(
                pillAnchor = anchor,
                pillOrientation = autoOrientation,
                pillDragUnlocked = anchor == PillAnchor.FREE_DRAG,
            )
        }

    fun setPillOrientation(orientation: PillOrientation) =
        mutate { it.copy(pillOrientation = orientation) }

    fun setPillLabelMode(mode: PillLabelMode) =
        mutate { it.copy(pillLabelMode = mode) }

    fun setPillCornerStyle(style: PillCornerStyle) =
        mutate { it.copy(pillCornerStyle = style) }

    fun setPillScale(scale: Float) =
        mutate { it.copy(pillScale = scale.coerceIn(0.85f, 1.15f)) }

    fun setPillDragUnlocked(unlocked: Boolean) =
        mutate {
            it.copy(
                pillDragUnlocked = unlocked,
                pillAnchor = if (unlocked) PillAnchor.FREE_DRAG else it.pillAnchor,
            )
        }

    fun updateDragPosition(xFraction: Float, yFraction: Float) =
        mutate {
            it.copy(
                pillAnchor = PillAnchor.FREE_DRAG,
                pillDragXFraction = xFraction.coerceIn(0.06f, 0.94f),
                pillDragYFraction = yFraction.coerceIn(0.08f, 0.94f),
            )
        }

    fun setAutoHideOnScroll(enabled: Boolean) =
        mutate { it.copy(autoHideOnScroll = enabled) }

    fun setHapticsEnabled(enabled: Boolean) =
        mutate { it.copy(hapticsEnabled = enabled) }

    fun setDefaultTab(tab: DolbyTab) =
        mutate { it.copy(defaultTab = tab) }

    fun moveTab(tab: DolbyTab, delta: Int) =
        mutate { s ->
            val list = s.tabOrder.toMutableList()
            val idx = list.indexOf(tab)
            val target = idx + delta
            if (idx == -1 || target !in list.indices) return@mutate s
            list.removeAt(idx)
            list.add(target, tab)
            s.copy(tabOrder = list)
        }

    fun setTabVisible(tab: DolbyTab, visible: Boolean) =
        mutate { s ->
            // Keep Home and More always accessible so the user can never lock themselves out.
            if (tab == DolbyTab.Home || tab == DolbyTab.More) return@mutate s
            val nextHidden = if (visible) s.hiddenTabs - tab else s.hiddenTabs + tab
            val nextDefault = if (s.defaultTab in nextHidden) DolbyTab.Home else s.defaultTab
            s.copy(hiddenTabs = nextHidden, defaultTab = nextDefault)
        }

    fun resetLayout() = mutate { UiCustomizationState() }

    fun exportJson(): JSONObject {
        val s = _state.value
        return JSONObject().apply {
            put("pillAnchor", s.pillAnchor.name)
            put("pillOrientation", s.pillOrientation.name)
            put("pillLabelMode", s.pillLabelMode.name)
            put("pillCornerStyle", s.pillCornerStyle.name)
            put("pillScale", s.pillScale.toDouble())
            put("pillDragXFraction", s.pillDragXFraction.toDouble())
            put("pillDragYFraction", s.pillDragYFraction.toDouble())
            put("pillDragUnlocked", s.pillDragUnlocked)
            put("autoHideOnScroll", s.autoHideOnScroll)
            put("hapticsEnabled", s.hapticsEnabled)
            put("defaultTab", s.defaultTab.name)
            put("tabOrder", JSONArray().apply { s.tabOrder.forEach { put(it.name) } })
            put("hiddenTabs", JSONArray().apply { s.hiddenTabs.forEach { put(it.name) } })
        }
    }

    fun importJson(obj: JSONObject) {
        val parsed = parseJson(obj)
        _state.value = parsed
        saveState(parsed)
    }

    private fun mutate(block: (UiCustomizationState) -> UiCustomizationState) {
        val next = block(_state.value)
        _state.value = next
        saveState(next)
    }

    private fun saveState(s: UiCustomizationState) {
        prefs.edit().putString(KEY_JSON, exportJsonOf(s).toString()).apply()
    }

    private fun exportJsonOf(s: UiCustomizationState): JSONObject =
        JSONObject().apply {
            put("pillAnchor", s.pillAnchor.name)
            put("pillOrientation", s.pillOrientation.name)
            put("pillLabelMode", s.pillLabelMode.name)
            put("pillCornerStyle", s.pillCornerStyle.name)
            put("pillScale", s.pillScale.toDouble())
            put("pillDragXFraction", s.pillDragXFraction.toDouble())
            put("pillDragYFraction", s.pillDragYFraction.toDouble())
            put("pillDragUnlocked", s.pillDragUnlocked)
            put("autoHideOnScroll", s.autoHideOnScroll)
            put("hapticsEnabled", s.hapticsEnabled)
            put("defaultTab", s.defaultTab.name)
            put("tabOrder", JSONArray().apply { s.tabOrder.forEach { put(it.name) } })
            put("hiddenTabs", JSONArray().apply { s.hiddenTabs.forEach { put(it.name) } })
        }

    private fun loadState(): UiCustomizationState {
        val raw = prefs.getString(KEY_JSON, null) ?: return UiCustomizationState()
        return runCatching { parseJson(JSONObject(raw)) }.getOrDefault(UiCustomizationState())
    }

    private fun parseJson(obj: JSONObject): UiCustomizationState {
        val parsedOrder =
            buildList {
                val arr = obj.optJSONArray("tabOrder")
                if (arr != null) {
                    for (i in 0 until arr.length()) {
                        runCatching { DolbyTab.valueOf(arr.optString(i)) }.getOrNull()?.let {
                            if (it !in this) add(it)
                        }
                    }
                }
                DolbyTab.entries.forEach { if (it !in this) add(it) }
            }
        val parsedHidden =
            buildSet {
                val arr = obj.optJSONArray("hiddenTabs")
                if (arr != null) {
                    for (i in 0 until arr.length()) {
                        runCatching { DolbyTab.valueOf(arr.optString(i)) }.getOrNull()?.let {
                            if (it != DolbyTab.Home && it != DolbyTab.More) add(it)
                        }
                    }
                }
            }
        val defaultTab =
            runCatching { DolbyTab.valueOf(obj.optString("defaultTab", DolbyTab.Home.name)) }
                .getOrDefault(DolbyTab.Home)
                .let { if (it in parsedHidden) DolbyTab.Home else it }

        return UiCustomizationState(
            pillAnchor = runCatching { PillAnchor.valueOf(obj.optString("pillAnchor")) }.getOrDefault(PillAnchor.BOTTOM_CENTER),
            pillOrientation = runCatching { PillOrientation.valueOf(obj.optString("pillOrientation")) }.getOrDefault(PillOrientation.HORIZONTAL),
            pillLabelMode = runCatching { PillLabelMode.valueOf(obj.optString("pillLabelMode")) }.getOrDefault(PillLabelMode.SELECTED_ONLY),
            pillCornerStyle = runCatching { PillCornerStyle.valueOf(obj.optString("pillCornerStyle")) }.getOrDefault(PillCornerStyle.PILL),
            pillScale = obj.optDouble("pillScale", 1.0).toFloat().coerceIn(0.85f, 1.15f),
            pillDragXFraction = obj.optDouble("pillDragXFraction", 0.5).toFloat().coerceIn(0.06f, 0.94f),
            pillDragYFraction = obj.optDouble("pillDragYFraction", 0.90).toFloat().coerceIn(0.08f, 0.94f),
            pillDragUnlocked = obj.optBoolean("pillDragUnlocked", false),
            autoHideOnScroll = obj.optBoolean("autoHideOnScroll", true),
            hapticsEnabled = obj.optBoolean("hapticsEnabled", true),
            defaultTab = defaultTab,
            tabOrder = parsedOrder,
            hiddenTabs = parsedHidden,
        )
    }

    companion object {
        private const val PREFS_NAME = "dolby_ui_customization"
        private const val KEY_JSON = "customization_json"

        val Factory: ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>, extras: CreationExtras): T {
                    val app =
                        checkNotNull(
                            extras[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY]
                        )
                    return CustomizationViewModel(app) as T
                }
            }
    }
}
