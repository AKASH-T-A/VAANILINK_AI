package com.vaanilink.ai.transport.bluetooth

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import android.os.SystemClock
import androidx.core.content.ContextCompat
import com.vaanilink.ai.domain.model.DiscoveredDevice
import com.vaanilink.ai.domain.model.TransportType
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * Handles Bluetooth Classic peer discovery via BluetoothAdapter and system BroadcastReceivers,
 * including bonded devices, RSSI extraction when supplied by the radio, and discovery timing.
 */
class BluetoothDiscovery(
    private val context: Context,
    private val adapterProvider: () -> BluetoothAdapter?,
    private val onStateRefreshRequested: () -> Unit,
    private val onDiscoveryError: (String) -> Unit
) {
    private val _devices = MutableStateFlow<List<DiscoveredDevice>>(emptyList())
    val devices: StateFlow<List<DiscoveredDevice>> = _devices.asStateFlow()

    private val _isDiscovering = MutableStateFlow(false)
    val isDiscovering: StateFlow<Boolean> = _isDiscovering.asStateFlow()

    private val _lastDiscoveryTimeMs = MutableStateFlow<Long?>(null)
    val lastDiscoveryTimeMs: StateFlow<Long?> = _lastDiscoveryTimeMs.asStateFlow()

    private var discoveryStartElapsedMs: Long? = null
    private var receiverRegistered = false

    private val receiver = object : BroadcastReceiver() {
        @SuppressLint("MissingPermission")
        override fun onReceive(ctx: Context?, intent: Intent?) {
            when (intent?.action) {
                BluetoothAdapter.ACTION_STATE_CHANGED -> {
                    if (adapterProvider()?.isEnabled != true) {
                        _isDiscovering.value = false
                    }
                    onStateRefreshRequested()
                }
                BluetoothAdapter.ACTION_DISCOVERY_STARTED -> {
                    _isDiscovering.value = true
                    discoveryStartElapsedMs = SystemClock.elapsedRealtime()
                }
                BluetoothAdapter.ACTION_DISCOVERY_FINISHED -> {
                    _isDiscovering.value = false
                    discoveryStartElapsedMs?.let { startedAt ->
                        _lastDiscoveryTimeMs.value =
                            (SystemClock.elapsedRealtime() - startedAt).coerceAtLeast(1L)
                    }
                    discoveryStartElapsedMs = null
                    onStateRefreshRequested()
                }
                BluetoothDevice.ACTION_FOUND -> {
                    val device = extractBluetoothDevice(intent) ?: return
                    val rssi = intent.getShortExtra(BluetoothDevice.EXTRA_RSSI, Short.MIN_VALUE)
                        .toInt()
                        .takeIf { it != Short.MIN_VALUE.toInt() }
                    upsertDevice(device, rssi)
                }
                BluetoothDevice.ACTION_BOND_STATE_CHANGED -> {
                    val device = extractBluetoothDevice(intent) ?: return
                    upsertDevice(device, rssiDbm = null)
                }
            }
        }
    }

    fun register() {
        if (receiverRegistered) return
        val filter = IntentFilter().apply {
            addAction(BluetoothAdapter.ACTION_STATE_CHANGED)
            addAction(BluetoothAdapter.ACTION_DISCOVERY_STARTED)
            addAction(BluetoothAdapter.ACTION_DISCOVERY_FINISHED)
            addAction(BluetoothDevice.ACTION_FOUND)
            addAction(BluetoothDevice.ACTION_BOND_STATE_CHANGED)
        }
        ContextCompat.registerReceiver(
            context,
            receiver,
            filter,
            ContextCompat.RECEIVER_EXPORTED
        )
        receiverRegistered = true
    }

    fun unregister() {
        if (!receiverRegistered) return
        runCatching { context.unregisterReceiver(receiver) }
        receiverRegistered = false
    }

    @SuppressLint("MissingPermission")
    fun loadBondedDevices() {
        val adapter = adapterProvider() ?: return
        if (!hasConnectPermission() || !adapter.isEnabled) return
        try {
            val bonded = adapter.bondedDevices.orEmpty().map { btDevice ->
                DiscoveredDevice(
                    id = btDevice.address,
                    name = safeDeviceName(btDevice),
                    address = btDevice.address,
                    transport = TransportType.BLUETOOTH_CLASSIC,
                    isPairedOrSaved = true,
                    statusLabel = "Paired"
                )
            }
            _devices.update { existing ->
                val byAddress = existing.associateBy { it.address }.toMutableMap()
                bonded.forEach { item ->
                    val prev = byAddress[item.address]
                    byAddress[item.address] = if (prev != null) {
                        prev.copy(
                            name = item.name,
                            isPairedOrSaved = true,
                            statusLabel = if (prev.isConnected) "Connected" else "Paired"
                        )
                    } else {
                        item
                    }
                }
                byAddress.values.toList()
            }
        } catch (se: SecurityException) {
            onDiscoveryError("Missing Bluetooth connect permission: ${se.message}")
        }
    }

    @SuppressLint("MissingPermission")
    fun startDiscovery(): Boolean {
        val adapter = adapterProvider()
        if (adapter == null) {
            onDiscoveryError("Bluetooth hardware is not available on this device.")
            return false
        }
        if (!hasScanPermission() || !hasConnectPermission()) {
            onDiscoveryError("Bluetooth runtime permissions are required before scanning.")
            return false
        }
        if (!adapter.isEnabled) {
            onDiscoveryError("Bluetooth is turned off. Please enable Bluetooth in system settings.")
            return false
        }

        loadBondedDevices()
        return try {
            if (adapter.isDiscovering) {
                adapter.cancelDiscovery()
            }
            discoveryStartElapsedMs = SystemClock.elapsedRealtime()
            val started = adapter.startDiscovery()
            if (!started) {
                discoveryStartElapsedMs = null
                _isDiscovering.value = false
                onDiscoveryError("Bluetooth adapter declined startDiscovery().")
            } else {
                _isDiscovering.value = true
            }
            started
        } catch (se: SecurityException) {
            _isDiscovering.value = false
            onDiscoveryError("Bluetooth scan permission denied: ${se.message}")
            false
        }
    }

    @SuppressLint("MissingPermission")
    fun stopDiscovery() {
        val adapter = adapterProvider() ?: return
        if (!hasScanPermission()) return
        try {
            if (adapter.isDiscovering) {
                adapter.cancelDiscovery()
            }
        } catch (_: SecurityException) {
        } finally {
            _isDiscovering.value = false
        }
    }

    fun markConnectedDevice(address: String?, connected: Boolean) {
        _devices.update { list ->
            list.map { item ->
                if (address != null && item.address == address) {
                    item.copy(
                        isConnected = connected,
                        statusLabel = when {
                            connected -> "Connected"
                            item.isPairedOrSaved -> "Paired"
                            else -> "Discovered"
                        }
                    )
                } else if (connected) {
                    item.copy(
                        isConnected = false,
                        statusLabel = if (item.isPairedOrSaved) "Paired" else "Discovered"
                    )
                } else {
                    item
                }
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun upsertDevice(device: BluetoothDevice, rssiDbm: Int?) {
        val address = device.address ?: return
        val name = safeDeviceName(device)
        val paired = try {
            if (hasConnectPermission()) device.bondState == BluetoothDevice.BOND_BONDED else false
        } catch (_: SecurityException) {
            false
        }
        val firstDiscoveredElapsed = discoveryStartElapsedMs
        if (firstDiscoveredElapsed != null && _lastDiscoveryTimeMs.value == null) {
            _lastDiscoveryTimeMs.value =
                (SystemClock.elapsedRealtime() - firstDiscoveredElapsed).coerceAtLeast(1L)
        }

        _devices.update { current ->
            val index = current.indexOfFirst { it.address == address }
            val updated = DiscoveredDevice(
                id = address,
                name = name,
                address = address,
                transport = TransportType.BLUETOOTH_CLASSIC,
                isPairedOrSaved = paired,
                isConnected = if (index >= 0) current[index].isConnected else false,
                rssiDbm = rssiDbm ?: if (index >= 0) current[index].rssiDbm else null,
                statusLabel = when {
                    index >= 0 && current[index].isConnected -> "Connected"
                    paired -> "Paired"
                    else -> "Discovered"
                }
            )
            if (index >= 0) {
                current.toMutableList().apply { set(index, updated) }
            } else {
                current + updated
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun safeDeviceName(device: BluetoothDevice): String {
        return try {
            if (hasConnectPermission()) {
                device.name?.takeIf { it.isNotBlank() } ?: "Bluetooth Peer (${device.address})"
            } else {
                device.address ?: "Unknown Bluetooth Device"
            }
        } catch (_: SecurityException) {
            device.address ?: "Unknown Bluetooth Device"
        }
    }

    private fun extractBluetoothDevice(intent: Intent): BluetoothDevice? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
        }
    }

    fun hasScanPermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.BLUETOOTH_SCAN
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.ACCESS_FINE_LOCATION
            ) == PackageManager.PERMISSION_GRANTED
        }
    }

    fun hasConnectPermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.BLUETOOTH_CONNECT
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }
}
