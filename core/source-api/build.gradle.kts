import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlin.jvm)
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

dependencies {
    // `api`: the source contract's public types (SManga/SChapter/SPage) are
    // aliases of the pure model, so consumers need the model on their classpath.
    api(project(":core:model"))
    implementation(libs.kotlinx.coroutines.core)
}
