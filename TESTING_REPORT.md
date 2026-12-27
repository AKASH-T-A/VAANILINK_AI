# VaaniLink AI — Phase 11 QA Testing Report

## 1. Test Environment & Verification Scope
- **Host OS**: Windows 11
- **JDK**: JetBrains Runtime `21.0.10` (`C:\Program Files\Android\Android Studio\jbr`)
- **Android SDK**: `C:\Users\Dell\AppData\Local\Android\Sdk` (`compileSdk = 36`, `targetSdk = 36`, `minSdk = 26`, Build-Tools `35.0.0`, `36.1.0`, `37.0.0`)
- **Gradle**: `8.14.3` | **Android Gradle Plugin**: `8.13.2` | **Kotlin**: `2.1.21`
- **APK Output**: `C:\Users\Dell\AppData\Local\VaaniLinkAI\build\app\outputs\apk\debug\app-debug.apk` (`169,061,867` bytes)
- **Python ML Environment**: Python `3.12.10` (`%LOCALAPPDATA%\VaaniLinkAI\ml_venv`), `scikit-learn`, `skl2onnx`, `onnxruntime`
- **Attached Physical Devices (`adb.exe devices -l`)**: **0 devices detected** (`List of devices attached` empty).

> **Honesty & Compliance Notice**: Zero physical Android smartphones were attached to the workstation during this QA session. Automated Android/JVM unit tests, Compose UI tests, Room SQLite migration tests (`1 -> 2 -> 3 -> 4`), Android Lint static analysis, and Python ML pipeline tests executed and passed completely. Live over-the-air physical hardware scenarios requiring two phones are honestly recorded as **NOT EXECUTED (0 physical devices attached)** rather than claimed as passed.

---

## 2. Phase 11 QA Code Inspection & Defect Log

During the complete Phase 11 QA audit (lifecycle, sockets, threading, Room migrations, ML inference parity, permissions, and Android Lint), the following defects were discovered and fixed:

1. **Defect D1 (Socket Resource / `EADDRINUSE` on Rapid Wi-Fi Direct Group Re-Formation)**
   - **Location**: `app/src/main/java/com/vaanilink/ai/transport/wifidirect/WifiDirectConnection.kt`
   - **Issue**: `ServerSocket(SERVER_PORT).apply { reuseAddress = true }` bound the TCP port before setting `SO_REUSEADDR`, risking `BindException: Address already in use` when rapidly disconnecting and re-forming a Wi-Fi Direct Group Owner socket.
   - **Resolution**: Changed to unbound `ServerSocket().apply { reuseAddress = true; bind(InetSocketAddress(SERVER_PORT)) }`.

2. **Defect D2 (Main-Thread Asset/ONNX Initialization & Container Cleanup)**
   - **Location**: `app/src/main/java/com/vaanilink/ai/VaaniLinkApp.kt`, `LinkSelectionEngine.kt`, `TransportRepository.kt`
   - **Issue**: `AppContainer` synchronously called `linkSelectionEngine.initializeFromAssets(appContext)` inside `Application.onCreate()` on the main thread, and neither `AppContainer` nor `TransportRepository` exposed a unified `release()` hook to tear down transport managers, pending ACK timers, ONNX sessions, and background scopes.
   - **Resolution**: Moved `initializeFromAssets` onto an IO coroutine (`Dispatchers.IO`) in `AppContainer`, added `@Volatile` + `modelEpoch: StateFlow<Int>` on `LinkSelectionEngine` so reactive flows automatically refresh after async model loading, and added `release()` on `TransportRepository` and `AppContainer`.

3. **Defect D3 (Locale-Sensitive Formatting Bug Risk)**
   - **Location**: `app/src/main/java/com/vaanilink/ai/ml/LinkSelectionEngine.kt:120`
   - **Issue**: Flagged by Android Lint `[DefaultLocale]` — `String.format("%.2f ms", ...)` used the device's default locale (which uses decimal commas in several locales).
   - **Resolution**: Switched to explicit `String.format(Locale.US, "%.2f ms", ...)`.

