# VaaniLink AI — Development Progress

## Phase Summary

| Phase | Scope | Implementation Status | Gradle Build & JVM Tests | Two-Device Physical Test |
|---|---|---|---|---|
| Phase 1 | Android Foundation & Material 3 Compose UI (9 screens, navigation, themes, ViewModels) | Completed | Passed | Not yet run (0 ADB devices) |
| Phase 2 | Real Bluetooth Classic Communication (`BluetoothManager`, `BluetoothDiscovery`, `BluetoothConnection`, `BluetoothMessageService`) | Completed | Passed | Pending physical devices |
| Phase 3 | Real Wi-Fi Direct Communication (`WifiDirectManager`, `WifiDirectDiscovery`, `WifiDirectConnection`, `WifiDirectMessageService`) | Completed | Passed | Pending physical devices |
| Phase 4 | Unified Messaging & Acknowledgement System (`MessageManager`, `MessageDispatcher`, `MessageRepository`, `MessageProtocol`, `AcknowledgementManager`) | Completed | Passed | Pending physical devices |
| Phase 5 | Room Database & Network Performance Monitoring (6 entities, DAOs, TelemetryRepository, CSV export, NetworkMonitoring UI) | Completed | Passed (incl. Room/Robolectric) | Pending physical devices |
| Phase 6 | Experiment Mode & Dataset Collection (`ExperimentManager`, `LinkSelectionPolicy`, `ExperimentTrialEntity`, ML-ready 14-column CSV dataset, Experiment UI) | Completed | Passed (incl. zero-leakage & CSV tests) | Pending physical devices |
| Phase 7 | Machine Learning Model Development (`VaaniLink_ML/`: preprocessing, Decision Tree & Random Forest, 5 plots, ONNX export & parity check) | Pipeline Completed (Awaiting Real Dataset) | Python 4/4 tests passed; `INSUFFICIENT_DATASET` reported honestly on empty `data/raw` | Pending physical device CSV export |
| Phase 8 | Android ML Integration (`FeatureExtractor`, `LinkSelectionEngine`, `DecisionTreeModel`, `RandomForestModel`, `ModelEvaluator`, ONNX Runtime `1.20.0`, Adaptive UI) | Completed | Android 14/14 tests passed (incl. Python ↔ Android ONNX parity) | Pending physical device assets & live run |
| Phase 9 | Complete Adaptive Communication Engine (`AdaptiveCommunicationEngine`, 4 `CommunicationMode`s, factual explanations, ACK timeout/interruption alternate-link recovery) | Completed | Android 17/17 tests passed (incl. all 7 scenarios) | Pending two-phone physical test |
| Phase 10 | ML & Network Performance Analytics Dashboard (`AnalyticsAggregator`, 7 Compose charts, 6 research filters, separated comm vs ML metrics) | Completed | Android 20/20 tests passed (incl. Compose chart UI test) | Pending real dataset & live device runs |
| Phase 11 | Complete Application Testing & Debugging (Code audit, Android Lint, socket/threading/lifecycle fixes, Room v1→v4 migration test, QA report) | Completed | `lintDebug` (0 errors), 23/23 Android/JVM tests & 4/4 Python tests passed | Not executed (0 ADB devices attached) |
| Phase 12 | Finalisation & Academic Deliverables (UI/nav polish, Debug & Release builds, compatibility check, `ACADEMIC_PROJECT_DOCUMENTATION.md` + demo guide) | Completed | `assembleDebug`, `assembleRelease`, `lintDebug`, `lintVitalRelease` & `23/23` tests passed | Live hardware install/launch & real dataset training await 2 phones |

---

## Phase 1: Foundation & User Interface
- **Completed**:
  - Gradle 8.14.3 wrapper, AGP 8.13.2, Kotlin 2.1.21, Compose BOM `2025.05.00`, Material 3 theme (`NavyDeep`, `RoyalBlue`, `VioletAccent`, `PureWhite`, `SubtleGrey*`) with Light/Dark/System support.
  - All 9 screens: `SplashScreen`, `DashboardScreen`, `DiscoveryScreen`, `MessagingScreen`, `AdaptiveLinkScreen`, `NetworkMonitoringScreen`, `MlAnalyticsScreen`, `ExperimentScreen`, `SettingsScreen`.
  - Navigation (`VaaniLinkNavHost`), reusable components (`VaaniLinkLogo`, `VaaniCard`, `StatusBadge`, `MetricTile`, `UnavailableStateBanner`), 8 ViewModels, `SettingsRepository`, and `TransportRepository`.
  - Honest unavailable states on screens awaiting later backend phases (ML Analytics, Adaptive Link inference, Experiment runner).

