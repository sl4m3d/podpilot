# PodPilot

**An independent Android companion for Apple AirPods**  
**Version:** 1.0.0 · **Status:** Device-test candidate · **Application ID:** `app.podpilot.android`

<p align="center">
  <img src="assets/podpilot-icon-master.png" alt="PodPilot app icon" width="160" />
</p>

PodPilot is an Android companion project focused on AirPods discovery, battery and wear-state reporting, and—where the phone's Bluetooth stack permits it—Apple Accessory Protocol (AAP) controls.

The initial target is a **Samsung Galaxy S23 paired with AirPods 5 (USB-C case, non-MagSafe)**. The USB-C/non-MagSafe case does not itself prevent ANC control; compatibility depends primarily on Android's Bluetooth implementation and the AirPods control channel.

> [!IMPORTANT]
> **This is not a verified, guaranteed-working release for every Android phone.** The app's source and protocol components have received local checks, but a full Android SDK build and a physical test with the target Galaxy S23 + AirPods 5 have not yet been completed. ANC and other AAP settings must be confirmed on the actual device. See [BUILD_STATUS.md](BUILD_STATUS.md).

## Features in v1.0.0

| Feature | v1.0 implementation |
|---|---|
| AirPods BLE discovery | Scans Apple proximity-pairing advertisements |
| AirPods 5 identification | Uses the AirPods 5 model identifier (`0x3620`) |
| Battery information | Left bud, right bud and case when broadcast data is available; unknown values are shown as unknown |
| Wear state | Displays the available in-ear state from BLE advertisements |
| AAP connection | Attempts to open the accessory control channel and reports compatibility failures |
| Listening modes | Sends Off, Noise Cancellation, Transparency and Adaptive mode commands |
| Listening-mode confirmation | Updates the confirmed mode only after a matching response from the AirPods |
| Conversation Awareness | Sends the on/off setting command; v1.0 does not read the setting back |
| Automatic Ear Detection | Sends the on/off setting command; v1.0 does not read the setting back |
| Adaptive Audio strength | Sends a 0–100 strength value; current value is not read back |
| Press-and-hold action | Requests cycling between ANC, Transparency and Adaptive modes |

Some AirPods broadcasts expose battery values only in coarse steps. A missing or unavailable value is intentionally displayed as unknown rather than being fabricated.

## Compatibility

- **Android:** minimum SDK 26 (Android 8.0) for app installation. AAP control support depends on the Android/OEM Bluetooth stack; the app's runtime control path is intended for compatible newer Android builds.
- **Target hardware:** Samsung Galaxy S23 + AirPods 5.
- **Root:** not required.
- **Notifications:** Android 13+ notification permission is requested; PodPilot can show a notification when AirPods are detected during an active scan.
- **Background limits:** v1.0 does not yet run its BLE scan or AAP control connection in a dedicated foreground service. Leaving the screen or closing the app can stop scanning/connection handling. Android and Samsung battery management also prevent any app from guaranteeing uninterrupted background execution.
- **Bluetooth audio:** pair the AirPods through Android Bluetooth settings as usual. PodPilot is a companion controller, not an audio player or Bluetooth replacement.

Apple's AAP control channel is proprietary and its Android access is not uniformly exposed by all manufacturers. PodPilot probes the available Android Bluetooth APIs and uses a compatibility fallback. Samsung firmware/One UI versions may behave differently. If the app reports that the AAP channel cannot be opened, battery/discovery features may still work while ANC and setting controls remain unavailable.

### Features PodPilot does not replace

PodPilot does not recreate Apple's complete ecosystem. In particular, v1.0 does not provide:

- Apple's Find My network or its private crowd-location service.
- Apple Intelligence, Siri AI features or Apple's Live Translation experience.
- The complete iPhone-integrated Personalized Spatial Audio/head-tracking pipeline.
- Guaranteed automatic media pause/resume across every Android media player.
- iCloud device switching, Apple account integration or Apple-only setup flows.

## Installation and first use

1. Pair the AirPods with the phone in **Android Settings → Connections → Bluetooth**.
2. Open the AirPods case near the phone.
3. Launch PodPilot and grant the Bluetooth permissions requested by Android.
4. Tap **AirPods suchen** to scan for the nearby AirPods.
5. Check the detected model, battery information and wear state.
6. Tap **Steuerung verbinden** to attempt the AAP control connection.
7. Test ANC, Transparency and Adaptive while audio is playing. Treat a mode as active only when PodPilot shows it as confirmed by an AirPods response.