4. **Defect D4 (Compose Modifier Parameter Convention & SharedPreferences KTX)**
   - **Location**: `StatusCards.kt` (`SectionHeader`, `UnavailableStateBanner`) & `SettingsRepository.kt`
   - **Issue**: Flagged by Android Lint `[ModifierParameter]` and `[UseKtx]`.
   - **Resolution**: Moved `modifier: Modifier = Modifier` to the first optional parameter position in both composables and updated `SettingsRepository.setThemeMode` to `prefs.edit { ... }`.

---

## 3. Master QA Test Matrix (All 20 Functionality Checks & 10 Scenarios)

| Test case | Expected result | Actual result | Pass/fail status | Defect identified | Resolution | Remaining limitation |
|---|---|---|---|---|---|---|
| **TC-01**: Application launch & startup threading | App builds, initializes `AppContainer` cleanly without main-thread I/O blocking or crash | `assembleDebug` succeeded; `VaaniLinkApp` initializes ONNX assets on `Dispatchers.IO`; APK generated (`169,061,867` bytes); cold launch on physical phone not run | **PARTIAL PASS** (Build & static audit passed; physical cold launch not executed) | D2: Sync `initializeFromAssets()` on main thread in `Application.onCreate()` | Moved asset/ONNX init to `Dispatchers.IO` + added `modelEpoch` reactive trigger | Requires live launch verification on physical API 26+ phones |
| **TC-02**: Runtime permissions (API 26–36) | Manifest & `SettingsRepository` request/evaluate BT Scan/Connect/Advertise (API 31+), `NEARBY_WIFI_DEVICES` (API 33+), and `ACCESS_FINE_LOCATION` safely | Inspected `AndroidManifest.xml`, `SettingsRepository.kt`, `BluetoothDiscovery.kt`, `WifiDirectDiscovery.kt`; `lintDebug` passed (`0` errors; 1 minor `UnusedAttribute` warning on `usesPermissionFlags` kept intentionally for API 31+) | **PARTIAL PASS** (Code & Lint verified; Android OS runtime grant dialog untested without phone) | None (minor Lint API-31 attribute warning retained intentionally) | N/A | Runtime grant/denial dialog flow must be exercised on two physical devices |
| **TC-03**: Bluetooth discovery (hardware, state, scan, RSSI) | Hardware check, enabled check, bonded peers, discovery timing, RSSI capture | `BluetoothManager` & `BluetoothDiscovery` verified via code inspection & Robolectric `release()` test; live radio scan requires physical hardware | **PARTIAL PASS** (Code & Robolectric lifecycle passed; live scan not executed) | None | N/A | Live `BluetoothAdapter.startDiscovery()` cannot run without two physical radios |
| **TC-04**: Bluetooth RFCOMM communication | `BluetoothServerSocket` & `BluetoothSocket` connect, stream I/O, clean disconnect | Code inspection confirms IO dispatcher execution, discovery cancellation before connect, `closeAll()` cleanup; `FramedStreamSession` verified on `PipedInputStream` | **PARTIAL PASS** (Stream framing & lifecycle verified; live RFCOMM untested) | None | N/A | Requires two paired/discoverable Android smartphones |
| **TC-05**: Wi-Fi Direct discovery | P2P hardware check, `WifiP2pManager.Channel`, peer list & timing independent of BT | `WifiDirectManager` & `WifiDirectDiscovery` verified via code inspection & Robolectric lifecycle test; live P2P discovery requires physical hardware | **PARTIAL PASS** (Code & Robolectric lifecycle passed; live P2P scan not executed) | None | N/A | Live Wi-Fi Direct P2P peer discovery requires two physical phones |
| **TC-06**: Wi-Fi Direct communication & Group Owner/Client sockets | GO hosts `ServerSocket(8988)`, Client connects with retries, rapid re-bind succeeds | `WifiDirectConnection` socket setup audited and fixed; TCP socket connection over live P2P group not executed | **PARTIAL PASS** (Socket bind bug fixed; live P2P group untested) | D1: `ServerSocket(SERVER_PORT)` bound before `reuseAddress = true` | Switched to unbound `ServerSocket()` -> `reuseAddress = true` -> `bind(InetSocketAddress(SERVER_PORT))` | Live GO/Client negotiation requires two physical Android devices |
| **TC-07**: Bidirectional messaging (Small & Large payloads + framing) | Base64 8-field packets (`MSG`, `ACK`, etc.) preserve newlines, delimiters, small & large payloads bidirectionally | `MessageFrameCodecTest` (2/2), `TransportFramingStreamTest` (1/1), `UnifiedMessagingTest` (3/3) passed on JVM/streams | **PASS** (Protocol, codec, bidirectional stream & dispatcher verified; OTA radio untested) | None | N/A | OTA RFCOMM/TCP transmission on live phones pending hardware |
| **TC-08**: Message acknowledgement (`Sent` -> `Delivered` + RTT) | Sender tracks pending ACK, receiver validates & sends `ACK`, status updates with RTT ms | `UnifiedMessagingTest` (3/3 passed) verified outgoing `SENT`, auto-ACK emission on receive, and `DELIVERED` status + latency capture | **PASS** (Automated JVM tests; OTA timing pending device run) | None | N/A | Live ACK RTT distribution depends on physical radio link |
| **TC-09**: Duplicate-message prevention | Retransmitted `messageId` is ACKed again without duplicate chat UI/DB bubbles | Verified in `UnifiedMessagingTest` & `RoomTelemetryAndCsvTest` (`insertIfNew` returns `-1` for duplicate `messageId`) | **PASS** | None | N/A | None |
| **TC-10**: Database persistence & migrations (Room v1 -> v4) | All 7 entities persist/query accurately; schema & data survive `MIGRATION_1_2`, `MIGRATION_2_3`, `MIGRATION_3_4` | `RoomTelemetryAndCsvTest` (2/2) + `RoomMigrationAndLifecycleQaTest.roomMigrationsFromVersion1To4PreserveDataAndValidateSchema` passed under Robolectric SQLite | **PASS** | None | Added dedicated Phase 11 v1->v4 migration validation test | None |
| **TC-11**: Network measurements accuracy | Discovery, connection setup, write duration & ACK latency kept separate; missing values remain `null`/`Unavailable` (never `0`) | `RoomTelemetryAndCsvTest` (2/2 passed) & `NetworkMonitoringViewModel` inspection confirmed strict `null` handling and throughput calculation (`payloadBits / ms`) | **PASS** | None | N/A | Live RSSI availability depends on OEM Bluetooth/Wi-Fi P2P firmware |
| **TC-12**: ML inference & Python-Android preprocessing parity | Decision Tree & Random Forest ONNX match Python outputs on identical inputs (incl. `NaN`); unloaded assets show Rule-Based Fallback | `AndroidOnnxInferenceParityTest` (3/3 passed; 8 Python vectors, label match 100%, prob diff `< 1e-4`), Python `unittest` (4/4 passed) | **PASS** | D3: `String.format` used default locale | Changed to `Locale.US` in `LinkSelectionEngine.kt` | Production `assets/ml/*.onnx` intentionally absent until real 2-phone CSVs are collected |
| **TC-13**: Adaptive link selection (Both / BT-only / Wi-Fi-only / Neither) | Selects active available link across 4 `CommunicationMode`s, rejects unavailable links, emits factual non-fabricated explanations | `AdaptiveEngineAndRecoveryTest.decisionWorkflowHandlesAvailabilityModesAndFactualExplanations` passed (`AdaptiveEngineAndRecoveryTest`: 3/3 passed) | **PASS** | None | N/A | Real ML link recommendations require physical dataset training first |
| **TC-14**: ACK timeout & controlled retry mechanism | Timeout triggers up to 2 controlled retries cleanly before permanent failure when no alternate exists | Verified in `UnifiedMessagingTest` & `AdaptiveEngineAndRecoveryTest` | **PASS** | None | N/A | Live timeout timing over degraded RF conditions requires two physical phones |
| **TC-15**: Alternate-link recovery & connection interruption (Send & Disconnect) | Primary ACK timeout / disconnect / write failure triggers failover to alternate connected link without duplicate IDs | `AdaptiveEngineAndRecoveryTest` (`ackTimeoutWithPrimaryDisconnectRecoversViaAlternateTransportWithoutDuplicates` & `connectionInterruptionDuringSendImmediatelySwitchesToAlternateLink`) passed | **PASS** | None | N/A | OTA physical radio failover verification pending hardware |
| **TC-16**: CSV export (Telemetry & ML Dataset) | Exports RFC-4180 telemetry CSVs & 14-column zero-leakage ML dataset CSVs | `RoomTelemetryAndCsvTest` (2/2 passed) & `ExperimentAndDatasetTest` (2/2 passed) verified exact headers & non-leaked pre-transmission columns | **PASS** | None | N/A | On-device file-share / SAF inspection pending live device run |
| **TC-17**: Performance & ML Analytics dashboard | Aggregates all 5 strategies, 6 filters, 7 Compose Canvas charts without fabricated numbers | `AnalyticsAggregatorTest` (2/2 passed) & `AnalyticsChartsUiTest` (`allSevenAnalyticsChartsRenderCorrectlyWithGenuineData`, passed) | **PASS** | D4: Lint `ModifierParameter` in `StatusCards.kt` | Reordered `modifier` parameter first among optional params | Full multi-strategy comparison waits on real physical trial history |
| **TC-18**: Experiment mode & repeated transmissions | Configures peer/mode/bytes/trials, runs repeated messages, records ACK overhead & Room trials without outcome leakage | `ExperimentAndDatasetTest` (2/2 passed) & `ExperimentManager` inspection passed | **PASS** (Simulated stream test; OTA endurance pending) | None | N/A | Real battery/radio endurance over 50–100 trials requires physical phones |
| **TC-19**: Receiver disconnection & socket/stream cleanup | Peer EOF / socket close triggers `onDisconnected`, `detach()` invokes socket close hook cleanly with zero leaks | `RoomMigrationAndLifecycleQaTest.framedStreamSessionTriggersDisconnectAndClosesHookCleanly` passed + `BluetoothConnection`/`WifiDirectConnection` audited | **PASS** | None | Added dedicated EOF & idempotent `detach()` test | Physical Android ACL / P2P tear-down latency varies by OEM |
| **TC-20**: Application lifecycle, receivers & memory/background handling | Unregistering BT/Wi-Fi P2P receivers & cancelling repository/ACK coroutines never leaks or throws | `RoomMigrationAndLifecycleQaTest.transportManagersAndRepositoryReleaseCleanlyWithoutLeaks` passed; `AppContainer.release()` & `TransportRepository.release()` added | **PASS** | D2: Missing `release()` hook on `TransportRepository` & `AppContainer` | Added `release()` canceling scopes, pending ACKs, receivers, and ONNX sessions | Doze/background process kill survival over multi-hour runs requires long-lived physical testing |

