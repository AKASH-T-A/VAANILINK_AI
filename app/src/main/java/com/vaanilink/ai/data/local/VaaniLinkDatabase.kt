package com.vaanilink.ai.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.vaanilink.ai.data.local.dao.DeviceDao
import com.vaanilink.ai.data.local.dao.ExperimentDao
import com.vaanilink.ai.data.local.dao.ExperimentTrialDao
import com.vaanilink.ai.data.local.dao.MLPredictionDao
import com.vaanilink.ai.data.local.dao.MessageDao
import com.vaanilink.ai.data.local.dao.NetworkMeasurementDao
import com.vaanilink.ai.data.local.dao.TransmissionHistoryDao
import com.vaanilink.ai.data.local.entity.DeviceEntity
import com.vaanilink.ai.data.local.entity.ExperimentEntity
import com.vaanilink.ai.data.local.entity.ExperimentTrialEntity
import com.vaanilink.ai.data.local.entity.MLPredictionEntity
import com.vaanilink.ai.data.local.entity.MessageEntity
import com.vaanilink.ai.data.local.entity.NetworkMeasurementEntity
import com.vaanilink.ai.data.local.entity.TransmissionHistoryEntity

@Database(
    entities = [
        MessageEntity::class,
        DeviceEntity::class,
        NetworkMeasurementEntity::class,
        MLPredictionEntity::class,
        ExperimentEntity::class,
        ExperimentTrialEntity::class,
        TransmissionHistoryEntity::class, EmergencyAlert::class, EmergencyContact::class
    ],
    version = 5,
    exportSchema = false
)
abstract class VaaniLinkDatabase : RoomDatabase() {
    abstract fun emergencyDao(): EmergencyDao
    abstract fun messageDao(): MessageDao
    abstract fun deviceDao(): DeviceDao
    abstract fun networkMeasurementDao(): NetworkMeasurementDao
    abstract fun mlPredictionDao(): MLPredictionDao
    abstract fun experimentDao(): ExperimentDao
    abstract fun experimentTrialDao(): ExperimentTrialDao
    abstract fun transmissionHistoryDao(): TransmissionHistoryDao

    companion object {
        @Volatile
        private var INSTANCE: VaaniLinkDatabase? = null

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE experiments ADD COLUMN targetDeviceName TEXT")
                db.execSQL("ALTER TABLE experiments ADD COLUMN targetDeviceAddress TEXT")
                db.execSQL("ALTER TABLE experiments ADD COLUMN maxDurationSeconds INTEGER")
                db.execSQL("ALTER TABLE experiments ADD COLUMN status TEXT NOT NULL DEFAULT 'COMPLETED'")
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS experiment_trials (
                        trialId TEXT NOT NULL PRIMARY KEY,
                        experimentId TEXT NOT NULL,
                        trialIndex INTEGER NOT NULL,
                        experimentMode TEXT NOT NULL,
                        actualTransport TEXT NOT NULL,
                        bluetoothAvailable INTEGER NOT NULL,
                        wifiDirectAvailable INTEGER NOT NULL,
                        bluetoothDiscoveryTimeMs INTEGER,
                        wifiDirectDiscoveryTimeMs INTEGER,
                        bluetoothConnectionTimeMs INTEGER,
                        wifiDirectConnectionTimeMs INTEGER,
                        bluetoothLatencyMs INTEGER,
                        wifiDirectLatencyMs INTEGER,
                        bluetoothThroughputKbps REAL,
                        wifiDirectThroughputKbps REAL,
                        bluetoothRssiDbm INTEGER,
                        wifiDirectRssiDbm INTEGER,
                        messageSizeBytes INTEGER NOT NULL,
                        preferredLink TEXT NOT NULL,
                        sendDurationMs INTEGER,
                        ackLatencyMs INTEGER,
                        achievedThroughputKbps REAL,
                        connectionOverheadMs INTEGER,
                        retryCount INTEGER NOT NULL,
                        delivered INTEGER NOT NULL,
                        timestampMs INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("DROP TABLE IF EXISTS ml_predictions")
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS ml_predictions (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        modelName TEXT NOT NULL,
                        modelVersion TEXT NOT NULL,
                        selectedModel TEXT NOT NULL,
                        predictedTransport TEXT NOT NULL,
                        confidencePercent REAL,
                        decisionTreeOutput TEXT,
                        randomForestOutput TEXT,
                        inferenceTimeMs REAL,
                        isFallback INTEGER NOT NULL,
                        messageSizeBytes INTEGER NOT NULL,
                        bluetoothLatencyMs INTEGER,
                        wifiDirectLatencyMs INTEGER,
                        linkedMessageId TEXT,
                        actualTransport TEXT,
                        actualDelivered INTEGER,
                        predictionMatchedActual INTEGER,
                        timestampMs INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
            }
        }

        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE messages ADD COLUMN recoveryNote TEXT")
            }
        }

        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("""CREATE TABLE emergency_alerts (
                    alertId TEXT NOT NULL PRIMARY KEY, senderId TEXT NOT NULL, recipientId TEXT NOT NULL,
                    message TEXT NOT NULL, timestamp INTEGER NOT NULL, latitude REAL, longitude REAL, accuracy REAL,
                    deliveryStatus TEXT NOT NULL, transportUsed TEXT, acknowledgementStatus INTEGER NOT NULL,
                    received INTEGER NOT NULL, alertType TEXT NOT NULL, token INTEGER NOT NULL, attempts INTEGER NOT NULL)""")
                db.execSQL("""CREATE TABLE emergency_contacts (
                    number TEXT NOT NULL PRIMARY KEY, name TEXT NOT NULL, preferred INTEGER NOT NULL)""")
            }
        }

        fun getInstance(context: Context): VaaniLinkDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    VaaniLinkDatabase::class.java,
                    "vaanilink_ai.db"
                )
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5)
                    .build()
                    .also { INSTANCE = it }
            }
        }

        fun inMemory(context: Context): VaaniLinkDatabase {
            return Room.inMemoryDatabaseBuilder(
                context.applicationContext,
                VaaniLinkDatabase::class.java
            ).allowMainThreadQueries().build()
        }
    }
}
