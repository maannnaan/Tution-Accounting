package com.batchledger.app.data.repository

import com.batchledger.app.core.Csv
import com.batchledger.app.core.Ids
import com.batchledger.app.core.Money
import com.batchledger.app.core.Periods
import com.batchledger.app.core.Phone
import com.batchledger.app.data.local.dao.BatchDao
import com.batchledger.app.data.local.dao.FeeRecordDao
import com.batchledger.app.data.local.dao.StudentDao
import com.batchledger.app.data.local.dao.TransactionDao
import com.batchledger.app.data.local.entity.StudentEntity
import com.batchledger.app.data.local.relation.StudentAccount
import com.batchledger.app.data.local.relation.StudentBalanceRow
import com.batchledger.app.domain.model.StudentStatus
import com.batchledger.app.domain.sms.RefCodes
import com.batchledger.app.work.WorkScheduler
import com.batchledger.app.domain.engine.FeeAllocator
import com.batchledger.app.domain.model.DueStatus
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import javax.inject.Inject
import javax.inject.Singleton

data class StudentForm(
    val id: String? = null,
    val batchId: String = "",
    val name: String = "",
    val rollNumber: Int? = null,
    val guardianName: String = "",
    val guardianPhone: String = "",
    val studentPhone: String = "",
    val admissionDate: LocalDate = Periods.today(),
    val customDiscountPaisa: Long = 0,
    val notes: String = "",
)

data class ImportResult(val added: Int, val errors: List<String>)

data class RosterItem(val row: StudentBalanceRow, val status: DueStatus)

/** Status from the balance alone (used where per-charge data is not loaded, e.g. search). */
fun StudentBalanceRow.quickStatus(): DueStatus = when {
    balancePaisa < 0 -> DueStatus.ADVANCE
    balancePaisa > 0 -> if (paidPaisa > 0 && balancePaisa < batchFeePaisa) DueStatus.PARTIAL else DueStatus.DUE
    chargedPaisa > 0 -> DueStatus.PAID
    else -> DueStatus.NO_CHARGES
}

