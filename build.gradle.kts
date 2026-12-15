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
