// Everything the apps (HiraLearn, KataLearn) have in common: the Compose UI in the "Ink & Seal" style, Room persistence,
// ViewModels, backup, reminders and the shared translations. An app module adds only its script, name, icon and the
// texts that name them (see AppFlavor), so a fix here reaches every app.
plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
    alias(libs.plugins.room)
}

android {
    namespace = "hu.sigee.moji"
    // Compose 1.13 needs API 37.1+; minor API levels need the block form.
    compileSdk {
        version = release(37) {
            minorApiLevel = 2
        }
    }

    defaultConfig {
        minSdk = 26
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true // BuildConfig.DEBUG gates the developer tools in Settings
    }

    // The migration tests (Robolectric, in src/test) read the exported schemas as assets. Robolectric only sees the
    // merged assets, not the test source set's, so they go into debug builds (never release).
    sourceSets.getByName("debug").assets.directories.add("$projectDir/schemas")
    testOptions.unitTests.isIncludeAndroidResources = true
}

room {
    // Exported schemas let us write tested migrations when sync support changes the database.
    schemaDirectory("$projectDir/schemas")
}

dependencies {
    api(project(":core"))
    // The apps subclass MojiActivity and MojiReminderWorker, so their supertypes are part of this module's API.
    api(libs.androidx.activity.compose)
    api(libs.androidx.work.runtime.ktx)

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.kotlinx.coroutines.core)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui.tooling.preview)
    debugImplementation(libs.androidx.compose.ui.tooling)

    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    // Robolectric tests on the JVM (./gradlew :shared:testDebugUnitTest): Room migrations, and ViewModels and
    // repositories against an in-memory database.
    testImplementation(libs.androidx.room.testing)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.androidx.test.ext.junit)
    testImplementation(libs.robolectric)
}
