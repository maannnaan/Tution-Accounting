package com.batchledger.app.ui.collect

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.batchledger.app.core.Money
import com.batchledger.app.data.local.entity.TransactionEntity
import com.batchledger.app.data.local.relation.StudentBalanceRow
import com.batchledger.app.data.repository.AccountingRepository
import com.batchledger.app.data.repository.DuplicateTransactionException
import com.batchledger.app.data.repository.PaymentRequest
import com.batchledger.app.data.repository.StudentRepository
import com.batchledger.app.domain.engine.PaymentPreview
import com.batchledger.app.domain.model.PaymentChannel
import com.batchledger.app.domain.model.Verification
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class CollectUiState(
    val loading: Boolean = true,
    val student: StudentBalanceRow? = null,
    val amountText: String = "",
    val channel: PaymentChannel = PaymentChannel.CASH,
    val trxId: String = "",
    val note: String = "",
    val preview: PaymentPreview? = null,
    val saving: Boolean = false,
    val error: String? = null,
) {
    val amountPaisa: Long get() = Money.parseTaka(amountText) ?: 0
    val duePaisa: Long get() = student?.balancePaisa?.coerceAtLeast(0) ?: 0
    val monthlyNetPaisa: Long
        get() = student?.let { (it.batchFeePaisa - it.student.customDiscountPaisa).coerceAtLeast(0) } ?: 0
    val canSubmit: Boolean get() = !saving && student != null && amountPaisa > 0
}

/** Backs the 2-tap cash collection sheet: amount is pre-filled with the due, one tap confirms. */
@HiltViewModel
class CollectViewModel @Inject constructor(
    private val students: StudentRepository,
    private val accounting: AccountingRepository,
) : ViewModel() {

    private val _state = MutableStateFlow(CollectUiState())
    val state: StateFlow<CollectUiState> = _state.asStateFlow()
    private var previewJob: Job? = null

    fun load(studentId: String, presetAmountPaisa: Long?) {
        _state.value = CollectUiState(loading = true)
        viewModelScope.launch {
            accounting.accrueStudent(studentId)
            val row = students.getBalance(studentId)
            if (row == null) {
                _state.update { it.copy(loading = false, error = "Student not found") }
                return@launch
            }
            val monthly = (row.batchFeePaisa - row.student.customDiscountPaisa).coerceAtLeast(0)
            val default = presetAmountPaisa?.takeIf { it > 0 }
                ?: row.balancePaisa.takeIf { it > 0 }
                ?: monthly
            _state.value = CollectUiState(loading = false, student = row, amountText = Money.editable(default))
            refreshPreview()
        }
    }

    fun setAmount(text: String) {
        val clean = text.filter { it.isDigit() || it == '.' }.let { s ->
            val dot = s.indexOf('.')
            if (dot < 0) s.take(9) else s.substring(0, dot).take(9) + "." + s.substring(dot + 1).replace(".", "").take(2)
        }
        _state.update { it.copy(amountText = clean, error = null) }
        refreshPreview()
    }

    fun setAmountPaisa(paisa: Long) = setAmount(Money.editable(paisa))
    fun setChannel(c: PaymentChannel) = _state.update { it.copy(channel = c, error = null) }
    fun setTrxId(t: String) = _state.update { it.copy(trxId = t.uppercase().filter { c -> c.isLetterOrDigit() }.take(20)) }
    fun setNote(n: String) = _state.update { it.copy(note = n.take(200)) }

    private fun refreshPreview() {
        previewJob?.cancel()
        val s = _state.value
        val student = s.student ?: return
        previewJob = viewModelScope.launch {
            delay(120)
            val amount = _state.value.amountPaisa
            val p = if (amount > 0) accounting.previewPayment(student.student.id, amount) else null
            _state.update { it.copy(preview = p) }
        }
    }

    fun submit(onDone: (TransactionEntity) -> Unit) {
        val s = _state.value
        val student = s.student ?: return
        if (!s.canSubmit) return
        _state.update { it.copy(saving = true, error = null) }
        viewModelScope.launch {
            try {
                val tx = accounting.recordPayment(
                    PaymentRequest(
                        studentId = student.student.id,
                        amountPaisa = s.amountPaisa,
                        channel = s.channel,
                        verification = Verification.MANUAL_ENTRY,
                        trxId = s.trxId.takeIf { s.channel != PaymentChannel.CASH && it.isNotBlank() },
                        note = s.note,
                    ),
                )
                _state.update { it.copy(saving = false) }
                onDone(tx)
            } catch (e: DuplicateTransactionException) {
                _state.update { it.copy(saving = false, error = "This TrxID is already recorded. Check the student's history.") }
            } catch (e: Exception) {
                _state.update { it.copy(saving = false, error = e.message ?: "Could not save") }
            }
        }
    }
}
