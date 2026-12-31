import {
  OS_ORDER,
  REPO,
  REPO_URL,
  esc,
  fmtBytes,
  fmtDate,
  osIcon,
  pickDesktopRelease,
  pickMobileRelease,
  recommendedId,
  renderChangelog,
  renderMarkdown,
  renderPanels,
  resolvePackages,
  resolvePlatformPackages,
  stripTagPrefix,
} from './shared.js';

const bootEl = document.getElementById('boot');
const boot = bootEl ? JSON.parse(bootEl.textContent) : null;

const CACHE_KEY = 'wetube_stream_releases_v1';
const CACHE_TTL_MS = 15 * 60 * 1000;

let currentReleases = [boot?.desktopLatest, boot?.mobileLatest, boot?.latest].filter(
  (r, i, arr) => r && arr.findIndex((x) => x.tag_name === r.tag_name) === i,
);
let currentDevice = { os: 'other', arch: 'unknown' };

function readCache() {
  try {
    const raw = localStorage.getItem(CACHE_KEY);
    if (!raw) return null;
    const parsed = JSON.parse(raw);
    if (!Array.isArray(parsed?.releases) || !parsed.releases.length) return null;
    return parsed;
  } catch {
    return null;
  }
}

function writeCache(releases) {
  try {
    localStorage.setItem(CACHE_KEY, JSON.stringify({ ts: Date.now(), releases }));
  } catch {}
}

function cmpVer(a, b) {
  const rank = { alpha: 0, beta: 1, rc: 2 };
  const key = (tag) => {
    const m = /^(\d+)\.(\d+)\.(\d+)(?:-([a-z]+)(\d*))?/i.exec(stripTagPrefix(tag)) || [];
    const pre = m[4] ? (rank[m[4].toLowerCase()] ?? 0) : 9;
    return [Number(m[1] || 0), Number(m[2] || 0), Number(m[3] || 0), pre, Number(m[5] || 0)];
  };
  const x = key(a.tag_name);
  const y = key(b.tag_name);
  for (let i = 0; i < x.length; i++) if (x[i] !== y[i]) return y[i] - x[i];
  const ta = Date.parse(a.published_at || '') || 0;
  const tb = Date.parse(b.published_at || '') || 0;
  return tb - ta;
}

function webglGpuRenderer() {
  try {
    const canvas = document.createElement('canvas');
    const gl = canvas.getContext('webgl') || canvas.getContext('experimental-webgl');
    if (!gl) return '';
    const dbg = gl.getExtension('WEBGL_debug_renderer_info');
    return dbg ? String(gl.getParameter(dbg.UNMASKED_RENDERER_WEBGL) || '') : String(gl.getParameter(gl.RENDERER) || '');
  } catch {
    return '';
  }
}

async function detectDevice() {
  const ua = navigator.userAgent || '';
  const lUa = ua.toLowerCase();
  const plat = String(navigator.userAgentData?.platform || navigator.platform || '').toLowerCase();
  const touch = navigator.maxTouchPoints || 0;

  let hi = null;
  if (navigator.userAgentData?.getHighEntropyValues) {
    try {
      hi = await navigator.userAgentData.getHighEntropyValues(['architecture', 'bitness', 'platform']);
    } catch {}
  }

  const rawArch = String(hi?.architecture || '').toLowerCase();
  const rawPlat = String(hi?.platform || plat).toLowerCase();

  let os = 'other';
  if (/iphone|ipad|ipod/.test(lUa) || (/mac/.test(rawPlat) && touch > 1)) {
    os = 'ios';
  } else if (/android/.test(lUa) || /android/.test(rawPlat)) {
    os = 'android';
  } else if (/win/.test(rawPlat) || /windows/.test(lUa)) {
    os = 'windows';
  } else if (/mac/.test(rawPlat) || /macintosh|darwin/.test(lUa)) {
    os = 'macos';
  } else if (/linux|x11|cros/.test(rawPlat) || /linux/.test(lUa)) {
    os = 'linux';
  }

  let arch = 'x64';
  if (os === 'macos') {
    if (rawArch.includes('arm')) arch = 'arm64';
    else if (rawArch.includes('x86')) arch = 'x64';
    else {
      const gpu = webglGpuRenderer().toLowerCase();
      if (gpu.includes('apple')) arch = 'arm64';
      else if (gpu.includes('intel') || gpu.includes('amd') || gpu.includes('radeon')) arch = 'x64';
      else arch = 'arm64';
    }
  } else if (os === 'android') {
    if (/x86_64|x64|amd64|intel/.test(lUa) || rawArch.includes('x86')) arch = 'x64';
    else if (/armeabi|armv7|arm32/.test(lUa)) arch = 'arm32';
    else arch = 'arm64';
  }

  return { os, arch };
}

