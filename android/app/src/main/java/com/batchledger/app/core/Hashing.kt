package com.batchledger.app.core

import java.security.MessageDigest

object Hashing {
    fun sha256(text: String): String =
        MessageDigest.getInstance("SHA-256").digest(text.toByteArray()).joinToString("") { "%02x".format(it) }
}
