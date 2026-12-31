import {
  esc,
  icon,
  osIcon,
  OS_ORDER,
  PKGS,
  REPO,
  REPO_URL,
  fmtDate,
  pickDesktopRelease,
  pickMobileRelease,
  renderPanels,
  renderChangelog,
  renderMarkdown,
  resolvePackages,
  resolvePlatformPackages,
  stripTagPrefix,
} from './assets/shared.js';

const SPRITE = `<svg xmlns="http://www.w3.org/2000/svg" width="0" height="0" style="position:absolute" aria-hidden="true" focusable="false"><defs>
<symbol id="i-download" viewBox="0 0 24 24"><path d="M12 3.5v11.5m0 0 4.5-4.5M12 15l-4.5-4.5M4.5 20h15"/></symbol>
<symbol id="i-windows" viewBox="0 0 24 24"><rect x="3.5" y="3.5" width="7.5" height="7.5" rx="1"/><rect x="13" y="3.5" width="7.5" height="7.5" rx="1"/><rect x="3.5" y="13" width="7.5" height="7.5" rx="1"/><rect x="13" y="13" width="7.5" height="7.5" rx="1"/></symbol>
<symbol id="i-mac" viewBox="0 0 24 24"><rect x="4.5" y="5" width="15" height="10.5" rx="1.5"/><path d="M2.5 19h19"/></symbol>
<symbol id="i-linux" viewBox="0 0 24 24"><rect x="3" y="4.5" width="18" height="15" rx="2.5"/><path d="m7.5 9.5 3 2.5-3 2.5M13 15h4"/></symbol>
<symbol id="i-android" viewBox="0 0 24 24"><rect x="7" y="2.5" width="10" height="19" rx="2.5"/><path d="M11 18.5h2"/></symbol>
<symbol id="i-tablet" viewBox="0 0 24 24"><rect x="3.5" y="4" width="17" height="16" rx="2.5"/><path d="M11 17h2"/></symbol>
<symbol id="i-monitor" viewBox="0 0 24 24"><rect x="2.5" y="4" width="19" height="12.5" rx="2"/><path d="M8 20.5h8M12 16.5v4"/></symbol>
<symbol id="i-check" viewBox="0 0 24 24"><path d="m5 12.5 4.5 4.5L19 7.5"/></symbol>
<symbol id="i-copy" viewBox="0 0 24 24"><rect x="8.5" y="8.5" width="11" height="11" rx="2"/><path d="M15.5 8.5V6A2 2 0 0 0 13.5 4H6A2 2 0 0 0 4 6v7.5a2 2 0 0 0 2 2h2.5"/></symbol>
<symbol id="i-arrow" viewBox="0 0 24 24"><path d="M5 12h14m-5-5 5 5-5 5"/></symbol>
<symbol id="i-chevron" viewBox="0 0 24 24"><path d="m6 9 6 6 6-6"/></symbol>
<symbol id="i-menu" viewBox="0 0 24 24"><path d="M4 7h16M4 12h16M4 17h16"/></symbol>
<symbol id="i-sun" viewBox="0 0 24 24"><circle cx="12" cy="12" r="4"/><path d="M12 2.5v2.2M12 19.3v2.2M2.5 12h2.2M19.3 12h2.2M5.3 5.3l1.6 1.6M17.1 17.1l1.6 1.6M18.7 5.3l-1.6 1.6M6.9 17.1l-1.6 1.6"/></symbol>
<symbol id="i-moon" viewBox="0 0 24 24"><path d="M20 14.2A8 8 0 0 1 9.8 4 8.5 8.5 0 1 0 20 14.2Z"/></symbol>
<symbol id="i-x" viewBox="0 0 24 24"><path d="m6 6 12 12M18 6 6 18"/></symbol>
<symbol id="i-github" viewBox="0 0 24 24"><path d="M12 2C6.48 2 2 6.58 2 12.25c0 4.53 2.87 8.37 6.84 9.73.5.1.68-.22.68-.49v-1.7c-2.78.62-3.37-1.37-3.37-1.37-.45-1.18-1.11-1.5-1.11-1.5-.91-.64.07-.63.07-.63 1 .07 1.53 1.06 1.53 1.06.9 1.57 2.35 1.12 2.92.85.09-.67.35-1.12.64-1.38-2.22-.26-4.56-1.14-4.56-5.07 0-1.12.39-2.04 1.03-2.76-.1-.26-.45-1.3.1-2.72 0 0 .84-.28 2.75 1.05a9.4 9.4 0 0 1 5 0c1.91-1.33 2.75-1.05 2.75-1.05.55 1.42.2 2.46.1 2.72.64.72 1.03 1.64 1.03 2.76 0 3.94-2.34 4.8-4.57 5.06.36.32.68.94.68 1.9v2.8c0 .27.18.59.69.49A10.03 10.03 0 0 0 22 12.25C22 6.58 17.52 2 12 2Z"/></symbol>
</defs></svg>`;