function getBestIds(os, arch) {
  const set = new Set();
  for (const candOs of OS_ORDER) {
    const id = candOs === os ? recommendedId(os, arch) : recommendedId(candOs, 'arm64');
    if (id) set.add(id);
  }
  return set;
}

function selectDlTab(os) {
  const tablist = document.querySelector('[data-tabs="dl"]');
  const panels = document.getElementById('panels');
  if (!tablist || !panels || !OS_ORDER.includes(os)) return;
  for (const btn of tablist.querySelectorAll('[role="tab"]')) {
    const active = btn.dataset.k === os;
    btn.setAttribute('aria-selected', String(active));
    btn.tabIndex = active ? 0 : -1;
  }
  for (const p of panels.querySelectorAll('[role="tabpanel"]')) {
    p.hidden = p.dataset.os !== os;
  }
  const hint = document.getElementById('android-hint');
  if (hint) hint.hidden = os !== 'android';
}

function activeReleaseForOs(os) {
  if (currentReleases.length) {
    return os === 'android'
      ? pickMobileRelease(currentReleases)
      : pickDesktopRelease(currentReleases);
  }
  return os === 'android'
    ? (boot?.mobileLatest || boot?.latest || null)
    : (boot?.desktopLatest || boot?.latest || null);
}

function applyDeviceToUI() {
  if (!boot) return;
  const { os, arch } = currentDevice;
  const latest = activeReleaseForOs(os);
  const tag = latest?.tag_name || '';
  const rows = currentReleases.length
    ? resolvePlatformPackages(currentReleases)
    : [
        ...(boot.desktopLatest ? resolvePackages(boot.desktopLatest, new Set(['windows', 'macos', 'linux'])) : []),
        ...(boot.mobileLatest ? resolvePackages(boot.mobileLatest, new Set(['android'])) : []),
        ...(!boot.desktopLatest && !boot.mobileLatest && boot.latest ? resolvePackages(boot.latest) : []),
      ];
  const recId = recommendedId(os, arch);
  const recPkg = rows.find((r) => r.id === recId);
  const dlText = boot.t.hero.dl[os] || boot.t.hero.dl.other;
  const icoId = osIcon(os);

  for (const el of document.querySelectorAll('.hero-meta [data-ver]')) {
    if (tag) el.textContent = tag;
  }
  for (const el of document.querySelectorAll('.hero-meta [data-rel-kind]')) {
    if (latest) el.textContent = latest.prerelease ? boot.t.dl.pre : boot.t.dl.stable;
  }
  for (const chip of document.querySelectorAll('.hero-meta .chip')) {
    if (latest) chip.classList.toggle('chip--warn', !!latest.prerelease);
  }

  for (const btn of document.querySelectorAll('[data-dl="auto"]')) {
    const use = btn.querySelector('svg use');
    const lbl = btn.querySelector('[data-dl-label]');
    const sub = btn.querySelector('[data-dl-sub]');
    if (recPkg) {
      btn.href = recPkg.url;
      btn.setAttribute('rel', 'noopener');
      if (use) use.setAttribute('href', `#${icoId}`);
      if (lbl) lbl.textContent = dlText;
      const metaTitle = boot.t.pkg[recPkg.id]?.title || recPkg.name;
      const bits = [metaTitle, tag, fmtBytes(recPkg.size)].filter(Boolean);
      if (sub) sub.textContent = bits.join(' · ');
    } else {
      btn.href = '#download';
      btn.removeAttribute('rel');
      if (use) use.setAttribute('href', '#i-download');
      if (lbl) lbl.textContent = boot.t.hero.dl.other;
      if (sub) {
        sub.textContent =
          os === 'ios'
            ? boot.t.hero.subIos
            : [tag, latest?.prerelease ? boot.t.dl.pre : boot.t.dl.stable].filter(Boolean).join(' · ');
      }
    }
  }

  for (const mini of document.querySelectorAll('[data-dl="auto-mini"]')) {
    const lbl = mini.querySelector('[data-dl-label]');
    if (recPkg) {
      mini.href = recPkg.url;
      mini.setAttribute('rel', 'noopener');
      if (lbl) lbl.textContent = `${boot.t.dl.download} · ${boot.t.dl.tabs[os]}`;
    } else {
      mini.href = '#download';
      mini.removeAttribute('rel');
      if (lbl) lbl.textContent = boot.t.dl.download;
    }
  }

  for (const alt of document.querySelectorAll('[data-alt]')) {
    if (os === 'macos') {
      const altPkg = rows.find((r) => r.id === (arch === 'arm64' ? 'mac-x64-dmg' : 'mac-arm-dmg'));
      const prefix = arch === 'arm64' ? boot.t.hero.altMac : boot.t.hero.altMacArm;
      const linkText = arch === 'arm64' ? boot.t.hero.altMacLink : boot.t.hero.altMacArmLink;
      const href = altPkg?.url || '#download';
      alt.innerHTML = `${esc(prefix)} <a href="${esc(href)}"${altPkg ? ' rel="noopener"' : ''}>${esc(linkText)}</a>`;
      alt.hidden = false;
    } else if (os === 'android') {
      alt.innerHTML = `${esc(boot.t.hero.altAndroid)} <a href="#download">${esc(boot.t.hero.altAndroidLink)}</a>`;
      alt.hidden = false;
    } else if (os === 'ios') {
      alt.textContent = boot.t.hero.subIos;
      alt.hidden = false;
    } else if (recPkg) {
      alt.innerHTML = `${esc(boot.t.hero.altAll)} <a href="#download">${esc(boot.t.hero.altAllLink)}</a>`;
      alt.hidden = false;
    } else {
      alt.hidden = true;
    }
  }

  // Highlight recommended OS tab in #download
  for (const btn of document.querySelectorAll('[data-tabs="dl"] [role="tab"]')) {
    const badge = btn.querySelector('.reco');
    if (badge) badge.hidden = btn.dataset.k !== os;
  }
}

