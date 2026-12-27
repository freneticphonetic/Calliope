# Local Voice 1.0

## Compared with 0.5

- Ported StoryShelf 0.5.5's incremental Kokoro MediaPipe path, with exactly pinned
  model and runtime. It is selected once on upgrade; an unsuccessful request can
  fall back to the original Kokoro CPU model before any speech is delivered.
- The existing 28 English speaker identities and profile formats remain stable.
  Selecting a named Kokoro voice switches to that voice's streaming backend.
- Replaced the long settings form with a main voice/speed/pitch card, persistent
  Save & listen / Stop / Save actions, and expandable detailed controls. Added
  searchable voice selection and restoration of unsaved edits and pending exports.
- Preserved quiet streamed frames and interpolation phase across native chunks.
  CPU generation retains its existing onset protection and phrase-based delivery.
- Corrected Android callback completion for errors, rejected output and cancellation.
- Staged model installation verifies all pinned asset hashes before publishing;
  interrupted publication can recover the previous directory.
- Kept inference ownership in the separate compute process, bounded lookahead,
  progressive PCM delivery, CPU fallback, diagnostics and optional Matcha experiments.
- Replaced naive sentence splitting with full-text sentence boundaries, title and
  dialogue-attribution handling. Streaming uses StoryShelf's 72-character opening;
  CPU fast start keeps its 32-character opening.
- Fixed dependency restoration to extract the large bzip2 model in one streaming
  pass, and reuse assets already verified against the lockfile.

Android controls downstream playback. This engine cannot adopt StoryShelf's exact
AudioTrack playback-head feedback or override caller-imposed text-request delays.
GPU is requested, not verified hardware execution. Instant playback and specific
Pixel latency figures require measurements on the phone.

The original package and signing identity are retained for the delivered APK.
See README.md for private-key reuse in developer rebuilds, and VALIDATION.md for
actual verification rather than historical results.
