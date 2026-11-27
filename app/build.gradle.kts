plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    // On-device structured output: @Generable classes are processed by KSP and serialized
    // with kotlinx.serialization (Firebase AI Logic hybrid docs, Nov 2026).
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
}

// google-services.json is private and gitignored. Without it the app still builds and
// runs, but Firebase (and so every AI call) stays off. See docs/HANDOFF.md section 4.
if (file("google-services.json").exists()) {
    apply(plugin = libs.plugins.google.services.get().pluginId)
} else {
    logger.warn("app/google-services.json not found: building without Firebase.")
}

android {
    namespace = "org.syntheticdreams.dentalclaimfiller"
    // Current AndroidX (Compose UI 1.13, core 1.19) needs compileSdk 37.1 or later.
    compileSdk {
        version = release(37) {
            minorApiLevel = 2
        }
    }

    defaultConfig {
        applicationId = "org.syntheticdreams.dentalclaimfiller"
        minSdk = 26
        targetSdk = 36
        versionCode = 1
        versionName = "0.1.0"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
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
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.ktx)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    debugImplementation(libs.androidx.compose.ui.tooling)

    implementation(platform(libs.firebase.bom))
    implementation(libs.firebase.ai)
    implementation(libs.firebase.ai.ondevice)
    ksp(libs.firebase.ai.ksp.processor)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.pdfbox.android)
    debugImplementation(libs.firebase.appcheck.debug)
    releaseImplementation(libs.firebase.appcheck.playintegrity)

    testImplementation(libs.junit)
}
