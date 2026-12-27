package com.vaanilink.ai

import com.vaanilink.ai.sos.*

import android.app.Application
import androidx.core.content.edit
import android.os.Environment
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import com.vaanilink.ai.data.local.VaaniLinkDatabase
import com.vaanilink.ai.data.repository.SettingsRepository
import com.vaanilink.ai.data.repository.TelemetryRepository
import com.vaanilink.ai.data.repository.TransportRepository
import com.vaanilink.ai.ml.LinkSelectionEngine
import com.vaanilink.ai.transport.bluetooth.BluetoothManager
import com.vaanilink.ai.transport.wifidirect.WifiDirectManager
import com.vaanilink.ai.ui.viewmodel.AdaptiveLinkViewModel
import com.vaanilink.ai.ui.viewmodel.DashboardViewModel
import com.vaanilink.ai.ui.viewmodel.DiscoveryViewModel
import com.vaanilink.ai.ui.viewmodel.ExperimentViewModel
import com.vaanilink.ai.ui.viewmodel.MessagingViewModel
import com.vaanilink.ai.ui.viewmodel.MlAnalyticsViewModel
import com.vaanilink.ai.ui.viewmodel.NetworkMonitoringViewModel
import com.vaanilink.ai.ui.viewmodel.SettingsViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.io.File

class AppContainer(application: Application) {
    private val appContext = application.applicationContext
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    val database = VaaniLinkDatabase.getInstance(appContext)
    val telemetryRepository = TelemetryRepository(database)
    val settingsRepository = SettingsRepository(appContext)
    val linkSelectionEngine = LinkSelectionEngine()
    val bluetoothManager = BluetoothManager(appContext)
    val wifiDirectManager = WifiDirectManager(appContext)
    private val installationId = appContext.getSharedPreferences("identity", 0).let { preferences ->
        preferences.getString("id", null) ?: "vl-${java.util.UUID.randomUUID()}".also {
            preferences.edit { putString("id", it) }
        }
    }
    val transportRepository = TransportRepository(
        installationId = installationId,
        bluetoothManager = bluetoothManager,
        wifiDirectManager = wifiDirectManager,
        database = database,
        telemetryRepository = telemetryRepository,
        linkSelectionEngine = linkSelectionEngine
    )

    val sos = SosCoordinator(appScope, database.emergencyDao(), installationId,
        listOf(bluetoothManager, wifiDirectManager), transportRepository.activeTransport) { alert ->
        runCatching { appContext.showSos(alert) }
    }

    init {
        appScope.launch {
            linkSelectionEngine.initializeFromAssets(appContext)
        }
    }

    fun release() {
        transportRepository.release()
        linkSelectionEngine.close()
        appScope.cancel()
    }

    private val exportDirProvider: () -> File = {
        val docsDir = appContext.getExternalFilesDir(Environment.DIRECTORY_DOCUMENTS)
        File(docsDir ?: appContext.filesDir, "vaanilink_exports")
    }

    val viewModelFactory: ViewModelProvider.Factory = object : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return when {
                modelClass.isAssignableFrom(DashboardViewModel::class.java) ->
                    DashboardViewModel(transportRepository) as T
                modelClass.isAssignableFrom(DiscoveryViewModel::class.java) ->
                    DiscoveryViewModel(transportRepository) as T
                modelClass.isAssignableFrom(MessagingViewModel::class.java) ->
                    MessagingViewModel(transportRepository) as T
                modelClass.isAssignableFrom(AdaptiveLinkViewModel::class.java) ->
                    AdaptiveLinkViewModel(transportRepository) as T
                modelClass.isAssignableFrom(NetworkMonitoringViewModel::class.java) ->
                    NetworkMonitoringViewModel(
                        repository = transportRepository,
                        telemetryRepository = telemetryRepository,
                        exportDirectoryProvider = exportDirProvider
                    ) as T
                modelClass.isAssignableFrom(MlAnalyticsViewModel::class.java) ->
                    MlAnalyticsViewModel(transportRepository) as T
                modelClass.isAssignableFrom(ExperimentViewModel::class.java) ->
                    ExperimentViewModel(
                        repository = transportRepository,
                        exportDirectoryProvider = exportDirProvider
                    ) as T
                modelClass.isAssignableFrom(SettingsViewModel::class.java) ->
                    SettingsViewModel(settingsRepository) as T
                else -> throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
            }
        }
    }
}

class VaaniLinkApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}
