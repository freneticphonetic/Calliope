# Calliope · Local Voice 1.0

Offline Android system text-to-speech on Android. Install the APK, open Calliope,
choose a voice, then **Save & listen**. In **Android integration**, open Android's
speech settings and select **Calliope · Local Voice** as the preferred engine.
Applications that use Android's TTS API can then use it without opening this UI.

## Everyday controls

The first card contains a searchable voice selector, speaking speed and pitch.
Save & listen, Stop and Save settings remain at the bottom. Changes are applied
when saved; Save & listen also saves. Choosing a Kokoro voice selects the streaming
backend. Rate and pitch supplied by a calling application multiply your settings.

Expand the remaining cards for fine tuning (volume, extra sentence pauses,
first-word cushion, adaptive phrasing), pronunciation, custom preview text, named
profiles, import/export, Android engine selection, performance diagnostics and
licenses. Draft settings and export contents survive Activity recreation. Named
profiles and the 0.5 JSON format remain compatible.

## Speech engines

The default is the **incremental Kokoro path from StoryShelf 0.5.5**, using
MediaPipe Tasks Audio 1.2.3 and the exact pinned INT8/FP16 Kokoro bundle.
GPU execution is requested; this does not establish which operators a phone's
GPU executes. The original sherpa-onnx 1.12.14 Kokoro CPU engine remains a fallback.
The 28 original English voice IDs retain their ordering. Pocket TTS is not included.
The old Matcha CPU and audited Pixel TPU experiment remain under Performance.
Matcha has a different LJ voice; it does not honor the Kokoro speaker selector.

One compute process owns native models and serializes inference. Streaming PCM
travels through a bounded pipe and twelve-second delivery queue, and only the
Android synthesis thread calls SynthesisCallback. The engine does not own Android's
AudioTrack: it cannot measure the downstream playback head or remove delays that
calling applications insert between requests. First-word padding is additive;
quiet streamed frames are preserved. Pitch resampling maintains phase across
neural chunks. The streaming planner uses a 72-character opening budget; the
phrase-based CPU fallback retains its 32-character fast opening.

Before any PCM has been delivered, a failed streaming/experimental backend can be
retried on CPU. After delivery begins, failures end the request without replaying
spoken words. Android receives completion even on failure/cancellation paths.
Model installations are staged, checksum-verified and published atomically with
recovery of a previous working directory. A first installation can take appreciably
longer than warmed speech. This build includes its model files and needs no network
permission. Android 10+ and ARM64 are required.

## Building

Use a full JDK 17 or 21, Android SDK platform 35 and Build Tools 35.0.0, and the pinned
Gradle 8.11.1 wrapper. The APK bundles its models. The compact source handoff includes the custom native
AAR and hash-pinned restoration scripts instead of duplicating model weights.
Restore model assets from the pinned sources before building:

```sh
python3 scripts/fetch_dependencies.py
python3 scripts/fetch_streaming.py
./gradlew testDebugUnitTest lintDebug assembleDebug assembleDebugAndroidTest
```

The APK delivered with this source uses the original personal development signing
identity. Private keystores are excluded from the source handoff. For matching
future updates, set `CALLIOPE_KEYSTORE` to your retained keystore from the original
0.5 private archive (standard development alias/credentials). Without that file,
Gradle uses its ordinary local debug identity, which cannot update an installation
signed with the retained identity. This affects developer rebuilds, not installation
of the APK delivered here.

See VALIDATION.md for checks actually completed for this build and outstanding
phone checks.
