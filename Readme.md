# Episode

Minimal offline Android voice-episode recorder. Kotlin + platform `Activity`, XML layouts and Android widgets. No Compose, AppCompat, AndroidX, third-party UI framework, coroutines, native libraries or network permission.

## Delivery status — please read first

This archive contains the implementation source and command-line build setup. **A successful release build has not been verified.** The original build environment stopped responding during the first Gradle build, before compilation results were available. No APK, measured APK size, emulator test results or Samsung device test results are included. The commands below describe the intended reproducible build workflow; they must still be run and any build/device issues resolved before treating this as production-ready software.

The project is designed for a small APK, but its actual size is not yet measured. R8 code minification and resource shrinking are enabled for release in `app/build.gradle.kts`.

## Requirements

- Linux x86-64: Ubuntu 24.04 LTS or Debian 13.
- JDK 21 (the source/bytecode target is Java 17).
- Internet access for the initial Gradle, Maven and Android SDK downloads.
- Recommended: 4 GB or more RAM and 4 GB free disk space for build tools/caches.
- Android 10 / API 29 or later; target/compile SDK 35.
- A device with a working system OPUS encoder and Android Ogg muxer. Samsung S22 Ultra device-specific behavior still needs verification.

Android Studio, a system Gradle installation and the NDK are not required.

## Build from a clean console

The same commands apply on **Ubuntu 24.04** and **Debian 13**. Run the package-install commands with sudo privileges. Run the actual build as your normal user, not root.

```bash
sudo apt-get update
sudo apt-get install -y openjdk-21-jdk-headless curl unzip ca-certificates

# Extract the supplied source archive and enter its root.
unzip Episode-source.zip
cd Episode

export JAVA_HOME="$(dirname "$(dirname "$(readlink -f "$(command -v javac)")")")"
export PATH="$JAVA_HOME/bin:$PATH"
java -version

bash scripts/build.sh
```

Read Google's Android SDK licences and answer the prompts to accept them if you agree. The script does not automatically accept them.

The script downloads the pinned Android command-line tools, checks their SHA-256, installs platform 35, build-tools 35.0.0 and platform-tools, then invokes the checked-in Gradle wrapper (Gradle 8.10.2, distribution SHA-256 pinned). Android Gradle Plugin is 8.8.2; Kotlin is 2.1.10. The first build needs network access and may take several minutes.

The last steps print the absolute APK path, size in bytes, SHA-256 and `apksigner` verification output. On success the installable file is:

```text
Episode/artifacts/episode.apk
```

The original Gradle output is also at:

```text
Episode/app/build/outputs/apk/release/app-release.apk
```

The SDK defaults to `Episode/.toolchain/android-sdk`. To reuse another SDK, set `ANDROID_HOME` to an **absolute path** before running the script. Build downloads and caches are not part of this source archive.

### Subsequent builds

```bash
cd Episode
export ANDROID_HOME="$PWD/.toolchain/android-sdk"
bash ./gradlew --no-daemon :app:assembleRelease
realpath app/build/outputs/apk/release/app-release.apk
```

Or rerun `bash scripts/build.sh` to also copy, report and verify the APK.

### Low-memory troubleshooting

`gradle.properties` limits Gradle to a 1 GB heap, two workers and in-process Kotlin compilation. A memory-constrained machine may still need swap. If R8 runs out of heap and the machine has sufficient RAM, increase `org.gradle.jvmargs` to `-Xmx2048m`. Do not assume an interrupted build produced a usable APK.

For network failures, check access to Google's Android SDK/Maven servers, Maven Central, Gradle's distribution server and any redirects. No unofficial mirrors are configured.

### Signing and upgrades

For convenient local installation, the minified release build is signed with the local Android **debug key**. This is not a production signing setup. The key is normally created under `~/.android/debug.keystore`; preserve it if you need to install future builds over an existing installation without losing data. Builds signed with a different key cannot update an installed package with the same application ID (`org.episode`).

For public distribution, configure a private release signing key outside the repository. Never commit passwords or private keystores. Do not uninstall the existing app to fix a signing mismatch before sharing/exporting important recordings: uninstalling deletes its private audio library.

## Install on Samsung Galaxy S22 Ultra

### Option A — USB / ADB (recommended for development)

1. On the phone, open Settings → About phone → Software information. Tap **Build number** seven times and authenticate if asked.
2. Open Settings → Developer options and enable **USB debugging**.
3. Connect a USB data cable. Unlock the phone and approve the computer's RSA debugging prompt.
4. From the extracted repository, run:

