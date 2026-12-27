# Calliope 0.4 — a new model for the Pixel TPU test

This update introduces Matcha-TTS with a HiFi-GAN vocoder, using fixed-shape LiteRT graphs. The original Kokoro ONNX export was rejected by the Pixel 9 Tensor driver's supported graph path; that does not establish that Kokoro as a model family is inherently CPU-only. The new runtime/model route is designed to give the driver a different, more suitable graph to try.

Install the APK over 0.3. Pause reading, open Calliope and tap **Test Pixel TPU voice**. Successful actual delegation and valid same-model CPU comparisons activate the new LJ voice. On failure, the original Kokoro CPU voice is selected. Export diagnostics once the test finishes, then after a Play Books passage. No on-phone success or latency reduction is claimed before that evidence.

Only the vocoder targets google-edgetpu. Encoder, decoder and phonemization remain on CPU. The diagnostic export includes real delegated partition/operator counts, CPU comparisons, measured timings and the chosen backend. The dedicated test selects a successful TPU candidate even if slower; the general optimizer selects by measured speed. The new model is single-speaker English. Existing original voice choices and custom controls remain available. Explicit caller requests for original numbered voices use Kokoro CPU and are identified in diagnostics.

The tuner now retains and warms the chosen model rather than immediately unloading it. Models remain local and no Internet permission was added. Previous onset protection and pipeline improvements remain. A new voice sample accompanies the build; it is generated on the host CPU and is not a Pixel/TPU performance demonstration.

Verification: 23 passing JVM tests, native delegate forwarding/count/failure tests, real Matcha CPU synthesis on LiteRT 1.4.0 and 2.3.0, Android build and lint, original and new model hashes, unchanged signing certificate, ARM64 native library and APK 16 KB alignment. The source ZIP contains model restoration and native rebuild scripts.
