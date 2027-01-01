/* Google-Kalender-Sync über ein Apps-Script (Web-App im Google-Konto) */
import { endOf, addDays, isWash, movedPatch, todayIso, WASH } from './evlogic.js';
import { toast } from './dom.js';
import { nameOfKey, patchEvent, removeEvent, replaceEvConfigField, saveEvConfig, saveEvent, state } from './store.js';

export const gcalConfig = () => state.ev.config.gcal || null;
export const validGcalUrl = (u) => /^https:\/\/script\.google\.com\/macros\/s\/[\w-]+\/exec$/.test(String(u || '').trim());
export const gcalReady = () => { const g = gcalConfig(); return !!(g && g.token && validGcalUrl(g.url)); };

async function call(action, payload = {}) {
  const g = gcalConfig();
  if (!g || !validGcalUrl(g.url)) throw new Error('url');
  const ctl = new AbortController();
  const timer = setTimeout(() => ctl.abort(), 45000);
  try {
    const r = await fetch(g.url.trim(), { method: 'POST', headers: { 'Content-Type': 'text/plain;charset=utf-8' }, body: JSON.stringify({ token: g.token, action, ...payload }), signal: ctl.signal, referrerPolicy: 'no-referrer' });
    if (!r.ok) throw new Error(`http ${r.status}`);
    const data = await r.json();
    if (!data || data.error) throw new Error((data && data.error) || 'antwort');
    return data;
  } finally { clearTimeout(timer); }
}
export const gcalPing = async () => { const r = await call('ping'); info.calendar = r.calendar || ''; info.version = r.version || ''; return r; };

/* Stand des letzten Abgleichs für die Einstellungen */
export const info = { at: 0, ok: null, error: '', changes: 0, calendar: '', version: '' };
let warned = false;

/* Zielkalender: eigener Unterkalender für Wäsche (ab Skript v1.6) */
const calOf = (e) => (isWash(e) ? WASH.id : '');
const hasWashCal = (v) => { const [a, b] = String(v || '').split('.').map(Number); return a > 1 || (a === 1 && b >= 6); };
const washWho = (title) => ['dudi', 'logi'].find((k) => String(title || '').toLowerCase().includes(nameOfKey(k).toLowerCase())) || '';
function washFields(g) {
  const who = washWho(g.title);
  return { categoryId: WASH.id, dryer: g.start === g.end, ...(who ? { who } : {}) };
}
const toG = (e) => ({ gid: e.gid || '', title: e.title, allDay: e.allDay !== false, start: e.start, end: endOf(e), startTime: e.startTime || '', endTime: e.endTime || '', location: e.location || '', note: e.note || '', cal: calOf(e) });
const sameFields = (e, g) => e.title === g.title && e.start === g.start && endOf(e) === g.end && (e.allDay !== false) === g.allDay && (e.startTime || '') === g.startTime && (e.endTime || '') === g.endTime && (e.location || '') === g.location && (e.note || '') === g.note;
const idFor = (key) => 'g_' + key.replace(/[^A-Za-z0-9]/g, '').slice(0, 80);
const fromG = (g) => ({ title: String(g.title || '(ohne Titel)'), start: g.start, end: g.end, allDay: !!g.allDay, startTime: g.startTime || '', endTime: g.endTime || '', location: g.location || '', note: g.note || '' });
const okG = (g) => g && typeof g.gid === 'string' && g.gid && /^\d{4}-\d{2}-\d{2}$/.test(g.start || '');
const keyOfLocal = (e) => e.gkey || e.gid;

