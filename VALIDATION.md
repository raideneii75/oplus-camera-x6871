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

## Development source checkpoint through build 31

This checkpoint backs up X6871 source before investigating a Note 30 stabilization/zoom report. It does not replace the published build 15 baseline. Development build 31 was built, signed with APK Signature Scheme v3, installed, and copied to the device's APK folder. Its SHA-256 is `df8c9d0e0cf6b4d8d810ddea67e043137de9724d9a706cb5121159c312c9dc4d` (231962902 bytes).

| Change | Direct evidence | Limits |
| --- | --- | --- |
| Smooth zoom and hold-to-expand dial | Builds 28–30 exercised button transitions and direct dragging in Photo and OIS-only Video, with matching crop request/result telemetry. | Callback counts are not encoded video FPS or end-to-end camera latency. The EIS interface hid the zoom dial in a previous test. |
| Native OnePlus border palette | Build 30 saved rear Black and front White footer JPEGs using colors extracted from the actual photo by the donor extractor. Palette OFF removed the five circles while retaining the native footer. | These are build 30 tests inherited by 31; all modes were not retested on 31. |
| Native watermark preview | Build 30 checked White and Black settings previews with the palette enabled. | Palette OFF was checked in a saved JPEG, not directly in the settings preview. |
| Gallery handoff | Build 31 opened a newly saved rear JPEG and MP4 in Gallery20, returned to Camera, reopened the displayed thumbnail, and returned again. Video playback was inspected. | After the first JPEG return, the donor selected an older video; the second opening correctly followed that displayed URI. Latest-media selection remains unresolved. Secure-camera and alternate-viewer fallbacks were not directly tested. |

The gallery fix hooks the real `GalleryHelper.o(...)` path, reads the selected thumbnail URI and MIME type, and sends a read-granted VIEW intent to an installed viewer. The previous donor path required the absent `com.oneplus.gallery` package. Keyguard-locked cases and failed handoffs retain the donor path.

A user recording before cleanup measured approximately 44.5 encoded FPS with 60 FPS selected and frame gaps up to approximately 167 ms. Forty-one orphaned project logcat collectors were stopped; their contribution to the recording problem has not been established. A later 1080p recording still needs its saved-frame cadence analyzed. Scoped collector cleanup is now used by the device test helpers.

Google Lens receives its native button click and hands off to Google's activities, but returns immediately. No verified Lens fix is included. A queried JPEG had a null MediaStore `datetaken` while an older selected video had a populated value; the thumbnail-selection cause is not yet established.

Note 30 stabilization zoom is a newly reported, unverified compatibility issue. No Note 30 hardware test or Note Edge reference analysis had been completed at this checkpoint. Device settings altered by the bounded development tests also require a final restore audit.
