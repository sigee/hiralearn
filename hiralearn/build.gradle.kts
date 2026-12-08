// HiraLearn: teaches hiragana. Only what makes this app itself lives here (script, name, icon, texts and word
// meanings); the rest is in :shared, and the build setup every app shares is in the root build.gradle.kts.
plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

android {
    // Never change: Play knows the app by this id, and installed apps keep their progress only under it.
    namespace = "hu.sigee.hiralearn"
    defaultConfig.applicationId = "hu.sigee.hiralearn"
    buildFeatures.compose = true // for the UI tests
}

dependencies {
    implementation(project(":shared"))
    // The UI tests compose Material screens; the Compose compiler (applied for them) needs the runtime on the main
    // classpath too. :shared brings these to the app anyway.
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.material3)

    // UI tests on a device or emulator: ./gradlew :hiralearn:connectedDebugAndroidTest
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    debugImplementation(platform(libs.androidx.compose.bom))
    debugImplementation(libs.androidx.compose.ui.test.manifest)

    // JVM tests of what this app adds (./gradlew :hiralearn:testDebugUnitTest), on Robolectric.
    testImplementation(libs.junit)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.androidx.test.ext.junit)
    testImplementation(libs.robolectric)
}
