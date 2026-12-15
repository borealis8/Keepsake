#!/usr/bin/env node
/**
 * Writes the APK's size, sha256 and build date into the two files that publish
 * them, so the numbers the page claims always match the file the site serves.
 *
 *   node scripts/apk-meta.mjs           write them
 *   node scripts/apk-meta.mjs --check   exit 1 if they do not match, write nothing
 *
 * `npm run build` runs the check first, so drift fails the build instead of
 * reaching the page.
 *
 * The default APK is the one the site serves, public/keepsake-0.2.0.apk, not the
 * gradle output: a number read from a build the site does not serve would be the
 * same drift this script exists to stop.
 */
import { createHash } from "node:crypto";
import { readFileSync, statSync, writeFileSync } from "node:fs";
import { dirname, resolve } from "node:path";
import { fileURLToPath } from "node:url";

const site = resolve(dirname(fileURLToPath(import.meta.url)), "..");
const args = process.argv.slice(2);
const check = args.includes("--check");
const apkPath = resolve(site, args.find((a) => !a.startsWith("--")) ?? "public/keepsake-0.2.0.apk");

const bytes = readFileSync(apkPath);
const size = bytes.length;
const sha256 = createHash("sha256").update(bytes).digest("hex");
const built = apkBuiltDate(apkPath);
const grouped = String(size).replace(/\B(?=(\d{3})+(?!\d))/g, "_");

/**
 * The day the APK file was written, as YYYY-MM-DD in UTC.
 *
 * The archive cannot answer this: every entry in a gradle-built APK carries the
 * same placeholder date (1981-01-01), and the build metadata inside it records
 * the plugin version and the git revision, not a time. The file's own date is
 * the only one there is, and it is right as long as the copy into public/
 * follows the build, which is how this site is published. UTC keeps it on the
 * same day as the deploy records.
 */
function apkBuiltDate(path) {
  return statSync(path).mtime.toISOString().slice(0, 10);
}

const targets = [
  {
    file: resolve(site, "src/data.ts"),
    edits: [
      // Two spaces of indent, so assetBytes in the measurement table is not hit.
      [/^ {2}bytes: [0-9_]+,$/m, `  bytes: ${grouped},`],
      [/sha256: "[0-9a-f]{64}"/, `sha256: "${sha256}"`],
      [/^ {2}built: "[0-9]{4}-[0-9]{2}-[0-9]{2}",$/m, `  built: "${built}",`],
    ],
  },
  {
    file: resolve(site, "public/agent/keepsake.agent.json"),
    edits: [
      [/"bytes": [0-9]+/, `"bytes": ${size}`],
      [/"sha256": "[0-9a-f]{64}"/, `"sha256": "${sha256}"`],
    ],
  },
];

const drift = [];
for (const { file, edits } of targets) {
  let text = readFileSync(file, "utf8");
  for (const [pattern, replacement] of edits) {
    const found = text.match(pattern);
    if (!found) throw new Error(`${file}: nothing matched ${pattern}`);
    if (found[0] === replacement) continue;
    if (check) {
      drift.push(`${file}\n  has  ${found[0].trim()}\n  APK  ${replacement.trim()}`);
      continue;
    }
    text = text.replace(pattern, replacement);
  }
  if (!check) writeFileSync(file, text);
}

if (check) {
  if (drift.length > 0) {
    console.error(`The APK and the page disagree (${apkPath}):\n\n${drift.join("\n\n")}\n`);
    console.error("Run `npm run apk:meta` to write the APK's numbers into both files.");
    process.exit(1);
  }
  console.log(`APK metadata matches: ${size} B, ${sha256}, built ${built}`);
} else {
  console.log(`${apkPath}\n  ${size} B  ${sha256}  built ${built}`);
}
