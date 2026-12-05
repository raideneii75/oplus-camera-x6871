# Build 15 — X6871 camera fixes

OPlus Camera **7.006.337** for Infinix GT 20 Pro / X6871, Android 15 ARM64. Package: `com.oplus.camera1`. This is a test release.

- Fixes rear/front Portrait saving and 4K output resolution.
- Uses stock Transsion OIS and connects the stabilizer switch to the phone's anti-shake control.
- Improves FPS settings and camera session changes when recording starts or stops.

Measured rates: stabilized 1080p30 **29.92 fps**, 1080p60 **56.89 fps**, 4K30 **29.82 fps**, and 4K60 **48.37 fps**. The 4K results are from build 14; 4K was not directly retested on build 15. 4K60 remains experimental.

Motion stabilization quality, bokeh, Night processing, and long recordings need further testing. See the [validation report](https://github.com/raideneii75/oplus-camera-x6871/blob/main/VALIDATION.md) for details and `SHA256SUMS` for asset checksums.

Restore the build inputs with `restore_inputs.py`. Signing keys and personal media are excluded.
