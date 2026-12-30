package de.btmaus;

import android.annotation.SuppressLint;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothHidDevice;
import android.bluetooth.BluetoothHidDeviceAppSdpSettings;
import android.bluetooth.BluetoothProfile;
import android.content.Context;
import android.content.Intent;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.util.Log;
import java.util.ArrayDeque;

/** Bluetooth-Verbindung: meldet das Handy als Tastatur+Maus an und schickt die Berichte. */
@SuppressLint("MissingPermission")
final class Link extends BluetoothHidDevice.Callback implements BluetoothProfile.ServiceListener, NetTv.Host {
    static final String TAG = "btmaus";
    static final int IDLE = 0, CONNECTING = 1, CONNECTED = 2, FAILED = 3;

    interface Listener { void linkChanged(); }

    private static Link me;
    static Link get(Context c) {
        if (me == null) me = new Link(c.getApplicationContext());
        return me;
    }

    final Context ctx;
    final Store store;
    final BluetoothAdapter adapter = BluetoothAdapter.getDefaultAdapter();
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final Handler out;
    Listener listener;

    private BluetoothHidDevice hid;
    private boolean asking, registering;
    boolean registered, unsupported;
    /** Zielgerät, das der Nutzer gewählt hat; bleibt gesetzt, bis er trennt. */
    BluetoothDevice target;
    volatile BluetoothDevice connected;
    int state = IDLE;
    private int tries;
    /** Gesetzt, solange statt Bluetooth ein Fernseher über WLAN bedient wird. */
    volatile NetTv tv;

    private Link(Context c) {
        ctx = c;
        store = new Store(c);
        HandlerThread t = new HandlerThread("hid");
        t.start();
        out = new Handler(t.getLooper());
    }

    // ---------- Anmelden ----------

    /** Darf beliebig oft gerufen werden, sobald Berechtigungen da sind und Bluetooth an ist. */
    void start() {
        if (adapter == null) { unsupported = true; changed(); return; }
        if (!adapter.isEnabled()) return;
        if (hid == null) {
            if (asking) return;
            asking = adapter.getProfileProxy(ctx, this, BluetoothProfile.HID_DEVICE);
            if (!asking) { unsupported = true; changed(); }
        } else register(0);
    }

    @Override public void onServiceConnected(int profile, BluetoothProfile proxy) {
        ui.post(() -> { asking = false; hid = (BluetoothHidDevice) proxy; register(0); });
    }

    @Override public void onServiceDisconnected(int profile) {
        ui.post(() -> { hid = null; asking = false; down(); });
    }

    /** Bluetooth wurde ausgeschaltet. */
    void adapterOff() {
        if (hid != null && adapter != null) adapter.closeProfileProxy(BluetoothProfile.HID_DEVICE, hid);
        hid = null;
        asking = false;
        down();
    }

    private void down() {
        registered = registering = false;
        connected = null;
        ui.removeCallbacksAndMessages(null);
        if (tv != null) return;
        state = target == null ? IDLE : FAILED;
        clear();
        service(false);
        changed();
    }

    private void register(int n) {
        if (hid == null || registered || registering) return;
        BluetoothHidDeviceAppSdpSettings sdp = new BluetoothHidDeviceAppSdpSettings("BT-Maus",
                "Tastatur und Maus", "kamm3330", BluetoothHidDevice.SUBCLASS1_COMBO, Hid.descriptor());
        registering = hid.registerApp(sdp, null, null, ui::post, this);
        Log.i(TAG, "registerApp " + registering);
        if (registering) return;
        // Rest einer früheren Anmeldung lösen und nochmal
        hid.unregisterApp();
        if (n < 4) ui.postDelayed(() -> register(n + 1), 700);
        else { unsupported = true; changed(); }
    }

    @Override public void onAppStatusChanged(BluetoothDevice dev, boolean reg) {
        Log.i(TAG, "angemeldet=" + reg);
        registered = reg;
        registering = false;
        if (reg) {
            unsupported = false;
            if (target != null && connected == null && state == CONNECTING) attempt();
        } else if (tv == null) {
            connected = null;
            clear();
            if (state == CONNECTED) state = target == null ? IDLE : FAILED;
            service(false);
        }
        changed();
    }

