/**
 * The one place the APK version lives.
 *
 * publish.mjs copies the gradle output to the names below, and apk-meta.mjs
 * measures those files and writes their names into data.ts and the agent JSON.
 * A release is therefore one edit here, then `npm run apk:publish`.
 *
 * The gradle builds name their own version. apk-meta.mjs fails if app or wear
 * disagrees with this file, so the APKs and the page cannot describe two
 * releases.
 */
export const version = "0.2.0";

/** The names the site serves, in public/. */
export const phoneFile = `keepsake-${version}.apk`;
export const wearFile = `keepsake-wear-${version}.apk`;
