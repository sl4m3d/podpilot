# PodPilot v1.0.0 — build and validation status

## Checks completed in the creation environment

- Kotlin compiler smoke tests passed for the AAP packet builder and AirPods BLE decoder.
- `AapController.kt` and `MainActivity.kt` passed a Kotlin syntax/type smoke compile against minimal Android API stubs (not a substitute for Android SDK compilation).
- Android manifest and value-resource XML files parsed successfully.
- The AirPods 5 BLE model identifier (`0x3620`), Continuity packet layout and public battery/status field positions were cross-checked against the current CAPod device/protocol registry.
- Runtime connection handling is defensive: a sent command is not displayed as a confirmed mode unless an AirPods control response is received.

## Checks not completed

- A complete Android Gradle build was **not run here** because this environment has no Android SDK/Gradle toolchain installed and cannot install the SDK in this session.
- The APK was not installed on a physical Samsung Galaxy S23.
- ANC, Transparency, Adaptive Audio, Conversation Awareness and ear-detection commands were not tested against the user's physical AirPods 5.
- No software can honestly guarantee “zero bugs”; the included GitHub Actions workflow runs tests, Android lint and the release build once used in a GitHub repository.

## Release gate

Treat v1.0.0 as a **device-test candidate** until the GitHub Actions job builds successfully and the resulting APK is tested on the actual S23 + AirPods 5 pair. If the S23 Bluetooth stack does not expose the required AAP L2CAP connection, battery display may still work while the ANC and settings controls remain unavailable.

## Notification and background behavior

- Android notification channel and Android 13+ `POST_NOTIFICATIONS` permission are implemented.
- A notification is posted when a supported Apple audio accessory is detected during an active in-app BLE scan.
- Nearby-device access uses `BLUETOOTH_SCAN` and `BLUETOOTH_CONNECT` on Android 12+; older Android versions use the legacy Bluetooth/location permission path.
- A dedicated foreground service has **not** been implemented in this build. Continuous background scanning/control therefore is not guaranteed and must not be advertised as supported. A proper background implementation requires moving BLE scanning and the AAP socket/controller lifecycle into a foreground service with a persistent notification and service-bound UI; Android/Samsung can still restrict execution under user force-stop, permission revocation, or device-specific policies.


## v1.0.1 implementation notes

- Added `PodPilotService`, a `connectedDevice` foreground service that owns the AAP controller independently of `MainActivity`.
- Added ongoing foreground notification and sticky restart with last-device address restoration.
- Added partial wake lock while the AAP connection is being established/maintained; released on disconnect/failure.
- MainActivity now sends control commands to the service and receives service state/status broadcasts.
- Updated Android version to versionCode 101 / versionName 1.0.1.
- Build verification could not be completed in the offline editing environment because Gradle distribution download was unavailable. Run GitHub Actions to compile and execute tests/lint.
