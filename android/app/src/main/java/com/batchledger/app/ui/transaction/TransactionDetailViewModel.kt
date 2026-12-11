package com.batchledger.app.ui.transaction

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.batchledger.app.data.local.entity.OutboxMessageEntity
import com.batchledger.app.data.local.relation.TransactionWithStudent
import com.batchledger.app.data.prefs.AppSettings
import com.batchledger.app.data.prefs.SettingsRepository
import com.batchledger.app.data.repository.AccountingRepository
import com.batchledger.app.data.repository.MessageFactory
import com.batchledger.app.data.repository.MessagingRepository
import com.batchledger.app.export.EscPosPrinter
import com.batchledger.app.export.ReportExporter
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File
import javax.inject.Inject

data class TxDetailState(
    val item: TransactionWithStudent? = null,
    val outbox: OutboxMessageEntity? = null,
    val settings: AppSettings = AppSettings(),
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class TransactionDetailViewModel @Inject constructor(
    private val accounting: AccountingRepository,
    private val messaging: MessagingRepository,
    private val exporter: ReportExporter,
    private val printer: EscPosPrinter,
    settingsRepository: SettingsRepository,
) : ViewModel() {

    private val id = MutableStateFlow<String?>(null)

    val state: StateFlow<TxDetailState> = id.flatMapLatest { txId ->
        if (txId == null) {
            flowOf(TxDetailState())
        } else {
            combine(accounting.observeTransaction(txId), messaging.observeLatestForTransaction(txId), settingsRepository.settings) { item, out, s ->
                TxDetailState(item, out, s)
            }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), TxDetailState())

    fun load(transactionId: String) { id.value = transactionId }

    fun resend(onResult: (String) -> Unit) {
        val txId = id.value ?: return
        viewModelScope.launch {
            runCatching { messaging.resendConfirmation(txId) }
                .onSuccess { onResult("Confirmation queued") }
                .onFailure { onResult(it.message ?: "Could not queue message") }
        }
    }

    fun void(reason: String, onDone: () -> Unit) {
        val txId = id.value ?: return
        viewModelScope.launch { accounting.voidPayment(txId, reason); onDone() }
    }

    suspend fun receiptPdf(): File? = state.value.item?.let { exporter.receipt(it) }

    fun receiptText(): String {
        val s = state.value
        val item = s.item ?: return ""
        return MessageFactory.receiptText(s.settings, item.studentName, item.refCode, item.batchCode, item.tx)
    }

    fun print(onResult: (String) -> Unit) {
        val address = state.value.settings.printerAddress
        if (address.isBlank()) { onResult("Choose a printer in Settings → Thermal printer"); return }
        viewModelScope.launch {
            printer.print(address, receiptText())
                .onSuccess { onResult("Sent to printer") }
                .onFailure { onResult("Print failed: ${it.message}") }
        }
    }
}
