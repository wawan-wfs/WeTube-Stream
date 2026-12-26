// Builds site/dist with cPanel defaults and packages a Linux-compatible ZIP into dist/wetube-stream-landing-cpanel.zip.
import { execFileSync } from 'node:child_process';
import { mkdir, readFile, readdir, stat, writeFile } from 'node:fs/promises';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import { deflateRawSync } from 'node:zlib';

const siteRoot = path.dirname(fileURLToPath(import.meta.url));
const repoRoot = path.resolve(siteRoot, '..');
const distSrc = path.join(siteRoot, 'dist');
const outDir = path.join(repoRoot, 'dist');
const zipPath = path.join(outDir, 'wetube-stream-landing-cpanel.zip');

// Standard CRC-32 table (IEEE 802.3)
const CRC_TABLE = new Uint32Array(256);
for (let i = 0; i < 256; i++) {
  let c = i;
  for (let k = 0; k < 8; k++) c = (c & 1) ? (0xedb88320 ^ (c >>> 1)) : (c >>> 1);
  CRC_TABLE[i] = c >>> 0;
}

function crc32(buf) {
  let c = 0xffffffff;
  for (let i = 0; i < buf.length; i++) c = CRC_TABLE[(c ^ buf[i]) & 0xff] ^ (c >>> 8);
  return (c ^ 0xffffffff) >>> 0;
}

function dosTimeDate(d) {
  const dt = new Date(d);
  const time = ((dt.getHours() & 0x1f) << 11) | ((dt.getMinutes() & 0x3f) << 5) | ((dt.getSeconds() >> 1) & 0x1f);
  const date = (((Math.max(1980, dt.getFullYear()) - 1980) & 0x7f) << 9) | (((dt.getMonth() + 1) & 0x0f) << 5) | (dt.getDate() & 0x1f);
  return { time, date };
}

async function collectFiles(dir, prefix = '') {
  const entries = (await readdir(dir, { withFileTypes: true })).sort((a, b) => a.name.localeCompare(b.name));
  const files = [];
  for (const ent of entries) {
    const rel = prefix ? `${prefix}/${ent.name}` : ent.name;
    const full = path.join(dir, ent.name);
    if (ent.isDirectory()) {
      files.push(...(await collectFiles(full, rel)));
    } else if (ent.isFile() && rel !== '.nojekyll') {
      files.push({ rel, full });
    }
  }
  return files;
}

function createZip(items) {
  const localParts = [];
  const centralParts = [];
  let offset = 0;

  for (const item of items) {
    const nameBuf = Buffer.from(item.rel, 'utf8');
    const raw = item.data;
    const zipped = deflateRawSync(raw, { level: 9 });
    const useDeflate = zipped.length < raw.length;
    const payload = useDeflate ? zipped : raw;
    const method = useDeflate ? 8 : 0;
    const crc = crc32(raw);
    const { time, date } = dosTimeDate(item.mtime);

    const lfh = Buffer.alloc(30);
    lfh.writeUInt32LE(0x04034b50, 0);
    lfh.writeUInt16LE(20, 4); // version needed
    lfh.writeUInt16LE(0x0800, 6); // UTF-8 filename flag
    lfh.writeUInt16LE(method, 8);
    lfh.writeUInt16LE(time, 10);
    lfh.writeUInt16LE(date, 12);
    lfh.writeUInt32LE(crc, 14);
    lfh.writeUInt32LE(payload.length, 18);
    lfh.writeUInt32LE(raw.length, 22);
    lfh.writeUInt16LE(nameBuf.length, 26);
    lfh.writeUInt16LE(0, 28);

    localParts.push(lfh, nameBuf, payload);

    const cdh = Buffer.alloc(46);
    cdh.writeUInt32LE(0x02014b50, 0);
    cdh.writeUInt16LE((3 << 8) | 20, 4); // Unix host + v2.0
    cdh.writeUInt16LE(20, 6);
    cdh.writeUInt16LE(0x0800, 8);
    cdh.writeUInt16LE(method, 10);
    cdh.writeUInt16LE(time, 12);
    cdh.writeUInt16LE(date, 14);
    cdh.writeUInt32LE(crc, 16);
    cdh.writeUInt32LE(payload.length, 20);
    cdh.writeUInt32LE(raw.length, 24);
    cdh.writeUInt16LE(nameBuf.length, 28);
    cdh.writeUInt16LE(0, 30);
    cdh.writeUInt16LE(0, 32);
    cdh.writeUInt16LE(0, 34);
    cdh.writeUInt16LE(0, 36);
    cdh.writeUInt32LE((0o100644 << 16) >>> 0, 38); // rw-r--r-- permissions for Linux cPanel extract
    cdh.writeUInt32LE(offset, 42);

    centralParts.push(cdh, nameBuf);
    offset += lfh.length + nameBuf.length + payload.length;
  }

  const centralBuf = Buffer.concat(centralParts);
  const eocd = Buffer.alloc(22);
  eocd.writeUInt32LE(0x06054b50, 0);
  eocd.writeUInt16LE(0, 4);
  eocd.writeUInt16LE(0, 6);
  eocd.writeUInt16LE(items.length, 8);
  eocd.writeUInt16LE(items.length, 10);
  eocd.writeUInt32LE(centralBuf.length, 12);
  eocd.writeUInt32LE(offset, 16);
  eocd.writeUInt16LE(0, 20);

  return Buffer.concat([...localParts, centralBuf, eocd]);
}

async function main() {
  execFileSync(process.execPath, [path.join(siteRoot, 'build.mjs')], {
    cwd: repoRoot,
    stdio: 'inherit',
    env: { ...process.env, CPANEL: '1' },
  });

  const fileList = await collectFiles(distSrc);
  const items = await Promise.all(
    fileList.map(async (f) => ({
      rel: f.rel,
      data: await readFile(f.full),
      mtime: (await stat(f.full)).mtimeMs,
    })),
  );

  const required = ['.htaccess', 'index.html', 'id/index.html', 'og-en.jpg', 'og-id.jpg', 'sitemap.xml', 'robots.txt', '404.html'];
  for (const r of required) {
    if (!items.some((i) => i.rel === r)) throw new Error(`Missing required cPanel root entry: ${r}`);
  }
  for (const og of ['og-en.jpg', 'og-id.jpg']) {
    const entry = items.find((i) => i.rel === og);
    if (entry.data.length > 300 * 1024) {
      throw new Error(`${og} exceeds WhatsApp 300 KB og:image limit (${entry.data.length} bytes)`);
    }
  }
  if (items.some((i) => i.rel.includes('\\'))) {
    throw new Error('Detected Windows backslash in ZIP entry path');
  }

  await mkdir(outDir, { recursive: true });
  const zipBuf = createZip(items);
  await writeFile(zipPath, zipBuf);
  const mb = (zipBuf.length / (1024 * 1024)).toFixed(2);
  console.log(`packed ${items.length} files (${mb} MB) -> ${path.relative(repoRoot, zipPath)}`);
}

main().catch((e) => {
  console.error(e);
  process.exit(1);
});
