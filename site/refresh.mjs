// One command after you refresh docs/screenshots:   node site/refresh.mjs
// 1) PNG screenshots -> site JPEGs (python + Pillow; skipped with a warning if unavailable)
// 2) build site/dist   3) pack the cPanel zip (dist/wetube-stream-landing-cpanel.zip)
// Flags: --no-shots (skip step 1), --no-pack (skip step 3).
import { spawnSync } from 'node:child_process';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const root = path.dirname(fileURLToPath(import.meta.url));
const args = new Set(process.argv.slice(2));
const run = (cmd, a, opts = {}) => spawnSync(cmd, a, { stdio: 'inherit', cwd: path.resolve(root, '..'), ...opts });

if (!args.has('--no-shots')) {
  let ok = false;
  for (const py of process.platform === 'win32' ? ['python', 'py'] : ['python3', 'python']) {
    const r = run(py, [path.join(root, 'sync-shots.py')]);
    if (r.status === 0) {
      ok = true;
      break;
    }
  }
  if (!ok) console.warn('! screenshot sync skipped (needs python + Pillow); using the images already in site/public/img');
}
const build = args.has('--no-pack')
  ? run(process.execPath, [path.join(root, 'build.mjs')])
  : run(process.execPath, [path.join(root, 'pack-cpanel.mjs')]);
process.exit(build.status ?? 1);
