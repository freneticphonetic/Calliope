plugins { id("com.android.application"); id("org.jetbrains.kotlin.android") }
android {
    namespace = "dev.alex.calliope"
    compileSdk = 35
    defaultConfig {
        applicationId = "dev.alex.calliope"
        minSdk = 29
        targetSdk = 35
        versionCode = 7
        versionName = "1.0.0"
        ndk { abiFilters += "arm64-v8a" }
        testInstrumentationRunner = "dev.alex.calliope.DelegateLifecycleTest"
    }
    testOptions { unitTests.isIncludeAndroidResources = true }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
    androidResources { noCompress += listOf("bin") }
    packaging { jniLibs { useLegacyPackaging = false; excludes += setOf("**/libonnxruntime4j_jni.so", "**/.*") } }
    signingConfigs { getByName("debug") {
        val retainedKey = providers.environmentVariable("CALLIOPE_KEYSTORE").orNull?.let { file(it) }
            ?: rootProject.file("signing/calliope-development.keystore")
        if (retainedKey.isFile) { storeFile = retainedKey; storePassword = "android"; keyAlias = "androiddebugkey"; keyPassword = "android" }
    } }
}
dependencies { implementation("com.google.mediapipe:tasks-audio:1.2.3"); implementation("com.google.ai.edge.litert:litert:1.4.1"); implementation(files("libs/calliope-sherpa-1.12.14.aar")); testImplementation("junit:junit:4.13.2"); testImplementation("org.robolectric:robolectric:4.18") }

// Optional native Linux integration/latency check; omitted from normal builds.
tasks.withType<org.gradle.api.tasks.testing.Test>().configureEach {
    maxHeapSize = "1536m"
    // Test-only downloads use the build JVM's authorized network configuration.
    listOf("http.proxyHost", "http.proxyPort", "https.proxyHost", "https.proxyPort", "javax.net.ssl.trustStore").forEach { key ->
        System.getProperty(key)?.let { systemProperty(key, it) }
    }
    systemProperty("robolectric.dependency.repo.url", "https://repo.maven.apache.org/maven2")
    jvmArgs("--add-opens=java.base/java.lang=ALL-UNNAMED", "--add-opens=java.base/java.util=ALL-UNNAMED",
        "--add-opens=java.base/java.io=ALL-UNNAMED", "--add-opens=java.base/java.net=ALL-UNNAMED",
        "--add-opens=java.base/java.security=ALL-UNNAMED", "--add-opens=java.base/java.text=ALL-UNNAMED",
        "--add-opens=java.base/jdk.internal.access=ALL-UNNAMED", "--add-opens=java.desktop/java.awt.font=ALL-UNNAMED",
        "--add-opens=jdk.compiler/com.sun.tools.javac.api=ALL-UNNAMED")

    if (project.hasProperty("hostNativeDir")) {
        systemProperty("java.library.path", project.property("hostNativeDir").toString())
        systemProperty("calliope.hostAssets", rootProject.file("app/src/main/assets/voice").absolutePath)
        systemProperty("calliope.benchmarkOutput", rootProject.file("HOST-BENCHMARK.json").absolutePath)
        systemProperty("calliope.cpuBenchmarkOutput", rootProject.file("CPU-BENCHMARK.json").absolutePath)
        systemProperty("calliope.customNative", project.findProperty("customNative")?.toString() ?: "false")
    }
}

// Optional external intermediates directory for managed/synchronized workspaces.
providers.environmentVariable("CALLIOPE_BUILD_ROOT").orNull?.let { layout.buildDirectory.set(file(it)) }

// A compact source handoff must not silently produce an APK without its voices.
val verifyBundledModels by tasks.registering {
    doLast {
        val paths = listOf("voice/model.onnx", "voice/voices.bin", "voice/tokens.txt", "matcha/g2p_dict.txt",
            "matcha/matcha_decoder_fp16.tflite", "matcha/matcha_textenc_fp16.tflite", "matcha/matcha_vocoder_fp16.tflite",
            "matcha/dp_g2p_matcha_fp16.tflite", "streaming/kokoro_int8_gpu_fp16.litertlm")
        val absent = paths.filter { !file("src/main/assets/$it").let { f -> f.isFile && f.length() > 0 } }
        check(absent.isEmpty()) { "Bundled voices missing: $absent. Run scripts/fetch_dependencies.py and scripts/fetch_streaming.py first." }
    }
}
tasks.named("preBuild") { dependsOn(verifyBundledModels) }