/* Serientermine haben je Vorkommen dieselbe Google-Id: Schlüssel um das Datum ergänzen */
function withKeys(gevs) {
  const list = gevs.filter(okG);
  const count = new Map();
  for (const g of list) count.set(g.gid, (count.get(g.gid) || 0) + 1);
  return list.map((g) => {
    const series = !!g.recurring || count.get(g.gid) > 1;
    return { ...g, series, key: series ? `${g.gid}#${g.start}` : g.gid };
  });
}
/* Neue Termine einer Serie übernehmen die Antwort, die für die ganze Serie galt */
function seriesRsvp(g) {
  if (!g.series) return {};
  const sib = state.ev.events.filter((e) => e.gid === g.gid && e.start < g.start).sort((a, b) => b.start.localeCompare(a.start));
  const out = {};
  for (const k of ['dudi', 'logi']) { const s = sib.find((e) => e.rsvp && e.rsvp[k]); if (s && s.rsvpSeries && s.rsvpSeries[k]) out[k] = s.rsvp[k]; }
  return Object.keys(out).length ? { rsvp: out, rsvpSeries: Object.fromEntries(Object.keys(out).map((k) => [k, true])) } : {};
}
const newLocal = (g) => ({ ...fromG(g), categoryId: 'sonstiges', important: false, participants: ['dudi', 'logi'], vacation: [], rsvp: {}, ...(g.cal === WASH.id ? { ...washFields(g), rsvp: washWho(g.title) ? { [washWho(g.title)]: 'yes' } : {} } : {}), gid: g.gid, gcal: g.cal || '', ...(g.series ? { gkey: g.key, gser: true } : {}), gsyncedAt: g.updated || Date.now(), createdBy: state.user.uid, createdAt: Date.now(), ...seriesRsvp(g) });

/* Gelöschte Termine: Ids dieser Sitzung und Google-Ids als Grabstein in config/events.gdel */
const dead = new Set();
const deadG = new Set();
const tombs = () => state.ev.config.gdel || {};
const alive = (id) => !dead.has(id) && state.ev.events.some((x) => x.id === id);

/* Nach dem Speichern eines Termins nach Google schreiben; Fehlschlag wird vorgemerkt und beim Abgleich nachgeholt */
const inflight = new Map();
export function pushEvent(id, event) {
  const job = (inflight.get(id) || Promise.resolve()).then((gid) => push(id, gid && !event.gid ? { ...event, gid } : event));
  inflight.set(id, job);
  job.finally(() => { if (inflight.get(id) === job) inflight.delete(id); });
  return job;
}
async function push(id, event) {
  if (!gcalReady() || event.gser || event.owner || dead.has(id)) return event.gid || '';
  try {
    const r = await call('upsert', { event: toG(event) });
    if (dead.has(id)) { await call('delete', { gid: r.gid }).catch(() => {}); return ''; }
    /* Kalenderwechsel: neue Google-Id, die alte nicht wieder einlesen */
    if (event.gid && r.gid !== event.gid) { deadG.add(event.gid); await saveEvConfig({ gdel: { [event.gid]: Date.now() } }); }
    await patchEvent(id, { gid: r.gid, gsyncedAt: r.updated || Date.now(), gdirty: false, gcal: r.cal || '' });
    return r.gid;
  } catch (e) {
    if (event.gid && alive(id) && String(e && e.message) !== 'serie') patchEvent(id, { gdirty: true });
    return event.gid || '';
  }
}
/* Termin darf wieder abgeglichen werden (z. B. Erinnerung erneut eingeschaltet) */
export const revive = (id) => dead.delete(id);
/* Termin aus Google entfernen, in der App behalten */
export async function unlinkEvent(event) {
  if (!event.gid) return;
  deadG.add(event.gid);
  await saveEvConfig({ gdel: { [event.gid]: Date.now() } });
  pushDelete(event.gid);
}
export async function pushDelete(gid) {
  if (!gcalReady() || !gid) return;
  try { await call('delete', { gid }); } catch (e) { /* ignorieren */ }
}

/* Termin löschen, auch in Google, ohne dass er beim Abgleich zurückkommt */
export async function deleteEvent(event) {
  dead.add(event.id);
  const cur = state.ev.events.find((x) => x.id === event.id) || event;
  await removeEvent(event.id);
  if (cur.gid) {
    deadG.add(cur.gid);
    await saveEvConfig({ gdel: { [cur.gid]: Date.now() } });
    pushDelete(cur.gid);
  }
}

