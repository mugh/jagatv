# JagaTV — Screen Time & Night Mode untuk Android TV / Google TV

Aplikasi Android TV lokal (tanpa cloud) untuk membatasi waktu menonton **seluruh TV**, mengunci TV di luar jam menonton / saat kuota habis, memberi tambahan kuota TV atau kuota per aplikasi secara terpisah, serta menerapkan mode malam (batas volume, redup layar, tidur otomatis saat idle).

Dibuat dan diuji pada **Xiaomi MiTV-MOOQ1 (Android 10 / API 29, 1920×1080, armeabi-v7a)** lewat ADB.

![Whole-TV lock](docs/screenshots/whole-tv-lock.png)

## Aturan utama

### 1. Aturan umum = whole-TV
- **Jam menonton** dan **kuota total harian** berlaku untuk **seluruh TV**: launcher/beranda, TV, Netflix, Vision+, YouTube, browser, Pengaturan, dan semua aplikasi lain.
- Saat global terkunci, layar blokir menutupi semuanya, **tidak ada tombol *Ke Beranda***, dan tombol Home remote tidak bisa keluar dari overlay.
- Aplikasi berstatus **Umum** tidak punya kuota terpisah; mereka hanya mengikuti aturan global.

### 2. Kuota terpisah: TV vs aplikasi
| Overlay yang muncul | Yang muncul setelah PIN | Efek |
|---|---|---|
| **Global** — di luar jam menonton / kuota total TV habis | **Tambah Kuota TV N Menit** / **Tambah Kuota TV Sampai 24:00** | Hanya mematikan blokir **global** (jadwal + kuota total TV). **Tidak** menambah jatah aplikasi dan **tidak** melewati limit per aplikasi. |
| **Batas aplikasi** — hanya aplikasi berstatus *Dibatasi* yang limitnya habis (mis. YouTube, Netflix, browser; nama diambil dari label aplikasi) | **Tambah Kuota [Nama Aplikasi] N Menit** / **Tambah Kuota [Nama Aplikasi] Sampai 24:00** | Hanya menambah jatah aplikasi itu. Kuota TV global tidak berubah. “Sampai 24:00” membebaskan limit aplikasi itu sampai tengah malam; aturan global tetap berlaku. |
| **Pengaturan dikunci** | **Buka dengan PIN Orang Tua** | Bukan kuota dan tanpa jatah waktu. PIN membuka Pengaturan untuk kunjungan itu saja; keluar / Home / ganti aplikasi / layar mati → masuk lagi wajib PIN lagi. |

- Tidak ada lagi istilah **Buka Blokir**, **Bypass**, atau **Bantuan Sementara** di UI. Hanya ada satu aksi **Tambah Kuota** sesuai konteks overlay.
- Jika global dan limit aplikasi sama-sama habis: overlay global muncul dulu → tambah kuota TV → TV terbuka, tetapi aplikasi yang limitnya habis tetap kena overlay **Batas aplikasi** dan perlu tambah kuota aplikasi secara terpisah.
- Durasi tambahan: default **15 menit**, preset 15/30/60/120, tombol −/+ 5 menit, atau input manual **1–720 menit** lewat keypad angka (placeholder 15).

### 3. Pengaturan = PIN setiap kunjungan
- Selama perlindungan aktif, Pengaturan Android TV selalu terkunci (status *Wajib*, tidak bisa dilepas).
- Dari overlay Pengaturan: tekan **Buka dengan PIN Orang Tua** → PIN → Pengaturan terbuka. Tidak ada timer/kuota.
- Begitu keluar dari Pengaturan (Home, aplikasi lain, layar mati), kunci aktif kembali; masuk berikutnya wajib PIN lagi.
- Tombol **Atur** di dashboard JagaTV (dashboard sudah dilindungi PIN) membuka Pengaturan untuk kunjungan itu tanpa PIN dua kali; kunjungan tetap berakhir saat Pengaturan ditinggalkan.

