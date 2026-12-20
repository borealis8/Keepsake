#!/usr/bin/env node
/**
 * Keeps each APK's size, sha256 and build date in the two files that publish them.
 *
 *   node scripts/apk-meta.mjs           write them
 *   node scripts/apk-meta.mjs --check   exit 1 if they do not match, write nothing
 *
 * `npm run build` runs the check first, so drift fails the build instead of
 * reaching the page. The APKs are gitignored, so a fresh clone has neither: the
 * check then says so and lets the build through. A keepsake APK or .built file
 * in public/ that is not one of this version's four files fails the check too,
 * so a previous version's download cannot stay live after a bump.
 *
 * The numbers describe the two files the site serves, whose names come from
 * apk-version.mjs: keepsake-<version>.apk (phone) and keepsake-wear-<version>.apk
 * (watch). The dates
 * come from the .built files the gradle build writes beside its APKs and which
 * are copied along with them: the archives carry only a placeholder date, and a
 * file's own timestamp moves with every copy.
 */
import { createHash } from "node:crypto";
import { existsSync, readFileSync, readdirSync, writeFileSync } from "node:fs";
import { dirname, resolve } from "node:path";
import { fileURLToPath } from "node:url";
import { apkVersionName } from "./apk-manifest.mjs";
import { phoneFile, version, wearFile } from "./apk-version.mjs";

const site = resolve(dirname(fileURLToPath(import.meta.url)), "..");
const check = process.argv.includes("--check");
const dataTs = resolve(site, "src/data.ts");
const agentJson = resolve(site, "public/agent/keepsake.agent.json");
const publicDir = resolve(site, "public");
const stampName = (file) => file.replace(/\.apk$/, ".built");

// Both Android modules read versionName from the root build.gradle.kts, which
// reads apk-version.mjs. A hardcoded versionName would be a second place to
// bump, so it is allowed only when it already matches.
for (const file of [
  resolve(site, "../app/build.gradle.kts"),
  resolve(site, "../wear/build.gradle.kts"),
]) {
  if (!existsSync(file)) continue;
  for (const [, literal] of readFileSync(file, "utf8").matchAll(/versionName\s*=\s*"([^"]+)"/g)) {
    if (literal !== version) {
      fail(
        `${file} hardcodes versionName ${literal}, but apk-version.mjs says ${version}. ` +
          "Take it from rootProject.extra[\"keepsakeVersion\"] instead.",
      );
    }
  }
}

const published = readdirSync(publicDir).filter((f) => /^keepsake.*\.apk$/.test(f));
const missing = [phoneFile, wearFile].filter((f) => !published.includes(f));
if (missing.length > 0) {
  if (published.length > 0) {
    fail(
      `public/ holds ${published.join(", ")}, but the version is ${version}, so it wants ` +
        `${missing.join(" and ")}. Run \`npm run apk:publish\` to copy the ${version} APKs in.`,
    );
  }
  // A fresh clone has no APKs (they are gitignored). The files that name them
  // must still agree with the version, or the page would link to a file this
  // release does not ship.
  const expected = [phoneFile, wearFile];
  const stale = [dataTs, agentJson].flatMap((file) => {
    const names = [...new Set(readFileSync(file, "utf8").match(/[A-Za-z0-9._-]+\.apk/g) ?? [])];
    const bad = names.filter((n) => !expected.includes(n));
    return bad.length > 0 ? [`${file}: ${bad.join(", ")}`] : [];
  });
  if (stale.length > 0) {
    fail(
      `The version is ${version}, but these files still name another APK:\n  ${stale.join("\n  ")}\n` +
        "Run `npm run apk:publish` to copy the APKs in and rewrite the names.",
    );
  }
  console.log(
    `${missing.join(" and ")} not in public/ (APKs are gitignored), so the APK check is skipped. ` +
      "`npm run apk:publish` adds them.",
  );
  process.exit(0);
}

// Both APKs this version ships are present. Any other keepsake APK or .built
// file is left over from another version and must not be served beside them.
const keep = new Set([phoneFile, wearFile, stampName(phoneFile), stampName(wearFile)]);
const extras = readdirSync(publicDir).filter(
  (f) => /^keepsake.*\.(apk|built)$/.test(f) && !keep.has(f),
);
if (extras.length > 0) {
  fail(
    `public/ holds keepsake files for another version: ${extras.join(", ")}. ` +
      "Run `npm run apk:publish` to replace them, or delete them.",
  );
}

function readApk(file) {
  const bytes = readFileSync(resolve(publicDir, file));
  let stamp;
  try {
    stamp = readFileSync(resolve(publicDir, stampName(file)), "utf8").trim();
  } catch {
    fail(`public/${stampName(file)} is missing. Copy it from the gradle output, which the build writes beside the APK.`);
  }
  if (!/^\d{4}-\d{2}-\d{2}T\d{2}:\d{2}:\d{2}(\.\d+)?Z$/.test(stamp)) {
    fail(`public/${stampName(file)} is not an ISO-8601 UTC instant: ${stamp}`);
  }
  return {
    file,
    size: bytes.length,
    grouped: String(bytes.length).replace(/\B(?=(\d{3})+(?!\d))/g, "_"),
    sha256: createHash("sha256").update(bytes).digest("hex"),
    built: stamp.slice(0, 10),
  };
}

