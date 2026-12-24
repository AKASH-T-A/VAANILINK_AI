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

The December 24 update adds a conversation picker and a preview of the latest message for each of the three most recent contacts. Older rows retain their original identifiers. Older phones using only radio addresses or model names can have separate histories.

### Performance and persistence

Changed: `messaging/MessageRepository.kt`, `data/local/dao/VaaniLinkDaos.kt`, discovery lifecycle, `build.gradle.kts`.

Startup reads at most 500 recent messages; pending outgoing records remain visible. Older database rows are not deleted. Persistence operations execute in order, startup merges preserve current records, and incoming acknowledgements await durable insertion. Database primary keys suppress retransmissions even outside the visible window. Storage failures surface an actionable message. Interrupted outgoing messages become retryable on restart. Scans stop when the Devices screen stops or is disposed. Build intermediates remain outside OneDrive, now separated by checkout.

No schema version or migration was changed. Browsing history older than the recent window remains future work. Memory/battery gains have not been measured on a low-end physical device.

### Communication reliability

Changed: `messaging/MessageManager.kt`, `AcknowledgementManager.kt`, `data/repository/TransportRepository.kt`.

Transport event collection subscribes immediately; recent telemetry outcomes have a bounded replay buffer so fast ACKs are not missed by experiment listeners. ACK tracking is registered before dispatch; its timeout starts after successful writing. Acknowledged messages cannot regress to sent/failed. ACKs must match a pending transport; structured ACKs must also match sequence and receiver. Duplicate incoming frames are re-acknowledged. Retry and alternate dispatch require the same recipient identifier. The December 24 update uses a random installation ID exchanged by session-specific ping and pong frames. These IDs help route messages but provide no cryptographic authentication. Fixed communication modes no longer advertise an unrelated link as active. Routine errors use actionable language.

These changes do not add peer authentication or encryption. ACK means receiver storage confirmation, not a read receipt. Direct communication requires a live nearby path. For an ACK received before socket write completion, send duration remains unavailable rather than reporting an invented zero.

### ML integration

Changed: `ml/OnnxTreeModelRunner.kt` and model-epoch observation in `TransportRepository.kt`.

Session options are closed, worker thread counts are limited to one, and runner operations are synchronized. Adaptive selection refreshes after model loading. Existing tree/forest architecture and honest rule fallback are retained. No fixture was installed as a production model and no real-world accuracy is claimed.

### Verification

Added regression coverage in `UnifiedMessagingTest.kt` and `RoomTelemetryAndCsvTest.kt`; added `MessagingAccessibilityUiTest.kt`. Navigation expectations were updated in `RoomMigrationAndLifecycleQaTest.kt`. The transport test now locates its incoming message by ID rather than assuming its old remote timestamp sorts last.

Validation command: `gradlew.bat assembleDebug testDebugUnitTest lintDebug --offline --no-daemon --max-workers=2` with Android Studio JBR and the installed Android SDK. Python command: `VaaniLink_ML/.venv/Scripts/python.exe -m unittest discover -s tests -v` from the ML directory.

The December 23 run passed 31 Android/JVM/Compose tests and lint with 0 errors / 30 warnings. All four Python tests passed. Test fixture training/parity results are not production model validation. Post-polish results are appended below.

Android 15 emulator smoke checks: debug APK installation and cold launch succeeded; all four main destinations opened; Home and disconnected Messages were visually inspected at normal and 200% system font scale. An emulator debug snapshot showed about 108 MiB PSS; this is not a low-end device benchmark or a before/after comparison. No physical-phone radio exchange was performed.

Lint warnings: 22 dependency/update notices, three `Aligned16KB` native-library warnings, one API-specific attribute, one obsolete SDK/resource qualifier, one unused resource and two monochrome launcher icon warnings. The native-library findings were addressed on December 24.

## Remaining release gates

- Two physical Android phones: Bluetooth pairing/RFCOMM and Wi-Fi Direct owner/client connections, disconnect/reconnect, lost ACK, duplicate frames, process death and delivery persistence.
- Verify the new peer ID exchange on two physical phones across both radios and across reconnections.
- Connection cancellation under blocking socket operations and OEM-specific radio lifecycle behavior.
- Older-history browsing, background-delivery lifecycle policy and measured low-end memory/battery endurance.
- TalkBack, 200% font scaling on all screens, landscape and keyboard checks across supported Android versions.
- Real experiment data and a genuinely trained/evaluated production model, if ML is to be enabled.
- Resolve any native-library compatibility findings before claiming release readiness.

The application is not yet certified production-ready or physically verified for two-phone messaging.

## December 24 follow-up

