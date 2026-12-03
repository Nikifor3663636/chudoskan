// Відкриває веб-версію ЧудоСкан у WebKit (рушій Safari) з профілем iPhone.
//
//   node open.js                         — вікно, в якому можна клікати (закрий його, щоб вийти)
//   node open.js --shot                  — без вікна: скриншот у ios-sim/shots/
//   node open.js --device "iPhone SE"    — інший профіль (список: --list)
//   node open.js --url http://...        — відкрити адресу замість локальної збірки
//
// Без --url роздає shared/build/dist/composeWebCompatibility/productionExecutable
// (зібрати: ./gradlew :shared:composeCompatibilityBrowserDistribution).

import { createServer } from 'node:http';
import { readFile, stat, mkdir } from 'node:fs/promises';
import { join, extname, resolve, sep } from 'node:path';
import { fileURLToPath } from 'node:url';
import { webkit, devices } from 'playwright';

const here = fileURLToPath(new URL('.', import.meta.url));
const distDir = resolve(here, '..', 'shared', 'build', 'dist', 'wasmJs', 'productionExecutable');

const args = process.argv.slice(2);
const opt = (name) => {
  const i = args.indexOf(name);
  return i >= 0 ? args[i + 1] : undefined;
};

if (args.includes('--list')) {
  console.log(Object.keys(devices).filter((d) => d.startsWith('iPhone') && !d.includes('landscape')).join('\n'));
  process.exit(0);
}

const deviceName = opt('--device') ?? 'iPhone 15';
const device = devices[deviceName];
if (!device) {
  console.error(`Немає профілю «${deviceName}». Подивись: node open.js --list`);
  process.exit(1);
}
const shot = args.includes('--shot');

const types = {
  '.html': 'text/html; charset=utf-8',
  '.js': 'text/javascript; charset=utf-8',
  '.mjs': 'text/javascript; charset=utf-8',
  '.wasm': 'application/wasm',
  '.json': 'application/json',
  '.webmanifest': 'application/manifest+json',
  '.css': 'text/css',
  '.png': 'image/png',
  '.svg': 'image/svg+xml',
  '.ico': 'image/x-icon',
  '.ttf': 'font/ttf',
  '.otf': 'font/otf',
  '.woff2': 'font/woff2',
  '.map': 'application/json',
};

async function serveDist() {
  try {
    await stat(join(distDir, 'index.html'));
  } catch {
    console.error(`Немає збірки в ${distDir}\nЗбери: ./gradlew :shared:composeCompatibilityBrowserDistribution`);
    process.exit(1);
  }
  const server = createServer(async (req, res) => {
    let path = decodeURIComponent(new URL(req.url, 'http://x').pathname);
    if (path.endsWith('/')) path += 'index.html';
    const file = resolve(distDir, '.' + path);
    if (file !== distDir && !file.startsWith(distDir + sep)) {
      res.writeHead(403).end();
      return;
    }
    try {
      const body = await readFile(file);
      res.writeHead(200, {
        'Content-Type': types[extname(file)] ?? 'application/octet-stream',
        'Cache-Control': 'no-store',
      });
      res.end(body);
    } catch {
      res.writeHead(404).end('not found');
    }
  });
  await new Promise((ok) => server.listen(0, '127.0.0.1', ok));
  return { server, url: `http://localhost:${server.address().port}/` };
}

const external = opt('--url');
const local = external ? null : await serveDist();
const url = external ?? local.url;

const browser = await webkit.launch({ headless: shot });
const context = await browser.newContext({ ...device, locale: 'uk-UA', timezoneId: 'Europe/Kyiv' });
const page = await context.newPage();
page.on('console', (m) => console.log(`[${m.type()}] ${m.text()}`));
page.on('pageerror', (e) => console.log(`[pageerror] ${e.message}`));

console.log(`WebKit ${browser.version()} · ${deviceName} ${device.viewport.width}×${device.viewport.height} · ${url}`);
await page.goto(url);

if (shot) {
  // Compose малює в canvas — чекаємо, поки wasm завантажиться й перший кадр з'явиться.
  await page.waitForSelector('canvas', { timeout: 60_000 }).catch(() => {});
  await page.waitForTimeout(4000);
  const dir = join(here, 'shots');
  await mkdir(dir, { recursive: true });
  const out = join(dir, `${deviceName.replace(/\W+/g, '-')}-${Date.now()}.png`);
  await page.screenshot({ path: out });
  console.log(`Скриншот: ${out}`);
  await browser.close();
  local?.server.close();
} else {
  console.log('Вікно відкрите. Закрий його, щоб завершити.');
  await new Promise((done) => page.on('close', done));
  await browser.close().catch(() => {});
  local?.server.close();
}
