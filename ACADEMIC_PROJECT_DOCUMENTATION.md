# VaaniLink AI — Final Academic Project Documentation

**Project Title**: VaaniLink AI – ML-Based Adaptive Wi-Fi Direct and Bluetooth Classic Messaging  
**Tagline**: *Connect Beyond the Internet*  
**Platform**: Native Android (Kotlin, Jetpack Compose, Material 3, MVVM) + On-Device ONNX Runtime (`1.20.0`) + Offline Python Scikit-learn Pipeline (`VaaniLink_ML/`)

---

## 1. Project Abstract
**VaaniLink AI** (`com.vaanilink.ai`) is an internet-independent peer-to-peer (P2P) Android messaging system that connects nearby smartphones directly over **Bluetooth Classic (RFCOMM)** and **Wi-Fi Direct (Wi-Fi P2P + TCP sockets)**. Rather than locking users to a single static radio link, VaaniLink AI measures live transport availability, discovery elapsed time, connection setup overhead, acknowledgement round-trip latency, payload throughput, message size, and Bluetooth RSSI telemetry, persists every observation in an encrypted-independent local **Room SQLite** database, exports leakage-free 14-column experimental datasets, trains **Decision Tree** and **Random Forest** classifiers offline in Python (`VaaniLink_ML/`), and deploys exported **ONNX** graphs for zero-network on-device inference via **ONNX Runtime Android**. When trained ONNX models are not yet bundled (before physical two-phone trial collection), the app transparently marks ML as unavailable and operates with a deterministic rule-based link policy plus automatic ACK-timeout retry and alternate-link failover recovery.

---

## 2. Problem Statement
Conventional mobile messaging relies heavily on cellular data, Wi-Fi access points, and centralized cloud servers. During natural disasters, rural blackouts, congested public events, underground transit, or battlefield/emergency coordination, infrastructure connectivity becomes unavailable or unreliable. Conversely, standalone Bluetooth Classic offers lower power discovery/connectivity for small control payloads but lower bandwidth, whereas Wi-Fi Direct offers significantly higher TCP throughput at the expense of slower P2P group negotiation and higher connection setup overhead. Existing academic P2P prototypes typically hardcode one transport, lack reliable acknowledgement/failover mechanisms, simulate fake connections, or leak future transmission outcomes when attempting adaptive link selection.

---

## 3. Objectives
1. Develop a **100% native Android P2P messaging app** (API 26–36) using **real Bluetooth Classic** (`BluetoothAdapter`, `BluetoothServerSocket`, `BluetoothSocket`) and **real Wi-Fi Direct** (`WifiP2pManager`, `WifiP2pManager.Channel`, `ServerSocket`, `Socket`) without simulated links.
2. Implement a **unified framed messaging and acknowledgement system** supporting structured Base64 packets, duplicate-ID prevention, 5,000 ms ACK timeout tracking, controlled retries, and automatic alternate-link failover.
3. Implement persistent **Room SQLite** telemetry (`vaanilink_ai.db`, 7 entities) measuring discovery time, connection time, send write time, ACK latency, payload throughput, and RSSI without substituting `0` for unavailable metrics.
4. Provide a research-oriented **Experiment Mode** collecting strictly pre-transmission features (zero future outcome leakage) and exporting RFC-4180 CSV datasets.
5. Build a reproducible Python **Machine Learning training pipeline** (`VaaniLink_ML/`) using Scikit-learn **Decision Tree** and **Random Forest** classifiers, visualizations, and parity-verified **ONNX** export.
6. Integrate **on-device ONNX inference** and a complete **Adaptive Communication Engine** plus an interactive **ML & Network Analytics Dashboard**.

---