function renderReleaseData(releases, isLive) {
  if (!boot || !releases?.length) return;
  currentReleases = releases;
  const desktopLatest = pickDesktopRelease(releases);
  const mobileLatest = pickMobileRelease(releases);
  const latest = desktopLatest || mobileLatest || releases[0];
  const desktopTag = desktopLatest?.tag_name || '';
  const mobileTag = mobileLatest?.tag_name || '';
  const verLabel =
    desktopTag && mobileTag && desktopTag !== mobileTag
      ? `Desktop ${desktopTag} · Android ${mobileTag}`
      : latest.tag_name || '';
  const rows = resolvePlatformPackages(releases);
  const best = getBestIds(currentDevice.os, currentDevice.arch);

  for (const el of document.querySelectorAll('.dl-meta [data-ver], [data-ver]')) el.textContent = verLabel;
  for (const el of document.querySelectorAll('[data-rel-kind]')) {
    el.textContent = latest.prerelease ? boot.t.dl.pre : boot.t.dl.stable;
  }
  for (const chip of document.querySelectorAll('.hero-meta .chip, .dl-meta .chip')) {
    chip.classList.toggle('chip--warn', !!latest.prerelease);
  }
  const pubStr = fmtDate(latest.published_at, boot.locale);
  for (const el of document.querySelectorAll('[data-pub]')) {
    if (pubStr) el.textContent = pubStr;
  }

  const activeOs =
    document.querySelector('[data-tabs="dl"] [aria-selected="true"]')?.dataset.k ||
    (OS_ORDER.includes(currentDevice.os) ? currentDevice.os : 'windows');

  const panels = document.getElementById('panels');
  if (panels && rows.length) {
    panels.innerHTML = renderPanels(boot.t, rows, best);
    selectDlTab(activeOs);
  }

  const clList = document.getElementById('cl-list');
  if (clList) {
    clList.innerHTML = renderChangelog(boot.t, releases, (s) => renderMarkdown(s, 0), boot.locale);
  }

  const liveEl = document.getElementById('cl-live');
  if (liveEl) {
    liveEl.dataset.state = isLive ? 'live' : 'offline';
    const span = liveEl.querySelector('span');
    if (span) {
      if (isLive) {
        const hhmm = new Intl.DateTimeFormat(boot.locale, { hour: '2-digit', minute: '2-digit' }).format(new Date());
        span.textContent = `${boot.t.cl.live} · ${boot.t.cl.liveAt.replace('{time}', hhmm)}`;
      } else {
        span.textContent = boot.t.cl.offline;
      }
    }
  }

  applyDeviceToUI();
}

