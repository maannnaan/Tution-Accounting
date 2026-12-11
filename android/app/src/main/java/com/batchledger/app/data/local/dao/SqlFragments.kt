package com.batchledger.app.data.local.dao

/** Shared SQL so every screen computes balances exactly the same way. Alias students as `s`. */
internal const val CHARGED_EXPR =
    "COALESCE((SELECT SUM(MAX(f.grossPaisa - f.discountPaisa - f.waiverPaisa, 0)) FROM monthly_fee_records f WHERE f.studentId = s.id AND f.deleted = 0), 0)"

internal const val PAID_EXPR =
    "COALESCE((SELECT SUM(t.amountPaisa) FROM transactions t WHERE t.studentId = s.id AND t.voided = 0 AND t.deleted = 0), 0)"

internal const val BALANCE_SELECT =
    "SELECT s.*, COALESCE(b.batchCode, '') AS batchCode, COALESCE(b.name, '') AS batchName, " +
        "COALESCE(b.defaultFeePaisa, 0) AS batchFeePaisa, " +
        CHARGED_EXPR + " AS chargedPaisa, " +
        PAID_EXPR + " AS paidPaisa, " +
        "(SELECT MAX(t2.receivedAt) FROM transactions t2 WHERE t2.studentId = s.id AND t2.voided = 0 AND t2.deleted = 0) AS lastPaidAt " +
        "FROM students s LEFT JOIN batches b ON b.id = s.batchId "
