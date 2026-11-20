import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

// Halaqa keys live in local.properties (gitignored) or the environment. They are
// baked into BuildConfig so no source file has to hold them. Only the anon
// (publishable) key belongs here: the service_role key bypasses RLS and must
// never exist in an APK.
val localProperties = Properties().apply {
    val file = rootProject.file("local.properties")
    if (file.exists()) file.inputStream().use { load(it) }
}

fun supabaseValue(name: String): String =
    (localProperties.getProperty(name) ?: System.getenv(name) ?: "").trim()

android {
    namespace = "com.mutqin"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.mutqin"
        minSdk = 24
        targetSdk = 36
        versionCode = 1
        versionName = "0.1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        buildConfigField("String", "SUPABASE_URL", "\"${supabaseValue("MUTQIN_SUPABASE_URL")}\"")
        buildConfigField("String", "SUPABASE_ANON_KEY", "\"${supabaseValue("MUTQIN_SUPABASE_ANON_KEY")}\"")

        // Quran audio (everyayah.com), Hadith, and Salah times are all remote.
        vectorDrawables.useSupportLibrary = true

        // Mutqin AI runs sherpa-onnx on the CPU. Every shipped Android phone is
        // arm64; 32-bit ARM is kept for older devices. The x86/x86_64 copies in
        // the AAR are only useful to an emulator, and together they added ~10 MB
        // to every install for a target no learner uses.
        ndk {
            abiFilters += listOf("arm64-v8a", "armeabi-v7a")
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // TODO: wire release signing to a keystore kept out of version control.
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlin {
        compilerOptions {
            jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }

    androidResources {
        // Downloaded models and archives are already compressed. Recompressing
        // them adds minutes to a build and saves nothing.
        noCompress += listOf("zip", "onnx")
    }
}

dependencies {
    implementation(project(":core"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.activity.compose)
    implementation(libs.kotlinx.coroutines.android)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.androidx.navigation.compose)

    implementation(libs.androidx.datastore.preferences)

    // Halaqa recordings that were made offline are handed to WorkManager with a
    // network constraint, so they upload on the next connection even if the app
    // has been closed since.
    implementation(libs.androidx.work.runtime.ktx)

    // Per-ayah recitation audio from everyayah.com.
    implementation(libs.androidx.media3.exoplayer)
    implementation(libs.androidx.media3.ui)

    // Mutqin AI — the app's own Arabic recogniser.
    //
    // Android's built-in recogniser has no Arabic model on most devices: it
    // reports itself available, then transcribes Quranic recitation into Latin
    // gibberish (`O"O3U.`), which the aligner matches against the mushaf and
    // turns into confident, wrong grades. Mutqin AI carries its own Arabic, so it
    // works on a phone with no Arabic language pack at all.
    //
    // sherpa-onnx has no Maven artifact, so the publisher's prebuilt AAR ships
    // in the repository. It carries `libsherpa-onnx-jni.so`, which is *not*
    // self-contained: it has a DT_NEEDED entry for `libonnxruntime.so`. That
    // library is therefore packaged from the same publisher's `lib-onnx`
    // 6.16.7 artifact (the version this AAR's POM depends on), unpacked under
    // `app/src/main/jniLibs/<abi>/`. Shipping the AAR alone loads fine as an
    // archive and dies on the first `System.loadLibrary`.
    implementation(files("libs/lib-sherpa-onnx-6.25.21.aar"))

    debugImplementation(libs.androidx.compose.ui.tooling)
}