    /** App wird verlassen, ohne dass etwas verbunden ist. */
    void release() {
        if (hid != null && registered && connected == null && target == null) hid.unregisterApp();
    }

    // ---------- Verbinden ----------

    void connect(Store.Dev d) {
        stop();
        state = CONNECTING;
        tv = NetTv.create(this, d);
        changed();
    }

    @Override public void tvPaired(NetTv t, String key, String pin) {
        t.dev.key = key;
        t.dev.pin = pin;
        store.add(t.dev);
    }

    @Override public void tvState(NetTv t, int s) {
        if (t != tv) return;
        boolean was = state == CONNECTED;
        state = s;
        if (was != (s == CONNECTED)) service(s == CONNECTED);
        changed();
    }

    @Override public void toast(String s) { ui.post(() -> android.widget.Toast.makeText(ctx, s, android.widget.Toast.LENGTH_SHORT).show()); }

    void connect(BluetoothDevice d) {
        if (tv != null) stop();
        target = d;
        tries = 0;
        ui.removeCallbacks(timeout);
        ui.removeCallbacks(attempt);
        BluetoothDevice c = connected;
        if (d.equals(c)) { up(d); return; }
        if (c != null) { clear(); connected = null; hid.disconnect(c); }
        state = CONNECTING;
        changed();
        if (registered) ui.postDelayed(attempt, c != null ? 800 : 0); else start();
    }

    private final Runnable timeout = () -> { if (state == CONNECTING) again(); };

    private final Runnable attempt = this::attempt;

    private void attempt() {
        if (target == null || hid == null || !registered || connected != null) return;
        if (adapter.isDiscovering()) adapter.cancelDiscovery();
        state = CONNECTING;
        tries++;
        boolean ok = hid.connect(target);
        Log.i(TAG, "connect Versuch " + tries + " " + ok);
        ui.removeCallbacks(timeout);
        ui.postDelayed(timeout, ok ? 20000 : 1500);
        changed();
    }

    private void again() {
        ui.removeCallbacks(timeout);
        ui.removeCallbacks(attempt);
        if (tries < 3) ui.postDelayed(attempt, 1200);
        else { state = FAILED; service(false); changed(); }
    }

    void disconnect() {
        stop();
        changed();
    }

    private void stop() {
        if (tv != null) { tv.close(); tv = null; }
        BluetoothDevice c = connected, t = target;
        target = null;
        ui.removeCallbacks(timeout);
        ui.removeCallbacks(attempt);
        state = IDLE;
        service(false);
        if (hid != null && c != null) {
            // erst alles loslassen, dann trennen
            clear();
            out.post(() -> {
                raw(c, Hid.ID_KEYS, new byte[8]);
                raw(c, Hid.ID_MOUSE, new byte[5]);
                raw(c, Hid.ID_MEDIA, new byte[2]);
            });
            BluetoothHidDevice h = hid;
            out.postDelayed(() -> h.disconnect(c), 80);
        } else if (hid != null && t != null) hid.disconnect(t);
        connected = null;
    }

    @Override public void onConnectionStateChanged(BluetoothDevice d, int s) {
        Log.i(TAG, "Verbindung Zustand " + s);
        if (s == BluetoothProfile.STATE_CONNECTED) {
            if (tv != null || target != null && !target.equals(d)) { hid.disconnect(d); return; }
            up(d);
        } else if (s == BluetoothProfile.STATE_DISCONNECTED) {
            boolean lost = d.equals(connected);
            if (lost) { connected = null; clear(); }
            if (target == null) {
                if (lost) { state = IDLE; service(false); changed(); }
            } else if (d.equals(target)) {
                if (lost) { tries = 1; state = CONNECTING; changed(); }
                if (state == CONNECTING) again();
            }
        }
    }

    private void up(BluetoothDevice d) {
        ui.removeCallbacks(timeout);
        ui.removeCallbacks(attempt);
        connected = d;
        state = CONNECTED;
        tries = 0;
        store.touch(d.getAddress(), d.getName());
        service(true);
        changed();
    }

