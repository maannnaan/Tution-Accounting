package com.batchledger.app.domain.sms

import com.batchledger.app.core.Money
import com.batchledger.app.domain.model.MobileProvider
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.util.Locale

/** How the money arrived in the teacher's wallet. */
enum class IncomingKind { SEND_MONEY, CASH_IN, MERCHANT_PAYMENT, UNKNOWN }

sealed interface ParseResult {
    /** A credit into the teacher's wallet with everything needed to book it. */
    data class Payment(
        val provider: MobileProvider,
        val kind: IncomingKind,
        val amountPaisa: Long,
        val trxId: String,
        val senderPhone: String?,
        val rawRef: String?,
        val occurredAt: LocalDateTime?,
    ) : ParseResult

    /** A genuine provider SMS that is not money coming in (send money, cash out, OTP, promo…). */
    data class NotIncoming(val provider: MobileProvider?, val reason: String) : ParseResult

    /** Looks like an incoming payment but a required field could not be read. Needs a human. */
    data class Incomplete(
        val provider: MobileProvider?,
        val amountPaisa: Long?,
        val trxId: String?,
        val senderPhone: String?,
        val rawRef: String?,
        val reason: String,
    ) : ParseResult
}

/**
 * Parses bKash and Nagad "money received" SMS.
 *
 * Supported shapes (case-insensitive, commas in amounts, missing or extra spaces):
 *  bKash  "You have received Tk 1,500.00 from 01712345678. Ref M10-04. Fee Tk 0.00. Balance Tk 2,000.00. TrxID 9A7B6C5D4E at 15/03/2024 10:30"
 *  bKash  "You have received payment Tk 1,000.00 from 01712345678. Ref M10-04. ..."   (merchant / payment account)
 *  bKash  "Cash In Tk 2,000.00 from 01711111111 successful. Fee Tk 0.00. Balance Tk ... TrxID ... at ..."
 *  Nagad  "Money Received.\nAmount: Tk 500.00\nSender: 01712345678\nRef: M10-04\nTxnID: 71A2B3C4\nBalance: Tk ...\n14/03/2024 21:15"
 *  Nagad  "Cash In Received.\nAmount: Tk 1,000.00\nUddokta: 01811111111\nTxnID: ...\nBalance: ..."
 *  Nagad  "Payment Received.\nAmount: Tk 800\nCustomer: 01912345678\nRef: ...\nTxnID: ..."
 */
object MobileMoneyParser {

    private const val AMOUNT = """([0-9][0-9,]*(?:\.[0-9]{1,2})?)"""
    private const val CURRENCY = """(?:tk|bdt|৳)\.?"""
    private const val PHONE = """(?:\+?88)?[\s-]?(01[3-9]\d{2}[\s-]?\d{6})"""
    private val IGNORE = setOf(RegexOption.IGNORE_CASE)

    private val INCOMING = Regex(
        """\b(?:you\s+have\s+received|money\s+received|cash\s*in\s+received|payment\s+received|received\s+money|received\s+$CURRENCY|received\s+payment|cash\s*in\s+$CURRENCY\s*$AMOUNT\s+from)""",
        IGNORE,
    )
    private val OUTGOING_HINT = Regex(
        """\b(?:send\s*money|money\s+sent|cash\s*out|bill\s*pay|mobile\s+recharge|recharge|payment\s+(?:tk|of)|successful\s+payment|otp|verification\s+code|pin)\b""",
        IGNORE,
    )

    private val AMOUNT_LABELLED = Regex("""\bamount\s*[:\-]?\s*$CURRENCY\s*$AMOUNT""", IGNORE)
    private val AMOUNT_RECEIVED = Regex(
        """\b(?:received|cash\s*in)(?:\s+(?:payment|money|deposit))?(?:\s+of)?\s*$CURRENCY\s*$AMOUNT""",
        IGNORE,
    )
    private val ANY_AMOUNT = Regex("""$CURRENCY\s*$AMOUNT""", IGNORE)
    private val PROMO_CREDIT = Regex(
        """\breceived\s+(?:$CURRENCY\s*$AMOUNT\s+)?(?:cashback|bonus|reward|interest)\b""",
        IGNORE,
    )
    private val NON_PRINCIPAL = Regex("""(?:fee|balance|charge|commission|cashback|bal)\s*[:.]?\s*$""", IGNORE)

    private val TRX_ID = Regex(
        """\b(?:trx\s*\.?\s*id|txn\s*\.?\s*id|tran(?:saction)?\s*id|trx\s*no|txn\s*no)\s*(?:no\.?)?\s*[:\-#.]?\s*([A-Za-z0-9]{6,20})\b""",
        IGNORE,
    )

    private val PHONE_LABELLED = Regex("""\b(?:sender|customer|from\s+a/c|from)\s*[:\-]?\s*$PHONE""", IGNORE)
    private val PHONE_AGENT = Regex("""\b(?:uddokta|agent)\s*[:\-]?\s*$PHONE""", IGNORE)

    /**
     * The reference is free text, so it ends only at a field that is unmistakably the next
     * one: "Fee Tk", "Balance Tk", "TrxID", "TxnID", a date, or a line break. A bare word such
     * as "fee" inside the reference ("Nov fee M10-04") does not end it.
     */
    private val REF = Regex(
        """\bref(?:erence)?\b\s*(?:no\b\.?)?\s*[:\-.#]?\s*(.*?)\s*(?=(?:[.,]\s*)?(?:(?:fee|balance|charge)\s*[:.]?\s*$CURRENCY|tr[xa]n?s?\s*\.?\s*id\b|txn\s*\.?\s*id\b|at\s+\d{1,2}/)|\r|\n|$)""",
        IGNORE,
    )

