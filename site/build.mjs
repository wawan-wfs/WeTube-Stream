// Builds the static site into ./dist (English at /, Indonesian at /id/).
// Release data comes live from the GitHub API at build time and falls back to .github/release-notes/*.md.
import { createHash } from 'node:crypto';
import { cp, mkdir, readFile, readdir, rm, stat, writeFile } from 'node:fs/promises';
import { execFileSync } from 'node:child_process';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import en from './src/i18n/en.mjs';
import id from './src/i18n/id.mjs';
import { renderPage } from './src/page.mjs';
import { REPO } from './src/assets/shared.js';

const root = path.dirname(fileURLToPath(import.meta.url));
const repoRoot = path.resolve(root, '..');
const out = path.join(root, 'dist');
const SITE_URL = (process.env.SITE_URL || 'https://wawan-wfs.github.io/WeTube-Stream/').replace(/\/?$/, '/');
const token = process.env.GITHUB_TOKEN || process.env.GH_TOKEN || '';

const rank = { alpha: 0, beta: 1, rc: 2 };
function stripVerPrefix(tag) {
  return String(tag || '').trim().replace(/^(?:(?:desktop|mobile|android)-)?v/i, '');
}
function verKey(tag) {
  const m = /^(\d+)\.(\d+)\.(\d+)(?:-([a-z]+)(\d*))?/i.exec(stripVerPrefix(tag)) || [];
  const pre = m[4] ? (rank[m[4].toLowerCase()] ?? 0) : 9;
  return [Number(m[1] || 0), Number(m[2] || 0), Number(m[3] || 0), pre, Number(m[5] || 0)];
}
const cmpVer = (a, b) => {
  const x = verKey(a.tag_name);
  const y = verKey(b.tag_name);
  for (let i = 0; i < x.length; i++) if (x[i] !== y[i]) return y[i] - x[i];
  const ta = Date.parse(a.published_at || '') || 0;
  const tb = Date.parse(b.published_at || '') || 0;
  return tb - ta;
};

async function fromApi() {
  const res = await fetch(`https://api.github.com/repos/${REPO}/releases?per_page=20`, {
    headers: {
      Accept: 'application/vnd.github+json',
      'User-Agent': 'wetube-stream-site-build',
      ...(token ? { Authorization: `Bearer ${token}` } : {}),
    },
    signal: AbortSignal.timeout(15000),
  });
  if (!res.ok) throw new Error(`GitHub API ${res.status}`);
  const list = (await res.json()).filter((r) => !r.draft);
  if (!list.length) throw new Error('no releases');
  return list
    .map((r) => ({
      tag_name: r.tag_name,
      name: r.name,
      body: r.body || '',
      prerelease: !!r.prerelease,
      published_at: r.published_at,
      html_url: r.html_url,
      assets: (r.assets || []).map((a) => ({ name: a.name, size: a.size, digest: a.digest || '', browser_download_url: a.browser_download_url })),
    }))
    .sort(cmpVer);
}

async function fromNotes() {
  const dir = path.join(repoRoot, '.github', 'release-notes');
  const files = (await readdir(dir)).filter((f) => /^(?:(?:desktop|mobile|android)-)?v\d.*\.md$/i.test(f));
  const list = [];
  for (const f of files) {
    const tag = f.replace(/\.md$/, '');
    const cleanVer = stripVerPrefix(tag);
    let date = '';
    try {
      date = execFileSync('git', ['log', '-1', '--format=%cI', '--', path.join('.github', 'release-notes', f)], { cwd: repoRoot, encoding: 'utf8' }).trim();
    } catch {}
    if (!date) date = (await stat(path.join(dir, f))).mtime.toISOString();
    list.push({
      tag_name: tag,
      name: `WeTube Stream ${cleanVer}`,
      body: await readFile(path.join(dir, f), 'utf8'),
      prerelease: /-/.test(cleanVer),
      published_at: date,
      html_url: `https://github.com/${REPO}/releases/tag/${tag}`,
      assets: [],
    });
  }
  if (!list.length) throw new Error('no release notes found');
  return list.sort(cmpVer);
}

async function getReleases() {
  try {
    const list = await fromApi();
    console.log(`releases: ${list.length} from the GitHub API (latest ${list[0].tag_name})`);
    return list;
  } catch (e) {
    console.warn(`releases: GitHub API unavailable (${e.message}); using .github/release-notes`);
    const list = await fromNotes();
    console.log(`releases: ${list.length} from release notes (latest ${list[0].tag_name})`);
    return list;
  }
}

async function copyDir(from, to) {
  await mkdir(to, { recursive: true });
  await cp(from, to, { recursive: true });
}

