package com.batchledger.app.ui.sms

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.batchledger.app.core.Money
import com.batchledger.app.data.local.entity.SmsMessageEntity
import com.batchledger.app.data.local.relation.StudentBalanceRow
import com.batchledger.app.data.repository.DuplicateTransactionException
import com.batchledger.app.data.repository.SmsOutcome
import com.batchledger.app.data.repository.SmsRepository
import com.batchledger.app.data.repository.StudentRepository
import com.batchledger.app.domain.sms.MatchSuggestion
import com.batchledger.app.sms.ScanReport
import com.batchledger.app.sms.SmsInboxScanner
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class ReviewItem(val sms: SmsMessageEntity, val suggestions: List<MatchSuggestion>)

@OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
@HiltViewModel
class SmsInboxViewModel @Inject constructor(
    private val sms: SmsRepository,
    private val students: StudentRepository,
    private val scanner: SmsInboxScanner,
) : ViewModel() {

    /** null while loading → skeleton. Suggestions are recomputed whenever the queue changes. */
    val review: StateFlow<List<ReviewItem>?> = sms.observeNeedsReview()
        .mapLatest { list -> list.map { ReviewItem(it, sms.suggestionsFor(it)) } }
        .map<List<ReviewItem>, List<ReviewItem>?> { it }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val all: StateFlow<List<SmsMessageEntity>> = sms.observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val scanning = MutableStateFlow(false)

    val searchQuery = MutableStateFlow("")
    val searchResults: StateFlow<List<StudentBalanceRow>> = searchQuery.debounce(120).flatMapLatest { q ->
        if (q.isBlank()) flowOf(emptyList()) else students.search(q)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun assign(smsId: String, studentId: String, amountOverride: Long?, onResult: (ok: Boolean, message: String) -> Unit) {
        viewModelScope.launch {
            try {
                val tx = sms.assign(smsId, studentId, amountOverride)
                val name = students.get(studentId)?.name.orEmpty()
                onResult(true, "${Money.format(tx.amountPaisa)} credited to $name · ${tx.receiptNo}")
            } catch (e: DuplicateTransactionException) {
                onResult(false, "This TrxID is already credited")
            } catch (e: Exception) {
                onResult(false, e.message ?: "Could not assign")
            }
        }
    }

    fun undo(smsId: String) = viewModelScope.launch { sms.undoAssign(smsId) }
    fun dismiss(smsId: String) = viewModelScope.launch { sms.dismiss(smsId, "Not a fee payment") }
    fun restore(smsId: String) = viewModelScope.launch { sms.restore(smsId) }

    fun scan(days: Int, onDone: (ScanReport) -> Unit) {
        if (scanning.value) return
        scanning.value = true
        viewModelScope.launch {
            val r = runCatching { scanner.scanRecent(days) }.getOrDefault(ScanReport(0, 0, 0, 0))
            scanning.value = false
            onDone(r)
        }
    }

    fun paste(text: String, onDone: (String) -> Unit) {
        viewModelScope.launch {
            val outcome = sms.processIncoming(sender = "", body = text.trim(), receivedAt = System.currentTimeMillis(), trusted = false)
            onDone(
                when (outcome) {
                    is SmsOutcome.Quarantined -> "Added to review: ${Money.format(outcome.amountPaisa)}. Confirm the student to credit it."
                    is SmsOutcome.NeedsReview -> "Added to review: ${outcome.reason}"
                    SmsOutcome.Duplicate -> "Already recorded (same TrxID)"
                    is SmsOutcome.Ignored -> "Not a payment received: ${outcome.reason}"
                    is SmsOutcome.AutoVerified -> "Credited"
                },
            )
        }
    }
}