## Phase 2: Real Bluetooth Classic Communication
- **Completed**:
  - Added Android 8–11 (`BLUETOOTH`, `BLUETOOTH_ADMIN`, `ACCESS_FINE_LOCATION`) and Android 12+ (`BLUETOOTH_SCAN`, `BLUETOOTH_CONNECT`, `BLUETOOTH_ADVERTISE`) permissions in `AndroidManifest.xml`.
  - Implemented `BluetoothDiscovery.kt` (adapter state monitoring, bonded device listing, active discovery via `BluetoothAdapter.startDiscovery()`, `ACTION_FOUND` + `EXTRA_RSSI`, discovery elapsed time).
  - Implemented `BluetoothConnection.kt` (RFCOMM `BluetoothServerSocket` accept loop + client `BluetoothSocket.connect()` on `Dispatchers.IO`, cancellation of discovery prior to connect, connection time measurement).
  - Implemented `BluetoothMessageService.kt` (framed `InputStream`/`OutputStream` reader/writer supporting consecutive messages, automatic `ACK` responses, and RTT latency/throughput calculation).
  - Implemented `BluetoothManager.kt` (`PeerTransportManager` implementation + `ACTION_ACL_DISCONNECTED` monitoring) and wired into `AppContainer` (`VaaniLinkApp.kt`).

## Phase 3: Real Wi-Fi Direct Communication
- **Completed**:
  - Added Wi-Fi Direct & local socket permissions (`ACCESS_WIFI_STATE`, `CHANGE_WIFI_STATE`, `ACCESS_NETWORK_STATE`, `CHANGE_NETWORK_STATE`, `INTERNET`, `NEARBY_WIFI_DEVICES`) and `android.hardware.wifi.direct` feature declaration in `AndroidManifest.xml`.
  - Implemented `WifiDirectDiscovery.kt` (`BroadcastReceiver` for `WIFI_P2P_STATE_CHANGED_ACTION`, `WIFI_P2P_PEERS_CHANGED_ACTION`, `WIFI_P2P_CONNECTION_CHANGED_ACTION`, `WIFI_P2P_THIS_DEVICE_CHANGED_ACTION`, `discoverPeers`, `requestPeers`, discovery timing).
  - Implemented `WifiDirectConnection.kt` (`WifiP2pConfig` connection initiation, `WifiP2pInfo` group owner vs client detection, Group Owner `ServerSocket(8988)` and Client `Socket` with retry/backoff, `removeGroup`/`cancelConnect` cleanup, connection timing).
  - Implemented `WifiDirectMessageService.kt` (framed bidirectional TCP socket `InputStream`/`OutputStream` messaging, consecutive messages, automatic `ACK`s, RTT & throughput telemetry).
  - Implemented `WifiDirectManager.kt` (`WifiP2pManager` + `Channel` initialization/recovery and hardware checks) and wired into `AppContainer` independently of Bluetooth Classic.

## Phase 4: Unified Messaging and Acknowledgement System
- **Completed**:
  - Created `messaging/MessageProtocol.kt` with 8-field Base64-safe framing (`MessageType`, `MessageID`, `SequenceNumber`, `Timestamp`, `SenderID`, `ReceiverID`, `SenderName`, `Content`), packet validation (`MessageProtocol.validate`), and shared `FramedStreamSession` eliminating duplicate socket read/write logic between Bluetooth and Wi-Fi Direct.
  - Created `messaging/MessageRepository.kt` with thread-safe `seenMessageIds` deduplication and live delivery status/retry/RTT updates.
  - Created `messaging/AcknowledgementManager.kt` tracking pending ACKs, 5,000 ms timeout timers, controlled retries (up to 2 retries), permanent failure recording, and ACK round-trip latency calculation.
  - Created `messaging/MessageDispatcher.kt` routing outgoing frames and ACK telemetry to the active `BluetoothManager` or `WifiDirectManager`.
  - Created `messaging/MessageManager.kt` unifying outgoing send, incoming validation/deduplication/auto-ACK, and retry workflows across both transports.
  - Updated `Models.kt`, `TransportContract.kt`, `BluetoothMessageService.kt`, `BluetoothManager.kt`, `WifiDirectMessageService.kt`, `WifiDirectManager.kt`, `TransportRepository.kt`, `MessagingViewModel.kt`, and `MessagingScreen.kt` (displaying actual transport icon/name, sequence number, timestamp, delivery status, RTT ms, retry count, and manual Retry button for failed messages).