    private void service(boolean on) {
        Intent i = new Intent(ctx, LinkService.class);
        try {
            if (on) ctx.startForegroundService(i); else ctx.stopService(i);
        } catch (RuntimeException e) { Log.w(TAG, "Dienst: " + e); }
    }

    @Override public void changed() { if (listener != null) listener.linkChanged(); }

    // ---------- Anfragen des Zielgeräts ----------

    @Override public void onGetReport(BluetoothDevice d, byte type, byte id, int size) {
        int n = id == Hid.ID_KEYS ? 8 : id == Hid.ID_MOUSE ? 5 : id == Hid.ID_MEDIA ? 2 : 0;
        if (hid == null) return;
        if (n == 0) hid.reportError(d, BluetoothHidDevice.ERROR_RSP_INVALID_RPT_ID);
        else hid.replyReport(d, type, id, new byte[n]);
    }

    @Override public void onSetReport(BluetoothDevice d, byte type, byte id, byte[] data) {
        if (hid != null) hid.reportError(d, BluetoothHidDevice.ERROR_RSP_SUCCESS);
    }

    // ---------- Berichte senden (eigener Faden, damit die Oberfläche nie wartet) ----------

    private static final class Rep {
        int id, buttons, dx, dy;
        byte[] b;              // null = Mausbewegung aus buttons/dx/dy
    }

    private final ArrayDeque<Rep> queue = new ArrayDeque<>();
    private boolean pumping;

    private void clear() { synchronized (queue) { queue.clear(); } }

    void send(int id, byte[] b) {
        NetTv t = tv;
        if (t != null) { if (id == Hid.ID_MOUSE) t.mouse(b); return; }
        Rep r = new Rep();
        r.id = id;
        r.b = b;
        push(r);
    }

    void move(int buttons, int dx, int dy) {
        NetTv t = tv;
        if (t != null) { t.moved(buttons, dx, dy); return; }
        synchronized (queue) {
            // Staut es sich, werden Bewegungen zusammengefasst, statt dass der Zeiger nachläuft
            Rep last = queue.peekLast();
            if (last != null && last.b == null && last.buttons == buttons) {
                last.dx += dx;
                last.dy += dy;
                return;
            }
        }
        Rep r = new Rep();
        r.id = Hid.ID_MOUSE;
        r.buttons = buttons;
        r.dx = dx;
        r.dy = dy;
        push(r);
    }

    private void push(Rep r) {
        synchronized (queue) {
            queue.add(r);
            if (pumping) return;
            pumping = true;
        }
        out.post(this::pump);
    }

    private void pump() {
        while (true) {
            Rep r;
            synchronized (queue) {
                r = queue.poll();
                if (r == null) { pumping = false; return; }
            }
            BluetoothDevice d = connected;
            if (r.b != null) { raw(d, r.id, r.b); continue; }
            while (r.dx != 0 || r.dy != 0) {
                int x = Hid.clamp(r.dx), y = Hid.clamp(r.dy);
                raw(d, r.id, Hid.mouse(r.buttons, x, y, 0, 0));
                r.dx -= x;
                r.dy -= y;
            }
        }
    }

    /** Schickt einen Bericht; ist der Funkpuffer voll, wird kurz gewartet, damit kein Loslassen verloren geht. */
    private void raw(BluetoothDevice d, int id, byte[] b) {
        if (Log.isLoggable(TAG, Log.DEBUG)) {   // nur nach "adb shell setprop log.tag.btmaus DEBUG"
            StringBuilder s = new StringBuilder("R ").append(id);
            for (byte x : b) s.append(String.format(" %02x", x));
            Log.d(TAG, s.toString());
        }
        BluetoothHidDevice h = hid;
        if (d == null || h == null) return;
        for (int i = 0; i < 12; i++) {
            if (h.sendReport(d, id, b)) return;
            if (connected == null) return;
            try { Thread.sleep(8); } catch (InterruptedException e) { return; }
        }
    }
}