## 4. Proposed Methodology
1. **Dual-Transport Abstraction (`PeerTransportManager`)**: Bluetooth Classic and Wi-Fi Direct operate independently with isolated discovery state, permission checks, socket management (`Dispatchers.IO`), and connection timing.
2. **Shared Framed Stream & ACK Coordinator**: Both transports delegate framing (`MessageProtocol`), packet validation, thread-safe deduplication (`MessageRepository`), pending-ACK timeouts (`AcknowledgementManager`), and retry/failover orchestration (`MessageManager`).
3. **Strict Telemetry & Zero-Leakage Feature Capture**: `TelemetryRepository` and `LinkSelectionPolicy` capture pre-transmission state *before* invoking `MessageManager.sendMessage`, ensuring ML features never depend on the current transmission's future delivery latency or ACK outcome.
4. **Offline Training → Parity-Verified ONNX Deployment**: Exported `vaanilink_ml_dataset_*.csv` files are validated, group-split (`GroupShuffleSplit` by `experiment_id`), median-imputed inside Scikit-learn pipelines, trained into `DecisionTreeClassifier` and `RandomForestClassifier`, exported via `skl2onnx`, and executed natively inside Android via `OnnxTreeModelRunner`.
5. **Honest Fallback & Multi-Strategy Evaluation**: When `app/src/main/assets/ml/*.onnx` assets are absent, `LinkSelectionEngine` displays `"ML Unavailable (Rule-Based Fallback)"` cleanly without dummy scores; `AdaptiveCommunicationEngine` always validates predicted link availability before dispatch and explains decisions using only non-null observed metrics.

---

## 5. System Architecture

```mermaid
flowchart TB
    UI["Jetpack Compose Material 3 UI (9 Screens)"]
    VM["MVVM ViewModels (8 ViewModels via AppContainer Factory)"]
    REPO["TransportRepository (Single Source of Truth)"]

    subgraph Core["Adaptive & Unified Messaging Core"]
        ADAPTIVE["AdaptiveCommunicationEngine (4 Modes + Validation)"]
        MSG["MessageManager / MessageDispatcher / AcknowledgementManager"]
        EXP["ExperimentManager / LinkSelectionPolicy"]
        ANA["AnalyticsAggregator / CsvExporter"]
    end

    subgraph ML["On-Device ML Engine"]
        FE["FeatureExtractor (13 Features + model_metadata.json)"]
        ONNX["DecisionTreeModel & RandomForestModel (ONNX Runtime 1.20.0)"]
        EVAL["ModelEvaluator (Room Outcome Tracking)"]
    end

    subgraph Drivers["Real Hardware Transport Drivers (Dispatchers.IO)"]
        BT["BluetoothManager / Discovery / RFCOMM Connection / MessageService"]
        WIFI["WifiDirectManager / Discovery / P2P Group Socket / MessageService"]
    end

    DB[("Room SQLite: vaanilink_ai.db v4 (7 Entities)")]
    PY["VaaniLink_ML Python Pipeline (Scikit-learn -> skl2onnx -> .onnx)"]

    UI --> VM --> REPO
    REPO --> ADAPTIVE
    REPO --> MSG
    REPO --> EXP
    REPO --> ANA
    ADAPTIVE --> FE --> ONNX
    REPO --> EVAL
    MSG --> BT
    MSG --> WIFI
    REPO <--> DB
    ANA --> DB
    EXP -->|Export 14-Col CSV| PY
    PY -.->|Bundle .onnx + model_metadata.json| ONNX
```

---

## 6. Data Flow Diagrams (DFD)

### Level 0 Context Diagram

```mermaid
flowchart LR
    PeerA["User / Smartphone A (VaaniLink AI)"]
    PeerB["Peer Smartphone B (VaaniLink AI)"]
    Researcher["Researcher / Python ML Host (VaaniLink_ML)"]

    PeerA -->|User Config, Messages, Experiments| App["VaaniLink AI Android System"]
    App -->|UI Status, Chats, Charts, CSV Exports| PeerA
    App <-->|Bluetooth RFCOMM / Wi-Fi Direct TCP Frames + ACKs| PeerB
    App -->|vaanilink_ml_dataset_*.csv| Researcher
    Researcher -.->|decision_tree.onnx, random_forest.onnx, model_metadata.json| App
```

