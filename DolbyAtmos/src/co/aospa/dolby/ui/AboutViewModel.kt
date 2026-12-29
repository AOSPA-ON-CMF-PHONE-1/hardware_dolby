/*
 * Copyright (C) 2026 Paranoid Android
 *
 * SPDX-License-Identifier: Apache-2.0
 */

package co.aospa.dolby.ui

import android.app.Application
import android.content.Context
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.CreationExtras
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
    val statusMessage: String = "Tap Check Now to verify latest updates",
    val releaseUrl: String = AboutViewModel.REPO_DOLBY_URL,
)

data class AboutUiState(
    val update: UpdateCheckState = UpdateCheckState(),
    val isLoadingChangelog: Boolean = false,
    val changelogEntries: List<ChangelogEntry> = emptyList(),
    val changelogError: String? = null,
)

/**
 * Handles live organization changelog fetching from AOSPA-ON-CMF-PHONE-1/changelogs and GitHub
 * auto-update checks against AOSPA-ON-CMF-PHONE-1/hardware_dolby.
 */
class AboutViewModel(application: Application) : AndroidViewModel(application) {

    private val prefs = application.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val _uiState =
        MutableStateFlow(
            AboutUiState(
                update =
                    UpdateCheckState(
                        autoCheckEnabled = prefs.getBoolean(KEY_AUTO_CHECK, true),
                        latestCommitSha = prefs.getString(KEY_LAST_SEEN_SHA, "") ?: "",
                        latestCommitDate = prefs.getString(KEY_LAST_SEEN_DATE, "") ?: "",
                        latestCommitMessage = prefs.getString(KEY_LAST_SEEN_MSG, "") ?: "",
                    ),
                changelogEntries = parseChangelogMarkdown(prefs.getString(KEY_CACHED_CHANGELOG, DEFAULT_CHANGELOG) ?: DEFAULT_CHANGELOG),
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

    fun checkForUpdates() {
        if (_uiState.value.update.isChecking) return
        _uiState.update {
            it.copy(
                update =
                    it.update.copy(
                        isChecking = true,
                        statusMessage = "Checking AOSPA-ON-CMF-PHONE-1 on GitHub…",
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
                                latestCommitSha = sha,
                                latestCommitDate = date,
                                latestCommitMessage = msg,
                                updateAvailable = hasUpdate,
                                releaseUrl = htmlUrl,
                                statusMessage =
                                    if (hasUpdate) "New commit $sha available ($date)"
                                    else "Up to date with calcite ($sha · $date)",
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
                                statusMessage = "Offline or GitHub unreachable (${e.javaClass.simpleName})",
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
                            changelogError = null,
                        )
                    }
                } else {
                    _uiState.update {
                        it.copy(
                            isLoadingChangelog = false,
                            changelogError = "No entries in remote changelog",
                        )
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "Changelog fetch failed", e)
                _uiState.update {
                    it.copy(
                        isLoadingChangelog = false,
                        changelogError = "Showing cached changelog (offline)",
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
            setRequestProperty("User-Agent", "DolbyAtmos-AOSPA-Tetris/2.0")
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
        var currentRepo = "AOSPA-ON-CMF-PHONE-1"
        val entries = mutableListOf<ChangelogEntry>()

        val repoRegex = Regex("""^###\s+\[`([^`]+)`\]""")
        val commitRegex = Regex("""^-\s+\[`([0-9a-fA-F]{6,12})`\]\((https?://[^)]+)\)\s+(.+?)(?:\s+\*\([^)]+\)\*)?$""")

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

        const val APP_VERSION = "2.0.0-calcite"
        const val BUILD_DATE = "2026-12-29"
        const val MAINTAINER_NAME = "Anshuman Ahirwar"
        const val MAINTAINER_HANDLE = "@anshumanahirwar"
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
- [`2000001`](https://github.com/AOSPA-ON-CMF-PHONE-1/hardware_dolby) DolbyAtmos: Integrate Equalizer 314 Studio DSP (PEQ, 31-band GEQ, MBC, Limiter, Reverb, APO) *(Anshuman Ahirwar)*
- [`2000002`](https://github.com/AOSPA-ON-CMF-PHONE-1/hardware_dolby) DolbyAtmos: Expand Volume controls with output telemetry, presets, boost, balance & all streams *(Anshuman Ahirwar)*
- [`2000003`](https://github.com/AOSPA-ON-CMF-PHONE-1/hardware_dolby) DolbyAtmos: Add full UI customization, draggable navigation pill, About, Changelog & Auto-Update *(Anshuman Ahirwar)*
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