```bash
export ANDROID_HOME="${ANDROID_HOME:-$PWD/.toolchain/android-sdk}"
"$ANDROID_HOME/platform-tools/adb" devices
# The device must be listed as 'device', not 'unauthorized'.
"$ANDROID_HOME/platform-tools/adb" install -r artifacts/episode.apk
"$ANDROID_HOME/platform-tools/adb" shell am start -n org.episode/.MainActivity
```

If multiple devices are attached, add `-s SERIAL` immediately after `adb`. If Linux denies USB access, install the distribution's Android udev rules package (`android-sdk-platform-tools-common` where available), reconnect the device and check your user's device permissions; do not run the whole build as root.

### Option B — install the APK directly

1. Copy `artifacts/episode.apk` to the phone, for example to Downloads over USB file transfer.
2. Open it using Samsung **My Files**.
3. If prompted, allow **Install unknown apps** for the file manager you are using, then confirm installation.
4. On some One UI versions, **Auto Blocker** under Security and privacy can block sideloading. If it prevents an installation you trust, temporarily adjust it, install, and restore your preferred security settings afterward. Names and policies vary by One UI version; managed phones may prohibit sideloading.
5. Open Episode and grant microphone access when first holding the record button. The first permission request does not start recording: after granting it, hold the button again.

Android 13+ notification permission is declared but not currently requested in the UI. If desired, allow notifications in Android's app settings so the foreground work notification is visible in the notification drawer. Foreground service visibility otherwise follows Android's system UI rules.

For long background exports, check Settings → Apps → Episode → Battery and consider **Unrestricted** if Samsung power management interrupts work. Force-stop and device power-off still stop processing; queued/interrupted jobs are recovered when the app is opened again, not automatically on boot.

## Operation

All application text is English.

- **EPISODES:** hold the red button to capture mono microphone audio; release to finish. A live row shows elapsed time and waveform history. Finished rows show a compact waveform, play/pause and delete with confirmation.
- **Reorder:** long-press the non-button area of an episode row and drag. Neighboring rows move; holding near a list edge scrolls it. Accessibility actions provide Move up / Move down.
- **MAKE:** snapshots the current order and settings, moves the episodes into a persistent processing job, clears the draft list and opens RECORDINGS. Return to EPISODES to record another batch while earlier jobs are processed sequentially.
- **RECORDINGS:** shows job progress; finished recordings support play/pause, deletion with confirmation, and Android share via a temporary read-only content URI. Long-press a failed job to inspect its error and retry it. Failed-job inputs are retained until retry succeeds or the job is explicitly deleted.
- **Menu:** RECORDINGS, SETTINGS and ABOUT.
- **SETTINGS:** OPUS bitrate 10–150 kbps (default 35); normalization 0–10 (default 0/off); overlap 0–500 ms (default 100). SAVE commits; CANCEL/back discards unsaved edits. Both return to drafts.

Recording stops when the Activity loses the foreground (for example, switching applications), even if the finger has not explicitly released. Export processing can continue in the foreground service. A Stop action is also included in the active recording notification. Paused playback is not continued when switching screens or leaving the Activity.

## Audio design and deliberate deviations

### Capture

Capture uses platform `AudioRecord`, not `MediaRecorder`, to obtain 48 kHz, mono, signed 16-bit little-endian PCM. This deliberately differs from the requested approximately 100 kbps OPUS draft format: uncompressed temporary episodes avoid an extra lossy encode/decode and allow direct sample processing without FFmpeg or bundled codecs. Disk usage is **5.76 MB/minute** (decimal), plus temporary processing files. Audio is streamed to disk, not kept entirely in RAM. An extremely brief tap that yields zero samples is discarded; nonempty sub-second captures are retained.

The source is `VOICE_RECOGNITION`; actual microphone processing and latency depend on device firmware. Sample-perfect start/stop timing and uninterrupted capture under all OS conditions are not guaranteed.

### Per-episode normalization

Normalization is adaptive gain control rather than a single whole-file peak gain. A first pass measures 10 ms peak windows. A sample pass uses the current/next window to reduce gain promptly and a smoothed recovery to raise it again. Strength 1 has an approximately 2-second recovery time constant; strength 10 approximately 50 ms. These are time constants, not a promise to reach equal loudness completely within that interval.

