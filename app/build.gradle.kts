import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
}

// The Gemini key lives in keys.properties, which .gitignore keeps out of the
// repository. It is baked into the APK so translation works on first launch;
// Settings can still replace it.
val localKeys = Properties().apply {
    val file = rootProject.file("keys.properties")
    if (file.exists()) file.inputStream().use { load(it) }
}

val appVersion = "1.553"

// One number to edit: the version drives the code too, so a release cannot be
// cut with a stale versionCode. 1.0 -> 10000, 1.2.3 -> 10203.
val versionCodeOf = appVersion.split('.').let { parts ->
    val major = parts.getOrNull(0)?.toIntOrNull() ?: 0
    val minor = parts.getOrNull(1)?.toIntOrNull() ?: 0
    val patch = parts.getOrNull(2)?.toIntOrNull() ?: 0
    major * 10_000 + minor * 100 + patch
}

// Release signing. The keystore and its passwords live in keys.properties,
// which .gitignore keeps out of the repository, and the file itself is kept
// outside it â€” losing that key means the next release signs as a different app.
val releaseStore = localKeys.getProperty("release.storeFile")?.let { rootProject.file(it) }
val releaseAlias = localKeys.getProperty("release.keyAlias")
val releaseStorePassword = localKeys.getProperty("release.storePassword")
val releaseKeyPassword = localKeys.getProperty("release.keyPassword")
val releaseReady = releaseStore != null && releaseStore.exists() &&
    !releaseAlias.isNullOrBlank() && !releaseStorePassword.isNullOrBlank() && !releaseKeyPassword.isNullOrBlank()

android {
    namespace = "lemon.mtl"
    compileSdk = 36

    // A baked key is for a private build on a developer's machine. The release
    // build never carries one, even if keys.properties has it; this is declared
    // outside defaultConfig because buildTypes below uses it.
    val bakedKey = if (project.hasProperty("noGeminiKey")) {
        ""
    } else {
        localKeys.getProperty("gemini.api.key", "")
    }.replace("\"", "\\\"")
    val defaultGeminiModel = localKeys.getProperty("gemini.model", "gemini-3.5-flash-lite")

    defaultConfig {
        applicationId = "lemon.mtl"
        minSdk = 26
        targetSdk = 36
        versionCode = versionCodeOf
        versionName = appVersion
        vectorDrawables { useSupportLibrary = true }
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        // The app is built for 64-bit phones and emulators only; shipping the
        // 32-bit copies of LiteRT and ONNX Runtime adds ~100 MB to the APK.
        ndk {
            abiFilters += listOf("arm64-v8a", "x86_64")
        }

        buildConfigField("String", "GEMINI_MODEL", "\"$defaultGeminiModel\"")
        // Empty in a normal build: the model index carries the Hugging Face
        // address. A test build can point it elsewhere with -PmodelBaseUrl=...
        val modelBaseUrl = (project.findProperty("modelBaseUrl") as String?) ?: ""
        buildConfigField("String", "MODEL_BASE_URL", "\"$modelBaseUrl\"")
    }

    signingConfigs {
        if (releaseReady) {
            create("release") {
                storeFile = releaseStore
                storePassword = releaseStorePassword
                keyAlias = releaseAlias
                keyPassword = releaseKeyPassword
            }
        }
    }

    buildTypes {
        debug {
            // A baked key is for a private build on a developer's machine. The
            // release build never carries one, even if keys.properties has it:
            // -PnoGeminiKey is still honoured for debug builds, but a forgotten
            // flag cannot publish the credential.
            buildConfigField("String", "GEMINI_API_KEY", "\"$bakedKey\"")
        }
        release {
            buildConfigField("String", "GEMINI_API_KEY", "\"\"")
            isMinifyEnabled = false
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // Without this the APK is unsigned and no device installs it.
            signingConfig = signingConfigs.findByName("release")
        }
    }

    testOptions {
        // A pure-logic test can reach a `PipelineLog.line` call, and android.util.Log
        // throws "not mocked" on the JVM without this. Returning defaults is
        // harmless: no test asserts on a log line.
        unitTests {
            isReturnDefaultValues = true
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    androidResources {
        // The models are memory-mapped straight out of the APK, so they must stay
        // uncompressed; bundling them deflated would force a ~900 MB copy into
        // filesDir before the first inference. The ONNX file is copied out once
        // (ORT loads from a path), so it stays uncompressed too and the copy is
        // a plain read instead of a decompression.
        noCompress += listOf("tflite", "onnx", "otf", "ttf")
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

androidComponents {
    onVariants { variant ->
        variant.outputs.forEach { output ->
            (output as? com.android.build.api.variant.impl.VariantOutputImpl)
                ?.outputFileName?.set("LemonMTL_v$appVersion.apk")
        }
    }
}

// A release nobody can install is worse than a failed build: stop before an
// unsigned APK is written.
tasks.configureEach {
    if (name == "assembleRelease" || name == "bundleRelease" || name == "packageRelease") {
        doFirst {
            if (!releaseReady) {
                throw GradleException(
                    "Release signing is not configured. Add release.storeFile, release.keyAlias, " +
                        "release.storePassword and release.keyPassword to keys.properties " +
                        "(see AGENTS.md, \"Release signing\").",
                )
            }
        }
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2025.09.01")
    implementation(composeBom)

    implementation("androidx.activity:activity-compose:1.11.0")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.9.4")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.9.4")
    implementation("androidx.documentfile:documentfile:1.1.0")
    implementation("com.google.ai.edge.litert:litert:1.4.2")
    // LaMa runs through ONNX Runtime: the export is a 512x512 ONNX graph, and
    // 1.20 is the first version that accepts its IR v10.
    implementation("com.microsoft.onnxruntime:onnxruntime-android:1.32.0")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.9.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")

    debugImplementation("androidx.compose.ui:ui-tooling")
    testImplementation("junit:junit:4.13.2")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("androidx.test:runner:1.6.2")
}
