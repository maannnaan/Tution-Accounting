package com.batchledger.app.ui.dues

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.batchledger.app.core.Periods
import com.batchledger.app.core.Phone
import com.batchledger.app.data.local.entity.BatchEntity
import com.batchledger.app.data.prefs.SettingsRepository
import com.batchledger.app.data.repository.DueRow
import com.batchledger.app.data.repository.MessagingRepository
import com.batchledger.app.data.repository.ReminderTarget
import com.batchledger.app.data.repository.ReportRepository
import com.batchledger.app.domain.engine.MessageTemplates
import com.batchledger.app.ui.navigation.DuesRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.YearMonth
import javax.inject.Inject

data class DuesState(
    val loading: Boolean = true,
    val batches: List<BatchEntity> = emptyList(),
    val batchId: String? = null,
    val through: YearMonth = Periods.current(),
    val rows: List<DueRow> = emptyList(),
    val selected: Set<String> = emptySet(),
    val sending: Boolean = false,
) {
    val totalPaisa: Long get() = rows.sumOf { it.dueThroughPaisa }
    val selectedRows: List<DueRow> get() = rows.filter { it.row.student.id in selected }
    val selectedPaisa: Long get() = selectedRows.sumOf { it.dueThroughPaisa }
    val textable: List<DueRow> get() = rows.filter { Phone.isValid(it.row.student.guardianPhone) }
}

data class ReminderPreview(val studentName: String, val text: String, val parts: Int, val recipients: Int)

@HiltViewModel
class DuesViewModel @Inject constructor(
    savedState: SavedStateHandle,
    private val reports: ReportRepository,
    private val messaging: MessagingRepository,
    settings: SettingsRepository,
) : ViewModel() {

    private val _state = MutableStateFlow(DuesState(batchId = savedState.toRoute<DuesRoute>().batchId))
    val state: StateFlow<DuesState> = _state.asStateFlow()

    val backendConfigured: StateFlow<Boolean> = settings.settings.map { it.backendConfigured }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), true)

    private val _preview = MutableStateFlow<ReminderPreview?>(null)
    val preview: StateFlow<ReminderPreview?> = _preview.asStateFlow()

    init {
        viewModelScope.launch { _state.update { it.copy(batches = reports.allBatches()) } }
        reload()
    }

    fun reload() = viewModelScope.launch {
        val s = _state.value
        val rows = reports.dueThrough(s.batchId, s.through)
        // Pre-select everyone we can actually text; unreachable guardians stay unticked.
        val selectable = rows.filter { Phone.isValid(it.row.student.guardianPhone) }.map { it.row.student.id }.toSet()
        _state.update { it.copy(loading = false, rows = rows, selected = selectable) }
    }

    fun setBatch(id: String?) { _state.update { it.copy(batchId = id, loading = true) }; reload() }

    fun shiftMonth(delta: Long) {
        _state.update { it.copy(through = it.through.plusMonths(delta), loading = true) }
        reload()
    }

    fun toggle(studentId: String) = _state.update {
        it.copy(selected = if (studentId in it.selected) it.selected - studentId else it.selected + studentId)
    }

    fun toggleAll() = _state.update { s ->
        val all = s.textable.map { it.row.student.id }.toSet()
        s.copy(selected = if (s.selected.containsAll(all) && all.isNotEmpty()) emptySet() else all)
    }

    fun openPreview() = viewModelScope.launch {
        val s = _state.value
        val first = s.selectedRows.firstOrNull() ?: return@launch
        val text = messaging.renderReminder(first.row.student.id, first.dueThroughPaisa, s.through)
        _preview.value = ReminderPreview(first.row.student.name, text, MessageTemplates.smsParts(text), s.selectedRows.size)
    }

    fun closePreview() { _preview.value = null }

    fun send(onDone: (Int) -> Unit) {
        val s = _state.value
        val targets = s.selectedRows.map { ReminderTarget(it.row.student.id, it.dueThroughPaisa) }
        if (targets.isEmpty()) return
        _state.update { it.copy(sending = true) }
        viewModelScope.launch {
            val n = messaging.queueReminders(targets, s.through)
            _preview.value = null
            _state.update { it.copy(sending = false, selected = emptySet()) }
            onDone(n)
        }
    }

    suspend fun reminderText(row: DueRow): String =
        messaging.renderReminder(row.row.student.id, row.dueThroughPaisa, _state.value.through)
}
