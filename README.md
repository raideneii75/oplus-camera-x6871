# OPlus Camera untuk Infinix X6871

Port eksperimental OPlus Camera 7.006.337 (`com.oplus.camera1`) untuk Infinix GT 20 Pro/X6871, Android 15 ARM64. Proyek ini menyimpan patch Java/DEX, konfigurasi kamera, alat build, dan catatan pengujian perangkat.

## Perbaikan

- Menonaktifkan deferred capture OPlus yang menyebabkan aplikasi gagal dibuka pada XOS.
- Melengkapi library CombineLut dan menyesuaikan kontrak metadata SDK donor.
- Memetakan kamera belakang/depan ke ID 0/1 serta menggunakan sesi kamera host.
- Memperbaiki jalur JPEG untuk foto biasa, kamera depan, Night, dan penyimpanan Portrait.
- Memisahkan ukuran preview dari resolusi encoder agar menu 4K menghasilkan berkas 3840×2160.
- Menerapkan kontrol stabilisasi yang dipakai kamera stock: `com.transsion.tranOisMode=3` dan OIS standar pada sensor belakang yang melaporkan dukungan vendor; tombol stabilizer mengendalikan `com.transsion.antivideoMode`.
- Mengirim ulang pengaturan OIS, anti-shake, dan FPS saat konfigurasi sesi, mulai preview, mulai rekam, dan berhenti rekam.
- Memeriksa dukungan high FPS MediaTek sebelum menawarkan 4K60. Elektronik stabilizer dibatasi pada jalur 1080p30 yang telah diuji; 4K tetap menggunakan OIS.

Hasil terukur dan keterbatasan ada di [VALIDATION.md](VALIDATION.md). Status aktif di metadata tidak membuktikan kualitas stabilisasi setara stock pada semua gerakan. Kualitas bokeh, Night, 4K60, mode tambahan, dan rekaman panjang perlu diuji tersendiri.

## Memasang

Unduh APK dari Release privat repositori ini. Build pengujian memakai sertifikat yang sama dengan APK port sebelumnya sehingga dapat dipasang melalui `pm install -r`. Tidak ada prosedur menghapus data kamera dalam build ini. Root dipakai untuk pengujian otomatis, akses bahan donor, dan pembandingan; APK standalone menyertakan bridge kompatibilitasnya sendiri.

## Membangun

Lingkungan yang dipakai: Termux Linux ARM64, Python 3.11+, JDK 17+, dan `apksigner` dalam PATH. Sumber APK/framework donor dan binary masukan disediakan sebagai `build-inputs.zip` pada Release privat. Arsip itu merupakan baseline port yang telah disiapkan, bukan rekonstruksi otomatis dari ROM donor yang bersih. `sources.json` mencatat bahan awal; `build-inputs.json` mencatat checksum seluruh masukan build yang didistribusikan.

1. Checkout sumber repositori.
2. Jalankan `python restore_inputs.py /path/to/build-inputs.zip`. Skrip mencocokkan isi dan checksum dengan `build-inputs.json`, lalu memulihkan `backups/installed-camera1.apk`, `host-dex/`, `port-libs/`, `tools/`, dan `r8.jar`.
3. Cocokkan pula checksum arsip/APK dengan `SHA256SUMS` Release.
4. Sediakan keystore sendiri di luar Git dan set variabel berikut:

```sh
export CAMERA_KEYSTORE=/path/to/port.jks
export CAMERA_KEY_ALIAS=camera-direct-zoom-test
export CAMERA_KEYSTORE_PASSWORD='your-password'
export CAMERA_KEY_PASSWORD="$CAMERA_KEYSTORE_PASSWORD"
python build.py
```

Hasil: `OplusCamera_NordCE6Lite_X6871.apk` (nama berkas historis). Build mengompilasi helper dari `compat-java/` dan `java/`, menginstrumentasi method DEX terpilih, menyertakan konfigurasi/library, lalu menandatangani dan memverifikasi APK. Pada workspace pengembangan lama, build juga mengenali folder helper dan keystore saudara `oplus_camera_fix` sebagai fallback; checkout repositori menyertakan seluruh helper teks yang diperlukan.

Keystore rilis tidak disertakan. APK dengan sertifikat baru tidak dapat langsung mengganti pemasangan yang ditandatangani sertifikat lama. Jangan mengubah nama paket, data pengguna, atau konfigurasi sistem hanya untuk membangun ulang proyek.

## Pengujian perangkat

```sh
python probe.py rear_photo photo --shots 2
python probe.py front_photo photo --switch-camera --shots 1
python probe.py portrait_test portrait --shots 1 --settle 6
python probe.py video_1080_eis video --commands eis-off size1080 fps30 eis-on --record 8
python probe.py video_4k video --commands eis-off size4k fps30 --record 8
```

`probe.py` memeriksa aplikasi aktif, menyimpan bukti lokal di `evidence/`, memeriksa MediaStore, dan menghentikan kamera setelah pengujian. Foto, video, screenshot, log mentah, token, serta keystore tidak dimasukkan ke Git. Ukuran/FPS aktual diperiksa dari berkas rekaman menggunakan `ffprobe`; metadata sensor dan request dicatat oleh `VideoCompat`.

Binary kamera dan SDK tetap milik pemegang hak masing-masing. Repositori dan aset pengujian disimpan privat sesuai permintaan pemilik workspace.
