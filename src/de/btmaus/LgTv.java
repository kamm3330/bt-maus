package de.btmaus;

import android.util.Log;
import java.io.IOException;
import java.net.ConnectException;
import org.json.JSONArray;
import org.json.JSONObject;

/** LG-Fernseher mit webOS (SSAP über wss Port 3001, ältere ws Port 3000). */
final class LgTv extends NetTv {
    private volatile Ws pointer;
    private volatile boolean typing;       // am Fernseher ist ein Eingabefeld offen
    private int next = 1;

    LgTv(Host h, Store.Dev d) { super(h, d); }

    private Ws open(String path) throws IOException {
        try { return new Ws(dev.ip, 3001, true, path, dev.pin); }
        catch (ConnectException e) {
            // Ältere Geräte kennen nur den unverschlüsselten Anschluss; nie darauf zurückfallen, wenn es schon verschlüsselt ging
            if (!dev.pin.isEmpty()) throw e;
            return new Ws(dev.ip, 3000, false, path, null);
        }
    }

    @Override void session() throws Exception {
        Ws w = main = open("/");
        if (closed) return;
        JSONObject reg = new JSONObject().put("forcePairing", false).put("pairingType", "PROMPT")
                .put("manifest", new JSONObject().put("manifestVersion", 1).put("appVersion", "1.0").put("permissions", new JSONArray()
                        .put("LAUNCH").put("CONTROL_AUDIO").put("CONTROL_POWER").put("CONTROL_DISPLAY").put("CONTROL_INPUT_JOYSTICK")
                        .put("CONTROL_INPUT_MEDIA_PLAYBACK").put("CONTROL_INPUT_TV").put("CONTROL_INPUT_TEXT")
                        .put("CONTROL_MOUSE_AND_KEYBOARD").put("READ_INSTALLED_APPS")));
        if (!dev.key.isEmpty()) reg.put("client-key", dev.key);
        w.send(new JSONObject().put("type", "register").put("id", "reg").put("payload", reg).toString());
        out.postDelayed(new Runnable() {
            @Override public void run() {
                if (closed || main != w) return;
                try { w.ping(); Ws p = pointer; if (p != null) p.ping(); } catch (IOException e) { w.close(); return; }
                out.postDelayed(this, 15000);
            }
        }, 15000);
        String m;
        while ((m = w.read()) != null) {
            JSONObject o = new JSONObject(m), p = o.optJSONObject("payload");
            String type = o.optString("type"), id = o.optString("id");
            if (p == null) p = new JSONObject();
            if (id.equals("reg")) {
                if (type.equals("error")) {
                    if (!dev.key.isEmpty()) { dev.key = ""; throw new IOException("Schlüssel ungültig, neu fragen"); }
                    throw new Refused("Der Fernseher hat abgelehnt. Bitte nochmal verbinden und am Fernseher zustimmen.");
                }
                if (type.equals("registered")) {
                    String k = p.optString("client-key");
                    paired(k, w.pin);
                    w.send(req("ptr", "com.webos.service.networkinput/getPointerInputSocket", null));
                } else hint("Bitte jetzt am Fernseher die Abfrage bestätigen.");
            } else if (id.equals("ptr")) {
                String path = p.optString("socketPath");
                int i = path.indexOf("://"), j = i < 0 ? -1 : path.indexOf('/', i + 3);
                if (j < 0) throw new Refused("Der Fernseher erlaubt keine Zeigersteuerung (" + o.optString("error") + ").");
                // nur den Pfad übernehmen, der Rechner bleibt immer der gewählte Fernseher
                Ws q = pointer = open(path.substring(j));
                new Thread(() -> { try { while (q.read() != null) { } } catch (IOException e) { /* Ende */ } if (main == w) w.close(); }, "lgtv-zeiger").start();
                w.send(new JSONObject().put("type", "subscribe").put("id", "ime").put("uri", "ssap://com.webos.service.ime/registerRemoteKeyboard").toString());
                ready();
            } else if (id.equals("ime")) {
                JSONObject f = p.optJSONObject("currentWidget");
                if (f != null) typing = f.optBoolean("focus");
                else if (p.has("focusChanged")) typing = p.optBoolean("focusChanged");
            } else if (type.equals("error")) Log.i(Link.TAG, "LG lehnt ab: " + id + " " + o.optString("error"));
        }
    }

