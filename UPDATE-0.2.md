# Calliope Local Voice 0.2 — faster starts and protected word beginnings

Install **Calliope-Local-Voice-0.2.apk over the existing app**. Do not uninstall first. The package ID and signing certificate are unchanged, and your preferred-engine selection and saved voice settings should carry over. No voice download or profile re-import is needed.

The upgrade preserves existing voice profiles. Old JSON profile files remain compatible.

## What changed

- **Compute ahead during playback.** A bounded queue separates neural inference from Android audio delivery. The next sentence can be generated while Android is playing/accepting the previous one.
- **Prepare the model during connection.** Model loading and a short warmup move off the active speech request when the connection has enough time. Warmup is skipped if a speech request is already waiting.
- **Faster opening segments and four CPU threads.** The first segment has a 96-character cap and prefers a sentence or clause boundary. Later segments remain bounded at 220 characters. The neural model and voice IDs are unchanged.
- **Preserve quiet speech.** Disable the runtime's energy-threshold silence shortening. It previously shortened quiet regions and could discard quiet phonemes. The new boundary adjustment removes only exact zero samples, retaining all nonzero audio, the entire initial onset, 20 ms of later zero lead-in, and 40 ms of zero tail padding where available.
- **Adaptive onset protection.** The new control defaults to an 80 ms minimum startup cushion. Existing digital-zero lead-in counts toward it, so an already-long-enough lead-in receives no additional padding. This is separate from the sentence pause setting and is applied once per Android speech request.
- **Cooperative stop.** Cancellation closes pending delivery, releases a full producer queue, and stops native generation at its sentence callback. It does not free model memory during a live JNI call.

## Checking the update

Use the same reader and passage that exposed the issue. Check whether the opening word is intact, first speech starts sooner, and sentence/block transitions improve. Leave your extra sentence pause at zero for that comparison. If an audio output still misses the opening sound, try onset protection at 120–160 ms, then Save as default voice.

An app can impose its own delays between submitted text blocks. The engine can prepare a request only after receiving its text. This update removes avoidable engine-side serialization; it does not claim control over caller-imposed pauses.

## Verification

The build includes deterministic tests for compute-ahead ordering, full-queue cancellation, subsequent-request isolation, failure delivery, onset padding, and preservation of quiet nonzero samples. An optional actual-JNI integration check uses Aoede and a test profile with a paced sink modeling Android's 500 ms backpressure. See HOST-BENCHMARK.json and VALIDATION.md in the source archive. Those timings are from a Linux host, not the phone.
