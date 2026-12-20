<p align="center">
  <img src="docs/images/hero-banner.svg" width="100%" alt="MyBandLock — Precision Wi-Fi Band Lock for Android 11+ · 100% Offline · No Root">
</p>

<p align="center">
  <a href="https://github.com/Filbert-Lab/MyBandLock/releases/latest"><img alt="Latest release" src="https://img.shields.io/github/v/release/Filbert-Lab/MyBandLock?style=for-the-badge&amp;color=0071E3&amp;label=release"></a>
  <a href="https://github.com/Filbert-Lab/MyBandLock/releases"><img alt="GitHub downloads" src="https://img.shields.io/github/downloads/Filbert-Lab/MyBandLock/total?style=for-the-badge&amp;color=0F8A43&amp;label=downloads"></a>
  <a href="https://github.com/Filbert-Lab/MyBandLock/actions/workflows/android.yml"><img alt="Android CI" src="https://img.shields.io/github/actions/workflow/status/Filbert-Lab/MyBandLock/android.yml?branch=main&amp;style=for-the-badge&amp;label=CI"></a>
</p>

<p align="center">
  <img alt="Android 11+" src="https://img.shields.io/badge/Android-11%2B-3DDC84?logo=android&amp;logoColor=white">
  <img alt="Zero Internet" src="https://img.shields.io/badge/Internet_Permission-Blocked_(0_calls)-0F8A43">
  <img alt="No Root" src="https://img.shields.io/badge/Root-Not_Required-0071E3">
  <a href="LICENSE"><img alt="Apache License 2.0" src="https://img.shields.io/badge/License-Apache--2.0-555555"></a>
</p>

<p align="center">
  <strong><a href="https://github.com/Filbert-Lab/MyBandLock/releases/latest">Download Signed APK</a></strong> &nbsp;·&nbsp;
  <a href="README.id.md">Bahasa Indonesia</a> &nbsp;·&nbsp;
  <a href="#-features">Features</a> &nbsp;·&nbsp;
  <a href="#-how-it-works">How it works</a> &nbsp;·&nbsp;
  <a href="SECURITY.md">Security &amp; Verification</a> &nbsp;·&nbsp;
  <a href="DESIGN.md">Design System</a> &nbsp;·&nbsp;
  <a href="CONTRIBUTING.md">Build</a>
</p>

---

**MyBandLock** locks your Android phone to **6 GHz, 5 GHz, or 2.4 GHz Wi-Fi**—per network, across single routers and multi-node mesh setups—when all bands share the same SSID. Built with Kotlin, Jetpack Compose, and Material 3, it is **100% offline with zero `INTERNET` permission, zero ads, zero telemetry/Crashlytics, and zero root**.

> [!IMPORTANT]
> MyBandLock uses Android's official [Wi-Fi Suggestion API](https://developer.android.com/develop/connectivity/wifi/wifi-suggest). Android always makes the final connection decision and clearly separates *registered suggestions* from the *actual observed connection*. On Android 11–15, Wi-Fi chip firmware can still roam inside a shared SSID—**Stabil (tanpa putus)** mode avoids disruptive mid-game/mid-call disconnects, **Kunci ketat** adds anti-thrash guarded auto-recovery when 5/6 GHz is strong, and **Android 16+ (API 36+)** blocks wrong-band BSSIDs directly in Android's firmware roaming blocklist.

## Screenshots

<p align="center">
  <img src="docs/images/status-dark.png" width="23.5%" alt="OLED Dark mode showing live 5 GHz RF telemetry, Strict Lock mode, and automatic recovery counter">
  &nbsp;
  <img src="docs/images/status-light.png" width="23.5%" alt="Light mode showing live 6 GHz telemetry, tiered 6/5 GHz target, and Safe Fallback mode">
  &nbsp;
  <img src="docs/images/networks.png" width="23.5%" alt="Band-grouped Wi-Fi scanner showing 6 GHz, 5 GHz, and 2.4 GHz access points with mesh BSSID selection">
  &nbsp;
  <img src="docs/images/permissions.png" width="23.5%" alt="Privacy-first permission checklist explaining why local Wi-Fi scanning requires location access">
</p>

<p align="center"><sub>Rendered directly from the Compose UI using fictional networks. Interface language is currently Indonesian; Light &amp; OLED Dark themes follow system settings automatically.</sub></p>

---

## Why MyBandLock?

Dual-band, tri-band (Wi-Fi 6E / 7), and mesh routers commonly broadcast **one SSID across 2.4 GHz, 5 GHz, and 6 GHz**. Because 2.4 GHz travels farther through walls, Android frequently drops a fast 5 GHz link onto congested 2.4 GHz—cutting real throughput and spiking latency—even when 5 GHz is still perfectly usable.

