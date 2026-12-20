import java.io.File
import java.util.Properties

plugins {
    id("com.android.application") version "8.6.0" apply false
    id("org.jetbrains.kotlin.android") version "1.9.24" apply false
}

/**
 * The APK version lives in one place, the site's apk-version.mjs, because that
 * file names the two APKs the site serves and the site's check fails when this
 * build disagrees with it. Both Android modules take versionName from here, so a
 * version bump is one edit in that file.
 *
 * Keep that line in the shape `export const version = "x.y.z"`: it is read below.
 */
val apkVersionFile = file("site/scripts/apk-version.mjs")
val apkVersion: String =
    Regex("^export const version = \"([^\"]+)\"", RegexOption.MULTILINE)
        .find(apkVersionFile.readText())
        ?.groupValues
        ?.get(1)
        ?: throw GradleException("${apkVersionFile.path} has no exported version string.")
extra["keepsakeVersion"] = apkVersion

/**
 * The release key and its passwords stay outside this repository. Gradle reads
 * them from ~/.config/keepsake/keystore.properties, or from the file named by
 * KEEPSAKE_KEYSTORE_PROPERTIES. A relative storeFile is resolved from the
 * properties file's folder. When the file is absent, release tasks fail instead
 * of falling back to the debug key.
 */
val releaseSigningPropertiesFile: File =
    System.getenv("KEEPSAKE_KEYSTORE_PROPERTIES")
        ?.takeIf { it.isNotBlank() }
        ?.let { file(it) }
        ?: File(System.getProperty("user.home"), ".config/keepsake/keystore.properties")

val releaseSigning: Map<String, Any>? = if (releaseSigningPropertiesFile.isFile) {
    val signingProperties = Properties().apply {
        releaseSigningPropertiesFile.inputStream().use { load(it) }
    }
    fun signingValue(name: String): String =
        signingProperties.getProperty(name)?.takeIf { it.isNotBlank() }
            ?: throw GradleException(
                "${releaseSigningPropertiesFile.absolutePath} has no $name entry."
            )

    val store = File(signingValue("storeFile").trim())
    val storeFile =
        if (store.isAbsolute) store else File(releaseSigningPropertiesFile.parentFile, store.path)
    if (!storeFile.isFile) {
        throw GradleException(
            "Release keystore ${storeFile.absolutePath} does not exist. " +
                "Check storeFile in ${releaseSigningPropertiesFile.absolutePath}."
        )
    }
    mapOf(
        "storeFile" to storeFile,
        "storePassword" to signingValue("storePassword"),
        "keyAlias" to signingValue("keyAlias"),
        "keyPassword" to signingValue("keyPassword"),
    )
} else {
    null
}
if (releaseSigning != null) {
    extra["keepsakeReleaseSigning"] = releaseSigning
}

val validateReleaseSigning by tasks.registering {
    doLast {
        if (releaseSigning == null) {
            throw GradleException(
                "Release signing is not configured. Put storeFile, storePassword, keyAlias and keyPassword in " +
                    "${releaseSigningPropertiesFile.absolutePath}, or set KEEPSAKE_KEYSTORE_PROPERTIES to point " +
                    "at that file. Keep the keystore and the properties file out of git."
            )
        }
    }
}

subprojects {
    tasks.matching {
        it.name in setOf("assembleRelease", "bundleRelease", "packageRelease", "installRelease")
    }.configureEach {
        dependsOn(":validateReleaseSigning")
    }
}
