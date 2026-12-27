# Container Android test environment

Installed during the 0.4.1 repair:

- Android CLI 1.1.16717390, official Linux x86_64 executable.
- Android Emulator 37.2.12.0 / build 16428233.
- Android 15/API 35 Google APIs x86_64 system image, revision 9.
- Host libxkbfile1 and libxtst6 extracted locally from Ubuntu packages.
- An AVD with a 540×960 display and 2560 MB RAM. Guest ABI list includes x86_64 and arm64-v8a; native bridge is libndk_translation.so.

No /dev/kvm is exposed. Run the emulator with ANDROID_I_WANT_MY_TCG=yes and `-accel off -gpu swiftshader -no-window -no-audio -no-snapshot`. This is slow software emulation, useful for correctness checks rather than phone benchmarks. The selected system image is specifically for virtual hardware; it is not a Pixel factory firmware image.

Keep the emulator, ADB server and clients inside one persistent command session when the host isolates networking per tool invocation. The SDK and model files are not included in this source archive.

## Framework instrumentation

Build `assembleDebug assembleDebugAndroidTest`, then:

```sh
adb install -r -t app/build/outputs/apk/debug/app-debug.apk
adb install -r -t app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb shell -n am instrument -w -r dev.alex.calliope.test/dev.alex.calliope.DelegateLifecycleTest
```

The test harness checks eager delegate construction and native audit wrapping, a real CPU ADD inference, and rejection of an absent google-edgetpu device. The rejection test is intended for an emulator. It does not establish hardware acceleration.

## Headless runtime check

`HeadlessDelegateCheck` in the test APK can also run under Android app_process, without waiting for ActivityManager. Use `python3 scripts/make_headless_classpath.py app-debug.apk runtime-code.jar` to extract unchanged production DEX without the large voice assets. Put that JAR, the test APK and app/src/androidTest/assets/add.tflite in a guest directory. The original full app APK also works as the classpath. Put the matching LiteRT x86_64 JNI library and a test-only x86_64 build of native/tpu-audit.cc in a libs subdirectory. The bridge compilation uses the same headers and flags as scripts/build_tpu_audit.py, with x86_64-linux-android29-clang++ instead of the ARM64 compiler. Do not substitute that library into the ARM64 phone build.

```sh
CLASSPATH=/data/local/tmp/calliope-check/runtime-code.jar:/data/local/tmp/calliope-check/tests.apk \
app_process -Djava.library.path=/data/local/tmp/calliope-check/libs /system/bin \
dev.alex.calliope.HeadlessDelegateCheck /data/local/tmp/calliope-check/add.tflite
```

This executes the production TpuGraph class from the app APK, using Android JNI on x86_64. It does not exercise ARM64 translation or Pixel hardware.

## Visual inspection and remote devices

Android CLI supports layout inspection and screenshot capture; ADB supports shell input. A browser frontend is optional. Google's public android-emulator-container-scripts repository provides a WebRTC frontend, but no browser streaming frontend was installed in this run.

Android CLI remote-device access was checked and reported not signed in. Remote Pixel reservation requires an authorized Google account and Firebase project; no reservation was made.
