# Calliope 0.3 — CPU tuning and experimental Android acceleration

Install **Calliope-Local-Voice-0.3.apk over 0.2**. Do not uninstall first. Signing identity and app package are unchanged; existing voice profiles and preferred-engine selection should carry over.

Open Calliope and tap **Optimize for this phone**. Pause Play Books while the local test runs. The tuner compares available processing paths and applies its fastest validated choice. Then use **Save & listen**, followed by the same Play Books passage. No account, network connection, model download, or microphone permission is needed.

## Processing paths

- **Full precision CPU:** original Kokoro model, optimized native runtime. Starts as the default.
- **Compact CPU / INT8:** a smaller, lower-precision version of the same model, with an identical voice table. It is a candidate, not assumed to be faster. Listen after applying it; Full precision CPU is always available in Processing mode.
- **XNNPACK CPU:** offered when the runtime supports it and its operators actually execute in the test.
- **Android GPU/NPU via NNAPI:** an experimental hardware path. It requires a compatible Android driver, a successful synthesis test, and recorded NNAPI operator execution. CPU reference execution inside NNAPI is disabled; unsupported graph work can still run through ONNX Runtime's CPU kernels. The tuner will not recommend it just because a provider was requested.

**This build does not establish that the Pixel 9 has executed any speech on its GPU.** That requires the on-phone test. Android chooses between its compatible GPU/NPU drivers; this is not a direct Vulkan, OpenCL, or LiteRT GPU backend. NNAPI is deprecated on newer Android versions and some devices expose no usable accelerator through it. That outcome is reported, with CPU operation retained.

## CPU and responsiveness changes

- Rebuilt the native engine with accelerator registration enabled; the previous binary compiled out the Android NNAPI path.
- Disabled idle intra-op and inter-op worker spinning, so idle CPU workers sleep instead of busy-waiting.
- One inter-op thread and sequential graph scheduling limit competing worker pools; XNNPACK receives its own bounded thread allocation.
- CPU workers run at a slightly lower scheduling priority than default UI work. Android retains control of scheduling; no cores are reserved for this app.
- CPU thread count drops from four to two for battery saver, moderate thermal pressure, a short cooldown, or accelerator-mode CPU fallback. The change applies at request boundaries.
- Pipeline delivery, bounded text segments, quiet-onset preservation, and adaptive startup padding from 0.2 are retained.

## Driver failure containment and diagnostics

Native model execution now lives in a private process belonging to the same app. Audio crosses a bounded OS pipe, not large Binder messages. A failed experimental route is quarantined and switches back to full precision CPU. Before any speech has been delivered, the current request can be retried once on CPU; after delivery starts it fails without repeating already spoken words. The main Android TTS service survives a native worker crash, although a request may still be interrupted.

The tuner has a timeout. Leaving the settings screen during a running test cancels it and returns to CPU. A model or driver failure does not count as a successful acceleration result.

**Show compute status** displays providers, driver candidates, benchmark results and recent speech timings. **Export compute diagnostics** writes these to a location you choose. It excludes the text of your book and your pronunciation dictionary. It records device model/API, selected mode, benchmark operator counts, request-to-first-audio delivery time, and neural generation time. Per-request GPU assignment is not continuously traced; operator verification comes from the tuner.

Both models are bundled. The APK is about 444 MiB; allow roughly 1.5 GB free for installation and working model copies. Android 10+ / ARM64 is required.

## Checks performed here

Seventeen tests pass, including actual native synthesis with both models, profiling output, audio framing, truncated-stream detection, waveform validation, pipelined delivery and cancellation. APK signing, model hashes and 16 KB native/ZIP alignment are verified. GPU/NPU execution and the new inter-process Android service still require testing on the phone. Linux host timings are included in the source archive and are not Pixel 9 performance claims.

References:
- https://onnxruntime.ai/docs/execution-providers/NNAPI-ExecutionProvider.html
- https://developer.android.com/ndk/guides/neuralnetworks/migration-guide
