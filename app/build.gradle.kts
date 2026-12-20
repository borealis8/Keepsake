import java.io.File
import java.time.Instant

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

val releaseSigning = rootProject.findProperty("keepsakeReleaseSigning") as? Map<*, *>

android {
    namespace = "com.keepsake"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.keepsake"
        minSdk = 30
        targetSdk = 34
        versionCode = 3
        versionName = rootProject.extra["keepsakeVersion"] as String
        vectorDrawables { useSupportLibrary = true }
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        if (releaseSigning != null) {
            create("release") {
                storeFile = releaseSigning["storeFile"] as File
                storePassword = releaseSigning["storePassword"] as String
                keyAlias = releaseSigning["keyAlias"] as String
                keyPassword = releaseSigning["keyPassword"] as String
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            // Signed with the dedicated release key kept outside this repository.
            // validateReleaseSigning fails the build if that key is not available.
            signingConfig = signingConfigs.findByName("release")
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures {
        compose = true
        // The settings screen names the version from BuildConfig, so the label
        // cannot drift from the APK it is installed from.
        buildConfig = true
    }

    testOptions {
        // The JVM tests cover the pure rules only; android.jar stubs answer the
        // rest with defaults instead of throwing.
        unitTests.isReturnDefaultValues = true
    }

    composeOptions {
        kotlinCompilerExtensionVersion = "1.5.14"
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

/**
 * The APK's compile time, written beside it as one ISO-8601 line.
 *
 * Every zip entry in a gradle-built APK carries the same placeholder date, so the
 * archive cannot say when it was built, and the file's own timestamp moves with
 * every copy. This file is copied along with the APK instead, so the date the
 * site publishes is the time this APK was produced and a copy cannot change it.
 *
 * The APK is an input, so a build that changes nothing keeps the old stamp: the
 * date belongs to the bytes, not to the last time gradle was asked.
 */
val writeBuildStamp by tasks.registering {
    val apk = layout.buildDirectory.file("outputs/apk/release/app-release.apk")
    val stamp = layout.buildDirectory.file("outputs/apk/release/app-release.built")
    inputs.file(apk)
    outputs.file(stamp)
    doLast {
        stamp.get().asFile.writeText(Instant.now().toString() + "\n")
    }
}

tasks.matching { it.name == "assembleRelease" }.configureEach { finalizedBy(writeBuildStamp) }

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.activity:activity-compose:1.9.2")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.5")

    implementation(platform("androidx.compose:compose-bom:2024.06.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-core")

    implementation("com.google.android.gms:play-services-wearable:18.2.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-play-services:1.8.1")

    debugImplementation("androidx.compose.ui:ui-tooling")

    testImplementation("junit:junit:4.13.2")

    androidTestImplementation("junit:junit:4.13.2")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation("androidx.test:core-ktx:1.6.1")
    androidTestImplementation(platform("androidx.compose:compose-bom:2024.06.00"))
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}
