# OPlus Camera release notes

## Build 43 — final X6871 4K compatibility build

December 8, 2026. OPlus Camera **7.006.337** for Infinix GT 20 Pro / X6871,
Android 15 ARM64. Application ID: **`com.port.lakap`**, version code **60043**.

- Investigates the reported 4K freeze from `camera-crash.txt`, where the host
  repeatedly tried a 3840x2160 HEVC recorder even though the available encoder
  reported a 2560x1440 limit.
- Checks the actual recorder FPS getter during cold start, admits the available
  HEVC or AVC encoder, retries after a surface-prepare failure, and lowers SDR
  `commonVideo` to 1080p when neither codec can provide the selected 4K mode.
- Keeps HDR and unrecognized modes on their donor path and preserves the
  original recorder bodies. Package, DEX, permission and synthetic codec checks
  passed: 115 encoder assertions, 39 video-policy cases, 20 optional OPlus
  permission scenarios and 10 compatibility-hook checks.

The APK is **234027470 bytes** with SHA-256
`8352878953fdad3740019da07dde592a1207e868c68eaf8094320c17f5fae61f`.
Signature Scheme v3, ZIP CRC, four-byte alignment and the application/provider
identity audit passed. The 4K fallback was not installed or runtime-tested on
the reporting device by this build workflow, so the first test should be a
short 4K recording followed by a check of the saved file.

Some parts are still buggy; you can fix them yourselves and claim them as you
like: *ada sebagian masih ngebug, kalian bisa fix sendiri dan claim sesuka hati.*

## Build 39 — standalone Lakap package

December 6, 2026. OPlus Camera **7.006.337** for Infinix GT 20 Pro / X6871,
Android 15 ARM64. Application ID: **`com.port.lakap`**, version code **60039**.

- Installs independently of the ROM's OPlus Camera and the earlier
  `com.oplus.camera1` port. App-owned providers, custom permissions, task
  affinities, actions and internal package references use the new identity.
  Component class names and donor resource identifiers retain their original
  namespaces.
- Carries the X6871 rear video changes from build38: Ultra Steady retains
  1080p60 / 4K60 selections, the preview uses 1280x720 for rear 60-FPS/UHD
  sessions, and the encoder keeps the requested output size. Vendor antiVideo,
  high-FPS and stock video mode controls are applied together; OIS remains
  independent.
- Retains native stabilized crop zoom, configurable smooth zoom, OnePlus
  watermarks and the gallery handoff from earlier builds.
- Includes the intervening single-frame stock Night JPEG bridge, private
  Motion Photo cache, optional Panorama metadata handling and session teardown
  adaptation. Night quality and Panorama lifecycle still need further work.
- Handles the specific missing APS engine failure in optional effects by
  retaining the ordinary preview and showing an availability notice. This does
  not implement APS-dependent effects.
- Includes package/DEX verification and 39 synthetic video policy cases in
  `checks/`. Updated prepared inputs include the two additional Panorama
  libraries; signing keys and personal device evidence are excluded.

Install this APK as a new app and grant its camera, microphone and media
permissions. Preferences from either previous package are not migrated.

This is a prerelease. Selecting 60 FPS does not guarantee 60 encoded FPS;
recording can still feel heavy, especially at 4K60. Visual stabilization,
sustained recording, Night processing quality, Panorama teardown, Lens and
latest-thumbnail refresh remain open. Exact release checks and measured rates
are in [VALIDATION.md](VALIDATION.md); asset hashes are in `SHA256SUMS`.

## Development source checkpoint — through build 31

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