### Level 1 Internal Data Flow (Adaptive Send + ACK + Telemetry)

```mermaid
flowchart TD
    D1["User Sends Text / Experiment Starts Trial"]
    D2["Capture Live TransportEndpointState (BT & Wi-Fi Direct)"]
    D3["FeatureExtractor builds 13-element FloatArray"]
    D4{"ONNX Models Loaded & Preferred Link Available?"}
    D5["Rule-Based Fallback / Single-Link / Unavailability Guard"]
    D6["Select Verified Transport + Log Prediction to Room"]
    D7["MessageManager frames 8-field Base64 packet & Writes on Dispatchers.IO"]
    D8["AcknowledgementManager starts 5,000 ms Timer"]
    D9{"ACK Received?"}
    D10["Update DeliveryStatus=DELIVERED, RTT ms, Throughput kbps -> Room"]
    D11{"Retries Left or Alternate Link Connected?"}
    D12["Failover to Alternate Transport (Same messageId) / Mark FAILED"]

    D1 --> D2 --> D3 --> D4
    D4 -->|Yes| D6
    D4 -->|No / Single Link| D5 --> D6
    D6 --> D7 --> D8 --> D9
    D9 -->|Yes| D10
    D9 -->|Timeout / Write Error| D11
    D11 -->|Yes| D7
    D11 -->|No| D12
```

---

## 7. UML Diagrams

### Class Diagram (Core Transports, Messaging, Adaptive Engine & ML)

```mermaid
classDiagram
    class PeerTransportManager {
        <<interface>>
        +transportType: TransportType
        +state: StateFlow~TransportEndpointState~
        +events: Flow~TransportEvent~
        +startDiscovery()
        +connect(device: DiscoveredDevice)
        +disconnect()
        +sendEncodedFrame(encodedFrame: String) Boolean
        +release()
    }
    class BluetoothManager
    class WifiDirectManager
    class FramedStreamSession {
        +attach(input, output, onCloseSocket)
        +writeLine(encodedFrame: String) Boolean
        +detach()
    }
    class MessageManager {
        +sendMessage(content, transport, allowAlternateRecovery) String?
        +retryFailedMessage(messageId, transportOverride, allowAlternateRecovery)
    }
    class AcknowledgementManager {
        +trackPendingAck(...)
        +onAckReceived(messageId)
        +cancelAll()
    }
    class AdaptiveCommunicationEngine {
        +selectLink(mode, bluetoothState, wifiDirectState, messageSizeBytes) AdaptiveSelectionResult
    }
    class LinkSelectionEngine {
        +initializeFromAssets(context)
        +evaluate(bt, wifi, msgSize) LinkRecommendationDecision
        +close()
    }

    PeerTransportManager <|.. BluetoothManager
    PeerTransportManager <|.. WifiDirectManager
    BluetoothManager *-- FramedStreamSession
    WifiDirectManager *-- FramedStreamSession
    MessageManager o-- AcknowledgementManager
    AdaptiveCommunicationEngine --> LinkSelectionEngine
```

### Sequence Diagram (Unified Message Send, ACK & Alternate-Link Recovery)

