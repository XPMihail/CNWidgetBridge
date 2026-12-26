plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
}

android {
    namespace = "com.xpmihail.cnwidgetbridge"
    compileSdk = 37
    buildToolsVersion = "37.0.0"

    defaultConfig {
        applicationId = "com.xpmihail.cnwidgetbridge"
        minSdk = 33
        targetSdk = 36
        versionCode = 102
        versionName = "1.0.2"

        ndk {
            abiFilters += listOf("arm64-v8a", "armeabi-v7a")
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
            signingConfig = signingConfigs.getByName("debug")
        }
        debug {
            isMinifyEnabled = false
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    packaging {
        resources {
            excludes += setOf(
                "/META-INF/{AL2.0,LGPL2.1}",
                "META-INF/versions/9/OSGI-INF/MANIFEST.MF",
            )
        }
    }
}

dependencies {
    // COUI 17 (ColorOS 17 Compose UI)
    implementation("io.github.suqi8.coui.kmp:coui-ui:2.3.0")
    implementation("io.github.suqi8.coui.kmp:coui-preference:2.3.0")
    implementation("io.github.suqi8.coui.kmp:coui-icons:2.3.0")
    implementation("io.github.suqi8.coui.kmp:coui-blur:2.3.0")

    // AndroidX & Kotlin
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.11.0")

    // Xposed API (Classic API 82 / LSPosed API 93+)
    compileOnly("de.robv.android.xposed:api:82")

    // DexKit for dynamic obfuscated class/method resolution across OPPO updates
    implementation("org.luckypray:dexkit:2.0.7")

    // Root shell (libsu)
    implementation("com.github.topjohnwu.libsu:core:6.0.0")
}
