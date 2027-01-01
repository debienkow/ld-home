/* Tab Home */
import { el, icon } from './dom.js';
import { myKey, nameOfKey, state, subscribe } from './store.js';
import { fmt, isDue, todayStr } from './finlogic.js';
import { openEntrySheet, saldoText } from './finance.js';
import { docRow, openDocSheet, recentDocs } from './dms.js';
import { eventRow, inviteCard, isVac, isWash, needsAnswer, openEventSheet, upcoming } from './events.js';
import { addDays } from './evlogic.js';
import { contractTitle, dueSoon, openCompany } from './companies.js';

const dateDe = (iso) => new Date(iso + 'T00:00').toLocaleDateString('de-DE');
const greeting = () => { const h = new Date().getHours(); return h < 5 ? 'Hallo' : h < 11 ? 'Guten Morgen' : h < 18 ? 'Moin' : 'Guten Abend'; };

/* Kartenkopf: Titel führt in den Bereich */
const head = (id, title, go) =>
  el('button', { class: 'card-head', type: 'button', onclick: () => go(id) },
    icon(id), el('h2', { class: 'grow' }, title), el('span', { class: 'more' }, 'Öffnen ›'));

/* Kachel: nicht markierbar; Klick auf freie Fläche löst die Aktion des Kachel-Buttons aus.
   Eigene Buttons/Zeilen in der Kachel behalten ihre Aktion. */
const tile = (...children) => {
  const card = el('section', { class: 'card tap' }, ...children);
  card.addEventListener('click', (e) => {
    if (e.target.closest('button, a, input, select, textarea, label')) return;
    card.querySelector(':scope > .btn.wide')?.click();
  });
  return card;
};

