/**
 * Reads the versionName recorded inside a built APK, without aapt.
 *
 * The APK is a zip; AndroidManifest.xml in it is one deflated entry in the
 * Android binary XML format. A push must prove which version the bytes really
 * carry, because the file name comes from apk-version.mjs and says nothing
 * about how the APK was built.
 */
import { readFileSync } from "node:fs";
import { inflateRawSync } from "node:zlib";

function readManifestEntry(zip) {
  const wanted = "AndroidManifest.xml";
  const lowest = Math.max(0, zip.length - 22 - 0xffff);
  let eocd = -1;
  for (let i = zip.length - 22; i >= lowest; i--) {
    if (zip.readUInt32LE(i) === 0x06054b50) {
      eocd = i;
      break;
    }
  }
  if (eocd < 0) throw new Error("not a zip: no end of central directory");
  const count = zip.readUInt16LE(eocd + 10);
  let p = zip.readUInt32LE(eocd + 16);
  for (let i = 0; i < count; i++) {
    if (zip.readUInt32LE(p) !== 0x02014b50) throw new Error("bad central directory entry");
    const method = zip.readUInt16LE(p + 10);
    const compressedSize = zip.readUInt32LE(p + 20);
    const nameLen = zip.readUInt16LE(p + 28);
    const extraLen = zip.readUInt16LE(p + 30);
    const commentLen = zip.readUInt16LE(p + 32);
    const local = zip.readUInt32LE(p + 42);
    const name = zip.toString("utf8", p + 46, p + 46 + nameLen);
    if (name === wanted) {
      if (zip.readUInt32LE(local) !== 0x04034b50) throw new Error("bad local file header");
      const localNameLen = zip.readUInt16LE(local + 26);
      const localExtraLen = zip.readUInt16LE(local + 28);
      const start = local + 30 + localNameLen + localExtraLen;
      const data = zip.subarray(start, start + compressedSize);
      if (method === 0) return data;
      if (method === 8) return inflateRawSync(data);
      throw new Error(`unsupported zip method ${method} for ${wanted}`);
    }
    p += 46 + nameLen + extraLen + commentLen;
  }
  throw new Error(`${wanted} is not in the APK`);
}

function readStringPool(buf, start) {
  const headerSize = buf.readUInt16LE(start + 2);
  const count = buf.readUInt32LE(start + 8);
  const flags = buf.readUInt32LE(start + 16);
  const stringsStart = buf.readUInt32LE(start + 20);
  const utf8 = (flags & 0x100) !== 0;
  return (index) => {
    if (index === 0xffffffff || index >= count) return null;
    let p = start + stringsStart + buf.readUInt32LE(start + headerSize + index * 4);
    if (utf8) {
      // Length in UTF-16 code units, then length in bytes; either can be 2 bytes.
      for (let k = 0; k < 2; k++) p += buf[p] & 0x80 ? 2 : 1;
      let end = p;
      while (end < buf.length && buf[end] !== 0) end++;
      return buf.toString("utf8", p, end);
    }
    const len = buf.readUInt16LE(p);
    return buf.toString("utf16le", p + 2, p + 2 + len * 2);
  };
}

/** Returns android:versionName from binary AndroidManifest.xml bytes. */
export function manifestVersionName(buf) {
  if (buf.length < 8 || buf.readUInt16LE(0) !== 0x0003) {
    throw new Error("AndroidManifest.xml is not Android binary XML");
  }
  let pool = null;
  let p = buf.readUInt16LE(2);
  while (p + 8 <= buf.length) {
    const type = buf.readUInt16LE(p);
    const size = buf.readUInt32LE(p + 4);
    if (size === 0) break;
    if (type === 0x0001) {
      pool = readStringPool(buf, p);
    } else if (type === 0x0102) {
      if (!pool) throw new Error("start element before string pool");
      if (pool(buf.readUInt32LE(p + 20)) === "manifest") {
        const attrStart = buf.readUInt16LE(p + 24);
        const attrSize = buf.readUInt16LE(p + 26);
        const attrCount = buf.readUInt16LE(p + 28);
        const base = p + 16 + attrStart;
        for (let i = 0; i < attrCount; i++) {
          const a = base + i * attrSize;
          const ns = buf.readUInt32LE(a);
          if (ns === 0xffffffff || pool(ns) !== "http://schemas.android.com/apk/res/android") continue;
          if (pool(buf.readUInt32LE(a + 4)) !== "versionName") continue;
          const raw = buf.readUInt32LE(a + 8);
          const dataType = buf[a + 15];
          const data = buf.readUInt32LE(a + 16);
          const value = raw !== 0xffffffff ? pool(raw) : dataType === 0x03 ? pool(data) : null;
          if (value) return value;
        }
        throw new Error("the manifest has no android:versionName");
      }
    }
    p += size;
  }
  throw new Error("no <manifest> element in AndroidManifest.xml");
}

/** Returns android:versionName of the APK at `file`. */
export function apkVersionName(file) {
  return manifestVersionName(readManifestEntry(readFileSync(file)));
}
