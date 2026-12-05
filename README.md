# OPlus Camera for Infinix X6871

Experimental port of OPlus Camera **7.006.337** (`com.oplus.camera1`) for the **Infinix GT 20 Pro / X6871**, Android 15 ARM64.

**Tested on: Infinix GT 20 Pro XOS 15**

Current prerelease: [build 31](https://github.com/raideneii75/oplus-camera-x6871/releases/tag/test-20261205-build31). The earlier [build 15 baseline](https://github.com/raideneii75/oplus-camera-x6871/releases/tag/test-20261205-build15) remains available.

## Fixed / working

- [x] Launch crashes caused by OPlus deferred capture and missing donor libraries.
- [x] SDK, camera IDs, and capture sessions adapted to XOS.
- [x] Rear and front Photo / Portrait JPEG saving.
- [x] Rear Night JPEG saving.
- [x] Correct 4K output resolution, with separate preview and encoder sizes.
- [x] Stock Transsion OIS support and stabilizer switch connected to the phone's anti-shake control at 1080p30.
- [x] Configurable smooth button zoom and hold-to-expand dial with direct dragging in Photo and OIS-only Video.
- [x] Native OnePlus watermarks with capture metadata, White / Black previews, and a photo-derived five-color palette that can be disabled.
- [x] Opening displayed photo and video thumbnails in an installed gallery, including read permission grants and returning to Camera.

## Known issues / not yet verified

- [ ] Google Lens — hands off to Google's activities, then immediately returns.
- [ ] Latest-thumbnail refresh — can select an older video after returning from the gallery.
- [ ] Zoom with stabilization enabled — controls can disappear; Note 30 compatibility is not verified.
- [ ] Consistent 60 FPS recording and saved-video frame pacing — frame drops remain, especially at 4K60, which is experimental.
- [ ] Stabilization motion quality compared with the stock camera.
- [ ] Portrait segmentation / bokeh and Night image-processing quality.
- [ ] Long recordings and sustained heat testing.
- [ ] Pro, slow motion, high resolution, and text mode validation.
- [ ] Secure-camera gallery handling and alternate-viewer fallbacks.

This checklist reflects build 31. Some checks come from earlier builds whose changes are retained in build 31; not every mode was retested on build 31. Measured results and test coverage: [VALIDATION.md](VALIDATION.md). See [RELEASE_NOTES.md](RELEASE_NOTES.md) and the build 31 release notes for change history. Compatibility with other devices is not established by the X6871 results.

## Install

Download the APK from this repository's [Releases](https://github.com/raideneii75/oplus-camera-x6871/releases). Builds signed with the existing port certificate can update the previous installation:

```sh
pm install -r /path/to/camera.apk
```

## Build

Requirements: Python 3.11+, JDK 17+, and `apksigner` in `PATH`. Development and device tests use Termux on ARM64.

1. Clone this repository and download `build-inputs.zip` and `SHA256SUMS` from the [build 15 release](https://github.com/raideneii75/oplus-camera-x6871/releases/tag/test-20261205-build15). This prepared input archive is also used for build 31.
2. Verify the archive against that release's `SHA256SUMS`.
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

Signing keys, credentials, personal media, and raw device logs are excluded. Camera and SDK binaries belong to their respective owners.

## Credits

- @ramabondanp — Note Edge camera source.
- @rianixia — Note Edge camera port used as a reference.
- @frnandaafx, @Pawpawpowpaw, and @opek_furina — Camera testers.
