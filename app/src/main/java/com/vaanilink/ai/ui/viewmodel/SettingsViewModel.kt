package com.vaanilink.ai.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.vaanilink.ai.BuildConfig
import com.vaanilink.ai.data.repository.SettingsRepository
import com.vaanilink.ai.domain.model.PermissionStatusItem
import com.vaanilink.ai.domain.model.ThemeMode
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

data class SettingsUiState(
    val themeMode: ThemeMode,
    val permissions: List<PermissionStatusItem>,
    val requiredRuntimePermissions: List<String>,
    val appVersion: String,
    val packageName: String
)

class SettingsViewModel(
    private val settingsRepository: SettingsRepository
) : ViewModel() {

    val uiState: StateFlow<SettingsUiState> = combine(
        settingsRepository.themeMode,
        settingsRepository.permissions
    ) { mode, perms ->
        SettingsUiState(
            themeMode = mode,
            permissions = perms,
            requiredRuntimePermissions = settingsRepository.requiredRuntimePermissions(),
            appVersion = "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
            packageName = BuildConfig.APPLICATION_ID
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = SettingsUiState(
            themeMode = settingsRepository.themeMode.value,
            permissions = settingsRepository.permissions.value,
            requiredRuntimePermissions = settingsRepository.requiredRuntimePermissions(),
            appVersion = "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
            packageName = BuildConfig.APPLICATION_ID
        )
    )

    fun setThemeMode(mode: ThemeMode) = settingsRepository.setThemeMode(mode)
    fun refreshPermissions() = settingsRepository.refreshPermissions()
}
