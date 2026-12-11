package com.batchledger.app.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.batchledger.app.core.Phone
import com.batchledger.app.data.prefs.AppSettings
import com.batchledger.app.data.prefs.SettingsRepository
import com.batchledger.app.data.prefs.ThemeMode
import com.batchledger.app.data.remote.BackendNotConfiguredException
import com.batchledger.app.data.repository.MessagingRepository
import com.batchledger.app.data.repository.SyncRepository
import com.batchledger.app.export.EscPosPrinter
import com.batchledger.app.export.PrinterDevice
import com.batchledger.app.sms.SmsInboxScanner
import com.batchledger.app.work.WorkScheduler
import com.batchledger.app.BuildConfig
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import retrofit2.HttpException
import java.io.IOException
import javax.inject.Inject

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val settingsRepository: SettingsRepository,
    private val messaging: MessagingRepository,
    private val syncRepository: SyncRepository,
    private val scanner: SmsInboxScanner,
    private val printer: EscPosPrinter,
    private val scheduler: WorkScheduler,
) : ViewModel() {

    val settings: StateFlow<AppSettings?> = settingsRepository.settings.stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val failedCount: StateFlow<Int> = messaging.observeFailedCount().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)

    private val _busy = MutableStateFlow<String?>(null)
    /** Label of the long-running action in progress (sync, scan, print), for a progress bar. */
    val busy: StateFlow<String?> = _busy.asStateFlow()

    private fun launchBusy(label: String, onResult: (String) -> Unit, block: suspend () -> String) {
        if (_busy.value != null) return
        _busy.value = label
        viewModelScope.launch {
            val msg = try { block() } catch (e: Exception) { e.message ?: "Something went wrong" }
            _busy.value = null
            onResult(msg)
        }
    }

    fun saveProfile(name: String, phone: String, address: String, bkash: String, nagad: String, onResult: (String) -> Unit) {
        for ((label, v) in listOf("bKash" to bkash, "Nagad" to nagad, "Contact" to phone)) {
            if (v.isNotBlank() && !Phone.isValid(v)) { onResult("$label number must be 11 digits starting 01"); return }
        }
        viewModelScope.launch {
            settingsRepository.updateProfile(
                name.ifBlank { "My Coaching Center" }, Phone.normalize(phone) ?: "", address,
                Phone.normalize(bkash) ?: "", Phone.normalize(nagad) ?: "",
            )
            onResult("Profile saved")
        }
    }

    fun saveTemplates(confirmation: String, reminder: String, instructions: String, onResult: (String) -> Unit) = viewModelScope.launch {
        settingsRepository.updateTemplates(confirmation, reminder, instructions)
        onResult("Templates saved")
    }

    fun setAutoConfirm(on: Boolean) = viewModelScope.launch { settingsRepository.setAutoConfirm(on) }
    fun setAcademicStart(month: Int) = viewModelScope.launch { settingsRepository.setAcademicStart(month) }
    fun setTheme(mode: ThemeMode) = viewModelScope.launch { settingsRepository.setThemeMode(mode) }
    fun setPrinter(address: String) = viewModelScope.launch { settingsRepository.setPrinterAddress(address) }

    fun saveBackend(url: String, key: String, onResult: (String) -> Unit) {
        val u = url.trim()
        if (u.isNotEmpty() && !u.startsWith("https://")) { onResult("Server address must start with https://"); return }
        viewModelScope.launch {
            settingsRepository.updateBackend(u, key)
            onResult("Server saved")
            syncNow(onResult)
        }
    }

    fun syncNow(onResult: (String) -> Unit) = launchBusy("Syncing…", onResult) {
        try {
            val r = syncRepository.sync()
            messaging.dispatchPending()
            buildString {
                append("Synced: ${r.pushed} sent, ${r.pulled} received")
                if (r.warnings.isNotEmpty()) append(" · ${r.warnings.size} conflict(s) resolved")
            }
        } catch (e: BackendNotConfiguredException) {
            "Add the server address and API key first"
        } catch (e: HttpException) {
            if (e.code() == 401 || e.code() == 403) "Server rejected the API key" else "Server error ${e.code()}"
        } catch (e: IOException) {
            "No internet — will sync automatically when online"
        }
    }

    fun retryFailed(onResult: (String) -> Unit) = viewModelScope.launch {
        val n = messaging.retryAllFailed()
        onResult(if (n == 0) "No failed messages" else "Retrying $n message(s)")
    }

    fun scanInbox(days: Int, onResult: (String) -> Unit) = launchBusy("Scanning inbox…", onResult) {
        if (!scanner.hasPermission()) return@launchBusy "Allow SMS access first"
        val r = scanner.scanRecent(days)
        "Scanned ${r.scanned} SMS: ${r.credited} credited, ${r.queued} need review, ${r.duplicates} already recorded"
    }

    fun printerPermissionGranted(): Boolean = printer.hasPermission()
    fun pairedPrinters(): List<PrinterDevice> = printer.pairedPrinters()

    fun testPrint(address: String, onResult: (String) -> Unit) = launchBusy("Printing…", onResult) {
        val name = settings.value?.centerName.orEmpty()
        printer.print(address, "$name\nPrinter test\n৳1,000 = Tk 1,000\n--------------------------------\nIf you can read this, receipts will print.")
            .fold({ "Test page sent" }, { "Print failed: ${it.message}" })
    }

    /**
     * Debug builds only: feeds a payment SMS through the real worker pipeline as if it came from
     * the official sender, because emulators cannot send from alphanumeric IDs like "bKash".
     */
    fun simulateSms(sender: String, body: String) {
        if (!BuildConfig.DEBUG) return
        scheduler.processSms(sender, body, System.currentTimeMillis())
    }
}
