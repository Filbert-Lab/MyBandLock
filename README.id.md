<p align="center">
  <img src="docs/images/hero-banner.svg" width="100%" alt="MyBandLock — Kunci Band Wi-Fi Presisi untuk Android 11+ · 100% Offline · Tanpa Root">
</p>

<p align="center">
  <a href="https://github.com/Filbert-Lab/MyBandLock/releases/latest"><img alt="Rilis terbaru" src="https://img.shields.io/github/v/release/Filbert-Lab/MyBandLock?style=for-the-badge&amp;color=0071E3&amp;label=rilis"></a>
  <a href="https://github.com/Filbert-Lab/MyBandLock/releases"><img alt="Total unduhan" src="https://img.shields.io/github/downloads/Filbert-Lab/MyBandLock/total?style=for-the-badge&amp;color=0F8A43&amp;label=unduhan"></a>
  <a href="https://github.com/Filbert-Lab/MyBandLock/actions/workflows/android.yml"><img alt="Android CI" src="https://img.shields.io/github/actions/workflow/status/Filbert-Lab/MyBandLock/android.yml?branch=main&amp;style=for-the-badge&amp;label=CI"></a>
</p>

<p align="center">
  <img alt="Android 11+" src="https://img.shields.io/badge/Android-11%2B-3DDC84?logo=android&amp;logoColor=white">
  <img alt="Tanpa Izin Internet" src="https://img.shields.io/badge/Izin_Internet-Diblokir_(0_akses)-0F8A43">
  <img alt="Tanpa Root" src="https://img.shields.io/badge/Root-Tidak_Perlu-0071E3">
  <a href="LICENSE"><img alt="Lisensi Apache 2.0" src="https://img.shields.io/badge/Lisensi-Apache--2.0-555555"></a>
</p>

<p align="center">
  <strong><a href="https://github.com/Filbert-Lab/MyBandLock/releases/latest">Unduh APK Bertanda Tangan</a></strong> &nbsp;·&nbsp;
  <a href="README.md">English</a> &nbsp;·&nbsp;
  <a href="#fitur-unggulan">Fitur</a> &nbsp;·&nbsp;
  <a href="#cara-kerja">Cara kerja</a> &nbsp;·&nbsp;
  <a href="SECURITY.md">Keamanan &amp; Verifikasi</a> &nbsp;·&nbsp;
  <a href="DESIGN.md">Sistem Desain</a> &nbsp;·&nbsp;
  <a href="CONTRIBUTING.md">Build</a>
</p>

---

**MyBandLock** mengunci HP Android ke Wi-Fi **6 GHz, 5 GHz, atau 2,4 GHz**—per jaringan, baik router tunggal maupun mesh/repeater—ketika semua band memakai nama SSID yang sama. Dibangun dengan Kotlin, Jetpack Compose, dan Material 3, aplikasi ini **100% offline tanpa izin `INTERNET`, tanpa iklan, tanpa telemetri/Crashlytics, dan tanpa root**.

