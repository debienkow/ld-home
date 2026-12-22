/* Hinweis auf eine neue Version */
const EVERY = 15 * 60 * 1000;
const own = () => [...document.querySelectorAll('script[type=module][src]')].map((s) => new URL(s.src).pathname.split('/').pop());
let found = false, last = 0, notify = null;

async function check() {
  if (found || !import.meta.env.PROD || !navigator.onLine || document.visibilityState !== 'visible' || Date.now() - last < 60000) return;
  last = Date.now();
  try {
    const r = await fetch(`${import.meta.env.BASE_URL}assets.json`, { cache: 'no-store' });
    const names = r.ok ? await r.json() : null;
    const mine = own();
    if (!Array.isArray(names) || !names.length || !mine.length) return;
    if (mine.every((m) => names.some((n) => String(n).endsWith('/' + m)))) return;
    found = true;
    if (notify) notify();
  } catch (e) { /* ignorieren */ }
}

export function onUpdate(fn) {
  notify = fn;
  if (found) fn();
}
document.addEventListener('visibilitychange', check);
setInterval(check, EVERY);
setTimeout(check, 5000);
