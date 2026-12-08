# X6871 validation

## Build 43 — December 8, 2026

Target: Infinix GT 20 Pro / X6871, Android 15 (SDK 35), ARM64.
Application ID: `com.port.lakap`; version code: `60043`.

Build 43 addresses the reported 4K freeze path in which the recorder requested
3840x2160 at 30 FPS with HEVC while the host encoder exposed a 2560x1440 limit.
The compatibility layer uses the recorder's virtual FPS getter, probes SDR HEVC
and AVC capabilities, retries an alternate codec after a matching surface
prepare failure, and downgrades ordinary SDR 4K to 1080p when both codecs lack
usable 4K support. HDR, other modes and unknown probe results retain the donor
choice.

Release APK: `OplusCamera_7.006.337_X6871_build43_4k-fix.apk`, **234027470 bytes**.
SHA-256: `8352878953fdad3740019da07dde592a1207e868c68eaf8094320c17f5fae61f`.

The package checks passed: ZIP CRC and four-byte alignment, APK Signature
Scheme v3, 20 local providers, seven declared permissions, 51 manifest identity
changes, 70 identity aliases, no provider collisions, and 44-Dex identity audit
(`45297` semantically unchanged classes and `107` identity-only classes).
Synthetic checks passed with 115 video-encoder assertions, 39 video-policy
cases, 20 optional OPlus permission scenarios, and 10 compatibility hooks with
four original video bodies preserved.

The build workflow did not install or runtime-test this APK on the reporting
device. Actual codec availability, saved 4K output and long-recording behavior
still need a device test. Some parts are still buggy; you can fix them
yourselves and claim them as you like: *ada sebagian masih ngebug, kalian bisa
fix sendiri dan claim sesuka hati.*

## Build 39 — December 6, 2026

Target: Infinix GT 20 Pro / X6871, Android 15 (SDK 35), ARM64.
Application ID: `com.port.lakap`; version code: `60039`.

The package change updates app-owned provider authorities, permission names,
task affinities, actions and DEX package constants. Java component classes,
resource identifiers and feature configuration keys retain their donor names.
The checks in `checks/verify_package.py` validate the exact binary manifest,
provider separation from the previous app, ZIP CRC and alignment, the APK v3
certificate, every class in the DEX identity pass, and 39 synthetic video policy
cases. Hardware results and the final artifact hash are recorded with the
release validation below.

Release APK: `OplusCamera_7.006.337_X6871_build39_lakap.apk`, **234011086 bytes**.
SHA-256: `93d13e3105104b198b2d1af875cdd0df903b23dcb0e7e1c14bc64c2abfac4601`.
The APK installed alongside `com.oplus.camera1`; the earlier installed APK kept
its original hash. Rear Photo saved a decoded 3968x2976 JPEG and Front Photo a
decoded 3264x2448 JPEG, both finalized in MediaStore. Native gallery opening,
return to Camera and Back/reopen in the same process passed without app fatal
exceptions.

Both rear 60-FPS selections recorded and retained EIS ON. Saved files contained
HEVC video and AAC audio, with 1920x1080 and 3840x2160 output respectively, and
completed full hardware decoding. Requests/results confirmed antiVideo=1 and
high-FPS=1; the stock video mode parameters were present. Actual cadence still
fell below the selected rate:

| Build39 capture | Average FPS | Interior steady FPS |
| --- | ---: | ---: |
| 1080p60 EIS | 37.79 | 37.86 |
| 4K60 EIS | 20.28 | 20.67 |
| Native UI shutter, 1080p60 EIS | 12.04 | 12.24 |

These were uncontrolled smoke tests while source-build/audit tasks were also
running on the device. They are not a performance benchmark. The saved-rate
checks failed; this prerelease does not claim stable 60 encoded FPS.

The build39 native UI flow passed: 4K/1080p and 30/60-FPS selections, EIS
off/on, a shutter recording, gallery return and three Back/reopen cycles. It
kept the selected format and EIS state and did not report an app fatal exception.
The UI recording also completed full decoding; its frame-rate check failed as
shown above. Package/app release checks are recorded separately from these
failed 60-FPS thresholds in `BUILD39_VALIDATION.json`.

Final package checks passed: 20 local providers, seven custom permissions and
51 manifest identity changes; no authority overlaps with the previous port.
Across all 44 DEX files, 45282 classes were semantically unchanged and 107 had
only identity-string changes after equivalent DEX encoding normalization.
All 39 synthetic video policy cases passed. A clean rebuild from the staged
application sources and 111 verified prepared inputs reproduced the tested APK
byte for byte with the same signing key and SHA-256 shown above.

### Video work inherited from build38

Build38 r2 completed seven rear recording flows: 1080p60 and 4K60 with EIS
on/off, recording zoom, 1080p30 EIS and 4K30 EIS. It preserved selected formats
and accepted vendor antiVideo/high-FPS controls. Native UI tests completed
FPS/size/EIS changes, a shutter recording, gallery return and three Back/reopen
cycles without an app fatal exception. These flow results did **not** pass the
saved-frame-rate checks.

| Capture | Average FPS | Interior steady FPS |
| --- | ---: | ---: |
| Build38 r2 quiet retake, 1080p60 EIS | 51.20 | 51.55 |
| Build38 r2 quiet retake, 4K60 EIS | 36.06 | 37.91 |
| Build31 comparison, 1080p60 EIS off | 44.20 | 45.47 |
| Build31 comparison, 4K60 EIS off | 43.34 | 44.05 |
| Stock camera reference, 1080p60 with stabilization | 50.63 | 50.60 |

Normal ART speed compilation did not resolve the frame drops. Load and
temperature varied during development, and the cause has not been established.
Build39 includes the final build38 r3 stock video-mode request parameters.
HAL request/result agreement verifies requested control state; it does not
measure visual shake reduction. Stable 60 encoded FPS, moving-camera
stabilization quality and sustained heat testing are not established.

### Other limits

- Night uses the installed Infinix stock camera's vendor request contract and
  copies real HAL JPEG bytes. A prior capture's JPEG ISO/exposure did not match
  its capture result; image quality is still under investigation.
- A prior Panorama test saved an image and then crashed during session
  teardown. The shared close adaptation has not established a complete
  Panorama fix.
- Motion Photo saved a JPEG with a decodable embedded video in an earlier
  development build; complete XMP/container/playback validation remains open.
- APS-dependent effects are unavailable. The bounded fallback prevents a
  particular engine-load crash; it does not render those effects.
- Portrait segmentation, all auxiliary modes, Lens, latest-thumbnail refresh
  and other devices were not comprehensively validated for this release.

## Historical validation — December 5, 2026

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
