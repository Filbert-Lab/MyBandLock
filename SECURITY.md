# Security policy

Please report security or privacy issues through [GitHub private vulnerability reporting](https://github.com/Filbert-Lab/MyBandLock/security/advisories/new). Avoid public issues for vulnerabilities. Use fictional networks and include the app version, Android version, a minimal reproduction and the impact. Never submit passwords, real SSIDs or BSSIDs, full logs, device serials, private keys or unredacted screenshots.

Security fixes target the latest release. Install updates manually from [GitHub Releases](https://github.com/Filbert-Lab/MyBandLock/releases). The app has no network-based updater.

## Verify a release

Download the APK and `SHA256SUMS` from the same release. For version 1.0.0, run these commands in their download folder with Android SDK Build Tools on your PATH.

```sh
sha256sum -c SHA256SUMS
apksigner verify --verbose --print-certs MyBandLock-v1.0.0.apk
aapt2 dump permissions MyBandLock-v1.0.0.apk
```

In PowerShell compare `(Get-FileHash .\MyBandLock-v1.0.0.apk -Algorithm SHA256).Hash` with the value in `SHA256SUMS`. The checksum identifies the file. Check that signature verification succeeds and compare the **signer certificate SHA-256** with the fingerprint below. It is distinct from the APK checksum.

```text
b18667a585affb351ca821bad0954f34159da6cb01bae4b603409dab0acf75e5
```

Keep a trusted copy of the fingerprint. Stop if verification fails or the signer changes unexpectedly. The official package ID is `app.mybandlock`. Debug and self-signed builds have different certificates.

## Trust boundaries

- **App.** No Internet or notification permission. The [build check](app/build.gradle.kts) allows only `ACCESS_COARSE_LOCATION`, `ACCESS_FINE_LOCATION`, `ACCESS_WIFI_STATE`, `CHANGE_WIFI_STATE` and `ACCESS_NETWORK_STATE`. The launcher activity is exported. There is no background scanning service.
- **Android.** The Wi-Fi service holds network suggestions and credentials so it can reconnect. Android may choose other networks. A BSSID can be imitated. Verify the router and security mode independently.
- **Storage.** A key from [Android Keystore](https://developer.android.com/privacy-and-security/keystore) protects encrypted profile metadata and an optional password record with AES-256-GCM. Hardware protection depends on the device. Credentials are bound to the encrypted metadata and are never loaded into the input field. Backup and device transfer are disabled for app data.
- **Input and memory.** The password field masks every character. Screens use Android's secure window flag. A keyboard or compromised OS can still see input. Android's API needs a plaintext passphrase in process memory when a suggestion is submitted.
- **Reset.** Use **Unlock & Remove All** to remove this app's suggestions and delete the local file and key. If Android denies removal, check Wi-Fi control settings and retry. A separate manually saved network remains under Android's control.

## Release process

Build and lint from the release commit, verify both manifests and inspect the unsigned APK. Sign locally outside the repository, verify the APK and certificate, then publish the signed APK and its checksum. The release key is separate from users' on-device Keystore keys. Pull request builds never use the release key.
