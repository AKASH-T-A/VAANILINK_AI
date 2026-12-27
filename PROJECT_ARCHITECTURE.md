# VaaniLink AI — Project Architecture

## 1. Overview
**VaaniLink AI** (`com.vaanilink.ai`) is a native Android peer-to-peer messaging application built with Kotlin, Jetpack Compose, Material 3, and MVVM architecture. It provides internet-independent device discovery, peer connection, framed bidirectional messaging, delivery acknowledgements, and on-device ONNX link selection over **Bluetooth Classic** and **Wi-Fi Direct** (Decision Tree & Random Forest).

## 2. Technology Stack
- **Language**: Kotlin `2.1.21` (JVM 17)
- **UI**: Jetpack Compose (BOM `2025.05.00`), Material 3, Material Icons Extended, Navigation Compose `2.9.0`
- **Architecture**: MVVM + Repository + Transport Driver Contract (`PeerTransportManager`)
- **Persistence**: Room `2.7.2` (KSP `2.1.21-2.0.2`) with 9 entities (`vaanilink_ai.db` v5 with `MIGRATION_1_2`, `MIGRATION_2_3`, `MIGRATION_3_4`, `MIGRATION_4_5`)
- **On-Device ML**: ONNX Runtime Android `1.20.0` (`ai.onnxruntime`) executing local Decision Tree & Random Forest `.onnx` graphs without internet connectivity
- **Concurrency**: Kotlin Coroutines `1.10.2` (`StateFlow`, `SharedFlow`, `Dispatchers.IO`)
- **SDK Configuration**: `minSdk = 26`, `targetSdk = 36`, `compileSdk = 36 (minorApiLevel = 1)`
- **Build System**: Gradle `8.14.3`, Android Gradle Plugin `8.13.2` (OneDrive-safe build output redirection to `%LOCALAPPDATA%\VaaniLinkAI\build\app`)

## 3. Package & Module Structure

```text
app/src/main/java/com/vaanilink/ai/
├── VaaniLinkApp.kt                  # Application + AppContainer manual DI root
├── MainActivity.kt                  # Edge-to-edge Compose host & runtime permission launcher
├── domain/model/
│   └── Models.kt                    # TransportType, MessageType, DiscoveredDevice, ChatMessage, Metrics, ML/Theme models
├── messaging/
│   ├── MessageProtocol.kt           # 8-field packet codec, validation & shared FramedStreamSession
│   ├── MessageRepository.kt         # Unified thread-safe message store & duplicate-ID prevention
│   ├── AcknowledgementManager.kt    # ACK timeout timers, controlled retries & RTT calculation
│   ├── MessageDispatcher.kt         # Routes packets & ACK telemetry to Bluetooth / Wi-Fi Direct drivers
│   └── MessageManager.kt            # Unified send/receive/validate/ACK coordinator
├── experiment/
│   ├── LinkSelectionPolicy.kt       # Pre-transmission feature capture & documented preferred_link policy (zero leakage)
│   └── ExperimentManager.kt         # Start/stop repeated trials, real ACK tracking, Room persistence & CSV dataset export
├── adaptive/
│   └── AdaptiveCommunicationEngine.kt # 4-mode link selection workflow, availability checks & factual explanations
├── analytics/
│   ├── AnalyticsModels.kt           # Filter models, strategy comparison & chart DTOs
│   └── AnalyticsAggregator.kt       # Pure Room + ML evaluation aggregator (zero fabricated metrics)
├── ml/
│   ├── FeatureExtractor.kt          # 13-feature FloatArray builder & model_metadata.json parser
│   ├── OnnxTreeModelRunner.kt       # Shared ONNX Runtime session & probability/label extractor
│   ├── DecisionTreeModel.kt         # On-device Decision Tree ONNX classifier wrapper
│   ├── RandomForestModel.kt         # On-device Random Forest ONNX classifier wrapper
│   ├── LinkSelectionEngine.kt       # Coordinates ONNX inference & labelled Rule-Based Fallback
│   └── ModelEvaluator.kt            # Persists MLPredictionEntity & compares vs actual outcomes
├── transport/
│   ├── TransportContract.kt         # PeerTransportManager, WireFrame, MessageFrameCodec, TransportEvent
│   ├── bluetooth/
│   │   ├── BluetoothManager.kt      # Hardware/permission/lifecycle coordinator for Bluetooth Classic
│   │   ├── BluetoothDiscovery.kt    # BroadcastReceiver + BluetoothAdapter discovery & RSSI capture
│   │   ├── BluetoothConnection.kt   # RFCOMM BluetoothServerSocket accept + client BluetoothSocket connect
│   │   └── BluetoothMessageService.kt # InputStream/OutputStream framed messaging + ACK RTT measurement
│   └── wifidirect/
│       ├── WifiDirectManager.kt     # WifiP2pManager + Channel lifecycle & group state coordinator
│       ├── WifiDirectDiscovery.kt   # BroadcastReceiver + discoverPeers/requestPeers + discovery timing
│       ├── WifiDirectConnection.kt  # WifiP2pConfig connect + Group Owner ServerSocket / Client Socket
│       └── WifiDirectMessageService.kt # TCP Socket InputStream/OutputStream messaging + ACK RTT
├── data/
│   ├── local/
│   │   ├── VaaniLinkDatabase.kt     # RoomDatabase singleton & in-memory test builder
│   │   ├── dao/VaaniLinkDaos.kt     # MessageDao, DeviceDao, NetworkMeasurementDao, MLPredictionDao, ExperimentDao, TransmissionHistoryDao
│   │   └── entity/                  # MessageEntity, DeviceEntity, NetworkMeasurementEntity, MLPredictionEntity, ExperimentEntity, TransmissionHistoryEntity
│   ├── export/CsvExporter.kt        # RFC-4180 CSV exporter for measurements & transmission history
│   └── repository/
│       ├── TelemetryRepository.kt   # NetworkPerformanceCalculator & historical Room storage
│       ├── TransportRepository.kt   # Single source of truth for Bluetooth, Wi-Fi Direct, messages & metrics
│       └── SettingsRepository.kt    # Theme persistence & runtime permission evaluator
└── ui/
    ├── theme/                       # Color.kt, Type.kt, Shape.kt, Theme.kt (Light & Dark M3 palettes)
    ├── components/                  # VaaniLinkLogo.kt, StatusCards.kt
    ├── navigation/                  # Screen.kt, VaaniLinkNavHost.kt
    ├── viewmodel/                   # 8 ViewModels bound to repositories via ViewModelProvider.Factory
    └── screens/                     # 9 Compose screens (Splash, Dashboard, Discovery, Messaging, etc.)
```

