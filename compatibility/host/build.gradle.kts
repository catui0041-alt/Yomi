import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    // AGP 9 has built-in Kotlin support; do not apply the Kotlin Android plugin.
    alias(libs.plugins.android.application)
}

android {
    namespace = "app.yomi.compat"
    compileSdk = 37

    defaultConfig {
        applicationId = "app.yomi.compat"
        minSdk = 29
        targetSdk = 37
        versionCode = 1
        versionName = "0.1"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    // Same CI key as the app. This APK is only an emulator fixture and is not
    // distributed, but it still must be signed so Gradle can install it.
    val releaseKeystore = System.getenv("YOMI_KEYSTORE_PATH")
    val releaseStorePassword = System.getenv("YOMI_KEYSTORE_PASSWORD")
    val releaseKeyAlias = System.getenv("YOMI_KEY_ALIAS")
    val releaseKeyPassword = System.getenv("YOMI_KEY_PASSWORD")
    val releaseSigning = if (
        !releaseKeystore.isNullOrBlank() &&
        !releaseStorePassword.isNullOrBlank() &&
        !releaseKeyAlias.isNullOrBlank() &&
        !releaseKeyPassword.isNullOrBlank()
    ) {
        signingConfigs.create("release") {
            storeFile = file(releaseKeystore!!)
            storePassword = releaseStorePassword!!
            keyAlias = releaseKeyAlias!!
            keyPassword = releaseKeyPassword!!
        }
    } else {
        null
    }

    buildTypes {
        release {
            signingConfig = releaseSigning
            // The host resolves the extension API classes and loads extensions
            // by their exact binary names. Shrinking would rewrite those names.
            isMinifyEnabled = false
            isShrinkResources = false
        }
    }

    testBuildType = "release"
    testOptions.animationsDisabled = true
    // Only the staged fixture folder is an asset source. Pointing at the whole
    // compatibility/ directory would make this module's own build outputs an
    // input of mergeReleaseAndroidTestAssets, which Gradle rejects.
    sourceSets.getByName("androidTest").assets.srcDir("$rootDir/compatibility/assets")

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

dependencies {
    // These versions are pinned to the Keiyoushi extension build inputs. Do not
    // update one without re-running the whole M2 runtime gate.
    implementation(libs.okhttp)
    implementation(libs.okhttp.brotli)
    implementation(libs.okhttp.zstd)
    implementation(libs.jsoup)
    implementation(libs.injekt)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.serialization.json.okio)
    implementation(libs.kotlinx.serialization.protobuf)
    implementation(libs.androidx.preference)
    implementation(libs.androidx.appcompat)

    androidTestImplementation(libs.junit)
    androidTestImplementation(libs.androidx.test.core)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.junit)
}
