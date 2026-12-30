package de.btmaus;

import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.util.Log;
import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;

/** Fernseher über WLAN – für Modelle, die ein Handy nicht als Bluetooth-Tastatur annehmen. */
abstract class NetTv {
    static final String LG = "lg", SAMSUNG = "samsung";
    private static final int TRIES = 3;

    interface Host {
        void tvState(NetTv t, int state);
        void tvPaired(NetTv t, String key, String pin);
        void toast(String s);
        void changed();
    }

    final Store.Dev dev;
    final Host host;
    final Handler ui = new Handler(Looper.getMainLooper());
    private final HandlerThread thread = new HandlerThread("tv");
    final Handler out;
    volatile boolean closed;
    private volatile boolean up;
    volatile Ws main;
    boolean playing = true;
    /** Hinweis für die Verbindungsanzeige und Grund eines endgültigen Fehlers. */
    volatile String note = "", error;

    NetTv(Host h, Store.Dev d) {
        host = h;
        dev = d;
        thread.start();
        out = new Handler(thread.getLooper());
    }

    static NetTv create(Host h, Store.Dev d) {
        NetTv t = d.kind.equals(SAMSUNG) ? new SamsungTv(h, d) : new LgTv(h, d);
        new Thread(t::run, "tv-lesen").start();
        return t;
    }

    static String brand(String kind) { return kind.equals(SAMSUNG) ? "Samsung TV" : "LG TV"; }
    String brand() { return brand(dev.kind); }

    /** Eine Sitzung: verbinden, anmelden, lesen bis zum Ende. */
    abstract void session() throws Exception;
    abstract void type(char c);
    abstract boolean code(int usage);
    abstract boolean media(int usage);
    abstract void move(int buttons, int dx, int dy);
    abstract void click(int button, boolean dragged);
    abstract void scroll(int x, int y);

    static final class Refused extends Exception { Refused(String s) { super(s); } }

    private static boolean cause(Throwable t, String s) {
        for (; t != null; t = t.getCause()) if (s.equals(t.getMessage())) return true;
        return false;
    }

    private void run() {
        int fails = 0;
        while (!closed) {
            up = false;
            note = "";
            try { session(); }
            catch (Refused e) { error = e.getMessage(); break; }
            catch (Exception e) {
                Log.i(Link.TAG, "TV: " + e);
                if (cause(e, "PIN")) { error = "Das Zertifikat des Fernsehers hat sich geändert. Gerät aus der Liste löschen und neu koppeln."; break; }
            }
            drop();
            if (closed) return;
            fails = up ? 1 : fails + 1;
            if (fails >= TRIES) break;
            state(Link.CONNECTING);
            try { Thread.sleep(1500); } catch (InterruptedException e) { return; }
        }
        drop();
        if (!closed) state(Link.FAILED);
    }

    void drop() {
        Ws a = main;
        main = null;
        if (a != null) a.close();
    }

    private void state(int s) { ui.post(() -> { if (!closed) host.tvState(this, s); }); }

    void ready() { up = true; state(Link.CONNECTED); }

    void hint(String s) { note = s; ui.post(host::changed); }

    void paired(String key, String pin) { ui.post(() -> { if (!closed) host.tvPaired(this, key, pin); }); }

    void close() {
        closed = true;
        out.post(this::drop);
        thread.quitSafely();
    }

    void write(Ws w, String m) {
        if (Log.isLoggable(Link.TAG, Log.DEBUG)) Log.d(Link.TAG, "TV " + m.replace('\n', '|'));
        if (w == null) return;
        try { w.send(m); } catch (IOException e) { w.close(); }
    }

    // Zeiger: Bewegungen zusammenfassen, solange das Netz nicht nachkommt
    private int mx, my, last;
    private boolean pending, dragged;

    /** Mausbericht wie bei Bluetooth: Tasten, x, y, Rad, Rad quer. */
    final void mouse(byte[] b) {
        int now = b[0], old = last;
        last = now;
        if ((now & ~old) != 0) dragged = false;
        int off = old & ~now;
        if (off != 0) { boolean d = dragged; out.post(() -> click(off, d)); }
        if (b[3] != 0 || b[4] != 0) { int x = b[4], y = b[3]; out.post(() -> scroll(x, y)); }
    }

    final void moved(int buttons, int dx, int dy) {
        if (buttons != 0) dragged = true;
        synchronized (this) {
            mx += dx;
            my += dy;
            if (pending) return;
            pending = true;
        }
        out.post(() -> {
            int x, y;
            synchronized (this) { x = mx; y = my; mx = my = 0; pending = false; }
            move(buttons, x, y);
        });
    }

    // ---------- Suche im WLAN ----------

    private static final String[] ASK = {"urn:lge-com:service:webos-second-screen:1", "urn:dial-multiscreen-org:service:dial:1"};

    /** Fragt per SSDP nach Fernsehern (dauert etwa 3 s, nicht im Oberflächen-Faden rufen). Ergebnis: IP -> Art. */
    static Map<String, String> search() {
        Map<String, String> r = new LinkedHashMap<>();
        try (DatagramSocket s = new DatagramSocket()) {
            for (int i = 0; i < 2; i++) for (String st : ASK) {
                byte[] q = ("M-SEARCH * HTTP/1.1\r\nHOST: 239.255.255.250:1900\r\nMAN: \"ssdp:discover\"\r\nMX: 2\r\nST: " + st + "\r\n\r\n")
                        .getBytes(StandardCharsets.US_ASCII);
                s.send(new DatagramPacket(q, q.length, InetAddress.getByName("239.255.255.250"), 1900));
            }
            long end = System.currentTimeMillis() + 3000;
            while (System.currentTimeMillis() < end) {
                s.setSoTimeout((int) Math.max(1, end - System.currentTimeMillis()));
                DatagramPacket a = new DatagramPacket(new byte[2048], 2048);
                s.receive(a);
                String t = new String(a.getData(), 0, a.getLength(), StandardCharsets.US_ASCII).toLowerCase(java.util.Locale.ROOT), ip = a.getAddress().getHostAddress();
                if (t.contains("webos")) r.put(ip, LG);
                else if (t.contains("samsung")) r.put(ip, SAMSUNG);
            }
        } catch (IOException e) { /* Zeit um oder kein WLAN */ }
        return r;
    }
}
