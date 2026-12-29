/*
 * Copyright (C) 2026 Paranoid Android
 *
 * SPDX-License-Identifier: Apache-2.0
 */

package co.aospa.dolby.ui

import android.app.Application
import android.content.Context
import android.os.Build
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.CreationExtras
import co.aospa.dolby.eq314.Eq314AudioEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

data class ChangelogEntry(
    val date: String,
    val repo: String,
    val sha: String,
    val summary: String,
    val url: String,
)

data class UpdateCheckState(
    val isChecking: Boolean = false,
    val autoCheckEnabled: Boolean = true,
    val currentVersion: String = AboutViewModel.APP_VERSION,
    val buildDate: String = AboutViewModel.BUILD_DATE,
    val latestCommitSha: String = "",
    val latestCommitDate: String = "",
    val latestCommitMessage: String = "",
    val updateAvailable: Boolean = false,
    val isOffline: Boolean = false,
    val statusMessage: String = "Tap Check Now to verify latest updates",
    val releaseUrl: String = AboutViewModel.REPO_DOLBY_URL,
)

data class DeviceAudioInfo(
    val deviceName: String = "${Build.MODEL} (${Build.DEVICE})",
    val androidRelease: String = "Android ${Build.VERSION.RELEASE}",
    val buildId: String = Build.ID,
    val packageName: String = "co.aospa.dolby",
    val dspStack: String = "Dolby DAP · Equalizer 314 Studio",
)

data class AboutUiState(
    val deviceInfo: DeviceAudioInfo = DeviceAudioInfo(),
    val update: UpdateCheckState = UpdateCheckState(),
    val isLoadingChangelog: Boolean = false,
    val changelogEntries: List<ChangelogEntry> = emptyList(),
    val changelogOffline: Boolean = false,
    val changelogError: String? = null,
)

/**
 * Handles live organization changelog fetching from AOSPA-ON-CMF-PHONE-1/changelogs, GitHub
 * auto-update checks against AOSPA-ON-CMF-PHONE-1/hardware_dolby, and live audio stack metadata.
 */
class AboutViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val _uiState =
        MutableStateFlow(
            AboutUiState(
                deviceInfo = DeviceAudioInfo(),
                update =
                    UpdateCheckState(
                        autoCheckEnabled = prefs.getBoolean(KEY_AUTO_CHECK, true),
                        latestCommitSha = prefs.getString(KEY_LAST_SEEN_SHA, "") ?: "",
                        latestCommitDate = prefs.getString(KEY_LAST_SEEN_DATE, "") ?: "",
                        latestCommitMessage = prefs.getString(KEY_LAST_SEEN_MSG, "") ?: "",
                    ),
                changelogEntries =
                    parseChangelogMarkdown(prefs.getString(KEY_CACHED_CHANGELOG, DEFAULT_CHANGELOG) ?: DEFAULT_CHANGELOG),
            )
        )
    val uiState: StateFlow<AboutUiState> = _uiState.asStateFlow()

    init {
        if (_uiState.value.update.autoCheckEnabled) {
            checkForUpdates()
        }
        refreshChangelog()
    }

    fun setAutoCheckEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_AUTO_CHECK, enabled).apply()
        _uiState.update { it.copy(update = it.update.copy(autoCheckEnabled = enabled)) }
    }

    fun buildDiagnosticsSummary(): String {
        val info = _uiState.value.deviceInfo
        val eqState = Eq314AudioEngine.getInstance(appContext).state.value
        val upd = _uiState.value.update
        return buildString {
            appendLine("Dolby Atmos · Equalizer 314 Diagnostics")
            appendLine("Version: ${upd.currentVersion} (${upd.buildDate})")
            appendLine("Package: ${info.packageName}")
            appendLine("Device: ${info.deviceName}")
            appendLine("OS: ${info.androidRelease} · ${info.buildId}")
            appendLine("EQ314 Status: ${eqState.engineStatus}")
            appendLine("EQ314 Mode: ${eqState.mode.name} (${eqState.activeBandResolution}-band Pre-EQ, Post-EQ=${eqState.postEqActive})")
            appendLine("Active Preset: ${eqState.activePresetName} (Slot ${eqState.activeSlot.label})")
            appendLine("Output Route: ${eqState.currentOutputRoute.label}")
            if (upd.latestCommitSha.isNotBlank()) {
                appendLine("Upstream Commit: ${upd.latestCommitSha} (${upd.latestCommitDate})")
            }
        }.trimEnd()
    }

    fun checkForUpdates() {
        if (_uiState.value.update.isChecking) return
        _uiState.update {
            it.copy(
                update =
                    it.update.copy(
                        isChecking = true,
                        isOffline = false,
                        statusMessage = "Checking calcite branch on GitHub…",
                    )
            )
        }
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val raw = httpGet(API_LATEST_DOLBY_COMMIT)
                val json = JSONObject(raw)
                val sha = json.optString("sha", "").take(7)
                val commitObj = json.optJSONObject("commit")
                val msg = commitObj?.optString("message", "")?.lineSequence()?.firstOrNull()?.trim() ?: ""
                val date = commitObj?.optJSONObject("committer")?.optString("date", "")?.take(10) ?: ""
                val htmlUrl = json.optString("html_url", REPO_DOLBY_URL)

                val knownBaseline = prefs.getString(KEY_INSTALLED_BASELINE_SHA, "") ?: ""
                if (knownBaseline.isEmpty() && sha.isNotEmpty()) {
                    prefs.edit().putString(KEY_INSTALLED_BASELINE_SHA, sha).apply()
                }
                val baseline = prefs.getString(KEY_INSTALLED_BASELINE_SHA, sha) ?: sha
                val hasUpdate = sha.isNotEmpty() && baseline.isNotEmpty() && sha != baseline

                prefs.edit()
                    .putString(KEY_LAST_SEEN_SHA, sha)
                    .putString(KEY_LAST_SEEN_DATE, date)
                    .putString(KEY_LAST_SEEN_MSG, msg)
                    .apply()

                _uiState.update {
                    it.copy(
                        update =
                            it.update.copy(
                                isChecking = false,
                                isOffline = false,
                                latestCommitSha = sha,
                                latestCommitDate = date,
                                latestCommitMessage = msg,
                                updateAvailable = hasUpdate,
                                releaseUrl = htmlUrl,
                                statusMessage =
                                    if (hasUpdate) "Update available on calcite"
                                    else "Up to date on calcite",
                            )
                    )
                }
            } catch (e: Exception) {
                Log.w(TAG, "Update check failed", e)
                _uiState.update {
                    it.copy(
                        update =
                            it.update.copy(
                                isChecking = false,
                                isOffline = true,
                                statusMessage = "Unable to reach GitHub",
                            )
                    )
                }
            }
        }
    }

    fun refreshChangelog() {
        if (_uiState.value.isLoadingChangelog) return
        _uiState.update { it.copy(isLoadingChangelog = true, changelogError = null) }
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val md = httpGet(RAW_LATEST_CHANGELOG_URL)
                val parsed = parseChangelogMarkdown(md)
                if (parsed.isNotEmpty()) {
                    prefs.edit().putString(KEY_CACHED_CHANGELOG, md).apply()
                    _uiState.update {
                        it.copy(
                            isLoadingChangelog = false,
                            changelogEntries = parsed,
                            changelogOffline = false,
                            changelogError = null,
                        )
                    }
                } else {
                    _uiState.update {
                        it.copy(
                            isLoadingChangelog = false,
                            changelogOffline = false,
                            changelogError = "No entries available",
                        )
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "Changelog fetch failed", e)
                _uiState.update {
                    it.copy(
                        isLoadingChangelog = false,
                        changelogOffline = true,
                        changelogError = "Offline · cached notes",
                    )
                }
            }
        }
    }

    private fun httpGet(urlStr: String): String {
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 8000
            readTimeout = 8000
            setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("User-Agent", "DolbyAtmos-AOSPA-Tetris/3.0")
        }
        try {
            val code = conn.responseCode
            if (code !in 200..299) {
                throw IllegalStateException("HTTP $code")
            }
            return conn.inputStream.bufferedReader().use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }

    private fun parseChangelogMarkdown(md: String): List<ChangelogEntry> {
        var currentDay = BUILD_DATE
        var currentRepo = "hardware_dolby"
        val entries = mutableListOf<ChangelogEntry>()

        val repoRegex = Regex("""^###\s+\[`([^`]+)`\]""")
        val commitRegex = Regex("""^-\s+\[`([^`]+)`\]\((https?://[^)]+)\)\s+(.+?)(?:\s+\*\([^)]+\)\*)?$""")

        for (raw in md.lineSequence()) {
            val line = raw.trim()
            if (line.startsWith("## ")) {
                currentDay = line.removePrefix("## ").trim()
                continue
            }
            repoRegex.find(line)?.let { m ->
                currentRepo = m.groupValues[1]
                continue
            }
            commitRegex.find(line)?.let { m ->
                entries.add(
                    ChangelogEntry(
                        date = currentDay,
                        repo = currentRepo,
                        sha = m.groupValues[1],
                        url = m.groupValues[2],
                        summary = m.groupValues[3].replace("\\|", "|").trim(),
                    )
                )
            }
        }
        return entries.take(40)
    }

    companion object {
        private const val TAG = "DolbyAboutVM"
        private const val PREFS_NAME = "dolby_about_prefs"
        private const val KEY_AUTO_CHECK = "auto_check_updates"
        private const val KEY_INSTALLED_BASELINE_SHA = "installed_baseline_sha"
        private const val KEY_LAST_SEEN_SHA = "last_seen_sha"
        private const val KEY_LAST_SEEN_DATE = "last_seen_date"
        private const val KEY_LAST_SEEN_MSG = "last_seen_msg"
        private const val KEY_CACHED_CHANGELOG = "cached_changelog_md"

        const val APP_VERSION = "3.0.0-calcite"
        const val APP_SHORT_VERSION = "v3.0"
        const val BUILD_DATE = "2026-12-29"
        const val MAINTAINER_NAME = "Anshuman Ahirwar"
        const val MAINTAINER_HANDLE = "@anshumanahirwar"
        const val MAINTAINER_INITIALS = "AA"
        const val MAINTAINER_GITHUB_URL = "https://github.com/anshumanahirwar"
        const val ORG_URL = "https://github.com/AOSPA-ON-CMF-PHONE-1"
        const val REPO_DOLBY_URL = "https://github.com/AOSPA-ON-CMF-PHONE-1/hardware_dolby"
        const val REPO_CHANGELOGS_URL = "https://github.com/AOSPA-ON-CMF-PHONE-1/changelogs"

        private const val API_LATEST_DOLBY_COMMIT =
            "https://api.github.com/repos/AOSPA-ON-CMF-PHONE-1/hardware_dolby/commits/calcite"
        private const val RAW_LATEST_CHANGELOG_URL =
            "https://raw.githubusercontent.com/AOSPA-ON-CMF-PHONE-1/changelogs/main/changelogs/latest.md"

        private const val DEFAULT_CHANGELOG =
            """
## 2026-12-29
### [`hardware_dolby`](https://github.com/AOSPA-ON-CMF-PHONE-1/hardware_dolby)
- [`v3.0`](https://github.com/AOSPA-ON-CMF-PHONE-1/hardware_dolby) Equalizer 314 Studio: 64-band Pre-EQ + 31-band Post-EQ, live Visualizer FFT spectrum & GR metering, AutoEQ library, Custom Target EQ Generator, A/B compare, and Per-Output auto-switching
- [`v3.0`](https://github.com/AOSPA-ON-CMF-PHONE-1/hardware_dolby) About & Updates: Redesigned Dolby Atmos identity card, live audio stack diagnostics, structured changelog, and release checker
- [`v2.0`](https://github.com/AOSPA-ON-CMF-PHONE-1/hardware_dolby) System Volume mixer, draggable floating navigation pill, and unified JSON backup/restore
            """

        val Factory: ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>, extras: CreationExtras): T {
                    val app =
                        checkNotNull(
                            extras[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY]
                        )
                    return AboutViewModel(app) as T
                }
            }
    }
}
