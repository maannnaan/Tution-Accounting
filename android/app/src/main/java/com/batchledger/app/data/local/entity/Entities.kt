package com.batchledger.app.data.local.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.batchledger.app.domain.model.ChargeLine
import com.batchledger.app.domain.model.ExpenseCategory
import com.batchledger.app.domain.model.FeeKind
import com.batchledger.app.domain.model.FeeModel
import com.batchledger.app.domain.model.MessageKind
import com.batchledger.app.domain.model.MobileProvider
import com.batchledger.app.domain.model.OutboxStatus
import com.batchledger.app.domain.model.PaymentChannel
import com.batchledger.app.domain.model.PaymentLine
import com.batchledger.app.domain.model.SmsStatus
import com.batchledger.app.domain.model.StudentStatus
import com.batchledger.app.domain.model.Verification
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime

/*
 * Sync columns shared by every synced table:
 *   updatedAt – client wall-clock of the last edit, used for last-write-wins
 *   deleted   – soft delete (tombstone) so deletions replicate
 *   dirty     – true until the server has acknowledged this version
 *
 * No SQL foreign keys on purpose: in an offline-first system rows can arrive from the
 * server in any order (a student before its batch); integrity is enforced in repositories.
 */

@Entity(tableName = "batches", indices = [Index(value = ["batchCode"], unique = true)])
data class BatchEntity(
    @PrimaryKey val id: String,
    val batchCode: String,
    val name: String,
    val subject: String,
    val classLevel: String,
    val scheduleDays: Set<DayOfWeek>,
    val startTime: LocalTime?,
    val endTime: LocalTime?,
    val feeModel: FeeModel,
    val defaultFeePaisa: Long,
    /** First billing month (yyyy-MM) for MONTHLY batches. */
    val sessionStart: String,
    val archived: Boolean = false,
    val createdAt: Long,
    val updatedAt: Long,
    val deleted: Boolean = false,
    val dirty: Boolean = true,
)

@Entity(
    tableName = "students",
    indices = [
        Index(value = ["refCode"], unique = true),
        Index("batchId"),
        Index("guardianPhone"),
    ],
)
data class StudentEntity(
    @PrimaryKey val id: String,
    val batchId: String,
    val name: String,
    val rollNumber: Int,
    /** "[batchCode]-[roll]", e.g. M10-04. Given to parents as the bKash/Nagad reference. */
    val refCode: String,
    val guardianName: String,
    val guardianPhone: String,
    val studentPhone: String? = null,
    val admissionDate: LocalDate,
    /** Flat discount applied to every billing period. */
    val customDiscountPaisa: Long = 0,
    val status: StudentStatus = StudentStatus.ACTIVE,
    val leftDate: LocalDate? = null,
    val notes: String = "",
    val createdAt: Long,
    val updatedAt: Long,
    val deleted: Boolean = false,
    val dirty: Boolean = true,
) {
    val initials: String
        get() = name.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }.take(2)
            .joinToString("") { it.first().uppercaseChar().toString() }.ifEmpty { "?" }
}

/** A charge on a student's account. Table name kept as the spec's MonthlyFeeRecord. */
@Entity(
    tableName = "monthly_fee_records",
    indices = [Index("studentId"), Index("batchId"), Index("period")],
)
data class FeeRecordEntity(
    @PrimaryKey val id: String,
    val studentId: String,
    val batchId: String,
    val period: String,
    val kind: FeeKind,
    val title: String,
    val grossPaisa: Long,
    val discountPaisa: Long = 0,
    val waiverPaisa: Long = 0,
    val waiverReason: String? = null,
    val waivedAt: Long? = null,
    val classCount: Int = 0,
    val accruedAt: Long,
    val createdAt: Long,
    val updatedAt: Long,
    val deleted: Boolean = false,
    val dirty: Boolean = true,
) {
    val netPaisa: Long get() = (grossPaisa - discountPaisa - waiverPaisa).coerceAtLeast(0)

    fun toCharge() = ChargeLine(id, period, kind, title, accruedAt, grossPaisa, discountPaisa, waiverPaisa, waiverReason, waivedAt)
}

