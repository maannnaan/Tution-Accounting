package com.batchledger.app.notification

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.ForegroundInfo
import com.batchledger.app.MainActivity
import com.batchledger.app.R
import com.batchledger.app.core.Money
import com.batchledger.app.data.repository.SmsOutcome
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class Notifier @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    companion object {
        const val CHANNEL_PAYMENTS = "payments"
        const val CHANNEL_REVIEW = "review"
        const val CHANNEL_BACKGROUND = "background"
        const val EXTRA_OPEN_STUDENT = "open_student"
        const val EXTRA_OPEN_SMS_INBOX = "open_sms_inbox"
        private const val FOREGROUND_ID = 7001
    }

    fun createChannels() {
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannels(
            listOf(
                NotificationChannel(CHANNEL_PAYMENTS, "Verified payments", NotificationManager.IMPORTANCE_DEFAULT).apply {
                    description = "bKash/Nagad payments credited automatically"
                },
                NotificationChannel(CHANNEL_REVIEW, "Payments needing review", NotificationManager.IMPORTANCE_HIGH).apply {
                    description = "Payments whose reference did not match a student"
                },
                NotificationChannel(CHANNEL_BACKGROUND, "Background processing", NotificationManager.IMPORTANCE_MIN),
            ),
        )
    }

    private fun canPost(): Boolean =
        Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    private fun intent(extraKey: String, extraValue: String, requestCode: Int): PendingIntent {
        val i = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(extraKey, extraValue)
        }
        return PendingIntent.getActivity(context, requestCode, i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    /** The only place notifications are posted; the permission is checked right here. */
    @SuppressLint("MissingPermission")
    private fun post(id: Int, n: Notification) {
        if (!canPost()) return
        runCatching { NotificationManagerCompat.from(context).notify(id, n) }
    }

    fun notifySmsOutcome(outcome: SmsOutcome) {
        when (outcome) {
            is SmsOutcome.AutoVerified -> {
                val tx = outcome.tx
                val n = NotificationCompat.Builder(context, CHANNEL_PAYMENTS)
                    .setSmallIcon(R.drawable.ic_stat_payment)
                    .setContentTitle("${Money.format(tx.amountPaisa)} received · ${tx.channel.label}")
                    .setContentText("${outcome.studentName} (${outcome.refCode}) · Receipt ${tx.receiptNo}")
                    .setContentIntent(intent(EXTRA_OPEN_STUDENT, tx.studentId, tx.id.hashCode()))
                    .setAutoCancel(true)
                    .build()
                post(tx.id.hashCode(), n)
            }
            is SmsOutcome.Quarantined -> {
                val n = NotificationCompat.Builder(context, CHANNEL_REVIEW)
                    .setSmallIcon(R.drawable.ic_stat_payment)
                    .setContentTitle("Unmatched ${outcome.provider.label} payment ${Money.format(outcome.amountPaisa)}")
                    .setContentText(outcome.reason + " · Tap to assign")
                    .setStyle(NotificationCompat.BigTextStyle().bigText(outcome.reason + "\nTap to assign it to a student."))
                    .setPriority(NotificationCompat.PRIORITY_HIGH)
                    .setContentIntent(intent(EXTRA_OPEN_SMS_INBOX, outcome.smsId, outcome.smsId.hashCode()))
                    .setAutoCancel(true)
                    .build()
                post(outcome.smsId.hashCode(), n)
            }
            is SmsOutcome.NeedsReview -> {
                val n = NotificationCompat.Builder(context, CHANNEL_REVIEW)
                    .setSmallIcon(R.drawable.ic_stat_payment)
                    .setContentTitle("Payment SMS needs review")
                    .setContentText(outcome.reason)
                    .setContentIntent(intent(EXTRA_OPEN_SMS_INBOX, outcome.smsId, outcome.smsId.hashCode()))
                    .setAutoCancel(true)
                    .build()
                post(outcome.smsId.hashCode(), n)
            }
            SmsOutcome.Duplicate, is SmsOutcome.Ignored -> Unit
        }
    }

    fun processingForegroundInfo(): ForegroundInfo {
        val n = NotificationCompat.Builder(context, CHANNEL_BACKGROUND)
            .setSmallIcon(R.drawable.ic_stat_payment)
            .setContentTitle("Checking payment SMS…")
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .setOngoing(true)
            .build()
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(FOREGROUND_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            ForegroundInfo(FOREGROUND_ID, n)
        }
    }
}
