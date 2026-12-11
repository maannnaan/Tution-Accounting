package com.batchledger.app.data.repository

import android.content.Context
import android.net.Uri
import com.batchledger.app.core.Ids
import com.batchledger.app.data.local.dao.ExpenseDao
import com.batchledger.app.data.local.entity.ExpenseEntity
import com.batchledger.app.data.local.relation.CategoryTotal
import com.batchledger.app.domain.model.ExpenseCategory
import com.batchledger.app.work.WorkScheduler
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalDate
import java.time.YearMonth
import javax.inject.Inject
import javax.inject.Singleton

data class ExpenseForm(
    val id: String? = null,
    val category: ExpenseCategory = ExpenseCategory.RENT,
    val amountPaisa: Long = 0,
    val spentOn: LocalDate = LocalDate.now(),
    val note: String = "",
    val paidTo: String = "",
    val receiptPhotoPath: String? = null,
)

@Singleton
class ExpenseRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val expenseDao: ExpenseDao,
    private val scheduler: WorkScheduler,
) {
    fun observeMonth(month: YearMonth): Flow<List<ExpenseEntity>> = expenseDao.observeBetween(month.atDay(1), month.atEndOfMonth())
    fun observeMonthTotal(month: YearMonth): Flow<Long> = expenseDao.observeSumBetween(month.atDay(1), month.atEndOfMonth())
    fun observeCategoryTotals(month: YearMonth): Flow<List<CategoryTotal>> =
        expenseDao.observeCategoryTotals(month.atDay(1), month.atEndOfMonth())

    suspend fun get(id: String): ExpenseEntity? = expenseDao.getById(id)

    suspend fun save(form: ExpenseForm): String {
        if (form.amountPaisa <= 0) throw ValidationException("Enter the amount")
        val now = System.currentTimeMillis()
        val existing = form.id?.let { expenseDao.getById(it) }
        val entity = ExpenseEntity(
            id = existing?.id ?: Ids.new(),
            category = form.category,
            amountPaisa = form.amountPaisa,
            spentOn = form.spentOn,
            note = form.note.trim(),
            paidTo = form.paidTo.trim(),
            receiptPhotoPath = form.receiptPhotoPath,
            createdAt = existing?.createdAt ?: now,
            updatedAt = now,
            dirty = true,
        )
        expenseDao.upsert(entity)
        scheduler.requestSync()
        return entity.id
    }

    suspend fun delete(id: String) {
        val e = expenseDao.getById(id) ?: return
        expenseDao.upsert(e.copy(deleted = true, updatedAt = System.currentTimeMillis(), dirty = true))
        scheduler.requestSync()
    }

    /** Copies a picked or captured photo into private storage so it survives the source being deleted. */
    suspend fun importReceiptPhoto(uri: Uri): String = withContext(Dispatchers.IO) {
        val dir = File(context.filesDir, "receipts").apply { mkdirs() }
        val file = File(dir, "${Ids.new()}.jpg")
        context.contentResolver.openInputStream(uri)?.use { input -> file.outputStream().use { input.copyTo(it) } }
            ?: throw ValidationException("Could not read the photo")
        file.absolutePath
    }

    /** A file the camera app can write into, exposed through our FileProvider. */
    fun newCameraTarget(): File {
        val dir = File(context.filesDir, "receipts").apply { mkdirs() }
        return File(dir, "${Ids.new()}.jpg")
    }
}