> [!IMPORTANT]
> MyBandLock memakai [Wi-Fi Suggestion API resmi Android](https://developer.android.com/develop/connectivity/wifi/wifi-suggest). Android tetap menentukan koneksi akhir dan MyBandLock selalu membedakan *saran terdaftar* dari *koneksi nyata yang sedang dipakai*. Pada Android 11–15, firmware chip Wi-Fi masih bisa berpindah di dalam SSID yang sama—mode **Stabil (tanpa putus)** menjaga koneksi tetap hidup tanpa memutus game/panggilan, mode **Kunci ketat** memulihkan dengan pelindung anti putus-nyambung saat sinyal target kuat, dan pada **Android 16+ / API 36+** memblokir BSSID band salah langsung di blocklist firmware Android.

## Tangkapan Layar

<p align="center">
  <img src="docs/images/status-dark.png" width="23.5%" alt="Mode Gelap OLED menampilkan telemetri 5 GHz langsung, mode Kunci ketat, dan penghitung pemulihan otomatis">
  &nbsp;
  <img src="docs/images/status-light.png" width="23.5%" alt="Mode Terang menampilkan telemetri 6 GHz langsung, target 6/5 GHz, dan mode Fallback aman">
  &nbsp;
  <img src="docs/images/networks.png" width="23.5%" alt="Pemindai Wi-Fi per band menampilkan titik akses 6 GHz, 5 GHz, dan 2,4 GHz serta pemilihan BSSID mesh">
  &nbsp;
  <img src="docs/images/permissions.png" width="23.5%" alt="Daftar izin ramah privasi yang menjelaskan mengapa pemindaian Wi-Fi lokal membutuhkan akses lokasi">
</p>

<p align="center"><sub>Dirender langsung dari UI Compose dengan data jaringan fiktif. Tema Terang dan Gelap OLED mengikuti setelan sistem secara otomatis.</sub></p>

---

## Mengapa MyBandLock?

Router dual-band, tri-band (Wi-Fi 6E / 7), dan mesh umumnya menyiarkan **satu nama SSID untuk 2,4 GHz, 5 GHz, dan 6 GHz**. Karena sinyal 2,4 GHz lebih mudah menembus tembok, Android sering menurunkan koneksi 5 GHz yang cepat ke 2,4 GHz yang padat—membuat kecepatan turun drastis dan ping melonjak—meski sinyal 5 GHz masih layak dipakai.

| Aspek | MyBandLock |
| --- | --- |
| **Izin Internet** | **Diblokir permanen** (`tools:node="remove"` + audit CI `aapt2`) |
| **Iklan / Analitik / Crashlytics** | **Nihil** — tanpa pustaka jaringan dan tanpa pelacak |
| **Root atau ADB** | **Tidak perlu** — 100% API resmi Android 11+ |
| **Target band per jaringan** | **6 / 5 GHz** (bertingkat), **5 GHz saja**, **6 GHz saja**, **2,4 GHz saja** |
| **Dukungan banyak jaringan & mesh** | Ya — kunci Wi-Fi rumah, kantor, dan node repeater/mesh sekaligus |
| **Pemulihan saat pindah band** | **Mode Stabil (tanpa putus)**, **Kunci ketat anti putus-nyambung**, dan **blokir BSSID firmware API 36+** |
| **Enkripsi sandi & profil** | Android Keystore **AES-256-GCM** (tanpa SSID/BSSID/sandi teks biasa di disk) |
| **Kompatibilitas perangkat** | Netral merek untuk semua HP Android 11–17 |

---

## Fitur unggulan

| Fitur | Penjelasan |
| --- | --- |
| **Kunci band per jaringan** | Pilih **6 / 5 GHz** (prioritas 6 GHz lalu 5 GHz), **5 GHz saja**, **6 GHz saja**, atau **2,4 GHz saja** untuk setiap jaringan. |
| **Mode Stabil (`Stabil (tanpa putus)`)** | Mengunci 5/6 GHz saat menyambung/bangun tanpa pernah memutus paksa Wi-Fi yang sedang aktif di Android 11–15—aman untuk game online, panggilan suara, dan livestream. |
| **Mode Kunci ketat (`Kunci ketat`)** | Mempertahankan pin band target tanpa fallback dan menarik kembali koneksi jika tertahan di 2,4 GHz ≥ 20 detik saat pemindaian segar membuktikan sinyal target kuat (≥ −70 dBm), dilindungi backoff anti putus-nyambung 2 / 5 / 10 menit. |
| **Smart roaming mesh** | Otomatis berpindah antar-router/repeater di band target ketika titik akses lain **≥ +8 dB lebih kuat**, dengan histeresis anti bolak-balik. |
| **Blokir BSSID firmware Android 16+** | Pada API 36+, memakai `WifiManager.disallowCurrentSuggestedNetwork` (`setBlockingBssidOnly(true)`) agar Android memblokir BSSID band yang salah langsung di `WifiBlocklistMonitor` / firmware Wi-Fi—tanpa izin tambahan. |
| **Telemetri RF presisi** | Tampilan modern Terang & Gelap OLED ([DESIGN.md](DESIGN.md)) dengan indikator sinyal 4 batang, metrik tabular `MHz` / `dBm` / `Mbps`, BSSID aktif, sumber koneksi (*Saran MyBandLock* vs *Profil Android*), dan tombol cepat **Paksa kunci**. |
| **Pemindai cerdas per band** | Menggabungkan cache pemindaian (TTL 2 menit) agar band-steering router tidak menyembunyikan 2,4/5 GHz, serta menyembunyikan VAP mesh/backhaul tanpa nama di catatan kaki. |
| **Pemantau latar belakang & Quick Settings** | Foreground Service (`FOREGROUND_SERVICE_LOCATION`), watchdog `JobScheduler` 15 menit tanpa ketergantungan WorkManager, pulih otomatis setelah restart, dan ubin Quick Settings untuk jeda/lanjutkan sekali ketuk. |
| **Diagnostik otomatis** | Mendeteksi profil lama Android yang menghalangi kunci, status persetujuan saran sistem, serta tahan terhadap timeout 4-way handshake sesaat di sinyal lemah. |
| **Hapus total sekali ketuk** | **Unlock & Remove All** menghentikan pemantau, menghapus seluruh saran Wi-Fi dari Android, menghapus berkas profil terenkripsi, dan memusnahkan kunci Android Keystore. |

---

## Cara kerja

```text
                AP target tersedia                   AP target lain ≥ +8 dB lebih kuat
  ┌───────┐ ─────────────────────────▶ ┌──────────┐ ─────────────────────────────────▶ Smart Roam
  │ Mulai │                            │ TERKUNCI │
  └───────┘ ──┐                        │ pin BSSID│ ◀───┐  firmware pindah band:
              │ band target hilang     │          │     │  • Stabil: tetap online (tanpa putus)
              ▼                        └──────────┘     │  • Kunci ketat: pulih anti putus-nyambung
       ┌──────────────┐   lemah / putus     │  ▲        │  • API 36+: blokir BSSID di firmware
       │FALLBACK AMAN │ ◀───────────────────┘  │        │
       │ (band lain*) │ ───────────────────────┴────────┘  sinyal target kuat kembali
       └──────────────┘        * Khusus "Stabil (tanpa putus)". "Kunci ketat" mempertahankan pin.
```

### Struktur kode yang mudah diaudit

- [`WifiBandController.kt`](app/src/main/java/app/mybandlock/WifiBandController.kt) — Seluruh pemindaian Wi-Fi, `NetworkCallback`, deteksi roaming Layer-2, saran BSSID, `forceRepin`, dan blokir BSSID API 36+.
- [`LockPolicy.kt`](app/src/main/java/app/mybandlock/LockPolicy.kt) — Mesin keputusan murni untuk pemilihan band, smart roaming, pemulihan 0 ms, dan fallback aman (teruji penuh oleh unit test).
- [`LockEngine.kt`](app/src/main/java/app/mybandlock/LockEngine.kt) & [`LockService.kt`](app/src/main/java/app/mybandlock/LockService.kt) — Pemantau latar belakang ringan dan pemulihan otomatis.
- [`WatchdogJobService.kt`](app/src/main/java/app/mybandlock/WatchdogJobService.kt) — Penjaga 15 menit berbasis `JobScheduler` bawaan Android.
- [`CredentialCipher.kt`](app/src/main/java/app/mybandlock/CredentialCipher.kt) & [`ProfileStore.kt`](app/src/main/java/app/mybandlock/ProfileStore.kt) — Enkripsi Android Keystore AES-256-GCM tanpa menyimpan SSID, BSSID, atau sandi dalam teks biasa.

---

## Mulai menggunakan

1. **Pasang** APK bertanda tangan dari [GitHub Releases](https://github.com/Filbert-Lab/MyBandLock/releases/latest) (wajib Android 11+). Anda dapat [memeriksa checksum SHA-256 dan sertifikatnya](SECURITY.md#verify-a-release) terlebih dahulu.
2. **Lengkapi izin lokal.** Aktifkan Wi-Fi dan layanan lokasi, izinkan lokasi presisi (serta lokasi sepanjang waktu, notifikasi, dan baterai tanpa pembatasan agar pemantau latar belakang stabil).
3. **Pindai & kunci.** Buka tab **Jaringan**, ketuk **Pindai**, lalu ketuk **Kunci** pada jaringan dual-band/mesh Anda (atau centang BSSID tertentu). Pilih target band (**6 / 5 GHz**, **5 GHz**, **6 GHz**, atau **2,4 GHz**), pilih **Stabil (tanpa putus)** atau **Kunci ketat**, masukkan sandi Wi-Fi, lalu ketuk **Aktifkan kunci**.
4. **Setujui saran sistem.** Ketuk **Izinkan** pada notifikasi permintaan saran Wi-Fi Android. Jika HP masih tersambung lewat profil lama bawaan Android, buka **Setelan Wi-Fi** lalu pilih **Lupakan** pada salinan lama tersebut sekali saja.
5. **Pantau di tab Status.** Kartu telemetri langsung menampilkan band aktif, frekuensi (`MHz`), sinyal (`dBm`), kecepatan tautan (`Mbps`), dan sumber *Saran MyBandLock*.

Untuk mengembalikan semuanya seperti semula, ketuk **Unlock & Remove All**.

---

## Kompatibilitas jaringan

| Jaringan / Band | Dukungan |
| --- | --- |
| **6 GHz** (Wi-Fi 6E / 7) | WPA3-Personal (SAE) pada perangkat dan router yang mendukung |
| **5 GHz** | WPA2-Personal, WPA3-Personal, transisi WPA2/WPA3, atau Open (dengan konfirmasi risiko) |
| **2,4 GHz** | Tampil sebagai pembanding dan dapat dipilih pada mode **2,4 GHz saja** |
| **Mesh & repeater** | Smart roaming otomatis di semua node band target atau kunci beberapa BSSID sekaligus |
| **Enterprise (802.1X), WEP, OWE, SSID tersembunyi** | Tidak didukung |

---

## Privasi & audit izin

Manifest aplikasi secara tegas menghapus `android.permission.INTERNET` (`tools:node="remove"`), diperiksa otomatis oleh [Gradle](app/build.gradle.kts) di setiap build dan diaudit ulang pada APK rilis oleh [GitHub Actions CI](.github/workflows/android.yml) memakai `aapt2 dump permissions`.

| Izin Android | Fungsi |
| --- | --- |
| `ACCESS_COARSE_LOCATION`, `ACCESS_FINE_LOCATION` | Wajib dari Android untuk membaca hasil pemindaian, SSID, dan BSSID lokal (tanpa pelacakan GPS) |
| `ACCESS_BACKGROUND_LOCATION` | Memungkinkan pemantau membaca band Wi-Fi saat layar mati atau aplikasi di latar belakang |
| `ACCESS_WIFI_STATE`, `CHANGE_WIFI_STATE` | Membaca status Wi-Fi, memindai, mendaftarkan saran, dan memblokir BSSID salah di API 36+ |
| `ACCESS_NETWORK_STATE` | Memantau koneksi dan validasi internet secara langsung lewat `NetworkCallback` |
| `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_LOCATION` | Menjaga pemantau kunci tetap berjalan di latar belakang |
| `POST_NOTIFICATIONS` | Menampilkan status kunci dan peringatan (`VISIBILITY_PRIVATE`, tanpa SSID/BSSID/sandi) |
| `RECEIVE_BOOT_COMPLETED` | Mengaktifkan kembali pemantau otomatis setelah HP dinyalakan ulang |
| ~~`INTERNET`~~ | **Dihapus tegas (`tools:node="remove"`) — dijamin 0 koneksi jaringan** |

- Dialog input sandi Wi-Fi mengaktifkan `FLAG_SECURE` dan penyamaran karakter (`TextObfuscationMode.Hidden`) sehingga sandi tidak ikut terekam saat screenshot atau screen-share, sementara layar utama tetap dapat dibagikan untuk demo.
- Backup awan dan transfer perangkat dinonaktifkan (`allowBackup="false"`, `data_extraction_rules.xml`), serta tidak ada SSID/BSSID/sandi yang dicatat ke log.

---

## Tanya jawab

<details>
<summary><strong>HP masih memakai 2,4 GHz lewat "Profil Android"</strong></summary>

Android memprioritaskan jaringan yang Anda simpan secara manual dibanding saran aplikasi. Buka **Setelan Wi-Fi**, pilih jaringan tersebut, lalu ketuk **Lupakan** sekali saja (pastikan Anda mengingat sandi Wi-Fi). Setelah itu Android akan menyambung otomatis melalui saran terkunci MyBandLock.
</details>

<details>
<summary><strong>Mengapa Android 11–15 masih bisa sesaat menyentuh 2,4 GHz sebelum ditarik kembali?</strong></summary>

Pada Android 11–15, firmware chip Wi-Fi atau fitur *Band Steering* router dapat melakukan roaming Layer-2 mandiri dalam satu SSID yang sama, sedangkan API sistem untuk mematikan roaming per-SSID hanya dibuka untuk aplikasi sistem / Device Owner. Gunakan mode **Stabil (tanpa putus)** agar game/panggilan tidak pernah terputus (dengan tombol manual **Paksa kunci** bila diperlukan), atau **Kunci ketat** untuk pemulihan otomatis berpelindung anti putus-nyambung saat sinyal 5/6 GHz kuat (`≥ −70 dBm`). Pada **Android 16+**, MyBandLock memblokir BSSID 2,4 GHz langsung di blocklist firmware. Untuk jaminan fisik 100% tanpa pindah sedetik pun di Android 11–15, pisahkan nama SSID 5 GHz dan 2,4 GHz (dan pilih channel 5 GHz yang sepi di router).
</details>

<details>
<summary><strong>Apakah cocok untuk semua merek HP Android?</strong></summary>

Ya. MyBandLock memakai API standar Android 11–17 yang netral terhadap merek perangkat (Samsung, Pixel, Xiaomi, OPPO, OnePlus, Realme, vivo, Motorola, ASUS, Sony, Nothing, dll.). Pada HP dengan pembatasan baterai latar belakang ketat, atur baterai MyBandLock ke **Tanpa pembatasan** lewat Info Aplikasi.
</details>

---

## Build dari sumber

Gunakan JDK 17+ (disarankan JDK 21) dan Android SDK Platform 37.1 (`build-tools;37.0.0`).

```sh
git clone https://github.com/Filbert-Lab/MyBandLock.git
cd MyBandLock
./gradlew assembleDebug testDebugUnitTest lintDebug
```

Di Windows gunakan `.\gradlew.bat`. Lihat [CONTRIBUTING.md](CONTRIBUTING.md) untuk uji emulator, verifikasi, dan panduan kontribusi.

[Changelog](CHANGELOG.md) · [Sistem Desain](DESIGN.md) · [Keamanan](SECURITY.md) · [Laporkan Bug](https://github.com/Filbert-Lab/MyBandLock/issues/new/choose) · [Laporkan Celah Keamanan Privat](https://github.com/Filbert-Lab/MyBandLock/security/advisories/new) · [Lisensi Apache 2.0](LICENSE)
