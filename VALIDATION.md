# Pengujian X6871 — 5 Desember 2026

Perangkat: Infinix X6871/GT 20 Pro, Android 15 SDK 35, ARM64. Pengujian dilakukan langsung pada perangkat melalui root, bridge diagnostik aplikasi, MediaStore, dan `ffprobe`. Rekaman dibuat dalam kondisi perangkat saat sesi pengembangan; pengukuran bukan benchmark terkontrol.

## Hasil versi rilis pengujian

APK build 15 telah dipasang melalui `pm install -r`; signature v3 terverifikasi. SHA-256 APK: `0b21e02f06dd63a7f9cfe75a33f52d2adbcbbd9b9793a0868e2b39d8542daa82`.

| Pengujian | Build | Hasil terukur |
| --- | --- | --- |
| Foto belakang berulang | 15 | Dua JPEG 3968×2976 tersimpan, tidak pending. |
| Foto depan | 15 | JPEG 3264×2448 tersimpan, tidak pending. |
| Portrait belakang | 15 | JPEG 3968×2976 tersimpan, tidak pending. |
| Portrait depan berulang | 15 | Dua JPEG 3264×2448 tersimpan, tidak pending. |
| Night belakang | 15 | JPEG 3968×2976 tersimpan, tidak pending. |
| 1080p30 dengan stabilizer | 15 | 1920×1080 HEVC + AAC, 6,12 detik; rata-rata 29,92 fps. Request dan hasil kamera menunjukkan OIS=1 dan antiVideo=[1] selama preview dan rekaman. |
| 1080p dengan pilihan 60 fps | 15 | 1920×1080 HEVC + AAC, 6,12 detik; rata-rata 56,89 fps. OIS=1, vendor high-FPS=[1]. |
| 4K30 | 14 | 3840×2160 HEVC + AAC, 7,33 detik; rata-rata 29,82 fps. OIS aktif. |
| 4K dengan pilihan 60 fps | 14 | 3840×2160 HEVC + AAC, 8,35 detik; rata-rata 48,37 fps. **Masih terjadi penurunan frame.** |

Build 15 mempertahankan perbaikan jalur 4K build 14 dan memperluas pilihan preview ringan pada cabang video 60 fps. Ukuran stream aktual tetap diperiksa melalui log karena SDK dapat memilih ukuran lain. Tidak ditemukan fatal exception aplikasi pada rangkaian smoke test yang disebutkan. Pengujian 4K30, 4K60, dan 1080p30 memakai FFmpeg berhasil menyelesaikan decoding MP4. Rekaman panjang, panas berkelanjutan, serta uji jalan berdampingan dengan kamera stock belum dilakukan.

Pengujian otomatis sekarang menentukan ID kamera lewat intent `CAMERA_FACING` dan memeriksa ID yang benar-benar dibuka, agar preferensi kamera terakhir tidak membuat pengukuran depan/belakang tertukar. Satu percobaan awal berlabel 1080p60 pada build 15 ternyata membuka kamera depan dan merekam 30 fps; percobaan tersebut tidak dimasukkan sebagai hasil 60 fps di atas.

## Hasil awal perbaikan build 12

| Pengujian | Hasil |
| --- | --- |
| Portrait belakang | JPEG 3968×2976 tersimpan, `is_pending=0`; error `PortraitMode.addCaptureSurfaceList` yang menghalangi penyimpanan tidak muncul pada uji ini. |
| Video 4K30 | HEVC + AAC, 3840×2160, durasi 6,14 detik, rata-rata sekitar 25,33 fps. |
| Video 1080p30 + stabilizer | HEVC + AAC, 1920×1080, durasi 5,15 detik, rata-rata sekitar 29,52 fps. |
| Video 4K60 | HEVC + AAC, 3840×2160; sensor meminta 60 fps tetapi rekaman rata-rata sekitar 43,57 fps. Masih terjadi penurunan frame. |
| OIS | Request `android.lens.opticalStabilizationMode=1`, `com.transsion.tranOisMode=[3]`; hasil kamera `resultOis=1`. |
| Elektronik stabilizer | Dengan tombol aktif: request `com.transsion.antivideoMode=[1]`, hasil kamera `[1]`. Dengan tombol mati: request dan hasil `[0]`. |

Build 13 mencoba mengecilkan preview melalui daftar ukuran SDK, tetapi ukuran stream yang benar-benar dibuat masih 1920×1080. Rata-rata video 4K60 sekitar 45,14 fps. Temuan ini menjadi dasar perbaikan ukuran preview di sisi aplikasi dan penghapusan buffer snapshot 4K pada sesi 4K60.

## Batas interpretasi

- Konfirmasi request dan hasil metadata membuktikan kontrol diterima kamera; kualitas stabilisasi saat berjalan belum dibandingkan dengan stock dalam gerakan dan pencahayaan yang sama.
- Foto Portrait tersimpan; segmentasi subjek dan kualitas bokeh belum divalidasi menggunakan subjek yang sesuai.
- Mode Night sebelumnya menghasilkan JPEG, tetapi kualitas algoritmanya belum dibuktikan setara donor.
- Pro, slow motion, high resolution, text, serta fitur video tambahan belum dinyatakan lulus.
- Laju frame aktual dapat berbeda dari pilihan menu; selalu gunakan hasil berkas rekaman untuk menilai FPS.
