package com.batchledger.app.data.remote

import kotlinx.serialization.Serializable

/*
 * Wire format shared with the Next.js backend (backend/src/lib/contracts.ts).
 * Dates travel as ISO strings, money as integer poisha, enums by name.
 */

@Serializable
data class BatchDto(
    val id: String,
    val batchCode: String,
    val name: String,
    val subject: String,
    val classLevel: String,
    val scheduleDays: List<String>,
    val startTime: String? = null,
    val endTime: String? = null,
    val feeModel: String,
    val defaultFeePaisa: Long,
    val sessionStart: String,
    val archived: Boolean,
    val createdAt: Long,
    val updatedAt: Long,
    val deleted: Boolean,
)

@Serializable
data class StudentDto(
    val id: String,
    val batchId: String,
    val name: String,
    val rollNumber: Int,
    val refCode: String,
    val guardianName: String,
    val guardianPhone: String,
    val studentPhone: String? = null,
    val admissionDate: String,
    val customDiscountPaisa: Long,
    val status: String,
    val leftDate: String? = null,
    val notes: String = "",
    val createdAt: Long,
    val updatedAt: Long,
    val deleted: Boolean,
)

@Serializable
data class FeeRecordDto(
    val id: String,
    val studentId: String,
    val batchId: String,
    val period: String,
    val kind: String,
    val title: String,
    val grossPaisa: Long,
    val discountPaisa: Long,
    val waiverPaisa: Long,
    val waiverReason: String? = null,
    val waivedAt: Long? = null,
    val classCount: Int = 0,
    val accruedAt: Long,
    val createdAt: Long,
    val updatedAt: Long,
    val deleted: Boolean,
)

@Serializable
data class TransactionDto(
    val id: String,
    val studentId: String,
    val batchId: String,
    val amountPaisa: Long,
    val channel: String,
    val verification: String,
    val trxId: String? = null,
    val senderPhone: String? = null,
    val rawSms: String? = null,
    val receiptNo: String,
    val receivedAt: Long,
    val note: String = "",
    val balanceAfterPaisa: Long,
    val allocationSummary: String = "",
    val voided: Boolean,
    val voidReason: String? = null,
    val voidedAt: Long? = null,
    val createdAt: Long,
    val updatedAt: Long,
    val deleted: Boolean,
)

@Serializable
data class ExpenseDto(
    val id: String,
    val category: String,
    val amountPaisa: Long,
    val spentOn: String,
    val note: String = "",
    val paidTo: String = "",
    val createdAt: Long,
    val updatedAt: Long,
    val deleted: Boolean,
)

@Serializable
data class SyncPushRequest(
    val deviceId: String,
    val batches: List<BatchDto> = emptyList(),
    val students: List<StudentDto> = emptyList(),
    val feeRecords: List<FeeRecordDto> = emptyList(),
    val transactions: List<TransactionDto> = emptyList(),
    val expenses: List<ExpenseDto> = emptyList(),
)

@Serializable
data class AckDto(val id: String, val updatedAt: Long)

@Serializable
data class ConflictDto(
    val collection: String,
    val id: String,
    val reason: String,
    /** For trxId collisions: the id of the transaction the server kept. */
    val keptId: String? = null,
)

@Serializable
data class SyncPushResponse(
    val accepted: List<AckDto> = emptyList(),
    val conflicts: List<ConflictDto> = emptyList(),
    val serverTime: Long,
)

@Serializable
data class SyncPullResponse(
    val batches: List<BatchDto> = emptyList(),
    val students: List<StudentDto> = emptyList(),
    val feeRecords: List<FeeRecordDto> = emptyList(),
    val transactions: List<TransactionDto> = emptyList(),
    val expenses: List<ExpenseDto> = emptyList(),
    val nextCursor: String,
    val hasMore: Boolean,
)

@Serializable
data class SmsMessageDto(
    /** Client outbox id: the idempotency key. Re-sending the same id never sends twice. */
    val id: String,
    val to: String,
    val body: String,
    val kind: String,
)

@Serializable
data class SmsSendRequest(val messages: List<SmsMessageDto>)

@Serializable
data class SmsBulkRequest(val campaignId: String, val messages: List<SmsMessageDto>)

@Serializable
data class SmsResultDto(
    val id: String,
    val status: String,
    val gatewayRef: String? = null,
    val error: String? = null,
)

@Serializable
data class SmsSendResponse(val results: List<SmsResultDto>)
