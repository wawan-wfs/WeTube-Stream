# WeTube Stream landing page

Static site (English at `/`, Indonesian at `/id/`). Release data comes live from the GitHub API at build time
(falls back to `.github/release-notes/*.md`). Output goes to `site/dist` (git-ignored).

| Task | Command (from the repo root) |
| --- | --- |
| **After refreshing `docs/screenshots/*.png`**: sync images, build, pack the cPanel zip | `node site/refresh.mjs` |
| Build only | `node site/build.mjs` |
| Build + cPanel zip (`dist/wetube-stream-landing-cpanel.zip`) | `node site/pack-cpanel.mjs` |
| Preview at http://localhost:4173 | `node site/serve.mjs` |
| Check links, anchors, JSON-LD, image alt/size | `node site/check.mjs` |

`refresh.mjs` runs `sync-shots.py` (needs `pip install pillow`) to turn `docs/screenshots/*.png` into
`public/img/*.jpg` plus `src/shots.json` (real sizes). Screenshots are cache-busted with a content hash, and
gallery entries whose image is missing are skipped automatically, so adding or removing a screenshot never
breaks the page. GitHub Pages (`.github/workflows/pages.yml`) builds from the committed `public/img`, so commit
the refreshed JPEGs.

Environment: `SITE_URL` (canonical base), `GITHUB_TOKEN` (API rate limit), `GOOGLE_SITE_VERIFICATION`.
cPanel: upload the zip to `public_html`, extract, done (it includes `.htaccess` for gzip, caching and security headers).
