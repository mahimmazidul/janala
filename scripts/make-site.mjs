/**
 * Builds site/public for Cloudflare:
 *   /                         download page (site/static)
 *   /app/…                    the web app = auto-update bundle for the PC app
 *   /app/version.json         version + SHA-256 of every file
 *   /app/bundle.zip           same bundle for Android live updates
 *   /download/…               Janala-Android.apk, Janala-Windows.zip (when present)
 * usage: APP_VERSION=0.1.42 node scripts/make-site.mjs [--apk path] [--winzip path]
 */
import { createHash } from 'node:crypto';
import { cpSync, existsSync, mkdirSync, readdirSync, readFileSync, rmSync, statSync, writeFileSync } from 'node:fs';
import { execFileSync } from 'node:child_process';
import { dirname, join, relative } from 'node:path';
import { englishPage } from './site-english.mjs';
import { guidePages, UPDATED } from './site-guides.mjs';

const root = new URL('..', import.meta.url).pathname;
const out = join(root, 'site/public');
const web = join(root, 'apps/web/dist');
const arg = (n) => {
  const i = process.argv.indexOf(n);
  return i > 0 ? process.argv[i + 1] : undefined;
};
const version = process.env.APP_VERSION;
if (!/^\d+\.\d+\.\d+$/.test(version ?? '')) throw new Error('set APP_VERSION=x.y.z');
if (!existsSync(join(web, 'index.html'))) throw new Error('build apps/web first');

// levels: bump when the native side gains something the UI needs
const MIN_HUB = 2;
const MIN_NATIVE = 2;
const HUB_LEVEL = 5;
const ANDROID_LEVEL = 48;

rmSync(out, { recursive: true, force: true });
cpSync(join(root, 'site/static'), out, { recursive: true });
// the font list goes into the page itself: one request less before the first text shows
const home = join(out, 'index.html');
const fontLink = '<link rel="stylesheet" href="/fonts/fonts.css" />';
const homeHtml = readFileSync(home, 'utf8');
if (!homeHtml.includes(fontLink)) throw new Error('fonts.css link not found in site/static/index.html');
writeFileSync(home, homeHtml.replace(fontLink, `<style>${readFileSync(join(out, 'fonts/fonts.css'), 'utf8')}</style>`));
writeFileSync(join(out, 'en.html'), englishPage(readFileSync(home, 'utf8')));
let guideUrls = '';
for (const g of guidePages()) {
  const file = join(out, `${g.path}.html`);
  mkdirSync(dirname(file), { recursive: true });
  writeFileSync(file, g.html);
  guideUrls += `  <url>\n    <loc>https://janalabd.cv${g.path}</loc>\n    <lastmod>${UPDATED}</lastmod>\n  </url>\n`;
}
const sitemap = join(out, 'sitemap.xml');
writeFileSync(sitemap, readFileSync(sitemap, 'utf8').replace('</urlset>', `${guideUrls}</urlset>`));
cpSync(web, join(out, 'app'), { recursive: true });
// Samsung / LG self-update: the TV apps run the newest copy from here (see apps/tv/loader.js)
for (const tv of ['tizen', 'webos']) {
  const dir = join(root, 'build', tv);
  if (existsSync(join(dir, 'tv.json'))) cpSync(dir, join(out, 'tv', tv), { recursive: true });
}

const walk = (d) => readdirSync(d).flatMap((n) => (statSync(join(d, n)).isDirectory() ? walk(join(d, n)) : [join(d, n)]));
const files = walk(join(out, 'app'))
  .map((f) => ({ p: relative(join(out, 'app'), f).split('\\').join('/'), h: createHash('sha256').update(readFileSync(f)).digest('hex') }))
  .filter((f) => !f.p.startsWith('.'));

execFileSync('zip', ['-q', '-r', '-9', join(out, 'app/bundle.zip'), '.', '-x', '.*'], { cwd: web });

mkdirSync(join(out, 'download'), { recursive: true });
const apk = arg('--apk');
const win = arg('--winzip');
const mac = arg('--maczip');
const linux = arg('--linuxzip');
// Workers assets are capped at 25 MiB each, so big downloads are stored in 20 MiB parts
// (download/parts/<name>.<i>) and site/src/worker.js streams them back as one file.
const PART = 20 * 1024 * 1024;
function addDownload(src, name) {
  const buf = readFileSync(src);
  if (buf.length <= PART) return cpSync(src, join(out, 'download', name));
  mkdirSync(join(out, 'download/parts'), { recursive: true });
  const parts = Math.ceil(buf.length / PART);
  for (let i = 0; i < parts; i++) writeFileSync(join(out, `download/parts/${name}.${i}`), buf.subarray(i * PART, (i + 1) * PART));
  writeFileSync(join(out, `download/parts/${name}.json`), JSON.stringify({ size: buf.length, parts }));
}
if (apk && existsSync(apk)) addDownload(apk, 'Janala-Android.apk');
if (win && existsSync(win)) addDownload(win, 'Janala-Windows.zip');
if (mac && existsSync(mac)) addDownload(mac, 'Janala-Mac.zip');
if (linux && existsSync(linux)) addDownload(linux, 'Janala-Linux.zip');
const wgt = arg('--wgt');
const ipk = arg('--ipk');
if (wgt && existsSync(wgt)) addDownload(wgt, 'Janala-Samsung.wgt');
if (ipk && existsSync(ipk)) addDownload(ipk, 'Janala-LG.ipk');

const SITE = 'https://janala.janala-bd.workers.dev';
writeFileSync(
  join(out, 'app/version.json'),
  JSON.stringify(
    {
      version,
      minHub: MIN_HUB,
      minNative: MIN_NATIVE,
      hub: { level: HUB_LEVEL, url: `${SITE}/#windows` },
      android: { level: ANDROID_LEVEL, url: `${SITE}/download/Janala-Android.apk` },
      files,
    },
    null,
    0,
  ),
);
console.log(`site ready: ${files.length} files, version ${version}`);
