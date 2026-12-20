# Contributing to MyBandLock

Start with a reproducible case. Describe what Android reported, what the app displayed, and what changed. Keep samples fictional. For security issues, follow [SECURITY.md](SECURITY.md).

## Local build

Use JDK 17+ (JDK 21 recommended), Android SDK Platform 37.1, Build Tools 37.0.0, and the checked-in Gradle wrapper. Configure `ANDROID_HOME` or create an untracked `local.properties` with `sdk.dir`. Windows users can substitute `.\gradlew.bat` for `./gradlew`.

```sh
./gradlew assembleDebug assembleDebugAndroidTest testDebugUnitTest lintDebug
./gradlew assembleRelease lintRelease verifyDebugPermissions verifyReleasePermissions
```

The debug APK is at `app/build/outputs/apk/debug/app-debug.apk`. The optimized release at `app/build/outputs/apk/release/app-release-unsigned.apk` requires a signing key before installation. Use a separate emulator for debug builds to avoid conflicts with an installed release.

## Emulator checks

Use an empty, disposable SDK phone emulator. Replace `emulator-5554` with its ID from `adb devices`. These tests create and remove synthetic network suggestions, test profiles, and the background service/watchdog lifecycle. The runner requires explicit opt-in and a matching SDK emulator model.

```sh
adb -s emulator-5554 install -r app/build/outputs/apk/debug/app-debug.apk
adb -s emulator-5554 install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb -s emulator-5554 shell am start -n app.mybandlock/.MainActivity
```

Enable Wi-Fi and location, then grant precise location, background location, and notification permissions. Run the integration check and look for `checks=PASS`:

```sh
adb -s emulator-5554 shell am instrument -w -e disposable yes app.mybandlock.test/app.mybandlock.DeviceChecks
```

To regenerate UI preview screenshots with fictional data, pass `-e preview <name>` after `-e disposable yes`. Available previews are `access`, `scan`, `profile`, and `profile_light` (saved in `docs/images/` as `permissions.png`, `networks.png`, `status-dark.png`, and `status-light.png`). Export binary-safe PNGs with `adb -s emulator-5554 exec-out run-as app.mybandlock cat cache/<name>.png > <name>.png`.

## Device checklist

| Scenario | Expected behavior |
| --- | --- |
| Android 11 and Android 12–17 | Legacy `WifiInfo` and `NetworkCallback(FLAG_INCLUDE_LOCATION_INFO)` + `NETWORK_STATE_CHANGED` stay aligned |
| Precise / background location or battery limits | Checklist remains clear and brand-neutral across OEMs with direct system shortcuts |
| Shared SSID & mesh | Band-grouped scanner shows 2.4 / 5 / 6 GHz radios, hides blank-SSID backhaul VAPs, and retains bands across partial scans |
| Strict (`Kunci ketat`) vs Safe Fallback (`Fallback aman`) | Strict recovers at 0 ms confirm delay; Safe Fallback protects connectivity with entry-RSSI gating and auto re-lock |
| Android 16+ (API 36+) | Wrong-band BSSID triggers `disallowCurrentSuggestedNetwork` BSSID-only blocking before suggestion fallback |
| Quick Settings tile & reboot | Tile pauses/resumes lock cleanly; `BootReceiver` + `WatchdogJobService` restore active monitoring |
| Restart, auth timeout, and reset | Transient handshake timeout does not freeze a proven profile; **Unlock & Remove All** erases suggestions, local data, and Keystore key |

Include the tested subset and any gaps in your pull request. Real 5 GHz / 6 GHz roaming requires suitable physical hardware.

## Review boundaries

- Keep framework Wi-Fi operations isolated in `WifiBandController.kt` and cryptography in `CredentialCipher.kt`.
- Preserve the 10-permission allowlist and zero-`INTERNET` guarantee (`tools:node="remove"`). Never add network clients, analytics, ads, Crashlytics, or sensitive logs.
- Keep dependencies minimal (no WorkManager, no third-party network/tracking SDKs) and explain any proposed dependency or permission before adding it. Include unit tests for policy changes.
- Follow the design tokens and rules in [DESIGN.md](DESIGN.md) for UI changes.
- Do not commit machine configuration, signing material, real network details, or APK files. Release binaries belong on GitHub Releases.
