package com.batchledger.app.domain.model

enum class FeeModel(val label: String) {
    MONTHLY("Monthly"),
    COURSE_LUMP_SUM("Course (lump sum)"),
    PER_CLASS("Per class"),
}

/** What a single charge (due) on a student's account is for. */
enum class FeeKind(val sortOrder: Int) {
    COURSE(0),
    MONTHLY(1),
    PER_CLASS(2),
    OTHER(3),
}

enum class PaymentChannel(val label: String) {
    CASH("Cash"),
    BKASH("bKash"),
    NAGAD("Nagad"),
    ROCKET("Rocket"),
    BANK("Bank"),
    OTHER("Other"),
}

enum class Verification(val label: String) {
    /** SMS from the official sender whose reference matched exactly one student. */
    AUTO_VERIFIED("Auto-verified"),
    /** SMS payment assigned to a student by the teacher from the unmatched queue. */
    MANUALLY_MATCHED("Manually matched"),
    /** Cash or other payment entered by hand. */
    MANUAL_ENTRY("Manual entry"),
}

enum class StudentStatus { ACTIVE, LEFT }

enum class MobileProvider(val label: String) {
    BKASH("bKash"),
    NAGAD("Nagad");

    fun toChannel(): PaymentChannel = when (this) {
        BKASH -> PaymentChannel.BKASH
        NAGAD -> PaymentChannel.NAGAD
    }
}

enum class SmsStatus(val label: String) {
    AUTO_VERIFIED("Auto-verified"),
    UNMATCHED("Unmatched"),
    MANUALLY_ASSIGNED("Assigned"),
    PARSE_FAILED("Needs review"),
    DISMISSED("Dismissed"),
}

enum class MessageKind(val label: String) {
    PAYMENT_CONFIRMATION("Payment confirmation"),
    DUE_REMINDER("Due reminder"),
    PAYMENT_INSTRUCTIONS("Payment instructions"),
}

enum class OutboxStatus { QUEUED, SENT, FAILED }

enum class ExpenseCategory(val label: String) {
    RENT("Rent"),
    UTILITIES("Electricity / Internet"),
    PRINTING("Printing / Sheets"),
    SNACKS("Snacks / Tea"),
    SALARY("Assistant salary"),
    TRANSPORT("Transport"),
    MARKETING("Marketing"),
    OTHER("Other"),
}

/** Per-month status shown in the student's month matrix. */
enum class MonthStatus { PAID, PARTIAL, UNPAID, ADVANCE, WAIVED, UPCOMING, NO_FEE, NOT_ENROLLED }

/** Roster-level status used by the filter chips. */
enum class DueStatus { PAID, PARTIAL, DUE, ADVANCE, NO_CHARGES }