---

## 4. Exact Automated Verification Results (Post-Final Edit)

### Android Gradle Verification
- **Command**:
  ```powershell
  $env:JAVA_HOME = "C:\Program Files\Android\Android Studio\jbr"
  .\gradlew.bat lintDebug assembleDebug testDebugUnitTest --no-daemon --offline
  ```
- **Build & Lint Status**: `BUILD SUCCESSFUL in 1m 7s` (60 tasks: 9 executed, 51 up-to-date)
- **Android Lint**: `0` errors; `31` total warnings (`23` dependency/version notices + `3` `onnxruntime-android 1.20.0` upstream 16KB ELF alignment notices + `5` intentional/resource notices: API 31 `usesPermissionFlags`, `mipmap-anydpi-v26` folder/monochrome launcher notices, `R.string.app_tagline`). All code-quality warnings (`DefaultLocale`, `ModifierParameter`, `UseKtx`) resolved.
- **Unit, Robolectric & Compose UI Tests (`23/23` passed, `0` failures, `0` errors, `0` skipped)**:
  - `com.vaanilink.ai.AdaptiveEngineAndRecoveryTest`: `3 passed, 0 failed, 0 skipped` (`6.28s`)
  - `com.vaanilink.ai.AnalyticsAggregatorTest`: `2 passed, 0 failed, 0 skipped` (`0.133s`)
  - `com.vaanilink.ai.AnalyticsChartsUiTest`: `1 passed, 0 failed, 0 skipped` (`4.667s`)
  - `com.vaanilink.ai.AndroidOnnxInferenceParityTest`: `3 passed, 0 failed, 0 skipped` (`0.703s`)
  - `com.vaanilink.ai.ExperimentAndDatasetTest`: `2 passed, 0 failed, 0 skipped` (`2.317s`)
  - `com.vaanilink.ai.MessageFrameCodecTest`: `2 passed, 0 failed, 0 skipped` (`0.003s`)
  - `com.vaanilink.ai.RoomMigrationAndLifecycleQaTest`: `3 passed, 0 failed, 0 skipped` (`0.583s`)
  - `com.vaanilink.ai.RoomTelemetryAndCsvTest`: `2 passed, 0 failed, 0 skipped` (`0.205s`)
  - `com.vaanilink.ai.TransportFramingStreamTest`: `1 passed, 0 failed, 0 skipped` (`0.004s`)
  - `com.vaanilink.ai.TransportRepositoryTest`: `1 passed, 0 failed, 0 skipped` (`0.225s`)
  - `com.vaanilink.ai.UnifiedMessagingTest`: `3 passed, 0 failed, 0 skipped` (`0.036s`)