const SHOT_DIMS = {
  desktop: [1136, 661],
  'tablet-landscape': [1400, 875],
  'tablet-portrait': [900, 1440],
  phone: [540, 960],
};

let SHOT_MAP = {};
function dimsFor(name, flag) {
  if (SHOT_MAP[name]) return SHOT_MAP[name];
  if (name.startsWith('desktop')) return SHOT_DIMS.desktop;
  if (name.startsWith('tablet')) {
    return flag === 'portrait' || name.includes('portrait')
      ? SHOT_DIMS['tablet-portrait']
      : SHOT_DIMS['tablet-landscape'];
  }
  return SHOT_DIMS.phone;
}

let IMG_V = '';
const img = (p, name, alt, { eager = false, high = false, cls = '' } = {}, flag) => {
  const [w, h] = dimsFor(name, flag);
  return `<img${cls ? ` class="${cls}"` : ''} src="${p}img/${name}.jpg${IMG_V ? `?v=${IMG_V}` : ''}" width="${w}" height="${h}" alt="${esc(alt)}" ${eager ? '' : 'loading="lazy" '}decoding="async"${high ? ' fetchpriority="high"' : ''}>`;
};

const frame = (kind, inner, extra = '') => `<div class="frame frame--${kind}"${extra}>${inner}</div>`;
const ticks = (list) => `<ul class="ticks">${list.map((x) => `<li>${icon('i-check')}<span>${esc(x)}</span></li>`).join('')}</ul>`;

export function sigOf(rel) {
  const d = pickDesktopRelease(rel);
  const m = pickMobileRelease(rel);
  return (rel || [])
    .slice(0, 3)
    .map((r) => `${r.tag_name}|${r.published_at || ''}|${(r.assets || []).length}`)
    .concat([d?.tag_name || '', m?.tag_name || '', String(rel?.length || 0)])
    .join(';');
}

