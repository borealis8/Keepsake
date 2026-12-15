#!/usr/bin/env node
/**
 * Copies the gradle APK and its build stamp into public/, where the site serves
 * them. `npm run apk:publish` runs this, then the metadata script, then the
 * build, so publishing is one command and the numbers cannot be left behind.
 */
import { copyFileSync, existsSync } from "node:fs";
import { dirname, resolve } from "node:path";
import { fileURLToPath } from "node:url";

const site = resolve(dirname(fileURLToPath(import.meta.url)), "..");
const built = resolve(site, "../app/build/outputs/apk/release");

const pairs = [
  ["app-release.apk", "public/keepsake-0.2.0.apk"],
  ["app-release.built", "public/keepsake-0.2.0.built"],
];

for (const [name, to] of pairs) {
  const from = resolve(built, name);
  if (!existsSync(from)) {
    console.error(`${from} is missing. Run ./gradlew :app:assembleRelease first.`);
    process.exit(1);
  }
  copyFileSync(from, resolve(site, to));
  console.log(`${name} -> ${to}`);
}