    private val DATE_TIME = Regex("""(\d{1,2}/\d{1,2}/\d{4})\s+(\d{1,2}:\d{2})""")
    private val DATE_FORMAT = DateTimeFormatter.ofPattern("d/M/yyyy H:mm", Locale.US)

    /** Sender IDs Android reports for the official services. Matched case-insensitively. */
    val OFFICIAL_SENDERS = setOf("bkash", "nagad")

    fun isOfficialSender(sender: String?): Boolean =
        sender?.trim()?.lowercase(Locale.US) in OFFICIAL_SENDERS

    fun detectProvider(sender: String?, body: String): MobileProvider? {
        val s = sender?.trim()?.lowercase(Locale.US).orEmpty()
        if (s.contains("bkash")) return MobileProvider.BKASH
        if (s.contains("nagad")) return MobileProvider.NAGAD
        // Pasted text without a sender: infer from vocabulary.
        val b = body.lowercase(Locale.US)
        return when {
            b.contains("bkash") || Regex("""\btrx\s*id\b""").containsMatchIn(b) -> MobileProvider.BKASH
            b.contains("nagad") || b.contains("uddokta") || Regex("""\btxn\s*id\b""").containsMatchIn(b) -> MobileProvider.NAGAD
            else -> null
        }
    }

    fun parse(sender: String?, rawBody: String): ParseResult {
        val body = normalizeWhitespace(rawBody)
        val provider = detectProvider(sender, body)
        if (body.isBlank()) return ParseResult.NotIncoming(provider, "Empty message")

        if (!INCOMING.containsMatchIn(body)) {
            val reason = if (OUTGOING_HINT.containsMatchIn(body)) "Outgoing or non-payment message" else "Not a money-received message"
            return ParseResult.NotIncoming(provider, reason)
        }

        if (PROMO_CREDIT.containsMatchIn(body)) {
            return ParseResult.NotIncoming(provider, "Cashback or promotional credit")
        }

        val amount = extractAmount(body)
        val trxId = TRX_ID.find(body)?.groupValues?.get(1)?.uppercase(Locale.US)
        val kind = classify(body)
        val phone = (PHONE_LABELLED.find(body) ?: PHONE_AGENT.find(body))
            ?.groupValues?.get(1)?.filter { it.isDigit() }
        val ref = extractRef(body)

        if (provider == null || amount == null || amount <= 0 || trxId == null) {
            val missing = buildList {
                if (provider == null) add("provider")
                if (amount == null || amount <= 0) add("amount")
                if (trxId == null) add("transaction ID")
            }.joinToString()
            return ParseResult.Incomplete(provider, amount, trxId, phone, ref, "Could not read $missing")
        }

        return ParseResult.Payment(
            provider = provider,
            kind = kind,
            amountPaisa = amount,
            trxId = trxId,
            senderPhone = phone,
            rawRef = ref,
            occurredAt = extractDateTime(body),
        )
    }

    private fun normalizeWhitespace(text: String): String =
        text.replace(' ', ' ')
            .replace(Regex("""[ \t]+"""), " ")
            .replace(Regex("""\r\n?"""), "\n")
            .trim()

    private fun classify(body: String): IncomingKind {
        val b = body.lowercase(Locale.US)
        return when {
            Regex("""cash\s*in""").containsMatchIn(b) -> IncomingKind.CASH_IN
            Regex("""received\s+payment|payment\s+received""").containsMatchIn(b) -> IncomingKind.MERCHANT_PAYMENT
            Regex("""you\s+have\s+received|money\s+received|received\s+money""").containsMatchIn(b) -> IncomingKind.SEND_MONEY
            else -> IncomingKind.UNKNOWN
        }
    }

    private fun extractAmount(body: String): Long? {
        AMOUNT_LABELLED.find(body)?.let { return Money.parseTaka(it.groupValues[1]) }
        AMOUNT_RECEIVED.find(body)?.let { return Money.parseTaka(it.groupValues[1]) }
        // Fallback: the first "Tk x" that is not a fee or balance figure.
        for (m in ANY_AMOUNT.findAll(body)) {
            val before = body.substring(maxOf(0, m.range.first - 14), m.range.first)
            if (NON_PRINCIPAL.containsMatchIn(before)) continue
            return Money.parseTaka(m.groupValues[1])
        }
        return null
    }

    private fun extractRef(body: String): String? {
        val raw = REF.find(body)?.groupValues?.get(1) ?: return null
        val cleaned = raw.trim().trim('.', ',', ':', ';', '-', ' ').trim()
        if (cleaned.isEmpty()) return null
        if (cleaned.equals("n/a", true) || cleaned.equals("na", true) || cleaned == "-") return null
        return cleaned.take(60)
    }

    private fun extractDateTime(body: String): LocalDateTime? {
        val m = DATE_TIME.find(body) ?: return null
        return try {
            LocalDateTime.parse("${m.groupValues[1]} ${m.groupValues[2]}", DATE_FORMAT)
        } catch (_: DateTimeParseException) {
            null
        }
    }
}
