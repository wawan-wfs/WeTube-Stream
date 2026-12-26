// Sanity checks for site/dist:  node site/check.mjs
// Every local href/src resolves, #anchors exist, JSON-LD parses, ids are unique, images have alt + size.
import { readFile, stat } from 'node:fs/promises';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const dist = path.join(path.dirname(fileURLToPath(import.meta.url)), 'dist');
let bad = 0;
const fail = (m) => {
  bad++;
  console.error('✗', m);
};
const exists = (f) => stat(f).then(() => true, () => false);

for (const page of ['index.html', 'id/index.html']) {
  const file = path.join(dist, page);
  const html = await readFile(file, 'utf8');
  const dir = path.dirname(file);
  const ids = [...html.matchAll(/\sid="([^"]+)"/g)].map((m) => m[1]);
  const dup = ids.filter((x, i) => ids.indexOf(x) !== i);
  if (dup.length) fail(`${page}: duplicate ids ${[...new Set(dup)].join(', ')}`);
  const idset = new Set(ids);
  let n = 0;
  for (const m of html.matchAll(/\s(?:href|src)="([^"]+)"/g)) {
    const u = m[1];
    if (/^(https?:|mailto:|data:|javascript:)/.test(u)) continue;
    n++;
    if (u.startsWith('#')) {
      if (u.length > 1 && !idset.has(u.slice(1))) fail(`${page}: missing anchor ${u}`);
      continue;
    }
    const clean = u.split('#')[0].split('?')[0];
    const target = path.join(dir, clean);
    const ok = (await exists(target)) && ((await stat(target)).isFile() || (await exists(path.join(target, 'index.html'))));
    if (!ok) fail(`${page}: broken ${u}`);
  }
  for (const m of html.matchAll(/<script type="application\/ld\+json">([\s\S]*?)<\/script>/g)) {
    try {
      JSON.parse(m[1]);
    } catch (e) {
      fail(`${page}: bad JSON-LD ${e.message}`);
    }
  }
  for (const m of html.matchAll(/<img\b[^>]*>/g)) {
    if (!/\balt="/.test(m[0])) fail(`${page}: img without alt ${m[0].slice(0, 80)}`);
    if (!/\bwidth="\d+"/.test(m[0]) || !/\bheight="\d+"/.test(m[0])) fail(`${page}: img without size ${m[0].slice(0, 80)}`);
  }
  if (!/<html lang="/.test(html) || !/<title>[^<]+<\/title>/.test(html) || !/rel="canonical"/.test(html)) fail(`${page}: missing lang/title/canonical`);
  console.log(`${page}: ${n} local refs, ${ids.length} ids checked`);
}
for (const f of ['sitemap.xml', 'robots.txt', '404.html', 'manifest.webmanifest', '.htaccess', 'og-en.jpg', 'og-id.jpg']) {
  if (!(await exists(path.join(dist, f)))) fail(`missing ${f}`);
}
const sm = await readFile(path.join(dist, 'sitemap.xml'), 'utf8');
for (const m of sm.matchAll(/<image:loc>[^<]*\/(img\/[^<]+)<\/image:loc>/g)) {
  if (!(await exists(path.join(dist, m[1])))) fail(`sitemap image missing: ${m[1]}`);
}
console.log(bad ? `${bad} problem(s)` : 'all checks passed');
process.exit(bad ? 1 : 0);
