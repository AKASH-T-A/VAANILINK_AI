package com.vaanilink.ai.transport.bluetooth

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothServerSocket
import android.bluetooth.BluetoothSocket
import android.os.SystemClock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import java.util.UUID

/**
 * Manages RFCOMM server socket listening (incoming connections) and client socket
 * connection establishment on IO dispatchers without blocking the main thread.
 */
class BluetoothConnection(
    private val scope: CoroutineScope,
    private val adapterProvider: () -> BluetoothAdapter?,
    private val hasConnectPermission: () -> Boolean,
    private val hasScanPermission: () -> Boolean,
    private val onConnected: (
        socket: BluetoothSocket,
        remoteName: String,
        remoteAddress: String,
        connectionTimeMs: Long,
        roleLabel: String
    ) -> Unit,
    private val onConnecting: (peerName: String) -> Unit,
    private val onError: (String) -> Unit
) {
    companion object {
        const val SERVICE_NAME = "VaaniLinkRFCOMM"
        val SERVICE_UUID: UUID = UUID.fromString("8a4d2c10-6b7e-4b92-9f4e-3d5c8b21a701")
    }

    private var serverSocket: BluetoothServerSocket? = null
    private var acceptJob: Job? = null
    private var connectJob: Job? = null

    @Volatile
    private var activeSocket: BluetoothSocket? = null

    @SuppressLint("MissingPermission")
    fun startAcceptServer() {
        val adapter = adapterProvider() ?: return
        if (!adapter.isEnabled || !hasConnectPermission()) return
        if (acceptJob?.isActive == true) return

        acceptJob = scope.launch(Dispatchers.IO) {
            var localServer: BluetoothServerSocket? = null
            try {
                localServer = adapter.listenUsingRfcommWithServiceRecord(SERVICE_NAME, SERVICE_UUID)
                serverSocket = localServer
                while (currentCoroutineContext().isActive && activeSocket == null) {
                    val acceptedStart = SystemClock.elapsedRealtime()
                    val socket = localServer.accept() ?: break
                    val elapsed = (SystemClock.elapsedRealtime() - acceptedStart).coerceAtLeast(1L)
                    activeSocket = socket
                    val remote = socket.remoteDevice
                    val name = safeRemoteName(remote)
                    val address = remote.address ?: "Unknown"
                    closeServerSocketOnly()
                    onConnected(socket, name, address, elapsed, "RFCOMM Server")
                    break
                }
            } catch (_: IOException) {
                // Socket closed or cancelled normally during shutdown/connect switch
            } catch (se: SecurityException) {
                onError("Bluetooth accept permission denied: ${se.message}")
            } finally {
                runCatching { localServer?.close() }
                if (serverSocket === localServer) {
                    serverSocket = null
                }
            }
        }
    }

    @SuppressLint("MissingPermission")
    fun connectToDevice(address: String, displayName: String) {
        val adapter = adapterProvider()
        if (adapter == null) {
            onError("Bluetooth hardware unavailable.")
            return
        }
        if (!adapter.isEnabled) {
            onError("Enable Bluetooth before connecting.")
            return
        }
        if (!hasConnectPermission()) {
            onError("Bluetooth connect permission is required.")
            return
        }

        connectJob?.cancel()
        closeActiveSocket()
        stopAcceptServer()
        onConnecting(displayName)

        connectJob = scope.launch(Dispatchers.IO) {
            val startedAt = SystemClock.elapsedRealtime()
            var candidateSocket: BluetoothSocket? = null
            try {
                if (hasScanPermission() && adapter.isDiscovering) {
                    adapter.cancelDiscovery()
                }
                val device: BluetoothDevice = adapter.getRemoteDevice(address)
                candidateSocket = device.createRfcommSocketToServiceRecord(SERVICE_UUID)
                candidateSocket.connect()

                val elapsed = (SystemClock.elapsedRealtime() - startedAt).coerceAtLeast(1L)
                activeSocket = candidateSocket
                val name = safeRemoteName(device).ifBlank { displayName }
                onConnected(candidateSocket, name, address, elapsed, "RFCOMM Client")
            } catch (ioe: IOException) {
                runCatching { candidateSocket?.close() }
                onError("Bluetooth connection failed: ${ioe.message ?: "Peer unreachable"}")
                withContext(Dispatchers.Main) {
                    startAcceptServer()
                }
            } catch (se: SecurityException) {
                runCatching { candidateSocket?.close() }
                onError("Bluetooth permission denied while connecting: ${se.message}")
            } catch (iae: IllegalArgumentException) {
                runCatching { candidateSocket?.close() }
                onError("Invalid Bluetooth device address: ${iae.message}")
            }
        }
    }

    fun stopAcceptServer() {
        acceptJob?.cancel()
        acceptJob = null
        closeServerSocketOnly()
    }

    fun closeActiveSocket() {
        connectJob?.cancel()
        connectJob = null
        val socket = activeSocket
        activeSocket = null
        runCatching { socket?.close() }
    }

    fun closeAll() {
        closeActiveSocket()
        stopAcceptServer()
    }

    private fun closeServerSocketOnly() {
        val srv = serverSocket
        serverSocket = null
        runCatching { srv?.close() }
    }

    @SuppressLint("MissingPermission")
    private fun safeRemoteName(device: BluetoothDevice): String {
        return try {
            if (hasConnectPermission()) {
                device.name?.takeIf { it.isNotBlank() } ?: device.address ?: "Bluetooth Peer"
            } else {
                device.address ?: "Bluetooth Peer"
            }
        } catch (_: SecurityException) {
            device.address ?: "Bluetooth Peer"
        }
    }
}
