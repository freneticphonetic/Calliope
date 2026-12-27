<p align="center">
  <img src="docs/calliope-banner.svg" alt="Calliope · Local Voice — Offline system speech for Android" width="960">
</p>

<p align="center">
  <img alt="Version 1.0.0" src="https://img.shields.io/badge/version-1.0.0-7951a8">
  <img alt="Android 10+" src="https://img.shields.io/badge/Android-10%2B-7951a8">
  <img alt="ARM64" src="https://img.shields.io/badge/architecture-ARM64-7951a8">
  <img alt="Offline inference" src="https://img.shields.io/badge/inference-offline-7951a8">
</p>

**A local voice for your Android device.** Calliope is a native system text-to-speech engine with on-device neural speech synthesis, configurable voices and no network permission required by the packaged app.

[Getting started](#getting-started) · [Speech engines](#speech-engines) · [Building](#building) · [Validation](VALIDATION.md)

## At a glance

| | |
| --- | --- |
| Speech | Incremental Kokoro, with CPU fallback |
| Voices | 28 original English voice IDs |
| Integration | Android system TTS API |
| Controls | Rate, pitch, pronunciation, phrasing and profiles |
| Package | `dev.alex.calliope` |
| Platform | Android 10+ · ARM64 |

## Getting started

1. Install a compatible Calliope APK and open the app.
2. Choose a voice, adjust speed and pitch, then select **Save & listen**.
3. Open **Android integration** and select **Calliope · Local Voice** in Android's speech settings.

Applications using Android's TTS API can now use Calliope without opening its settings interface.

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
longer than warmed speech. The packaged APK includes its model files and needs no network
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

Private signing keystores are not distributed with this repository. Developers with an existing signing identity may configure `CALLIOPE_KEYSTORE`; otherwise Gradle uses its local debug identity. Updates to an installed APK require a matching signing certificate.

See [VALIDATION.md](VALIDATION.md) for checks actually completed for this build and outstanding
phone checks.


---

<p align="center"><sub>Calliope · Local Voice &nbsp; / &nbsp; Frenetic Research</sub></p>
