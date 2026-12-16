/**
 * The one place the APK version lives.
 *
 * publish.mjs copies the gradle output to the names below, and apk-meta.mjs
 * measures those files and writes their names into data.ts and the agent JSON.
 * Both scripts also read the android:versionName inside each APK and refuse one
 * built for another version, so a bump needs a gradle rebuild before publishing.
 * The Android build reads it too: keepsake/build.gradle.kts takes the version
 * from the line below and both modules use it as versionName. A release is
 * therefore one edit here, then `npm run apk:publish`.
 *
 * Keep the exported version on its own `export const version = ...` line: the
 * gradle root build script reads it with a regular expression.
 */
export const version = "0.2.0";

/** The names the site serves, in public/. */
export const phoneFile = `keepsake-${version}.apk`;
export const wearFile = `keepsake-wear-${version}.apk`;
