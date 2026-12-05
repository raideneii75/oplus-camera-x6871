# Development source checkpoint — through build 31

December 5, 2026. X6871 source backup before investigating a Note 30 report of missing zoom with stabilization enabled. No new APK release is published by this checkpoint; build 15 remains available as the baseline.

- Adds configurable button zoom transitions and immediate dragging of the native zoom dial.
- Uses native OnePlus watermark builders, capture metadata, White/Black previews, and a palette extracted from the actual photo.
- Fixes the real camera-thumbnail handoff to an installed gallery, including photo and video VIEW grants.
- Bounds project log collectors and cleans up their own output-matched processes.

Build 31: 231962902 bytes, SHA-256 `df8c9d0e0cf6b4d8d810ddea67e043137de9724d9a706cb5121159c312c9dc4d`. Gallery photo/video opening and return were checked on X6871. Lens, latest-thumbnail selection, saved-video frame pacing, and Note 30 stabilization zoom remain open; see [VALIDATION.md](VALIDATION.md).

## Build 15 — X6871 camera fixes

OPlus Camera **7.006.337** for Infinix GT 20 Pro / X6871, Android 15 ARM64. Package: `com.oplus.camera1`. This is a test release.

- Fixes rear/front Portrait saving and 4K output resolution.
- Uses stock Transsion OIS and connects the stabilizer switch to the phone's anti-shake control.
- Improves FPS settings and camera session changes when recording starts or stops.

Measured rates: stabilized 1080p30 **29.92 fps**, 1080p60 **56.89 fps**, 4K30 **29.82 fps**, and 4K60 **48.37 fps**. The 4K results are from build 14; 4K was not directly retested on build 15. 4K60 remains experimental.

Motion stabilization quality, bokeh, Night processing, and long recordings need further testing. See the [validation report](https://github.com/raideneii75/oplus-camera-x6871/blob/main/VALIDATION.md) for details and `SHA256SUMS` for asset checksums.

Restore the build inputs with `restore_inputs.py`. Signing keys and personal media are excluded.