## Phase 5: Room Database and Network Performance Monitoring
- **Completed**:
  - Added Room `2.7.2` + KSP `2.1.21-2.0.2` and Robolectric `4.14.1` test dependencies in `gradle/libs.versions.toml` and `app/build.gradle.kts`.
  - Created all 6 Room entities under `data/local/entity/`: `MessageEntity`, `DeviceEntity`, `NetworkMeasurementEntity`, `MLPredictionEntity`, `ExperimentEntity`, and `TransmissionHistoryEntity`.
  - Created DAOs (`VaaniLinkDaos.kt`) and `VaaniLinkDatabase.kt` (`vaanilink_ai.db`).
  - Implemented `TelemetryRepository.kt` with `NetworkPerformanceCalculator` (strictly keeping discovery time, connection setup time, write duration, and ACK round-trip latency separate, and returning `null` instead of `0` when inputs are unavailable) and `CsvExporter.kt` (RFC-4180 export of measurements and transmission history).
  - Integrated Room persistence into `MessageRepository`, `TransportRepository`, `AppContainer`, `NetworkMonitoringViewModel`, and `NetworkMonitoringScreen` (showing `Unavailable` for missing measurements, live transmission history list, **Export CSV**, and **Clear** controls).
  - Configured `build.gradle.kts` to route Gradle build outputs to `%LOCALAPPDATA%\VaaniLinkAI\build` when the project is inside OneDrive to avoid OneDrive reparse-point/file-lock failures.

## Phase 6: Experiment Mode and Dataset Collection
- **Completed**:
  - Added `ExperimentMode` (`BLUETOOTH_ONLY`, `WIFI_DIRECT_ONLY`, `RULE_BASED`, `ADAPTIVE_ML [Pending ML]`) and `ConnectedPeerOption` in `Models.kt`.
  - Created `experiment/LinkSelectionPolicy.kt` capturing strictly pre-transmission features (`PreTransmissionFeatures`, zero future outcome leakage) and documenting deterministic link selection & `preferred_link` target labeling.
  - Upgraded `VaaniLinkDatabase` to version `2` (`MIGRATION_1_2`), adding `ExperimentTrialEntity` (`experiment_trials`) and `ExperimentDao` / `ExperimentTrialDao` summary & trial persistence.
  - Implemented `experiment/ExperimentManager.kt` supporting Start/Stop experiment, repeated sized-payload transmissions over real Bluetooth Classic or Wi-Fi Direct links, recording transmission duration, ACK latency, throughput, connection overhead, and delivery success.
  - Extended `CsvExporter.kt` with `formatExperimentDatasetCsv` (exact 14-column schema: `bluetooth_available`, `wifi_direct_available`, `bluetooth_discovery_time`, `wifi_discovery_time`, `bluetooth_connection_time`, `wifi_connection_time`, `bluetooth_latency`, `wifi_latency`, `bluetooth_throughput`, `wifi_throughput`, `bluetooth_rssi`, `wifi_rssi`, `message_size`, `preferred_link`) and `formatExperimentTrialsAuditCsv`.
  - Wired `ExperimentViewModel` and `ExperimentScreen` with Experiment ID, target peer selector, mode, payload size, trial count, duration limit, live progress, summaries, trial history, and CSV dataset export.

## Phase 7: Machine Learning Model Development (`VaaniLink_ML/`)
- **Completed**:
  - Installed user-scoped Python `3.12.10` and created ML virtual environment (`%LOCALAPPDATA%\VaaniLinkAI\ml_venv`) with `pandas`, `numpy`, `scikit-learn`, `matplotlib`, `seaborn`, `onnx`, `skl2onnx`, `onnxruntime`, and `joblib`.
  - Built modular ML project in `VaaniLink_ML/`:
    - `src/config.py`: Exact 13 pre-transmission feature columns, `preferred_link` target, canonical label mapping, and dataset sufficiency thresholds.
    - `src/preprocess.py`: CSV validation, numeric coercion, physical bounds checks, duplicate removal, automatic leakage-column stripping, `experiment_id` group-aware splitting (`GroupShuffleSplit` with stratified fallback), and training-only median imputation.
    - `src/train_and_evaluate.py`: `DecisionTreeClassifier` and `RandomForestClassifier` pipelines computing Accuracy, Macro Precision/Recall/F1, Confusion Matrix, and ROC-AUC.
    - `src/visualize.py`: Generates 5 plots (`class_distribution.png`, `decision_tree_structure.png`, `random_forest_feature_importance.png`, `confusion_matrices.png`, `model_performance_comparison.png`).
    - `src/export_onnx.py`: Exports `decision_tree.onnx`, `random_forest.onnx`, and `model_metadata.json`, and verifies 100% label & probability parity via `onnxruntime`.
    - `run_pipeline.py` & `tests/test_pipeline.py` & `VaaniLink_ML/README.md`.