async function main() {
  const rel = await getReleases();
  await rm(out, { recursive: true, force: true });
  await mkdir(out, { recursive: true });
  await copyDir(path.join(root, 'public'), out);
  await copyDir(path.join(root, 'src', 'assets'), path.join(out, 'assets'));

  // Screenshots: whatever is in public/img (refresh them with `node site/refresh.mjs`).
  const jpgs = (await readdir(path.join(root, 'public', 'img'))).filter((f) => f.endsWith('.jpg')).sort();
  const imgs = new Set(jpgs.map((f) => f.slice(0, -4)));
  const hash = createHash('sha1');
  for (const f of jpgs) hash.update(f).update(await readFile(path.join(root, 'public', 'img', f)));
  const imgVer = hash.digest('hex').slice(0, 8);
  let dims = {};
  try {
    dims = JSON.parse(await readFile(path.join(root, 'src', 'shots.json'), 'utf8'));
  } catch {}
  const common = { siteUrl: SITE_URL, rel, year: new Date().getUTCFullYear(), googleVerification: process.env.GOOGLE_SITE_VERIFICATION || '', imgs, imgVer, dims };
  await writeFile(path.join(out, 'index.html'), renderPage({ ...common, t: en, p: './', lang: 'en' }));
  await mkdir(path.join(out, 'id'), { recursive: true });
  await writeFile(path.join(out, 'id', 'index.html'), renderPage({ ...common, t: id, p: '../', lang: 'id' }));

  const lastmod = (rel[0].published_at || new Date().toISOString()).slice(0, 10);
  const today = new Date().toISOString().slice(0, 10);
  const shots = ['desktop-home-dark', 'desktop-watch-dark', 'tablet-home-landscape', 'mobile-home-dark', 'mobile-watch-dark'];
  const url = (loc, self, other, otherLoc) => `  <url>
    <loc>${loc}</loc>
    <lastmod>${today > lastmod ? today : lastmod}</lastmod>
    <changefreq>weekly</changefreq>
    <priority>${self === 'en' ? '1.0' : '0.9'}</priority>
    <xhtml:link rel="alternate" hreflang="en" href="${SITE_URL}"/>
    <xhtml:link rel="alternate" hreflang="id" href="${SITE_URL}id/"/>
    <xhtml:link rel="alternate" hreflang="x-default" href="${SITE_URL}"/>
    <image:image><image:loc>${SITE_URL}og-${self}.jpg</image:loc></image:image>
${shots.map((s) => `    <image:image><image:loc>${SITE_URL}img/${s}.jpg</image:loc></image:image>`).join('\n')}
  </url>`;
  await writeFile(
    path.join(out, 'sitemap.xml'),
    `<?xml version="1.0" encoding="UTF-8"?>
<urlset xmlns="http://www.sitemaps.org/schemas/sitemap/0.9" xmlns:xhtml="http://www.w3.org/1999/xhtml" xmlns:image="http://www.google.com/schemas/sitemap-image/1.1">
${url(SITE_URL, 'en')}
${url(`${SITE_URL}id/`, 'id')}
</urlset>
`,
  );
  await writeFile(path.join(out, 'robots.txt'), `User-agent: *\nAllow: /\n\nSitemap: ${SITE_URL}sitemap.xml\n`);
  if (process.env.CPANEL !== '1') {
    await writeFile(path.join(out, '.nojekyll'), '');
  }
  await writeFile(
    path.join(out, 'manifest.webmanifest'),
    JSON.stringify(
      {
        name: 'WeTube Stream',
        short_name: 'WeTube',
        description: en.meta.description,
        start_url: './',
        scope: './',
        display: 'browser',
        background_color: '#09080d',
        theme_color: '#09080d',
        icons: [
          { src: 'icon-192.png', sizes: '192x192', type: 'image/png' },
          { src: 'icon-512.png', sizes: '512x512', type: 'image/png', purpose: 'any' },
        ],
      },
      null,
      2,
    ),
  );
  const homeHref = process.env.CPANEL === '1' ? '/' : SITE_URL;
  await writeFile(
    path.join(out, '404.html'),
    `<!doctype html><html lang="en"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"><meta name="robots" content="noindex"><title>Page not found · WeTube Stream</title><style>body{margin:0;min-height:100vh;display:grid;place-items:center;background:#09080d;color:#f6f3fb;font:16px/1.6 system-ui,sans-serif;text-align:center;padding:24px}a{color:#fff;background:#b81457;padding:12px 22px;border-radius:999px;text-decoration:none;font-weight:700;display:inline-block;margin-top:18px}h1{font-size:2.4rem;margin:0}</style></head><body><main><h1>This page isn't here.</h1><p>The link may be old. The latest WeTube Stream is on the home page.</p><a href="${homeHref}">Back to WeTube Stream</a></main></body></html>`,
  );
  console.log(`built ${path.relative(repoRoot, out)} for ${SITE_URL}`);
}

main().catch((e) => {
  console.error(e);
  process.exit(1);
});
