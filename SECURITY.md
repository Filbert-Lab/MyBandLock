# Security policy

Please report security or privacy issues through [GitHub private vulnerability reporting](https://github.com/Filbert-Lab/MyBandLock/security/advisories/new). Avoid public issues for vulnerabilities. Use fictional networks and include the app version, Android version, a minimal reproduction, and the impact. Never submit passwords, real SSIDs or BSSIDs, full logs, device serials, private keys, or unredacted screenshots.

Security fixes target the latest release. Install updates manually from [GitHub Releases](https://github.com/Filbert-Lab/MyBandLock/releases). The app has no network access and no in-app updater.

## Verify a release

Download the signed APK and `SHA256SUMS` from the same release. For version 1.1.1, run these commands in your download folder with Android SDK Build Tools on your `PATH`:

```sh
sha256sum -c SHA256SUMS
apksigner verify --verbose --print-certs MyBandLock-v1.1.1.apk
aapt2 dump permissions MyBandLock-v1.1.1.apk
```

In PowerShell, compare `(Get-FileHash .\MyBandLock-v1.1.1.apk -Algorithm SHA256).Hash` with the value in `SHA256SUMS`. Confirm that signature verification succeeds, `android.permission.INTERNET` is absent from `aapt2 dump permissions`, and the **signer certificate SHA-256** matches the fingerprint below (distinct from the APK file checksum):

```text
b18667a585affb351ca821bad0954f34159da6cb01bae4b603409dab0acf75e5
```

Keep a trusted copy of this fingerprint. Stop if verification fails or the signer changes unexpectedly. The official package ID is `app.mybandlock`. Debug and self-signed builds use different certificates.

## Trust boundaries

- **Zero network capability.** `android.permission.INTERNET` is explicitly stripped during manifest merging (`tools:node="remove"`). The [Gradle audit task](app/build.gradle.kts) and [GitHub Actions CI](.github/workflows/android.yml) enforce the exact 10-permission allowlist on every debug and release APK:
  - `ACCESS_COARSE_LOCATION`, `ACCESS_FINE_LOCATION`, `ACCESS_BACKGROUND_LOCATION`
  - `ACCESS_WIFI_STATE`, `CHANGE_WIFI_STATE`, `ACCESS_NETWORK_STATE`
  - `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_LOCATION`
  - `POST_NOTIFICATIONS`, `RECEIVE_BOOT_COMPLETED`
- **Background watcher & notifications.** Active band locking uses a location-typed Foreground Service (`LockService`) backed by a zero-dependency 15-minute `JobScheduler` watchdog (`WatchdogJobService`), `BootReceiver`, and Quick Settings tile (`LockTileService`). Status and alert notifications use `VISIBILITY_PRIVATE` and never include SSIDs, BSSIDs, MAC addresses, or passphrases.
- **Android Wi-Fi framework.** Android stores registered suggestions and credentials so it can auto-join and roam. Android makes the final connection decision. On Android 11–15, Wi-Fi chip firmware can still roam inside the same SSID; MyBandLock detects this immediately and re-pins the target BSSID (and on Android 16+ / API 36+, calls `WifiManager.disallowCurrentSuggestedNetwork` with BSSID-only blocking). A BSSID can be spoofed—verify your router and security mode independently.
- **Encrypted local storage.** A key in [Android Keystore](https://developer.android.com/privacy-and-security/keystore) (`CredentialCipher.kt`) protects multi-network profile metadata and optional per-profile credentials using AES-256-GCM with profile-bound AAD. Neither SSIDs, BSSIDs, nor passwords are written in plaintext on disk (JSON keys are numeric indices, not SSIDs). Hardware backing depends on the device. Cloud backup and device-to-device transfer are disabled (`allowBackup="false"` and `data_extraction_rules.xml`).
- **Input and memory.** Password fields are write-only and masked (`TextObfuscationMode.Hidden`). Password-entry dialogs (`ConfigureDialog`, `RetypePasswordDialog`) enforce Android's `FLAG_SECURE` window flag so screenshots and screen-sharing/livestreaming cannot capture passphrases, while the main Status and Networks screens remain visible for normal sharing and demos. A keyboard or compromised OS can still observe typed input. Android's `WifiNetworkSuggestion` API requires a plaintext passphrase in process memory while registering a suggestion.
- **Complete wipe on reset.** Tap **Unlock & Remove All** to stop the watcher and watchdog, remove all of this app's suggestions from Android, delete local encrypted profile files, and destroy the Keystore key. Manually saved Android Wi-Fi profiles remain under Android's control.

## Release process

Build and lint from the release commit, verify both merged manifests, run unit and emulator checks, and inspect the unsigned release APK permissions with `aapt2`. Sign locally outside the repository, verify the signed APK and certificate fingerprint with `apksigner`, then publish only the signed APK and `SHA256SUMS` to GitHub Releases. The release signing key is separate from users' on-device Keystore keys. Pull request builds never touch the release key.
