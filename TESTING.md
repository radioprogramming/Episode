# Verification of version 1.3

## Build

- Environment: Debian 13 x86-64, Eclipse Temurin JDK 21, Android SDK platform 35/build tools 35.0.0.
- `:app:compileReleaseKotlin`: successful; platform deprecation warnings only.
- `:app:assembleRelease`: successful, including vital lint, R8 and resource shrinking.
- APK application ID: `org.episode`; version code 4; version name 1.3.
- Minimum API 29; target API 35.
- APK size: 133,637 bytes.
- `apksigner verify --verbose`: verified, APK signature scheme v2.
- No native libraries; test media and JUnit are not packaged in the APK.

The constrained build machine needed compilation and packaging in separate Gradle processes to release compiler memory. A 4 GB+ development machine is recommended for the standard README commands. Low-memory build overrides used here included one worker, Serial GC, two active processors, a 256–320 MB heap for the final successful phases, and up to 320 MB metaspace. These tuning flags are not requirements for normal development.

## Automated JVM tests

Task: `:app:testReleaseUnitTest` — **15 tests, 0 skipped, 0 failures, 0 errors**.

1. Large multi-page cover, UTF-8 title/artist, FLAC picture structure and JPEG bytes, page serial/sequence/CRC, unchanged audio bytes/granule; re-rewrite existing multi-page comments.
2. Empty fields and exact 255-byte packet lacing terminator.
3. Original comment page sharing audio; audio payload/granule/EOS retained.
4. Real mono Opus fixture with real JPEG front cover; audio packets unchanged.
5. Corrupted page checksum rejected.

`SeekRequestsTest` (5 additional tests):

1. 100 drag updates while a seek is in flight retain only the latest pending position.
2. Requests during preparation keep only the last target.
3. Switching files clears both pending and in-flight state.
4. Negative/out-of-range/non-finite coordinates are clamped safely.
5. Fraction-to-millisecond mapping handles start/end, sub-second files, zero duration and large durations without overflow.

The seek tests exercise the Android-independent queue/math, not actual MediaPlayer callbacks or audio continuity.

## Gesture classifier tests

`HoldIntentTest` adds five tests:

1. A stationary hold within touch slop requests reorder.
2. Significant horizontal movement locks scrub; even 100 subsequent stationary samples/timeouts cannot become reorder.
3. Early vertical movement yields to list scrolling rather than reorder.
4. A new touch resets the previous scrub decision.
5. Horizontal movement after reorder recognition keeps reorder mode (the floating row's X is fixed by the Activity).

These tests validate gesture classification, not Android's actual event delivery, visual row movement or edge auto-scroll. Paused/idle seek policy is implemented in the Activity but has not been exercised with a real MediaPlayer here. In particular, a native seek-completion callback now starts audio only if the current Play/Pause intent is playing.

## Footer layout checks

An XML check verified that both record and CLEAR controls have `layout_height="52dp"` and the `HOLD TO RECORD` TextView was removed.

## Independent decoding check

FFmpeg inspected the rewritten real fixture and reported:

```text
Audio: opus, 48000 Hz, mono
TITLE: Project title
ARTIST: Project author
Video: mjpeg, 800x600 (attached pic)
comment: Cover (front)
```

Decoding just the audio stream to signed 16-bit little-endian PCM before and after rewriting produced the same SHA-256:

```text
5151d0fb5f9203f0d2ebb1848ffc0877f798cf5baa574264d86198c2ed23b480
```

This demonstrates unchanged audio for the test fixture, not universal player support or a device audio-recording test.

## Not tested here

- Clean Ubuntu 24.04 build and clean-room build-script SDK installation.
- Installation/upgrade and runtime behavior on Samsung S22 Ultra or an emulator.
- Actual MediaPlayer seeking, audible seek latency/continuity, touchscreen gestures, stationary-hold/scrub arbitration, vertical-only floating rows, insertion/edge scrolling and accessibility interaction on a device.
- Android camera providers, gallery/document providers and actual photo formats.
- Crop rectangle gestures, EXIF display on device, original-region decoding and visual Lanczos quality.
- MediaCodec/MediaMuxer behavior on the target phone, microphone latency, normalizer listening quality and Android background limits.
- Process death, disk-full and power-loss recovery end to end.

Use the README device-validation checklist before relying on the application for important recordings.

## Release artifact SHA-256

```text
80d98bdc03bbfe4e2b5af1676da00cde8faba4cf508f0654681556d84bc191d6  Episode-1.3.apk
```
