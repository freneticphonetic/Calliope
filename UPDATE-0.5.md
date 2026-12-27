# Calliope 0.5 — CPU reading flow

Install Calliope-Local-Voice-0.5.apk over 0.4.1. The update selects the original Kokoro CPU voice once and enables **Fast start and adaptive phrasing**. Your speaker, rate, pitch, volume, pronunciation dictionary, onset protection and profiles remain available. Accelerator source, models and native libraries remain compiled and bundled; no new hardware optimization was added.

This release combines a shorter opening inference, adaptive later phrase sizes, progressive raw PCM delivery and bounded lookahead. The opening targets 32 characters at word boundaries; later work uses measured inference cost and audio already ahead. The service queue budgets about eight seconds of audio instead of two events, so smaller packets keep useful pre-generation. Android output setup begins early on CPU, and codec warmup happens during preparation with discarded audio.

The first PCM packet contains approximately 5 ms of audio; subsequent packets contain 20 ms. Packet duration is separate from computation latency. Fast mode removes excess exact-zero opening padding, retains nonzero quiet speech, and preserves the configured startup cushion. An explicit leading-silence hint prevents small packets from accidentally doubling that cushion. PCM encoding remains byte-identical for a given waveform range, pitch and gain.

## Measured host comparison

Original Kokoro voice, speaker 3; rate/pitch/gain 1; no extra sentence pause. Linux x86_64 CPU, warmed model/codecs and a simulated Android sink with 500 ms backpressure. These are host results, not Pixel measurements or maximum latency guarantees.

| Measurement | Previous pipeline | 0.5 fast flow |
|---|---:|---:|
| First waveform ready | 1507.6 ms | 742.4 ms |
| First PCM queued | 1538.7 ms | 746.4 ms |
| First waveform handling | 30.63 ms | 3.99 ms |
| Simulated starvation over 20 ms | 0.0 ms | 0.0 ms |

The short passage has the same words and original voice/model. Its audio durations were 8.825 s and 9.550 s: splitting text into shorter inference phrases can alter cadence. Paired WAV files are provided for listening; they do not include the wall-clock synthesis wait. Switch off **Fast start and adaptive phrasing**, then save, to restore the previous text boundaries and first-silence treatment while keeping progressive delivery.

The model itself still generates a complete phrase before exposing its waveform. True model-internal incremental generation is not implemented by this patch. The single-digit result above is post-generation handling in this host test; total fresh-speech startup was about 0.75 seconds.

## On-phone check

Use **Save & listen**, then replay the same Play Books passage and export compute diagnostics. No tuning step is required for the new flow. **Measure CPU model** measures whole test sentences as a separate baseline. New live-reading fields distinguish model acquisition, initial phrase size, waveform-to-pipe time, Android accepting PCM, conversion work and pipe/backpressure time. They do not report acoustic arrival at your ear. No book text is exported.

Validation: 40 passing JVM tests, including real host JNI synthesis and paced playback comparisons; Android APK/test-APK compilation and lint; unchanged model/data hashes and signing certificate; ARM64 native payload and 16 KB alignment checks. Physical Pixel playback and long-run thermal/battery behavior need the on-phone check. Earlier Android headless evidence pertains to 0.4.1's unchanged delegate implementation.
