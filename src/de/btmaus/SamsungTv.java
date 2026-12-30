package de.btmaus;

import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import org.json.JSONObject;

/** Samsung-Fernseher und Smart Monitore mit Tizen: Fernsteuerung über wss Port 8002. */
final class SamsungTv extends NetTv {
    private volatile boolean typing;
    private String text = "";       // Inhalt des offenen Eingabefelds, der Fernseher will immer den ganzen Text
    private boolean announced;      // manche Geräte nehmen Text erst nach einer Ankündigung an
    private int wheel;

    SamsungTv(Host h, Store.Dev d) { super(h, d); }

    private static String b64(String s) { return Base64.getEncoder().encodeToString(s.getBytes(StandardCharsets.UTF_8)); }

    @Override void session() throws Exception {
        boolean first = dev.key.isEmpty();
        String path = "/api/v2/channels/samsung.remote.control?name=" + URLEncoder.encode(b64("BT-Maus"), "UTF-8")
                + (first ? "" : "&token=" + URLEncoder.encode(dev.key, "UTF-8"));
        Ws w = main = new Ws(dev.ip, 8002, true, path, dev.pin);
        if (closed) return;
        w.lazyTimeout();             // während der Abfrage am Fernseher kommt lange nichts
        if (first) hint("Bitte jetzt am Fernseher die Abfrage bestätigen („Zulassen“).");
        out.postDelayed(new Runnable() {
            @Override public void run() {
                if (closed || main != w) return;
                try { w.ping(); } catch (IOException e) { w.close(); return; }
                out.postDelayed(this, 15000);
            }
        }, 15000);
        String m;
        while ((m = w.read()) != null) {
            JSONObject o = new JSONObject(m), d = o.optJSONObject("data");
            switch (o.optString("event")) {
                case "ms.channel.connect":
                    String t = d == null ? "" : d.optString("token");
                    paired(t.isEmpty() ? dev.key : t, w.pin);
                    ready();
                    break;
                case "ms.channel.unauthorized":
                    if (!first) { dev.key = ""; throw new IOException("Freigabe erloschen, neu fragen"); }
                    throw new Refused("Der Samsung hat abgelehnt. Am Gerät unter Einstellungen → Allgemein → Externe Geräte → Geräteverbindungs-Manager "
                            + "→ Geräteliste „BT-Maus“ zulassen und nochmal verbinden.");
                case "ms.channel.timeOut":
                    throw new Refused("Die Abfrage am Samsung wurde nicht bestätigt. Bitte nochmal verbinden.");
                case "ms.remote.imeStart":
                    out.post(() -> { text = ""; announced = false; });
                    typing = true;
                    break;
                case "ms.remote.imeUpdate":
                    String u = o.optString("data");
                    out.post(() -> { try { text = new String(Base64.getDecoder().decode(u), StandardCharsets.UTF_8); } catch (IllegalArgumentException e) { /* egal */ } });
                    typing = true;
                    break;
                case "ms.remote.imeEnd":
                    typing = false;
                    break;
            }
        }
    }

    @Override void drop() { typing = false; super.drop(); }

    /** Nur im Sende-Faden rufen, damit die Reihenfolge stimmt. */
    private void control(Object... kv) {
        try {
            JSONObject p = new JSONObject();
            for (int i = 0; i < kv.length; i += 2) p.put((String) kv[i], kv[i + 1]);
            String m = new JSONObject().put("method", "ms.remote.control").put("params", p).toString();
            write(main, m);
        } catch (org.json.JSONException e) { throw new IllegalStateException(e); }
    }

    private void key(String k) { out.post(() -> control("Cmd", "Click", "DataOfCmd", "KEY_" + k, "Option", "false", "TypeOfRemote", "SendRemoteKey")); }

    @Override void move(int buttons, int dx, int dy) {
        control("Cmd", "Move", "Position", pos(dx, dy), "TypeOfRemote", "ProcessMouseDevice");
    }

    private static JSONObject pos(int x, int y) {
        try { return new JSONObject().put("x", x).put("y", y).put("Time", "0"); }
        catch (org.json.JSONException e) { throw new IllegalStateException(e); }
    }

    @Override void click(int button, boolean dragged) {
        if (!dragged) control("Cmd", button == Hid.RIGHT ? "RightClick" : "LeftClick", "TypeOfRemote", "ProcessMouseDevice");
    }

    /** Ein Rad gibt es nicht, deshalb Pfeiltasten – nur jede zweite Raste, sonst rast die Auswahl. */
    @Override void scroll(int x, int y) {
        wheel += Math.abs(y) >= Math.abs(x) ? y : x;
        if (Math.abs(wheel) < 2) return;
        key(Math.abs(y) >= Math.abs(x) ? wheel > 0 ? "UP" : "DOWN" : wheel > 0 ? "RIGHT" : "LEFT");
        wheel = 0;
    }

    @Override void type(char c) {
        if (!typing) {
            if (c >= '0' && c <= '9') key(String.valueOf(c));
            else host.toast("Am Samsung ist kein Eingabefeld offen");
            return;
        }
        out.post(() -> { text += c; sendText(); });
    }

    private void sendText() {
        if (!announced) write(main, "{\"method\":\"ms.channel.emit\",\"params\":{\"event\":\"custom.remote.textReceived\",\"to\":\"broadcast\"}}");
        announced = true;
        control("Cmd", b64(text), "DataOfCmd", "base64", "TypeOfRemote", "SendInputString");
    }

    @Override boolean code(int usage) {
        switch (usage) {
            case 0x28: if (typing) out.post(() -> control("TypeOfRemote", "SendInputEnd")); else key("ENTER"); return true;
            case 0x2A:
                if (typing) out.post(() -> { if (!text.isEmpty()) text = text.substring(0, text.length() - 1); sendText(); });
                return true;
            case 0x2C: if (typing) type(' '); else key("ENTER"); return true;
            case 0x29: key("EXIT"); return true;
            case 0x4F: key("RIGHT"); return true;
            case 0x50: key("LEFT"); return true;
            case 0x51: key("DOWN"); return true;
            case 0x52: key("UP"); return true;
            case 0x4B: key("CHUP"); return true;
            case 0x4E: key("CHDOWN"); return true;
        }
        return false;
    }

    @Override boolean media(int usage) {
        switch (usage) {
            case 0x30: key("POWER"); return true;
            case 0x223: key("HOME"); return true;
            case 0x224: key("RETURN"); return true;
            case 0x40: key("MENU"); return true;
            case 0xE9: key("VOLUP"); return true;
            case 0xEA: key("VOLDOWN"); return true;
            case 0xE2: key("MUTE"); return true;
            case 0x9C: key("CHUP"); return true;
            case 0x9D: key("CHDOWN"); return true;
            case 0xCD: key(playing ? "PAUSE" : "PLAY"); playing = !playing; return true;
            case 0xB3: key("FF"); return true;
            case 0xB4: key("REWIND"); return true;
        }
        return false;
    }
}