- **Dataset Sufficiency Status**:
  - Running `python run_pipeline.py` on `VaaniLink_ML/data/raw/` honestly reported `INSUFFICIENT_DATASET` because zero physical-device experiment CSVs exist yet. No fabricated research metrics or fake models were created.

## Phase 8: Android Machine Learning Integration
- **Completed**:
  - Added `com.microsoft.onnxruntime:onnxruntime-android:1.20.0` (and JVM `onnxruntime:1.20.0` for unit-test parity verification) in `gradle/libs.versions.toml` and `app/build.gradle.kts`.
  - Created `ml/` package under `app/src/main/java/com/vaanilink/ai/ml/`:
    - `FeatureExtractor.kt`: Parses `model_metadata.json` (`PreprocessingConfig`), aligns the exact 13 pre-transmission features, and handles missing values (`Float.NaN` for embedded ONNX `SimpleImputer` or fallback medians).
    - `OnnxTreeModelRunner.kt`, `DecisionTreeModel.kt`, `RandomForestModel.kt`: On-device ONNX Runtime sessions loading `assets/ml/*.onnx`, reporting `modelVersion` and `confidencePercent` only when valid probabilities are returned, and returning `Unavailable` when models are not bundled.
    - `LinkSelectionEngine.kt`: Runs local ONNX inference when models are loaded and falls back to the clearly labelled `Rule-Based Fallback` (`LinkSelectionPolicy`) with zero dummy predictions when trained ONNX assets are absent.
    - `ModelEvaluator.kt`: Upgraded `VaaniLinkDatabase` to `version = 3` (`MIGRATION_2_3`), persists `MLPredictionEntity` records linked to `messageId`, updates actual transmission outcomes (`actualTransport`, `actualDelivered`, `predictionMatchedActual`), and computes agreement & delivery rates.
  - Updated `AdaptiveLinkViewModel` and `AdaptiveLinkScreen` to display Bluetooth & Wi-Fi Direct availability, current latency/throughput/connection time, message size selector, Decision Tree prediction, Random Forest prediction, selected model, recommended transport, supported confidence, prediction logging, and outcome comparison history.
  - Added `AndroidOnnxInferenceParityTest.kt` + test-only Python-exported fixtures in `app/src/test/resources/ml_parity/` verifying 100% label & probability parity between Python and Android ONNX Runtime across 8 vectors (including `NaN` missing features) as well as unloaded fallback behavior.

## Phase 9: Complete Adaptive Communication Engine
- **Completed**:
  - Created `adaptive/AdaptiveCommunicationEngine.kt` executing the complete link-selection workflow across all 4 user modes (`ADAPTIVE_ML`, `BLUETOOTH_ONLY`, `WIFI_DIRECT_ONLY`, `RULE_BASED`): checks Bluetooth Classic and Wi-Fi Direct availability, handles single-link and neither-available states, validates ML ONNX predictions against actual live link availability, and constructs strictly factual explanations referencing only actually measured non-null metrics.
  - Upgraded `MessageManager.kt` and `MessageRepository.kt` (Room `v4` `MIGRATION_3_4` adding `recoveryNote` to `messages`) with the full ACK-timeout and connection-interruption recovery workflow: records timeouts, checks connection status, attempts controlled retries, verifies alternate-link availability, performs alternate-link failover while preserving `messageId` and `sequenceNumber` for duplicate prevention, and emits `RecoveryRecord` outcomes.
  - Integrated the 4 `CommunicationMode` chips, live selected transport + factual explanation card, and recovery badges/banners into `MessagingViewModel`, `MessagingScreen`, `AdaptiveLinkViewModel`, and `AdaptiveLinkScreen`.
  - Verified all scenarios in `AdaptiveEngineAndRecoveryTest.kt` (both links, Bluetooth only, Wi-Fi Direct only, neither available, ACK timeout + disconnect recovery, mid-send interruption failover, and duplicate prevention).

