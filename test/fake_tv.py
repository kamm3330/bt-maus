#!/usr/bin/env python3
"""Nachgebildeter LG- (3001) und Samsung-Fernseher (8002), nur auf 127.0.0.1. Aufruf: fake_tv.py CERT.pem SEKUNDEN"""
import base64, hashlib, json, socket, ssl, struct, sys, threading, time
ctx = ssl.SSLContext(ssl.PROTOCOL_TLS_SERVER); ctx.load_cert_chain(sys.argv[1])
def rd(s, n):
    b = b''
    while len(b) < n:
        c = s.recv(n - len(b))
        if not c: raise EOFError
        b += c
    return b
def tx(s, o): d = json.dumps(o).encode(); s.sendall(b'\x81' + (bytes([len(d)]) if len(d) < 126 else b'\x7e' + struct.pack('>H', len(d))) + d)
haupt = []
def serve(c, sam):
    n = 'SAM' if sam else 'LG '
    try:
        s = ctx.wrap_socket(c, server_side=True); h = b''
        while b'\r\n\r\n' not in h: h += rd(s, 1)
        path = h.split()[1].decode(); key = [l.split(b': ')[1] for l in h.split(b'\r\n') if l.lower().startswith(b'sec-websocket-key')][0]
        s.sendall(b'HTTP/1.1 101 OK\r\nUpgrade: websocket\r\nConnection: Upgrade\r\nSec-WebSocket-Accept: ' + base64.b64encode(hashlib.sha1(key + b'258EAFA5-E914-47DA-95CA-C5AB0DC85B11').digest()) + b'\r\n\r\n')
        print(n, 'VERBUNDEN', path, flush=True)
        if sam:
            if 'token=4711' not in path: time.sleep(1)
            tx(s, dict(event='ms.channel.connect', data=dict(id='x', token='4711') if 'token' not in path else dict(id='x')))
        elif path == '/': haupt.append(s)
        while True:
            a, l = rd(s, 2); l &= 127
            if l == 126: l = struct.unpack('>H', rd(s, 2))[0]
            m = rd(s, 4); d = bytes(x ^ m[i & 3] for i, x in enumerate(rd(s, l)))
            if a & 15 == 9: s.sendall(b'\x8a\x00'); continue
            if a & 15 != 1: continue
            t = d.decode()
            if sam:
                p = json.loads(t)['params']
                if 'TypeOfRemote' not in p: print(n, p, flush=True); continue
                if p['TypeOfRemote'] == 'SendInputString': p['Cmd'] = 'TEXT=' + base64.b64decode(p['Cmd']).decode()
                print(n, *[v for v in p.values()], flush=True)
                if p.get('DataOfCmd') == 'KEY_HOME': tx(s, dict(event='ms.remote.imeStart', data='default'))
                continue
            if path != '/':
                print(n, 'P', t.replace('\n', '|'), flush=True)
                if 'HOME' in t: tx(haupt[-1], dict(type='response', id='ime', payload=dict(currentWidget=dict(focus=True))))
                continue
            o = json.loads(t); p = o.get('payload') or {}
            print(n, o.get('uri', o['type']), {k: v for k, v in p.items() if k != 'manifest'}, flush=True)
            if o['type'] == 'register':
                if p.get('client-key') != 'probe':
                    tx(s, dict(type='response', id=o['id'], payload=dict(pairingType='PROMPT', returnValue=True))); time.sleep(1)
                tx(s, dict(type='registered', id=o['id'], payload={'client-key': 'probe'}))
            elif 'getPointer' in o['uri']: tx(s, dict(type='response', id=o['id'], payload=dict(socketPath='wss://192.0.2.1:3001/resources/abc/netinput.pointer.sock')))
            else: tx(s, dict(type='response', id=o['id'], payload=dict(returnValue=True)))
    except Exception as e: print(n, 'ENDE', type(e).__name__, flush=True)
def lauf(port, sam):
    L = socket.create_server(('127.0.0.1', port))
    while True: threading.Thread(target=serve, args=(L.accept()[0], sam), daemon=True).start()
for x in ((3001, 0), (8002, 1)): threading.Thread(target=lauf, args=x, daemon=True).start()
time.sleep(float(sys.argv[2]))