const FRESH = 60 * 1000;
/* So lange hat das anlegende Gerät Zeit, einen neuen Termin selbst hochzuladen */
const GRACE = 2 * 60 * 1000;
/* Noch nicht verknüpfter App-Termin, der diesem Google-Termin entspricht */
const twinOf = (g) => (g.series ? null : state.ev.events.find((e) => !e.gid && !e.owner && !dead.has(e.id) && e.title.trim() === String(g.title || '').trim() && e.start === g.start && endOf(e) === g.end && (e.allDay !== false) === !!g.allDay && (e.startTime || '') === (g.startTime || '')));
/* Derselbe Google-Termin zweimal in der App: einen behalten, Antworten zusammenführen */
async function dropTwins() {
  const by = new Map();
  for (const e of state.ev.events) if (e.gid && !e.gser && !dead.has(e.id)) by.set(e.gid, [...(by.get(e.gid) || []), e]);
  let n = 0;
  for (const list of by.values()) {
    if (list.length < 2) continue;
    const [keep, ...rest] = list.sort((a, b) => a.id.startsWith('g_') - b.id.startsWith('g_') || a.id.localeCompare(b.id));
    const rsvp = {};
    for (const k of ['dudi', 'logi']) if (!(keep.rsvp && keep.rsvp[k])) { const hit = rest.find((x) => x.rsvp && x.rsvp[k]); if (hit) rsvp[k] = hit.rsvp[k]; }
    if (Object.keys(rsvp).length) await saveEvent(keep.id, { rsvp });
    for (const x of rest) { await removeEvent(x.id); n++; }
  }
  return n;
}
let running = null;
/* Google -> App und fehlende Termine hochladen */
export function syncNow(opts = {}) {
  if (!gcalReady() || !state.user || !navigator.onLine) return Promise.resolve({ ok: false, error: navigator.onLine ? 'nicht verbunden' : 'offline' });
  if (running) return running;
  running = runSync(opts).then((r) => {
    Object.assign(info, { at: Date.now(), ok: r.ok, error: r.error || '', changes: r.changes || 0 });
    if (!r.ok && !opts.manual && !warned) { warned = true; toast(`Google-Abgleich fehlgeschlagen: ${r.error || 'unbekannt'}`, { bad: true }); }
    if (r.ok) warned = false;
    return r;
  }).finally(() => { running = null; });
  return running;
}
async function runSync(opts) {
  try {
    const from = addDays(todayIso(), -30), to = addDays(todayIso(), 400);
    await Promise.allSettled([...inflight.values()]);
    const res = await call('list', { from, to });
    await Promise.allSettled([...inflight.values()]);
    if (!Array.isArray(res.events)) throw new Error('antwort');
    if (!state.user) return { ok: false };
    const tomb = tombs();
    const all = withKeys(res.events);
    for (const gid of new Set(all.filter((g) => tomb[g.gid]).map((g) => g.gid))) await call('delete', { gid }).catch(() => {});
    const gevs = all.filter((g) => !tomb[g.gid]);
    const listed = new Set(all.map((g) => g.gid));
    const stale = Object.keys(tomb).filter((gid) => !listed.has(gid) && Date.now() - tomb[gid] > 86400000);
    if (stale.length) await replaceEvConfigField({ gdel: Object.fromEntries(Object.entries(tomb).filter(([gid]) => !stale.includes(gid))) });
    const byKey = new Map(gevs.map((g) => [g.key, g]));
    let changes = await dropTwins();
    const local = state.ev.events.filter((e) => !dead.has(e.id));
    const localByKey = new Map(local.filter((e) => e.gid).map((e) => [keyOfLocal(e), e]));
    for (const g of byKey.values()) {
      const e = localByKey.get(g.key);
      if (deadG.has(g.gid) || tombs()[g.gid]) continue;
      if (!e) {
        if (state.ev.events.some((x) => keyOfLocal(x) === g.key)) continue;
        const twin = twinOf(g);
        if (twin) { await patchEvent(twin.id, { gid: g.gid, gsyncedAt: g.updated || Date.now(), gdirty: false, gcal: g.cal || '' }); continue; }
        await saveEvent(idFor(g.key), newLocal(g));
        changes++;
      } else if (!e.gdirty && g.updated > (e.gsyncedAt || 0) + 1500 && !sameFields(e, g)) {
        await saveEvent(e.id, { ...fromG(g), ...(isWash(e) ? { dryer: g.start === g.end } : {}), gsyncedAt: g.updated, ...(movedPatch(e, fromG(g), ['dudi', 'logi']) || {}) });
        changes++;
      }
      /* In Google in den oder aus dem Wäschekalender verschoben */
      if (e && !e.gdirty && hasWashCal(res.version) && (g.cal || '') !== (e.gcal || '')) {
        await saveEvent(e.id, { gcal: g.cal || '', ...(g.cal === WASH.id ? washFields(g) : isWash(e) ? { categoryId: 'sonstiges' } : {}) });
        changes++;
      }
    }
    const inRange = (e) => endOf(e) >= from && e.start <= to;
    const synced = local.filter((e) => e.gid && inRange(e));
    const gone = synced.filter((e) => !byKey.has(keyOfLocal(e)) && Date.now() - (e.gsyncedAt || 0) > FRESH);
    let skipped = 0;
    const risky = (!gevs.length && gone.length >= 2) || (gone.length > 5 && gone.length > synced.length / 2);
    if (risky && !opts.force) skipped = gone.length;
    else for (const e of gone) { await removeEvent(e.id); changes++; }
    const goneIds = new Set(skipped ? [] : gone.map((e) => e.id));
    for (const { id } of [...state.ev.events]) {
      const e = state.ev.events.find((x) => x.id === id);
      if (!e || inflight.has(id) || (!e.gid && Date.now() - (e.createdAt || 0) < GRACE)) continue;
      if (e.owner || e.gser || goneIds.has(e.id) || !alive(e.id) || !inRange(e)) continue;
      const wrongCal = hasWashCal(res.version) && calOf(e) !== (e.gcal || '') && e.createdBy === state.user.uid;
      if (e.gid ? e.gdirty || wrongCal : e.createdBy === state.user.uid) { await pushEvent(e.id, e); changes++; }
    }
    return { ok: true, changes, skipped };
  } catch (err) {
    return { ok: false, error: String(err.message || err) };
  }
}

