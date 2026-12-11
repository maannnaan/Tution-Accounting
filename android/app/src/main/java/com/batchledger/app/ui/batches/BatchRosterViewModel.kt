package com.batchledger.app.ui.batches

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.batchledger.app.core.Periods
import com.batchledger.app.data.local.entity.BatchEntity
import com.batchledger.app.data.prefs.SettingsRepository
import com.batchledger.app.data.repository.AccountingRepository
import com.batchledger.app.data.repository.BatchRepository
import com.batchledger.app.data.repository.ImportResult
import com.batchledger.app.data.repository.ReportRepository
import com.batchledger.app.data.repository.RosterItem
import com.batchledger.app.data.repository.StudentRepository
import com.batchledger.app.domain.model.DueStatus
import com.batchledger.app.export.ReportExporter
import com.batchledger.app.ui.navigation.BatchRosterRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File
import javax.inject.Inject

enum class RosterFilter(val label: String) { ALL("All"), PAID("Paid"), DUE("Due"), PARTIAL("Partial") }

enum class ExportKind(val label: String, val mime: String) {
    XLSX("Excel (.xlsx)", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"),
    CSV("CSV", "text/csv"),
    PDF("PDF", "application/pdf"),
}

data class RosterState(
    val loading: Boolean = true,
    val batch: BatchEntity? = null,
    val all: List<RosterItem> = emptyList(),
    val visible: List<RosterItem> = emptyList(),
    val filter: RosterFilter = RosterFilter.ALL,
    val query: String = "",
) {
    fun count(f: RosterFilter) = all.count { matches(it, f) }
    val collectedPaisa: Long get() = all.sumOf { it.row.paidPaisa }
    val duePaisa: Long get() = all.sumOf { it.row.balancePaisa.coerceAtLeast(0) }

    companion object {
        fun matches(item: RosterItem, f: RosterFilter) = when (f) {
            RosterFilter.ALL -> true
            RosterFilter.PAID -> item.status == DueStatus.PAID || item.status == DueStatus.ADVANCE
            RosterFilter.DUE -> item.status == DueStatus.DUE
            RosterFilter.PARTIAL -> item.status == DueStatus.PARTIAL
        }
    }
}

@HiltViewModel
class BatchRosterViewModel @Inject constructor(
    savedState: SavedStateHandle,
    private val students: StudentRepository,
    private val batches: BatchRepository,
    private val accounting: AccountingRepository,
    private val reports: ReportRepository,
    private val exporter: ReportExporter,
    private val settings: SettingsRepository,
) : ViewModel() {

    val batchId: String = savedState.toRoute<BatchRosterRoute>().batchId
    private val filter = MutableStateFlow(RosterFilter.ALL)
    private val query = MutableStateFlow("")

    val state: StateFlow<RosterState> = combine(batches.observe(batchId), students.observeRoster(batchId), filter, query) { b, items, f, q ->
        val needle = q.trim().lowercase()
        val visible = items.filter { RosterState.matches(it, f) }.filter {
            needle.isEmpty() || it.row.student.name.lowercase().contains(needle) ||
                it.row.student.refCode.lowercase().contains(needle) || it.row.student.rollNumber.toString() == needle ||
                it.row.student.guardianPhone.contains(needle)
        }
        RosterState(loading = false, batch = b, all = items, visible = visible, filter = f, query = q)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), RosterState())

    init {
        viewModelScope.launch { accounting.accrueAll() }
    }

    fun setFilter(f: RosterFilter) { filter.value = f }
    fun setQuery(q: String) { query.value = q }

    fun logClass(delta: Int, onDone: (Int) -> Unit) = viewModelScope.launch {
        onDone(accounting.logClass(batchId, Periods.today(), delta))
    }

    fun importCsv(text: String, onDone: (ImportResult) -> Unit) = viewModelScope.launch {
        onDone(students.importCsv(batchId, text))
    }

    suspend fun export(kind: ExportKind): File? {
        val start = settings.current().academicYearStartMonth
        val months = Periods.academicYear(Periods.current(), start)
        val sheet = reports.batchSheet(batchId, months) ?: return null
        return when (kind) {
            ExportKind.XLSX -> exporter.batchXlsx(sheet)
            ExportKind.CSV -> exporter.batchCsv(sheet)
            ExportKind.PDF -> exporter.batchPdf(sheet)
        }
    }
}
