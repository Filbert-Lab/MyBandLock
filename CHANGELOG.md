# Changelog

All notable changes to **MyBandLock** are documented here.

## [1.1.0](https://github.com/Filbert-Lab/MyBandLock/releases/tag/v1.1.0) · 2026-12-20

Major engine upgrade and complete UI redesign—still **100% offline, zero `INTERNET` permission, zero ads/telemetry, and zero root**.

### Active Band Locking & Zero-Delay Recovery
- **Multi-network profiles & per-network targets:** Lock multiple Wi-Fi networks independently to **6 / 5 GHz** (tiered 6 → 5 GHz preference), **5 GHz only**, **6 GHz only**, or **2.4 GHz only**, with optional per-BSSID mesh pinning.
- **Zero-delay Strict mode (`Kunci ketat`):** Removes confirmation delay (`0 ms`) and recovers immediately on Layer-2 firmware roams without stalling on throttled scans or borderline RSSI.
- **Safe Fallback & Smart Roaming (`Fallback aman`):** Automatically steps down when target-band signal disappears, then re-locks cleanly using entry-RSSI gating to avoid disconnect blackouts. Roams automatically between router and mesh nodes when a target-band AP is ≥ +8 dB stronger.
- **Android 16+ (API 36+) hardware BSSID blocklisting:** Uses `WifiManager.disallowCurrentSuggestedNetwork` with `BlockingOption.setBlockingBssidOnly(true)` to block wrong-band BSSIDs in Android's `WifiBlocklistMonitor` / chip firmware roaming config with zero extra permissions.
- **Background watcher, watchdog & Quick Settings tile:** Location-typed Foreground Service (`LockService`), instant `NETWORK_STATE_CHANGED` + `NetworkCallback` detection, zero-dependency 15-minute `JobScheduler` watchdog (`WatchdogJobService`), auto-resume after reboot (`BootReceiver`), and a Quick Settings tile (`LockTileService`).
- **Diagnostics & resilience:** Detects blocking saved Android profiles, handles transient weak-signal 4-way handshake timeouts without freezing the lock, merges scan results across band-steering probes (2-minute TTL), and hides blank-SSID mesh/backhaul VAPs behind a quiet footer count.

### Apple-Inspired Instrument Redesign
- **New Light & OLED Dark visual system** ([DESIGN.md](DESIGN.md)): Crisp Frost Light (`#F5F5F7` / `#FFFFFF` / `#0071E3`) and Absolute Black OLED Dark (`#000000` / `#121214` / `#00D959` telemetry) built natively with Jetpack Compose + Material 3.
- **2-tab adaptive layout:** Clean **Status** (28 dp live RF telemetry hero with 4-bar RSSI meter and tabular `MHz` / `dBm` / `Mbps` readouts) and **Jaringan** (band-grouped scanner & BSSID selector) using `NavigationBar` on phones and `NavigationRail` on tablets (`≥ 680 dp`).
- **Custom vector iconography & brand-neutral Android 11+ UX:** Zero Unicode icon hacks, updated adaptive launcher icon and QS tile icon, and brand-neutral battery/settings flows for every Android 11+ manufacturer.

### Security & Verification
- Indexed AES-256-GCM Keystore encryption in `ProfileStore.kt` (zero plaintext SSIDs, BSSIDs, or passwords on disk; seamless migration from v1.0.0 storage).
- Expanded build-time & CI permission allowlist to the 10 approved local permissions (`FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_LOCATION`, `ACCESS_BACKGROUND_LOCATION`, `POST_NOTIFICATIONS`, `RECEIVE_BOOT_COMPLETED` added alongside v1.0.0's 5 permissions); `android.permission.INTERNET` remains strictly removed (`tools:node="remove"`).
- Expanded unit test coverage to 23 tests (`BandPolicyTest.kt`) plus real-OS emulator checks (`DeviceChecks.kt`).

---

## [1.0.0](https://github.com/Filbert-Lab/MyBandLock/releases/tag/v1.0.0) · 2026-12-20

First public Android release.

- Group nearby access points by SSID and inspect band, frequency, signal, and security.
- Select one or more compatible 5 GHz or 6 GHz BSSIDs with Android Wi-Fi suggestions.
- Compare the current connection with the selected radios in light or dark mode.
- Store profile metadata and an optional password copy using Android Keystore. Remove the profile and suggestions with one reset action.
- Verify the five-permission allowlist at build time.

Android 11 or later is required. The UI is in Indonesian. Android controls connection and roaming decisions.
