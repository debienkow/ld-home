# Prüft einmal, ob die echte App den Anmeldedienst erreicht: ein erfundenes Konto muss als falsch abgelehnt werden
import re, subprocess, time
adb = lambda *a: subprocess.run(['adb', *a], capture_output=True, text=True, timeout=90).stdout
W, H = [int(x) for x in adb('shell', 'wm', 'size').split()[-1].split('x')]
def texte(): adb('shell', 'uiautomator', 'dump', '/sdcard/ui.xml'); return re.findall(r'text="([^"]+)"[^>]*?bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', adb('shell', 'cat', '/sdcard/ui.xml'))
def tap(x, y): adb('shell', 'input', 'tap', str(int(x)), str(int(y))); time.sleep(.7)
adb('shell', 'svc', 'power', 'stayon', 'true')
adb('shell', 'am', 'start', '-n', 'de.dennis.wombicoon.uhr/de.dennis.wombicoon.MainActivity', '--es', 'mail', 'niemand@example.com'); time.sleep(15)
b = next(t for t in texte() if t[0] == 'Passwort'); tap((int(b[1]) + int(b[3])) / 2, (int(b[2]) + int(b[4])) / 2); time.sleep(4)
for x, y in ((180, 268), (44, 268), (409, 268), (90, 268), (131, 336), (227, 336), (90, 268)): tap(x * W / 454, y * H / 454)
tap(W * .828, H * .29); time.sleep(12); print([t[0] for t in texte()])
print([l[-200:] for l in adb('logcat', '-d').splitlines() if 'FirebaseAuth' in l or 'E Auth' in l][-5:])
