# Spielt Beispieldaten in die lokale Firebase-Nachbildung und bedient die App auf einer virtuellen Uhr
import json, os, re, subprocess, time, urllib.request, urllib.error
from datetime import datetime, timedelta
P, ID = 'ld-home-84c61', 'de.dennis.wombicoon.uhr'
DUDI, LOGI = 'In3JXPoEyMPJz2BmUdZBNLJOqHK2', 'ImUdo4fdrESRrZ1P1roaebCpqC03'
FS = f'http://127.0.0.1:8080/v1/projects/{P}/databases/(default)/documents'
os.makedirs('bilder', exist_ok=True)
fehler = []

def http(method, url, body=None):
    r = urllib.request.Request(url, method=method, data=json.dumps(body).encode() if body is not None else None, headers={'Authorization': 'Bearer owner', 'Content-Type': 'application/json'})
    with urllib.request.urlopen(r, timeout=30) as f: return json.loads(f.read() or '{}')

def enc(v):
    if v is None: return {'nullValue': None}
    if isinstance(v, bool): return {'booleanValue': v}
    if isinstance(v, int): return {'integerValue': str(v)}
    if isinstance(v, float): return {'doubleValue': v}
    if isinstance(v, str): return {'stringValue': v}
    if isinstance(v, list): return {'arrayValue': {'values': [enc(x) for x in v]}}
    return {'mapValue': {'fields': {k: enc(x) for k, x in v.items()}}}
def dec(v):
    k, x = next(iter(v.items()))
    if k == 'integerValue': return int(x)
    if k == 'mapValue': return {a: dec(b) for a, b in x.get('fields', {}).items()}
    if k == 'arrayValue': return [dec(a) for a in x.get('values', [])]
    return x
def put(path, d): http('PATCH', f'{FS}/{path}', {'fields': {k: enc(v) for k, v in d.items()}})
def get(path):
    try: return {k: dec(v) for k, v in http('GET', f'{FS}/{path}').get('fields', {}).items()}
    except urllib.error.HTTPError: return None
def alle(col): return [{k: dec(v) for k, v in d.get('fields', {}).items()} | {'id': d['name'].split('/')[-1]} for d in http('GET', f'{FS}/{col}?pageSize=300').get('documents', [])]

def pruef(name, ok, info=''):
    print('OK    ' if ok else 'FEHLER', name, info)
    if not ok: fehler.append(name)

ms = int(time.time() * 1000)
now = datetime.now()
tag = lambda n: (now + timedelta(days=n)).strftime('%Y-%m-%d')
for uid, mail in ((DUDI, 'dudi@example.com'), (LOGI, 'logi@example.com')):
    http('POST', f'http://127.0.0.1:9099/identitytoolkit.googleapis.com/v1/projects/{P}/accounts', dict(localId=uid, email=mail, password='testwort'))
    put(f'profiles/{uid}', dict(displayName='Dudi' if uid == DUDI else 'Logimann'))
def artikel(i, n, c, **k): put(f'items/{i}', dict(name=n, qty='', categoryId=c, store=None, owner='', done=False, doneAt=0, createdBy=LOGI, createdAt=ms) | k)
artikel('i1', 'Milch', 'milch', qty='2x'); artikel('i2', 'Äpfel', 'obst'); artikel('i3', 'Spülmittel', 'haushalt'); artikel('i4', 'Hafermilch', 'milch', qty='Vorrat')
artikel('i5', 'Nur bei Lidl', 'brot', store='lidl'); artikel('i6', 'Geheimnis von Logi', 'suess', owner=LOGI); artikel('i7', 'Butter', 'milch', done=True, doneAt=ms)
put('catalog/hafermilch', dict(name='Hafermilch', categoryId='milch', stock=dict(target=8, min=2, count=1, countAt=ms - 1000)))
def buch(i, t, d, title, c, p, **k): put(f'fin_entries/{i}', dict(type=t, date=tag(d), time='', title=title, cents=c, payer=p, categoryId='supermarkt', noSplit=False, planned=False, note='', createdAt=ms - 10**8) | k)
buch('f1', 'expense', -20, 'Lidl', 4520, 'dudi'); buch('f2', 'expense', -12, 'REWE', 2310, 'logi'); buch('f3', 'expense', -5, 'Kino', 2400, 'dudi'); buch('f4', 'expense', -3, 'Geschenk', 3000, 'logi', noSplit=True)
buch('f5', 'income', -10, 'Gehalt', 250000, 'dudi', noSplit=True); buch('f6', 'settlement', -2, 'Ausgleich', 500, 'dudi'); buch('f7', 'expense', 30, 'Hotel', 36540, '', planned=True); buch('f9', 'income', -4, 'Guthaben', 5000, 'dudi')
def termin(i, t, d, **k): put(f'events/{i}', dict(title=t, categoryId='treffen', start=tag(d), end=tag(d), allDay=True, startTime='', endTime='', location='', participants=['dudi', 'logi'], rsvp={}, createdBy=LOGI, createdAt=ms) | k)
termin('kino', 'Kino mit Logi', 1, allDay=False, startTime='19:30', endTime='22:00', location='UCI Mundsburg, Hamburg', lat=53.5689, lon=10.0269, rsvp={'dudi': 'yes'})
termin('bowl', 'Bowlen', 10, allDay=False, startTime='18:00', endTime='20:00'); termin('frist', 'Kündigung Strom', 0, kind='deadline'); termin('urlaub', 'Arbeitsurlaub Logi', 0, categoryId='arbeitsurlaub', participants=[])
for n in range(3): termin(f's{n}', 'Spieleabend', 12 + 7 * n, gser=True, gid='serie1', allDay=False, startTime='19:00')