MyBandLock solves this with **full architectural transparency**:

| What you get | MyBandLock |
| --- | --- |
| **Internet permission** | **Hard-blocked** (`tools:node="remove"` + CI `aapt2` audit) |
| **Telemetry / Crashlytics / Ads** | **None** — zero network stack, zero SDK trackers |
| **Root or ADB required** | **No** — standard Android 11+ framework APIs |
| **Per-network band targets** | **6 / 5 GHz** (tiered), **5 GHz only**, **6 GHz only**, **2.4 GHz only** |
| **Multi-network & mesh support** | Yes — lock home, office, and repeater/mesh nodes |
| **Wrong-band recovery** | **Zero-disconnect Stabil mode**, **anti-thrash Strict recovery**, and **API 36+ firmware BSSID blocklist** |
| **Credential encryption** | Android Keystore **AES-256-GCM** (indexed, zero plaintext SSIDs on disk) |
| **Device compatibility** | Brand-neutral Android 11–17 across all major OEMs |

---

## Features

| Feature | Details |
| --- | --- |
| **Per-network band locking** | Choose **6 / 5 GHz** (prefers 6 GHz, steps down to 5 GHz), **5 GHz only**, **6 GHz only**, or **2.4 GHz only** for each saved network. |
| **Zero-disconnect Stabil mode (`Stabil (tanpa putus)`)** | Pins 5/6 GHz on every connect/wake and never force-disconnects an active Wi-Fi session on Android 11–15—ideal for online gaming, voice calls, and livestreams. |
| **Anti-thrash Strict mode (`Kunci ketat`)** | Keeps your band pin active without fallback and recovers automatically if stuck on 2.4 GHz for ≥ 20 s while a fresh scan confirms strong target signal (≥ −70 dBm), protected by 2 / 5 / 10-minute anti-loop backoff. |
| **Smart mesh roaming** | Automatically moves between router and mesh/repeater nodes on your target band when another AP is **≥ +8 dB stronger**, with hysteresis to avoid flapping. |
| **Android 16+ hardware BSSID blocking** | On API 36+, calls `WifiManager.disallowCurrentSuggestedNetwork` with `BlockingOption.setBlockingBssidOnly(true)` so Android pushes the wrong-band BSSID straight to `WifiBlocklistMonitor` / chip firmware—zero extra permissions. |
| **Live RF telemetry instrument** | Precision Apple-inspired Light & OLED Dark interface ([DESIGN.md](DESIGN.md)) with 4-bar RSSI meter, tabular `MHz` / `dBm` / `Mbps` metrics, live BSSID, connection source (*Saran MyBandLock* vs *Profil Android*), and one-tap **Paksa kunci**. |
| **Smart band-grouped scanner** | Merges recent scan results (2-minute TTL) so router band-steering probe suppression never hides a band, and folds blank-SSID mesh/backhaul VAPs into a quiet footer count. |
| **Background watcher & Quick Settings tile** | Location-typed Foreground Service, zero-dependency 15-minute `JobScheduler` watchdog, automatic restore after reboot, and one-tap pause/resume from the Quick Settings shade. |
| **Actionable diagnostics** | Spots old saved Android Wi-Fi copies blocking your suggestion, pending/rejected system approval, or rejected passphrases—and recovers gracefully from weak-signal 4-way handshake timeouts. |
| **One-tap complete wipe** | **Unlock & Remove All** stops the watcher and watchdog, removes every suggestion from Android, deletes encrypted profile files, and destroys the Keystore key. |

---

## How it works

```text
               target AP available                  stronger target AP (≥ +8 dB)
  ┌───────┐ ─────────────────────────▶ ┌──────────┐ ─────────────────────────────▶ Smart Roam
  │ Start │                            │  LOCKED  │
  └───────┘ ──┐                        │ pinned   │ ◀───┐  firmware roamed off band:
              │ target band absent     │ BSSID    │     │  • Stabil: stays online (no drop)
              ▼                        └──────────┘     │  • Strict: guarded anti-thrash recovery
       ┌──────────────┐   weak / gone       │  ▲        │  • API 36+: BSSID firmware blocklist
       │ SAFE FALLBACK│ ◀───────────────────┘  │        │
       │  (any band*) │ ───────────────────────┴────────┘  target band strong again
       └──────────────┘        * "Stabil (tanpa putus)" only. "Kunci ketat" keeps the pin active.
```