@Singleton
class StudentRepository @Inject constructor(
    private val studentDao: StudentDao,
    private val batchDao: BatchDao,
    private val feeDao: FeeRecordDao,
    private val txDao: TransactionDao,
    private val accounting: AccountingRepository,
    private val scheduler: WorkScheduler,
) {
    fun observeBalances(batchId: String): Flow<List<StudentBalanceRow>> = studentDao.observeBalancesForBatch(batchId)

    /** Roster rows with the exact FIFO status (Paid / Partial / Due / Advance) for the filter chips. */
    fun observeRoster(batchId: String): Flow<List<RosterItem>> =
        combine(studentDao.observeBalancesForBatch(batchId), feeDao.observeForBatch(batchId)) { rows, fees ->
            val byStudent = fees.groupBy { it.studentId }
            rows.map { row ->
                val charges = byStudent[row.student.id].orEmpty().map { it.toCharge() }
                val status = if (charges.sumOf { it.netPaisa } == row.chargedPaisa) {
                    FeeAllocator.allocate(charges, row.paidPaisa).status
                } else {
                    row.quickStatus() // charges from a previous batch: fall back to the balance
                }
                RosterItem(row, status)
            }
        }
    fun observeDefaulters(batchId: String?): Flow<List<StudentBalanceRow>> = studentDao.observeDefaulters(batchId)
    fun search(query: String): Flow<List<StudentBalanceRow>> = studentDao.search(query.trim())
    fun observeAccount(id: String): Flow<StudentAccount?> = studentDao.observeAccount(id)
    suspend fun get(id: String): StudentEntity? = studentDao.getById(id)
    suspend fun getBalance(id: String): StudentBalanceRow? = studentDao.getBalance(id)
    suspend fun allBalances(): List<StudentBalanceRow> = studentDao.getAllBalances()
    suspend fun nextRoll(batchId: String): Int = studentDao.maxRoll(batchId) + 1

    suspend fun save(form: StudentForm): String {
        if (form.name.isBlank()) throw ValidationException("Student name is required")
        val batch = batchDao.getById(form.batchId)?.takeUnless { it.deleted } ?: throw ValidationException("Choose a batch")
        val phone = Phone.normalize(form.guardianPhone)
            ?: throw ValidationException("Guardian phone must be a Bangladeshi mobile number (01XXXXXXXXX)")
        val studentPhone = form.studentPhone.takeIf { it.isNotBlank() }?.let {
            Phone.normalize(it) ?: throw ValidationException("Student phone is not a valid mobile number")
        }
        val existing = form.id?.let { studentDao.getById(it) }
        val roll = form.rollNumber
            ?: existing?.rollNumber?.takeIf { existing.batchId == form.batchId }
            ?: nextRoll(form.batchId)
        if (roll !in 1..9999) throw ValidationException("Roll must be between 1 and 9999")
        val refCode = RefCodes.build(batch.batchCode, roll)
        studentDao.getByRefCode(refCode)?.let {
            if (it.id != existing?.id) throw ValidationException("Roll $roll is already used in ${batch.batchCode} (${it.name})")
        }
        val now = System.currentTimeMillis()
        val entity = StudentEntity(
            id = existing?.id ?: Ids.new(),
            batchId = batch.id,
            name = form.name.trim(),
            rollNumber = roll,
            refCode = refCode,
            guardianName = form.guardianName.trim(),
            guardianPhone = phone,
            studentPhone = studentPhone,
            admissionDate = form.admissionDate,
            customDiscountPaisa = form.customDiscountPaisa.coerceAtLeast(0),
            status = existing?.status ?: StudentStatus.ACTIVE,
            leftDate = existing?.leftDate,
            notes = form.notes.trim(),
            createdAt = existing?.createdAt ?: now,
            updatedAt = now,
            dirty = true,
        )
        studentDao.upsert(entity)
        accounting.accrueStudent(entity.id)
        scheduler.requestSync()
        return entity.id
    }

    suspend fun markLeft(id: String, date: LocalDate) {
        val s = studentDao.getById(id) ?: return
        studentDao.upsert(s.copy(status = StudentStatus.LEFT, leftDate = date, updatedAt = System.currentTimeMillis(), dirty = true))
        scheduler.requestSync()
    }

    suspend fun reactivate(id: String) {
        val s = studentDao.getById(id) ?: return
        studentDao.upsert(s.copy(status = StudentStatus.ACTIVE, leftDate = null, updatedAt = System.currentTimeMillis(), dirty = true))
        accounting.accrueStudent(id)
        scheduler.requestSync()
    }

    /** Students with payment history are never deleted; mark them as left instead. */
    suspend fun delete(id: String) {
        if (txDao.getForStudent(id).isNotEmpty()) throw ValidationException("This student has payments. Mark as left instead.")
        val s = studentDao.getById(id) ?: return
        studentDao.upsert(s.copy(deleted = true, updatedAt = System.currentTimeMillis(), dirty = true))
        scheduler.requestSync()
    }

    /**
     * Imports a roster from CSV with a header row. Recognised columns (any order, case-insensitive):
     * name, roll, guardian name, guardian phone, student phone, admission date (yyyy-MM-dd or dd/MM/yyyy), discount.
     */
    suspend fun importCsv(batchId: String, csv: String): ImportResult {
        val rows = Csv.parse(csv)
        if (rows.isEmpty()) return ImportResult(0, listOf("The file is empty"))
        val header = rows.first().map { it.trim().lowercase() }
        fun col(vararg names: String) = header.indexOfFirst { h -> names.any { h == it } }
        val iName = col("name", "student name", "student")
        val iRoll = col("roll", "roll number", "roll no", "rollnumber")
        val iGName = col("guardian name", "guardian", "parent name", "guardianname")
        val iGPhone = col("guardian phone", "phone", "parent phone", "mobile", "guardianphone")
        val iSPhone = col("student phone", "studentphone")
        val iDate = col("admission date", "admission", "admissiondate", "date")
        val iDisc = col("discount", "custom discount", "customdiscount")
        if (iName < 0 || iGPhone < 0) return ImportResult(0, listOf("Need at least 'name' and 'guardian phone' columns"))

        var added = 0
        val errors = mutableListOf<String>()
        rows.drop(1).forEachIndexed { idx, r ->
            fun cell(i: Int) = if (i >= 0 && i < r.size) r[i].trim() else ""
            if (r.all { it.isBlank() }) return@forEachIndexed
            try {
                save(
                    StudentForm(
                        batchId = batchId,
                        name = cell(iName),
                        rollNumber = cell(iRoll).toIntOrNull(),
                        guardianName = cell(iGName),
                        guardianPhone = cell(iGPhone),
                        studentPhone = cell(iSPhone),
                        admissionDate = parseDate(cell(iDate)) ?: Periods.today(),
                        customDiscountPaisa = Money.parseTaka(cell(iDisc)) ?: 0,
                    ),
                )
                added++
            } catch (e: Exception) {
                errors += "Row ${idx + 2}: ${e.message}"
            }
        }
        return ImportResult(added, errors)
    }

    private fun parseDate(s: String): LocalDate? {
        if (s.isBlank()) return null
        val formats = listOf("yyyy-MM-dd", "dd/MM/yyyy", "d/M/yyyy", "dd-MM-yyyy")
        for (f in formats) runCatching { return LocalDate.parse(s, DateTimeFormatter.ofPattern(f)) }
        return null
    }
}
