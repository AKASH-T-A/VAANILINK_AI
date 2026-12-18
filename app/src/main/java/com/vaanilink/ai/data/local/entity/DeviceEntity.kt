package com.vaanilink.ai.data.local.entity

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.vaanilink.ai.domain.model.DiscoveredDevice

@Entity(tableName = "devices")
data class DeviceEntity(
    @PrimaryKey val deviceKey: String,
    val address: String,
    val name: String,
    val transport: String,
    val isPairedOrSaved: Boolean,
    val isGroupOwner: Boolean?,
    val lastRssiDbm: Int?,
    val lastStatusLabel: String,
    val lastSeenMs: Long
) {
    companion object {
        fun fromDomainModel(device: DiscoveredDevice, timestampMs: Long): DeviceEntity = DeviceEntity(
            deviceKey = "${device.transport.name}_${device.address}",
            address = device.address,
            name = device.name,
            transport = device.transport.name,
            isPairedOrSaved = device.isPairedOrSaved,
            isGroupOwner = device.isGroupOwner,
            lastRssiDbm = device.rssiDbm,
            lastStatusLabel = device.statusLabel,
            lastSeenMs = timestampMs
        )
    }
}
