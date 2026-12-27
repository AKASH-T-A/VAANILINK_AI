# VaaniLink SOS verification, 27 December 2026

## Scope

The test package is com.vaanilink.ai.qa. All automated peer traffic stayed in memory. No real emergency, SMS, phone call or coordinates were transmitted. Only one physical phone was available, an iQOO I2302 running API 36. No two-phone scenario is verified. The screen captures are from the API 36 medium_phone emulator.

## Build and evidence

The final build passed 37 of 37 JVM tests and both emulator instrumentation tests. Lint reported zero errors and 15 warnings about resources, dependency versions, icons and API attributes. The isolated APK installed successfully on the locked iQOO at 13:42 IST. On-phone interaction was not verified.

Used the cached Gradle 8.14.3 distribution and Android Studio JBR with the isolatedDeviceTest project property, offline. The checked-in wrapper was left unchanged. Tasks were assembleDebug, testDebugUnitTest, lintDebug and assembleDebugAndroidTest. The unit suite includes Room upgrade and navigation coverage. SosProtocolTest checks message validation and location handling. SosCoordinatorTest uses the real codec and two Room stores connected by in-memory PeerTransportManager implementations. It does not exercise hardware, Android pairing, real sockets or notification display.

NavigationTest covers existing navigation, opening SOS, cancelling before sending, visiting Settings, cancelling a local rehearsal and completing a second rehearsal. An initial instrumentation run used the previously built test APK while Gradle was repackaging the new one. After reinstalling the completed test APK, both tests ran.

[Home](docs/sos/home.png) / [Confirmation](docs/sos/confirm.png) / [Contacts](docs/sos/contacts.png) / [Local practice](docs/sos/practice.png) / [Completion](docs/sos/complete.png)

## Scenario results and remaining checks

| Scenario | Evidence from this run | Physical verification still needed |
|---|---|---|
| Bluetooth | First logical route stored and acknowledged | Pair, connect with Wi-Fi Direct off, send a test |
| Wi-Fi Direct | Second logical route stored and acknowledged | Form a P2P group and send a test |
| Bluetooth unavailable | Simulated write failure and disconnection switched to Wi-Fi Direct | Disable Bluetooth and repeat |
| Wi-Fi Direct unavailable | Preferred Bluetooth succeeded without using Wi-Fi Direct | Disable Wi-Fi and repeat |
| Neither available | No peer on emulator, confirmation disabled. Lost routes in unit test gave zero writes and failure | Disconnect both after selection |
| Valid receipt | Matching ID, peer and token acknowledged | Check sender and receiver histories on both phones |
| Missing receipt | Dropped receipts, wrong tokens and stalled writes produced unknown status | Interrupt return link after storage and check unknown state |
| Duplicate | Same alert on second route produced one stored row and one notification callback | Check notification tray after retry |
| Location denied | Codec accepted missing coordinates. Permission dialog not tested | Deny on a selected connection and check location unavailable |
| GPS unavailable | Missing fix accepted. Test frames always strip coordinates | Check both providers off and no send delay |
| Cancellation | Emulator cancelled before sending. In-memory cancellation propagated during retry | Check cancellation with and without a live connection |
| Background | No active physical session tested | Background each phone during a test and check storage, receipt and notification |

Use consenting phones and **Send a test instead** for over-the-air checks. Do not send a real distress message for QA. Check location UI before confirmation and cancel. Test actual coordinate serialization in isolation. Capture results and timing separately for each radio.

## Limitations

- Discovery uses the existing Android permissions and connection prompts. No auto-pairing or broadcast. A connected older app without SOS support is ineligible.
- Location is opt-in per recipient, discarded after two minutes, and optional. No background location subscription is requested.
- On Android 13 and newer, enable [notification permission](https://developer.android.com/develop/ui/views/notifications/notification-permission) in Emergency contacts. Notification settings, lock screen privacy and Do Not Disturb may limit visibility. A receipt confirms storage even when notifications are blocked.
- Work belongs to the application scope. It can outlive the screen but [Android may stop a background process](https://developer.android.com/guide/components/activities/process-lifecycle). There is no persistent background listener or automatic replay after process death. Keep both apps open.
- A notification or receipt cannot guarantee human response. Cancellation cannot recall a transmitted message. The app does not dispatch emergency services.
