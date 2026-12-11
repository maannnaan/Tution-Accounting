package com.batchledger.app.data.repository

import com.batchledger.app.core.Money
import com.batchledger.app.core.Periods
import com.batchledger.app.data.local.entity.BatchEntity
import com.batchledger.app.data.local.entity.StudentEntity
import com.batchledger.app.data.local.entity.TransactionEntity
import com.batchledger.app.data.prefs.AppSettings
import com.batchledger.app.domain.engine.MessageTemplates
import java.time.YearMonth

/** Renders guardian messages from the editable templates in Settings. */
object MessageFactory {

    private fun base(settings: AppSettings, student: StudentEntity, batch: BatchEntity?): MutableMap<String, String> =
        mutableMapOf(
            "name" to student.name,
            "ref" to student.refCode,
            "batch" to (batch?.name ?: batch?.batchCode ?: ""),
            "center" to settings.centerName,
            "bkash" to settings.bkashNumber.ifBlank { "-" },
            "nagad" to settings.nagadNumber.ifBlank { settings.bkashNumber.ifBlank { "-" } },
            "date" to Periods.formatSmsDate(System.currentTimeMillis()),
        )

    fun confirmation(settings: AppSettings, student: StudentEntity, batch: BatchEntity?, tx: TransactionEntity): String {
        val v = base(settings, student, batch)
        v["amount"] = Money.plain(tx.amountPaisa)
        v["due"] = Money.plain(tx.balanceAfterPaisa.coerceAtLeast(0))
        v["advance"] = Money.plain((-tx.balanceAfterPaisa).coerceAtLeast(0))
        v["trxid"] = tx.trxId ?: tx.receiptNo
        v["receipt"] = tx.receiptNo
        v["date"] = Periods.formatSmsDate(tx.receivedAt)
        return MessageTemplates.render(settings.confirmationTemplate, v)
    }

    fun reminder(settings: AppSettings, student: StudentEntity, batch: BatchEntity?, duePaisa: Long, through: YearMonth): String {
        val v = base(settings, student, batch)
        v["due"] = Money.plain(duePaisa)
        v["month"] = Periods.label(through)
        return MessageTemplates.render(settings.reminderTemplate, v)
    }

    fun instructions(settings: AppSettings, student: StudentEntity, batch: BatchEntity?): String =
        MessageTemplates.render(settings.instructionsTemplate, base(settings, student, batch))

    /** Plain-text receipt used for WhatsApp sharing and thermal printing. */
    fun receiptText(settings: AppSettings, studentName: String, refCode: String, batchLabel: String, tx: TransactionEntity): String =
        buildString {
            appendLine(settings.centerName.uppercase())
            if (settings.centerPhone.isNotBlank()) appendLine("Phone: ${settings.centerPhone}")
            appendLine("------------------------------")
            appendLine("MONEY RECEIPT  ${tx.receiptNo}")
            appendLine("Date: ${Periods.formatDateTime(tx.receivedAt)}")
            appendLine("Student: $studentName")
            appendLine("ID: $refCode   Batch: $batchLabel")
            appendLine("Paid via: ${tx.channel.label}")
            tx.trxId?.let { appendLine("TrxID: $it") }
            appendLine("------------------------------")
            appendLine("Amount paid: ${Money.sms(tx.amountPaisa)}")
            if (tx.allocationSummary.isNotBlank()) appendLine("For: ${tx.allocationSummary}")
            if (tx.balanceAfterPaisa > 0) appendLine("Remaining due: ${Money.sms(tx.balanceAfterPaisa)}")
            if (tx.balanceAfterPaisa < 0) appendLine("Advance: ${Money.sms(-tx.balanceAfterPaisa)}")
            if (tx.voided) appendLine("*** VOIDED: ${tx.voidReason.orEmpty()} ***")
            appendLine("------------------------------")
            append("Thank you.")
        }
}