### Python ML Verification (`VaaniLink_ML/`)
- **Command**: `& "$env:LOCALAPPDATA\VaaniLinkAI\ml_venv\Scripts\python.exe" -m unittest discover -s tests -v`
- **Outcome**: **4/4 passed, 0 failed, 0 skipped** (`2.159s`)

---

## 5. Remaining Limitations & Physical Device Test Checklist
1. **Zero Attached Physical Devices**: `adb.exe devices -l` returned `0` devices, so live RFCOMM pairing/sockets, Wi-Fi Direct group owner negotiation (`ServerSocket` / `Socket` across OEM Wi-Fi chipsets), over-the-air ACK latency/RSSI telemetry, and real CSV collection remain unverified on hardware.
2. **Production ONNX Weights Pending Real Dataset**: `app/src/main/assets/ml/` deliberately has no synthetic `.onnx` files; once physical two-phone experiments export `vaanilink_ml_dataset_*.csv` into `VaaniLink_ML/data/raw/` and `python run_pipeline.py` completes, copy `decision_tree.onnx`, `random_forest.onnx`, and `model_metadata.json` into `app/src/main/assets/ml/`.
3. **16 KB Native Page Alignment Notice**: Upstream `com.microsoft.onnxruntime:onnxruntime-android:1.20.0` triggers a Lint `Aligned16KB` warning for `libonnxruntime4j_jni.so` (upgrading to newer `1.32.0` was previously avoided because JVM unit tests crashed against JBR 21's `msvcp140.dll 14.29`; target devices running Android 15 16KB-page kernels should verify native library compatibility).

## Emergency SOS follow-up

See [SOS verification results and pending physical tests](SOS_TEST_REPORT.md).