- The local Gradle 9.7.1 wrapper failed during Android plugin initialization. Restored Gradle 8.14.3 in gradle/wrapper/gradle-wrapper.properties to work with AGP 8.13.2.
- VaaniLinkApp, Models, both transport managers, TransportContract, MessageDispatcher, MessageManager and TransportRepository now exchange a per-installation ID on each socket. A delayed reply must match the session. Android backup rules exclude the ID. Adaptive sends filter links by recipient. ACKs for identified peers must match that ID. Older clients retain legacy behavior. A phone without a shared ID can have separate entries on different radios.
- DashboardScreen, MessagingScreen and their ViewModels group the most recent 500 messages by remote ID, disambiguate duplicate names and bind drafts to recipients. DiscoveryScreen hides empty search results until scanning is available. No database rows are rewritten to infer identities.
- gradle/libs.versions.toml uses ONNX Runtime 1.23.2 on Android. Windows JVM tests use 1.20.0 because DLL initialization failed for 1.22.0 and 1.23.2. LinkSelectionEngine requires matching feature and label metadata. The Android test APK includes the eight vectors and model fixtures. The main APK contains no ONNX model assets.
- UnifiedMessagingTest checks different addresses, a stale session reply, a wrong sender, and same-name phones. AndroidOnnxInferenceParityTest reports initialization failures for each model. NativeModelParityTest compares both models against all eight vectors on Android. NavigationTest exercises the four main tabs from a disconnected state.
- app/build.gradle.kts supports -PisolatedDeviceTest for a separate debug application ID when an existing installation has a different signing key.

### Verification on December 24

The debug build and Android instrumentation APK compiled. All 32 JVM tests passed with zero skips. Android lint reported 0 errors and 27 warnings. The 64-bit native libraries showed 16 KB load segment alignment and zipalign passed with -P 16. Execution on a 16 KB page-size device remains unverified.

The Android 16 emulator passed NativeModelParityTest and NavigationTest. Navigation passed again at 200% font size. The physical Android 16 ARM64 phone passed NativeModelParityTest using the isolated package. Its navigation run found no Compose hierarchy while the lock screen was showing. Both temporary QA packages were removed after testing. The existing app uses a different signing key, so the standard debug APK cannot update it directly.

The build/qa directory contains VaaniLink-debug.apk and VaaniLink-device-test.apk. The latter has the .qa suffix and separate storage for side-by-side testing. See the subsequent two-phone checks below. Fresh pairing, delivery, radio failover and low-end endurance remain open. Training data is still empty, so live selection uses the rule fallback.

### Two-phone discovery checks on December 24

Installed VaaniLink Test (com.vaanilink.ai.qa) on the iQOO Z9 5G and Galaxy A15 5G. The earlier installations were left intact. The isolated build passed all 33 JVM tests, including discovery and pairing error reporting. Lint found 0 errors and 29 warnings.

Bluetooth discovery found the Samsung after the user approved visibility. The phones were already paired. Both showed a connected RFCOMM session with the iQOO as client. To reconnect without discovery, expand Show Previously Paired in Devices and select the other phone.

On the iQOO, Wi-Fi Direct scans failed with Mobile Hotspot active even though Wi-Fi, Location and permissions were enabled. After disabling Mobile Hotspot, both phones listed each other. Keep Devices open, scan under Wi-Fi Direct on both phones and initiate from just one. Removing the explicit stopPeerDiscovery call before connect allowed the invitation to reach the Samsung.

The final test build uses isolated Bluetooth service UUIDs and TCP port 18988 so older copies cannot take an incoming connection. Both test phones must use this build. The normal app retains its original UUIDs and port 8988.

After invitation approval both phones entered GroupCreatedState and the app reported a connected TCP session, with Samsung as group owner and iQOO as client. Samsung then connected to the saved iQOO over Bluetooth. Both test apps reported connected RFCOMM endpoints while Wi-Fi Direct stayed up. No chat messages were sent during these connection checks.

### Live discovery radar

The Android implementation uses Compose Canvas with the [React Bits Radar](https://reactbits.dev/backgrounds/radar) as its visual reference. It has six rings, twelve spokes, a six-second rotation and a 0.35-radian trail decay. The app draws only live Bluetooth results and Wi-Fi P2P peers. A marker represents one transport and address. Its position is symbolic. A single handset may appear twice if discovered through both radios. The native animation has no location, network or WebView dependency.

The iQOO Z9 ran the updated isolated APK. Bluetooth discovery returned three results in one scan. Rescanning cleared the old results and manual stop retained the current list. Wi-Fi was disabled on the phone during that test. The temporary Android emulator verified permission gating, concurrent radio discovery, the no-results state, cancellation on navigation and Wi-Fi P2P shutdown. No physical P2P marker or fresh message delivery was verified in this run.

The build used the cached Gradle 8.14.3 distribution with the local wrapper edit preserved. All 35 unit tests and the emulator navigation test passed. Lint reported zero errors and 29 warnings. The device APK and radar recording are in build/qa.