```mermaid
sequenceDiagram
    participant UI as MessagingScreen
    participant Repo as TransportRepository
    participant Eng as AdaptiveCommunicationEngine
    participant Mgr as MessageManager
    participant BT as BluetoothManager
    participant WiFi as WifiDirectManager
    participant Peer as Remote Peer

    UI->>Repo: sendMessage(text)
    Repo->>Eng: selectLink(mode, btState, wifiState, bytes)
    Eng-->>Repo: Selected Transport (e.g., BLUETOOTH_CLASSIC) + explanation
    Repo->>Mgr: sendMessage(text, BLUETOOTH_CLASSIC, allowRecovery=true)
    Mgr->>BT: sendEncodedFrame(MSG|id|seq|...)
    BT->>Peer: RFCOMM frame
    alt Primary ACK arrives within 5,000 ms
        Peer-->>BT: ACK|id|...
        BT-->>Mgr: PacketReceived(ACK)
        Mgr-->>Repo: DeliveryStatus.DELIVERED + RTT + throughput -> Room
    else Primary ACK times out & Wi-Fi Direct connected
        Mgr->>WiFi: Failover sendEncodedFrame(MSG|id|seq|...) [same messageId]
        WiFi->>Peer: TCP Socket frame
        Peer-->>WiFi: ACK|id|...
        WiFi-->>Mgr: PacketReceived(ACK)
        Mgr-->>Repo: DeliveryStatus.DELIVERED + recoveryNote -> Room
    end
```

---

## 8. Database Design (`vaanilink_ai.db` — Room `v4`)
- **Migrations**: `MIGRATION_1_2` (adds `experiment_trials` + extra `experiments` columns), `MIGRATION_2_3` (upgrades `ml_predictions` with `linkedMessageId`, fallback flag, DT/RF comparison outputs, and actual outcomes), `MIGRATION_3_4` (adds `recoveryNote` to `messages`). Verified via Robolectric `1 -> 2 -> 3 -> 4` schema/data migration QA test.

```mermaid
erDiagram
    messages {
        TEXT messageId PK
        TEXT senderId
        TEXT receiverId
        TEXT senderName
        TEXT content
        INTEGER timestampMs
        INTEGER isOutgoing
        TEXT transport
        TEXT messageType
        INTEGER sequenceNumber
        TEXT deliveryStatus
        INTEGER retryCount
        INTEGER ackLatencyMs
        TEXT recoveryNote
    }
    devices {
        TEXT deviceKey PK
        TEXT address
        TEXT name
        TEXT transport
        INTEGER isPairedOrSaved
        INTEGER isGroupOwner
        INTEGER lastRssiDbm
        TEXT lastStatusLabel
        INTEGER lastSeenMs
    }
    network_measurements {
        INTEGER id PK
        INTEGER bluetoothAvailable
        INTEGER wifiDirectAvailable
        INTEGER bluetoothDiscoveryTimeMs
        INTEGER wifiDirectDiscoveryTimeMs
        INTEGER bluetoothConnectionTimeMs
        INTEGER wifiDirectConnectionTimeMs
        INTEGER bluetoothLatencyMs
        INTEGER wifiDirectLatencyMs
        REAL bluetoothThroughputKbps
        REAL wifiDirectThroughputKbps
        INTEGER bluetoothRssiDbm
        INTEGER wifiDirectRssiDbm
        INTEGER messageSizeBytes
        TEXT selectedTransport
        TEXT ackStatus
        TEXT deliveryOutcome
        INTEGER retryCount
        INTEGER timestampMs
    }
    ml_predictions {
        INTEGER id PK
        TEXT modelName
        TEXT modelVersion
        TEXT selectedModel
        TEXT predictedTransport
        REAL confidencePercent
        TEXT decisionTreeOutput
        TEXT randomForestOutput
        REAL inferenceTimeMs
        INTEGER isFallback
        INTEGER messageSizeBytes
        INTEGER bluetoothLatencyMs
        INTEGER wifiDirectLatencyMs
        TEXT linkedMessageId
        TEXT actualTransport
        INTEGER actualDelivered
        INTEGER predictionMatchedActual
        INTEGER timestampMs
    }
    experiments {
        TEXT experimentId PK
        TEXT transportMode
        TEXT targetDeviceName
        TEXT targetDeviceAddress
        INTEGER payloadBytes
        INTEGER trialCount
        INTEGER maxDurationSeconds
        REAL avgLatencyMs
        REAL avgThroughputKbps
        INTEGER successCount
        INTEGER failureCount
        TEXT status
        INTEGER startedAtMs
        INTEGER completedAtMs
    }
    experiment_trials {
        TEXT trialId PK
        TEXT experimentId
        INTEGER trialIndex
        TEXT experimentMode
        TEXT actualTransport
        INTEGER bluetoothAvailable
        INTEGER wifiDirectAvailable
        INTEGER bluetoothDiscoveryTimeMs
        INTEGER wifiDirectDiscoveryTimeMs
        INTEGER bluetoothConnectionTimeMs
        INTEGER wifiDirectConnectionTimeMs
        INTEGER bluetoothLatencyMs
        INTEGER wifiDirectLatencyMs
        REAL bluetoothThroughputKbps
        REAL wifiDirectThroughputKbps
        INTEGER bluetoothRssiDbm
        INTEGER wifiDirectRssiDbm
        INTEGER messageSizeBytes
        TEXT preferredLink
        INTEGER sendDurationMs
        INTEGER ackLatencyMs
        REAL achievedThroughputKbps
        INTEGER connectionOverheadMs
        INTEGER retryCount
        INTEGER delivered
        INTEGER timestampMs
    }
    transmission_history {
        INTEGER id PK
        TEXT messageId
        TEXT transport
        INTEGER messageSizeBytes
        INTEGER sendDurationMs
        INTEGER ackLatencyMs
        REAL throughputKbps
        TEXT ackStatus
        TEXT deliveryOutcome
        INTEGER retryCount
        INTEGER rssiDbm
        INTEGER timestampMs
    }
```

