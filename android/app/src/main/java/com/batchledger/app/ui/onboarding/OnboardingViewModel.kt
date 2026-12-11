package com.batchledger.app.ui.onboarding

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.batchledger.app.core.Phone
import com.batchledger.app.data.prefs.SettingsRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class OnboardingProfile(
    val centerName: String = "",
    val bkash: String = "",
    val nagad: String = "",
    val error: String? = null,
)

@HiltViewModel
class OnboardingViewModel @Inject constructor(
    private val settings: SettingsRepository,
) : ViewModel() {

    private val _profile = MutableStateFlow(OnboardingProfile())
    val profile: StateFlow<OnboardingProfile> = _profile.asStateFlow()

    init {
        viewModelScope.launch {
            val s = settings.current()
            _profile.value = OnboardingProfile(s.centerName.takeUnless { it == "My Coaching Center" }.orEmpty(), s.bkashNumber, s.nagadNumber)
        }
    }

    fun update(t: (OnboardingProfile) -> OnboardingProfile) = _profile.update { t(it).copy(error = null) }

    /** Validates and stores the profile; returns false (with an error shown) if a number is malformed. */
    fun saveProfile(onOk: () -> Unit) {
        val p = _profile.value
        val bad = listOf("bKash" to p.bkash, "Nagad" to p.nagad).firstOrNull { (_, v) -> v.isNotBlank() && !Phone.isValid(v) }
        if (bad != null) { _profile.update { it.copy(error = "${bad.first} number must be 11 digits starting 01") }; return }
        viewModelScope.launch {
            val s = settings.current()
            settings.updateProfile(
                p.centerName.ifBlank { "My Coaching Center" }, s.centerPhone, s.centerAddress,
                Phone.normalize(p.bkash) ?: "", Phone.normalize(p.nagad) ?: "",
            )
            onOk()
        }
    }
}
