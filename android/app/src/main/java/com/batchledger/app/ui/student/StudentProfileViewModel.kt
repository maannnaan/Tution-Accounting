package com.batchledger.app.ui.student

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.batchledger.app.core.Money
import com.batchledger.app.core.Periods
import com.batchledger.app.data.local.relation.StudentAccount
import com.batchledger.app.data.prefs.AppSettings
import com.batchledger.app.data.prefs.SettingsRepository
import com.batchledger.app.data.repository.AccountingRepository
import com.batchledger.app.data.repository.MessagingRepository
import com.batchledger.app.data.repository.StudentRepository
import com.batchledger.app.domain.engine.Allocation
import com.batchledger.app.domain.engine.FeeAllocator
import com.batchledger.app.domain.engine.LedgerBuilder
import com.batchledger.app.domain.engine.LedgerEntry
import com.batchledger.app.domain.engine.MonthCell
import com.batchledger.app.domain.engine.MonthMatrixBuilder
import com.batchledger.app.domain.model.FeeModel
import com.batchledger.app.export.EscPosPrinter
import com.batchledger.app.export.ReportExporter
import com.batchledger.app.ui.navigation.StudentRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File
import java.time.LocalDate
import java.time.YearMonth
import javax.inject.Inject

data class ProfileState(
    val loading: Boolean = true,
    val account: StudentAccount? = null,
    val allocation: Allocation? = null,
    /** Newest first for display. */
    val ledger: List<LedgerEntry> = emptyList(),
    val months: List<MonthCell> = emptyList(),
    val yearOffset: Int = 0,
    val settings: AppSettings = AppSettings(),
) {
    val yearLabel: String
        get() = months.takeIf { it.isNotEmpty() }?.let {
            if (it.first().month.year == it.last().month.year) "${it.first().month.year}" else "${it.first().month.year}–${it.last().month.year % 100}"
        }.orEmpty()
}

@HiltViewModel
class StudentProfileViewModel @Inject constructor(
    savedState: SavedStateHandle,
    private val students: StudentRepository,
    private val accounting: AccountingRepository,
    private val messaging: MessagingRepository,
    private val exporter: ReportExporter,
    private val printer: EscPosPrinter,
    settingsRepository: SettingsRepository,
) : ViewModel() {

    val studentId: String = savedState.toRoute<StudentRoute>().studentId
    private val yearOffset = MutableStateFlow(0)

    val state: StateFlow<ProfileState> =
        combine(students.observeAccount(studentId), yearOffset, settingsRepository.settings) { account, offset, settings ->
            if (account == null) return@combine ProfileState(loading = false, settings = settings)
            val charges = account.liveFees.map { it.toCharge() }
            val allocation = FeeAllocator.allocate(charges, account.creditPaisa)
            val ledger = LedgerBuilder.build(charges, account.liveTransactions.map { it.toPaymentLine() }).asReversed()
            val current = Periods.current()
            val months = Periods.academicYear(current.plusYears(offset.toLong()), settings.academicYearStartMonth)
            val batch = account.batch
            val expected = if (batch?.feeModel == FeeModel.MONTHLY) (batch.defaultFeePaisa - account.student.customDiscountPaisa).coerceAtLeast(0) else 0
            val cells = MonthMatrixBuilder.build(
                months = months,
                allocation = allocation,
                enrolledFrom = YearMonth.from(account.student.admissionDate),
                enrolledUntil = account.student.leftDate?.let { YearMonth.from(it) },
                currentMonth = current,
                expectedMonthlyNetPaisa = expected,
            )
            ProfileState(false, account, allocation, ledger, cells, offset, settings)
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ProfileState())

    init {
        viewModelScope.launch { accounting.accrueStudent(studentId) }
    }

    fun shiftYear(delta: Int) { yearOffset.value += delta }

    fun amountToClearThrough(month: YearMonth): Long {
        val s = state.value
        val account = s.account ?: return 0
        return FeeAllocator.amountToClearThrough(account.liveFees.map { it.toCharge() }, account.creditPaisa, Periods.key(month))
    }

    fun waive(feeId: String, amountPaisa: Long, reason: String) = viewModelScope.launch { accounting.waive(feeId, amountPaisa, reason) }
    fun deleteCharge(feeId: String) = viewModelScope.launch { accounting.deleteCharge(feeId) }
    fun addCharge(title: String, amountPaisa: Long, month: YearMonth, onError: (String) -> Unit) = viewModelScope.launch {
        runCatching { accounting.addCharge(studentId, title, amountPaisa, month) }.onFailure { onError(it.message ?: "Could not add") }
    }

    fun markLeft() = viewModelScope.launch { students.markLeft(studentId, LocalDate.now()) }
    fun reactivate() = viewModelScope.launch { students.reactivate(studentId) }
    fun delete(onDone: () -> Unit, onError: (String) -> Unit) = viewModelScope.launch {
        runCatching { students.delete(studentId) }.onSuccess { onDone() }.onFailure { onError(it.message ?: "Could not delete") }
    }

    suspend fun instructionsText(): String = messaging.renderInstructions(studentId)

    fun sendInstructionsSms(onResult: (String) -> Unit) = viewModelScope.launch {
        onResult(if (messaging.queueInstructions(studentId)) "Payment instructions queued by SMS" else "Guardian phone is not valid")
    }

    suspend fun statementPdf(): File? {
        val s = state.value
        val account = s.account ?: return null
        return exporter.studentStatement(account, s.months)
    }

    fun printStatement(onResult: (String) -> Unit) {
        val s = state.value
        val account = s.account ?: return
        val address = s.settings.printerAddress
        if (address.isBlank()) { onResult("Choose a printer in Settings → Thermal printer"); return }
        val a = s.allocation ?: return
        val text = buildString {
            appendLine(s.settings.centerName.uppercase())
            appendLine("PAYMENT STATEMENT")
            appendLine("${account.student.name} (${account.student.refCode})")
            appendLine("Batch: ${account.batch?.name.orEmpty()}")
            appendLine("Printed: ${Periods.formatDate(LocalDate.now())}")
            appendLine("------------------------------")
            s.months.filter { it.netPaisa > 0 }.forEach { m ->
                appendLine("${Periods.label(m.month).padEnd(10)} ${m.status.name.padEnd(8)} ${Money.sms(m.paidPaisa)}/${Money.plain(m.netPaisa)}")
            }
            appendLine("------------------------------")
            appendLine("Charged: ${Money.sms(a.totalChargedPaisa)}")
            appendLine("Paid:    ${Money.sms(a.totalCreditPaisa)}")
            if (a.duePaisa > 0) appendLine("DUE:     ${Money.sms(a.duePaisa)}") else if (a.advancePaisa > 0) appendLine("ADVANCE: ${Money.sms(a.advancePaisa)}") else appendLine("All dues cleared")
            appendLine("------------------------------")
            s.ledger.take(10).forEach { e ->
                val amt = if (e.creditPaisa > 0) "-" + Money.plain(e.creditPaisa) else "+" + Money.plain(e.debitPaisa)
                appendLine("${Periods.formatSmsDate(e.at)} ${e.title.take(16).padEnd(16)} $amt${if (e.voided) " VOID" else ""}")
            }
        }
        viewModelScope.launch {
            printer.print(address, text).onSuccess { onResult("Sent to printer") }.onFailure { onResult("Print failed: ${it.message}") }
        }
    }
}
