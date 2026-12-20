import java.io.File
import java.time.Instant

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

val releaseSigning = rootProject.findProperty("keepsakeReleaseSigning") as? Map<*, *>

android {
    namespace = "com.keepsake.wear"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.keepsake"
        minSdk = 30
        targetSdk = 34
        versionCode = 3
        versionName = rootProject.extra["keepsakeVersion"] as String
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
}

/**
 * The watch APK's compile time, written beside it, for the same reason as the
 * phone module's stamp: the archive has a placeholder date and a file timestamp
 * moves with every copy.
 */
val writeBuildStamp by tasks.registering {
    val apk = layout.buildDirectory.file("outputs/apk/release/wear-release.apk")
    val stamp = layout.buildDirectory.file("outputs/apk/release/wear-release.built")
    inputs.file(apk)
    outputs.file(stamp)
    doLast {
        stamp.get().asFile.writeText(Instant.now().toString() + "\n")
    }
}

tasks.matching { it.name == "assembleRelease" }.configureEach { finalizedBy(writeBuildStamp) }

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.wear.watchface:watchface:1.2.1")
    implementation("androidx.wear.watchface:watchface-editor:1.2.1")
    implementation("androidx.wear.watchface:watchface-complications-rendering:1.2.1")
    implementation("com.google.android.gms:play-services-wearable:18.2.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")

    testImplementation("junit:junit:4.13.2")
}
