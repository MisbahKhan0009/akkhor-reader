plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "dev.akkhor.reader.settings"
    buildFeatures { compose = true }
}

dependencies {
    implementation(project(":design"))
    implementation(project(":data"))
    implementation(project(":engine"))
}