### Auditable architecture

Every sensitive responsibility is isolated into a small, readable Kotlin file:

| File | Responsibility |
| --- | --- |
| [`WifiBandController.kt`](app/src/main/java/app/mybandlock/WifiBandController.kt) | Single auditable entry point for scanning, `NetworkCallback` / L2 roam broadcasts, suggestion pinning, `forceRepin`, and API 36+ BSSID blocklisting |
| [`LockPolicy.kt`](app/src/main/java/app/mybandlock/LockPolicy.kt) | Pure Kotlin state machine for band selection, smart roaming, Strict 0 ms recovery, Safe Fallback, and backoff/reset rules (100% unit tested) |
| [`LockEngine.kt`](app/src/main/java/app/mybandlock/LockEngine.kt) | Orchestrates policy ticks, service sync, auth-timeout resilience, and alert management |
| [`LockService.kt`](app/src/main/java/app/mybandlock/LockService.kt) | Lightweight `FOREGROUND_SERVICE_LOCATION` watcher with conservative scan budgeting |
| [`WatchdogJobService.kt`](app/src/main/java/app/mybandlock/WatchdogJobService.kt) | Zero-dependency 15-minute `JobScheduler` watchdog (no WorkManager bloat) |
| [`CredentialCipher.kt`](app/src/main/java/app/mybandlock/CredentialCipher.kt) | Direct Android Keystore `AES/GCM/NoPadding` encryption with per-record AAD |
| [`ProfileStore.kt`](app/src/main/java/app/mybandlock/ProfileStore.kt) | Encrypted multi-network storage using numeric indices—zero plaintext SSIDs, BSSIDs, or passwords on disk |
| [`LockTileService.kt`](app/src/main/java/app/mybandlock/LockTileService.kt) | Quick Settings tile to pause or resume locking from the notification shade |

---

## Quick start

