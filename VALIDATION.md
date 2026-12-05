# X6871 validation — December 5, 2026

Device: Infinix GT 20 Pro / X6871, Android 15 (SDK 35), ARM64. Tests use the device, MediaStore, camera metadata, and `ffprobe`. Results come from development tests under uncontrolled conditions.

## Photo and video baseline

Build 15 was installed and verified with APK Signature Scheme v3. SHA-256: `0b21e02f06dd63a7f9cfe75a33f52d2adbcbbd9b9793a0868e2b39d8542daa82`.

| Test | Build | Result |
| --- | --- | --- |
| Rear Photo | 15 | Two 3968×2976 JPEGs saved; not pending. |
| Front Photo | 15 | 3264×2448 JPEG saved; not pending. |
| Rear Portrait | 15 | 3968×2976 JPEG saved; not pending. |
| Front Portrait | 15 | Two 3264×2448 JPEGs saved; not pending. |
| Rear Night | 15 | 3968×2976 JPEG saved; not pending. |
| 1080p30 + stabilizer | 15 | 1920×1080 HEVC + AAC, 6.12 s, **29.92 fps**; OIS=1 and antiVideo=[1] in requests/results. |
| 1080p, 60 fps selected | 15 | 1920×1080 HEVC + AAC, 6.12 s, **56.89 fps**; OIS=1 and vendor high-FPS=[1]. |
| 4K30 | 14 | 3840×2160 HEVC + AAC, 7.33 s, **29.82 fps**; OIS active. |
| 4K, 60 fps selected | 14 | 3840×2160 HEVC + AAC, 8.35 s, **48.37 fps**; frame drops remain. |

Build 15 retains build 14's 4K changes; 4K was not directly retested on build 15. FFmpeg completed decoding the tested 4K30, 4K60, and stabilized 1080p30 files. No fatal app exception appeared during these smoke tests.

Rear camera ID 0 and front ID 1 are selected explicitly and checked in logs. An initial front-camera recording mislabeled as 1080p60 is excluded from the results above.

## Limits

- Camera metadata confirms that stabilization controls were accepted; motion quality still needs comparison with the stock camera.
- Portrait saving works; subject segmentation and bokeh quality remain unverified.
- Night saves JPEGs; image processing quality still needs comparison with the donor camera.
- Long recordings, sustained heat, Pro, slow motion, high resolution, and text mode still need validation.
- Actual FPS can fall below the selected rate, especially at 4K60. The SDK may also override requested preview sizes.
