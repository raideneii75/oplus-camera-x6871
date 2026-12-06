# X6871 video repair, build38

This change targets the Infinix GT 20 Pro (`Infinix-X6871`). The reference for
vendor video controls is build31, SHA-256
`df8c9d0e0cf6b4d8d810ddea67e043137de9724d9a706cb5121159c312c9dc4d`.

The repair keeps the selected resolution and frame rate when Ultra Steady is
enabled. Rear 1080p60 and 4K60 use the Transsion `antivideoMode` control together
with MediaTek `hfpsMode`; physical OIS remains independent, as in build31.
The extension requires the X6871 device identifier and the corresponding vendor
capabilities and request keys. Other camera IDs do not inherit rear 60-FPS EIS.
Stock request inspection also showed `cameraMode=3001` with EIS enabled,
`transsioncameramode=9`, `3rdpluginenable=0` and `professionalMode=0` for ordinary
rear video. The port now supplies those same values only to X6871 rear
`VideoMode`, and returns `cameraMode` to ordinary video (`9`) when EIS is off.

Build37 had unconditionally disabled EIS outside 30-FPS non-UHD recording and
changed an explicit EIS selection to 1080p30. Build38 removes those restrictions
for this host. It also raises the rear stabilization stream limits to 3840x2160
and uses a 1280x720 preview for rear 60-FPS/UHD sessions. The saved video's
encoder resolution is unchanged. The preview decision reads the configured
frame rate, since the donor's `is4k60fps` predicate excludes EIS sessions.

Verification scripts and private evidence are under `evidence/video38/`:

- `video38_release.py`: immutable pre-change snapshot, payload/stream-config
  comparison, CRC, alignment, signing certificate and guarded local export.
- `video38_dex.py`: compares every helper class and runs 39 synthetic policy
  cases. Only the explicit video compatibility classes may differ.
- `video38_record.py`: real recording at 1080p60/4K60 with EIS on/off, zoom,
  30-FPS regression, repeated format/toggle changes, HAL controls and saved MP4s.
  It checks resolution, audio, full decode and actual packet cadence. A selected
  60-FPS setting alone does not pass the recording test.
- `video38_ui.py`: actual FPS/size/EIS taps, shutter recording, native thumbnail
  handoff and repeated Back/reopen checks.

The DEX audit treats explicit static `long=0` and `boolean=false` initializers as
equal to omitted ART defaults. DexPool removes those trailing zero values when
merging a DEX. No method instructions or non-default field values are ignored.

Build38 r2 completed seven recording flows, including EIS on/off, resolution/FPS
changes and recording zoom. Its actual UI flow also exercised the shutter,
gallery handoff and three Back/reopen cycles. These flow checks passed, while
the saved-frame-rate checks failed: EIS-enabled retakes measured approximately
51.20 FPS at 1080p60 and 36.06 FPS at 4K60. ART compilation did not resolve this.
An original build31 comparison and a stock-camera 1080p60 capture also fell below
60 FPS under these test conditions; the cause has not been established.

Build39 carries the final r3 stock request parameters into the new
`com.port.lakap` application ID. Its release validation is documented separately
in `VALIDATION.md`. HAL request/result agreement confirms the requested control
state; visual shake reduction requires moving-camera footage and must be
assessed separately. This work does not establish stable 60 encoded FPS.
