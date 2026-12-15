#!/usr/bin/env node
/**
 * Copies the gradle APKs and their build stamps into public/, where the site
 * serves them. `npm run apk:publish` runs this, then the metadata script, then
 * the build, so publishing is one command and the numbers cannot be left behind.
 */
import { copyFileSync, existsSync } from "node:fs";
import { dirname, resolve } from "node:path";
import { fileURLToPath } from "node:url";

const site = resolve(dirname(fileURLToPath(import.meta.url)), "..");
const appApk = resolve(site, "../app/build/outputs/apk/release");
const wearApk = resolve(site, "../wear/build/outputs/apk/release");

const pairs = [
  [resolve(appApk, "app-release.apk"), "public/keepsake-0.2.0.apk"],
  [resolve(appApk, "app-release.built"), "public/keepsake-0.2.0.built"],
  [resolve(wearApk, "wear-release.apk"), "public/keepsake-wear-0.2.0.apk"],
  [resolve(wearApk, "wear-release.built"), "public/keepsake-wear-0.2.0.built"],
];

for (const [from, to] of pairs) {
  if (!existsSync(from)) {
    console.error(`${from} is missing. Run ./gradlew :app:assembleRelease :wear:assembleRelease first.`);
    process.exit(1);
  }
  copyFileSync(from, resolve(site, to));
  console.log(`${from.split(/[\\/]/).pop()} -> ${to}`);
}
