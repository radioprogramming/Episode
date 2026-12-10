# Changes

## 1.3

- Unified waveform and non-button row gestures: a stationary platform long-press starts episode reorder even from the middle of its waveform.
- Significant horizontal movement locks scrubbing for the rest of that touch; subsequent pauses do not accidentally become reorder. Early vertical movement returns the gesture to list scrolling.
- A stationary hold does not first seek: episode taps commit on release, horizontal scrubs commit as soon as the gesture is recognized.
- Replaced the unconstrained native drag shadow with an in-app floating row whose X is fixed and only Y follows the finger; retained animated gap insertion and edge auto-scroll.
- Seeking preserves the transport state. Paused/idle seeking changes the cursor without starting audio; seek completion checks the current Play/Pause intent before starting anything.
- Cursor positions are retained per file during the Activity session and included in saved-instance state. Play starts at the selected cursor.
- Added stationary/scrub/scroll gesture-arbitration unit tests.

## 1.2

- All finished episode and recording waveforms now support tap-to-seek and continuous horizontal drag-to-seek.
- Seeking always plays/resumes the selected file. Existing playback is not deliberately paused during seeks.
- Seek requests are coalesced: only one native asynchronous seek is active, and the newest pending finger position replaces older pending positions.
- A seek requested while preparing a file is retained and applied after preparation; dragging does not recreate the player or WAV preview.
- Waveform gestures take precedence over scrolling and row reordering. Use the non-waveform row area to scroll/long-press for reorder.
- Playback position is indicated directly on the waveform; keyboard and accessibility progress actions are supported.
- Retained completed playback can seek without preparing the file again.
- Removed the HOLD TO RECORD label below the record control. Record and CLEAR controls now both have a layout height of 52 dp.
- Added host-side seek queue, clamping and time-mapping tests.

## 1.1

- Added PROJECT to the main menu, with Title, Author, cover preview, SAVE and CANCEL.
- Project attributes persist across MAKE calls and application restarts.
- Each MAKE snapshots its attributes and immutable cover filename; later edits do not affect queued exports.
- Added document/gallery selection and full-resolution external-camera capture via a narrowly scoped content provider. No storage or camera runtime permission is needed by this app.
- Added a separate crop Activity with movable corner handles, free aspect ratio and rectangle dragging.
- Crop selections map back through EXIF rotation/mirroring to original source coordinates. A sampled preview is never used as export source.
- Original-resolution region decoding, followed by antialiased separable Lanczos-3 reduction to at most 800 pixels on the longest side. Smaller crops are not enlarged; JPEG quality is 94.
- Added TITLE, ARTIST and front-cover METADATA_BLOCK_PICTURE Opus comments. The Ogg rewriter preserves encoded audio packets and granule positions, updates page sequences and recalculates CRCs.
- Added CLEAR to the left of the record control, with CLEAR / cancel confirmation. It affects drafts only and is disabled during capture/dragging.
- Kept the Intent share-chain compilation fix from the previous delivery.
- Added host-side Ogg metadata tests (test dependencies are not packaged in the APK).

## 1.0

Initial Kotlin/platform-Activity/XML source delivery.