const phone = readApk(phoneFile);
const wear = readApk(wearFile);

// The names come from apk-version.mjs, but gradle bakes the version inside each
// APK. An APK built for another version must not pass by carrying the right name.
for (const a of [phone, wear]) {
  let built;
  try {
    built = apkVersionName(resolve(publicDir, a.file));
  } catch (err) {
    fail(`Cannot read the version inside public/${a.file}: ${err.message}`);
  }
  if (built !== version) {
    fail(
      `public/${a.file} was built for version ${built}, but apk-version.mjs says ${version}. ` +
        "Rebuild with `./gradlew :app:assembleRelease :wear:assembleRelease`, then run `npm run apk:publish`.",
    );
  }
}

const dataPattern = (name) =>
  new RegExp(
    `export const ${name} = \\{\\r?\\n  file: "[^"]+",\\r?\\n  bytes: [0-9_]+,?\\r?\\n  sha256: "[0-9a-f]{64}",\\r?\\n  built: "[0-9]{4}-[0-9]{2}-[0-9]{2}",\\r?\\n\\};`,
  );
const dataBlock = (name, a) =>
  `export const ${name} = {\n  file: "${a.file}",\n  bytes: ${a.grouped},\n  sha256: "${a.sha256}",\n  built: "${a.built}",\n};`;

const agentPattern = (key) =>
  new RegExp(
    `"${key}": \\{\\r?\\n      "file": "[^"]+",\\r?\\n      "bytes": [0-9]+,\\r?\\n      "sha256": "[0-9a-f]{64}"\\r?\\n    \\}`,
  );
const agentBlock = (key, a) =>
  `"${key}": {\n      "file": "${a.file}",\n      "bytes": ${a.size},\n      "sha256": "${a.sha256}"\n    }`;

const targets = [
  {
    file: dataTs,
    edits: [
      [dataPattern("apk"), dataBlock("apk", phone)],
      [dataPattern("wearApk"), dataBlock("wearApk", wear)],
    ],
  },
  {
    file: agentJson,
    edits: [
      [agentPattern("apk"), agentBlock("apk", phone)],
      [agentPattern("wearApk"), agentBlock("wearApk", wear)],
    ],
  },
];

const drift = [];
for (const { file, edits } of targets) {
  let text = readFileSync(file, "utf8");
  // The files are checked out with CRLF on Windows and LF elsewhere; keep whichever.
  const crlf = text.includes("\r\n");
  for (const [pattern, replacement] of edits) {
    const found = text.match(pattern);
    if (!found) throw new Error(`${file}: nothing matched ${pattern}`);
    const want = crlf ? replacement.replace(/\n/g, "\r\n") : replacement;
    if (found[0] === want) continue;
    if (check) {
      const pick = (s) =>
        s
          .split("\n")
          .filter((l) => /bytes|sha256|built/.test(l))
          .map((l) => l.trim().replace(/,$/, ""));
      drift.push(`${file}\n  has  ${pick(found[0]).join(", ")}\n  APK  ${pick(want).join(", ")}`);
      continue;
    }
    text = text.replace(pattern, want);
  }
  if (!check) writeFileSync(file, text);
}

// The setup steps name the APK files in prose, so a version bump can leave them
// pointing at the file the last release shipped. Every .apk name in that array
// must be one of the two files above.
const agentFile = agentJson;
const agentText = readFileSync(agentFile, "utf8");
const setupMatch = agentText.match(/"setup": \[\r?\n([\s\S]*?)\r?\n    \]/);
if (!setupMatch) throw new Error(`${agentFile}: no "setup" array to check`);
const setupNames = [...new Set(setupMatch[1].match(/[A-Za-z0-9._-]+\.apk/g) ?? [])];
const staleNames = setupNames.filter((n) => n !== phone.file && n !== wear.file);
if (staleNames.length > 0) {
  if (check) {
    drift.push(
      `${agentFile}\n  setup names  ${staleNames.join(", ")}\n  APK files    ${phone.file}, ${wear.file}`,
    );
  } else {
    let fixed = setupMatch[1];
    for (const name of staleNames) {
      const to = name.startsWith("keepsake-wear-") ? wear.file : phone.file;
      fixed = fixed.split(name).join(to);
    }
    writeFileSync(agentFile, agentText.replace(setupMatch[1], () => fixed));
  }
}

function fail(message) {
  console.error(message);
  process.exit(1);
}

if (check) {
  if (drift.length > 0) {
    console.error(`The APKs and the files that publish them disagree:\n\n${drift.join("\n\n")}\n`);
    console.error("Run `npm run apk:meta` to write the APKs' numbers into both files.");
    process.exit(1);
  }
  console.log(
    `APK metadata matches:\n  phone ${phone.size} B ${phone.sha256} built ${phone.built} (versionName ${version})\n  watch ${wear.size} B ${wear.sha256} built ${wear.built} (versionName ${version})\n  setup steps name ${setupNames.join(" and ")}`,
  );
} else {
  console.log(
    `public/${phone.file}\n  ${phone.size} B  ${phone.sha256}  built ${phone.built}\n` +
      `public/${wear.file}\n  ${wear.size} B  ${wear.sha256}  built ${wear.built}`,
  );
}
