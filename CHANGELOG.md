# Changelog

All notable changes to **MyBandLock** are documented here.

## [1.1.4](https://github.com/Filbert-Lab/MyBandLock/releases/tag/v1.1.4) · 2026-12-20

- Retry 5 GHz even on weak signals in strict 5 GHz-only mode. Automatic recovery requires background locking and can interrupt Wi-Fi.
- Require a fresh, compatible target for forced recovery. Space retries by 1, 3, then 10 minutes and leave a working 5 GHz link alone.

## [1.1.3](https://github.com/Filbert-Lab/MyBandLock/releases/tag/v1.1.3) · 2026-12-20

- Strict 5 GHz profiles keep their target without repeatedly disconnecting an active link. Android still controls roaming and can remain on 2.4 GHz.
- Keep the current 5 GHz mesh node during temporary signal drops and incomplete scans. Avoid tearing down existing suggestions before a replacement is accepted.
- Filter candidates by security mode and add regression tests for missing, stale and weak signals.

## [1.1.2](https://github.com/Filbert-Lab/MyBandLock/releases/tag/v1.1.2) · 2026-12-20

Faster reconnect recovery and distinct aggressive vs. zero-disconnect lock modes.

- **Aggressive `Paksa ketat` mode (`STRICT`):** Always forces back from the wrong band to your locked target BSSID (`0 ms` on first roam, flat `5 s` retry floor, `30 s` stability reset) without parking on 2.4 GHz.
- **Dedicated `rescueScan` timer:** Separates post-disconnect rescue scanning (`3 s` trigger, `4 s` independent throttle) from background scan timestamps, fixing cases where reconnects waited 20 seconds for Android's periodic scan timer.
- **Zero-disconnect `Stabil (tanpa putus)` mode preserved:** Continues to avoid mid-game/mid-call forced disconnects on Android 11–15 while using hardware BSSID blocklisting on Android 16+.

---

## [1.1.1](https://github.com/Filbert-Lab/MyBandLock/releases/tag/v1.1.1) · 2026-12-20

Stability, visual polish, and screen-sharing improvements—still **100% offline, zero `INTERNET` permission, zero ads/telemetry, and zero root**.

- **Zero-disconnect `Stabil (tanpa putus)` mode:** Never force-disconnects an active Wi-Fi connection on Android 11–15 during games, calls, or streams, letting transient firmware roams self-recover cleanly while keeping 5/6 GHz pinned on every connect/wake (Android 16+ continues to use hardware BSSID-only blocklisting).
- **Anti-thrash `Kunci ketat` mode:** Removes the 20-second backoff bypass and requires continuous 20-second wrong-band confirmation plus a fresh strong scan (`≥ -70 dBm`) with strict 2 / 5 / 10-minute backoff and blackout escalation (`≥ 8 s`), eliminating repeated connect-disconnect loops.
- **Redesigned Adaptive App Icon + Material You:** Full `<adaptive-icon>` (`mipmap-anydpi-v26`) with obsidian-sapphire gradient, cyan-to-Apple-Blue RF arcs, sculpted pearl-titanium padlock, Battery Green RF core, and an Android 13+ monochrome layer (`ic_launcher_monochrome`), paired with a matching in-app mark and GitHub hero banner.
- **Screen-share & livestream friendly `FLAG_SECURE`:** Removes global `FLAG_SECURE` from `MainActivity` so Status and Networks screens stay visible during screen sharing and demos, while password-entry dialogs (`ConfigureDialog` and `RetypePasswordDialog`) remain strictly protected by `SecureFlagPolicy.SecureOn` and `TextObfuscationMode.Hidden`.

---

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
