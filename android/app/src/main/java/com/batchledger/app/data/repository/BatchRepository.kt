package com.batchledger.app.data.repository

import com.batchledger.app.core.Ids
import com.batchledger.app.core.Periods
import com.batchledger.app.data.local.dao.BatchDao
import com.batchledger.app.data.local.entity.BatchEntity
import com.batchledger.app.data.local.relation.BatchSummaryRow
import com.batchledger.app.domain.model.FeeModel
import com.batchledger.app.domain.sms.RefCodes
import com.batchledger.app.work.WorkScheduler
import kotlinx.coroutines.flow.Flow
import java.time.DayOfWeek
import java.time.LocalTime
import java.time.YearMonth
import javax.inject.Inject
import javax.inject.Singleton

data class BatchForm(
    val id: String? = null,
    val batchCode: String = "",
    val name: String = "",
    val subject: String = "",
    val classLevel: String = "",
    val days: Set<DayOfWeek> = emptySet(),
    val startTime: LocalTime? = null,
    val endTime: LocalTime? = null,
    val feeModel: FeeModel = FeeModel.MONTHLY,
    val defaultFeePaisa: Long = 0,
    val sessionStart: YearMonth = Periods.current(),
)

class ValidationException(message: String) : IllegalArgumentException(message)

@Singleton
class BatchRepository @Inject constructor(
    private val batchDao: BatchDao,
    private val accounting: AccountingRepository,
    private val scheduler: WorkScheduler,
) {
    fun observeSummaries(): Flow<List<BatchSummaryRow>> = batchDao.observeSummaries()
    fun observeAll(): Flow<List<BatchEntity>> = batchDao.observeAll()
    fun observe(id: String): Flow<BatchEntity?> = batchDao.observeById(id)
    suspend fun get(id: String): BatchEntity? = batchDao.getById(id)
    suspend fun hasStudents(id: String): Boolean = batchDao.studentCount(id) > 0

    suspend fun save(form: BatchForm): String {
        val code = RefCodes.normalizeBatchCode(form.batchCode)
        if (code.isEmpty()) throw ValidationException("Batch code is required")
        if (code.length > 10) throw ValidationException("Keep the batch code short (max 10 characters)")
        if (!code.any { it.isLetter() }) throw ValidationException("Batch code must contain a letter, e.g. M10")
        if (form.name.isBlank()) throw ValidationException("Batch name is required")
        if (form.defaultFeePaisa <= 0) throw ValidationException("Enter the fee amount")
        if (form.startTime != null && form.endTime != null && form.endTime <= form.startTime) {
            throw ValidationException("End time must be after start time")
        }
        batchDao.getByCode(code)?.let { if (it.id != form.id) throw ValidationException("Batch code $code is already used") }

        val now = System.currentTimeMillis()
        val existing = form.id?.let { batchDao.getById(it) }
        if (existing != null && existing.batchCode != code && batchDao.studentCount(existing.id) > 0) {
            throw ValidationException("Batch code can't change after students are added (their ref codes depend on it)")
        }
        val entity = BatchEntity(
            id = existing?.id ?: Ids.new(),
            batchCode = code,
            name = form.name.trim(),
            subject = form.subject.trim(),
            classLevel = form.classLevel.trim(),
            scheduleDays = form.days,
            startTime = form.startTime,
            endTime = form.endTime,
            feeModel = form.feeModel,
            defaultFeePaisa = form.defaultFeePaisa,
            sessionStart = Periods.key(form.sessionStart),
            archived = existing?.archived ?: false,
            createdAt = existing?.createdAt ?: now,
            updatedAt = now,
            dirty = true,
        )
        batchDao.upsert(entity)
        accounting.accrueAll()
        scheduler.requestSync()
        return entity.id
    }

    suspend fun setArchived(id: String, archived: Boolean) {
        val b = batchDao.getById(id) ?: return
        batchDao.upsert(b.copy(archived = archived, updatedAt = System.currentTimeMillis(), dirty = true))
        scheduler.requestSync()
    }

    suspend fun delete(id: String) {
        if (batchDao.studentCount(id) > 0) throw ValidationException("Move or remove the students first, or archive the batch")
        val b = batchDao.getById(id) ?: return
        batchDao.upsert(b.copy(deleted = true, updatedAt = System.currentTimeMillis(), dirty = true))
        scheduler.requestSync()
    }
}
