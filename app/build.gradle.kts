import java.io.FileInputStream
import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

/**
 * Release signing, if a keystore has been configured.
 *
 * The credentials live in keystore.properties, which is gitignored, and the keystore itself
 * is never committed. Without it the release build is simply unsigned rather than failing,
 * so a clone of this repository still builds.
 */
val keystoreProperties = Properties().apply {
    val file = rootProject.file("keystore.properties")
    if (file.exists()) FileInputStream(file).use { load(it) }
}
val hasSigningConfig = keystoreProperties.getProperty("storeFile") != null

android {
    namespace = "dev.beam"
    compileSdk = libs.versions.compileSdk.get().toInt()

    defaultConfig {
        applicationId = "dev.beam"
        minSdk = libs.versions.minSdk.get().toInt()
        targetSdk = libs.versions.targetSdk.get().toInt()
        versionCode = 11
        versionName = "1.0.0-rc12"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        if (hasSigningConfig) {
            create("release") {
                storeFile = rootProject.file(keystoreProperties.getProperty("storeFile"))
                storePassword = keystoreProperties.getProperty("storePassword")
                keyAlias = keystoreProperties.getProperty("keyAlias")
                keyPassword = keystoreProperties.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
            // Debug installs alongside release; without this they are two identical
            // "Beam" icons and there is no way to tell which one you are testing.
            resValue("string", "app_name", "Beam (debug)")
            // The share sheet labels the entry with the activity's label, not the app's, so
            // this needs the same treatment or both builds appear in it identically.
            resValue("string", "share_target_label", "Beam to a nearby phone (debug)")
        }
        release {
            resValue("string", "app_name", "Beam")
            resValue("string", "share_target_label", "Beam to a nearby phone")
            signingConfig = if (hasSigningConfig) {
                signingConfigs.getByName("release")
            } else {
                // Unsigned: assembleRelease still produces an APK, it just cannot be
                // installed. See keystore.properties.example.
                null
            }
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
        // Needed for the per-build-type app_name below; AGP 9 gates resValue behind this.
        resValues = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlin {
        compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) }
    }
    testOptions {
        unitTests.isIncludeAndroidResources = true
        // The coordinator logs its state transitions; android.util.Log is not implemented in
        // a plain JVM test, and stubbing it beats contorting the code to avoid logging.
        unitTests.isReturnDefaultValues = true
    }
}

dependencies {
    implementation(project(":core:model"))
    implementation(project(":core:session"))
    implementation(project(":core:transport"))
    implementation(project(":transport:nearby"))
    implementation(project(":transport:wifidirect"))
    implementation(project(":feature:nfc"))
    implementation(project(":data:history"))
    implementation(project(":data:settings"))

    // The simulator ships in debug builds only, so a release APK cannot fake a beam.
    debugImplementation(project(":transport:fake"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.documentfile)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.kotlinx.coroutines.android)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.graphics.shapes)

    // QR codes: showing this phone's code, and scanning the other phone's.
    implementation(libs.androidx.camera.camera2)
    implementation(libs.androidx.camera.lifecycle)
    implementation(libs.androidx.camera.view)
    implementation(libs.zxing.core)
    debugImplementation(libs.androidx.compose.ui.tooling)

    testImplementation(libs.junit)
    testImplementation(libs.truth)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(project(":transport:fake"))
}
