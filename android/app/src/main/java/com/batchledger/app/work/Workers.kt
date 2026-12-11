package com.batchledger.app.work

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import com.batchledger.app.data.remote.BackendNotConfiguredException
import com.batchledger.app.data.repository.AccountingRepository
import com.batchledger.app.data.repository.MessagingRepository
import com.batchledger.app.data.repository.SmsRepository
import com.batchledger.app.data.repository.SyncRepository
import com.batchledger.app.notification.Notifier
import com.batchledger.app.sms.SmsInboxScanner
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import retrofit2.HttpException
import java.io.IOException

/** Parses and books one incoming bKash/Nagad SMS handed over by [com.batchledger.app.sms.SmsBroadcastReceiver]. */
@HiltWorker
class SmsProcessingWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val smsRepository: SmsRepository,
    private val notifier: Notifier,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val sender = inputData.getString(KEY_SENDER) ?: return Result.failure()
        val body = inputData.getString(KEY_BODY) ?: return Result.failure()
        val timestamp = inputData.getLong(KEY_TIMESTAMP, System.currentTimeMillis())
        return try {
            val outcome = smsRepository.processIncoming(sender, body, timestamp, trusted = true)
            notifier.notifySmsOutcome(outcome)
            Result.success()
        } catch (e: Exception) {
            if (runAttemptCount < 3) Result.retry() else Result.failure()
        }
    }

    /** Only used on Android 11 and older, where expedited work runs as a short foreground service. */
    override suspend fun getForegroundInfo(): ForegroundInfo = notifier.processingForegroundInfo()

    companion object {
        const val KEY_SENDER = "sender"
        const val KEY_BODY = "body"
        const val KEY_TIMESTAMP = "timestamp"
    }
}

/** Sends queued guardian messages through the backend gateway. */
@HiltWorker
class OutboxWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val messaging: MessagingRepository,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result = try {
        val report = messaging.dispatchPending()
        if (report.shouldRetry && runAttemptCount < MessagingRepository.MAX_AUTO_ATTEMPTS) Result.retry() else Result.success()
    } catch (e: BackendNotConfiguredException) {
        Result.success()
    } catch (e: IOException) {
        Result.retry()
    }

    companion object {
        const val UNIQUE = "outbox-dispatch"
    }
}

@HiltWorker
class SyncWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val sync: SyncRepository,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result = try {
        sync.sync()
        Result.success()
    } catch (e: BackendNotConfiguredException) {
        Result.success() // offline-only install: nothing to do
    } catch (e: IOException) {
        Result.retry()
    } catch (e: HttpException) {
        if (e.code() >= 500 || e.code() == 429) Result.retry() else Result.failure()
    }

    companion object {
        const val UNIQUE_NOW = "sync-now"
        const val UNIQUE_PERIODIC = "sync-periodic"
    }
}

/**
 * Safety net that runs every few hours even if the app is never opened: accrues the new
 * month's fees, re-scans the SMS inbox for payments missed while the app was force-stopped,
 * and retries undelivered confirmations.
 */
@HiltWorker
class MaintenanceWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val accounting: AccountingRepository,
    private val scanner: SmsInboxScanner,
    private val scheduler: WorkScheduler,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        accounting.accrueAll()
        runCatching { scanner.scanRecent(days = 3) }
        scheduler.dispatchOutbox()
        return Result.success()
    }

    companion object {
        const val UNIQUE = "maintenance"
    }
}
