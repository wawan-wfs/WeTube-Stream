// Shared by build.mjs (static HTML, crawlable) and app.js (live refresh from the GitHub Releases API).
export { renderMarkdown, plainText } from './md.js';

export const REPO = 'wawan-wfs/WeTube-Stream';
export const REPO_URL = `https://github.com/${REPO}`;

/** One row per downloadable file; `file(v)` is the exact asset name the release workflow publishes. */
export const PKGS = [
  { os: 'windows', id: 'win-setup', best: true, arch: 'x64', file: (v) => `WeTubeStream-${v}-windows-x64-setup.exe` },
  { os: 'windows', id: 'win-portable', arch: 'x64', file: (v) => `WeTubeStream-${v}-windows-x64-portable.zip` },
  { os: 'windows', id: 'win-arm-setup', arch: 'arm64', file: (v) => `WeTubeStream-${v}-windows-arm64-setup.exe` },
  { os: 'windows', id: 'win-arm-portable', arch: 'arm64', file: (v) => `WeTubeStream-${v}-windows-arm64-portable.zip` },
  { os: 'macos', id: 'mac-arm-dmg', best: true, arch: 'arm64', file: (v) => `WeTubeStream-${v}-macos-arm64.dmg` },
  { os: 'macos', id: 'mac-x64-dmg', arch: 'x64', file: (v) => `WeTubeStream-${v}-macos-x86_64.dmg` },
  { os: 'macos', id: 'mac-arm-zip', arch: 'arm64', file: (v) => `WeTubeStream-${v}-macos-arm64-portable.zip` },
  { os: 'macos', id: 'mac-x64-zip', arch: 'x64', file: (v) => `WeTubeStream-${v}-macos-x86_64-portable.zip` },
  { os: 'linux', id: 'linux-appimage', best: true, file: (v) => `WeTubeStream-${v}-linux-x86_64.AppImage` },
  { os: 'linux', id: 'linux-deb', file: (v) => `wetube-stream_${v}_amd64.deb` },
  { os: 'linux', id: 'linux-rpm', file: (v) => `wetube-stream-${v}.x86_64.rpm` },
  { os: 'linux', id: 'linux-tar', file: (v) => `WeTubeStream-${v}-linux-x86_64-portable.tar.gz` },
  { os: 'android', id: 'and-arm64', best: true, abi: 'arm64-v8a', file: (v) => `WeTubeStream-${v}-android-arm64-v8a.apk` },
  { os: 'android', id: 'and-v7', abi: 'armeabi-v7a', file: (v) => `WeTubeStream-${v}-android-armeabi-v7a.apk` },
  { os: 'android', id: 'and-x64', abi: 'x86_64', file: (v) => `WeTubeStream-${v}-android-x86_64.apk` },
  { os: 'android', id: 'and-uni', abi: 'universal', file: (v) => `WeTubeStream-${v}-android-universal.apk` },
];
export const OS_ORDER = ['windows', 'macos', 'linux', 'android'];

/** Which package is the best default for a detected platform. */
export function recommendedId(os, arch) {
  if (os === 'windows') return arch === 'arm64' ? 'win-arm-setup' : 'win-setup';
  if (os === 'linux') return 'linux-appimage';
  if (os === 'macos') return arch === 'x64' ? 'mac-x64-dmg' : 'mac-arm-dmg';
  if (os === 'android') return arch === 'x64' ? 'and-x64' : arch === 'arm32' ? 'and-v7' : 'and-arm64';
  return null;
}

