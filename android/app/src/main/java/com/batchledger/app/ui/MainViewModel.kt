package com.batchledger.app.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.batchledger.app.data.prefs.AppSettings
import com.batchledger.app.data.prefs.SettingsRepository
import com.batchledger.app.data.repository.AccountingRepository
import com.batchledger.app.data.repository.SmsRepository
import com.batchledger.app.sms.SmsInboxScanner
import com.batchledger.app.work.WorkScheduler
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class MainViewModel @Inject constructor(
    private val settingsRepository: SettingsRepository,
    sms: SmsRepository,
    private val accounting: AccountingRepository,
    private val scanner: SmsInboxScanner,
    private val scheduler: WorkScheduler,
) : ViewModel() {

    /** null until DataStore has loaded, so the first frame never flashes onboarding. */
    val settings: StateFlow<AppSettings?> = settingsRepository.settings
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val needsReviewCount: StateFlow<Int> = sms.observeNeedsReviewCount()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)

    init {
        // Cold start housekeeping: new month's fees, missed SMS, stuck confirmations, sync.
        viewModelScope.launch {
            accounting.accrueAll()
            runCatching { scanner.scanRecent(days = 3) }
            scheduler.dispatchOutbox()
            scheduler.requestSync(delaySeconds = 2)
        }
    }

    fun finishOnboarding() {
        viewModelScope.launch {
            settingsRepository.setOnboardingDone(true)
            runCatching { scanner.scanRecent(days = 30) }
        }
    }
}