1. **Install** the signed APK from [GitHub Releases](https://github.com/Filbert-Lab/MyBandLock/releases/latest) (Android 11+ required). You can [verify its SHA-256 checksum and signing certificate](SECURITY.md#verify-a-release) before installing.
2. **Grant local access.** Enable Wi-Fi and device location, then allow precise location (plus background location, notifications, and unrestricted battery for uninterrupted background locking).
3. **Scan & lock.** Open the **Jaringan** tab, tap **Pindai**, then tap **Kunci** on your dual-band/mesh network (or select specific BSSIDs). Pick your target band (**6 / 5 GHz**, **5 GHz**, **6 GHz**, or **2.4 GHz**), choose **Stabil (tanpa putus)** or **Kunci ketat**, enter the Wi-Fi passphrase, and tap **Aktifkan kunci**.
4. **Approve & verify.** Tap **Allow** on Android's one-time Wi-Fi suggestion prompt. If Android stays on your old manually saved Wi-Fi profile, open Wi-Fi Settings and **Forget** that old copy once so Android hands control to MyBandLock.
5. **Confirm on Status.** Watch the live telemetry hero confirm your band, frequency (`MHz`), signal (`dBm`), link speed (`Mbps`), and *Saran MyBandLock* source.

To revert everything cleanly, tap **Unlock & Remove All**.

---

## Network compatibility

| Network / Band | Support |
| --- | --- |
| **6 GHz** (Wi-Fi 6E / 7) | WPA3-Personal (SAE) on supported phones and routers |
| **5 GHz** | WPA2-Personal, WPA3-Personal, WPA2/WPA3 Transition, or Open (with risk confirmation) |
| **2.4 GHz** | Visible for comparison and selectable when locking explicitly to **2.4 GHz only** |
| **Mesh & repeaters** | Automatic smart roaming across all target-band nodes or explicit multi-BSSID pinning |
| **Enterprise (802.1X), WEP, OWE, hidden SSID** | Not supported |

---

## Privacy & verifiable permissions

MyBandLock is **100% offline by construction**. The [manifest](app/src/main/AndroidManifest.xml) strips `android.permission.INTERNET` with `tools:node="remove"`, a [Gradle task](app/build.gradle.kts) verifies every merged manifest at build time, and [GitHub Actions CI](.github/workflows/android.yml) inspects every packaged release APK with `aapt2 dump permissions`.

| Permission | Purpose |
| --- | --- |
| `ACCESS_COARSE_LOCATION`, `ACCESS_FINE_LOCATION` | Required by Android to read local Wi-Fi scan results, SSIDs, and BSSIDs (zero GPS tracking) |
| `ACCESS_BACKGROUND_LOCATION` | Allows the background watcher to read live Wi-Fi state when the screen is off or the app is closed |
| `ACCESS_WIFI_STATE`, `CHANGE_WIFI_STATE` | Inspect Wi-Fi state, trigger scans, manage suggestions, and block wrong-band BSSIDs on API 36+ |
| `ACCESS_NETWORK_STATE` | Observe live network capabilities and internet validation via `ConnectivityManager.NetworkCallback` |
| `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_LOCATION` | Keep the lightweight Wi-Fi band watcher active in the background |
| `POST_NOTIFICATIONS` | Ongoing lock status notification and alerts (`VISIBILITY_PRIVATE`, zero SSIDs/BSSIDs/passwords) |
| `RECEIVE_BOOT_COMPLETED` | Automatically resume active locks after a phone restart |
| ~~`INTERNET`~~ | **Explicitly removed (`tools:node="remove"`) — guaranteed 0 network requests** |

- Password-entry dialogs enforce `FLAG_SECURE` and `TextObfuscationMode.Hidden`; saved passwords are write-only and never displayed back in plaintext (main Status/Networks screens stay visible for screen sharing and demos).
- App backups and cloud/device transfers are disabled (`allowBackup="false"`, `data_extraction_rules.xml`).
- No real SSIDs, BSSIDs, MAC addresses, or passphrases are ever logged.

---

## FAQ & troubleshooting

<details>
<summary><strong>Android stays on 2.4 GHz via "Profil Android" instead of MyBandLock</strong></summary>

Android prioritizes networks you manually saved in System Wi-Fi Settings over app suggestions. Open **Setelan Wi-Fi**, tap your network, and choose **Forget / Lupakan** once (make sure you know your Wi-Fi password). Android will then automatically connect through MyBandLock's locked suggestion.
</details>

<details>
<summary><strong>Why can Android 11–15 still momentarily touch 2.4 GHz before recovering?</strong></summary>

On Android 11–15, Wi-Fi chip firmware or router Band Steering can perform autonomous Layer-2 roaming inside a shared SSID, and Android's system API to disable per-SSID roaming (`setPerSsidRoamingMode`) is restricted to Device Owners / system apps. Use **Stabil (tanpa putus)** if you want zero mid-game/mid-call disconnects (plus one-tap **Paksa kunci** whenever needed), or **Kunci ketat** for guarded anti-thrash recovery when 5/6 GHz is strong (`≥ −70 dBm`). On **Android 16+**, MyBandLock blocks the 2.4 GHz BSSID directly in Android's firmware blocklist. For a 100% physical hardware guarantee on Android 11–15, splitting 5 GHz and 2.4 GHz into separate SSIDs (and choosing a clean 5 GHz channel on your router) is the only hardware-level switch.
</details>

<details>
<summary><strong>Does MyBandLock work on Samsung, Xiaomi, OPPO, OnePlus, Realme, vivo, Pixel, etc.?</strong></summary>

Yes. MyBandLock uses standard Android 11–17 APIs and brand-neutral settings flows (universal App Info battery guidance, `JobScheduler` watchdog, and standard `NetworkCallback` / `WifiNetworkSuggestion` APIs). On phones with aggressive background battery killers, set MyBandLock's battery usage to **Unrestricted** from App Info.
</details>

<details>
<summary><strong>How do I verify the APK signature and permissions myself?</strong></summary>

See [SECURITY.md](SECURITY.md#verify-a-release) for exact `sha256sum`, `apksigner verify --print-certs`, and `aapt2 dump permissions` commands plus the official signing certificate SHA-256 fingerprint.
</details>

---

## Build from source

Install JDK 17+ (JDK 21 recommended) and Android SDK Platform 37.1 (`build-tools;37.0.0`). After the first dependency download, builds can run with `--offline`.

```sh
git clone https://github.com/Filbert-Lab/MyBandLock.git
cd MyBandLock
./gradlew assembleDebug testDebugUnitTest lintDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

On Windows, use `.\gradlew.bat`. Debug builds use a separate signing key from official releases. See [CONTRIBUTING.md](CONTRIBUTING.md) for emulator instrumentation tests (`DeviceChecks`), release builds, and review rules.

---

## Project

[Changelog](CHANGELOG.md) · [Design System](DESIGN.md) · [Security Policy](SECURITY.md) · [Report a Bug](https://github.com/Filbert-Lab/MyBandLock/issues/new/choose) · [Private Vulnerability Report](https://github.com/Filbert-Lab/MyBandLock/security/advisories/new)

Copyright 2026 Filbert-Lab. Licensed under the [Apache License 2.0](LICENSE).