export function renderPage({ t, p, lang, siteUrl, rel, year, googleVerification, imgs, imgVer = '', dims = {} }) {
  IMG_V = imgVer;
  SHOT_MAP = dims;
  const hasImg = (n) => !imgs || imgs.has(n);
  const desktopLatest = pickDesktopRelease(rel);
  const mobileLatest = pickMobileRelease(rel);
  const latest = desktopLatest || mobileLatest || rel[0];
  const tag = latest?.tag_name || 'v1.0.0';
  const desktopTag = desktopLatest?.tag_name || '';
  const mobileTag = mobileLatest?.tag_name || '';
  const dlTag =
    desktopTag && mobileTag && desktopTag !== mobileTag
      ? `Desktop ${desktopTag} · Android ${mobileTag}`
      : tag;
  const version = stripTagPrefix(tag);
  const rows = rel?.length ? resolvePlatformPackages(rel) : [];
  const defaultBest = new Set(PKGS.filter((x) => x.best).map((x) => x.id));
  const pageUrl = `${siteUrl}${lang === 'en' ? '' : 'id/'}`;
  const altEn = `${siteUrl}`;
  const altId = `${siteUrl}id/`;
  const ogImage = `${siteUrl}og-${lang}.jpg`;

  const heroBtn = (id) =>
    `<a class="btn btn--primary btn--xl" ${id ? `id="${id}" ` : ''}href="#download" data-dl="auto">${icon('i-download')}<span><b data-dl-label>${esc(t.hero.dl.other)}</b><small data-dl-sub>${esc(tag)} · ${esc(latest?.prerelease ? t.dl.pre : t.dl.stable)}</small></span></a>`;

  const screenshots = [
    'desktop-home-dark',
    'desktop-watch-dark',
    'tablet-home-landscape',
    'mobile-home-dark',
    'mobile-watch-dark',
  ].map((n) => `${siteUrl}img/${n}.jpg`);

  const faqLd = t.faq.items.map(([q, a]) => ({
    '@type': 'Question',
    name: q,
    acceptedAnswer: { '@type': 'Answer', text: a },
  }));

  const breadcrumbs =
    lang === 'en'
      ? [{ '@type': 'ListItem', position: 1, name: 'WeTube Stream', item: siteUrl }]
      : [
          { '@type': 'ListItem', position: 1, name: 'WeTube Stream', item: siteUrl },
          { '@type': 'ListItem', position: 2, name: 'Indonesia', item: pageUrl },
        ];

  const ld = {
    '@context': 'https://schema.org',
    '@graph': [
      {
        '@type': 'WebSite',
        '@id': `${siteUrl}#website`,
        url: siteUrl,
        name: 'WeTube Stream',
        inLanguage: ['en', 'id'],
        publisher: { '@id': `${siteUrl}#org` },
      },
      {
        '@type': 'Organization',
        '@id': `${siteUrl}#org`,
        name: 'WFS Project',
        url: 'https://github.com/wawan-wfs',
        logo: `${siteUrl}icon-512.png`,
        sameAs: [REPO_URL],
      },
      {
        '@type': 'SoftwareApplication',
        '@id': `${siteUrl}#app`,
        name: 'WeTube Stream',
        alternateName: ['WeTube Stream by WFS Project', 'WeTube Stream YouTube client'],
        description: t.meta.description,
        url: pageUrl,
        applicationCategory: 'MultimediaApplication',
        applicationSubCategory: 'Video player',
        operatingSystem: 'Windows, macOS, Linux, Android',
        softwareVersion: version,
        datePublished: latest?.published_at || undefined,
        releaseNotes: `${REPO_URL}/releases/tag/${tag}`,
        downloadUrl: `${REPO_URL}/releases/tag/${tag}`,
        installUrl: `${REPO_URL}/releases/tag/${tag}`,
        softwareHelp: REPO_URL,
        license: 'https://opensource.org/licenses/MIT',
        isAccessibleForFree: true,
        offers: { '@type': 'Offer', price: '0', priceCurrency: 'USD', availability: 'https://schema.org/InStock' },
        author: { '@id': `${siteUrl}#org` },
        publisher: { '@id': `${siteUrl}#org` },
        image: [ogImage, `${siteUrl}icon-512.png`],
        screenshot: screenshots,
        featureList: [
          'Native desktop and Android apps on a shared Rust core',
          'SponsorBlock, DeArrow and Return YouTube Dislike',
          '10-band custom studio mixer equalizer with preamp, bass, treble, pitch, surround and reverb, plus 40 curves, tone sliders and saved presets on Android',
          'Karaoke modes: soft vocals, remove vocals keeping bass and drums, classic max removal and vocals only',
          'Picture-in-Picture with a play-in-background button and persistent offline cache',
          'Signed-in like, subscribe and comment sync with the connected account',
          'Persistent MP4, MP3 and M4A downloads saved to public folders',
          'Serverless LAN cast and QR remote control between phone and desktop',
          'Android Auto, home-screen widget, Resume tile and launcher shortcuts',
          'Dark, light and OLED themes in 10 languages plus adaptive Tablet Mode',
        ],
        inLanguage: ['en', 'id', 'ja', 'ko', 'zh', 'es', 'pt', 'de', 'fr', 'ar'],
      },
      { '@type': 'FAQPage', '@id': `${pageUrl}#faq`, mainEntity: faqLd },
      { '@type': 'BreadcrumbList', '@id': `${pageUrl}#breadcrumb`, itemListElement: breadcrumbs },
    ],
  };

  const packRel = (r) =>
    r
      ? {
          tag_name: r.tag_name,
          prerelease: !!r.prerelease,
          published_at: r.published_at || '',
          html_url: r.html_url || `${REPO_URL}/releases/tag/${r.tag_name}`,
          assets: (r.assets || []).map((a) => ({
            name: a.name,
            size: a.size || 0,
            digest: a.digest || '',
            browser_download_url: a.browser_download_url || '',
          })),
        }
      : null;

  const boot = {
    lang,
    locale: t.locale,
    repo: REPO,
    sig: sigOf(rel),
    latest: packRel(latest),
    desktopLatest: packRel(desktopLatest),
    mobileLatest: packRel(mobileLatest),
    t: { hero: t.hero, dl: t.dl, pkg: t.pkg, cl: t.cl },
    pkgs: PKGS.map((x) => ({ id: x.id, os: x.os })),
  };

  const gal = (kind) =>
    `<div class="shots-track" id="gal-${kind}" data-kind="${kind}" role="region" aria-label="${esc(t.gallery.tabs[kind])}" tabindex="0"${kind === 'desktop' ? '' : ' hidden'}>${t.gallery.shots[kind]
      .filter(([name]) => hasImg(name))
      .map(([name, cap, alt, flag]) => {
        const fr = kind === 'desktop' ? 'desktop' : kind === 'tablet' ? 'tablet' : 'phone';
        return `<figure class="shot-item${flag === 'portrait' ? ' is-portrait' : ''}">${frame(fr, img(p, name, alt, {}, flag))}<figcaption><b>${esc(cap)}</b></figcaption></figure>`;
      })
      .join('')}</div>`;

  const beatFig = (s) => {
    if (s === 'desktop') return frame('desktop', img(p, 'desktop-watch-dark', t.story.beats[0].figAlt));
    if (s === 'tablet') return frame('tablet', img(p, 'tablet-home-landscape', t.story.beats[1].figAlt));
    return `<div class="beat-fig--phones">${['mobile-home-dark', 'mobile-watch-dark', 'mobile-shorts-dark']
      .map((n, i) => frame('phone', img(p, n, `${t.story.beats[2].figAlt} (${i + 1}/3)`)))
      .join('')}</div>`;
  };

  const publishedLabel = fmtDate(latest?.published_at, t.locale);

  return `<!doctype html>
<html lang="${t.htmlLang}" data-theme="dark">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1, viewport-fit=cover">
<title>${esc(t.meta.title)}</title>
<meta name="description" content="${esc(t.meta.description)}">
<meta name="keywords" content="${esc(t.meta.keywords)}">
<meta name="robots" content="index,follow,max-image-preview:large,max-snippet:-1,max-video-preview:-1">
<meta name="author" content="WFS Project">
<meta name="theme-color" content="#09080d">
<meta name="color-scheme" content="dark light">
<link rel="canonical" href="${pageUrl}">
<link rel="alternate" hreflang="en" href="${altEn}">
<link rel="alternate" hreflang="id" href="${altId}">
<link rel="alternate" hreflang="x-default" href="${altEn}">
<meta property="og:type" content="website">
<meta property="og:site_name" content="WeTube Stream">
<meta property="og:title" content="${esc(t.meta.ogTitle)}">
<meta property="og:description" content="${esc(t.meta.ogDescription)}">
<meta property="og:url" content="${pageUrl}">
<meta property="og:locale" content="${t.ogLocale}">
<meta property="og:locale:alternate" content="${lang === 'en' ? 'id_ID' : 'en_US'}">
<meta property="og:image" content="${ogImage}">
<meta property="og:image:secure_url" content="${ogImage}">
<meta property="og:image:url" content="${ogImage}">
<meta property="og:image:type" content="image/jpeg">
<meta property="og:image:width" content="1200">
<meta property="og:image:height" content="630">
<meta property="og:image:alt" content="${esc(t.meta.ogAlt)}">
<meta itemprop="image" content="${ogImage}">
<link rel="image_src" href="${ogImage}">
<meta name="twitter:card" content="summary_large_image">
<meta name="twitter:url" content="${pageUrl}">
<meta name="twitter:title" content="${esc(t.meta.ogTitle)}">
<meta name="twitter:description" content="${esc(t.meta.ogDescription)}">
<meta name="twitter:image" content="${ogImage}">
<meta name="twitter:image:alt" content="${esc(t.meta.ogAlt)}">
${googleVerification ? `<meta name="google-site-verification" content="${esc(googleVerification)}">\n` : ''}<link rel="icon" type="image/svg+xml" href="${p}img/logo.svg">
<link rel="icon" type="image/png" sizes="48x48" href="${p}favicon-48.png">
<link rel="icon" type="image/png" sizes="32x32" href="${p}favicon-32.png">
<link rel="icon" type="image/png" sizes="16x16" href="${p}favicon-16.png">
<link rel="apple-touch-icon" href="${p}apple-touch-icon.png">
<link rel="manifest" href="${p}manifest.webmanifest">
<link rel="preload" href="${p}assets/fonts/bricolage-grotesque-latin.woff2" as="font" type="font/woff2" crossorigin>
<link rel="preload" href="${p}assets/fonts/figtree-latin.woff2" as="font" type="font/woff2" crossorigin>
<link rel="stylesheet" href="${p}assets/style.css?v=${esc(version)}">
<script>document.documentElement.classList.add('js');(function(){try{var s=localStorage.getItem('wt-theme');var d=document.documentElement;var l=s==='light'||(s!=='dark'&&matchMedia('(prefers-color-scheme: light)').matches);d.dataset.theme=l?'light':'dark';var m=document.querySelector('meta[name=theme-color]');if(m)m.content=l?'#faf7fd':'#09080d'}catch(e){}})()</script>
<script type="application/ld+json">${JSON.stringify(ld)}</script>
</head>
<body>
${SPRITE}
<a class="skip" href="#main">${esc(t.nav.skip)}</a>
<div class="progress" aria-hidden="true"><i></i></div>

<header class="top" id="top">
  <div class="wrap top-in">
    <a class="brand" href="${p}" aria-label="${esc(t.nav.home)}"><img src="${p}img/logo.svg" width="34" height="34" alt="">WeTube <span>Stream</span></a>
    <nav class="nav" id="nav" aria-label="Primary">
      <a href="#features">${esc(t.nav.features)}</a>
      <a href="#gallery">${esc(t.nav.platforms)}</a>
      <a href="#download">${esc(t.nav.download)}</a>
      <a href="#changelog">${esc(t.nav.changelog)}</a>
      <a href="#faq">${esc(t.nav.faq)}</a>
    </nav>
    <div class="top-actions">
      <div class="lang" role="group" aria-label="${esc(t.nav.langLabel)}">${
        lang === 'en'
          ? `<b lang="en" aria-current="true">EN</b><a lang="id" hreflang="id" href="id/">ID</a>`
          : `<a lang="en" hreflang="en" href="../">EN</a><b lang="id" aria-current="true">ID</b>`
      }</div>
      <button class="icon-btn theme-btn" type="button" data-to-light="${esc(t.nav.themeToLight)}" data-to-dark="${esc(t.nav.themeToDark)}" aria-label="${esc(t.nav.themeToLight)}">${icon('i-sun', 'ico--sun')}${icon('i-moon', 'ico--moon')}</button>
      <a class="icon-btn" href="${REPO_URL}" rel="noopener" aria-label="${esc(t.nav.github)}">${icon('i-github', 'ico--fill')}</a>
      <a class="btn btn--primary btn--sm" href="#download" data-dl="auto-mini"><span data-dl-label>${esc(t.nav.download)}</span></a>
      <button class="icon-btn menu-btn" type="button" aria-expanded="false" aria-controls="nav" aria-label="${esc(t.nav.menu)}">${icon('i-menu')}</button>
    </div>
  </div>
</header>

<main id="main">
<section class="hero" id="hero" data-scrub="hero">
  <div class="wrap hero-grid">
    <div class="hero-copy">
      <h1>${esc(t.hero.h1a)}<em>${esc(t.hero.h1em)}</em>${esc(t.hero.h1b)}</h1>
      <p class="lede">${esc(t.hero.lede)}</p>
      <div class="cta-row">
        ${heroBtn('hero-dl')}
        <a class="btn btn--ghost" href="#download">${esc(t.hero.all)}</a>
      </div>
      <p class="alt-dl" data-alt hidden></p>
      <p class="hero-meta">
        <a class="chip${latest?.prerelease ? ' chip--warn' : ''}" href="#changelog"><i></i><span data-ver>${esc(tag)}</span> · <span data-rel-kind>${esc(latest?.prerelease ? t.dl.pre : t.dl.stable)}</span></a>
        <span>${esc(t.hero.free)}</span>
      </p>
    </div>
    <div class="hero-stage rv" style="--i:2">
      <div class="dev dev-tablet">${frame('tablet', img(p, 'tablet-home-landscape', t.hero.heroAlt.tablet, { eager: true }))}</div>
      <div class="dev dev-desktop">${frame('desktop', img(p, 'desktop-home-dark', t.hero.heroAlt.desktop, { eager: true, high: true }))}</div>
      <div class="dev dev-phone">${frame('phone', img(p, 'mobile-home-dark', t.hero.heroAlt.phone, { eager: true }))}</div>
    </div>
  </div>
</section>

<section class="strip" aria-label="Platforms">
  <div class="wrap"><ul>${t.strip
    .map((s, i) => `<li class="rv" style="--i:${i}">${icon(osIcon(s.os))}<div><b>${esc(s.title)}</b><small>${esc(s.sub)}</small></div></li>`)
    .join('')}</ul></div>
</section>

<section class="sec" id="features">
  <div class="wrap">
    <div class="sec-head rv"><h2>${esc(t.features.title)}</h2><p>${esc(t.features.lead)}</p></div>
  </div>
  <div class="wrap story-grid" id="screens">
    <div class="story-stage" aria-hidden="true">
      <div class="scene scene--desktop on" data-scene="desktop">${frame('desktop', img(p, 'desktop-watch-dark', t.story.beats[0].figAlt))}</div>
      <div class="scene scene--tablet" data-scene="tablet">${frame('tablet', img(p, 'tablet-home-landscape', t.story.beats[1].figAlt))}</div>
      <div class="scene scene--phone" data-scene="phone">${['mobile-home-dark', 'mobile-watch-dark', 'mobile-shorts-dark']
        .map((n) => frame('phone', img(p, n, t.story.beats[2].figAlt)))
        .join('')}</div>
    </div>
    <div class="story-beats">
      ${t.story.beats
        .map(
          (b) => `<article class="beat rv" data-scene="${b.scene}">
        <h3>${esc(b.h)}</h3>
        <p>${esc(b.p)}</p>
        ${ticks(b.ticks)}
        <div class="beat-fig">${beatFig(b.scene)}</div>
      </article>`,
        )
        .join('\n')}
    </div>
  </div>

  <div class="wrap">
    <article class="chapter" data-scrub="chapter" id="studio-eq">
      <div class="chapter-text rv rv-l"><h3>${esc(t.eq.h)}</h3><p>${esc(t.eq.p)}</p>${ticks(t.eq.ticks)}</div>
      <div class="chapter-visual rv rv-r">
        <div class="glow-plate eq" data-eq data-label="${esc(t.eq.sliderLabel)}">
          <div class="eq-curve" role="img" aria-label="${esc(t.eq.curveLabel)}"><svg viewBox="0 0 400 128" preserveAspectRatio="none" aria-hidden="true"><line class="mid" x1="0" y1="64" x2="400" y2="64"/><path class="area" d=""/><path class="line" d=""/></svg></div>
          <div class="eq-faders"></div>
          <div class="eq-presets" role="group" aria-label="Quick curves">${t.eq.presets
            .map((x, i) => `<button class="pill-btn" type="button" data-preset="${x.k}" aria-pressed="${i === 0}">${esc(x.n)}</button>`)
            .join('')}</div>
          <p class="eq-note">${esc(t.eq.live)} ${esc(t.eq.note)}</p>
        </div>
      </div>
    </article>

    <article class="chapter" data-scrub="chapter" id="tablet-mode">
      <div class="chapter-text rv rv-l"><h3>${esc(t.tablet.h)}</h3><p>${esc(t.tablet.p)}</p>${ticks(t.tablet.ticks)}</div>
      <div class="chapter-visual rv rv-r">
        <div class="glow-plate tablet-demo" data-tablet-demo data-o="landscape">
          <div class="seg" role="group" aria-label="${esc(t.tablet.h)}">
            <button type="button" data-orient="landscape" aria-pressed="true">${esc(t.tablet.landscape)}</button>
            <button type="button" data-orient="portrait" aria-pressed="false">${esc(t.tablet.portrait)}</button>
          </div>
          ${frame('tablet', `<div class="shot">${img(p, 'tablet-home-landscape', t.tablet.altLandscape)}${img(p, 'tablet-home-portrait', t.tablet.altPortrait)}</div>`)}
        </div>
      </div>
    </article>

    <article class="chapter" data-scrub="chapter" id="offline">
      <div class="chapter-text rv rv-l"><h3>${esc(t.offline.h)}</h3><p>${esc(t.offline.p)}</p>${ticks(t.offline.ticks)}</div>
      <div class="chapter-visual rv rv-r"><div class="glow-plate plate-phones">${frame('phone', img(p, 'mobile-music-gallery', t.offline.alt))}${frame('phone', img(p, 'mobile-home-light', t.hero.heroAlt.phone))}</div></div>
    </article>

    <article class="chapter" data-scrub="chapter" id="remote">
      <div class="chapter-text rv rv-l"><h3>${esc(t.remote.h)}</h3><p>${esc(t.remote.p)}</p>${ticks(t.remote.ticks)}</div>
      <div class="chapter-visual rv rv-r"><div class="glow-plate plate-cast">${frame('phone', img(p, 'mobile-remote-cast', t.remote.alt))}${frame('desktop', img(p, 'desktop-watch-dark', t.story.beats[0].figAlt))}</div></div>
    </article>

    <article class="chapter" data-scrub="chapter" id="themes">
      <div class="chapter-text rv rv-l"><h3>${esc(t.themes.h)}</h3><p>${esc(t.themes.p)}</p>${ticks(t.themes.ticks)}
        <div class="swatches" role="img" aria-label="${esc(t.themes.accents)}">${['FF0033', 'F0307E', 'AB47BC', '3EA6FF', '00BFA5', '2BA640', 'FFA000']
          .map((c) => `<i style="--c:#${c}"></i>`)
          .join('')}</div></div>
      <div class="chapter-visual rv rv-r">
        <div class="glow-plate">
          <div class="compare" data-compare>
            ${img(p, 'desktop-home-dark', t.themes.darkAlt)}
            <div class="light">${img(p, 'desktop-home-light', t.themes.lightAlt)}</div>
            <div class="grip" aria-hidden="true"></div>
            <input type="range" min="0" max="100" value="50" aria-label="${esc(t.themes.drag)}">
          </div>
          <p class="eq-note" style="margin-top:14px">${esc(t.themes.drag)}</p>
        </div>
      </div>
    </article>

    <article class="chapter" data-scrub="chapter" id="privacy">
      <div class="chapter-text rv rv-l"><h3>${esc(t.privacy.h)}</h3><p>${esc(t.privacy.p)}</p>${ticks(t.privacy.ticks)}</div>
      <div class="chapter-visual rv rv-r"><div class="glow-plate">${frame('desktop', img(p, 'desktop-settings-dark', t.privacy.alt))}</div></div>
    </article>
  </div>
</section>

<section class="sec" id="more" style="padding-top:0">
  <div class="wrap">
    <div class="sec-head rv"><h2>${esc(t.index.h)}</h2></div>
    <div class="index">${t.index.groups
      .map(
        (g, gi) =>
          `<section class="rv" style="--i:${gi}"><h3>${esc(g.t)}</h3><ul>${g.items
            .map(([k, v]) => `<li><b>${esc(k)}.</b> ${esc(v)}</li>`)
            .join('')}</ul></section>`,
      )
      .join('')}</div>
  </div>
</section>

<section class="sec" id="gallery" style="background:var(--bg-1);border-block:1px solid var(--line)">
  <div class="wrap">
    <div class="sec-head rv"><h2>${esc(t.gallery.h)}</h2><p>${esc(t.gallery.p)}</p></div>
    <div class="rv" style="display:flex;flex-wrap:wrap;gap:16px;align-items:center;justify-content:space-between">
      <div class="tabs" role="tablist" aria-label="${esc(t.gallery.h)}" data-tabs="gallery">
        ${['desktop', 'tablet', 'phone']
          .map(
            (k, i) =>
              `<button type="button" role="tab" id="gtab-${k}" aria-selected="${i === 0}" aria-controls="gal-${k}" data-k="${k}">${icon(
                k === 'desktop' ? 'i-monitor' : k === 'tablet' ? 'i-tablet' : 'i-android',
              )}${esc(t.gallery.tabs[k])}</button>`,
          )
          .join('')}
      </div>
      <div class="shots-nav">
        <button class="icon-btn prev" type="button" aria-label="${esc(t.gallery.prev)}">${icon('i-arrow')}</button>
        <button class="icon-btn next" type="button" aria-label="${esc(t.gallery.next)}">${icon('i-arrow')}</button>
      </div>
    </div>
    <div class="shots" data-shots>${gal('desktop')}${gal('tablet')}${gal('phone')}</div>
  </div>
</section>

<section class="sec screen" id="download">
  <div class="wrap">
    <div class="dl-top rv">
      <div class="sec-head" style="margin:0"><h2>${esc(t.dl.h)}</h2><p>${esc(t.dl.p)}</p></div>
      <div class="dl-meta">
        <span class="chip${latest?.prerelease ? ' chip--warn' : ''}"><i></i><span data-ver>${esc(dlTag)}</span> · <span data-rel-kind>${esc(latest?.prerelease ? t.dl.pre : t.dl.stable)}</span></span>
        ${publishedLabel ? `<span>${esc(t.dl.published)} <span data-pub>${esc(publishedLabel)}</span></span>` : ''}
        <a href="${REPO_URL}/releases" rel="noopener">${esc(t.dl.allReleases)}</a>
      </div>
    </div>
    <div class="tabs rv" role="tablist" aria-label="${esc(t.dl.tabsLabel)}" data-tabs="dl" style="margin-top:34px">
      ${OS_ORDER.map(
        (os, i) =>
          `<button type="button" role="tab" id="tab-${os}" aria-selected="${i === 0}" aria-controls="panel-${os}" data-k="${os}">${icon(osIcon(os))}${esc(t.dl.tabs[os])}<span class="reco" hidden>★</span></button>`,
      ).join('')}
    </div>
    <div id="panels">${renderPanels(t, rows, defaultBest)}</div>
    <p class="notice" id="android-hint" hidden>${esc(t.dl.androidHint)}</p>
    <div class="verify rv">
      <div><h3>${esc(t.dl.verifyH)}</h3><p>${t.dl.verify[0][1]}</p></div>
      <div><h3>${esc(t.dl.verify[1][0])}</h3><p>${t.dl.verify[1][1]}</p></div>
    </div>
    <p class="notice rv">${esc(t.dl.notice)}</p>
  </div>
</section>

<section class="sec" id="changelog">
  <div class="wrap">
    <div class="cl-head rv">
      <div class="sec-head" style="margin:0"><h2>${esc(t.cl.h)}</h2><p>${esc(t.cl.p)}</p></div>
      <p class="live" id="cl-live" data-state="static"><i></i><span>${esc(t.cl.live)}</span></p>
    </div>
    <div id="cl-list" style="margin-top:36px">${
      rel.length
        ? renderChangelog(t, rel, (s) => renderMarkdown(s, 0), t.locale)
        : `<p>${esc(t.cl.empty)}</p>`
    }</div>
  </div>
</section>

<section class="sec" id="faq" style="background:var(--bg-1);border-top:1px solid var(--line)">
  <div class="wrap">
    <div class="sec-head sec-head--c rv"><h2>${esc(t.faq.h)}</h2></div>
    <div class="faq rv">${t.faq.items
      .map(
        ([q, a]) =>
          `<details><summary>${esc(q)}${icon('i-chevron')}</summary><div class="ans"><p>${esc(a)}</p></div></details>`,
      )
      .join('')}</div>
  </div>
</section>

<section class="sec final" id="get">
  <div class="wrap">
    <h2 class="rv">${esc(t.final.h)}</h2>
    <p class="rv" style="--i:1">${esc(t.final.p)}</p>
    <div class="cta-row rv" style="--i:2;margin-top:34px">${heroBtn('final-dl')}<a class="btn btn--ghost" href="#download">${esc(t.hero.all)}</a></div>
    <p class="alt-dl" data-alt hidden></p>
  </div>
</section>
</main>

<footer class="foot">
  <div class="wrap">
    <div class="foot-grid">
      <div><a class="brand" href="${p}"><img src="${p}img/logo.svg" width="34" height="34" alt="">WeTube <span>Stream</span></a><p style="margin-top:14px;max-width:34ch">${esc(t.foot.tag)}</p></div>
      <div><h3>${esc(t.foot.product)}</h3><ul><li><a href="#features">${esc(t.foot.links.features)}</a></li><li><a href="#download">${esc(t.foot.links.download)}</a></li><li><a href="#changelog">${esc(t.foot.links.changelog)}</a></li><li><a href="#faq">${esc(t.foot.links.faq)}</a></li></ul></div>
      <div><h3>${esc(t.foot.project)}</h3><ul><li><a href="${REPO_URL}" rel="noopener">${esc(t.foot.links.source)}</a></li><li><a href="${REPO_URL}/issues" rel="noopener">${esc(t.foot.links.issues)}</a></li><li><a href="${REPO_URL}/releases" rel="noopener">${esc(t.foot.links.releases)}</a></li><li><a href="https://github.com/Avaneesh-Inamdar/Stream-Tube-Desktop" rel="noopener">${esc(t.foot.links.upstream)}</a></li></ul></div>
      <div><h3>${esc(t.foot.legal)}</h3><ul><li><a href="${REPO_URL}/blob/main/LICENSE" rel="noopener">${esc(t.foot.links.license)}</a></li><li>${lang === 'en' ? '<a href="id/" hreflang="id" lang="id">Bahasa Indonesia</a>' : '<a href="../" hreflang="en" lang="en">English</a>'}</li></ul></div>
    </div>
    <div class="legal"><p>${esc(t.foot.credit)}</p><p>${esc(t.foot.disclaimer)}</p><p>${esc(t.foot.rights.replace('{year}', String(year)))}</p></div>
  </div>
</footer>

<script type="application/json" id="boot">${JSON.stringify(boot).replace(/</g, '\\u003c')}</script>
<script type="module" src="${p}assets/app.js?v=${esc(version)}"></script>
</body>
</html>
`;
}