/* Einmalig: alte Termine (vor dem Abgleichfenster) aus allen eigenen Kalendern des Kontos holen */
export async function importOld() {
  if (!gcalReady() || !state.user) return { ok: false, error: 'nicht verbunden' };
  try {
    const res = await call('listAll', { from: '2000-01-01', to: addDays(todayIso(), -31) });
    const have = new Set(state.ev.events.filter((e) => e.gid).map(keyOfLocal));
    const tomb = tombs();
    let n = 0;
    for (const g of withKeys(res.events || [])) {
      if (have.has(g.key) || tomb[g.gid]) continue;
      have.add(g.key);
      await saveEvent(idFor(g.key), newLocal(g));
      n++;
    }
    return { ok: true, count: n };
  } catch (err) { return { ok: false, error: String(err.message || err) }; }
}

export const saveGcalConfig = (cfg) => saveEvConfig({ gcal: cfg });

let started = false;
export function startGcalSync() {
  if (started) return;
  started = true;
  setTimeout(syncNow, 4000);
  setInterval(() => { if (document.visibilityState === 'visible') syncNow(); }, 5 * 60 * 1000);
  document.addEventListener('visibilitychange', () => { if (document.visibilityState === 'visible') syncNow(); });
  window.addEventListener('online', () => syncNow());
}