async function loadLiveReleases() {
  const cached = readCache();
  if (cached?.releases?.length) {
    renderReleaseData(cached.releases, true);
    if (Date.now() - (cached.ts || 0) < CACHE_TTL_MS) return;
  }
  try {
    const res = await fetch(`https://api.github.com/repos/${REPO}/releases?per_page=20`, {
      headers: { Accept: 'application/vnd.github+json' },
    });
    if (!res.ok) throw new Error(`HTTP ${res.status}`);
    const list = (await res.json())
      .filter((r) => !r.draft)
      .map((r) => ({
        tag_name: r.tag_name,
        name: r.name,
        body: r.body || '',
        prerelease: !!r.prerelease,
        published_at: r.published_at,
        html_url: r.html_url || `${REPO_URL}/releases/tag/${r.tag_name}`,
        assets: (r.assets || []).map((a) => ({
          name: a.name,
          size: a.size || 0,
          digest: a.digest || '',
          browser_download_url: a.browser_download_url,
        })),
      }))
      .sort(cmpVer);
    if (!list.length) return;
    writeCache(list);
    renderReleaseData(list, true);
  } catch {
    if (!cached) {
      const liveEl = document.getElementById('cl-live');
      if (liveEl) {
        liveEl.dataset.state = 'offline';
        const span = liveEl.querySelector('span');
        if (span && boot?.t?.cl?.offline) span.textContent = boot.t.cl.offline;
      }
    }
  }
}

