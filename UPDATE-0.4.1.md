# Calliope 0.4.1 — NNAPI initialization repair

The Pixel 9 export from 0.4 reported: “Should not access delegate before interpreter has been constructed.” This was a Calliope integration bug, before a model compatibility result could be obtained. LiteRT's public NnApiDelegate creates its native implementation lazily when an Interpreter recognizes that class. Our audit wrapper hid its type and requested its handle too early.

0.4.1 uses the pinned LiteRT 1.4.1 eager NnApiDelegateImpl before wrapping its native delegate. The named google-edgetpu target, no-reference-CPU policy, real partition/operator audit and same-model audio checks are retained. There is no model change in this patch.

Install over 0.4, pause book playback, open Calliope and run **Test Pixel TPU voice** again. Export compute diagnostics afterward. The new run can now attempt the driver path; actual Pixel compatibility remains determined by that run.

The completed 0.4 dedicated test measured Matcha CPU at 17,375.5 ms mean first audio / RTF 5.1273 and correctly selected original Kokoro CPU. The other export captured an optimizer still running; it is an intermediate snapshot. Last speech from Kokoro took 2,475 ms to its first computed audio and 2,490 ms to first delivered audio. No acceleration success is reported in those exports.

The Android CLI, Android Emulator 37.2.12 and Android 15/API 35 Google APIs x86_64 image were installed in the development container. This image supports ARM64 translation, allowing the existing ARM64 APK to be exercised. KVM is unavailable, so this emulator uses software CPU emulation; its timings are unsuitable for Pixel performance comparisons. Pixel factory firmware images are for physical device hardware; the emulator uses a purpose-built virtual device image.

Remote Pixel testing is available through Android CLI but requires Google account/Firebase project access; the current CLI is not signed in. No remote device reservation was made.

Build, unit, lint, native audit and packaged-file validation evidence is included in the source ZIP. Android lifecycle test code and its tiny ADD model are included under app/src/androidTest.

Three headless Android runtime checks passed, including the corrected delegate handle lifecycle and real CPU inference. Full app installation/UI testing was blocked by incomplete software-emulator framework startup and its package installer error. The emulator was stopped afterward. ANDROID-HEADLESS-TEST.txt records the completed checks; EMULATOR-SETUP.md records the tooling and reproduction path.
