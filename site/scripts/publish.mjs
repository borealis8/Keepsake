#!/usr/bin/env node
/**
 * Copies the gradle APKs and their build stamps into public/, where the site
 * serves them. `npm run apk:publish` runs this, then the metadata script, then
 * the build, so publishing is one command and the numbers cannot be left behind.
 *
 * The names come from apk-version.mjs, so a version bump is one edit there.
 * Before anything is copied, each APK's own AndroidManifest.xml is read: an APK
 * built for another version is refused, so a bump without a gradle rebuild
 * cannot publish the old bytes under the new names. After that check passes,
 * older keepsake APK and .built files in public/ are deleted, so a previous
 * version's download cannot stay live beside the new one.
 */
import { copyFileSync, existsSync, readdirSync, unlinkSync } from "node:fs";
import { basename, dirname, resolve } from "node:path";
import { fileURLToPath } from "node:url";
import { apkVersionName } from "./apk-manifest.mjs";
import { phoneFile, version, wearFile } from "./apk-version.mjs";

const site = resolve(dirname(fileURLToPath(import.meta.url)), "..");
const appApk = resolve(site, "../app/build/outputs/apk/release");
const wearApk = resolve(site, "../wear/build/outputs/apk/release");

const stamp = (file) => file.replace(/\.apk$/, ".built");

const files = [
  { label: "phone", apk: true, from: resolve(appApk, "app-release.apk"), to: `public/${phoneFile}` },
  { label: "watch", apk: true, from: resolve(wearApk, "wear-release.apk"), to: `public/${wearFile}` },
  { from: resolve(appApk, "app-release.built"), to: `public/${stamp(phoneFile)}` },
  { from: resolve(wearApk, "wear-release.built"), to: `public/${stamp(wearFile)}` },
];

for (const { from } of files) {
  if (!existsSync(from)) {
    console.error(`${from} is missing. Run ./gradlew :app:assembleRelease :wear:assembleRelease first.`);
    process.exit(1);
  }
}

const wrong = [];
for (const { label, apk, from } of files) {
  if (!apk) continue;
  let built;
  try {
    built = apkVersionName(from);
  } catch (err) {
    console.error(`Cannot read the version inside ${from}: ${err.message}`);
    process.exit(1);
  }
  if (built !== version) {
    wrong.push(`${label} APK ${from} was built for version ${built}, but apk-version.mjs says ${version}.`);
  }
}
if (wrong.length > 0) {
  console.error(
    `${wrong.join("\n")}\n` +
      "Nothing was copied. Run `./gradlew :app:assembleRelease :wear:assembleRelease` to rebuild for " +
      `${version}, then run \`npm run apk:publish\` again.`,
  );
  process.exit(1);
}

const publicDir = resolve(site, "public");
const keep = new Set(files.map(({ to }) => basename(to)));
for (const name of readdirSync(publicDir)) {
  if (/^keepsake.*\.(apk|built)$/.test(name) && !keep.has(name)) {
    unlinkSync(resolve(publicDir, name));
    console.log(`removed public/${name} (not part of ${version})`);
  }
}

for (const { apk, from, to } of files) {
  copyFileSync(from, resolve(site, to));
  console.log(`${basename(from)} -> ${to}${apk ? ` (versionName ${version})` : ""}`);
}
