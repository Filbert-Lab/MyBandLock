<p align="center"><img src="docs/images/banner.svg" alt="MyBandLock · Android 11+ · Offline · Tanpa root" width="100%"></p>

<p align="center">
  <strong><a href="https://github.com/Filbert-Lab/MyBandLock/releases/latest">Unduh APK</a></strong> ·
  <a href="README.md">English</a> ·
  <a href="SECURITY.md">Keamanan</a> ·
  <a href="CONTRIBUTING.md">Kontribusi</a>
</p>

**MyBandLock** membantu memilih Wi-Fi 5 GHz atau 6 GHz saat router memakai satu nama untuk beberapa band. Pilih satu titik akses atau beberapa node mesh, lalu lihat koneksi yang benar-benar dipakai HP. Aplikasi bekerja offline tanpa root dan tanpa izin internet.

> [!IMPORTANT]
> [Android menentukan koneksi akhir](https://developer.android.com/develop/connectivity/wifi/wifi-suggest). Saran yang terdaftar tidak menjamin HP akan selalu berada di band pilihan. Android masih bisa berpindah ke 2,4 GHz.

<p align="center">
  <img src="docs/images/access.png" width="31%" alt="Daftar izin yang dibutuhkan">
  &nbsp;
  <img src="docs/images/scan.png" width="31%" alt="Memilih titik akses 5 GHz dan 6 GHz">
  &nbsp;
  <img src="docs/images/profile.png" width="31%" alt="Status koneksi dan tombol hapus dalam mode gelap">
</p>

<p align="center"><sub>Pratinjau dari UI aplikasi dengan data jaringan fiktif.</sub></p>

## Mulai menggunakan

1. Unduh berkas `.apk` dari [rilis resmi](https://github.com/Filbert-Lab/MyBandLock/releases/latest). [Periksa checksum dan tanda tangan](SECURITY.md#verify-a-release), lalu buka berkas di HP Android 11 atau lebih baru.
2. Aktifkan Wi-Fi dan layanan lokasi. Izinkan lokasi presisi **saat aplikasi digunakan**, lalu ketuk **Pindai**. Android [memerlukan izin lokasi untuk hasil pemindaian](https://developer.android.com/develop/connectivity/wifi/wifi-scan). Aplikasi tidak meminta koordinat GPS.
3. SSID adalah nama jaringan. BSSID adalah alamat radio titik akses. Cocokkan dengan daftar di router sebelum memasukkan sandi. Pilih satu atau beberapa BSSID dalam jaringan yang sama lalu ketuk **Atur kunci**.
4. Periksa mode keamanan, isi sandi bila diperlukan dan tekan **Kirim saran**. Setujui permintaan sistem Android jika muncul.
5. Lihat kartu **Koneksi saat ini**. *Saran terdaftar* berarti Android menyimpan saran. *Terhubung ke BSSID pilihan* berarti nama, BSSID, dan band koneksi sesuai pilihan.

Untuk mengganti profil, pilih **Unlock & Remove All**. MyBandLock menghapus semua saran miliknya, profil lokal dan kunci enkripsi. Koneksi bisa terputus. Profil manual di Android tetap tersimpan.

## Kompatibilitas

| Jaringan | Dukungan |
| --- | --- |
| 2,4 GHz | Ditampilkan sebagai pembanding |
| 5 GHz | WPA2-Personal, WPA3-Personal, atau Open dengan konfirmasi risiko |
| 6 GHz | WPA3-Personal, jika HP dan router mendukungnya |
| Mesh | Beberapa BSSID dengan SSID dan mode keamanan yang sama |
| Enterprise, WEP, OWE, SSID tersembunyi, mode tak dikenal | Tidak dapat dipilih |

Sinyal −48 dBm lebih kuat dari −75 dBm. Kekuatan sinyal saja belum menentukan kecepatan internet. Android juga bisa membatasi pemindaian berulang. Aplikasi menampilkan pemberitahuan jika memakai hasil sebelumnya.

## Jika HP masih memilih 2,4 GHz

- Cek persetujuan saran, kekuatan sinyal, dan BSSID pada kartu koneksi.
- Android bisa memprioritaskan profil manual lama. Jika sandi sudah disimpan dengan aman dan tersedia cara lain untuk terhubung kembali, pertimbangkan memilih **Lupakan** untuk profil lama di Setelan Wi-Fi.
- Jika harus selalu terpisah, gunakan nama jaringan berbeda untuk setiap band di router yang mendukungnya.

## Privasi

Manifest hanya mengizinkan lokasi kasar dan presisi untuk identitas Wi-Fi, akses dan perubahan status Wi-Fi untuk pemindaian serta saran, dan akses status jaringan untuk koneksi langsung. Tidak ada izin internet, izin notifikasi aplikasi, iklan atau analitik.

Android menyimpan kredensial saran untuk koneksi otomatis. Opsi **Simpan terenkripsi** menambahkan salinan privat di aplikasi untuk mengirim ulang profil yang sama. Opsi ini mati secara default. Metadata dan sandi opsional dienkripsi memakai AES-256-GCM dan Android Keystore. Data aplikasi dikecualikan dari backup.

[Kontrol Wi-Fi](app/src/main/java/app/mybandlock/WifiBandController.kt) · [Enkripsi](app/src/main/java/app/mybandlock/CredentialCipher.kt) · [Penyimpanan](app/src/main/java/app/mybandlock/ProfileStore.kt)

## Build dan kontribusi

Gunakan JDK 21 dan Android SDK Platform 37.1. Jalankan `./gradlew assembleDebug testDebugUnitTest lintDebug` atau `.\gradlew.bat assembleDebug testDebugUnitTest lintDebug` di Windows. Panduan lengkap ada di [CONTRIBUTING.md](CONTRIBUTING.md).

[Laporkan bug](https://github.com/Filbert-Lab/MyBandLock/issues/new/choose) · [Laporkan masalah keamanan secara privat](https://github.com/Filbert-Lab/MyBandLock/security/advisories/new) · [Lisensi Apache 2.0](LICENSE)
