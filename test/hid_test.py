#!/usr/bin/env python3
"""Rechnet die HID-Beschreibung der App nach und prüft die Zeichentabellen gegen die XKB-Layouts (falls vorhanden)."""
import os, re, subprocess, sys, tempfile
here = os.path.dirname(os.path.abspath(__file__)); out = tempfile.mkdtemp()
subprocess.check_call(['javac', '-encoding', 'UTF-8', '-d', out, here + '/Dump.java'] + [here + '/../src/de/btmaus/' + f for f in ('Hid.java', 'Layout.java')])
lines = subprocess.check_output(['java', '-cp', out, 'de.btmaus.Dump'], text=True).splitlines()
d = bytes.fromhex(lines[0][2:])
g, loc, rep, i, depth = {}, [], {}, 0, 0
while i < len(d):
    b = d[i]; n = (0, 1, 2, 4)[b & 3]; raw = d[i + 1:i + 1 + n]; i += 1 + n
    u = int.from_bytes(raw, 'little'); s = int.from_bytes(raw, 'little', signed=True); t = b & 0xFC
    if t in (0x04, 0x14, 0x24, 0x74, 0x84, 0x94): g[t] = s if t in (0x14, 0x24) else u
    elif t in (0x08, 0x18, 0x28): loc.append((t, u))
    elif t in (0x80, 0x90):
        rep.setdefault((g[0x84], t), []).append(dict(page=g[4], lo=g.get(0x14), hi=g.get(0x24), bits=g[0x74], n=g[0x94], use=loc, flags=u)); loc = []
    elif t == 0xA0: depth += 1; loc = []
    elif t == 0xC0: depth -= 1; loc = []
    else: sys.exit('unbekanntes Element %02x' % b)
bad = 0
def ok(what, c):
    global bad
    bad += not c; print('ok    ' if c else 'FEHLER', what)
size = {k: sum(f['bits'] * f['n'] for f in v) for k, v in rep.items()}
ok('Klammern der Beschreibung', depth == 0 and i == len(d))
ok('Größen 8/5/2 Byte, LED 1 Byte', size == {(1, 0x80): 64, (1, 0x90): 8, (2, 0x80): 40, (3, 0x80): 16})
ok('Maus X/Y/Rad relativ -127..127', [(f['lo'], f['hi'], f['flags']) for f in rep[(2, 0x80)][2:]] == [(-127, 127, 6)] * 2)
ok('Medien 0..0x3FF', (rep[(3, 0x80)][0]['lo'], rep[(3, 0x80)][0]['hi']) == (0, 0x3FF))
# Tastencode -> XKB-Taste
X = {0x2D: 'AE11', 0x2E: 'AE12', 0x2F: 'AD11', 0x30: 'AD12', 0x31: 'BKSL', 0x33: 'AC10', 0x34: 'AC11', 0x35: 'TLDE', 0x36: 'AB08', 0x37: 'AB09', 0x38: 'AB10', 0x64: 'LSGT', 0x2C: 'SPCE'}
for k in range(10): X[0x1E + k] = 'AE%02d' % (k + 1)
for row, s in (('AD', 'qwertyuiop'), ('AC', 'asdfghjkl'), ('AB', 'zxcvbnm')):
    for k, c in enumerate(s): X[4 + ord(c) - 97] = '%s%02d' % (row, k + 1)
def usage(la, c):
    for l in lines[1:]:
        _, a, b, f = l.split()
        if int(a) == ord(c) and b == la: return int(f)
for la in ('de', 'us'):
    print(la, 'ohne Taste:', ''.join(chr(int(l.split()[1])) for l in lines[1:] if l.split()[2] == la and l.split()[3] == '0') or 'nichts')
ok('de vollständig', all(l.split()[3] != '0' for l in lines[1:] if l.split()[2] == 'de'))
r = subprocess.run(['sh', '-c', 'command -v xkbcomp && ls /usr/share/X11/xkb/symbols/de'], capture_output=True)
if r.returncode: print('XKB nicht installiert, Tabellenvergleich ausgelassen')
else:
    names = dict(zip('ß?\\´`üÜ+*~#\'öÖäÄ^°,;.:-_<>|²³{[]}@€µ!"§$%&/()= ', 'ssharp question backslash acute grave udiaeresis Udiaeresis plus asterisk asciitilde numbersign apostrophe odiaeresis Odiaeresis adiaeresis Adiaeresis asciicircum degree comma semicolon period colon minus underscore less greater bar twosuperior threesuperior braceleft bracketleft bracketright braceright at EuroSign mu exclam quotedbl section dollar percent ampersand slash parenleft parenright equal space'.split()))
    for la in ('de', 'us'):
        t = subprocess.run(['xkbcomp', '-I/usr/share/X11/xkb', '-xkb', '-', '-'], input='xkb_keymap { xkb_keycodes { include "evdev+aliases(qwerty)" }; xkb_types { include "complete" }; xkb_compat { include "complete" }; xkb_symbols { include "pc+%s+inet(evdev)" }; };' % la, capture_output=True, text=True).stdout
        sym = {}
        for m in re.finditer(r'key\s+<(\w+)>\s*\{(.*?)\};', t, re.S):
            q = re.search(r'\[([^\]]*)\]', m[2].replace('[Group1]', '').replace('[group1]', ''))
            if q: sym[m[1]] = [x.strip() for x in q[1].split(',')]
        wrong = []
        for l in lines[1:]:
            _, a, b, f = l.split(); f = int(f); c = chr(int(a))
            if b != la or not f: continue
            lv = {0: 0, 2: 1, 64: 2}[f >> 8 & 255]; have = (sym.get(X[f & 255]) or []) + [''] * 4
            if have[lv].replace('dead_', '').replace('circumflex', 'asciicircum') != names.get(c, c): wrong.append((c, X[f & 255], have[lv]))
        ok('%s gegen XKB (%d Tasten gelesen)' % (la, len(sym)), len(sym) > 40 and not wrong); print(wrong or '', end='')
print('FEHLER: %d' % bad if bad else 'alles in Ordnung'); sys.exit(bool(bad))
