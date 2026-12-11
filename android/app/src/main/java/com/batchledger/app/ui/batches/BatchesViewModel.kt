package com.batchledger.app.ui.batches

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.batchledger.app.core.Money
import com.batchledger.app.core.Periods
import com.batchledger.app.data.local.entity.BatchEntity
import com.batchledger.app.data.local.relation.BatchSummaryRow
import com.batchledger.app.data.repository.BatchForm
import com.batchledger.app.data.repository.BatchRepository
import com.batchledger.app.domain.model.FeeModel
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.DayOfWeek
import java.time.LocalTime
import java.time.YearMonth
import javax.inject.Inject

/** Editable state of the batch form; money kept as text while typing. */
data class BatchFormState(
    val id: String? = null,
    val code: String = "",
    val name: String = "",
    val subject: String = "",
    val classLevel: String = "",
    val days: Set<DayOfWeek> = emptySet(),
    val start: LocalTime? = null,
    val end: LocalTime? = null,
    val feeModel: FeeModel = FeeModel.MONTHLY,
    val feeText: String = "",
    val sessionStart: YearMonth = Periods.current(),
    val codeLocked: Boolean = false,
    val saving: Boolean = false,
    val error: String? = null,
)

/** Shared by the Batches list and the roster screen (edit batch). */
@HiltViewModel
class BatchesViewModel @Inject constructor(
    private val repo: BatchRepository,
) : ViewModel() {

    val batches: StateFlow<List<BatchSummaryRow>?> = repo.observeSummaries()
        .map<List<BatchSummaryRow>, List<BatchSummaryRow>?> { it }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val _form = MutableStateFlow<BatchFormState?>(null)
    val form: StateFlow<BatchFormState?> = _form.asStateFlow()

    fun newBatch() { _form.value = BatchFormState() }

    fun edit(batch: BatchEntity) {
        viewModelScope.launch {
            _form.value = BatchFormState(
                id = batch.id, code = batch.batchCode, name = batch.name, subject = batch.subject, classLevel = batch.classLevel,
                days = batch.scheduleDays, start = batch.startTime, end = batch.endTime, feeModel = batch.feeModel,
                feeText = Money.editable(batch.defaultFeePaisa),
                sessionStart = runCatching { Periods.parse(batch.sessionStart) }.getOrDefault(Periods.current()),
                codeLocked = repo.hasStudents(batch.id),
            )
        }
    }

    fun editById(id: String) {
        viewModelScope.launch { repo.get(id)?.let { edit(it) } }
    }

    fun update(transform: (BatchFormState) -> BatchFormState) = _form.update { it?.let(transform)?.copy(error = null) }
    fun dismiss() { _form.value = null }

    fun save(onSaved: (String) -> Unit) {
        val f = _form.value ?: return
        _form.update { it?.copy(saving = true) }
        viewModelScope.launch {
            runCatching {
                repo.save(
                    BatchForm(
                        id = f.id, batchCode = f.code, name = f.name, subject = f.subject, classLevel = f.classLevel,
                        days = f.days, startTime = f.start, endTime = f.end, feeModel = f.feeModel,
                        defaultFeePaisa = Money.parseTaka(f.feeText) ?: 0, sessionStart = f.sessionStart,
                    ),
                )
            }.onSuccess { id ->
                _form.value = null
                onSaved(id)
            }.onFailure { e ->
                _form.update { it?.copy(saving = false, error = e.message) }
            }
        }
    }

    fun setArchived(id: String, archived: Boolean) = viewModelScope.launch { repo.setArchived(id, archived) }

    fun delete(id: String, onError: (String) -> Unit) = viewModelScope.launch {
        runCatching { repo.delete(id) }.onFailure { onError(it.message ?: "Could not delete") }
    }
}
