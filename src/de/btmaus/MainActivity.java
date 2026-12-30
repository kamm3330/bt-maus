package de.btmaus;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.AlertDialog;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothClass;
import android.bluetooth.BluetoothDevice;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.content.res.ColorStateList;
import android.location.LocationManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.text.InputType;
import android.text.TextUtils;
import android.util.Log;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@SuppressLint("MissingPermission")
public class MainActivity extends Activity implements Link.Listener {
    private static final int START = 0, PAIR = 1, CONTROL = 2;

    private Link link;
    private Store store;
    private Skin c;
    private float dp;
    private int screen = START;
    private FrameLayout root;
    private boolean testMode;

    private PadView pad;
    private KeysView keys;
    private View overlay;
    private TextView title;

    private final Map<String, BluetoothDevice> found = new LinkedHashMap<>();
    private BluetoothDevice pairing;
    private String note;
    private boolean askedPerms, askedBt, searching;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        link = Link.get(this);
        store = link.store;
        dp = getResources().getDisplayMetrics().density;
        root = new FrameLayout(this);
        root.setOnApplyWindowInsetsListener((v, in) -> {
            int l = in.getSystemWindowInsetLeft(), t = in.getSystemWindowInsetTop(), r = in.getSystemWindowInsetRight(), u = in.getSystemWindowInsetBottom();
            if (in.getDisplayCutout() != null) {
                l = Math.max(l, in.getDisplayCutout().getSafeInsetLeft());
                t = Math.max(t, in.getDisplayCutout().getSafeInsetTop());
                r = Math.max(r, in.getDisplayCutout().getSafeInsetRight());
                u = Math.max(u, in.getDisplayCutout().getSafeInsetBottom());
            }
            v.setPadding(l, t, r, u);
            return in.consumeSystemWindowInsets();
        });
        setContentView(root);
        IntentFilter f = new IntentFilter(BluetoothDevice.ACTION_FOUND);
        f.addAction(BluetoothDevice.ACTION_NAME_CHANGED);
        f.addAction(BluetoothDevice.ACTION_BOND_STATE_CHANGED);
        f.addAction(BluetoothAdapter.ACTION_DISCOVERY_STARTED);
        f.addAction(BluetoothAdapter.ACTION_DISCOVERY_FINISHED);
        f.addAction(BluetoothAdapter.ACTION_STATE_CHANGED);
        registerReceiver(radio, f);
        // Bedienfläche ohne Verbindung zeigen: nur zum Prüfen, wenn das Protokoll per adb eingeschaltet ist
        testMode = getIntent().getBooleanExtra("test", false) && Log.isLoggable(Link.TAG, Log.DEBUG);
        screen = testMode || link.target != null || link.tv != null ? CONTROL : START;
        show(screen);
    }

    @Override protected void onStart() {
        super.onStart();
        link.listener = this;
        ready();
        linkChanged();
    }

    @Override protected void onStop() {
        if (pad != null) pad.reset();
        if (keys != null) keys.reset();
        if (link.listener == this) link.listener = null;
        super.onStop();
    }

    @Override protected void onDestroy() {
        unregisterReceiver(radio);
        if (isFinishing()) link.release();
        super.onDestroy();
    }

    @Override public void onConfigurationChanged(Configuration n) {
        super.onConfigurationChanged(n);
        dp = getResources().getDisplayMetrics().density;
        show(screen);
    }

    @Override public void onWindowFocusChanged(boolean on) {
        super.onWindowFocusChanged(on);
        if (on) bars();
        else {
            if (pad != null) pad.reset();
            if (keys != null) keys.reset();
        }
    }

    @Override public void onBackPressed() {
        if (screen == PAIR) { stopSearch(); show(START); }
        else if (screen == CONTROL) {
            if (link.state != Link.CONNECTED) leave();
            else dialog().setTitle("Verbindung trennen?").setPositiveButton("Trennen", (d, w) -> leave())
                    .setNegativeButton("Abbrechen", null).show();
        } else super.onBackPressed();
    }

    private void leave() {
        if (pad != null) pad.reset();
        if (keys != null) keys.reset();
        testMode = false;
        link.disconnect();
        show(START);
    }

    // ---------- Berechtigungen und Bluetooth ----------

    private static String[] perms() {
        return Build.VERSION.SDK_INT >= 31
                ? new String[]{Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_ADVERTISE}
                : new String[0];
    }

    private boolean allowed(String... ps) {
        for (String s : ps) if (checkSelfPermission(s) != PackageManager.PERMISSION_GRANTED) return false;
        return true;
    }

    private boolean ready() {
        if (link.adapter == null) return false;
        if (!allowed(perms())) {
            if (!askedPerms) {
                askedPerms = true;
                List<String> l = new ArrayList<>(java.util.Arrays.asList(perms()));
                if (Build.VERSION.SDK_INT >= 33) l.add(Manifest.permission.POST_NOTIFICATIONS);
                requestPermissions(l.toArray(new String[0]), 1);
            }
            return false;
        }
        if (!link.adapter.isEnabled()) {
            if (!askedBt) {
                askedBt = true;
                startActivityForResult(new Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE), 1);
            }
            return false;
        }
        link.start();
        return true;
    }

    @Override public void onRequestPermissionsResult(int code, String[] p, int[] r) {
        if (code == 1) { ready(); refresh(); }
        if (code == 2 && r.length > 0 && allowed(Manifest.permission.ACCESS_FINE_LOCATION)) search();
        else if (code == 2) { note = "Ohne Standort-Berechtigung kann dieses Android nicht suchen. Weg 1 geht trotzdem."; refresh(); }
    }

    private final BroadcastReceiver radio = new BroadcastReceiver() {
        @Override public void onReceive(Context x, Intent i) {
            BluetoothDevice d = i.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE);
            switch (String.valueOf(i.getAction())) {
                case BluetoothAdapter.ACTION_STATE_CHANGED:
                    int s = i.getIntExtra(BluetoothAdapter.EXTRA_STATE, 0);
                    if (s == BluetoothAdapter.STATE_ON) ready();
                    else if (s == BluetoothAdapter.STATE_TURNING_OFF) link.adapterOff();
                    refresh();
                    break;
                case BluetoothAdapter.ACTION_DISCOVERY_STARTED:
                    if (screen == PAIR) { searching = true; refresh(); }
                    break;
                case BluetoothAdapter.ACTION_DISCOVERY_FINISHED:
                    searching = false;
                    if (screen == PAIR) refresh();
                    break;
                case BluetoothDevice.ACTION_FOUND:
                case BluetoothDevice.ACTION_NAME_CHANGED:
                    if (screen != PAIR || d == null || !searching || !usable(d) || d.getName() == null) break;
                    found.put(d.getAddress(), d);
                    refresh();
                    break;
                case BluetoothDevice.ACTION_BOND_STATE_CHANGED:
                    if (screen != PAIR || d == null) break;
                    int b = i.getIntExtra(BluetoothDevice.EXTRA_BOND_STATE, 0);
                    if (b == BluetoothDevice.BOND_BONDED && d.getType() != BluetoothDevice.DEVICE_TYPE_LE) {
                        note = "Gekoppelt – verbinde …";
                        refresh();
                        // Viele Geräte verbinden sich nach dem Koppeln selbst; sonst übernimmt das Handy
                        root.postDelayed(() -> { if (screen == PAIR && link.connected == null) open(d); }, 2500);
                    } else if (b == BluetoothDevice.BOND_NONE && d.equals(pairing)) {
                        note = "Kopplung abgelehnt oder abgebrochen.";
                        pairing = null;
                        refresh();
                    }
                    break;
            }
        }
    };

    /** Kopfhörer, Uhren und reine Funksparer (LE) können keine Tastatur gebrauchen. */
    private static boolean usable(BluetoothDevice d) {
        if (d.getType() == BluetoothDevice.DEVICE_TYPE_LE) return false;
        BluetoothClass k = d.getBluetoothClass();
        if (k == null) return true;
        int m = k.getMajorDeviceClass(), n = k.getDeviceClass();
        return m != BluetoothClass.Device.Major.PERIPHERAL && m != BluetoothClass.Device.Major.WEARABLE
                && !(m == BluetoothClass.Device.Major.AUDIO_VIDEO && n >= 0x0404 && n <= 0x0420);
    }

    private void search() {
        if (!ready()) return;
        if (Build.VERSION.SDK_INT <= 30) {
            if (!allowed(Manifest.permission.ACCESS_FINE_LOCATION)) {
                requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION}, 2);
                return;
            }
            LocationManager lm = getSystemService(LocationManager.class);
            if (lm != null && !lm.isLocationEnabled()) {
                note = "Zum Suchen muss auf diesem Android der Standort eingeschaltet sein. Weg 1 geht auch ohne.";
                refresh();
                return;
            }
        }
        note = null;
        found.clear();
        if (link.adapter.isDiscovering()) link.adapter.cancelDiscovery();
        searching = link.adapter.startDiscovery();
        if (!searching) note = "Die Suche konnte nicht starten.";
        refresh();
    }

    private void stopSearch() {
        searching = false;
        if (link.adapter != null && allowed(perms()) && link.adapter.isDiscovering()) link.adapter.cancelDiscovery();
    }

    private void visible() {
        if (!ready()) return;
        try {
            startActivityForResult(new Intent(BluetoothAdapter.ACTION_REQUEST_DISCOVERABLE)
                    .putExtra(BluetoothAdapter.EXTRA_DISCOVERABLE_DURATION, 180), 2);
        } catch (RuntimeException e) { note = "Sichtbar machen geht hier nicht: " + e.getMessage(); refresh(); }
    }

    @Override protected void onActivityResult(int code, int result, Intent i) {
        if (code == 1) { ready(); refresh(); }
        if (code == 2) {
            note = result == RESULT_CANCELED ? "Das Handy ist nicht sichtbar."
                    : "3 Minuten sichtbar als „" + link.adapter.getName() + "“. Jetzt am TV oder PC unter Bluetooth ein neues Gerät suchen.";
            refresh();
        }
    }

    private void pick(BluetoothDevice d) {
        stopSearch();
        if (d.getBondState() == BluetoothDevice.BOND_BONDED) { open(d); return; }
        pairing = d;
        note = "Koppeln mit „" + d.getName() + "“ – bitte auf beiden Geräten bestätigen.";
        if (!d.createBond()) note = "Koppeln konnte nicht starten. Bitte nochmal versuchen.";
        refresh();
    }

    private void open(BluetoothDevice d) {
        if (!ready() && !link.registered) { refresh(); return; }
        stopSearch();
        link.connect(d);
        show(CONTROL);
    }

    private void openTv(Store.Dev d) {
        stopSearch();
        link.connect(d);
        show(CONTROL);
    }

    private void searchTv() {
        note = "Suche Fernseher im WLAN …";
        refresh();
        new Thread(() -> {
            Map<String, String> l = NetTv.search();
            runOnUiThread(() -> { if (screen == PAIR && !isFinishing()) { note = null; refresh(); askTv(l); } });
        }).start();
    }

    private void askTv(Map<String, String> tvs) {
        List<String> ips = new ArrayList<>(tvs.keySet()), items = new ArrayList<>();
        for (String ip : ips) items.add(NetTv.brand(tvs.get(ip)) + "  " + ip);
        items.add("LG: IP-Adresse eingeben");
        items.add("Samsung: IP-Adresse eingeben");
        dialog().setTitle(ips.isEmpty() ? "Kein Fernseher gefunden" : "Welcher Fernseher?").setNegativeButton("Abbrechen", null).setItems(items.toArray(new String[0]), (x, w) -> {
            if (w < ips.size()) { newTv(ips.get(w), tvs.get(ips.get(w))); return; }
            String kind = w == ips.size() ? NetTv.LG : NetTv.SAMSUNG;
            EditText e = new EditText(this);
            e.setInputType(InputType.TYPE_CLASS_PHONE);
            e.setHint("192.168.0.85");
            e.setTextColor(c.text);
            e.setHintTextColor(c.dim);
            FrameLayout f = new FrameLayout(this);
            f.setPadding(px(20), px(8), px(20), 0);
            f.addView(e);
            dialog().setTitle("IP-Adresse des Fernsehers").setView(f).setNegativeButton("Abbrechen", null).setPositiveButton("Verbinden", (y, z) -> {
                String ip = e.getText().toString().trim();
                if (android.util.Patterns.IP_ADDRESS.matcher(ip).matches()) newTv(ip, kind);
                else { note = "Das ist keine gültige IP-Adresse."; refresh(); }
            }).show();
        }).show();
    }

    private void newTv(String ip, String kind) {
        Store.Dev d = store.find(kind + ":" + ip);
        if (d == null) {
            d = new Store.Dev();
            d.addr = kind + ":" + ip;
            d.kind = kind;
            d.ip = ip;
            d.name = NetTv.brand(kind);
        }
        openTv(d);
    }

    // ---------- Oberfläche ----------

    @Override public void linkChanged() {
        // Beim Koppeln darf sich das neue Gerät selbst verbinden, dann geht es gleich los
        if (screen == PAIR && link.state == Link.CONNECTED && link.connected != null) {
            stopSearch();
            show(CONTROL);            // zuerst, sonst ruft connect() hier wieder herein
            link.connect(link.connected);
            return;
        }
        if (screen == CONTROL) {
            // über die Benachrichtigung getrennt
            if (link.target == null && link.connected == null && link.tv == null && !testMode) { show(START); return; }
            control();
        } else refresh();
    }

    private void refresh() { if (screen != CONTROL) show(screen); }

    private void show(int s) {
        if (screen != s) note = null;
        if (pad != null) { pad.reset(); keys.reset(); }
        screen = s;
        c = Skin.of(this, store);
        int scroll = root.getChildCount() > 0 && root.getChildAt(0) instanceof ScrollView && Integer.valueOf(s).equals(root.getTag())
                ? root.getChildAt(0).getScrollY() : 0;
        root.setTag(s);
        root.removeAllViews();
        pad = null;
        keys = null;
        overlay = null;
        root.setBackgroundColor(c.back);
        if (s == CONTROL) { buildControl(); control(); }
        else {
            LinearLayout l = new LinearLayout(this);
            l.setOrientation(LinearLayout.VERTICAL);
            int m = px(16);
            l.setPadding(m, m, m, m);
            if (s == START) buildStart(l); else buildPair(l);
            ScrollView v = new ScrollView(this);
            v.setFillViewport(true);
            FrameLayout mid = new FrameLayout(this);
            int w = Math.min(getResources().getDisplayMetrics().widthPixels, px(620));
            mid.addView(l, new FrameLayout.LayoutParams(w, -2, Gravity.CENTER_HORIZONTAL));
            v.addView(mid, new ViewGroup.LayoutParams(-1, -2));
            root.addView(v);
            if (scroll > 0) v.post(() -> v.scrollTo(0, scroll));
        }
        bars();
    }

    private void bars() {
        int f = 0;
        if (screen == CONTROL) {
            f = View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY;
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        } else getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        if (!c.dark) f |= View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
        getWindow().setStatusBarColor(c.back);
        getWindow().setNavigationBarColor(c.back);
        getWindow().getDecorView().setSystemUiVisibility(f);
    }

    private void buildStart(LinearLayout l) {
        LinearLayout head = rowOf();
        head.addView(text("BT-Maus", 26, c.text, true), new LinearLayout.LayoutParams(0, -2, 1));
        head.addView(small("Einstellungen", v -> settings()));
        l.addView(head);
        l.addView(text("Dieses Handy als Tastatur und Maus benutzen", 15, c.dim, false));
        problems(l);

        gap(l, 20);
        l.addView(big("Neues Gerät koppeln", "TV, PC oder Tablet zum ersten Mal verbinden", true, v -> show(PAIR), null));
        gap(l, 24);
        l.addView(text("Gespeicherte Geräte", 17, c.text, true));
        gap(l, 6);
        if (store.devs.isEmpty())
            l.addView(text("Noch keine. Nach dem ersten Koppeln steht das Gerät hier und ist mit einem Tipp wieder verbunden.", 15, c.dim, false));
        for (Store.Dev d : store.devs) {
            boolean on = link.tv != null ? link.tv.dev == d && link.state == Link.CONNECTED : link.connected != null && link.connected.getAddress().equals(d.addr);
            String sub = on ? "Verbunden – antippen zum Öffnen" : "Zuletzt " + android.text.format.DateUtils.getRelativeTimeSpanString(d.used);
            l.addView(big(d.name, sub, false, v -> {
                if (d.net()) openTv(d);
                else if (ready()) open(link.adapter.getRemoteDevice(d.addr)); else { askedBt = askedPerms = false; ready(); }
            }, v -> edit(d)));
            gap(l, 8);
        }
    }

    private void problems(LinearLayout l) {
        String s = null;
        View.OnClickListener fix = null;
        String fixText = null;
        if (link.adapter == null) s = "Dieses Gerät hat kein Bluetooth.";
        else if (!allowed(perms())) {
            s = "Die Berechtigung „Geräte in der Nähe“ fehlt. Ohne sie geht kein Bluetooth.";
            fixText = "Berechtigung geben";
            fix = v -> startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName())));
        } else if (!link.adapter.isEnabled()) {
            s = "Bluetooth ist ausgeschaltet.";
            fixText = "Einschalten";
            fix = v -> { askedBt = false; ready(); };
        } else if (link.unsupported)
            s = "Dieses Android lässt sich nicht als Bluetooth-Tastatur anmelden: Der Hersteller hat das HID-Geräteprofil abgeschaltet, "
                    + "oder eine andere Tastatur-App benutzt es gerade.";
        if (s == null) return;
        gap(l, 14);
        l.addView(text(s, 15, c.warn, true));
        if (fix != null) { gap(l, 8); l.addView(small(fixText, fix), new LinearLayout.LayoutParams(-2, -2)); }
    }

    private void buildPair(LinearLayout l) {
        LinearLayout head = rowOf();
        head.addView(small("‹ Zurück", v -> onBackPressed()));
        TextView t = text("Neues Gerät koppeln", 20, c.text, true);
        t.setPadding(px(12), 0, 0, 0);
        head.addView(t);
        l.addView(head);
        problems(l);
        if (note != null) { gap(l, 14); l.addView(text(note, 15, c.accent, true)); }
        LocationManager lm = getSystemService(LocationManager.class);
        if (note != null && note.startsWith("Zum Suchen") && lm != null && !lm.isLocationEnabled()) {
            gap(l, 8);
            l.addView(small("Standort einschalten", v -> startActivity(new Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS))), new LinearLayout.LayoutParams(-2, -2));
        }

        gap(l, 18);
        l.addView(text("Am TV oder PC die Bluetooth-Einstellungen öffnen („Neues Gerät“ oder „Zubehör koppeln“). Dann Weg 1 oder 2:", 15, c.dim, false));
        gap(l, 14);
        l.addView(big("Weg 1: Vom TV oder PC aus suchen", "Macht dieses Handy 3 Minuten lang sichtbar", true, v -> visible(), null));
        gap(l, 10);
        l.addView(big(searching ? "Suche läuft …" : "Weg 2: Vom Handy aus suchen", "Falls der TV das Handy nicht anzeigt", !searching,
                v -> { if (!searching) search(); }, null));
        gap(l, 10);
        l.addView(big("Fernseher über WLAN", "LG und Samsung, falls Bluetooth nicht geht", true, v -> searchTv(), null));
        gap(l, 10);
        for (BluetoothDevice d : found.values()) {
            if (d.getBondState() == BluetoothDevice.BOND_BONDED) continue;
            l.addView(big(String.valueOf(d.getName()), kind(d) + "antippen zum Koppeln", false, v -> pick(d), null));
            gap(l, 8);
        }
        if (link.adapter == null || !allowed(perms()) || !link.adapter.isEnabled()) return;
        boolean first = true;
        for (BluetoothDevice d : link.adapter.getBondedDevices()) {
            if (!usable(d) || store.find(d.getAddress()) != null) continue;
            if (first) {
                gap(l, 14);
                l.addView(text("Schon mit dem Handy gekoppelt", 17, c.text, true));
                gap(l, 6);
                first = false;
            }
            l.addView(big(String.valueOf(d.getName()), kind(d) + "antippen zum Verbinden", false, v -> pick(d), null));
            gap(l, 8);
        }
    }

    private static String kind(BluetoothDevice d) {
        BluetoothClass k = d.getBluetoothClass();
        switch (k == null ? 0 : k.getMajorDeviceClass()) {
            case BluetoothClass.Device.Major.COMPUTER: return "Computer – ";
            case BluetoothClass.Device.Major.PHONE: return "Handy – ";
            case BluetoothClass.Device.Major.AUDIO_VIDEO: return "TV/Video – ";
            default: return "";
        }
    }

    private void buildControl() {
        boolean wide = getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE;
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.VERTICAL);
        LinearLayout bar = rowOf();
        bar.setPadding(px(4), px(2), px(4), px(2));
        bar.addView(small("‹ Geräte", v -> leave()));
        title = text("", 14, c.text, true);
        title.setGravity(Gravity.CENTER);
        title.setSingleLine();
        title.setPadding(px(6), 0, px(6), 0);
        title.setEllipsize(TextUtils.TruncateAt.END);
        bar.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        bar.addView(small(c.dark ? "Hell" : "Dunkel", v -> { store.p.edit().putInt("design", c.dark ? 1 : 2).apply(); show(screen); }));
        View gapv = new View(this);
        bar.addView(gapv, new LinearLayout.LayoutParams(px(6), 1));
        bar.addView(small("Mehr", v -> settings()));
        if (wide) for (int i = 0; i < bar.getChildCount(); i++)
            if (bar.getChildAt(i).hasOnClickListeners()) bar.getChildAt(i).setPadding(px(12), px(3), px(12), px(3));
        top.addView(bar, new LinearLayout.LayoutParams(-1, px(wide ? 34 : 44)));
        FrameLayout box = new FrameLayout(this);
        pad = new PadView(this, link, c);
        box.addView(pad);
        top.addView(box, new LinearLayout.LayoutParams(-1, 0, 1));
        keys = new KeysView(this, link, c);
        // Bildschirm genau halb / halb
        l.addView(top, new LinearLayout.LayoutParams(-1, 0, 1));
        l.addView(keys, new LinearLayout.LayoutParams(-1, 0, 1));
        root.addView(l);
    }

    private Store.Dev current() {
        if (link.tv != null) return link.tv.dev;
        BluetoothDevice d = link.connected != null ? link.connected : link.target;
        return d == null ? null : store.find(d.getAddress());
    }

    /** Titel und Verbindungsanzeige der Bedienfläche. */
    private void control() {
        if (pad == null) return;
        Store.Dev s = current();
        BluetoothDevice t = link.target;
        String name = s != null ? s.name : t != null && t.getName() != null ? t.getName() : "Gerät";
        keys.german = s == null || s.german;
        title.setText(testMode && t == null ? "Probe ohne Verbindung" : name);
        if (overlay != null) { root.removeView(overlay); overlay = null; }
        if (link.state == Link.CONNECTED || testMode) return;
        pad.reset();
        keys.reset();
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setGravity(Gravity.CENTER);
        l.setPadding(px(24), px(16), px(24), px(16));
        l.setBackgroundColor(c.back);
        l.setClickable(true);
        boolean fail = link.state == Link.FAILED;
        TextView h = text(fail ? "Keine Verbindung zu „" + name + "“" : "Verbinde mit „" + name + "“ …", 20, c.text, true);
        h.setGravity(Gravity.CENTER);
        l.addView(h);
        gap(l, 10);
        NetTv tv = link.tv;
        String hint = tv != null ? (!fail ? tv.note.isEmpty() ? "Der Fernseher muss eingeschaltet und im selben WLAN sein." : tv.note
                : tv.error != null ? tv.error : "Ist der Fernseher eingeschaltet und im selben WLAN? Seine IP-Adresse (" + tv.dev.ip + ") darf sich nicht geändert haben.")
                : !fail ? "Das Gerät muss eingeschaltet und in der Nähe sein."
                : link.adapter != null && !link.adapter.isEnabled() ? "Bluetooth ist ausgeschaltet."
                : s != null ? "Ist das Gerät eingeschaltet und in der Nähe? Hilft das nicht: die Kopplung auf beiden Geräten löschen und neu koppeln."
                : "Ist das Gerät eingeschaltet und in der Nähe? Wurde es schon früher ohne diese App gekoppelt, kennt es das Handy nicht als Tastatur. "
                + "Dann die Kopplung auf beiden Geräten löschen und hier neu koppeln.";
        TextView x = text(hint, 15, c.dim, false);
        x.setGravity(Gravity.CENTER);
        l.addView(x, new LinearLayout.LayoutParams(Math.min(px(480), getResources().getDisplayMetrics().widthPixels - px(48)), -2));
        gap(l, 18);
        if (fail) {
            l.addView(button("Nochmal verbinden", true, v -> { if (link.tv != null) { link.connect(link.tv.dev); return; } askedBt = false; if (ready() && link.target != null) link.connect(link.target); }));
            gap(l, 8);
            if (tv == null) l.addView(button("Bluetooth-Einstellungen", false, v -> startActivity(new Intent(Settings.ACTION_BLUETOOTH_SETTINGS))));
            gap(l, 8);
        }
        l.addView(button(fail ? "Anderes Gerät" : "Abbrechen", false, v -> leave()));
        ScrollView sv = new ScrollView(this);
        sv.setFillViewport(true);
        sv.setBackgroundColor(c.back);
        sv.addView(l);
        overlay = sv;
        root.addView(sv);
    }

    // ---------- Dialoge ----------

    private AlertDialog.Builder dialog() {
        return new AlertDialog.Builder(this, c.dark ? android.R.style.Theme_Material_Dialog_Alert : android.R.style.Theme_Material_Light_Dialog_Alert);
    }

    private void edit(Store.Dev d) {
        dialog().setTitle(d.name).setItems(d.net() ? new String[]{"Umbenennen", "Aus der Liste löschen"}
                : new String[]{"Umbenennen", "Tastaturlayout: " + (d.german ? "Deutsch" : "Englisch (US)"), "Aus der Liste löschen"}, (x, w) -> {
            if (w == 0) {
                EditText e = new EditText(this);
                e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
                e.setTextColor(c.text);
                e.setText(d.name);
                e.setSelection(d.name.length());
                FrameLayout f = new FrameLayout(this);
                f.setPadding(px(20), px(8), px(20), 0);
                f.addView(e);
                dialog().setTitle("Name").setView(f).setNegativeButton("Abbrechen", null).setPositiveButton("Speichern", (y, z) -> {
                    String n = e.getText().toString().trim();
                    if (!n.isEmpty()) { d.name = n; store.save(); refresh(); }
                }).show();
            } else if (w == 1 && !d.net()) layout(d);
            else dialog().setTitle("„" + d.name + "“ löschen?")
                    .setMessage(d.net() ? "Beim nächsten Koppeln fragt der Fernseher wieder nach." : "Die Bluetooth-Kopplung selbst bleibt bestehen; sie lässt sich in den Bluetooth-Einstellungen des Handys entfernen.")
                    .setNegativeButton("Abbrechen", null).setPositiveButton("Löschen", (y, z) -> {
                        if (link.tv != null && link.tv.dev == d) link.disconnect();
                        if (link.connected != null && link.connected.getAddress().equals(d.addr)) link.disconnect();
                        store.devs.remove(d);
                        store.save();
                        refresh();
                    }).show();
        }).show();
    }

    private void layout(Store.Dev d) {
        dialog().setTitle("Welches Tastaturlayout ist am Gerät eingestellt?")
                .setSingleChoiceItems(new String[]{"Deutsch", "Englisch (US) – falls Y und Z vertauscht sind"}, d.german ? 0 : 1, (x, w) -> {
                    d.german = w == 0;
                    store.save();
                    if (keys != null) keys.german = d.german;
                    x.dismiss();
                    refresh();
                }).setNegativeButton("Abbrechen", null).show();
    }

    private void settings() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setPadding(px(22), px(12), px(22), px(4));
        l.addView(text("Zeigergeschwindigkeit", 16, c.text, false));
        SeekBar b = new SeekBar(this);
        b.setMax(9);
        b.setProgress(store.speed() - 1);
        b.setPadding(px(12), px(10), px(12), px(14));
        b.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int v, boolean user) { if (user) store.p.edit().putInt("speed", v + 1).apply(); }
            @Override public void onStartTrackingTouch(SeekBar s) { }
            @Override public void onStopTrackingTouch(SeekBar s) { }
        });
        l.addView(b);
        toggle(l, "Tippen aufs Mauspad = Klick", "tap", store.tap());
        toggle(l, "Blättern folgt den Fingern", "natural", store.natural());
        toggle(l, "Vibration bei Tasten", "haptic", store.haptic());
        String[] names = {"wie das System", "hell", "dunkel"};
        AlertDialog[] dlg = new AlertDialog[1];
        gap(l, 10);
        l.addView(small("Design: " + names[store.design()], v -> {
            dlg[0].dismiss();
            dialog().setTitle("Design").setSingleChoiceItems(new String[]{"Wie das System", "Hell", "Dunkel"}, store.design(), (x, w) -> {
                store.p.edit().putInt("design", w).apply();
                x.dismiss();
                show(screen);
            }).show();
        }));
        Store.Dev d = screen == CONTROL ? current() : null;
        if (d != null && !d.net()) {
            gap(l, 8);
            l.addView(small("Tastaturlayout: " + (d.german ? "Deutsch" : "Englisch (US)"), v -> { dlg[0].dismiss(); layout(d); }));
        }
        gap(l, 12);
        l.addView(text("BT-Maus 1.4 · MIT-Lizenz · © 2026 kamm3330", 12, c.dim, false));
        ScrollView s = new ScrollView(this);
        s.addView(l);
        dlg[0] = dialog().setTitle("Einstellungen").setView(s).setPositiveButton("Fertig", null).show();
    }

    private void toggle(LinearLayout l, String name, String key, boolean on) {
        Switch s = new Switch(this);
        s.setText(name);
        s.setTextSize(16);
        s.setTextColor(c.text);
        s.setMinHeight(px(46));
        s.setChecked(on);
        s.setOnCheckedChangeListener((v, x) -> store.p.edit().putBoolean(key, x).apply());
        l.addView(s, new LinearLayout.LayoutParams(-1, -2));
    }

    // ---------- Bausteine ----------

    private int px(float v) { return Math.round(v * dp); }

    private void gap(LinearLayout l, int h) { l.addView(new View(this), new LinearLayout.LayoutParams(1, px(h))); }

    private LinearLayout rowOf() {
        LinearLayout r = new LinearLayout(this);
        r.setGravity(Gravity.CENTER_VERTICAL);
        return r;
    }

    private TextView text(String s, float size, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(size);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        return t;
    }

    private RippleDrawable shape(int fill, boolean border) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(px(12));
        if (border) g.setStroke(px(1), c.line);
        return new RippleDrawable(ColorStateList.valueOf(c.pressed), g, null);
    }

    private TextView small(String s, View.OnClickListener k) {
        TextView t = text(s, 14, c.text, true);
        t.setGravity(Gravity.CENTER);
        t.setPadding(px(12), px(7), px(12), px(7));
        t.setBackground(shape(c.card, true));
        t.setOnClickListener(k);
        return t;
    }

    private TextView button(String s, boolean main, View.OnClickListener k) {
        TextView t = text(s, 16, main ? c.onAccent : c.text, true);
        t.setGravity(Gravity.CENTER);
        t.setMinWidth(px(240));
        t.setPadding(px(18), px(13), px(18), px(13));
        t.setBackground(shape(main ? c.accent : c.card, !main));
        t.setOnClickListener(k);
        t.setLayoutParams(new LinearLayout.LayoutParams(-2, -2));
        return t;
    }

    private View big(String name, String sub, boolean main, View.OnClickListener k, View.OnClickListener more) {
        LinearLayout r = rowOf();
        r.setBackground(shape(main ? c.accent : c.card, !main));
        r.setPadding(px(16), px(12), px(more == null ? 16 : 6), px(12));
        LinearLayout t = new LinearLayout(this);
        t.setOrientation(LinearLayout.VERTICAL);
        t.addView(text(name, 17, main ? c.onAccent : c.text, true));
        t.addView(text(sub, 13.5f, main ? c.onAccent : c.dim, false));
        r.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
        if (more != null) {
            TextView m = text("Ändern", 14, c.accent, true);
            m.setPadding(px(12), px(12), px(12), px(12));
            m.setOnClickListener(more);
            r.addView(m);
        }
        r.setOnClickListener(k);
        return r;
    }
}
