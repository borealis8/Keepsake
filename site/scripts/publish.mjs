#!/usr/bin/env node
/**
 * Copies the gradle APKs and their build stamps into public/, where the site
 * serves them. `npm run apk:publish` runs this, then the metadata script, then
 * the build, so publishing is one command and the numbers cannot be left behind.
 *
 * The names come from apk-version.mjs, so a version bump is one edit there.
 */
import { copyFileSync, existsSync } from "node:fs";
import { dirname, resolve } from "node:path";
import { fileURLToPath } from "node:url";
import { phoneFile, wearFile } from "./apk-version.mjs";

const site = resolve(dirname(fileURLToPath(import.meta.url)), "..");
const appApk = resolve(site, "../app/build/outputs/apk/release");
const wearApk = resolve(site, "../wear/build/outputs/apk/release");

const stamp = (file) => file.replace(/\.apk$/, ".built");

const pairs = [
  [resolve(appApk, "app-release.apk"), `public/${phoneFile}`],
  [resolve(appApk, "app-release.built"), `public/${stamp(phoneFile)}`],
  [resolve(wearApk, "wear-release.apk"), `public/${wearFile}`],
  [resolve(wearApk, "wear-release.built"), `public/${stamp(wearFile)}`],
];

for (const [from, to] of pairs) {
  if (!existsSync(from)) {
    console.error(`${from} is missing. Run ./gradlew :app:assembleRelease :wear:assembleRelease first.`);
    process.exit(1);
  }
  copyFileSync(from, resolve(site, to));
  console.log(`${from.split(/[\\/]/).pop()} -> ${to}`);
}
