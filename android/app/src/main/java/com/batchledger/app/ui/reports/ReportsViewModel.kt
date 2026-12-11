package com.batchledger.app.ui.reports

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.batchledger.app.core.Periods
import com.batchledger.app.data.local.entity.BatchEntity
import com.batchledger.app.data.prefs.SettingsRepository
import com.batchledger.app.data.repository.PnlReport
import com.batchledger.app.data.repository.ReportRepository
import com.batchledger.app.export.ReportExporter
import com.batchledger.app.ui.batches.ExportKind
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import java.time.YearMonth
import javax.inject.Inject

data class ReportsState(
    val month: YearMonth = Periods.current(),
    val report: PnlReport? = null,
    val batches: List<BatchEntity> = emptyList(),
    val busy: Boolean = false,
)

@HiltViewModel
class ReportsViewModel @Inject constructor(
    private val reports: ReportRepository,
    private val exporter: ReportExporter,
    private val settings: SettingsRepository,
) : ViewModel() {

    private val _state = MutableStateFlow(ReportsState())
    val state: StateFlow<ReportsState> = _state.asStateFlow()

    init {
        viewModelScope.launch { _state.update { it.copy(batches = reports.allBatches()) } }
        load()
    }

    private fun load() = viewModelScope.launch {
        val m = _state.value.month
        val r = reports.profitAndLoss(m)
        if (_state.value.month == m) _state.update { it.copy(report = r) }
    }

    fun shiftMonth(delta: Long) {
        _state.update { it.copy(month = it.month.plusMonths(delta), report = null) }
        load()
    }

    /** Runs an export off the main thread; null + message on failure. */
    private fun export(block: suspend () -> File?, onResult: (File?, String?) -> Unit) {
        if (_state.value.busy) return
        _state.update { it.copy(busy = true) }
        viewModelScope.launch {
            val result = runCatching { block() }
            _state.update { it.copy(busy = false) }
            onResult(result.getOrNull(), result.exceptionOrNull()?.message ?: if (result.getOrNull() == null) "Nothing to export" else null)
        }
    }

    fun pnl(kind: ExportKind, onResult: (File?, String?) -> Unit) = export({
        val r = _state.value.report ?: reports.profitAndLoss(_state.value.month)
        when (kind) {
            ExportKind.PDF -> exporter.pnlPdf(r)
            else -> exporter.pnlXlsx(r)
        }
    }, onResult)

    fun batch(batchId: String, kind: ExportKind, onResult: (File?, String?) -> Unit) = export({
        val months = Periods.academicYear(_state.value.month, settings.current().academicYearStartMonth)
        reports.batchSheet(batchId, months)?.let { sheet ->
            when (kind) {
                ExportKind.XLSX -> exporter.batchXlsx(sheet)
                ExportKind.CSV -> exporter.batchCsv(sheet)
                ExportKind.PDF -> exporter.batchPdf(sheet)
            }
        }
    }, onResult)
}
