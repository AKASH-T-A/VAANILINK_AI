package com.vaanilink.ai.data.local

import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "emergency_alerts")
data class EmergencyAlert(
    @PrimaryKey val alertId: String,
    val senderId: String,
    val recipientId: String,
    val message: String,
    val timestamp: Long,
    val latitude: Double? = null,
    val longitude: Double? = null,
    val accuracy: Double? = null,
    val deliveryStatus: String = "Created",
    val transportUsed: String? = null,
    val acknowledgementStatus: Boolean = false,
    val received: Boolean = false,
    val alertType: String = "EMERGENCY_SOS",
    val token: Long,
    val attempts: Int = 0
)

@Entity(tableName = "emergency_contacts")
data class EmergencyContact(
    @PrimaryKey val number: String,
    val name: String,
    val preferred: Boolean = false
)

@Dao
interface EmergencyDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(alert: EmergencyAlert): Long

    @Query("SELECT * FROM emergency_alerts WHERE alertId = :id")
    suspend fun get(id: String): EmergencyAlert?

    @Query("SELECT * FROM emergency_alerts ORDER BY timestamp DESC")
    fun history(): Flow<List<EmergencyAlert>>

    @Query("UPDATE emergency_alerts SET deliveryStatus=:status WHERE alertId=:id AND received=0 AND acknowledgementStatus=0 AND deliveryStatus!='Cancelled'")
    suspend fun status(id: String, status: String): Int

    @Query("UPDATE emergency_alerts SET deliveryStatus='Sending', transportUsed=:link, attempts=attempts+1 WHERE alertId=:id AND received=0 AND acknowledgementStatus=0 AND deliveryStatus!='Cancelled' AND attempts<6")
    suspend fun attempting(id: String, link: String): Int

    @Query("UPDATE emergency_alerts SET deliveryStatus='Acknowledged', acknowledgementStatus=1, transportUsed=:link WHERE alertId=:id AND recipientId=:peer AND token=:token AND received=0 AND attempts>0 AND deliveryStatus!='Cancelled' AND acknowledgementStatus=0")
    suspend fun acknowledge(id: String, peer: String, token: Long, link: String): Int

    @Query("UPDATE emergency_alerts SET deliveryStatus='Cancelled' WHERE alertId=:id")
    suspend fun cancel(id: String)

    @Query("UPDATE emergency_alerts SET deliveryStatus='Status unknown' WHERE received=0 AND deliveryStatus IN ('Created','Sending')")
    suspend fun interrupted()

    @Query("SELECT * FROM emergency_contacts ORDER BY preferred DESC, name COLLATE NOCASE")
    fun contacts(): Flow<List<EmergencyContact>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun save(contact: EmergencyContact)

    @Delete suspend fun remove(contact: EmergencyContact)
}
