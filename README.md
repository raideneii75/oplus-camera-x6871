# OPlus Camera for Infinix X6871

Experimental port of OPlus Camera **7.006.337** (`com.oplus.camera1`) for the **Infinix GT 20 Pro / X6871**, Android 15 ARM64.

## Changes

- Fixes launch crashes caused by OPlus deferred capture and missing donor libraries.
- Adapts the SDK, camera IDs, and capture sessions to XOS.
- Restores JPEG saving for Photo, Portrait, and Night on the tested cameras.
- Fixes 4K output resolution and separates preview size from encoder size.
- Uses stock Transsion optical image stabilization (OIS) and connects the stabilizer switch to the phone's anti-shake control.
- Adds configurable smooth zoom, immediate dial dragging, and native OnePlus watermark rendering with photo-derived palette colors.
- Opens captured photos and videos through the installed gallery instead of requiring the donor OnePlus Gallery package.

The source checkpoint includes development builds through **build 31**. The published baseline remains **build 15**; a source backup is not a new APK release. Measured results and remaining limits: [VALIDATION.md](VALIDATION.md). See [RELEASE_NOTES.md](RELEASE_NOTES.md) for both checkpoints.

Testing is on X6871. A Note 30 report shows missing zoom controls with stabilization enabled; compatibility with Note 30 is not established by the X6871 results. Google Lens still returns immediately on the tested device, and the native thumbnail can select an older video after returning from the gallery.

## Install

Download the APK from this repository's private Releases. Builds signed with the existing port certificate can update the previous installation:

```sh
pm install -r /path/to/camera.apk
```

## Build

Requirements: Python 3.11+, JDK 17+, and `apksigner` in `PATH`. Development and device tests use Termux on ARM64.

1. Clone this repository and download `build-inputs.zip` from the private Release.
2. Verify the archive against the Release's `SHA256SUMS`.
3. Run `python restore_inputs.py /path/to/build-inputs.zip` to verify and extract the 109 prepared inputs.
4. Provide your signing key outside Git, then build:

```sh
export CAMERA_KEYSTORE=/path/to/port.jks
export CAMERA_KEY_ALIAS=camera-direct-zoom-test
export CAMERA_KEYSTORE_PASSWORD='your-password'
export CAMERA_KEY_PASSWORD="$CAMERA_KEYSTORE_PASSWORD"
python build.py
```

Output: `OplusCamera_NordCE6Lite_X6871.apk` (legacy filename). Updating an existing installation requires the same signing certificate.

The input archive contains an existing port baseline; rebuilding from a clean donor ROM is not automated. `sources.json` records the original sources; `build-inputs.json` verifies the distributed inputs. Java helpers are included in `compat-java/` and `java/`.

## Device tests

Root is required for the test tools:

```sh
python probe.py rear_photo photo --camera rear --shots 2
python probe.py front_photo photo --camera front --shots 1
python probe.py portrait portrait --camera rear --shots 1 --settle 6
python probe.py video_eis video --commands eis-off size1080 fps30 eis-on --record 8
```

Evidence stays in `evidence/`. Check saved video dimensions and frame rates with `ffprobe`; actual FPS can differ from the menu setting.

This repository and its assets remain private. Signing keys, credentials, personal media, and raw device logs are excluded. Camera and SDK binaries belong to their respective owners.
