plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "dev.akkhor.reader.reader"
    buildFeatures { compose = true }
}

dependencies {
    implementation(project(":design"))
    implementation(project(":data"))
    implementation(project(":engine"))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.core)
    implementation(libs.coroutines.android)

    testImplementation(libs.junit)
    testImplementation(libs.orgjson)
}
