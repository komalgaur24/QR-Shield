package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        ScanEntity::class,
        AuditEntryEntity::class,
        AuditCheckpointEntity::class,
        VerdictHistoryEntity::class,
        ListEntryEntity::class,
        TrustedSpotEntity::class,
    ],
    version = 3,
    exportSchema = false,
)
abstract class QRShieldDatabase : RoomDatabase() {
    abstract fun scanDao(): ScanDao
    abstract fun auditDao(): AuditDao
    abstract fun auditCheckpointDao(): AuditCheckpointDao
    abstract fun verdictHistoryDao(): VerdictHistoryDao
    abstract fun listEntryDao(): ListEntryDao
    abstract fun trustedSpotDao(): TrustedSpotDao

    companion object {
        @Volatile
        private var instance: QRShieldDatabase? = null

        fun getInstance(context: Context): QRShieldDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    QRShieldDatabase::class.java,
                    "qrshield_local.db",
                ).fallbackToDestructiveMigration(dropAllTables = true)
                    .build()
                    .also { instance = it }
            }
        }
    }
}
