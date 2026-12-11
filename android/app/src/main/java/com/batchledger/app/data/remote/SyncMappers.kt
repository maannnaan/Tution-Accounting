package com.batchledger.app.data.remote

import com.batchledger.app.data.local.entity.BatchEntity
import com.batchledger.app.data.local.entity.ExpenseEntity
import com.batchledger.app.data.local.entity.FeeRecordEntity
import com.batchledger.app.data.local.entity.StudentEntity
import com.batchledger.app.data.local.entity.TransactionEntity
import com.batchledger.app.domain.model.ExpenseCategory
import com.batchledger.app.domain.model.FeeKind
import com.batchledger.app.domain.model.FeeModel
import com.batchledger.app.domain.model.PaymentChannel
import com.batchledger.app.domain.model.StudentStatus
import com.batchledger.app.domain.model.Verification
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime

private inline fun <reified E : Enum<E>> enumOr(name: String, fallback: E): E =
    runCatching { enumValueOf<E>(name) }.getOrDefault(fallback)

fun BatchEntity.toDto() = BatchDto(
    id, batchCode, name, subject, classLevel, scheduleDays.sortedBy { it.value }.map { it.name },
    startTime?.toString(), endTime?.toString(), feeModel.name, defaultFeePaisa, sessionStart, archived, createdAt, updatedAt, deleted,
)

fun BatchDto.toEntity() = BatchEntity(
    id = id, batchCode = batchCode, name = name, subject = subject, classLevel = classLevel,
    scheduleDays = scheduleDays.mapNotNull { runCatching { DayOfWeek.valueOf(it) }.getOrNull() }.toSet(),
    startTime = startTime?.let { runCatching { LocalTime.parse(it) }.getOrNull() },
    endTime = endTime?.let { runCatching { LocalTime.parse(it) }.getOrNull() },
    feeModel = enumOr(feeModel, FeeModel.MONTHLY), defaultFeePaisa = defaultFeePaisa, sessionStart = sessionStart,
    archived = archived, createdAt = createdAt, updatedAt = updatedAt, deleted = deleted, dirty = false,
)

fun StudentEntity.toDto() = StudentDto(
    id, batchId, name, rollNumber, refCode, guardianName, guardianPhone, studentPhone, admissionDate.toString(),
    customDiscountPaisa, status.name, leftDate?.toString(), notes, createdAt, updatedAt, deleted,
)

fun StudentDto.toEntity() = StudentEntity(
    id = id, batchId = batchId, name = name, rollNumber = rollNumber, refCode = refCode, guardianName = guardianName,
    guardianPhone = guardianPhone, studentPhone = studentPhone, admissionDate = LocalDate.parse(admissionDate),
    customDiscountPaisa = customDiscountPaisa, status = enumOr(status, StudentStatus.ACTIVE),
    leftDate = leftDate?.let { LocalDate.parse(it) }, notes = notes, createdAt = createdAt, updatedAt = updatedAt,
    deleted = deleted, dirty = false,
)

fun FeeRecordEntity.toDto() = FeeRecordDto(
    id, studentId, batchId, period, kind.name, title, grossPaisa, discountPaisa, waiverPaisa, waiverReason, waivedAt,
    classCount, accruedAt, createdAt, updatedAt, deleted,
)

fun FeeRecordDto.toEntity() = FeeRecordEntity(
    id = id, studentId = studentId, batchId = batchId, period = period, kind = enumOr(kind, FeeKind.OTHER), title = title,
    grossPaisa = grossPaisa, discountPaisa = discountPaisa, waiverPaisa = waiverPaisa, waiverReason = waiverReason,
    waivedAt = waivedAt, classCount = classCount, accruedAt = accruedAt, createdAt = createdAt, updatedAt = updatedAt,
    deleted = deleted, dirty = false,
)

fun TransactionEntity.toDto() = TransactionDto(
    id, studentId, batchId, amountPaisa, channel.name, verification.name, trxId, senderPhone, rawSms, receiptNo, receivedAt,
    note, balanceAfterPaisa, allocationSummary, voided, voidReason, voidedAt, createdAt, updatedAt, deleted,
)

fun TransactionDto.toEntity() = TransactionEntity(
    id = id, studentId = studentId, batchId = batchId, amountPaisa = amountPaisa, channel = enumOr(channel, PaymentChannel.OTHER),
    verification = enumOr(verification, Verification.MANUAL_ENTRY), trxId = trxId, senderPhone = senderPhone, rawSms = rawSms,
    receiptNo = receiptNo, receivedAt = receivedAt, note = note, balanceAfterPaisa = balanceAfterPaisa,
    allocationSummary = allocationSummary, voided = voided, voidReason = voidReason, voidedAt = voidedAt,
    createdAt = createdAt, updatedAt = updatedAt, deleted = deleted, dirty = false,
)

fun ExpenseEntity.toDto() = ExpenseDto(id, category.name, amountPaisa, spentOn.toString(), note, paidTo, createdAt, updatedAt, deleted)

fun ExpenseDto.toEntity(localPhoto: String?) = ExpenseEntity(
    id = id, category = enumOr(category, ExpenseCategory.OTHER), amountPaisa = amountPaisa, spentOn = LocalDate.parse(spentOn),
    note = note, paidTo = paidTo, receiptPhotoPath = localPhoto, createdAt = createdAt, updatedAt = updatedAt,
    deleted = deleted, dirty = false,
)
