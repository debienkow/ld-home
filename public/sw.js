/* WombiCoon service worker v6 */
const CACHE = 'wombicoon-v4';

self.addEventListener('install', () => self.skipWaiting());

self.addEventListener('activate', (e) => {
  e.waitUntil(
    caches.keys()
      .then((keys) => Promise.all(keys.filter((k) => k !== CACHE).map((k) => caches.delete(k))))
      .then(() => self.clients.claim())
  );
});

const sameOrigin = (url) => { try { return new URL(url).origin === location.origin; } catch (e) { return false; } };

const HOME = self.registration.scope;
const ASSETS = new URL('assets/', HOME).href;
const SLOW = 3000;

const fill = async (c, urls) => (await Promise.all(urls.map(async (u) => {
  if (await c.match(u)) return true;
  try { const res = await fetch(u); if (res.ok) await c.put(u, res); return res.ok; } catch (e) { return false; }
}))).every(Boolean);

/* Neuen Stand erst vollständig laden, dann Startseite tauschen und alte Dateien entfernen */
async function tidy(c) {
  const [list, page] = await Promise.all([fetch(new URL('assets.json', HOME), { cache: 'no-store' }), fetch(HOME, { cache: 'no-cache' })]);
  if (!list.ok || !page.ok) return;
  const names = await list.json();
  if (!Array.isArray(names) || !names.length) return;
  const keep = new Set(names.filter((n) => typeof n === 'string').map((n) => new URL(n, HOME).href).filter((u) => u.startsWith(ASSETS)));
  const used = [...(await page.clone().text()).matchAll(/assets\/[\w.-]+/g)].map((m) => new URL(m[0], HOME).href);
  if (!used.length || !used.every((u) => keep.has(u))) return;
  if (!(await fill(c, [...keep]))) return;
  await c.put(HOME, page);
  for (const req of await c.keys()) if (req.url.startsWith(ASSETS) && !keep.has(req.url)) await c.delete(req);
}

self.addEventListener('message', (e) => {
  const list = e.data && Array.isArray(e.data.precache) ? e.data.precache.filter(sameOrigin).slice(0, 80) : [];
  if (!list.length) return;
  e.waitUntil(caches.open(CACHE).then((c) => fill(c, list).then(() => tidy(c))).catch(() => {}));
});

/* Startseite: Netz, nach 3 s ohne Antwort der gespeicherte Stand */
async function startPage(req) {
  const c = await caches.open(CACHE);
  const net = fetch(req);
  net.catch(() => {});
  const cached = (await c.match(HOME)) || (await c.match(req));
  if (!cached) return net;
  const late = new Promise((r) => setTimeout(() => r(null), SLOW));
  try { const res = await Promise.race([net, late]); return res && res.ok ? res : cached; } catch (e) { return cached; }
}

/* Programmdateien haben eindeutige Namen: zuerst aus dem Speicher */
async function assetFile(req) {
  const c = await caches.open(CACHE);
  const hit = await c.match(req.url);
  if (hit) return hit;
  const res = await fetch(req);
  if (res.ok && res.type === 'basic') c.put(req.url, res.clone()).catch(() => {});
  return res;
}

self.addEventListener('fetch', (e) => {
  const req = e.request;
  if (req.method !== 'GET' || !sameOrigin(req.url) || req.url.startsWith(new URL('demo/', HOME).href)) return;
  if (req.url.startsWith(ASSETS)) return e.respondWith(assetFile(req));
  if (req.mode === 'navigate') return e.respondWith(startPage(req));
  e.respondWith(
    fetch(req)
      .then((res) => {
        if (res.ok && res.type === 'basic') {
          const copy = res.clone();
          caches.open(CACHE).then((c) => c.put(req, copy)).catch(() => {});
        }
        return res;
      })
      .catch(() => caches.match(req).then((r) => r || Response.error()))
  );
});