### Troubleshooting

- **AirPods are not found:** keep the case open near the phone, verify Bluetooth is enabled, grant nearby-device permissions, then scan again.
- **Battery values are missing:** the AirPods may be asleep or not broadcasting the relevant data. Reopen the case and retry; not every battery field is always available.
- **AAP connection fails:** reconnect the AirPods in Android Bluetooth settings, close other apps that may be controlling them, then retry. If it still fails, the current Samsung Bluetooth stack may not expose the required channel.
- **A mode is not confirmed:** do not assume the command succeeded. Check the AAP connection status and test again with the AirPods connected.

## Build from source

### Requirements

- JDK 17
- Android SDK Platform 35
- Android Build Tools 35.0.0
- Gradle 8.9 (the included wrapper script uses a system Gradle installation if available; otherwise it downloads the configured distribution)

Run from the project root:

```bash
./gradlew :app:testDebugUnitTest :app:lintRelease :app:assembleRelease
```

On Windows:

```powershell
.\gradlew.bat :app:testDebugUnitTest :app:lintRelease :app:assembleRelease
```

The release APK is written to:

```text
app/build/outputs/apk/release/app-release.apk
```

The current release build uses Android's debug signing configuration so the APK can be installed for testing without a personal keystore. This is **not suitable for Play Store publication**. Configure a private signing key in CI before distributing a production/store build.

## GitHub Actions: build and publish a release

Workflow file: [`.github/workflows/release.yml`](.github/workflows/release.yml)

The workflow:

1. Checks out the repository.
2. Sets up JDK 17, Gradle and Android SDK Platform 35 / Build Tools 35.0.0.
3. Unpacks `release-source/PodPilot-v1.0.0-source.zip` into a clean runner directory.
4. Runs JVM unit tests and Android lint.
5. Builds the release APK.
6. Uploads the APK and source archive as workflow artifacts.
7. Creates a GitHub Release and attaches both files.

It runs when a `v*` tag is pushed or manually from **GitHub → Actions → Build PodPilot and publish APK → Run workflow**.

To publish the initial release:

```bash
git add .
git commit -m "Prepare PodPilot v1.0.0"
git tag v1.0.0
git push origin main --tags
```

The repository must include the root project files, `.github/workflows/release.yml`, and the nested source archive at the exact path shown above. The workflow uses the repository's `GITHUB_TOKEN` with `contents: write`; no manually created token is required when the standard GitHub Actions permission is enabled.

For later versions, update the app's `versionCode` and `versionName`, rebuild the nested source archive, and update the workflow's fallback version used for manual runs.

## Project layout

```text
PodPilot/
├── .github/workflows/release.yml
├── app/
│   ├── src/main/                 # Android app source and resources
│   ├── src/test/                 # JVM unit tests
│   └── build.gradle.kts
├── assets/                       # Master app icon and branding assets
├── release-source/               # Source archive consumed by GitHub Actions
├── BUILD_STATUS.md               # Verified checks and outstanding device tests
├── THIRD_PARTY_NOTICES.md        # Third-party notices and licenses
├── README.md
└── settings.gradle.kts
```

## Branding

- **Name:** PodPilot
- **Visual identity:** midnight navy, slate surfaces and cyan accents
- **Master icon:** `assets/podpilot-icon-master.png`
- **Android launcher icons:** `app/src/main/res/mipmap-*/ic_launcher.png`

## Validation status

Local protocol/Kotlin smoke checks and XML parsing were completed during project preparation. They are not equivalent to a full Android Gradle build. The following still need to be done in GitHub Actions and on the target hardware:

- Successful full Gradle build, unit-test and lint run.
- Installation and launch on the Samsung Galaxy S23.
- Real ANC/Transparency/Adaptive switching with the user's AirPods 5.
- Verification of Conversation Awareness, ear detection and adaptive-strength commands.

No software project can honestly promise zero bugs. Report reproducible problems with the Android version, One UI version, AirPods firmware and the relevant PodPilot connection status.

## Disclaimer and license

PodPilot is an independent, community-style project and is not affiliated with, endorsed by, or sponsored by Apple Inc. or Samsung Electronics. AirPods is a trademark of Apple Inc. Bluetooth behaviour and available controls depend on phone firmware, Android version and AirPods firmware. Do not rely on the app's status for safety-critical hearing or awareness needs; use the AirPods' physical controls if the app reports a connection failure.

See [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md) for third-party notices. The project license and applicable notices must be retained when redistributing the source.