def adb(*a, t=120):
    r = subprocess.run(['adb', *a], capture_output=True, text=True, timeout=t); return (r.stdout + r.stderr).strip()
def shot(n):
    adb('shell', 'input', 'keyevent', 'KEYCODE_WAKEUP')
    with open(f'bilder/{n}.png', 'wb') as f: f.write(subprocess.run(['adb', 'exec-out', 'screencap', '-p'], capture_output=True, timeout=60).stdout)
def texte():
    adb('shell', 'uiautomator', 'dump', '/sdcard/ui.xml'); x = adb('shell', 'cat', '/sdcard/ui.xml')
    return [(a, [int(v) for v in b]) for a, b in ((m[0], m[1:]) for m in re.findall(r'text="([^"]+)"[^>]*?bounds="\[(-?\d+),(-?\d+)\]\[(-?\d+),(-?\d+)\]"', x))]
W, H = 454, 454
def tap(label, n=8):
    for v in range(n):
        for t, b in texte():
            if t == label or t.startswith(label):
                y = (b[1] + b[3]) // 2
                if 40 < y < H - 40: adb('shell', 'input', 'tap', str((b[0] + b[2]) // 2), str(y)); time.sleep(3); return True
        if v % 2: adb('shell', 'input', 'swipe', str(W // 2), str(H - 150), str(W // 2), str(H // 2 - 60), '400')
        time.sleep(2)
    pruef(f'Knopf „{label}“ gefunden', False, [t for t, _ in texte()]); return False
def sieht(label): return any(label in t for t, _ in texte())
def auf(ziel, *extra): adb('shell', 'am', 'start', '-S', '-n', f'{ID}/de.dennis.wombicoon.MainActivity', *(['--es', 'ziel', ziel] if ziel else []), *extra); time.sleep(9)

adb('shell', 'settings', 'put', 'system', 'screen_off_timeout', '1800000'); adb('shell', 'svc', 'power', 'stayon', 'true')
W, H = [int(x) for x in adb('shell', 'wm', 'size').split()[-1].split('x')]
adb('shell', 'pm', 'grant', ID, 'android.permission.POST_NOTIFICATIONS')
# Tasten wie mit dem Finger: per adb eingefügter Text kommt in der Uhren-Tastatur nicht in der App an
TASTEN = {c: (37 + 42.1 * i, 200) for i, c in enumerate('qwertyuiop')} | {c: (44 + 45.6 * i, 268) for i, c in enumerate('asdfghjkl')} | {c: (83 + 48 * i, 336) for i, c in enumerate('zxcvbnm')}
def tippe(wort):
    for c in wort: x, y = TASTEN[c]; adb('shell', 'input', 'tap', str(int(x * W / 454)), str(int(y * H / 454))); time.sleep(.6)
def haken():
    for _ in range(4):
        adb('shell', 'input', 'tap', str(int(W * .828)), str(int(H * .29))); time.sleep(4)
        if 'mInputShown=true' not in adb('shell', 'dumpsys', 'input_method'): return
# Anmelden
auf('', '--es', 'mail', 'dudi@example.com'); shot('01-anmelden')
tap('Passwort'); tippe('falsch'); shot('02-tastatur'); haken(); time.sleep(6)
pruef('Falsches Passwort wird abgelehnt', sieht('stimmt nicht'), [t for t, _ in texte()]); shot('03-falsch')
tap('Passwort'); tippe('testwort'); haken(); time.sleep(10); shot('04-start')
pruef('Angemeldet', sieht('Einkauf'), [t for t, _ in texte()])
if fehler: open('bilder/log.txt', 'w').write(adb('logcat', '-d', '-t', '5000')); raise SystemExit(1)
# Einkauf
auf('einkauf'); shot('05-laden'); tap('Budni'); time.sleep(2); shot('06-liste')
tt = [t for t, _ in texte()]; print(tt)
pruef('Fremder Laden und Privates fehlen', not any('Lidl' in t or 'Geheimnis' in t for t in tt))
pruef('Budni beginnt mit Haushalt', 'Spülmittel' in tt and 'Äpfel' in tt and tt.index('Spülmittel') < tt.index('Äpfel'))
tap('Milch'); shot('07-abgehakt'); pruef('Milch ist abgehakt', get('items/i1')['done'] is True and get('items/i1')['doneAt'] > ms)
tap('Milch'); pruef('Milch ist zurückgeholt', get('items/i1')['done'] is False)
tap('Hafermilch'); time.sleep(3); s = get('catalog/hafermilch')['stock']; pruef('Vorrat gilt als aufgefüllt', s.get('ok') is True and s['before']['count'] == 1 and s['target'] == 8, s)
auf('einkauf'); pruef('Letzter Laden steht oben', [t for t, _ in texte() if t in ('REWE', 'Lidl', 'Penny', 'Budni', 'Alle Läden')][:1] == ['Budni']); shot('08-laden-wieder')
# Einsprechen (Text statt Mikrofon)
auf('sprechen', '--es', 'text', "'zwei Packungen Butter, Kaffee und Äpfel'"); shot('09-eingesprochen')
neu = [i for i in alle('items') if i.get('createdBy') == DUDI]; print(neu)
pruef('Zwei Artikel ergänzt, Äpfel nicht doppelt', sorted((i['name'], i['qty'], i['categoryId']) for i in neu) == [('Butter', '2 Pck', 'milch'), ('Kaffee', '', 'getraenke')])
tap('Rückgängig'); pruef('Einsprechen zurückgenommen', not [i for i in alle('items') if i.get('createdBy') == DUDI])
# Aufzählung ohne „und“, unklares Paar per Tipp trennen
meine = lambda: sorted(i['name'] for i in alle('items') if i.get('createdBy') == DUDI)
auf('sprechen', '--es', 'text', "'Brot Servietten Käse Druckerpapier Zahnpasta'"); shot('09b-aufzaehlung'); pruef('Aufzählung ohne und', meine() == sorted(['Brot', 'Servietten', 'Käse', 'Druckerpapier', 'Zahnpasta']), meine())
tap('Rückgängig')
auf('sprechen', '--es', 'text', "'Druckerpapier Glückwunschkarte'"); shot('09c-paar'); pruef('Unklares Paar bleibt zusammen', meine() == ['Druckerpapier Glückwunschkarte'], meine())
tap('Druckerpapier Glückwunschkarte'); time.sleep(3); shot('09d-getrennt'); pruef('Paar getrennt', meine() == ['Druckerpapier', 'Glückwunschkarte'], meine())
tap('Rückgängig'); pruef('Alles zurückgenommen', meine() == [], meine())
# Termine
auf('termin'); shot('10-termin'); pruef('Nächster Termin ist das Kino', sieht('Kino mit Logi') and not sieht('Kündigung')); adb('logcat', '-c'); tap('Route'); shot('11-route'); print([l[-160:] for l in adb('logcat', '-d').splitlines() if 'google.navigation' in l][:2])
auf('einladungen'); shot('12-einladung'); tap('Zusagen'); shot('13-zugesagt')
e = get('events/bowl'); pruef('Bowlen zugesagt, Titel bleibt', e['rsvp'] == {'dudi': 'yes'} and e['title'] == 'Bowlen', e['rsvp'])
tap('Absagen'); e = [get(f'events/s{n}') for n in range(3)]; pruef('Ganze Serie abgesagt', all(x['rsvp'].get('dudi') == 'no' and x['rsvpSeries']['dudi'] is True for x in e))
# Finanzen
auf('saldo'); time.sleep(3); shot('14-saldo'); pruef('Saldo stimmt', sieht('26,95') and sieht('Dudi schuldet Logimann'), [t for t, _ in texte()])
auf('ausgabe'); shot('15-wo'); tap('REWE'); shot('16-tasten')
for z in '2347': tap(z)
shot('17-betrag'); tap('✓'); shot('18-eingetragen')
b = [x for x in alle('fin_entries') if x.get('createdBy') == DUDI]; print(b)
pruef('Ausgabe gespeichert', len(b) == 1 and b[0]['cents'] == 2347 and b[0]['payer'] == 'dudi' and b[0]['categoryId'] == 'supermarkt' and b[0]['type'] == 'expense' and b[0]['planned'] is False and b[0]['title'] == 'REWE')
buch('f10', 'expense', 0, 'Von Logi', 1000, 'logi', createdAt=int(time.time() * 1000)); auf('saldo'); time.sleep(3)
pruef('Saldo mit neuen Buchungen', sieht('20,21') or sieht('20,22'), [t for t, _ in texte()])
buch('f1', 'expense', -20, 'Lidl', 4520, 'logi'); auf('saldo'); time.sleep(3); pruef('Saldo nach geändertem Zahler', sieht('65,41') or sieht('65,42'), [t for t, _ in texte()]); shot('19-saldo-neu')
# Mitteilung bei neuer Einladung
termin('party', 'Party bei Anna', 5); adb('shell', 'run-as', ID, 'sed', '-i', "'/evAt/d'", 'shared_prefs/wc.xml'); adb('shell', 'am', 'force-stop', ID); auf(''); adb('shell', 'cmd', 'jobscheduler', 'run', '-f', ID, '1'); time.sleep(12)
n = adb('shell', 'dumpsys', 'notification', '--noredact'); pruef('Mitteilung zur Einladung', 'Party bei Anna' in n)
# Kacheln
for c, name in (('ShopTile', '20-kachel-einkauf'), ('EventTile', '21-kachel-termin'), ('MoneyTile', '22-kachel-saldo')):
    r = adb('shell', 'am', 'broadcast', '-a', 'com.google.android.wearable.app.DEBUG_SURFACE', '--es', 'operation', 'add-tile', '--ecn', 'component', f'{ID}/de.dennis.wombicoon.{c}'); print(r); time.sleep(6)
    i = r.split('Index=[')[1].split(']')[0] if 'Index=[' in r else '0'
    adb('shell', 'am', 'broadcast', '-a', 'com.google.android.wearable.app.DEBUG_SYSUI', '--es', 'operation', 'show-tile', '--ei', 'index', i); time.sleep(12); shot(name); adb('shell', 'input', 'keyevent', 'KEYCODE_HOME'); time.sleep(2)
# Ohne Netz abhaken, danach nachholen
adb('shell', 'cmd', 'connectivity', 'airplane-mode', 'enable'); time.sleep(5); auf('einkauf'); tap('Budni'); tap('Äpfel'); shot('23-ohne-netz'); pruef('Ohne Netz noch nicht übertragen', get('items/i2')['done'] is False)
adb('shell', 'cmd', 'connectivity', 'airplane-mode', 'disable'); time.sleep(40); pruef('Nach dem Funkloch übertragen', get('items/i2')['done'] is True)
# Kleine Uhr (41 mm)
adb('shell', 'wm', 'density', str(round(W * 160 / 204))); time.sleep(25); auf(''); auf('ausgabe'); tap('REWE'); shot('24-klein-tasten'); auf('einkauf'); tap('Budni'); shot('25-klein-liste'); auf(''); shot('26-klein-start'); adb('shell', 'wm', 'density', 'reset')
# Fremdes Konto und Abmelden
auf(''); tap('Abmelden', 14); tap('Abmelden'); time.sleep(4); pruef('Abgemeldet', sieht('Melde dich'), [t for t, _ in texte()])
# Anmeldung vom Mac: Zugangsdaten als Datei, Sonderzeichen bleiben erhalten
def lege(mail, pw): subprocess.run(['adb', 'shell', f"run-as {ID} sh -c 'umask 077; mkdir -p files; cat > files/anmeldung.neu && mv files/anmeldung.neu files/anmeldung'"], input=f'{mail}\n{pw}\n', text=True, timeout=60)
angemeldet = lambda: '1' in adb('shell', f"run-as {ID} sh -c 'grep -qs FIREBASE_USER shared_prefs/*.xml && echo 1'")
pruef('Skript erkennt: nicht angemeldet', not angemeldet())
PW = 'x$Y "z\'ä\\ %&!#*7'
http('POST', f'http://127.0.0.1:9099/identitytoolkit.googleapis.com/v1/projects/{P}/accounts:update', dict(localId=DUDI, password=PW))
lege('dudi@example.com', 'falsch'); time.sleep(12); pruef('Falsche Anmeldung vom Mac', sieht('stimmt nicht'), [t for t, _ in texte()])
lege('dudi@example.com', PW); time.sleep(14); pruef('Anmeldung vom Mac', sieht('Einkauf'), [t for t, _ in texte()])
pruef('Skript erkennt: angemeldet', angemeldet()); pruef('Datei ist gelöscht', 'anmeldung' not in adb('shell', 'run-as', ID, 'ls', 'files'))
log = adb('logcat', '-d', '-t', '12000'); open('bilder/log.txt', 'w').write(log)
crash = [l for l in log.splitlines() if 'FATAL' in l or 'PERMISSION_DENIED' in l]; pruef('Keine Abstürze oder abgelehnten Zugriffe', not crash, crash[:3])
print('\nERGEBNIS:', 'alles in Ordnung' if not fehler else f'{len(fehler)} Fehler: {fehler}')
raise SystemExit(1 if fehler else 0)