## Phase 10: ML and Network Performance Analytics Dashboard
- **Completed**:
  - Created `analytics/AnalyticsModels.kt` and `analytics/AnalyticsAggregator.kt` aggregating genuine Room records (`experiments`, `experiment_trials`, `transmission_history`, `network_measurements`, `ml_predictions`, `devices`) plus `RecoveryRecord`s and offline `MlModelEvaluation`s without fabricating missing metrics.
  - Updated `Models.kt` and `FeatureExtractor.kt` (`PreprocessingConfig.fromJson`) to parse genuine `confusion_matrix` arrays and class labels from `model_metadata.json`.
  - Built all 7 custom Compose `Canvas` charts in `ui/components/AnalyticsCharts.kt`: Delivery Success Comparison, Average ACK Latency Comparison, Average Throughput Comparison, Model Performance Comparison, Link Selection Distribution, Experiment History Trend, and Confusion Matrix Heatmaps.
  - Updated `MlAnalyticsViewModel` and `MlAnalyticsScreen` with all 6 research filters (Experiment ID, Date, Device, Message Size, Transport, Model/Strategy), explicit separation between **Communication Performance Metrics** (across Fixed Bluetooth, Fixed Wi-Fi Direct, Rule-Based, Decision Tree, Random Forest) and **ML Classification Metrics**, and honest unavailable banners when Room or model evaluations are empty.
  - Verified aggregation, filters, and Compose chart rendering via `AnalyticsAggregatorTest` and `AnalyticsChartsUiTest`.

## Phase 11: Complete Application Testing and Debugging
- **Completed**:
  - Performed full codebase QA audit + Android Lint (`lintDebug`: `0` errors) across lifecycle, sockets, main-thread work, Room migrations, ML inference, and Compose components.
  - Fixed `WifiDirectConnection` `ServerSocket` `SO_REUSEADDR` ordering (`bind` after `reuseAddress = true`) to prevent `EADDRINUSE` during rapid group re-formation.
  - Offloaded `LinkSelectionEngine.initializeFromAssets` onto `Dispatchers.IO` inside `AppContainer`, added reactive `modelEpoch` state triggers, and added `release()` cleanup hooks on `AppContainer` and `TransportRepository`.
  - Fixed Android Lint `[DefaultLocale]` (`Locale.US` in `LinkSelectionEngine.kt`), `[ModifierParameter]` (`StatusCards.kt`), and `[UseKtx]` (`SettingsRepository.kt`).
  - Added `RoomMigrationAndLifecycleQaTest.kt` verifying Room `1 -> 2 -> 3 -> 4` schema/data migration, stream EOF disconnection & idempotent socket cleanup, and leak-free manager release (`23/23` Android/JVM tests passed, `4/4` Python ML tests passed).
  - Documented complete QA matrix, defect resolutions, and remaining hardware limitations in [TESTING_REPORT.md](TESTING_REPORT.md).

## Phase 12: Finalise VaaniLink AI
- **Completed**:
  - Final UI/navigation polish (`TextOverflow.Ellipsis` on compact bottom navigation bar labels in `VaaniLinkNavHost.kt`), consistent Light/Dark Material 3 theme tokens, and verified empty/unavailable states across all 9 screens.
  - Created [ACADEMIC_PROJECT_DOCUMENTATION.md](ACADEMIC_PROJECT_DOCUMENTATION.md) containing the project abstract, problem statement, objectives, methodology, system architecture, Level 0 & Level 1 Data Flow Diagrams, UML Class & Sequence diagrams, Room v4 Entity-Relationship diagram, Bluetooth/Wi-Fi Direct/ML implementation chapters, limitations, future scope, installation guide, and 11-step academic demonstration sequence.
  - Built debug & unsigned release APK outputs (no release keystore configured in repository), verified Android compatibility, and kept honest documentation of pending two-device hardware verification.

## Pending Work (Next Steps)
- Connect two physical Android smartphones via ADB to test live Bluetooth Classic + Wi-Fi Direct pairing, adaptive link selection, ACK timeout/interruption recovery, and experiment dataset collection (`vaanilink_ml_dataset_*.csv`).
- Train real `.onnx` models in `VaaniLink_ML/` (`python run_pipeline.py`) on the collected dataset and copy `decision_tree.onnx`, `random_forest.onnx`, and `model_metadata.json` into `app/src/main/assets/ml/`.
