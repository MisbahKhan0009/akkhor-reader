plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "dev.akkhor.reader.library"
    buildFeatures { compose = true }
}

dependencies {
    implementation(project(":design"))
    implementation(project(":data"))
    implementation(project(":engine"))
    implementation(libs.androidx.activity.compose)
    implementation(libs.coroutines.android)
    implementation(libs.androidx.core)
}
