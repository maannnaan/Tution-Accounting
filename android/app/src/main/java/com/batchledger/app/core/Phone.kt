package com.batchledger.app.core

/** Bangladeshi mobile number helpers. Canonical form is 11 digits: 01XXXXXXXXX. */
object Phone {
    private val BD_MOBILE = Regex("^01[3-9]\\d{8}$")

    fun normalize(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        var digits = raw.filter { it.isDigit() }
        if (digits.startsWith("880")) digits = digits.substring(2)
        else if (digits.startsWith("88") && digits.length == 13) digits = digits.substring(2)
        if (digits.length == 10 && digits.startsWith("1")) digits = "0$digits"
        return digits.takeIf { BD_MOBILE.matches(it) }
    }

    fun isValid(raw: String?): Boolean = normalize(raw) != null

    /** 8801XXXXXXXXX: the format most Bangladeshi SMS gateways expect. */
    fun toInternational(raw: String): String? = normalize(raw)?.let { "88$it" }

    fun pretty(raw: String?): String {
        val n = normalize(raw) ?: return raw.orEmpty()
        return "${n.substring(0, 5)}-${n.substring(5)}"
    }
}
