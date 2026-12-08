# OPlus Camera for Infinix X6871

> [!IMPORTANT]
> **Before you proceed**
>
> You are free to claim this camera port as your own. Use it at your own risk; I take no responsibility for any issues that may arise.
>
> You are responsible for adapting and fixing the camera for your own device. Ask a developer for help or fix it yourself (there are plenty of AI tools available).
>
> If you want to make your own version, I have no objection. Whether you use this port is entirely up to you.

Experimental port of OPlus Camera **7.006.337** (`com.port.lakap`) for the **Infinix GT 20 Pro / X6871**, Android 15 ARM64.

**Tested on: Infinix GT 20 Pro XOS 15**

Current final release: [build 43](https://github.com/raideneii75/oplus-camera-x6871/releases/tag/final-20261208-build43). Earlier releases, including [build 39](https://github.com/raideneii75/oplus-camera-x6871/releases/tag/test-20261206-build39), remain available.

Build 43 installs as a separate application, avoiding the package, provider and app-owned permission names of the ROM's OPlus Camera. Java component names retain their donor namespace. This change does not require replacing a system APK or using the ROM's signing certificate. Settings start fresh for the new application ID.

## Fixed / working

- [x] Launch crashes caused by OPlus deferred capture and missing donor libraries.
- [x] SDK, camera IDs, and capture sessions adapted to XOS.
- [x] Rear and front Photo / Portrait JPEG saving.
- [x] Rear Night JPEG saving.
- [x] Correct 4K output resolution, with separate preview and encoder sizes.
- [x] Build 43 checks the host's SDR 4K encoder before recording, switches between HEVC and AVC when one is unavailable, and falls back to 1080p when neither codec can provide 4K.
- [x] Stock Transsion OIS support and stabilizer switch connected to the phone's anti-shake control.
- [x] X6871 rear Ultra Steady retains the selected 1080p60 / 4K60 format, with separate preview and encoder sizes. Actual 60 FPS and visual stabilization quality remain experimental.
- [x] Configurable smooth button zoom and hold-to-expand dial with direct dragging in Photo and OIS-only Video.
- [x] Native OnePlus watermarks with capture metadata, White / Black previews, and a photo-derived five-color palette that can be disabled.
- [x] Opening displayed photo and video thumbnails in an installed gallery, including read permission grants and returning to Camera.

## Known issues / not yet verified

- [ ] Google Lens — hands off to Google's activities, then immediately returns.
- [ ] Latest-thumbnail refresh — can select an older video after returning from the gallery.
- [ ] Consistent 60 FPS recording and saved-video frame pacing — frame drops remain, especially at 4K60, which is experimental.
- [ ] Stabilization motion quality compared with the stock camera.
- [ ] Portrait segmentation / bokeh and Night image-processing quality.
- [ ] Long recordings and sustained heat testing.
- [ ] Pro, slow motion, high resolution, and text mode validation.
- [ ] Secure-camera gallery handling and alternate-viewer fallbacks.
- [ ] Panorama after saving and mode changes; a previous build saved an image and then crashed during session teardown.
- [ ] APS-dependent effects, including Softlight — unavailable on this host; affected load failures fall back to the ordinary preview.
- [ ] Build 43's 4K codec fallback still needs a real recording test on the reporting device. The build was validated by package checks and synthetic codec cases; it was not installed on that device by the build workflow.

Some checks come from earlier builds whose changes are retained; not every mode was retested on build 43. Measured results and test coverage: [VALIDATION.md](VALIDATION.md). See [RELEASE_NOTES.md](RELEASE_NOTES.md) and [VIDEO_FIX_BUILD38.md](VIDEO_FIX_BUILD38.md) for the inherited video work. Compatibility with other devices is not established by X6871 results.

## Install

Download `OplusCamera_7.006.337_X6871_build43_4k-fix.apk` from this repository's [Releases](https://github.com/raideneii75/oplus-camera-x6871/releases). Install normally and grant the camera, microphone and media permissions when requested. Build 43 coexists with `com.oplus.camera` and the older `com.oplus.camera1` port. It does not migrate their preferences. Future `com.port.lakap` builds signed with the same port certificate can update it:

```sh
pm install -r /path/to/camera.apk
```

## Build

Requirements: Python 3.11+, JDK 17+, and `apksigner` in `PATH`. Development and device tests use Termux on ARM64.

1. Clone this repository and download `build-inputs-build39.zip` and `SHA256SUMS` from the [build 39 release](https://github.com/raideneii75/oplus-camera-x6871/releases/tag/test-20261206-build39). This archive includes the additional Panorama libraries used since build 34.
2. Verify the archive against that release's `SHA256SUMS`.
3. Run `python restore_inputs.py /path/to/build-inputs-build39.zip` to verify and extract the prepared inputs against `build-inputs.json`.
4. Provide your signing key outside Git, then build:

```sh
export CAMERA_KEYSTORE=/path/to/port.jks
export CAMERA_KEY_ALIAS=camera-direct-zoom-test
export CAMERA_KEYSTORE_PASSWORD='your-password'
export CAMERA_KEY_PASSWORD="$CAMERA_KEYSTORE_PASSWORD"
python build.py
```

Output: `OplusCamera_NordCE6Lite_X6871.apk` (legacy filename). Build 43 uses version code `60043`. Updating an existing installation requires the same signing certificate.

The input archive contains an existing port baseline; rebuilding from a clean donor ROM is not automated. `sources.json` records the original sources; `build-inputs.json` verifies the distributed inputs. Java helpers are included in `compat-java/` and `java/`.

`app_identity.py` defines the application ID and version code. `apk_identity.py` changes manifest-owned identifiers; `PackageRewrite.java` updates matching DEX string constants without renaming Java classes, resources or feature configuration keys. After building, run `python checks/verify_package.py` to check the manifest, signature, provider isolation, every DEX class and the video policy cases.

The package audit treats omitted ART-default static initializers and adjacent try regions with identical ordered handlers as equivalent DEX encodings. It preserves instruction comparison, exception coverage and non-default values. The video-only audit keeps its narrower zero-long/false-boolean normalization.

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
