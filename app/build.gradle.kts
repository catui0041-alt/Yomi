import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    // AGP 9 has built-in Kotlin support; applying org.jetbrains.kotlin.android
    // alongside it is a hard error, not a warning.
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
}

android {
    namespace = "app.yomi"
    compileSdk = 37

    // The release variant is what users install and it stays R8-shrunk. A manual
    // emulator run builds this same signed variant with -PyomiUiTest=true for one
    // reason: the unshrunk instrumentation APK resolves Room, Compose and app
    // classes by their Kotlin names, which R8 legitimately removes from the
    // distributed artifact. Testing an unminified release configuration is
    // deterministic; keeping dozens of library internals in the shipped APK is
    // not. CI compiles these sources but does not run them; docs/CI.md explains
    // the manual path.
    val uiTestBuild = providers.gradleProperty("yomiUiTest").orNull == "true"

    defaultConfig {
        applicationId = "app.yomi"
        minSdk = 29
        targetSdk = 37
        versionCode = 7
        versionName = "0.7.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        vectorDrawables.useSupportLibrary = true
    }

    // The key itself never lives in this repository. CI decodes it from
    // GitHub Actions secrets into RUNNER_TEMP and passes only these env names.
    // When they are absent (a local checkout), release stays unsigned and the
    // CI signature check refuses it.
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
        debug {
            // Installs beside a release build instead of replacing it.
            applicationIdSuffix = ".dev"
            versionNameSuffix = "-dev"
        }
        release {
            signingConfig = releaseSigning
            isMinifyEnabled = !uiTestBuild
            isShrinkResources = !uiTestBuild
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
            testProguardFiles("test-proguard-rules.pro")
        }
    }

    // Manual emulator runs use the release variant, built with -PyomiUiTest=true.
    testBuildType = "release"
    testOptions.animationsDisabled = true
    sourceSets.getByName("androidTest").assets.srcDir("$projectDir/schemas")

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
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

ksp {
    arg("room.schemaLocation", "${projectDir.path}/schemas")
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime)
    implementation(libs.androidx.activity.compose)

    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.ui.graphics)
    implementation(libs.compose.ui.tooling.preview)
    implementation(libs.compose.foundation)
    implementation(libs.compose.material3)
    implementation(libs.compose.material.icons)
    debugImplementation(libs.compose.ui.tooling)

    implementation(libs.room.runtime)
    implementation(libs.room.ktx)
    ksp(libs.room.compiler)

    implementation(libs.coil.compose)

    // Rebuild core (docs/REBUILD_PLAN.md): the design system, the pure source
    // contract and policies, and the Room/repository layer live in core
    // modules with their package names unchanged, so app code keeps its imports.
    implementation(project(":core:design"))
    implementation(project(":core:domain"))
    implementation(project(":core:source-api"))
    implementation(project(":core:data"))
    // The source contract aliases the pure model types, so app code needs them too.
    implementation(project(":core:model"))

    // Extension runtime: TachiyomiX 1.6 stubs, the network helper and the APK
    // manager. Kept in its own module so no `eu.kanade.*` type can leak into
    // the UI or the Room entities.
    implementation(project(":extensions"))

    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)

    testImplementation(libs.junit)
    // JVM test-only: run the migration SQL against the exported schemas in an
    // in-memory SQLite database. slf4j-nop keeps sqlite-jdbc's logger silent.
    testImplementation(libs.sqlite.jdbc)
    testImplementation(libs.slf4j.nop)

    androidTestImplementation(platform(libs.compose.bom))
    androidTestImplementation(libs.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.test.core)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.junit)
    androidTestImplementation(libs.androidx.test.uiautomator)
    // AndroidX Test references these annotations but omits them from its POM.
    // R8 needs the definitions when shrinking the release instrumentation APK.
    androidTestImplementation(libs.errorprone.annotations)
    // AndroidJUnitRunner.onCreate calls androidx.tracing.Trace. Declare it
    // explicitly so R8 keeps it in the release instrumentation APK.
    androidTestImplementation(libs.androidx.tracing)
}
