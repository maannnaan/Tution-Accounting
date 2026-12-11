package com.batchledger.app.sms

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.provider.Telephony
import androidx.core.content.ContextCompat
import com.batchledger.app.data.prefs.SettingsRepository
import com.batchledger.app.data.repository.SmsOutcome
import com.batchledger.app.data.repository.SmsRepository
import com.batchledger.app.domain.sms.MobileMoneyParser
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

data class ScanReport(val scanned: Int, val credited: Int, val queued: Int, val duplicates: Int)

/**
 * Re-reads recent bKash/Nagad SMS from the system inbox. Catches payments that arrived while
 * the app was force-stopped or the receiver was blocked by an aggressive battery manager.
 * Safe to run any time: every message passes the same trxId idempotency gate.
 */
@Singleton
class SmsInboxScanner @Inject constructor(
    @ApplicationContext private val context: Context,
    private val smsRepository: SmsRepository,
    private val settingsRepository: SettingsRepository,
) {
    fun hasPermission(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_SMS) == PackageManager.PERMISSION_GRANTED

    suspend fun scanRecent(days: Int): ScanReport = withContext(Dispatchers.IO) {
        if (!hasPermission()) return@withContext ScanReport(0, 0, 0, 0)
        val since = System.currentTimeMillis() - days * 24L * 60 * 60 * 1000
        val senders = MobileMoneyParser.OFFICIAL_SENDERS.toList()
        val placeholders = senders.joinToString(",") { "?" }
        val messages = mutableListOf<Triple<String, String, Long>>()
        context.contentResolver.query(
            Telephony.Sms.Inbox.CONTENT_URI,
            arrayOf(Telephony.Sms.ADDRESS, Telephony.Sms.BODY, Telephony.Sms.DATE),
            "LOWER(${Telephony.Sms.ADDRESS}) IN ($placeholders) AND ${Telephony.Sms.DATE} >= ?",
            (senders + since.toString()).toTypedArray(),
            "${Telephony.Sms.DATE} ASC",
        )?.use { c ->
            val iAddr = c.getColumnIndexOrThrow(Telephony.Sms.ADDRESS)
            val iBody = c.getColumnIndexOrThrow(Telephony.Sms.BODY)
            val iDate = c.getColumnIndexOrThrow(Telephony.Sms.DATE)
            while (c.moveToNext()) {
                messages += Triple(c.getString(iAddr).orEmpty(), c.getString(iBody).orEmpty(), c.getLong(iDate))
            }
        }
        var credited = 0
        var queued = 0
        var dup = 0
        for ((addr, body, date) in messages) {
            when (smsRepository.processIncoming(addr, body, date, trusted = true)) {
                is SmsOutcome.AutoVerified -> credited++
                is SmsOutcome.Quarantined, is SmsOutcome.NeedsReview -> queued++
                SmsOutcome.Duplicate -> dup++
                is SmsOutcome.Ignored -> Unit
            }
        }
        settingsRepository.setLastInboxScan(System.currentTimeMillis())
        ScanReport(messages.size, credited, queued, dup)
    }
}
