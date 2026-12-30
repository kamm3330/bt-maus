package de.btmaus;

import android.content.Context;
import android.content.SharedPreferences;
import java.util.ArrayList;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;

/** Gespeicherte Geräte und Einstellungen. */
final class Store {
    static final class Dev {
        String addr, name;
        boolean german = true;
        long used;
        String ip = "", key = "", pin = "";      // nur Fernseher über WLAN: Adresse, Schlüssel vom Fernseher, Zertifikat
        String kind = NetTv.LG;
        boolean net() { return !ip.isEmpty(); }
    }

    final SharedPreferences p;
    final List<Dev> devs = new ArrayList<>();

    Store(Context c) {
        p = c.getSharedPreferences("btmaus", Context.MODE_PRIVATE);
        try {
            JSONArray a = new JSONArray(p.getString("devs", "[]"));
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                Dev d = new Dev();
                d.addr = o.getString("addr");
                d.name = o.getString("name");
                d.german = o.optBoolean("german", true);
                d.used = o.optLong("used");
                d.ip = o.optString("ip");
                d.kind = o.optString("kind", NetTv.LG);
                d.key = o.optString("key");
                d.pin = o.optString("pin");
                devs.add(d);
            }
        } catch (Exception e) { /* unlesbar: leer anfangen */ }
    }

    Dev find(String addr) {
        for (Dev d : devs) if (d.addr.equals(addr)) return d;
        return null;
    }

    /** Nach erfolgreicher Verbindung: merken und nach oben sortieren. */
    Dev touch(String addr, String name) {
        Dev d = find(addr);
        if (d == null) {
            d = new Dev();
            d.addr = addr;
            d.name = name == null || name.isEmpty() ? addr : name;
            devs.add(d);
        }
        d.used = System.currentTimeMillis();
        save();
        return d;
    }

    void add(Dev d) {
        if (!devs.contains(d)) devs.add(d);
        d.used = System.currentTimeMillis();
        save();
    }

    void save() {
        devs.sort((a, b) -> Long.compare(b.used, a.used));
        JSONArray a = new JSONArray();
        try {
            for (Dev d : devs) {
                JSONObject o = new JSONObject().put("addr", d.addr).put("name", d.name).put("german", d.german).put("used", d.used);
                if (d.net()) o.put("ip", d.ip).put("kind", d.kind).put("key", d.key).put("pin", d.pin);
                a.put(o);
            }
        } catch (Exception e) { return; }
        p.edit().putString("devs", a.toString()).apply();
    }

    int design() { return p.getInt("design", 0); }           // 0 System, 1 hell, 2 dunkel
    int speed() { return p.getInt("speed", 5); }             // 1..10
    boolean tap() { return p.getBoolean("tap", true); }
    boolean natural() { return p.getBoolean("natural", true); }
    boolean haptic() { return p.getBoolean("haptic", true); }
}
