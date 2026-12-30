# Kachel antippen, App wegwischen: die Kachel muss danach wieder zu sehen sein
import json, os, subprocess, time, urllib.request
P, ID, DUDI = 'ld-home-84c61', 'de.dennis.wombicoon.uhr', 'In3JXPoEyMPJz2BmUdZBNLJOqHK2'
os.makedirs('bilder', exist_ok=True); fehler = 0
def adb(*a, inp=None): r = subprocess.run(['adb', *a], input=inp, capture_output=True, text=True, timeout=120); return (r.stdout + r.stderr).strip()
def shot(n):
    d = subprocess.run(['adb', 'exec-out', 'screencap', '-p'], capture_output=True, timeout=60).stdout; open(f'bilder/{n}.png', 'wb').write(d); return len(d)
def top(): return next((l.split(' u0 ')[1].split(' t')[0] for l in adb('shell', 'dumpsys', 'activity', 'activities').splitlines() if 'topResumedActivity' in l), '?')
def voll(n, d):
    global fehler
    ok = d > 5000; fehler += not ok; print('KACHEL', 'OK' if ok else 'SCHWARZ', n, d)
q = urllib.request.Request(f'http://127.0.0.1:9099/identitytoolkit.googleapis.com/v1/projects/{P}/accounts', method='POST', data=json.dumps(dict(localId=DUDI, email='dudi@example.com', password='testwort')).encode(), headers={'Authorization': 'Bearer owner', 'Content-Type': 'application/json'}); urllib.request.urlopen(q, timeout=30).read()
adb('shell', 'svc', 'power', 'stayon', 'true'); adb('shell', 'dumpsys', 'battery', 'set', 'level', '78'); adb('shell', 'dumpsys', 'battery', 'unplug'); adb('shell', 'pm', 'grant', ID, 'android.permission.POST_NOTIFICATIONS')
adb('shell', 'am', 'start', '-n', f'{ID}/de.dennis.wombicoon.MainActivity'); time.sleep(10)
adb('shell', f"run-as {ID} sh -c 'mkdir -p files; cat > files/anmeldung'", inp='dudi@example.com\ntestwort\n'); time.sleep(15); shot('angemeldet')
wisch = lambda: adb('shell', 'input', 'swipe', '20', '227', '430', '227', '200')
adb('shell', 'input', 'keyevent', 'KEYCODE_HOME'); time.sleep(3)
for c in ('ShopTile', 'MoneyTile', 'EventTile'):
    r = adb('shell', 'am', 'broadcast', '-a', 'com.google.android.wearable.app.DEBUG_SURFACE', '--es', 'operation', 'add-tile', '--ecn', 'component', f'{ID}/de.dennis.wombicoon.{c}'); time.sleep(8)
    adb('shell', 'am', 'broadcast', '-a', 'com.google.android.wearable.app.DEBUG_SYSUI', '--es', 'operation', 'show-tile', '--ei', 'index', r.split('Index=[')[1].split(']')[0]); time.sleep(10); voll(f'{c}-frisch', shot(f'{c}-0'))
    for n in range(2):
        adb('shell', 'input', 'tap', '227', '110'); time.sleep(7); shot(f'{c}-{n}-app'); print('OBEN', top())
        ok = 'wombicoon' in top(); w = 0
        while 'wombicoon' in top() and w < 4: wisch(); time.sleep(4); w += 1
        print('GEWISCHT', w, top()); time.sleep(5); voll(f'{c}-{n}-gewischt', shot(f'{c}-{n}-danach') if ok and 'ysui' in top() else 0)
print('KACHEL FEHLER', fehler); raise SystemExit(1 if fehler else 0)
