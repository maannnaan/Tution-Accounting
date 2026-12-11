package com.batchledger.app.ui.student

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.batchledger.app.core.Money
import com.batchledger.app.core.Periods
import com.batchledger.app.data.local.entity.BatchEntity
import com.batchledger.app.data.repository.BatchRepository
import com.batchledger.app.data.repository.StudentForm
import com.batchledger.app.data.repository.StudentRepository
import com.batchledger.app.domain.sms.RefCodes
import com.batchledger.app.ui.navigation.StudentEditRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate
import javax.inject.Inject

data class StudentEditState(
    val loading: Boolean = true,
    val isNew: Boolean = true,
    val batches: List<BatchEntity> = emptyList(),
    val batchId: String = "",
    val name: String = "",
    val rollText: String = "",
    val suggestedRoll: Int = 1,
    val guardianName: String = "",
    val guardianPhone: String = "",
    val studentPhone: String = "",
    val admissionDate: LocalDate = Periods.today(),
    val discountText: String = "",
    val notes: String = "",
    val saving: Boolean = false,
    val error: String? = null,
) {
    val batch: BatchEntity? get() = batches.firstOrNull { it.id == batchId }
    val roll: Int get() = rollText.toIntOrNull() ?: suggestedRoll
    val refPreview: String get() = batch?.let { RefCodes.build(it.batchCode, roll) } ?: "—"
}

@HiltViewModel
class StudentEditViewModel @Inject constructor(
    savedState: SavedStateHandle,
    private val students: StudentRepository,
    private val batches: BatchRepository,
) : ViewModel() {

    private val route = savedState.toRoute<StudentEditRoute>()
    private val _state = MutableStateFlow(StudentEditState())
    val state: StateFlow<StudentEditState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            val all = batches.observeAll().first().filterNot { it.archived }
            val existing = route.studentId?.let { students.get(it) }
            if (existing != null) {
                _state.value = StudentEditState(
                    loading = false, isNew = false, batches = all, batchId = existing.batchId, name = existing.name,
                    rollText = existing.rollNumber.toString(), suggestedRoll = existing.rollNumber, guardianName = existing.guardianName,
                    guardianPhone = existing.guardianPhone, studentPhone = existing.studentPhone.orEmpty(), admissionDate = existing.admissionDate,
                    discountText = Money.editable(existing.customDiscountPaisa), notes = existing.notes,
                )
            } else {
                val batchId = route.batchId ?: all.firstOrNull()?.id.orEmpty()
                _state.value = StudentEditState(
                    loading = false, batches = all, batchId = batchId,
                    suggestedRoll = if (batchId.isNotEmpty()) students.nextRoll(batchId) else 1,
                )
            }
        }
    }

    fun update(t: (StudentEditState) -> StudentEditState) = _state.update { t(it).copy(error = null) }

    fun setBatch(id: String) {
        _state.update { it.copy(batchId = id, error = null) }
        viewModelScope.launch {
            val next = students.nextRoll(id)
            _state.update { s -> s.copy(suggestedRoll = next, rollText = if (s.isNew) "" else s.rollText) }
        }
    }

    fun save(onSaved: (id: String, isNew: Boolean) -> Unit) {
        val s = _state.value
        _state.update { it.copy(saving = true) }
        viewModelScope.launch {
            runCatching {
                students.save(
                    StudentForm(
                        id = route.studentId, batchId = s.batchId, name = s.name, rollNumber = s.rollText.toIntOrNull(),
                        guardianName = s.guardianName, guardianPhone = s.guardianPhone, studentPhone = s.studentPhone,
                        admissionDate = s.admissionDate, customDiscountPaisa = Money.parseTaka(s.discountText) ?: 0, notes = s.notes,
                    ),
                )
            }.onSuccess { id -> onSaved(id, s.isNew) }
                .onFailure { e -> _state.update { it.copy(saving = false, error = e.message) } }
        }
    }
}
