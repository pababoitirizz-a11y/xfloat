# X-FLOAT
Smart Launcher (HOME asli) · Widget Studio · Theme Studio · Floating Window & pop-up.
Kotlin native, tanpa AndroidX/WebView, minSdk 26, target 34.

## Build
- GitHub: push → tab **Actions** → *Build APK* → artifact `X-FLOAT-debug-apk` (Gradle 8.7, JDK 17).
- Lokal: `gradle assembleDebug`.

## Pemakaian
1. Pasang APK, buka **X-FLOAT**.
2. *Jadikan X-FLOAT launcher Home* → konfirmasi di dialog sistem. Tidak ada pergantian otomatis.
   Kembali: tombol **Kembali ke launcher sebelumnya** (membuka pengaturan Home sistem).
3. Home: geser kiri/kanan = halaman · geser ke atas = App Drawer (ada pencarian, bisa di-scroll)
   · tekan lama ikon = drag (zona Hapus / Info / Opsi muncul di atas) · jatuhkan ikon di atas ikon lain = folder
   · tekan lama area kosong = menu Home (widget, wallpaper, tema, halaman).
4. Widget Studio: menu Home → *Tambah widget* → pratinjau langsung, warna, font, latar, sudut, ukuran, preset.
5. Floating: beri izin overlay → *Mulai Smart Edge Sidebar*. Freeform asli butuh opsi Developer (lihat Developer Options Assistant).
6. Music Player: aktifkan *Akses Notifikasi* untuk X-FLOAT agar MediaSession aktif bisa dikontrol.

Lihat BUGS-DAN-STATUS.md untuk laporan bug dan status fitur.
