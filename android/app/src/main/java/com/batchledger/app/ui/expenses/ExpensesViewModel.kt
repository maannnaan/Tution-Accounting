package com.batchledger.app.ui.expenses

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.batchledger.app.core.Money
import com.batchledger.app.core.Periods
import com.batchledger.app.data.local.entity.ExpenseEntity
import com.batchledger.app.data.local.relation.CategoryTotal
import com.batchledger.app.data.repository.ExpenseForm
import com.batchledger.app.data.repository.ExpenseRepository
import com.batchledger.app.domain.model.ExpenseCategory
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import java.time.LocalDate
import java.time.YearMonth
import javax.inject.Inject

data class ExpensesState(
    val loading: Boolean = true,
    val month: YearMonth = Periods.current(),
    val items: List<ExpenseEntity> = emptyList(),
    val totalPaisa: Long = 0,
    val byCategory: List<CategoryTotal> = emptyList(),
)

data class ExpenseFormState(
    val id: String? = null,
    val category: ExpenseCategory = ExpenseCategory.RENT,
    val amountText: String = "",
    val date: LocalDate = Periods.today(),
    val paidTo: String = "",
    val note: String = "",
    val photoPath: String? = null,
    val saving: Boolean = false,
    val error: String? = null,
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class ExpensesViewModel @Inject constructor(
    private val repo: ExpenseRepository,
) : ViewModel() {

    private val month = MutableStateFlow(Periods.current())

    val state: StateFlow<ExpensesState> = month.flatMapLatest { m ->
        combine(repo.observeMonth(m), repo.observeMonthTotal(m), repo.observeCategoryTotals(m)) { items, total, cats ->
            ExpensesState(false, m, items, total, cats)
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ExpensesState())

    private val _form = MutableStateFlow<ExpenseFormState?>(null)
    val form: StateFlow<ExpenseFormState?> = _form.asStateFlow()

    fun shiftMonth(delta: Long) { month.value = month.value.plusMonths(delta) }

    fun newExpense(category: ExpenseCategory = ExpenseCategory.RENT) {
        val m = month.value
        val date = if (m == Periods.current()) Periods.today() else m.atEndOfMonth()
        _form.value = ExpenseFormState(category = category, date = date)
    }

    fun edit(e: ExpenseEntity) {
        _form.value = ExpenseFormState(e.id, e.category, Money.editable(e.amountPaisa), e.spentOn, e.paidTo, e.note, e.receiptPhotoPath)
    }

    fun update(t: (ExpenseFormState) -> ExpenseFormState) = _form.update { it?.let(t)?.copy(error = null) }
    fun dismiss() { _form.value = null }

    fun attachPhoto(uri: Uri) = viewModelScope.launch {
        runCatching { repo.importReceiptPhoto(uri) }
            .onSuccess { path -> update { it.copy(photoPath = path) } }
            .onFailure { e -> _form.update { it?.copy(error = e.message) } }
    }

    fun cameraTarget(): File = repo.newCameraTarget()

    fun save(onSaved: () -> Unit) {
        val f = _form.value ?: return
        _form.update { it?.copy(saving = true) }
        viewModelScope.launch {
            runCatching {
                repo.save(ExpenseForm(f.id, f.category, Money.parseTaka(f.amountText) ?: 0, f.date, f.note, f.paidTo, f.photoPath))
            }.onSuccess { _form.value = null; onSaved() }
                .onFailure { e -> _form.update { it?.copy(saving = false, error = e.message) } }
        }
    }

    fun delete(onDone: () -> Unit) {
        val id = _form.value?.id ?: return
        viewModelScope.launch { repo.delete(id); _form.value = null; onDone() }
    }
}
