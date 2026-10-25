import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    // AGP 9 has built-in Kotlin support; do not apply the Kotlin Android plugin.
    alias(libs.plugins.android.library)
}

android {
    namespace = "app.yomi.extensions"
    compileSdk = 37

    defaultConfig {
        minSdk = 29
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

dependencies {
    // These versions are pinned to the Keiyoushi extension build inputs. The
    // stubs in eu.kanade.tachiyomi expose OkHttp and PreferenceScreen types, so
    // both are api() dependencies: the app compiles against them at the border.
    api(libs.okhttp)
    api(libs.androidx.preference)
    implementation(libs.okhttp.brotli)
    implementation(libs.okhttp.zstd)
    implementation(libs.jsoup)
    implementation(libs.injekt)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.serialization.json.okio)
    implementation(libs.kotlinx.serialization.protobuf)
    implementation(libs.androidx.appcompat)

    testImplementation(libs.junit)
}
