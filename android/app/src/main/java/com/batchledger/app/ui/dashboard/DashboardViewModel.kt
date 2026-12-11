package com.batchledger.app.ui.dashboard

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.batchledger.app.data.local.relation.DueTotals
import com.batchledger.app.data.local.relation.TransactionWithStudent
import com.batchledger.app.data.prefs.SettingsRepository
import com.batchledger.app.data.repository.AccountingRepository
import com.batchledger.app.data.repository.DashRange
import com.batchledger.app.data.repository.MessagingRepository
import com.batchledger.app.data.repository.ReportRepository
import com.batchledger.app.data.repository.SmsRepository
import com.batchledger.app.export.ReportExporter
import com.batchledger.app.sms.SmsInboxScanner
import com.batchledger.app.work.WorkScheduler
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File
import javax.inject.Inject

data class DashboardState(
    val loading: Boolean = true,
    val range: DashRange = DashRange.MONTH,
    val collectedPaisa: Long = 0,
    val spentPaisa: Long = 0,
    val monthExpensePaisa: Long = 0,
    val dues: DueTotals = DueTotals(0, 0),
    val recent: List<TransactionWithStudent> = emptyList(),
    val needsReview: Int = 0,
    val failedSms: Int = 0,
    val centerName: String = "",
    val refreshing: Boolean = false,
) {
    val netPaisa: Long get() = collectedPaisa - spentPaisa
}

private data class Money3(val collected: Long, val spent: Long, val monthExpense: Long)
private data class Alerts(val review: Int, val failed: Int)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class DashboardViewModel @Inject constructor(
    reports: ReportRepository,
    sms: SmsRepository,
    messaging: MessagingRepository,
    settings: SettingsRepository,
    private val messagingRepo: MessagingRepository,
    private val accounting: AccountingRepository,
    private val scanner: SmsInboxScanner,
    private val scheduler: WorkScheduler,
    private val exporter: ReportExporter,
) : ViewModel() {

    private val range = MutableStateFlow(DashRange.MONTH)
    private val refreshing = MutableStateFlow(false)

    private val money = range.flatMapLatest { r ->
        combine(reports.observeCollections(r), reports.observeExpenses(r), reports.observeMonthExpenses()) { c, e, m -> Money3(c, e, m) }
    }
    private val alerts = combine(sms.observeNeedsReviewCount(), messaging.observeFailedCount()) { a, b -> Alerts(a, b) }

    val state: StateFlow<DashboardState> = combine(
        range, money, reports.observeDueTotals(), reports.observeRecent(10), combine(alerts, settings.settings, refreshing) { a, s, r -> Triple(a, s, r) },
    ) { r, m, dues, recent, (a, s, refresh) ->
        DashboardState(
            loading = false,
            range = r,
            collectedPaisa = m.collected,
            spentPaisa = m.spent,
            monthExpensePaisa = m.monthExpense,
            dues = dues,
            recent = recent,
            needsReview = a.review,
            failedSms = a.failed,
            centerName = s.centerName,
            refreshing = refresh,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DashboardState())

    fun setRange(r: DashRange) { range.value = r }

    fun refresh() {
        if (refreshing.value) return
        refreshing.value = true
        viewModelScope.launch {
            runCatching { accounting.accrueAll() }
            runCatching { scanner.scanRecent(days = 7) }
            scheduler.syncNow()
            scheduler.dispatchOutbox()
            delay(600)
            refreshing.value = false
        }
    }

    fun retryFailedSms(onDone: (Int) -> Unit) {
        viewModelScope.launch { onDone(messagingRepo.retryAllFailed()) }
    }

    suspend fun receipt(item: TransactionWithStudent): File = exporter.receipt(item)
}
