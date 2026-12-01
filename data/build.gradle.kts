plugins {
    alias(libs.plugins.android.library)
}

android {
    namespace = "dev.akkhor.reader.data"
}

dependencies {
    implementation(project(":engine"))
    implementation(libs.coroutines.android)
}
