plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "dev.akkhor.reader"

    defaultConfig {
        applicationId = "dev.akkhor.reader"
        versionCode = 1
        versionName = "0.1.0"
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    androidResources {
        // Only the interface languages the app ships.
        localeFilters += listOf("en", "bn", "hi")
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // Signed with the debug key until A7 brings a release key.
            signingConfig = signingConfigs.getByName("debug")
        }
    }

    splits {
        abi {
            isEnable = true
            reset()
            include("arm64-v8a", "armeabi-v7a", "x86_64")
            isUniversalApk = true
        }
    }

    packaging {
        resources.excludes += setOf(
            "META-INF/*.version",
            "META-INF/**/LICENSE*",
            "kotlin/**",
            "DebugProbesKt.bin",
        )
    }
}

dependencies {
    implementation(project(":design"))
    implementation(project(":engine"))
    implementation(project(":data"))
    implementation(project(":feature-onboarding"))
    implementation(project(":feature-library"))
    implementation(project(":feature-reader"))
    implementation(project(":feature-notes"))
    implementation(project(":feature-settings"))

    implementation(libs.androidx.core)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.splashscreen)
    implementation(libs.coroutines.android)
}
