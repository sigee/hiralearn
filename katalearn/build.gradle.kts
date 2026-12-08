// KataLearn: teaches katakana. Only what makes this app itself lives here (script, name, icon, texts and word
// meanings); the rest is in :shared, and the build setup every app shares is in the root build.gradle.kts.
plugins {
    alias(libs.plugins.android.application)
}

android {
    // Never change once published: Play knows the app by this id.
    namespace = "hu.sigee.katalearn"
    defaultConfig.applicationId = "hu.sigee.katalearn"
}

dependencies {
    implementation(project(":shared"))

    // JVM tests of what this app adds (./gradlew :katalearn:testDebugUnitTest), on Robolectric.
    testImplementation(libs.junit)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.androidx.test.ext.junit)
    testImplementation(libs.robolectric)
}