/* ---------- Scroll In / Out + Parallax + Sticky Stage ---------- */
function setupScrollMotion() {
  const reduced = window.matchMedia('(prefers-reduced-motion: reduce)').matches;
  const rvs = [...document.querySelectorAll('.rv')];
  const syncReveals = () => {
    const vh = window.innerHeight || 900;
    for (const el of rvs) {
      const r = el.getBoundingClientRect();
      if (r.top < vh + 40 && r.bottom > -40) {
        el.classList.remove('out-up');
        el.classList.add('in');
      } else {
        el.classList.remove('in');
        el.classList.toggle('out-up', r.bottom <= -40);
      }
    }
  };
  if (reduced || !('IntersectionObserver' in window)) {
    for (const el of rvs) el.classList.add('in');
  } else {
    const io = new IntersectionObserver(
      (entries) => {
        for (const e of entries) {
          const el = e.target;
          if (e.isIntersecting) {
            el.classList.remove('out-up');
            el.classList.add('in');
          } else {
            el.classList.remove('in');
            el.classList.toggle('out-up', e.boundingClientRect.bottom <= 40);
          }
        }
      },
      { threshold: 0.01, rootMargin: '40px 0px -2% 0px' },
    );
    for (const el of rvs) io.observe(el);
    syncReveals();
  }

  const topEl = document.getElementById('top');
  const hero = document.querySelector('[data-scrub="hero"]');
  const chapters = [...document.querySelectorAll('[data-scrub="chapter"]')];
  const beats = [...document.querySelectorAll('.beat[data-scene]')];
  const scenes = [...document.querySelectorAll('.story-stage .scene[data-scene]')];

  let ticking = false;
  const update = () => {
    ticking = false;
    const y = window.scrollY || 0;
    const maxScroll = Math.max(1, document.documentElement.scrollHeight - window.innerHeight);
    document.documentElement.style.setProperty('--scroll', String(Math.min(1, Math.max(0, y / maxScroll))));
    if (topEl) topEl.classList.toggle('is-stuck', y > 12);

    if (!reduced) {
      syncReveals();
      if (hero) {
        const rect = hero.getBoundingClientRect();
        const sp = Math.min(1.5, Math.max(-0.5, -rect.top / Math.max(400, rect.height)));
        hero.style.setProperty('--sp', sp.toFixed(3));
      }
      for (const ch of chapters) {
        const rect = ch.getBoundingClientRect();
        const p = (window.innerHeight - rect.top) / (window.innerHeight + rect.height);
        ch.style.setProperty('--p', Math.min(1, Math.max(0, p)).toFixed(3));
      }
    }

    if (beats.length && scenes.length) {
      const mid = window.innerHeight * 0.48;
      let activeIdx = 0;
      let bestDist = Infinity;
      beats.forEach((b, idx) => {
        const r = b.getBoundingClientRect();
        const center = r.top + r.height * 0.5;
        const d = Math.abs(center - mid);
        if (d < bestDist) {
          bestDist = d;
          activeIdx = idx;
        }
      });
      const activeScene = beats[activeIdx]?.dataset.scene;
      scenes.forEach((sc, idx) => {
        const isActive = sc.dataset.scene === activeScene;
        sc.classList.toggle('on', isActive);
        sc.classList.toggle('past', idx < activeIdx);
      });
    }
  };

  const onScroll = () => {
    if (!ticking) {
      ticking = true;
      requestAnimationFrame(update);
    }
  };
  window.addEventListener('scroll', onScroll, { passive: true });
  window.addEventListener('resize', onScroll, { passive: true });
  update();

  // Primary nav scroll-spy
  const navLinks = [...document.querySelectorAll('#nav a[href^="#"]')];
  if (navLinks.length && 'IntersectionObserver' in window) {
    const linkMap = new Map(navLinks.map((a) => [a.getAttribute('href').slice(1), a]));
    const secIo = new IntersectionObserver(
      (entries) => {
        for (const e of entries) {
          if (!e.isIntersecting) continue;
          const id = e.target.id;
          for (const [k, a] of linkMap) a.setAttribute('aria-current', k === id ? 'true' : 'false');
        }
      },
      { rootMargin: '-35% 0px -55% 0px', threshold: 0 },
    );
    for (const id of linkMap.keys()) {
      const el = document.getElementById(id);
      if (el) secIo.observe(el);
    }
  }
}