---

## 9. Bluetooth Classic & Wi-Fi Direct Implementation Summaries
- **Bluetooth Classic (`transport/bluetooth/`)**: Uses `android.bluetooth.BluetoothManager.adapter`, runtime permission gates (`BLUETOOTH_SCAN`, `BLUETOOTH_CONNECT`, `BLUETOOTH_ADVERTISE` on API 31+; `ACCESS_FINE_LOCATION` on API 26–30), `BluetoothDiscovery` (`ACTION_STATE_CHANGED`, `ACTION_DISCOVERY_STARTED`, `ACTION_DISCOVERY_FINISHED`, `ACTION_FOUND` with RSSI capture, `ACTION_BOND_STATE_CHANGED`), `BluetoothConnection` (RFCOMM SDP `SERVICE_UUID = 8a4d2c10-6b7e-4b92-9f4e-3d5c8b21a701`, concurrent `listenUsingRfcommWithServiceRecord` server + `createRfcommSocketToServiceRecord` client cancelling discovery before connecting), `BluetoothMessageService` sharing `FramedStreamSession`, and `BluetoothManager` monitoring `ACTION_ACL_DISCONNECTED`.
- **Wi-Fi Direct (`transport/wifidirect/`)**: Uses `WifiP2pManager` + `Channel` with auto-reinit on channel loss, runtime `NEARBY_WIFI_DEVICES` / `ACCESS_FINE_LOCATION` checks, `WifiDirectDiscovery` listening to P2P broadcasts and requesting peer/connection info asynchronously, `WifiDirectConnection` negotiating `WifiP2pConfig` connections and distinguishing Group Owner (`ServerSocket` on port `8988` with `reuseAddress = true` before `bind`) vs Group Client (`Socket` retry/backoff to `groupOwnerAddress`), and `WifiDirectMessageService` sharing `FramedStreamSession`.

---