    @Override void drop() {
        Ws b = pointer;
        pointer = null;
        typing = false;
        super.drop();
        if (b != null) b.close();
    }

    // ---------- Befehle ----------

    private static String req(String id, String uri, JSONObject payload) {
        try {
            JSONObject o = new JSONObject().put("type", "request").put("id", id).put("uri", "ssap://" + uri);
            if (payload != null) o.put("payload", payload);
            return o.toString();
        } catch (org.json.JSONException e) { throw new IllegalStateException(e); }
    }

    private void ask(String uri, Object... kv) {
        JSONObject p = new JSONObject();
        try { for (int i = 0; i < kv.length; i += 2) p.put((String) kv[i], kv[i + 1]); } catch (org.json.JSONException e) { return; }
        String m = req("r" + next++, uri, p);
        out.post(() -> write(main, m));
    }

    private void button(String name) { out.post(() -> write(pointer, "type:button\nname:" + name + "\n\n")); }

    @Override void move(int buttons, int dx, int dy) {
        write(pointer, "type:move\ndx:" + dx + "\ndy:" + dy + "\ndown:" + (buttons & Hid.LEFT) + "\n\n");
    }

    @Override void click(int button, boolean dragged) {
        if ((button & Hid.LEFT) == 0) host.toast("Der LG kennt über WLAN keine rechte Maustaste");
        else write(pointer, dragged ? "type:move\ndx:0\ndy:0\ndown:0\n\n" : "type:click\n\n");
    }

    @Override void scroll(int x, int y) { write(pointer, "type:scroll\ndx:" + x * 10 + "\ndy:" + y * 10 + "\n\n"); }

    /** Zeichen tippen; Ziffern schalten ohne Eingabefeld das Programm um. */
    @Override void type(char c) {
        if (!typing && c >= '0' && c <= '9') button(String.valueOf(c));
        else ask("com.webos.service.ime/insertText", "text", String.valueOf(c), "replace", 0);
    }

    /** Sondertaste; false = kennt der Fernseher nicht. */
    @Override boolean code(int usage) {
        switch (usage) {
            case 0x28: if (typing) ask("com.webos.service.ime/sendEnterKey"); else button("ENTER"); return true;
            case 0x2A: ask("com.webos.service.ime/deleteCharacters", "count", 1); return true;
            case 0x2C: type(' '); return true;
            case 0x29: button("EXIT"); return true;
            case 0x4F: button("RIGHT"); return true;
            case 0x50: button("LEFT"); return true;
            case 0x51: button("DOWN"); return true;
            case 0x52: button("UP"); return true;
            case 0x4B: out.post(() -> scroll(0, 10)); return true;
            case 0x4E: out.post(() -> scroll(0, -10)); return true;
        }
        return false;
    }

    @Override boolean media(int usage) {
        switch (usage) {
            case 0x30: ask("system/turnOff"); return true;
            case 0x223: button("HOME"); return true;
            case 0x224: button("BACK"); return true;
            case 0x40: button("MENU"); return true;
            case 0xE9: button("VOLUMEUP"); return true;
            case 0xEA: button("VOLUMEDOWN"); return true;
            case 0xE2: button("MUTE"); return true;
            case 0x9C: button("CHANNELUP"); return true;
            case 0x9D: button("CHANNELDOWN"); return true;
            case 0xCD: button(playing ? "PAUSE" : "PLAY"); playing = !playing; return true;
            case 0xB3: button("FASTFORWARD"); return true;
            case 0xB4: button("REWIND"); return true;
        }
        return false;
    }
}