/* ---------- Interactive 10-Band EQ Mixer ---------- */
function setupEqMixer() {
  const root = document.querySelector('[data-eq]');
  if (!root) return;
  const fadersWrap = root.querySelector('.eq-faders');
  const svg = root.querySelector('.eq-curve svg');
  const line = svg?.querySelector('.line');
  const area = svg?.querySelector('.area');
  const presets = root.querySelectorAll('[data-preset]');
  const labelTpl = root.dataset.label || 'Gain at {hz}';

  const freqs = ['31 Hz', '62 Hz', '125 Hz', '250 Hz', '500 Hz', '1 kHz', '2 kHz', '4 kHz', '8 kHz', '16 kHz'];
  const curves = {
    flat: [0, 0, 0, 0, 0, 0, 0, 0, 0, 0],
    pop: [-1.5, 2, 4.5, 5, 2, -1, 1.5, 3.5, 4, 3],
    rock: [4.5, 3.5, 1.5, -1.5, -2.5, 0.5, 2.5, 4, 4.5, 3.5],
    jazz: [3.5, 2.5, 1, 2, -2, -2, 0, 2, 3.5, 4],
    edm: [6, 5.5, 3.5, 0, -2, 1, 3.5, 4.5, 5.5, 4],
    bass: [8, 7, 5, 2.5, 0, -1, -1.5, -1, 0, 0.5],
    vocal: [-3, -2, 0, 2, 4.5, 6, 5.5, 3.5, 1, -1],
  };

  let vals = [...curves.flat];

  const faders = freqs.map((hz, i) => {
    const el = document.createElement('div');
    el.className = 'fader';
    el.innerHTML = `<output>0 dB</output><div class="trk" role="slider" tabindex="0" aria-label="${esc(labelTpl.replace('{hz}', hz))}" aria-valuemin="-12" aria-valuemax="12" aria-valuenow="0"><div class="fill"></div><div class="thumb"></div></div><span>${hz.replace(' Hz', '').replace(' kHz', 'k')}</span>`;
    fadersWrap.appendChild(el);
    return {
      out: el.querySelector('output'),
      trk: el.querySelector('.trk'),
      fill: el.querySelector('.fill'),
      thumb: el.querySelector('.thumb'),
      idx: i,
    };
  });

  function render() {
    const w = 400;
    const h = 128;
    const pts = vals.map((v, i) => [(i / (vals.length - 1)) * w, h / 2 - (v / 12) * (h * 0.4)]);
    let d = `M ${pts[0][0].toFixed(1)} ${pts[0][1].toFixed(1)}`;
    for (let i = 0; i < pts.length - 1; i++) {
      const [x0, y0] = pts[i];
      const [x1, y1] = pts[i + 1];
      const cx = (x0 + x1) / 2;
      d += ` C ${cx.toFixed(1)} ${y0.toFixed(1)}, ${cx.toFixed(1)} ${y1.toFixed(1)}, ${x1.toFixed(1)} ${y1.toFixed(1)}`;
    }
    if (line) line.setAttribute('d', d);
    if (area) area.setAttribute('d', `${d} L ${w} ${h} L 0 ${h} Z`);

    faders.forEach((f, i) => {
      const v = vals[i];
      const pct = ((12 - v) / 24) * 100;
      f.thumb.style.top = `${pct}%`;
      if (v >= 0) {
        f.fill.style.top = `${pct}%`;
        f.fill.style.height = `${Math.max(0, 50 - pct)}%`;
      } else {
        f.fill.style.top = '50%';
        f.fill.style.height = `${Math.max(0, pct - 50)}%`;
      }
      f.out.textContent = v === 0 ? '0' : v > 0 ? `+${Number(v.toFixed(1))}` : `${Number(v.toFixed(1))}`;
      f.trk.setAttribute('aria-valuenow', String(v));
    });
  }

  function clearPresetHighlight() {
    presets.forEach((b) => b.setAttribute('aria-pressed', 'false'));
  }

  faders.forEach((f) => {
    const updateFromClientY = (clientY) => {
      const r = f.trk.getBoundingClientRect();
      const ratio = 1 - Math.min(1, Math.max(0, (clientY - r.top) / Math.max(1, r.height)));
      vals[f.idx] = Math.round((ratio * 24 - 12) * 2) / 2;
      clearPresetHighlight();
      render();
    };
    f.trk.addEventListener('pointerdown', (ev) => {
      f.trk.setPointerCapture(ev.pointerId);
      updateFromClientY(ev.clientY);
      const onMove = (m) => updateFromClientY(m.clientY);
      const onUp = () => {
        f.trk.removeEventListener('pointermove', onMove);
        f.trk.removeEventListener('pointerup', onUp);
        f.trk.removeEventListener('pointercancel', onUp);
      };
      f.trk.addEventListener('pointermove', onMove);
      f.trk.addEventListener('pointerup', onUp);
      f.trk.addEventListener('pointercancel', onUp);
    });
    f.trk.addEventListener('dblclick', () => {
      vals[f.idx] = 0;
      clearPresetHighlight();
      render();
    });
    f.trk.addEventListener('keydown', (ev) => {
      let next = vals[f.idx];
      if (ev.key === 'ArrowUp' || ev.key === 'ArrowRight') next += 1;
      else if (ev.key === 'ArrowDown' || ev.key === 'ArrowLeft') next -= 1;
      else if (ev.key === 'Home') next = -12;
      else if (ev.key === 'End') next = 12;
      else return;
      ev.preventDefault();
      vals[f.idx] = Math.min(12, Math.max(-12, next));
      clearPresetHighlight();
      render();
    });
  });

  presets.forEach((btn) => {
    btn.addEventListener('click', () => {
      const curve = curves[btn.dataset.preset];
      if (!curve) return;
      vals = [...curve];
      presets.forEach((b) => b.setAttribute('aria-pressed', String(b === btn)));
      render();
    });
  });

  render();
}

