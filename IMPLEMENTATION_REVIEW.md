# VaaniLink AI: audit and implementation review

Date: 2026-12-23. This report supersedes prior completion claims for the changes in this checkout.

## Initial repository audit

The existing application uses Kotlin, Compose Material 3, navigation-compose, ViewModels, Flow, Room v4 and manual dependency injection through AppContainer. TransportRepository coordinates BluetoothManager, WifiDirectManager, MessageManager, telemetry, experiments and the adaptive engine. Both radios have discovery, connection and framed stream implementations. MessageManager handles UUIDs, sequence numbers, validation, acknowledgements, retries and deduplication. Room migrations and automated transport/ML tests already exist. The Python pipeline contains preprocessing, grouped evaluation, tree training, ONNX export and parity tests.

The application has real transport code, not simulated production drivers. The ONNX files under test resources are fixtures, not production models. The training status explicitly reports zero real dataset rows. No mesh or relay implementation was established by this audit.

### Confirmed issues

- Dashboard and messaging expose technical diagnostics and experiment controls in routine flows.
- Default body text was 13-15sp; important actions were icon-only and device rows crowded at larger text sizes.
- Splash intentionally delayed startup for about two seconds and displayed progress unrelated to readiness.
- Discovery screen cleanup did not stop scans on navigation/backgrounding.
- Startup history merge filtered every current record out, losing records arriving during the initial read.
- Independent insert and delivery-update coroutines could execute out of order.
- All messages and IDs were retained in memory without a limit.
- ACK registration followed socket dispatch, allowing an early ACK to be overwritten by SENT.
- ACK lookup did not check its transport. Alternate recovery and manual retry could target another connected recipient.
- Pending messages were restored after process death without a retryable terminal state.
- ONNX session options were not closed and model loading/inference/close were not serialized per runner.
- Build output was shared by all OneDrive checkouts, allowing file-lock conflicts.

## Phase log

### UI and accessibility

Changed: `data/repository/SettingsRepository.kt`; `ui/navigation/Screen.kt`, `VaaniLinkNavHost.kt`; `ui/screens/DashboardScreen.kt`, `MessagingScreen.kt`, `DiscoveryScreen.kt`, `SettingsScreen.kt`; `ui/viewmodel/DashboardViewModel.kt`, `MessagingViewModel.kt`; `ui/theme/Type.kt`, `Theme.kt`; `ui/components/StatusCards.kt`.

Home now prioritizes connection, sending and three actual recent messages. Main navigation has four labeled destinations: Home, Chats, Devices and Settings. Advanced screens remain reachable from Settings. Chat removes diagnostics, labels Send, preserves drafts with saveable state, clears drafts only when accepted, uses theme-aware bubble colors and distinguishes sent/unconfirmed from acknowledged delivery. Device controls and settings wrap more comfortably. Body text is 16-17sp, with system font scaling retained. Status text uses surface contrast rather than bright status colors. Card colors are composited over an opaque surface to avoid translucent shadow artifacts. System accessibility settings are linked directly. Home replaces the artificial splash as the start destination; existing splash source is preserved.

Known limitation: recent messages are deliberately labeled as messages, not falsely presented as separate conversations. Stable per-peer conversations need a shared application identity rather than mixing Bluetooth addresses, Wi-Fi addresses and model names.

### Performance and persistence

Changed: `messaging/MessageRepository.kt`, `data/local/dao/VaaniLinkDaos.kt`, discovery lifecycle, `build.gradle.kts`.

Startup reads at most 500 recent messages; pending outgoing records remain visible. Older database rows are not deleted. Persistence operations execute in order, startup merges preserve current records, and incoming acknowledgements await durable insertion. Database primary keys suppress retransmissions even outside the visible window. Storage failures surface an actionable message. Interrupted outgoing messages become retryable on restart. Scans stop when the Devices screen stops or is disposed. Build intermediates remain outside OneDrive, now separated by checkout.

No schema version or migration was changed. Browsing history older than the recent window remains future work. Memory/battery gains have not been measured on a low-end physical device.

### Communication reliability

Changed: `messaging/MessageManager.kt`, `AcknowledgementManager.kt`, `data/repository/TransportRepository.kt`.

Transport event collection subscribes immediately; recent telemetry outcomes have a bounded replay buffer so fast ACKs are not missed by experiment listeners. ACK tracking is registered before dispatch; its timeout starts after successful writing. Acknowledged messages cannot regress to sent/failed. ACKs must match a pending transport; structured ACKs must also match sequence and receiver. Duplicate incoming frames are re-acknowledged. Retry and alternate dispatch require the same recipient identifier. This intentionally prevents unproven automatic switching between different radio addresses: a cross-radio shared-identity handshake is still needed for safe general failover. Fixed communication modes no longer advertise an unrelated link as active. Routine errors use actionable language.

These changes do not add peer authentication or encryption. ACK means receiver storage confirmation, not a read receipt. Direct communication requires a live nearby path. For an ACK received before socket write completion, send duration remains unavailable rather than reporting an invented zero.

### ML integration

Changed: `ml/OnnxTreeModelRunner.kt` and model-epoch observation in `TransportRepository.kt`.

Session options are closed, worker thread counts are limited to one, and runner operations are synchronized. Adaptive selection refreshes after model loading. Existing tree/forest architecture and honest rule fallback are retained. No fixture was installed as a production model and no real-world accuracy is claimed.

### Verification

Added regression coverage in `UnifiedMessagingTest.kt` and `RoomTelemetryAndCsvTest.kt`; added `MessagingAccessibilityUiTest.kt`. Navigation expectations were updated in `RoomMigrationAndLifecycleQaTest.kt`. The transport test now locates its incoming message by ID rather than assuming its old remote timestamp sorts last.

Validation command: `gradlew.bat assembleDebug testDebugUnitTest lintDebug --offline --no-daemon --max-workers=2` with Android Studio JBR and the installed Android SDK. Python command: `VaaniLink_ML/.venv/Scripts/python.exe -m unittest discover -s tests -v` from the ML directory.

The first successful full run passed 31 Android/JVM/Compose tests and lint with 0 errors / 30 warnings. All four Python tests passed. Test fixture training/parity results are not production model validation. Post-polish results are appended below.

Android 15 emulator smoke checks: debug APK installation and cold launch succeeded; all four main destinations opened; Home and disconnected Messages were visually inspected at normal and 200% system font scale. An emulator debug snapshot showed about 108 MiB PSS; this is not a low-end device benchmark or a before/after comparison. No physical-phone radio exchange was performed.

Lint warnings: 22 dependency/update notices, three `Aligned16KB` native-library warnings, one API-specific attribute, one obsolete SDK/resource qualifier, one unused resource and two monochrome launcher icon warnings. The native-library alignment findings remain a release blocker for claiming 16KB-device compatibility.

## Remaining release gates

- Two physical Android phones: Bluetooth pairing/RFCOMM and Wi-Fi Direct owner/client connections, disconnect/reconnect, lost ACK, duplicate frames, process death and delivery persistence.
- Cross-radio shared peer identity and per-peer conversation history.
- Connection cancellation under blocking socket operations and OEM-specific radio lifecycle behavior.
- Older-history browsing, background-delivery lifecycle policy and measured low-end memory/battery endurance.
- TalkBack, 200% font scaling on all screens, landscape and keyboard checks across supported Android versions.
- Real experiment data and a genuinely trained/evaluated production model, if ML is to be enabled.
- Resolve any native-library compatibility findings before claiming release readiness.

The application is not yet certified production-ready or physically verified for two-phone messaging.
