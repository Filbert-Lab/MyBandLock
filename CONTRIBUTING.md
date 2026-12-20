# Contributing to MyBandLock

Start with a reproducible case. Describe what Android reported, what the app displayed and what changed. Keep samples fictional. For security issues, follow [SECURITY.md](SECURITY.md).

## Local build

Use JDK 21, Android SDK Platform 37.1, Build Tools 37.0.0 and the checked-in Gradle wrapper. Configure `ANDROID_HOME` or create an untracked `local.properties` with `sdk.dir`. Windows users can substitute `.\gradlew.bat` for `./gradlew`.

```sh
./gradlew assembleDebug assembleDebugAndroidTest testDebugUnitTest lintDebug
./gradlew assembleRelease lintRelease verifyDebugPermissions verifyReleasePermissions
```

The debug APK is at `app/build/outputs/apk/debug/app-debug.apk`. The optimized release at `app/build/outputs/apk/release/app-release-unsigned.apk` requires a signing key before installation. Use a separate emulator for debug builds to avoid conflicts with an installed release.

## Emulator checks

Use an empty, disposable SDK phone emulator. Replace `emulator-5554` with its ID from `adb devices`. These tests create and remove synthetic network suggestions and a test profile. The runner requires explicit opt-in and a matching SDK emulator model.

```sh
adb -s emulator-5554 install -r app/build/outputs/apk/debug/app-debug.apk
adb -s emulator-5554 install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb -s emulator-5554 shell am start -n app.mybandlock/.MainActivity
```

Enable Wi-Fi and location, then grant precise location in the app. Run the integration check and look for `checks=PASS`.

```sh
adb -s emulator-5554 shell am instrument -w -e disposable yes app.mybandlock.test/app.mybandlock.DeviceChecks
```

To regenerate a UI example, pass `-e preview scan` after `-e disposable yes`. The test renders a separate Compose tree with fictional data. Other options are `access` and `profile`. For a binary-safe shell, export the result with `adb -s emulator-5554 exec-out run-as app.mybandlock cat cache/scan.png > scan.png`.

## Device checklist

| Scenario | Expected behavior |
| --- | --- |
| Android 11 and Android 12+ | Compare legacy connection information and the modern callback |
| Precise access denied or location disabled | Checklist stays available with settings shortcuts |
| Shared SSID and mesh | Only supported 5 GHz and 6 GHz radios with a compatible security mode can be selected |
| WPA2/WPA3 transition | WPA3 is preferred and WPA2 can be selected where supported |
| Cached scan | A notice distinguishes stale results |
| Suggestion approved, declined or overridden | Live status reflects the actual connection independently |
| Restart, resend and reset | No password is displayed. Reset removes local data and app suggestions |

Include the tested subset and any gaps in the pull request. Real roaming and band selection require suitable physical hardware.

## Review boundaries

- Keep framework Wi-Fi operations in `WifiBandController.kt` and cryptography in `CredentialCipher.kt`.
- Preserve the five-permission allowlist. Avoid network clients, analytics, background services and sensitive logs.
- Keep changes small and explain any new dependency or permission. Include tests for new policy behavior.
- Do not commit machine configuration, signing material, real network details or APK files. Release binaries belong on GitHub Releases.
