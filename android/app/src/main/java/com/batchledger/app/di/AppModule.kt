package com.batchledger.app.di

import android.content.Context
import androidx.room.Room
import androidx.work.WorkManager
import com.batchledger.app.BuildConfig
import com.batchledger.app.data.local.AppDatabase
import com.batchledger.app.data.local.dao.BatchDao
import com.batchledger.app.data.local.dao.ExpenseDao
import com.batchledger.app.data.local.dao.FeeRecordDao
import com.batchledger.app.data.local.dao.MetaDao
import com.batchledger.app.data.local.dao.OutboxDao
import com.batchledger.app.data.local.dao.SmsDao
import com.batchledger.app.data.local.dao.StudentDao
import com.batchledger.app.data.local.dao.TransactionDao
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import java.util.concurrent.TimeUnit
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {
    @Provides
    @Singleton
    fun database(@ApplicationContext context: Context): AppDatabase =
        Room.databaseBuilder(context, AppDatabase::class.java, AppDatabase.NAME)
            // Schema v1. Future versions must ship Migration objects; never destructive for a ledger.
            .build()

    @Provides fun batchDao(db: AppDatabase): BatchDao = db.batchDao()
    @Provides fun studentDao(db: AppDatabase): StudentDao = db.studentDao()
    @Provides fun feeRecordDao(db: AppDatabase): FeeRecordDao = db.feeRecordDao()
    @Provides fun transactionDao(db: AppDatabase): TransactionDao = db.transactionDao()
    @Provides fun expenseDao(db: AppDatabase): ExpenseDao = db.expenseDao()
    @Provides fun smsDao(db: AppDatabase): SmsDao = db.smsDao()
    @Provides fun outboxDao(db: AppDatabase): OutboxDao = db.outboxDao()
    @Provides fun metaDao(db: AppDatabase): MetaDao = db.metaDao()
}

@Module
@InstallIn(SingletonComponent::class)
object NetworkModule {
    @Provides
    @Singleton
    fun json(): Json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
        encodeDefaults = true
    }

    @Provides
    @Singleton
    fun okHttp(): OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .writeTimeout(45, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .apply {
            if (BuildConfig.DEBUG) {
                addInterceptor(HttpLoggingInterceptor().apply { level = HttpLoggingInterceptor.Level.BASIC })
            }
        }
        .build()
}

@Module
@InstallIn(SingletonComponent::class)
object WorkModule {
    @Provides
    fun workManager(@ApplicationContext context: Context): WorkManager = WorkManager.getInstance(context)
}
