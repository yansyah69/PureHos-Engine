# PureHos Engine

Project Android native (Kotlin + Jetpack Compose) untuk tweak kernel pada
Poco F7 yang sudah di-root, termasuk ROM HyperOS Global.

> Ini alat engineering untuk perangkat milikmu sendiri. Tweak kernel bisa
> menyebabkan panas berlebih, boros baterai, freeze, atau bootloop bila kernel
> tidak mendukung nilai tertentu. Aplikasi ini mengurangi risiko dengan
> whitelist path, validasi nilai, backup nilai asli, dan tombol pulihkan.
> Tetap siapkan backup dan cara masuk recovery/fastboot sebelum bereksperimen.

## Fitur v0.7.0

- Deteksi status root (`su`), SELinux, model perangkat, ROM (`Build.DISPLAY`),
  dan versi kernel.
- Membaca CPU cluster dari `/sys/devices/system/cpu/cpufreq/policy*` secara
  dinamis. Governor dan frekuensi tidak di-hardcode, jadi mengikuti kernel
  yang terpasang.
- Mengganti CPU governor per cluster.
- Editor frekuensi minimum/maksimum per cluster, hanya dari daftar
  `scaling_available_frequencies` kernel (tanpa overclock). Slider langsung
  menerapkan saat dilepas, lalu aplikasi memverifikasi setelah 2,5 detik
  apakah HyperOS mengembalikan nilai tersebut.
- Logo PureHos Engine (adaptive icon), kartu status engine, dan arsitektur
  engine: `PureHosEngine` menjadi pintu tunggal UI untuk mode profil, kunci
  frekuensi, Thermal Guard, dan diagnostik. Optimasi stabilitas: satu sesi
  `su` persisten dipakai ulang (bukan spawn proses root per file), pembacaan
  thermal/cooling/monitoring dibatch dalam satu round-trip, dan layanan
  kunci tidak menulis ulang sysfs bila frekuensi sudah sesuai target.
- Disesuaikan dengan laporan diagnostik Poco F7 (onyx, SM8735, kernel
  6.6.164-DumpC2J): sensor thermal bukan-suhu (ibat/vbat/bcl) tidak lagi
  dihitung sebagai suhu terpanas, sensor utama dan status mi_thermald
  (sconfig/balance_mode/temp_state) ditampilkan, **Thermal Guard** membatasi
  frekuensi cluster saat cpu_therm melewati ambang pilihan, editor frekuensi
  GPU dari daftar devfreq kernel, layanan kunci dimulai ulang saat aplikasi
  dibuka setelah update APK, profil memperbarui nilai terkunci, dan laporan
  diagnostik meredaksi IMEI/serial.
- Kartu **Thermal**: daftar thermal zone terpanas dan cooling devices
  langsung dari kernel perangkat.
- **Log & Diagnostik**: log persisten hasil penulisan frekuensi dan layanan
  kunci, plus laporan diagnostik read-only (CPU policy, per-CPU cpufreq,
  GPU/KGSL, thermal zone, cooling device, thermal_message, proses
  thermal/perf, modul root) yang bisa dibagikan sebagai file untuk debugging
  dari hape tanpa PC.
- **Kunci frekuensi CPU**: layanan latar depan yang menerapkan ulang batas
  frekuensi pilihan setiap 3 detik, untuk melawan layanan daya/thermal ROM
  yang menulis ulang `scaling_min/max_freq`. Juga dimulai lagi setelah boot
  bila masih aktif.
- Mendeteksi GPU devfreq, termasuk node KGSL Qualcomm
  (`/sys/class/kgsl/kgsl-3d0/devfreq`), lalu mengganti GPU governor.
- Mengganti I/O scheduler untuk block device UFS/eMMC/NVMe yang terbaca.
- Mengatur `vm.swappiness` (0-100).
- Profil:
  - **Hemat Baterai**: governor hemat bila tersedia dan batas frekuensi maksimum
    sekitar 60% dari daftar frekuensi kernel.
  - **Seimbang**: mengutamakan `walt`, lalu `schedutil`, dengan frekuensi penuh.
  - **Performa**: governor `performance` bila tersedia, dengan dialog peringatan.
- Backup otomatis nilai asli sebelum tweak pertama, lalu tombol
  **Pulihkan nilai asli**.
- Opsi menerapkan profil terakhir setelah boot.
- Menampilkan suhu zona thermal terpanas (read-only).
- Grafik real-time frekuensi CPU per cluster, suhu zona terpanas, dan
  frekuensi GPU bila node devfreq menyediakan `cur_freq`. Sampling dapat
  dipilih setiap 1, 2, atau 5 detik, menyimpan 60 sampel terakhir, dan
  dapat dimatikan. Skala suhu tetap 20-90 °C.

## Yang sengaja tidak dilakukan

- Tidak menonaktifkan thermal protection.
- Tidak overclock di luar frekuensi yang disediakan kernel.
- Tidak menyediakan terminal root bebas.
- Tidak menulis path sembarangan: hanya path `/sys/...` dan `/proc/sys/...`
  yang lolos validasi, dengan nilai sederhana yang didukung kernel.

## Install APK di hape (tanpa PC)

APK debug dibangun langsung oleh Muse, jadi kamu tidak perlu Android Studio
atau PC/laptop.

1. Unduh file APK dari chat, lalu buka file tersebut di Poco F7.
2. Bila HyperOS meminta izin, izinkan install dari sumber ini untuk aplikasi
   yang kamu pakai membuka APK (misalnya Files atau browser).
3. Install, buka aplikasi, lalu berikan izin root di Magisk/KernelSU/APatch.
4. Periksa status root dan nilai awal sebelum menerapkan profil apa pun.
5. Untuk update berikutnya, install APK baru di atas yang lama; data backup
   nilai asli tetap tersimpan selama aplikasi tidak di-uninstall.

## Cara build dari source (opsional, bila nanti punya PC)

1. Buka folder project ini di Android Studio.
2. Tunggu Gradle sync selesai.
3. Hubungkan Poco F7 dengan USB debugging, atau build APK dari menu
   **Build > Build APK(s)**.

## Struktur

- `MainActivity.kt` - UI Jetpack Compose.
- `KernelRepository.kt` - pembacaan sysfs, profil, backup, dan restore.
- `RootShell.kt` - lapisan root dengan whitelist path dan nilai.
- `BootReceiver.kt` - menerapkan profil terakhir setelah boot bila diaktifkan.

## Langkah pengembangan berikutnya

- Log hasil penulisan sysfs untuk debugging kernel tertentu.
- Ekspor data monitoring ke CSV.
- Ekspor/impor profil sebagai JSON untuk dibagikan lewat GitHub.
- Unit test untuk parser governor, scheduler, dan thermal.
