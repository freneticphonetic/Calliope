# Local Voice 1.0 validation

Verified on 26 December 2026. These results refer to the delivered version 1.0.0
(versionCode 7), not the historical 0.5 reports.

## Build and automated checks

- Full Android build succeeded: `assembleDebug testDebugUnitTest lintDebug assembleDebugAndroidTest`.
  Toolchain: OpenJDK 21.0.2, Gradle 8.11.1, Android SDK 35 / Build Tools 35.0.0.
- 57 JVM test cases: **54 passed, 0 failed, 3 skipped**. The three optional native
  benchmark tests require a separately configured Linux native runtime; no results
  are claimed for those benchmarks. The 43 independent host regressions also pass
  (they are included in the JVM total, not 43 additional tests).
- Four Android API 35 Robolectric UI tests passed: everyday controls and expansion,
  unsaved pronunciation across recreation, phone-layout rendering, and filtering
  the voice list to Lewis and saving the correct speaker index.
- Lint: **0 errors, 36 warnings**. Warnings cover synchronous preference persistence,
  pinned dependency age, ARM64-only ChromeOS support, intentionally exported system
  TTS service, backup-rule declarations, and English strings/localization.
  The compute service is private. The TTS service must be bindable by Android TTS clients.
- The Android instrumentation test APK compiles. It was not run on a device.

## Delivered APK

- Package `dev.alex.calliope`, Android 10+ (API 29), target API 35, ARM64.
- Size: 695,919,343 bytes. SHA-256:
  `fb3f29262afcfcf8e15d718c3a18a9030e61fdbbc490154fff34940df0c82792`.
- APK Signature Scheme v2 verifies. Signing certificate SHA-256:
  `494e52fefa6c1599b659f78ffce51a27ede975dc9017053c750dd4759464b7b6`.
  The retained signing key is identical to the original 0.5 archive's key, so this
  APK retains its update identity. This is a signed personal development/debug APK.
- `zipalign -c -P 16 4` passed. All six packaged ARM64 ELF libraries have LOAD
  segment alignment of at least 16 KiB.
- All **386 bundled model/data files** match their pinned SHA-256 lockfile entries.
  The streaming bundle and MediaPipe AAR match StoryShelf 0.5.5's pinned references.
- The finished APK permission dump has **no requested permissions**, including no
  INTERNET or ACCESS_NETWORK_STATE. Transitive upload-scheduler components were removed.

## What requires the phone

No Android device was attached. Actual neural inference, native GPU delegation,
voice quality/identity, end-to-end startup latency, thermal stability, long reading,
Android queue flush/cancellation behavior and physical upgrade installation still
need a Pixel/other supported ARM64 device. GPU execution is requested; this is not
proof of hardware execution. No measured instant-playback claim is made.

First launch stages and verifies local models. Warmed speech and first installation
are different measurements. The installed APK and extracted model copies require
substantial storage. UI screenshots are Robolectric renders, not device captures.

## Scope

These results describe the original delivered APK before public-source sanitization. Raw private build logs and screenshots are excluded. The sanitized source has not been rebuilt.
