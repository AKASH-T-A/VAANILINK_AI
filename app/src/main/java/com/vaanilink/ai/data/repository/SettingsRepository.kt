package com.vaanilink.ai.data.repository

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import com.vaanilink.ai.domain.model.PermissionStatusItem
import com.vaanilink.ai.domain.model.ThemeMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class SettingsRepository(private val context: Context) {

    private val prefs = context.getSharedPreferences("vaanilink_settings", Context.MODE_PRIVATE)

    private val _themeMode = MutableStateFlow(loadSavedTheme())
    val themeMode: StateFlow<ThemeMode> = _themeMode.asStateFlow()

    private val _permissions = MutableStateFlow(evaluatePermissions())
    val permissions: StateFlow<List<PermissionStatusItem>> = _permissions.asStateFlow()

    private fun loadSavedTheme(): ThemeMode {
        val raw = prefs.getString("theme_mode", ThemeMode.SYSTEM.name)
        return ThemeMode.entries.firstOrNull { it.name == raw } ?: ThemeMode.SYSTEM
    }

    fun setThemeMode(mode: ThemeMode) {
        _themeMode.value = mode
        prefs.edit { putString("theme_mode", mode.name) }
    }

    fun refreshPermissions() {
        _permissions.value = evaluatePermissions()
    }

    fun requiredRuntimePermissions(): List<String> {
        val perms = mutableListOf<String>()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            perms += Manifest.permission.BLUETOOTH_SCAN
            perms += Manifest.permission.BLUETOOTH_CONNECT
            perms += Manifest.permission.BLUETOOTH_ADVERTISE
        } else {
            perms += Manifest.permission.ACCESS_FINE_LOCATION
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            perms += Manifest.permission.NEARBY_WIFI_DEVICES
        }
        if (!perms.contains(Manifest.permission.ACCESS_FINE_LOCATION)) {
            perms += Manifest.permission.ACCESS_FINE_LOCATION
        }
        return perms.distinct()
    }

    private fun evaluatePermissions(): List<PermissionStatusItem> {
        val items = mutableListOf<PermissionStatusItem>()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            items += statusItem(
                "Bluetooth Scan",
                Manifest.permission.BLUETOOTH_SCAN,
                "Required on Android 12+ to discover nearby Bluetooth devices."
            )
            items += statusItem(
                "Bluetooth Connect",
                Manifest.permission.BLUETOOTH_CONNECT,
                "Required on Android 12+ to pair and open RFCOMM connections."
            )
            items += statusItem(
                "Bluetooth Advertise",
                Manifest.permission.BLUETOOTH_ADVERTISE,
                "Required on Android 12+ to accept incoming Bluetooth visibility."
            )
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            items += statusItem(
                "Nearby Wi-Fi Devices",
                Manifest.permission.NEARBY_WIFI_DEVICES,
                "Required on Android 13+ for Wi-Fi Direct peer discovery."
            )
        }
        items += statusItem(
            "Fine Location",
            Manifest.permission.ACCESS_FINE_LOCATION,
            "Required for Wi-Fi P2P and legacy Bluetooth device discovery."
        )
        return items
    }

    private fun statusItem(
        name: String,
        permission: String,
        description: String
    ): PermissionStatusItem {
        val granted = ContextCompat.checkSelfPermission(
            context,
            permission
        ) == PackageManager.PERMISSION_GRANTED
        return PermissionStatusItem(
            name = name,
            manifestPermission = permission,
            isGranted = granted,
            description = description
        )
    }
}