## 10. Machine Learning Methodology, Model Evaluation & Experimental Results
- **Feature Set (13 Pre-Transmission Features)**: `bluetooth_available`, `wifi_direct_available`, `bluetooth_discovery_time`, `wifi_discovery_time`, `bluetooth_connection_time`, `wifi_connection_time`, `bluetooth_latency`, `wifi_latency`, `bluetooth_throughput`, `wifi_throughput`, `bluetooth_rssi`, `wifi_rssi`, `message_size` -> Target `preferred_link` (`BLUETOOTH_CLASSIC` vs `WIFI_DIRECT`).
- **Leakage Controls**: `VaaniLink_ML/src/preprocess.py` automatically strips post-transmission columns (`ack_latency_ms`, `achieved_throughput_kbps`, `delivered`, `send_duration_ms`, etc.), deduplicates rows, enforces group splits on `experiment_id`, and fits `SimpleImputer(strategy="median", keep_empty_features=True)` on training folds only.
- **Model Pipelines**: Scikit-learn `DecisionTreeClassifier` (`max_depth=5`, `class_weight="balanced"`) and `RandomForestClassifier` (`n_estimators=100`, `class_weight="balanced"`) exported with `skl2onnx` (`zipmap=False`) alongside `model_metadata.json`.
- **Verified Automated Evaluation vs Live Experimental Status**:
  - **Python <-> Android ONNX Parity**: Verified across 8 test-only Python vectors including missing `NaN` features (`AndroidOnnxInferenceParityTest`: **100% label agreement**, probability divergence `< 1e-4` in Android ONNX Runtime `1.20.0`; Python `unittest`: **4/4 passed**).
  - **Live Research Model Metrics & Experimental Trials**: **Not fabricated / Currently Pending Physical Devices**. Running `VaaniLink_ML/run_pipeline.py` against `VaaniLink_ML/data/raw/` accurately outputs `INSUFFICIENT_DATASET` because zero physical-device experiment CSVs (`vaanilink_ml_dataset_*.csv`) have been collected yet (`adb.exe devices -l` returned `0` attached smartphones). Correspondingly, `app/src/main/assets/ml/` omits synthetic weights until real trials are exported and trained.

---

## 11. Testing Report Summary
See [TESTING_REPORT.md](TESTING_REPORT.md) for the complete 20-case matrix (`TC-01` through `TC-20`), Phase 11 QA defect fixes (`D1`–`D4`), Android Lint audit (`0` errors), **23/23** Android/JVM/Robolectric/Compose UI unit tests passed, **4/4** Python unit tests passed, and explicit honesty disclosure of unexecuted two-phone hardware checks.

---

## 12. Limitations & Future Scope
### Current Limitations
1. **Zero Connected Physical Smartphones During Development**: Live over-the-air RFCOMM pairing, Wi-Fi Direct Group Owner/Client negotiation across heterogeneous vendor chipsets, physical radio disconnect recovery, and real dataset collection could not be executed (`adb.exe devices -l` = 0 devices; no Android Emulator/AVD installed).
2. **Untrained Production ONNX Models**: `app/src/main/assets/ml/` awaits real `decision_tree.onnx`, `random_forest.onnx`, and `model_metadata.json` generated after running live two-phone trials in `ExperimentMode`.
3. **Release Signing Credentials Not Present**: `app/build.gradle.kts` `release` buildType has no release keystore configured, generating an unsigned release APK (`app-release-unsigned.apk`) rather than a store-signed release binary.
4. **ONNX Runtime 16 KB Alignment Warning**: Upstream `onnxruntime-android:1.20.0` triggers a Lint `Aligned16KB` notice on `libonnxruntime4j_jni.so`.

### Future Scope
1. Execute full paired two-phone trials across short-range, medium-range, obstructed, and varying payload sizes (`128 B` to `64 KB`) to publish trained `.onnx` artifacts.
2. Add end-to-end ECDH key exchange + AES-GCM payload encryption above `MessageProtocol`.
3. Support Wi-Fi Direct Service Discovery (DNS-SD) and multi-hop mesh forwarding across 3+ peers.
4. Add foreground service persistence for uninterrupted background peer listening under Android Doze policies.

---

## 13. Installation Guide

