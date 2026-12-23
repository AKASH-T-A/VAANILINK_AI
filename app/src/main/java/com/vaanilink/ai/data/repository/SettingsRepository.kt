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
                "Find Bluetooth devices",
                Manifest.permission.BLUETOOTH_SCAN,
                "Find phones near you using Bluetooth."
            )
            items += statusItem(
                "Connect with Bluetooth",
                Manifest.permission.BLUETOOTH_CONNECT,
                "Pair with another phone and exchange messages."
            )
            items += statusItem(
                "Make this phone visible",
                Manifest.permission.BLUETOOTH_ADVERTISE,
                "Let another phone find this phone over Bluetooth."
            )
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            items += statusItem(
                "Find Wi-Fi devices",
                Manifest.permission.NEARBY_WIFI_DEVICES,
                "Find nearby phones using Wi-Fi Direct."
            )
        }
        items += statusItem(
            "Nearby discovery access",
            Manifest.permission.ACCESS_FINE_LOCATION,
            "Android may require location access to find nearby devices."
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
