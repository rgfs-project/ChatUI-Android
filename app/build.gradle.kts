import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
    alias(libs.plugins.room)
}

room {
    schemaDirectory("$projectDir/schemas")
}

android {
    namespace = "com.rgfs.chatui"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }

    defaultConfig {
        applicationId = "com.rgfs.chatui"
        minSdk = 26
        targetSdk = 36
        versionCode = 2
        versionName = "1.1.0"
        externalNativeBuild {
            cmake {
                // llama.cpp is for phones; emulators (x86_64) run LiteRT-LM only.
                abiFilters("arm64-v8a")
                // Always optimized: a debug build of llama.cpp is too slow to chat with.
                arguments += "-DCMAKE_BUILD_TYPE=Release"
                // A local llama.cpp checkout saves cloning it (set llama.dir in local.properties).
                localProperty("llama.dir")?.let { arguments += "-DLLAMA_SOURCE_DIR=$it" }
            }
        }
    }
    ndkVersion = "30.0.16248370"
    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
            version = "4.1.2"
        }
    }

    signingConfigs {
        // A release key from the environment (CI secrets) or local.properties; see README.
        val store = System.getenv("RELEASE_STORE_FILE") ?: localProperty("release.storeFile")
        if (store != null) {
            create("release") {
                storeFile = file(store)
                storePassword = System.getenv("RELEASE_STORE_PASSWORD") ?: localProperty("release.storePassword")
                keyAlias = System.getenv("RELEASE_KEY_ALIAS") ?: localProperty("release.keyAlias")
                keyPassword = System.getenv("RELEASE_KEY_PASSWORD") ?: localProperty("release.keyPassword")
            }
        }
    }

    // One APK per processor: phones get arm64 only, which halves the download. LiteRT-LM ships
    // only these two; libkiwix's 32-bit builds would only add size.
    splits {
        abi {
            isEnable = true
            reset()
            include("arm64-v8a", "x86_64")
            isUniversalApk = false
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // Without a release key the APK is signed with the debug key, so it still installs.
            signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures { compose = true }
    testOptions {
        unitTests {
            isIncludeAndroidResources = true
            all {
                // Roborazzi writes screenshots to app/build/outputs/roborazzi when recording.
                it.systemProperty("roborazzi.test.record", "true")
                // LlamaHostTest: a desktop build of the llama.cpp bridge and a small GGUF model.
                System.getenv("LLAMA_HOST_LIB")?.let { dir -> it.systemProperty("java.library.path", dir) }
                System.getenv("LLAMA_TEST_MODEL")?.let { model -> it.environment("LLAMA_TEST_MODEL", model) }
                System.getenv("LLAMA_EVAL_MODEL")?.let { model -> it.environment("LLAMA_EVAL_MODEL", model) }
            }
        }
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.ui.tooling.preview)
    implementation(libs.compose.material3)
    implementation(libs.material3.adaptive)
    implementation(libs.navigation.compose)
    implementation(libs.datastore.preferences)
    // On-device inference (LiteRT-LM): GPU with CPU fallback, streaming, thinking channels.
    implementation(libs.litertlm.android)
    // Offline libraries: ZIM files (Wikipedia and others) with full-text search.
    implementation(libs.libkiwix)
    implementation(libs.material.kolor)
    // Claude (online add-on): the official Anthropic SDK.
    implementation(libs.anthropic.java)
    implementation(libs.room.runtime)
    implementation(libs.room.ktx)
    ksp(libs.room.compiler)
    debugImplementation(libs.compose.ui.tooling)
    debugImplementation(libs.compose.ui.test.manifest)

    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.roborazzi)
    testImplementation(libs.roborazzi.compose)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.androidx.test.ext.junit)
    testImplementation(libs.coroutines.test)
    testImplementation(platform(libs.compose.bom))
    testImplementation(libs.compose.ui.test.junit4)
}

/** A value from the untracked local.properties, or null. */
fun localProperty(key: String): String? {
    val file = rootProject.file("local.properties")
    if (!file.exists()) return null
    return Properties().apply { file.inputStream().use { load(it) } }.getProperty(key)
}
