package com.batchledger.app.domain.model

import kotlin.math.max

/** One charge on a student's account (a month's fee, a course fee, an exam fee…). */
data class ChargeLine(
    val id: String,
    val period: String,
    val kind: FeeKind,
    val title: String,
    val accruedAt: Long,
    val grossPaisa: Long,
    val discountPaisa: Long = 0,
    val waiverPaisa: Long = 0,
    val waiverReason: String? = null,
    val waivedAt: Long? = null,
) {
    val netPaisa: Long get() = max(0L, grossPaisa - discountPaisa - waiverPaisa)
}

/** One money movement credited to a student. Voided payments carry no balance effect. */
data class PaymentLine(
    val id: String,
    val amountPaisa: Long,
    val receivedAt: Long,
    val channel: PaymentChannel,
    val verification: Verification,
    val trxId: String?,
    val receiptNo: String,
    val voided: Boolean = false,
    val note: String = "",
)
