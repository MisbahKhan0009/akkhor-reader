plugins {
    alias(libs.plugins.android.library)
}

android {
    namespace = "dev.akkhor.reader.engine"
    testOptions {
        unitTests.isReturnDefaultValues = false
    }
}

dependencies {
    implementation(libs.coroutines.android)

    testImplementation(libs.junit)
    testImplementation(libs.orgjson)
    testImplementation(libs.coroutines.test)
}
