package com.batchledger.app.work

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/** Single place that decides how background work is queued, so policies stay consistent. */
@Singleton
class WorkScheduler @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private val wm: WorkManager get() = WorkManager.getInstance(context)
    private val online = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

    /** Called from the SMS receiver. Expedited, persisted by WorkManager so it survives process death. */
    fun processSms(sender: String, body: String, timestamp: Long) = enqueueSmsProcessing(context, sender, body, timestamp)

    /** Confirmation/reminder queue. Runs once online; APPEND keeps a dispatch queued behind a running one. */
    fun dispatchOutbox(delaySeconds: Long = 0) {
        val request = OneTimeWorkRequestBuilder<OutboxWorker>()
            .setConstraints(online)
            .setInitialDelay(delaySeconds, TimeUnit.SECONDS)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .build()
        wm.enqueueUniqueWork(OutboxWorker.UNIQUE, ExistingWorkPolicy.APPEND_OR_REPLACE, request)
    }

    /** Debounced sync: every edit resets a short timer, so a burst of edits causes one sync. */
    fun requestSync(delaySeconds: Long = 8) {
        val request = OneTimeWorkRequestBuilder<SyncWorker>()
            .setConstraints(online)
            .setInitialDelay(delaySeconds, TimeUnit.SECONDS)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 1, TimeUnit.MINUTES)
            .build()
        wm.enqueueUniqueWork(SyncWorker.UNIQUE_NOW, ExistingWorkPolicy.REPLACE, request)
    }

    fun syncNow() = requestSync(delaySeconds = 0)

    fun schedulePeriodic() {
        wm.enqueueUniquePeriodicWork(
            SyncWorker.UNIQUE_PERIODIC,
            ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<SyncWorker>(1, TimeUnit.HOURS).setConstraints(online).build(),
        )
        wm.enqueueUniquePeriodicWork(
            MaintenanceWorker.UNIQUE,
            ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<MaintenanceWorker>(6, TimeUnit.HOURS).build(),
        )
    }

    companion object {
        fun enqueueSmsProcessing(context: Context, sender: String, body: String, timestamp: Long) {
            val request = OneTimeWorkRequestBuilder<SmsProcessingWorker>()
                .setInputData(
                    workDataOf(
                        SmsProcessingWorker.KEY_SENDER to sender,
                        SmsProcessingWorker.KEY_BODY to body,
                        SmsProcessingWorker.KEY_TIMESTAMP to timestamp,
                    ),
                )
                .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
                .build()
            WorkManager.getInstance(context).enqueue(request)
        }
    }
}