export const esc = (s) =>
  String(s ?? '')
    .replace(/&/g, '&amp;')
    .replace(/</g, '&lt;')
    .replace(/>/g, '&gt;')
    .replace(/"/g, '&quot;');

export function fmtBytes(n) {
  if (!n) return '';
  const mb = n / 1048576;
  return mb >= 100 ? `${Math.round(mb)} MB` : `${mb.toFixed(1)} MB`;
}

export function fmtDate(iso, locale) {
  if (!iso) return '';
  try {
    return new Intl.DateTimeFormat(locale, { year: 'numeric', month: 'long', day: 'numeric', timeZone: 'UTC' }).format(new Date(iso));
  } catch {
    return String(iso).slice(0, 10);
  }
}

/** Strips `desktop-v`, `mobile-v`, `android-v`, or `v` prefix from a release tag. */
export function stripTagPrefix(tag) {
  return String(tag || '').trim().replace(/^(?:(?:desktop|mobile|android)-)?v/i, '');
}

export function isDesktopRelease(release) {
  const tag = String(release?.tag_name || '').trim().toLowerCase();
  if (/^(?:mobile|android)-v\d/.test(tag)) return false;
  if (/^desktop-v\d/.test(tag)) return true;
  if (!/^v\d/.test(tag)) return false;
  const assets = release?.assets || [];
  if (!assets.length) return true;
  return assets.some((a) => a?.name && !a.name.endsWith('.apk') && a.name !== 'SHA256SUMS.txt');
}

export function isMobileRelease(release) {
  const tag = String(release?.tag_name || '').trim().toLowerCase();
  if (/^desktop-v\d/.test(tag)) return false;
  if (/^(?:mobile|android)-v\d/.test(tag)) return true;
  if (!/^v\d/.test(tag)) return false;
  const assets = release?.assets || [];
  if (!assets.length) return true;
  return assets.some((a) => a?.name && a.name.endsWith('.apk'));
}

export function pickDesktopRelease(releases) {
  return (releases || []).find(isDesktopRelease) || releases?.[0] || null;
}

export function pickMobileRelease(releases) {
  return (releases || []).find(isMobileRelease) || releases?.[0] || null;
}

/** Turns a single release (GitHub API shape) into resolved package rows. */
export function resolvePackages(release, onlyOses = null) {
  const v = stripTagPrefix(release?.tag_name);
  const assets = release?.assets || [];
  const byName = new Map(assets.map((a) => [a.name, a]));
  const rows = [];
  for (const p of PKGS) {
    if (onlyOses && !onlyOses.has(p.os)) continue;
    const name = p.file(v);
    const a = byName.get(name);
    if (assets.length && !a) continue; // listed assets are the truth when we have them
    rows.push({
      ...p,
      tag: release.tag_name,
      name,
      size: a?.size || 0,
      sha: a?.digest ? String(a.digest).replace(/^sha256:/, '') : '',
      url: a?.browser_download_url || `${REPO_URL}/releases/download/${release.tag_name}/${name}`,
    });
  }
  return rows;
}

/** Resolves Desktop rows from the latest desktop release and Android rows from the latest mobile release. */
export function resolvePlatformPackages(releases) {
  const desktopRel = pickDesktopRelease(releases);
  const mobileRel = pickMobileRelease(releases);
  const desktopRows = desktopRel ? resolvePackages(desktopRel, new Set(['windows', 'macos', 'linux'])) : [];
  const mobileRows = mobileRel ? resolvePackages(mobileRel, new Set(['android'])) : [];
  return [...desktopRows, ...mobileRows];
}

const OS_ICON = { windows: 'i-windows', macos: 'i-mac', linux: 'i-linux', android: 'i-android' };
export const osIcon = (os) => OS_ICON[os] || 'i-download';
export const icon = (id, cls = '') => `<svg class="ico ${cls}" aria-hidden="true"><use href="#${id}"/></svg>`;

/** The four tab panels of the download section. `bestIds` is the set of rows flagged Recommended. */
export function renderPanels(t, rows, bestIds) {
  return OS_ORDER.map((os, i) => {
    const list = rows.filter((r) => r.os === os);
    const body = list
      .map((r) => {
        const best = bestIds.has(r.id);
        const meta = t.pkg[r.id] || { title: r.name, desc: '' };
        return `<div class="pkg${best ? ' is-best' : ''}" data-pkg="${r.id}">
  <div><h3>${esc(meta.title)}${best ? ` <span class="tag">${esc(t.dl.recommended)}</span>` : ''}</h3><p>${esc(meta.desc)}</p></div>
  <div class="fn"><code>${esc(r.name)}</code>${r.size ? `<span>${fmtBytes(r.size)}</span>` : ''}${
    r.sha
      ? `<button class="copy" type="button" data-copy="${esc(r.sha)}" title="${esc(t.dl.copySha)}">${icon('i-copy')}<span>SHA-256 ${esc(r.sha.slice(0, 10))}…</span></button>`
      : ''
  }</div>
  <a class="btn btn--dark" href="${esc(r.url)}" rel="noopener">${icon('i-download')}<span>${esc(t.dl.download)}</span></a>
</div>`;
      })
      .join('\n');
    return `<div class="pkgs" role="tabpanel" id="panel-${os}" aria-labelledby="tab-${os}" data-os="${os}"${i ? ' hidden' : ''}>${body}</div>`;
  }).join('\n');
}

/** The notes repeat the version as their first heading; the page already shows it. */
export function cleanBody(body) {
  return String(body || '').replace(/^\s*#{1,3}\s*WeTube Stream[^\n]*\n+/i, '');
}

/** Optional platform chip for split desktop/mobile release tags. */
export function releaseTrackChip(tag) {
  const lower = String(tag || '').trim().toLowerCase();
  if (/^desktop-v\d/.test(lower)) return `<span class="chip"><i></i>Desktop</span>`;
  if (/^(?:mobile|android)-v\d/.test(lower)) return `<span class="chip"><i></i>Android</span>`;
  return '';
}

/** Changelog list: newest open, the rest collapsed. */
export function renderChangelog(t, releases, renderMd, locale, max = 6) {
  return releases
    .slice(0, max)
    .map((r, i) => {
      const date = fmtDate(r.published_at, locale);
      const track = releaseTrackChip(r.tag_name);
      const pre = r.prerelease ? `<span class="chip chip--warn"><i></i>${esc(t.cl.pre)}</span>` : '';
      const link = `<a class="btn btn--ghost btn--sm" href="${esc(r.html_url || `${REPO_URL}/releases/tag/${r.tag_name}`)}" rel="noopener">${icon('i-github', 'ico--fill')} ${esc(t.cl.onGithub)}</a>`;
      const head = `<span class="tagname">${esc(r.tag_name)}</span>${track}${pre}<span class="date">${esc(date)}</span>`;
      const body = `<div class="rel-body">${renderMd(cleanBody(r.body))}</div>`;
      return i === 0
        ? `<article class="rel" id="rel-latest"><div class="rel-bar">${head}<span class="grow"></span>${link}</div>${body}</article>`
        : `<details class="rel"><summary>${head}<span class="grow"></span>${icon('i-chevron')}</summary>${body}<p class="more-rel">${link}</p></details>`;
    })
    .join('\n');
}