### Build from Source (Windows PowerShell)
```powershell
$env:JAVA_HOME = "C:\Program Files\Android\Android Studio\jbr"
.\gradlew.bat lintDebug assembleDebug testDebugUnitTest --no-daemon
```
*(Build outputs redirect automatically outside OneDrive to `%LOCALAPPDATA%\VaaniLinkAI\build\app\`.)*

### Install & Launch on Two Physical Android Smartphones (API 26+)
1. Enable **Developer Options** -> **USB Debugging** on Smartphone A and Smartphone B and connect both via USB.
2. Verify both devices appear in `adb`:
   ```powershell
   & "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe" devices -l
   ```
3. Install the debug APK onto both smartphones (replace `<SERIAL_A>` / `<SERIAL_B>`):
   ```powershell
   $apk = "$env:LOCALAPPDATA\VaaniLinkAI\build\app\outputs\apk\debug\app-debug.apk"
   & "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe" -s <SERIAL_A> install -r $apk
   & "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe" -s <SERIAL_B> install -r $apk
   ```
4. Launch `MainActivity` on both devices:
   ```powershell
   & "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe" -s <SERIAL_A> shell am start -n com.vaanilink.ai/.MainActivity
   & "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe" -s <SERIAL_B> shell am start -n com.vaanilink.ai/.MainActivity
   ```

---

## 14. Step-by-Step Academic Demonstration Sequence (11 Steps)
1. **Launch VaaniLink AI on Two Smartphones**: Observe the Splash screen (*Connect Beyond the Internet*), transition to Home Dashboard, verify theme support in Settings, and grant Bluetooth + Nearby Wi-Fi / Location runtime permissions on both devices.
2. **Discover Nearby Devices**: Open **Device Discovery** and run Bluetooth Classic scan and Wi-Fi Direct peer scan independently; show discovered peer names, MAC/device info, RSSI, and measured discovery times.
3. **Connect Through Bluetooth Classic**: Pair/select the peer under Bluetooth Classic and confirm `Connected (RFCOMM Client / RFCOMM Server)` alongside setup time (ms) on both phones.
4. **Connect Through Wi-Fi Direct**: Discover and invite the peer under Wi-Fi Direct, accept the OS prompt, and confirm `Connected (Group Owner / Group Client)` alongside setup time (ms).
5. **Exchange Messages**: Open **Messaging**, send text messages in both directions, and verify transport badges (`Bluetooth Classic` / `Wi-Fi Direct`), sequence numbers, timestamps, and duplicate prevention.
6. **Collect Network Measurements**: Open **Network Monitoring** to show real discovery time, connection setup time, ACK latency, payload throughput (kbps), Room history count, and `"Unavailable"` handling for unmeasured fields.
7. **Show Decision Tree & Random Forest Predictions**: Open **Adaptive Link Selection** to inspect current feature values, Decision Tree vs Random Forest outputs (or honest `Rule-Based Fallback` before `.onnx` bundle), and logged `MLPredictionEntity` records.
8. **Demonstrate Automatic Link Selection**: Switch between **Adaptive ML**, **Rule-Based**, **Bluetooth Only**, and **Wi-Fi Direct Only** modes in Messaging/Adaptive Link, showing live availability validation and factual selection explanations.
9. **Demonstrate ACK Workflow**: Send messages across both transports and highlight live `SENT` -> `DELIVERED` transitions and measured ACK RTT milliseconds in chat bubbles.
10. **Demonstrate Recovery**: Toggle Wi-Fi or Bluetooth off on one phone mid-session (or force timeout on the primary transport) so **Adaptive Recovery** fails over automatically to the remaining connected link while preserving `messageId` (zero duplicate bubbles) and recording a `RecoveryRecord`.
11. **Show Analytics & Experimental Comparison**: Run fixed/rule-based trials in **Experiment Mode**, export `vaanilink_ml_dataset_*.csv` + telemetry CSVs, optionally train `VaaniLink_ML/run_pipeline.py` to export `.onnx` models, and open **ML Analytics** to compare Fixed Bluetooth, Fixed Wi-Fi Direct, Rule-Based, Decision Tree, and Random Forest across the 7 charts and 6 filters.