### 4. PIN acak arah (anti-intip)
- Empat tombol arah menampilkan **4 angka acak berbeda**; tekan arah yang angkanya sesuai digit PIN berikutnya.
- **Tombol angka langsung di remote tetap berfungsi** (0–9, termasuk numpad); digit langsung masuk tanpa perlu muncul di empat arah. `DEL`/Back menghapus digit terakhir.
- **OK / tengah = ACAK** untuk mengacak ulang kombinasi; kombinasi juga **otomatis diacak setelah setiap digit**.
- Tombol **tidak berubah warna/berkedip saat ditekan** — tidak ada petunjuk visual tombol mana yang dipakai.
- **Back** menghapus digit terakhir; kalau belum ada digit, Back = batal/kembali ke panel sebelumnya.
- Tidak ada tombol Batal/Back di layar pada panel PIN — gate JagaTV dan overlay memakai tampilan `RandomPinView` yang sama; tombol Back remote tetap berfungsi.
- Pengacakan memakai `SecureRandom` dan “kantong” angka 0–9 bergiliran, jadi semua digit (termasuk 0) pasti muncul dan bisa dimasukkan.
- Berlaku di semua PIN: buat PIN, ulangi PIN, buka kunci JagaTV, Ubah PIN, PIN layar blokir, dan PIN Pengaturan.
- Catatan: acak arah menyulitkan orang yang melihat tombol remote/pola tekanan; orang yang melihat layar dan tombol persis pada saat bersamaan masih bisa membaca angkanya.

### 5. Warna tombol & fokus
- **Semua tombol aksi berwarna biru gelap saat tidak fokus** — tidak ada lagi tombol hijau permanen di samping tombol biru.
- **Hanya item yang sedang fokus yang berubah hijau solid** (dengan border hijau terang dan teks gelap), jadi highlight selalu jelas.
- Status **terpilih** (tab aktif, preset 15/30/60/120, toggle aktif) memakai latar biru gelap + border/teks hijau, bukan isi hijau penuh.
- Keypad PIN arah acak (termasuk tombol ACAK/OK) juga biru gelap; tidak ada efek flash saat ditekan.

## Fitur

### Screen time
- **Kuota total harian** (default 120 menit) menghitung seluruh waktu layar TV: launcher, TV, Netflix, Vision+, YouTube, browser, dll. Waktu di JagaTV (UI orang tua), Pengaturan saat sesi orang tua, dan screensaver tidak dihitung. Saat habis → seluruh TV dikunci sampai tengah malam atau sampai diberi tambahan global.
- **Kuota harian TV bisa diubah & dimatikan** di tab **Jadwal & Kuota**: toggle *Kuota harian: AKTIF/MATI*, stepper 15–720 menit, dan preset 60/120/180/240 menit. Saat nonaktif, aturan kuota total dilewati; jadwal, batas aplikasi, dan kunci Pengaturan tetap berlaku; Ringkasan menampilkan *Tanpa batas*.
- **Jam menonton** terpisah untuk **Senin–Jumat** dan **Sabtu–Minggu**; mendukung jadwal lewat tengah malam. Jika mulai = selesai, TV bebas 24 jam.
- **Batas aplikasi opsional** (15–240 menit, kelipatan 15). Toggle *Dibatasi* mengaktifkan batas khusus (default awal 60 menit); *Umum* berarti tanpa batas khusus. Batas direset tengah malam.
- **Sisa waktu aplikasi Dibatasi** tampil di baris tab **Aplikasi** (contoh: *Sisa hari ini: 45 mnt*, *Sisa hari ini: Bebas sampai 24:00*, *Sisa hari ini: Habis*, atau *60+15 mnt* saat ada bonus) dan di daftar ringkas **Sisa kuota aplikasi** pada Ringkasan. Diperbarui tiap detik; aplikasi *Umum* menampilkan *Ikut aturan TV*.
- **Tambahan kuota**:
  - Dari layar blokir: PIN → **Tambah Kuota TV** atau **Tambah Kuota [Aplikasi]** sesuai overlay, dengan durasi bebas atau **Sampai 24:00**.
  - Dari dashboard: tombol **Tambah Kuota TV** di Ringkasan (plus **Akhiri Tambahan TV** untuk mencabut override global lebih cepat). Tambahan kuota aplikasi hanya diberikan dari overlay saat aplikasi terkena blokir (tidak ada tombol tambah kuota di tab Aplikasi).
  - Tambahan hari ini (global dan per aplikasi) direset otomatis tengah malam.