/** A payment credited to a student. Immutable once written except for voiding. */
@Entity(
    tableName = "transactions",
    indices = [
        Index(value = ["trxId"], unique = true),
        Index("studentId"),
        Index("batchId"),
        Index("receivedAt"),
        Index("receiptNo"),
    ],
)
data class TransactionEntity(
    @PrimaryKey val id: String,
    val studentId: String,
    val batchId: String,
    val amountPaisa: Long,
    val channel: PaymentChannel,
    val verification: Verification,
    /** Provider transaction ID. Unique: the idempotency key for SMS payments. */
    val trxId: String? = null,
    val senderPhone: String? = null,
    val rawSms: String? = null,
    val smsMessageId: String? = null,
    val receiptNo: String,
    val receivedAt: Long,
    val note: String = "",
    /** Snapshot of the student's balance right after this payment (+ due / − advance). */
    val balanceAfterPaisa: Long,
    /** Snapshot of what the FIFO engine cleared, for receipts. */
    val allocationSummary: String = "",
    val voided: Boolean = false,
    val voidReason: String? = null,
    val voidedAt: Long? = null,
    val createdAt: Long,
    val updatedAt: Long,
    val deleted: Boolean = false,
    val dirty: Boolean = true,
) {
    fun toPaymentLine() = PaymentLine(id, amountPaisa, receivedAt, channel, verification, trxId, receiptNo, voided, note)
}

@Entity(
    tableName = "expenses",
    indices = [Index("spentOn"), Index("category")],
)
data class ExpenseEntity(
    @PrimaryKey val id: String,
    val category: ExpenseCategory,
    val amountPaisa: Long,
    val spentOn: LocalDate,
    val note: String = "",
    val paidTo: String = "",
    /** Absolute path of the receipt photo inside app storage. */
    val receiptPhotoPath: String? = null,
    val createdAt: Long,
    val updatedAt: Long,
    val deleted: Boolean = false,
    val dirty: Boolean = true,
)

/** Every bKash/Nagad credit SMS seen by the app, matched or not. Local only. */
@Entity(
    tableName = "sms_inbox",
    indices = [
        Index(value = ["trxId"], unique = true),
        Index(value = ["bodyHash"], unique = true),
        Index("status"),
        Index("receivedAt"),
    ],
)
data class SmsMessageEntity(
    @PrimaryKey val id: String,
    val provider: MobileProvider?,
    val sender: String,
    val body: String,
    val bodyHash: String,
    val receivedAt: Long,
    val amountPaisa: Long?,
    val trxId: String?,
    val senderPhone: String?,
    val rawRef: String?,
    val normalizedRef: String?,
    val status: SmsStatus,
    val studentId: String? = null,
    val transactionId: String? = null,
    val note: String? = null,
    /** False for text the user pasted by hand: such messages are never auto-credited. */
    val trustedSource: Boolean = true,
    val processedAt: Long,
)

/** Queue of guardian messages awaiting dispatch through the backend SMS gateway. */
@Entity(
    tableName = "sms_outbox",
    indices = [Index("status"), Index("transactionId"), Index("studentId")],
)
data class OutboxMessageEntity(
    @PrimaryKey val id: String,
    val kind: MessageKind,
    val toPhone: String,
    val body: String,
    val studentId: String? = null,
    val transactionId: String? = null,
    val status: OutboxStatus = OutboxStatus.QUEUED,
    val attempts: Int = 0,
    val lastError: String? = null,
    val gatewayRef: String? = null,
    val createdAt: Long,
    val updatedAt: Long,
    val sentAt: Long? = null,
)

/** Small key/value table for counters that must change atomically with ledger writes. */
@Entity(tableName = "app_meta")
data class MetaEntity(
    @PrimaryKey val key: String,
    val value: String,
)
