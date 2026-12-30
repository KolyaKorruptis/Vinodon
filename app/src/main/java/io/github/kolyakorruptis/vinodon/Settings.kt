package io.github.kolyakorruptis.vinodon

import android.content.Context
import androidx.core.content.edit
import io.github.kolyakorruptis.vinodon.mastodon.Visibility
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class ThemeChoice(val label: String) { SYSTEM("System"), LIGHT("Light"), DARK("Dark") }

class Settings(context: Context) {
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    private val _onboardingDone = MutableStateFlow(prefs.getBoolean(KEY_ONBOARDING_DONE, false))
    val onboardingDone: StateFlow<Boolean> = _onboardingDone.asStateFlow()

    fun setOnboardingDone() {
        prefs.edit { putBoolean(KEY_ONBOARDING_DONE, true) }
        _onboardingDone.value = true
    }

    /** Whether the user has zoomed by pinching before, so the hint about it can go. */
    private val _hasPinched = MutableStateFlow(prefs.getBoolean(KEY_HAS_PINCHED, false))
    val hasPinched: StateFlow<Boolean> = _hasPinched.asStateFlow()

    fun setHasPinched() {
        if (_hasPinched.value) return
        _hasPinched.value = true
        prefs.edit { putBoolean(KEY_HAS_PINCHED, true) }
    }

    private val _maxTotalMs = MutableStateFlow(prefs.getLong(KEY_MAX_TOTAL_MS, RecordingLimit.DEFAULT_MS))

    /** Longest total recording for one video. */
    val maxTotalMs: StateFlow<Long> = _maxTotalMs.asStateFlow()

    fun setMaxTotalMs(ms: Long) {
        prefs.edit { putLong(KEY_MAX_TOTAL_MS, ms) }
        _maxTotalMs.value = ms
    }

    private val _theme = MutableStateFlow(
        ThemeChoice.entries.firstOrNull { it.name == prefs.getString(KEY_THEME, null) } ?: ThemeChoice.DARK
    )
    val theme: StateFlow<ThemeChoice> = _theme.asStateFlow()

    fun setTheme(choice: ThemeChoice) {
        prefs.edit { putString(KEY_THEME, choice.name) }
        _theme.value = choice
    }

    private val _showFilters = MutableStateFlow(prefs.getBoolean(KEY_SHOW_FILTERS, true))

    /** Whether the recording screen offers the filters. */
    val showFilters: StateFlow<Boolean> = _showFilters.asStateFlow()

    fun setShowFilters(show: Boolean) {
        prefs.edit { putBoolean(KEY_SHOW_FILTERS, show) }
        _showFilters.value = show
    }

    /** The visibility chosen for the last post, offered again next time. */
    var lastVisibility: Visibility
        get() = Visibility.entries.firstOrNull { it.name == prefs.getString(KEY_VISIBILITY, null) } ?: Visibility.PUBLIC
        set(value) = prefs.edit { putString(KEY_VISIBILITY, value.name) }

    private companion object {
        const val KEY_ONBOARDING_DONE = "onboarding_done"
        const val KEY_VISIBILITY = "last_visibility"
        const val KEY_MAX_TOTAL_MS = "max_total_ms"
        const val KEY_THEME = "theme"
        const val KEY_SHOW_FILTERS = "show_filters"
        const val KEY_HAS_PINCHED = "has_pinched"
    }
}
