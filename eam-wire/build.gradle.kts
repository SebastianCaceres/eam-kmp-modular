import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.androidMultiplatformLibrary)
    alias(libs.plugins.kotlinxSerialization)
    `maven-publish`
}

group = "com.sebcaceres.eam"
version = "0.1.0-SNAPSHOT"

kotlin {
    iosArm64()
    iosSimulatorArm64()
    jvm {
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_17)
        }
    }

    android {
        namespace = "com.sebcaceres.eam.wire"
        compileSdk = libs.versions.android.compileSdk.get().toInt()
        minSdk = libs.versions.android.minSdk.get().toInt()
        compilerOptions {
            jvmTarget = JvmTarget.JVM_11
        }
    }

    js {
        browser()
    }

    sourceSets {
        commonMain.dependencies {
            api(libs.xmlutil.core)
            api(libs.xmlutil.serialization)
            api(libs.kotlinx.serialization.json)
        }
    }
}
