package com.batchledger.app.sms

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Telephony
import com.batchledger.app.domain.sms.MobileMoneyParser
import com.batchledger.app.work.WorkScheduler

/**
 * Listens for SMS_RECEIVED (declared in the manifest, so it works with the app closed) and
 * hands official bKash/Nagad messages to WorkManager.
 *
 * Why not parse here: onReceive has ~10 s and runs on the main thread. Persisting the message
 * as expedited work returns immediately, survives the process being killed, and retries.
 *
 * Security: the manifest guards this receiver with android.permission.BROADCAST_SMS, so only
 * the telephony stack can deliver to it, and only the official alphanumeric sender IDs are
 * accepted. A phone number cannot appear as "bKash", so a forged SMS from a parent's phone is
 * never processed.
 */
class SmsBroadcastReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION) return
        val parts = Telephony.Sms.Intents.getMessagesFromIntent(intent) ?: return
        if (parts.isEmpty()) return

        // A long SMS arrives as several PDUs: stitch parts from the same sender together.
        parts.filterNotNull()
            .groupBy { it.originatingAddress ?: it.displayOriginatingAddress.orEmpty() }
            .forEach { (sender, messages) ->
                if (!MobileMoneyParser.isOfficialSender(sender)) return@forEach
                val body = messages.joinToString("") { it.messageBody.orEmpty() }
                val timestamp = messages.minOf { it.timestampMillis }.takeIf { it > 0 } ?: System.currentTimeMillis()
                WorkScheduler.enqueueSmsProcessing(context, sender, body, timestamp)
            }
    }
}