- **Audio/video di belakang overlay dihentikan:** JagaTV mengirim perintah media *pause* ke sesi aktif dan men-set volume media Android ke 0 selama overlay tampil (termasuk jika volume remote dinaikkan), lalu mengembalikan volume saat overlay ditutup. Jika proses mati saat overlay aktif, volume yang disimpan dipulihkan saat layanan start lagi.
  - Catatan: aplikasi biasa tidak bisa mem-*force-stop* aplikasi lain. Jika aplikasi mengabaikan tombol *pause*, video bisa tetap berjalan **tanpa suara** di belakang overlay opak.
- **PIN orang tua 4 digit** dengan keypad arah acak melindungi dashboard, layar blokir, dan Pengaturan; bisa diubah lewat **Ubah PIN**.
- Peringatan 5 menit dan 1 menit sebelum kuota TV habis.
- Kuota, pemakaian, dan tambahan aplikasi direset otomatis setiap tengah malam (waktu lokal).

### Night mode
- Jadwal malam (default 21:00–06:00, mendukung lewat tengah malam).
- **Batas volume media** (0–100%, kelipatan 5%).
- **Redup layar** memakai overlay (0–70%, kelipatan 5%).
- **Tidur otomatis saat idle**: TV dikunci/dibuat tidur setelah tidak ada input remote **dan** tidak ada audio aktif selama durasi yang dipilih (0 = nonaktif, 5–120 menit). Tetap bekerja saat whole-TV lock menampilkan overlay (audio yang di-mute diabaikan untuk cek idle).
- Tombol **Uji Mode Malam 10 Detik** dan **Tidur Sekarang**.
- Jika Admin Perangkat aktif, tidur memakai `DevicePolicyManager.lockNow()`; jika tidak, memakai `GLOBAL_ACTION_LOCK_SCREEN` dari layanan aksesibilitas.

### Operasional
- Foreground service, otomatis start lagi setelah reboot / update aplikasi (jika perlindungan aktif).
- Semua data tersimpan lokal (SharedPreferences); tidak ada koneksi internet.
- UI TV berbasis D-pad, tanpa library eksternal (hanya Android SDK + JUnit untuk unit test).

## Kompatibilitas Android TV / Google TV

Logika utama memakai API standar Android untuk **API 26+**. Namun **Android/Google TV yang sama belum tentu berperilaku sama** karena OEM bisa mengubah Settings, launcher, dan izin:

- **Layar izin berbeda-beda.** Di MiTV, intent izin dengan data `package:` tidak dikenali; layar Aksesibilitas/Admin Perangkat juga tidak tersedia langsung. JagaTV mencoba intent spesifik → intent umum → membuka **Pengaturan utama** + Toast. Jika layar izin tidak ada, gunakan `scripts/setup-adb.sh`.
- **Aksesibilitas sideload**: Android 11+ / Google TV baru bisa memblokir pengaktifan aksesibilitas aplikasi sideload sampai *Allow restricted settings* diaktifkan di App Info; ADB tetap bisa mengaktifkannya.
- **Debugging nirkabel** di Android 11+ memakai pairing dan port acak.
- **Volume, redup, dan tidur** bergantung pada implementasi TV/CEC/speaker.
- **Whole-TV lock** mengunci jendela Android TV beserta launcher-nya. Perpindahan sumber fisik (tombol HDMI/Input di remote TV yang langsung diproses hardware TV di luar Android), PiP sistem, atau mode TV murni di luar Android **tidak bisa dikontrol** oleh aplikasi biasa.
- Diuji hanya di MiTV-MOOQ1 (Android 10).

