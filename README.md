# VaaniLink AI

**ML-Based Adaptive Wi-Fi Direct and Bluetooth Classic Peer-to-Peer Messaging for Android**

> *Connect Beyond the Internet.*

## Current Implemented Scope (Phases 1–12)
- **Phase 1 — App Foundation & Material 3 UI**:
  - 9 Jetpack Compose screens: Splash, Home Dashboard, Device Discovery, Messaging, Adaptive Link Selection, Network Monitoring, ML Analytics, Experiment Mode, and Settings.
  - Navy Blue / Royal Blue / Violet / White / Subtle Grey color system with Light, Dark, and System theme modes.
  - MVVM architecture with `TransportRepository` as single source of truth.
- **Phase 2 — Real Bluetooth Classic Communication**:
  - Hardware & adapter state detection, runtime permission handling (API 26–36), nearby discovery + bonded peers, RFCOMM `BluetoothServerSocket`/`BluetoothSocket` connections, framed bidirectional messaging, delivery ACKs, disconnection monitoring, and discovery/connection timing.
- **Phase 3 — Real Wi-Fi Direct Communication**:
  - `WifiP2pManager` + `Channel` lifecycle, hardware checks, `BroadcastReceiver` peer/connection/state listeners, independent peer discovery alongside Bluetooth, Group Owner (`ServerSocket`) & Client (`Socket`) negotiation, framed bidirectional TCP messaging, delivery ACKs, and discovery/connection timing.
- **Phase 4 — Unified Messaging & Acknowledgement System**:
  - Common `MessageManager`, `MessageDispatcher`, `MessageRepository`, `MessageProtocol`, and `AcknowledgementManager` supporting structured 8-field packets, validation, deduplication, ACK timeouts, controlled retries, delivery status updates, and transport indicators in chat bubbles.
- **Phase 5 — Room Database & Network Performance Monitoring**:
  - Room entities (`MessageEntity`, `DeviceEntity`, `NetworkMeasurementEntity`, `MLPredictionEntity`, `ExperimentEntity`, `ExperimentTrialEntity`, `TransmissionHistoryEntity`), DAOs, `VaaniLinkDatabase` (`v2`), `TelemetryRepository`, and `CsvExporter`.
  - Live and historical telemetry in `NetworkMonitoringScreen` with explicit `"Unavailable"` states for missing metrics and one-tap CSV export.
- **Phase 6 — Experiment Mode & Dataset Collection**:
  - `ExperimentManager` and `LinkSelectionPolicy` supporting Bluetooth Only, Wi-Fi Direct Only, Rule-Based Selection, and Adaptive ML (pending ML phase).
  - Pre-transmission feature snapshots (zero future outcome leakage), repeated payload trials, Room persistence, and 14-column ML dataset CSV export (`vaanilink_ml_dataset_*.csv`).
- **Phase 7 — Machine Learning Model Development (`VaaniLink_ML/`)**:
  - Python `3.12` + Scikit-learn pipeline for preprocessing, leakage prevention, Decision Tree & Random Forest training, 5 evaluation visualizations, and ONNX export + parity verification.
  - See [VaaniLink_ML/README.md](VaaniLink_ML/README.md) for setup and training instructions once real experimental CSVs are collected.
- **Phase 8 — Android ML Integration**:
  - On-device ONNX Runtime (`1.20.0`) inference via `FeatureExtractor`, `DecisionTreeModel`, `RandomForestModel`, `LinkSelectionEngine`, and `ModelEvaluator`.
  - Shows honest `"ML Unavailable — Rule-Based Fallback"` state until real trained `.onnx` models are copied into `app/src/main/assets/ml/`, and logs prediction vs actual transmission outcomes in Room.
- **Phase 9 — Complete Adaptive Communication Engine**:
  - `AdaptiveCommunicationEngine` supporting `Adaptive ML`, `Bluetooth Only`, `Wi-Fi Direct Only`, and `Rule-Based` modes with live availability validation and strictly factual metric explanations.
  - Automated ACK-timeout recording, controlled retries, and duplicate-safe alternate-link recovery across Bluetooth Classic and Wi-Fi Direct.
- **Phase 10 — ML & Network Performance Analytics Dashboard**:
  - `AnalyticsAggregator` and interactive `MlAnalyticsScreen` comparing Fixed Bluetooth, Fixed Wi-Fi Direct, Rule-Based, Decision Tree, and Random Forest across 7 Compose charts and 6 filters (Experiment ID, Date, Device, Message Size, Transport, Model).
- **Phase 11 — Complete QA Testing & Debugging**:
  - Full codebase audit, Android Lint verification, socket `SO_REUSEADDR` & async IO ONNX initialization fixes, Room v1→v4 migration & lifecycle QA tests (`23/23` Android/JVM + `4/4` Python ML tests), and `TESTING_REPORT.md`.
- **Phase 12 — Finalisation & Academic Documentation**:
  - Responsive navigation bar polish, debug/release APK generation, Android manifest/API compatibility verification, complete academic project report with DFD/UML/ERD diagrams, and 11-step physical-device demonstration script (`ACADEMIC_PROJECT_DOCUMENTATION.md`).

## Building & Running
Set `JAVA_HOME` to Android Studio's JBR (JDK 21) if your system default `java` is Java 8:

```powershell
$env:JAVA_HOME = "C:\Program Files\Android\Android Studio\jbr"
.\gradlew.bat assembleDebug testDebugUnitTest
```

Install the generated debug APK (`app/build/outputs/apk/debug/app-debug.apk`) onto two physical Android smartphones (Android 8.0+ / API 26+) to test live Bluetooth Classic and Wi-Fi Direct peer discovery and messaging.

## Documentation
- [ACADEMIC_PROJECT_DOCUMENTATION.md](ACADEMIC_PROJECT_DOCUMENTATION.md) — Complete academic report (Abstract, DFD, UML, ERD, ML & 11-step demo sequence)
- [PROJECT_ARCHITECTURE.md](PROJECT_ARCHITECTURE.md)
- [DEVELOPMENT_PROGRESS.md](DEVELOPMENT_PROGRESS.md)
- [TESTING_REPORT.md](TESTING_REPORT.md)

## Nearby Emergency SOS

Open **Home > SOS**. Connect to a trusted phone running an SOS-capable build via **Find nearby devices**, return to SOS, and choose one recipient. Optionally include a one-time location. Wait three seconds and explicitly confirm. No alert is sent by the countdown. A receipt means the receiving app stored the alert. It does not mean a person saw it or help is on the way. Keep both apps open and connected. This feature does not contact emergency services.

Use **Settings > Emergency contacts** to manage preferred numbers, enable notifications or practice locally without transmitting. Dial and draft SMS open another app for your confirmation and depend on cellular service. For a consenting second test phone, choose **Send a test instead** before confirming. Test frames omit location. Cancel stops retries and cannot undo information already shared.

See the [architecture](PROJECT_ARCHITECTURE.md#emergency-sos) and [SOS verification report](SOS_TEST_REPORT.md).
