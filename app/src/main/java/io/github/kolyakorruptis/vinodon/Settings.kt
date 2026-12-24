package io.github.kolyakorruptis.vinodon

import android.content.Context
import androidx.core.content.edit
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

    private companion object {
        const val KEY_ONBOARDING_DONE = "onboarding_done"
    }
}