## Batasan penting

- **Tidur = sleep/lock, bukan power-off total.**
- **Batas volume** hanya untuk volume media Android TV, bukan kontrol volume IR/CEC langsung ke speaker/receiver eksternal.
- **Redup layar** adalah overlay hitam transparan; hasil pada video DRM/HDR tertentu bisa sedikit berbeda.
- **Bukan Device Owner/kiosk.** Pengaturan dikunci selama perlindungan aktif, tetapi saat perlindungan dijeda atau lewat ADB dengan debugging aktif, aplikasi masih bisa dihapus/diubah. Setelah setup selesai, matikan *USB debugging*. Untuk memblokir uninstall secara teknis diperlukan **Device Owner** (factory reset + provisioning ADB) atau custom launcher.
- Jika PIN lupa, reset dengan `adb shell pm clear com.mughni.jagatv` atau instal ulang.
- Tidak ditujukan untuk Play Store (targetSdk 29 untuk kompatibilitas TV lama); distribusi lewat sideload/ADB.

## Instalasi cepat

APK rilis ada di halaman **GitHub Releases**: [github.com/mugh/jagatv/releases/latest](https://github.com/mugh/jagatv/releases/latest) — unduh `JagaTV-0.5.0.apk`.

```bash
adb connect 192.168.0.179:5555
adb install -r JagaTV-0.5.0.apk
```

### Memberi izin lewat ADB (opsional, mempercepat setup)

```bash
./scripts/setup-adb.sh 192.168.0.179:5555
```

Skrip akan:
1. memberi `GET_USAGE_STATS` dan `SYSTEM_ALERT_WINDOW`,
2. mengaktifkan JagaTV sebagai admin perangkat (untuk sleep),
3. menambahkan `GuardAccessibilityService` ke layanan aksesibilitas yang sudah aktif **tanpa menghapus layanan lain**,
4. membuka JagaTV agar bisa membuat PIN.

Semua izin juga bisa diberikan manual dari tab **Ringkasan → Izin & layanan**.

## Cara pakai

1. Buka **JagaTV** dari launcher TV, buat PIN 4 digit saat pertama kali.
2. Beri izin di kartu **Izin & layanan**.
3. Atur di tab:
   - **Jadwal** — jam menonton whole-TV hari kerja & akhir pekan.
   - **Aplikasi** — opsional: atur batas harian tetap per aplikasi (Dibatasi/Umum, stepper 15–240 menit). Bonus hari ini dari overlay ditampilkan sebagai `60+15 mnt` atau `Bebas`.
   - **Mode Malam** — jam malam, volume, redup, idle sleep.
4. Kembali ke **Ringkasan**, tekan **Aktifkan Perlindungan**.
5. Saat terkunci:
   - Overlay **global** → PIN → **Tambah Kuota TV**.
   - Overlay **batas aplikasi** → PIN → **Tambah Kuota [Aplikasi]**.
   - Overlay **Pengaturan** → PIN → Pengaturan terbuka untuk kunjungan itu; keluar langsung terkunci lagi.
6. Setelah selesai, tekan Home/Back. Membuka JagaTV lagi dari launcher akan meminta PIN.

## Build dari source

Prasyarat: JDK 17, Android SDK Platform 35, Build Tools 35.0.0, Gradle 8.9 (wrapper tersedia).

```bash
export JAVA_HOME=/path/ke/jdk-17
export ANDROID_HOME=/path/ke/android-sdk
./gradlew testDebugUnitTest
./gradlew assembleDebug     # app/build/outputs/apk/debug/app-debug.apk
./gradlew assembleRelease   # app/build/outputs/apk/release/app-release.apk (ditandatangani debug key)
```

## Struktur kode

| File | Fungsi |
|---|---|
| `Policy.java` | Logika murni whole-TV, override global, limit per aplikasi terpisah, PIN sesi Pengaturan, next midnight |
| `GuardPrefs.java` | Penyimpanan lokal: PIN, jadwal, kuota global, tambahan kuota per aplikasi, status mute |
| `GuardService.java` | Foreground service: hitung screen time, blokir whole-TV, pause+mute media, volume, dim, idle sleep, sesi Pengaturan |
| `GuardAccessibilityService.java` | Deteksi perpindahan app/launcher real-time + observer tombol remote |
| `BlockerOverlay.java` | Layar blokir whole-TV, batas aplikasi, PIN Pengaturan per kunjungan, panel Tambah Kuota kontekstual |
| `GrantOptionsView.java` | UI satu aksi Tambah Kuota (scope TV atau aplikasi): preset, −/+, keypad 1–720, Sampai 24:00 |
| `MainActivity.java` | Dashboard TV + modal Tambah Kuota TV/aplikasi + Ubah PIN |
| `RandomPinView.java` | PIN keypad arah acak (SecureRandom, auto-reshuffle, tanpa efek visual saat ditekan) |
| `GuardDeviceAdminReceiver.java` | Admin perangkat untuk `lockNow()` |
| `BootReceiver.java` | Start ulang layanan setelah reboot/update |
| `AppCatalog.java` | Daftar aplikasi launcher TV, label, paket Pengaturan yang dilindungi |
| `PermissionHelper.java` | Cek izin dan intent pengaturan dengan fallback OEM; membuka sesi Pengaturan sekali kunjungan |
| `scripts/setup-adb.sh` | Setup izin via ADB, aman untuk layanan aksesibilitas lain |

## Status pengujian di TV target

- [x] Build APK, instal via ADB, dashboard TV dan navigasi D-pad.
- [x] Buat PIN, kunci layar, login PIN, ubah PIN dengan keypad arah acak; digit `0` berfungsi (diuji dengan PIN uji `1024` di gate dan overlay); Back menghapus digit terakhir; tombol tanpa flash/highlight.
- [x] **Tombol angka langsung di remote (0.4.1):** di gate maupun overlay PIN, menekan angka langsung (termasuk `0`) memasukkan digit; `DEL` menghapus digit terakhir. Sudah diuji dengan PIN uji `1024` di gate dan overlay.
- [x] **Panel PIN seragam (0.4.2):** tombol Batal di layar pada overlay dihapus; panel PIN overlay hanya `RandomPinView` seperti gate. Diuji: Back dengan digit menghapus digit dan tetap di panel PIN; Back saat kosong kembali ke panel utama overlay.
- [x] **Warna tombol seragam (0.4.3):** di overlay Pengaturan, tombol fokus hijau solid dan tombol lain biru gelap; saat fokus pindah ke *Ke Beranda*, tombol pertama kembali biru dan hanya *Ke Beranda* yang hijau. Panel Tambah Kuota TV: tombol fokus hijau solid, tombol lain biru, chip preset terpilih memakai border/teks hijau; keypad PIN semua biru.
- [x] **Kuota TV fleksibel + sisa waktu aplikasi (0.5.0):** toggle kuota harian AKTIF/MATI, stepper 15–720 + preset 60/120/180/240, Ringkasan menampilkan *Tanpa batas* saat nonaktif; sisa waktu tiap aplikasi Dibatasi tampil di tab Aplikasi dan Ringkasan (termasuk bonus dan status Bebas/Habis). Unit test: kuota nonaktif tidak memblokir TOTAL tetapi jadwal tetap memblokir; perhitungan sisa aplikasi (dasar+bonus, bebas, habis).
- [x] **Tab Aplikasi disederhanakan (0.4.4):** tombol `+ Kuota` di baris aplikasi dihapus; tab hanya untuk batas harian tetap (stepper + Dibatasi/Umum). Bonus aplikasi hari ini dari overlay ditampilkan sebagai `60+15 mnt`/`Bebas`. Diuji di tab Aplikasi: baris hanya berisi toggle, tidak ada tombol kuota.
- [x] Whole-TV lock: di luar jadwal, launcher, Netflix, TV (`com.mediatek.wwtv.tvcenter`), Vision+ diblokir; overlay tetap di depan setelah Home; tanpa tombol *Ke Beranda*; volume 0.
- [x] **Tambah Kuota TV** hanya membuka blokir global. Diuji: global terkunci + limit YouTube habis → tambah kuota TV → launcher terbuka, tetapi YouTube tetap memunculkan overlay **Batas aplikasi** (terpisah).
- [x] **Tambah Kuota YouTube** (nama aplikasi dinamis) hanya menambah `app_extra_sec_com.google.android.youtube.tv`; kuota/override global tidak berubah; YouTube langsung bisa dibuka.
- [x] **Pengaturan PIN per kunjungan**: overlay Pengaturan → PIN → Settings terbuka; tekan Home → buka Settings lagi → langsung terkunci dan minta PIN lagi (tanpa timer). Tidak ada jatah waktu untuk Pengaturan.
- [x] Tombol **Atur** di dashboard (sesi orang tua) membuka layar izin tanpa PIN dua kali; sesi berakhir saat Settings ditinggalkan.
- [x] Audio/video di belakang overlay: pause + volume 0 selama overlay; volume kembali saat overlay ditutup.
- [x] Mode malam: volume 80% → 30%, overlay redup 35%; idle sleep (uji dipercepat 1 menit).
- [x] Unit test: 22 test lulus (termasuk override global vs limit aplikasi, kuota aplikasi vs global, Pengaturan per kunjungan, next midnight).
- [x] Keypad durasi kuota: tombol angka 0 berfungsi (berbeda dari bug keypad PIN lama yang sudah dihapus).
- [ ] Uji reboot fisik TV & auto-start.
- [ ] Uji pada merek/versi TV lain.

### Catatan rilis 0.5.0 & status TV pengujian

- **Baru di 0.5.0:** kuota harian TV tidak lagi tetap 120 menit — bisa diubah 15–720 menit (stepper/preset) dan dimatikan lewat toggle di tab **Jadwal & Kuota**; Ringkasan menampilkan *Tanpa batas* saat kuota nonaktif. Sisa waktu setiap aplikasi *Dibatasi* ditampilkan di baris tab **Aplikasi** dan daftar **Sisa kuota aplikasi** di Ringkasan, termasuk bonus hari ini, status *Bebas sampai 24:00*, dan *Habis*. Fitur 0.4.4 (tab Aplikasi tanpa tombol +Kuota), 0.4.3, dan sebelumnya tetap.
- APK release **0.5.0** (versionCode 11) terpasang (`com.mughni.jagatv`), build non-debuggable. Data pengguna dipertahankan saat update dari 0.4.4.
- **Catatan Live TV:** isu Live TV cold-start ke HDMI 1 dan tombol D-pad yang tercatat `Unhandled key` juga terjadi saat JagaTV tidak terpasang, jadi bukan disebabkan JagaTV. Meluncurkan intent tuner `TunerInputService/HW0` berhasil mengaktifkan tuner, tetapi penanganan tombol tetap di aplikasi Live TV/firmware.

## Screenshot

| | |
|---|---|
| ![Whole-TV lock](docs/screenshots/whole-tv-lock.png) | ![Pengaturan dikunci](docs/screenshots/protected-settings.png) |
| Whole-TV lock — di luar jam menonton, tanpa tombol Ke Beranda | Pengaturan dikunci — PIN setiap kali masuk, tanpa jatah waktu |
| ![Tambah Kuota TV](docs/screenshots/kuota-tv.png) | ![PIN arah acak](docs/screenshots/pin.png) |
| Tambah Kuota TV — fokus hijau solid, tombol lain biru, preset terpilih ber-outline hijau | PIN arah acak — semua tombol biru, tanpa highlight saat ditekan |

![Redup mode malam](docs/screenshots/night-dim.png)

Mode malam — redup 35%.

## Lisensi

Proyek pribadi. Bebas dipakai dan dimodifikasi untuk kebutuhan sendiri.
