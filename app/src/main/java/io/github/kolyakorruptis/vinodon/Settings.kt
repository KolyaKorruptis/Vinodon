package io.github.kolyakorruptis.vinodon

import android.content.Context
import androidx.core.content.edit
import io.github.kolyakorruptis.vinodon.mastodon.Visibility
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class Settings(context: Context) {
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    private val _onboardingDone = MutableStateFlow(prefs.getBoolean(KEY_ONBOARDING_DONE, false))
    val onboardingDone: StateFlow<Boolean> = _onboardingDone.asStateFlow()

    fun setOnboardingDone() {
        prefs.edit { putBoolean(KEY_ONBOARDING_DONE, true) }
        _onboardingDone.value = true
    }

    /** The visibility chosen for the last post, offered again next time. */
    var lastVisibility: Visibility
        get() = Visibility.entries.firstOrNull { it.name == prefs.getString(KEY_VISIBILITY, null) } ?: Visibility.PUBLIC
        set(value) = prefs.edit { putString(KEY_VISIBILITY, value.name) }

    private companion object {
        const val KEY_ONBOARDING_DONE = "onboarding_done"
        const val KEY_VISIBILITY = "last_visibility"
    }
}
