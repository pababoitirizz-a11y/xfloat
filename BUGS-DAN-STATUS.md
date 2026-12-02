# Laporan bug & status (BELUM diuji di perangkat atau emulator)

Lingkungan pembuatan tidak punya Gradle/Kotlin compiler/internet, jadi kode **belum dikompilasi dan belum dijalankan**.
Hanya diperiksa manual (keseimbangan tanda kurung, API yang dipakai). Anggap semua baris "Perlu uji" di bawah belum terbukti.

## Bug yang ditemukan di kode lama
| Gejala | Penyebab | Perbaikan | Status |
|---|---|---|---|
| Jam hanya "17:" | TextClock di-scale dan lebarnya WRAP_CONTENT, teks melebihi lebar layar lalu terpotong | Jam digambar sendiri (`DigitalClockView`), ukuran font dihitung agar selalu muat lebar widget, update tiap menit lewat ACTION_TIME_TICK | Terkonfirmasi dari kode; perlu uji visual |
| Home freeze | Dugaan: render ulang seluruh UI di setiap onResume + decode bitmap besar di main thread + view ber-scale besar | Bitmap dimuat di thread latar + cache, render hanya jika versi data/pengaturan berubah, tanpa view yang di-scale | Dugaan; perlu uji |
| Ikon tidak bisa ditekan | Dugaan: lapisan overlay/transform menutupi hit-test, daftar app dimuat race | Struktur sentuhan baru (tile sendiri punya click/long-click, lapisan PNG tidak menangkap sentuhan), daftar app dimuat async | Dugaan; perlu uji |
| Tidak ada swipe halaman | Memang belum ada | `Pager` (HorizontalScrollView + snap) | Perlu uji |
| Ikon monokrom jadi kotak putih | Filter diterapkan ke ikon adaptif beralaskan solid | Hanya memakai lapisan monochrome ikon bertema Android 13+, selain itu ikon asli | Perlu uji |

## Fitur & status
Perlu uji = sudah ditulis, belum dijalankan.
- Home multi-halaman, swipe, dock, drag-and-drop, folder, ikon sendiri, wallpaper galeri, grid/ukuran/jarak: **perlu uji**
- App Drawer + pencarian + scroll: **perlu uji**
- Penyimpanan (SharedPreferences, JSON) tahan restart: **perlu uji**
- Widget Studio (10 jenis, pratinjau, preset): **perlu uji**
- AppWidgetProvider asli (Jam Glass, Baterai Glass): **perlu uji**
- AppWidgetHost (widget aplikasi lain): **perlu uji**, bergantung izin bind dari sistem/ROM
- Theme Studio (6 tema + Custom, 4 preset): **perlu uji**
- Sidebar, panel, kalkulator, catatan, jam, music pop-up: **perlu uji**
- Music: hanya mengontrol sesi media aktif lewat MediaSession + Akses Notifikasi. Tidak memutar katalog Spotify.

## Batasan perangkat / desain
- Jendela aplikasi sungguhan hanya jika ROM mendukung freeform dan opsi Developer aktif. Panel overlay bukan jendela aplikasi.
- Blur wallpaper nyata hanya Android 12+. Di bawahnya hanya scrim.
- Cuaca butuh internet (Open-Meteo) dan lokasi manual atau izin lokasi.
- Belum ada: drag dari App Drawer ke Home (gunakan menu tekan-lama → Tambah ke Home), resize widget dengan gesture (gunakan Widget Studio).