export function mountHome(root, go) {
  function render() {
    const open = state.items.filter((i) => !i.done);
    const byStore = {};
    for (const i of open) {
      if (!i.store) continue;
      const s = state.settings.stores.find((x) => x.id === i.store);
      if (s) byStore[s.name] = (byStore[s.name] || 0) + 1;
    }
    const tags = Object.entries(byStore).map(([n, c]) => el('span', { class: 'tag big' }, `${n}: ${c}`));
    const due = state.fin.entries.filter((x) => x.planned && isDue(x));
    const saldo = saldoText();
    const notice = dueSoon();
    const invites = inviteCard(3, () => go('events'));
    const rest = upcoming().filter((e) => !needsAnswer(e) && !isVac(e) && !isWash(e));
    const washes = upcoming().filter((e) => isWash(e) && !needsAnswer(e) && addDays(e.start, -7) <= todayStr()).slice(0, 3);
    const vacs = upcoming().filter((e) => isVac(e) && addDays(e.start, -7) <= todayStr());
    const sub = (t) => el('h3', { class: 'section-title card-sub' }, t);
    const rows = (list) => el('div', { class: 'card-list' }, ...list.map((e) => eventRow(e)));
    const docs = recentDocs(3);

    const ios = /iPad|iPhone|iPod/.test(navigator.userAgent) || (navigator.platform === 'MacIntel' && navigator.maxTouchPoints > 1);
    const standalone = navigator.standalone || (window.matchMedia && window.matchMedia('(display-mode: standalone)').matches);
    let hideIos = false;
    try { hideIos = localStorage.getItem('wc-ios-hint') === '1'; } catch (e) { /* ignorieren */ }
    const iosHint = ios && !standalone && !hideIos ? el('section', { class: 'card ios-hint' },
      el('h2', null, '📲 WombiCoon als App installieren'),
      el('p', null, 'In Safari unten (iPad: oben rechts) auf „Teilen“ ', el('span', { class: 'kbd' }, '⬆︎'), ' tippen, dann „Zum Home-Bildschirm“ und „Hinzufügen“. Danach WombiCoon über das neue Symbol öffnen.'),
      el('button', { class: 'link-btn', type: 'button', onclick: () => { try { localStorage.setItem('wc-ios-hint', '1'); } catch (e) { /* ignorieren */ } render(); } }, 'Ausblenden')) : null;

    root.replaceChildren(
      ...(iosHint ? [iosHint] : []),
      el('div', { class: 'greet' },
        el('h1', { class: 'greeting' }, myKey() === 'logi' ? `Henlon ${nameOfKey('logi')} 👋🦝` : `${greeting()}, ${nameOfKey(myKey())} 👋`),
        el('p', { class: 'hint' }, new Date().toLocaleDateString('de-DE', { weekday: 'long', day: 'numeric', month: 'long' }))),
      ...(invites ? [invites] : []),
      ...(notice.length ? [el('section', { class: 'card note-card warn' },
        el('h2', null, notice.length === 1 ? 'Kündigungsfrist naht' : `${notice.length} Kündigungsfristen nahen`),
        el('p', { class: 'hint' }, 'Wenn ihr kündigen oder wechseln wollt, jetzt kümmern.'),
        ...notice.map((n) => el('button', { class: 'item fin-row', type: 'button', onclick: () => openCompany(n.c) },
          el('span', { class: 'grow fin-main' }, el('span', { class: 'item-name' }, `🏢 ${contractTitle(n.c, n.k)}`), el('span', { class: 'hint' }, `Kündigen bis ${dateDe(n.deadline)}`)),
          el('span', { class: 'amount' }, n.days === 0 ? 'heute' : `${n.days} T.`))))] : []),
      el('div', { class: 'grid' },
        tile(
          head('einkauf', 'Einkaufsliste', go),
          el('p', { class: 'big-number' }, open.length === 1 ? '1 Artikel' : `${open.length} Artikel`),
          tags.length ? el('div', { class: 'tags' }, ...tags) : null,
          !open.length ? el('p', { class: 'hint' }, 'Nichts auf der Liste.') : null,
          el('button', { class: 'btn soft wide', type: 'button', onclick: () => go('einkauf') }, open.length ? 'Liste öffnen' : '+ Artikel hinzufügen')),
        tile(
          head('finanzen', 'Finanzen', go),
          el('p', { class: 'saldo-text' }, saldo.text),
          saldo.cents ? el('p', { class: 'big-number' }, fmt(saldo.cents)) : null,
          ...(due.length ? [el('div', { class: 'due-box' },
            el('p', { class: 'due-text' }, due.length === 1 ? '⚠️ Geplante Ausgabe fällig' : `⚠️ ${due.length} geplante Ausgaben fällig`),
            ...due.map((x) => el('button', { class: 'item fin-row due', type: 'button', onclick: () => openEntrySheet(x) },
              el('span', { class: 'grow fin-main' }, el('span', { class: 'item-name' }, x.title), el('span', { class: 'hint' }, `fällig seit ${dateDe(x.date)} · verbuchen oder löschen`)),
              el('span', { class: 'amount' }, fmt(x.cents)))))] : []),
          el('button', { class: 'btn primary wide', type: 'button', onclick: () => openEntrySheet() }, '+ Neuer Eintrag')),
        tile(
          head('events', 'Nächste Events', go),
          ...(rest.length ? [sub('Nächstes Event'), rows(rest.slice(0, 1))] : [el('p', { class: 'hint card-sub' }, invites ? 'Sonst keine anstehenden Termine.' : 'Keine anstehenden Termine.')]),
          ...(rest.length > 1 ? [sub('Demnächst'), rows(rest.slice(1, 4))] : []),
          ...(vacs.length ? [sub('Urlaube'), rows(vacs)] : []),
          ...(washes.length ? [sub('Wäsche'), rows(washes)] : []),
          el('button', { class: 'btn primary wide', type: 'button', onclick: () => openEventSheet() }, '+ Neuer Termin')),
        tile(
          head('dms', 'Neueste Dokumente', go),
          el('div', { class: 'card-list' }, ...(docs.length ? docs.map(docRow) : [el('p', { class: 'hint' }, 'Noch keine Dokumente.')])),
          el('button', { class: 'btn primary wide', type: 'button', onclick: () => openDocSheet() }, '📷 Dokument aufnehmen')))
    );
  }
  render();
  return subscribe(render);
}
