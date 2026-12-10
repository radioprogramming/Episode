# Verification of version 1.1

## Build

- Environment: Debian 13 x86-64, Eclipse Temurin JDK 21, Android SDK platform 35/build tools 35.0.0.
- `:app:compileReleaseKotlin`: successful; platform deprecation warnings only.
- `:app:assembleRelease`: successful, including vital lint, R8 and resource shrinking.
- APK application ID: `org.episode`; version code 2; version name 1.1.
- Minimum API 29; target API 35.
- APK size: 124,913 bytes.
- `apksigner verify --verbose`: verified, APK signature scheme v2.
- No native libraries; test media and JUnit are not packaged in the APK.

The constrained build machine needed compilation and packaging in separate Gradle processes to release compiler memory. A 4 GB+ development machine is recommended for the standard README commands. Low-memory build overrides used here included one worker, Serial GC, two active processors, a 256–320 MB heap for the final successful phases, and up to 320 MB metaspace. These tuning flags are not requirements for normal development.

## Automated JVM tests

Task: `:app:testReleaseUnitTest` — **5 tests, 0 skipped, 0 failures, 0 errors**.

1. Large multi-page cover, UTF-8 title/artist, FLAC picture structure and JPEG bytes, page serial/sequence/CRC, unchanged audio bytes/granule; re-rewrite existing multi-page comments.
2. Empty fields and exact 255-byte packet lacing terminator.
3. Original comment page sharing audio; audio payload/granule/EOS retained.
4. Real mono Opus fixture with real JPEG front cover; audio packets unchanged.
5. Corrupted page checksum rejected.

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
- Android camera providers, gallery/document providers and actual photo formats.
- Crop rectangle gestures, EXIF display on device, original-region decoding and visual Lanczos quality.
- MediaCodec/MediaMuxer behavior on the target phone, microphone latency, normalizer listening quality and Android background limits.
- Process death, disk-full and power-loss recovery end to end.

Use the README device-validation checklist before relying on the application for important recordings.
