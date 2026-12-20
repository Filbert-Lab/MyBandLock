<p align="center">
  <img src="docs/images/banner.svg" width="100%" alt="MyBandLock · Android 11+ · Offline · No root">
</p>

<p align="center">
  <a href="https://github.com/Filbert-Lab/MyBandLock/releases/latest"><img alt="Latest release" src="https://img.shields.io/github/v/release/Filbert-Lab/MyBandLock?color=12634f&amp;label=release"></a>
  <a href="https://github.com/Filbert-Lab/MyBandLock/actions/workflows/android.yml"><img alt="Android build and tests" src="https://github.com/Filbert-Lab/MyBandLock/actions/workflows/android.yml/badge.svg?branch=main"></a>
  <a href="LICENSE"><img alt="Apache License 2.0" src="https://img.shields.io/badge/license-Apache--2.0-12634f"></a>
</p>

<p align="center">
  <strong><a href="https://github.com/Filbert-Lab/MyBandLock/releases/latest">Download APK</a></strong> ·
  <a href="README.id.md">Bahasa Indonesia</a> ·
  <a href="SECURITY.md">Security &amp; verification</a> ·
  <a href="CONTRIBUTING.md">Build &amp; contribute</a>
</p>

**MyBandLock** helps you choose a 5 GHz or 6 GHz access point when your router gives every band the same Wi-Fi name. Pick one radio or several mesh nodes, then check which one your phone actually uses. The app runs offline, requires no root and has no Internet permission.

> [!IMPORTANT]
> MyBandLock uses [Android's Wi-Fi suggestion API](https://developer.android.com/develop/connectivity/wifi/wifi-suggest). Android makes the final connection decision. A registered suggestion cannot force a band, prevent roaming or block a 2.4 GHz connection.

<p align="center">
  <img src="docs/images/access.png" width="31%" alt="Permission checklist explaining why Android requires precise location">
  &nbsp;
  <img src="docs/images/scan.png" width="31%" alt="Two selected access points on 5 and 6 GHz with a disabled 2.4 GHz row">
  &nbsp;
  <img src="docs/images/profile.png" width="31%" alt="Dark mode showing a live 5 GHz match and the reset button">
</p>

<p align="center"><sub>Android UI rendered with fictional networks. The current app interface is in Indonesian.</sub></p>

## Get connected

1. **Install** the signed APK from [GitHub Releases](https://github.com/Filbert-Lab/MyBandLock/releases/latest). [Check its signature and checksum](SECURITY.md#verify-a-release). Android 11 or newer and a compatible Wi-Fi radio are required.
2. **Scan.** Turn on Wi-Fi and device location. Allow precise location while using the app, then tap **Pindai**. Android [requires location access for scan results](https://developer.android.com/develop/connectivity/wifi/wifi-scan). The app does not request GPS coordinates.
3. **Choose access points.** The SSID is the network name. Each radio has an address called a BSSID. Check the BSSIDs against your router, select the ones you trust under a single SSID and tap **Atur kunci**.
4. **Send the suggestion.** Confirm the security mode and enter your Wi-Fi password if required. Tap **Kirim saran** and approve the Android system prompt. Saving an additional encrypted copy is optional and off by default.
5. **Check the live card.** *Saran terdaftar* means Android has the suggestion. *Terhubung ke BSSID pilihan* means the observed network, BSSID and band match your selection.

**To undo**, tap **Unlock & Remove All**. This removes the app's suggestions, local profile and Keystore key. Your current connection may drop. Android profiles you created yourself stay in place.

## Which networks work?

| Network | Behavior |
| --- | --- |
| 2.4 GHz | Visible for comparison, excluded from selection |
| 5 GHz | WPA2-Personal, WPA3-Personal or explicit Open with a warning |
| 6 GHz | WPA3-Personal on supported devices and routers |
| Dual-mode or mesh | Pick multiple radios with a shared security mode. WPA3 is preferred where available |
| Enterprise, WEP, OWE, hidden or unknown security | Unavailable for selection |

One profile can be active at a time. The scanner shows frequency in MHz and signal in dBm. For example, −48 dBm is stronger than −75 dBm. Signal strength alone does not predict throughput.

<details>
<summary><strong>What if Android still uses 2.4 GHz?</strong></summary>

- Check the live BSSID, Wi-Fi suggestion approval and signal near the selected access point. A manually saved network can take priority.
- If you know the Wi-Fi password and have another way to reconnect, consider forgetting the old manual profile in Android Wi-Fi settings. MyBandLock never does this automatically.
- Check whether your phone and router support the target band. For a strict split, configure separate SSIDs on the router if it supports them.
- Android may throttle repeated scans. A notice indicates when cached results are displayed. Wait before scanning again.

</details>

## Privacy you can inspect

The [manifest](app/src/main/AndroidManifest.xml) blocks Internet and notification permissions during merging. A [Gradle check](app/build.gradle.kts) enforces the exact permission set for both builds. CI also inspects the packaged release APK.

| Android permissions | Purpose |
| --- | --- |
| `ACCESS_COARSE_LOCATION`, `ACCESS_FINE_LOCATION` | Request precise access to local scan results and Wi-Fi identifiers |
| `ACCESS_WIFI_STATE`, `CHANGE_WIFI_STATE` | Read Wi-Fi status, request a scan and manage the app's suggestions |
| `ACCESS_NETWORK_STATE` | Observe live network changes through [NetworkCallback](https://developer.android.com/reference/android/net/ConnectivityManager) |

Android manages the credentials needed for automatic connection. If you enable password storage, MyBandLock also saves an encrypted copy for resubmitting the same profile. Private app data is excluded from backups. No analytics, advertising, cloud sync or update checks run in the app.

- [Wi-Fi controller](app/src/main/java/app/mybandlock/WifiBandController.kt) · Scanning, band selection, Android callbacks and suggestion removal
- [Credential cipher](app/src/main/java/app/mybandlock/CredentialCipher.kt) · Android Keystore and AES-256-GCM
- [Profile store](app/src/main/java/app/mybandlock/ProfileStore.kt) · Encrypted metadata and optional credentials

## Build from source

Install JDK 21 and Android SDK Platform 37.1. The first build downloads dependencies. Later builds can use `--offline` once the cache is populated.

```sh
git clone https://github.com/Filbert-Lab/MyBandLock.git
cd MyBandLock
./gradlew assembleDebug testDebugUnitTest lintDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

On Windows use `.\gradlew.bat`. Debug builds use a different signing key from official releases. See [CONTRIBUTING.md](CONTRIBUTING.md) for emulator checks, the hardware test plan and release builds.

## Project

[Changelog](CHANGELOG.md) · [Report a bug](https://github.com/Filbert-Lab/MyBandLock/issues/new/choose) · [Report a vulnerability privately](https://github.com/Filbert-Lab/MyBandLock/security/advisories/new)

Copyright 2026 Filbert-Lab. Licensed under the [Apache License 2.0](LICENSE).