## 4. Transport & Unified Messaging Protocol
Both Bluetooth Classic (`BluetoothMessageService`) and Wi-Fi Direct (`WifiDirectMessageService`) share `FramedStreamSession` and `MessageProtocol` (`MessageProtocol.kt`), feeding into `MessageManager`:
- **Format**: `<TYPE>|<MESSAGE_ID>|<SEQ_NUM>|<TIMESTAMP_MS>|<B64_SENDER_ID>|<B64_RECEIVER_ID>|<B64_SENDER_NAME>|<B64_CONTENT>\n`
- **Message Types**: `MSG` (`TEXT`), `ACK`, `CTL` (`CONTROL`), `PNG` (`PING`), `PON` (`PONG`).
- **Validation & Deduplication**: Incoming frames are validated by `MessageProtocol.validate` and deduplicated by `messageId` in `MessageRepository`. Duplicate retransmissions do not create duplicate UI bubbles while still triggering an `ACK` response.
- **ACK & Retries**: `AcknowledgementManager` monitors a 5,000 ms ACK window and initiates up to 2 controlled retries before marking `DeliveryStatus.FAILED`.
- **Metrics**: Discovery elapsed time, RFCOMM / TCP+P2P connection time, ACK round-trip latency (ms), throughput (kbps), and Bluetooth RSSI (when broadcast by radio) flow into `LinkMetricsSnapshot`.

## 5. Offline ML Pipeline (`VaaniLink_ML/`)
Separate Python `3.12` project consuming `vaanilink_ml_dataset_*.csv` exported from Android:
- `src/preprocess.py`: Validates 13 pre-transmission features, strips any post-transmission leakage columns, deduplicates, checks sufficiency, and splits via `GroupShuffleSplit` (`experiment_id`) or stratified split.
- `src/train_and_evaluate.py`: Trains `DecisionTreeClassifier` and `RandomForestClassifier` pipelines (`SimpleImputer(strategy="median", keep_empty_features=True)` + classifier).
- `src/visualize.py`: Renders class distribution, tree structure, RF feature importance, confusion matrices, and model comparison charts.
- `src/export_onnx.py`: Exports `.onnx` models (`skl2onnx`) + `model_metadata.json` and verifies `onnxruntime` parity against Scikit-learn predictions.

## 6. Current On-Device ML Asset State
- `app/src/main/assets/ml/` intentionally ships **without** synthetic `.onnx` weights until real two-device experiment CSVs are trained in `VaaniLink_ML/`.
- While `.onnx` assets are absent, `LinkSelectionEngine` honestly marks ML as unavailable and activates the labelled `Rule-Based Fallback`.
- Once real `decision_tree.onnx`, `random_forest.onnx`, and `model_metadata.json` are placed in `app/src/main/assets/ml/`, on-device ONNX Runtime inference activates automatically across `AdaptiveLinkScreen`, `MlAnalyticsScreen`, and `ExperimentMode.ADAPTIVE_ML`.

## Emergency SOS

```mermaid
flowchart TD
    H[Home SOS] --> U[Confirm and monitor]
    U --> D[Existing discovery screen]
    D --> R[Bluetooth Classic or Wi-Fi Direct]
    U --> S[App-scoped SosCoordinator]
    G[Optional one-shot location] --> U
    A[Adaptive link choice] --> S
    S <--> L[(Room 5 alerts and contacts)]
    C[Settings contacts and local practice] --> S
    S --> F[Session-bound CONTROL frames]
    F --> R
    R --> P[Remote coordinator checks target and identity]
    P --> B[(Insert once in receiver Room)]
    B --> N[In-app alert and high importance notification]
    B --> K[STORED receipt]
    K --> S
```

The existing identity exchange supplies the installation ID. SOS1 HELLO and READY bind capability to the current socket session. A connected phone must pass that check and be chosen explicitly. The adaptive choice ranks eligible links to that recipient only. No message is broadcast. A fresh UUID identifies each alert. A per-alert token occupies the existing sequence field. The receiver checks the frame type, link, sender, recipient, UUID, message, coordinates and token. Only a matching STORED response can acknowledge a pending attempt. A duplicate with matching payload gets a repeat receipt without another notification.

Each round allows two attempts, preferring a different eligible link on retry. Each socket write and each receipt wait has a five-second deadline. A manual retry reuses the original payload and ID, with six total attempts per alert. A timeout cannot retract bytes already handed to Android. Cancel stops local retries and sends a best-effort cancellation to reachable matching peers. Interrupted sends become unknown on process restart and are never replayed automatically.

Room migration 4 to 5 adds emergency_alerts and emergency_contacts. The entire database, including chat and telemetry, is excluded from Android cloud backup and device transfer because the tables share a file. App-private storage does not imply separate database encryption. Peer identifiers and receipt tokens do not authenticate a person's identity or provide end-to-end encryption.
