package com.batchledger.app.domain.engine

object MessageTemplates {
    const val DEFAULT_CONFIRMATION =
        "Payment Received! Student: {name} (ID: {ref}), Batch: {batch}, Paid: Tk {amount}, Due: Tk {due}, TrxID: {trxid}, Date: {date}. Thank you."

    const val DEFAULT_REMINDER =
        "Dear Guardian, fee of Tk {due} is due for {name} (ID: {ref}), {batch}, up to {month}. Please Send Money to bKash/Nagad {bkash} with Reference: {ref}. - {center}"

    const val DEFAULT_INSTRUCTIONS =
        "Assalamu Alaikum. To pay {name}'s fee, Send Money to bKash {bkash} or Nagad {nagad} and write Reference: {ref}. You will get an automatic confirmation SMS. - {center}"

    val PLACEHOLDERS = listOf("name", "ref", "batch", "amount", "due", "advance", "trxid", "receipt", "date", "month", "center", "bkash", "nagad")

    private val TOKEN = Regex("\\{([a-zA-Z]+)\\}")

    fun render(template: String, values: Map<String, String>): String =
        TOKEN.replace(template) { m -> values[m.groupValues[1].lowercase()] ?: m.value }
            .replace(Regex("[ \\t]{2,}"), " ")
            .trim()

    /** GSM-7 messages fit 160 chars per part; anything else (e.g. Bangla) is UCS-2 at 70. */
    fun smsParts(text: String): Int {
        val unicode = text.any { it.code > 127 }
        val single = if (unicode) 70 else 160
        val multi = if (unicode) 67 else 153
        return if (text.length <= single) 1 else (text.length + multi - 1) / multi
    }
}
