import com.android.build.api.dsl.ApplicationExtension
import java.util.Properties

// Top-level build file. Plugins are declared here (not applied) so that all modules
// share one classloader and the same Kotlin Gradle plugin version.
plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.library) apply false
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.ksp) apply false
    alias(libs.plugins.room) apply false
    alias(libs.plugins.pitest) apply false
}

/*
 * Upload key for Play releases, from keystore.properties in the project root (gitignored) or, on CI, from
 * environment variables. Every app is signed with the same upload key. Without it, release builds are left unsigned;
 * Play App Signing re-signs uploads anyway.
 */
val keystoreProps = Properties().apply {
    val file = rootProject.file("keystore.properties")
    if (file.exists()) file.inputStream().use { load(it) }
}

fun signingValue(key: String, env: String): String? = keystoreProps.getProperty(key) ?: System.getenv(env)

val uploadStoreFile = signingValue("storeFile", "HIRALEARN_STORE_FILE")

// Play never accepts a versionCode twice. The release workflow sets it from its run number (-Phiralearn.versionCode),
// so local builds stay at 1 and nobody bumps it by hand. Likewise the name comes from the release tag
// (v0.2.0 -> 0.2.0, -Phiralearn.versionName), so the tag is the only place a version is written.
val releaseVersionCode = providers.gradleProperty("hiralearn.versionCode").orNull?.toInt() ?: 1
val releaseVersionName = providers.gradleProperty("hiralearn.versionName").orNull ?: "0.0.0-dev"

// The setup every app module shares (hiralearn, katalearn); an app's own build file sets only its ids.
subprojects {
    pluginManager.withPlugin("com.android.application") {
        extensions.configure<ApplicationExtension> {
            // Compose 1.13 needs API 37.1+; minor API levels need the block form.
            compileSdk {
                version = release(37) {
                    minorApiLevel = 2
                }
            }

            defaultConfig {
                minSdk = 26
                targetSdk = 37
                versionCode = releaseVersionCode
                versionName = releaseVersionName
                testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
            }

            signingConfigs {
                if (uploadStoreFile != null) {
                    create("release") {
                        storeFile = rootProject.file(uploadStoreFile)
                        storePassword = signingValue("storePassword", "HIRALEARN_STORE_PASSWORD")
                        keyAlias = signingValue("keyAlias", "HIRALEARN_KEY_ALIAS")
                        keyPassword = signingValue("keyPassword", "HIRALEARN_KEY_PASSWORD")
                    }
                }
            }

            buildTypes {
                getByName("release") {
                    signingConfig = signingConfigs.findByName("release")
                    isMinifyEnabled = true
                    isShrinkResources = true
                    proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), rootProject.file("proguard-rules.pro"))
                }
            }

            compileOptions {
                sourceCompatibility = JavaVersion.VERSION_17
                targetCompatibility = JavaVersion.VERSION_17
            }

            androidResources {
                // Lists English, Hungarian and German in the system's per-app language settings.
                generateLocaleConfig = true
            }

            buildFeatures {
                buildConfig = true // BuildConfig.VERSION_NAME goes to the shared code through AppFlavor
            }

            testOptions.unitTests.isIncludeAndroidResources = true
        }
    }
}