The target peak is approximately 0.95 full scale. Gain is capped at +24 dB to avoid unbounded amplification of silence/noise; 0 disables normalization. No noise gate, LUFS loudness measurement or compressor framework is included. The algorithm needs real speech listening tests, especially around abrupt level changes and background noise.

### Joins and final encoding

Normalized episodes are joined in list order with a linear crossfade of the configured duration. Each overlap is limited to half the duration of each adjacent episode, so short middle episodes cannot have overlapping head/tail transition regions. The outside start/end are faded too; setting overlap to 0 disables fades and overlap. Final duration is the sum of episode durations minus the actual overlap durations.

The finished mix is streamed into the Android system `MediaCodec` OPUS encoder and `MediaMuxer` Ogg output. Files are mono `.ogg` with OPUS inside. The chosen bitrate is requested from the codec; actual bitrate/container overhead and encoder behavior are device-dependent. No native encoder fallback is included. The final mixed waveform is stored as compact peak bins.

### Threading, persistence and storage

A dedicated microphone thread captures PCM. A separate single-thread executor handles export jobs; playback preparation has its own executor. No coroutines are used. A foreground service and bounded wake lock support background processing, subject to Android/Samsung limits.

An `AtomicFile` JSON manifest stores episode order, settings and jobs. Interrupted working jobs become queued on the next initialization. Job source audio is deleted only after the completed state has been committed. Recovery is designed for ordinary interruption, but crash/disk-full and power-loss scenarios still require validation.

Audio and state live under the application's internal private files directory:

```text
files/clips/<uuid>.pcm
files/recordings/<uuid>.ogg
files/state.json
files/work-<uuid>/              # temporary processing files
```

Draft playback temporarily wraps PCM in a WAV file in the app cache. No broad storage permission is requested. Sharing is through a custom read-only `ContentProvider`, restricted to recording UUID filenames and Android URI grants. It does not expose arbitrary paths. **Uninstalling or clearing app data deletes all drafts and recordings.** Share important outputs to another application or storage location first.

## Source map

```text
app/src/main/AndroidManifest.xml
app/src/main/java/org/episode/
  MainActivity.kt       screens, gestures, playback and sharing
  WorkService.kt        microphone thread and export queue executor
  Audio.kt              normalization, crossfades, WAV preview, OPUS/Ogg
  Store.kt              models, atomic persistence and recovery
  WaveView.kt           compact waveform drawing
  ShareProvider.kt      read-only recording sharing
app/src/main/res/layout/ main.xml, row.xml, settings.xml
app/src/main/res/drawable/ vector icons
app/build.gradle.kts    Android settings, R8 and resource shrinking
scripts/build.sh        console SDK setup, release build and APK reporting
gradlew                 checked-in Gradle wrapper launcher
gradle/wrapper/         wrapper JAR and pinned distribution configuration
```

Platform widgets inherit `android:style/Theme.Material.Light.NoActionBar`, a built-in Android theme, not the Material Components dependency/framework. The layouts are XML; the ABOUT text screen and dynamic list rows are wired using platform APIs. Compose was intentionally omitted to prioritize APK size and the XML requirement.

## Validation checklist before relying on this build

There are no automated tests in this delivery. In particular, verify:

1. Clean release build on both Linux distributions; `apksigner verify`; actual APK size.
2. Install and launch on S22 Ultra; safe insets on its installed One UI/Android version.
3. First permission request, denial, rapid taps, sub-second and two-minute episodes, microphone contention, screen lock and incoming calls.
4. Play/pause/delete, reordering 200 rows, edge auto-scroll, accessibility actions and persisted order after relaunch.
5. MAKE while starting another batch, multiple jobs, progress, cancellation by OS and retry after relaunch.
6. Zero and 500 ms overlap; very short adjacent episodes; no clipping/clicks; adaptive gain listening tests.
7. Decode a shared output using an independent tool. For example on Linux:

   ```bash
   sudo apt-get install -y ffmpeg
   ffprobe -v error -show_entries stream=codec_name,sample_rate,channels \
       -show_entries format=format_name,duration -of json exported-recording.ogg
   ```

   Expect OPUS, one channel and an Ogg container. Check audible boundary behavior as well as metadata.
8. Telegram/other target-app sharing, receiving-app file access, deletion confirmation and no access to unrelated files.
9. Low disk space, process death, damaged state, Samsung battery restrictions and Android foreground-service time limits.

This source is an implementation starting point, not a claim of completed device qualification.