/* ---------- Tablet Orientation, Theme Compare, Gallery, Tabs & Copy ---------- */
function setupInteractions() {
  // Tablet orientation switcher
  const tabletDemo = document.querySelector('[data-tablet-demo]');
  if (tabletDemo) {
    for (const btn of tabletDemo.querySelectorAll('[data-orient]')) {
      btn.addEventListener('click', () => {
        const o = btn.dataset.orient || 'landscape';
        tabletDemo.dataset.o = o;
        for (const b of tabletDemo.querySelectorAll('[data-orient]')) {
          b.setAttribute('aria-pressed', String(b === btn));
        }
      });
    }
  }

  // Dark / Light comparison slider
  const cmp = document.querySelector('[data-compare]');
  const cmpInput = cmp?.querySelector('input[type="range"]');
  if (cmp && cmpInput) {
    const syncCmp = () => cmp.style.setProperty('--x', `${cmpInput.value}%`);
    cmpInput.addEventListener('input', syncCmp);
    syncCmp();
  }

  // Gallery carousel arrows & tab switching
  const shotsWrap = document.querySelector('[data-shots]');
  const prevBtn = document.querySelector('.shots-nav .prev');
  const nextBtn = document.querySelector('.shots-nav .next');
  const activeTrack = () => shotsWrap?.querySelector('.shots-track:not([hidden])');
  const syncArrows = () => {
    const tr = activeTrack();
    if (!tr || !prevBtn || !nextBtn) return;
    prevBtn.disabled = tr.scrollLeft <= 4;
    nextBtn.disabled = tr.scrollLeft + tr.clientWidth >= tr.scrollWidth - 4;
  };
  shotsWrap?.querySelectorAll('.shots-track').forEach((tr) => tr.addEventListener('scroll', syncArrows, { passive: true }));
  prevBtn?.addEventListener('click', () => {
    const tr = activeTrack();
    if (tr) tr.scrollBy({ left: -Math.max(260, tr.clientWidth * 0.72), behavior: 'smooth' });
  });
  nextBtn?.addEventListener('click', () => {
    const tr = activeTrack();
    if (tr) tr.scrollBy({ left: Math.max(260, tr.clientWidth * 0.72), behavior: 'smooth' });
  });

  // Tablists (Gallery & Download)
  for (const list of document.querySelectorAll('[data-tabs]')) {
    const kind = list.dataset.tabs;
    const tabs = [...list.querySelectorAll('[role="tab"]')];
    const activate = (tab) => {
      const key = tab.dataset.k;
      if (kind === 'dl') {
        selectDlTab(key);
      } else if (kind === 'gallery' && shotsWrap) {
        for (const t of tabs) {
          const active = t === tab;
          t.setAttribute('aria-selected', String(active));
          t.tabIndex = active ? 0 : -1;
        }
        for (const tr of shotsWrap.querySelectorAll('.shots-track')) {
          tr.hidden = tr.dataset.kind !== key;
        }
        syncArrows();
      }
    };
    list.addEventListener('click', (ev) => {
      const tab = ev.target.closest('[role="tab"]');
      if (tab) activate(tab);
    });
    list.addEventListener('keydown', (ev) => {
      const cur = document.activeElement?.closest('[role="tab"]');
      const idx = tabs.indexOf(cur);
      if (idx < 0) return;
      let nextIdx = -1;
      if (ev.key === 'ArrowRight') nextIdx = (idx + 1) % tabs.length;
      else if (ev.key === 'ArrowLeft') nextIdx = (idx - 1 + tabs.length) % tabs.length;
      if (nextIdx >= 0) {
        ev.preventDefault();
        tabs[nextIdx].focus();
        activate(tabs[nextIdx]);
      }
    });
  }
  syncArrows();

  // Delegated SHA-256 copy
  document.addEventListener('click', async (ev) => {
    const btn = ev.target.closest('[data-copy]');
    if (!btn) return;
    const val = btn.dataset.copy;
    const span = btn.querySelector('span');
    if (!val || !span) return;
    const prev = span.textContent;
    try {
      await navigator.clipboard.writeText(val);
      span.textContent = boot?.t?.dl?.copied || 'Copied';
      setTimeout(() => {
        span.textContent = prev;
      }, 1600);
    } catch {}
  });

  // Theme toggle (dark/light). The default follows the system; an explicit choice is remembered.
  const themeBtn = document.querySelector('.theme-btn');
  if (themeBtn) {
    const root = document.documentElement;
    const metaTheme = document.querySelector('meta[name="theme-color"]');
    const paint = () => {
      const light = root.dataset.theme === 'light';
      themeBtn.setAttribute('aria-label', light ? themeBtn.dataset.toDark : themeBtn.dataset.toLight);
      if (metaTheme) metaTheme.content = light ? '#faf7fd' : '#09080d';
    };
    paint();
    themeBtn.addEventListener('click', () => {
      root.dataset.theme = root.dataset.theme === 'light' ? 'dark' : 'light';
      try {
        localStorage.setItem('wt-theme', root.dataset.theme);
      } catch {}
      paint();
    });
    try {
      matchMedia('(prefers-color-scheme: light)').addEventListener('change', (e) => {
        let stored = null;
        try {
          stored = localStorage.getItem('wt-theme');
        } catch {}
        if (stored) return;
        root.dataset.theme = e.matches ? 'light' : 'dark';
        paint();
      });
    } catch {}
  }

  // Mobile menu
  const menuBtn = document.querySelector('.menu-btn');
  const nav = document.getElementById('nav');
  if (menuBtn && nav) {
    const setOpen = (open) => {
      nav.classList.toggle('open', open);
      menuBtn.setAttribute('aria-expanded', String(open));
      const use = menuBtn.querySelector('svg use');
      if (use) use.setAttribute('href', open ? '#i-x' : '#i-menu');
    };
    menuBtn.addEventListener('click', () => setOpen(!nav.classList.contains('open')));
    nav.addEventListener('click', (ev) => {
      if (ev.target.closest('a')) setOpen(false);
    });
    document.addEventListener('keydown', (ev) => {
      if (ev.key === 'Escape' && nav.classList.contains('open')) setOpen(false);
    });
  }
}

async function main() {
  setupInteractions();
  setupScrollMotion();
  setupEqMixer();
  currentDevice = await detectDevice();
  if (OS_ORDER.includes(currentDevice.os)) selectDlTab(currentDevice.os);
  applyDeviceToUI();
  void loadLiveReleases();
}

void main();
