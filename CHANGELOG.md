# Changes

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
