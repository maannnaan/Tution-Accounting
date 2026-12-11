package com.batchledger.app.data.local

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import com.batchledger.app.data.local.dao.BatchDao
import com.batchledger.app.data.local.dao.ExpenseDao
import com.batchledger.app.data.local.dao.FeeRecordDao
import com.batchledger.app.data.local.dao.MetaDao
import com.batchledger.app.data.local.dao.OutboxDao
import com.batchledger.app.data.local.dao.SmsDao
import com.batchledger.app.data.local.dao.StudentDao
import com.batchledger.app.data.local.dao.TransactionDao
import com.batchledger.app.data.local.entity.BatchEntity
import com.batchledger.app.data.local.entity.ExpenseEntity
import com.batchledger.app.data.local.entity.FeeRecordEntity
import com.batchledger.app.data.local.entity.MetaEntity
import com.batchledger.app.data.local.entity.OutboxMessageEntity
import com.batchledger.app.data.local.entity.SmsMessageEntity
import com.batchledger.app.data.local.entity.StudentEntity
import com.batchledger.app.data.local.entity.TransactionEntity

@Database(
    entities = [
        BatchEntity::class,
        StudentEntity::class,
        FeeRecordEntity::class,
        TransactionEntity::class,
        ExpenseEntity::class,
        SmsMessageEntity::class,
        OutboxMessageEntity::class,
        MetaEntity::class,
    ],
    version = 1,
    exportSchema = true,
)
@TypeConverters(Converters::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun batchDao(): BatchDao
    abstract fun studentDao(): StudentDao
    abstract fun feeRecordDao(): FeeRecordDao
    abstract fun transactionDao(): TransactionDao
    abstract fun expenseDao(): ExpenseDao
    abstract fun smsDao(): SmsDao
    abstract fun outboxDao(): OutboxDao
    abstract fun metaDao(): MetaDao

    companion object {
        const val NAME = "batch_ledger.db"
    }
}
