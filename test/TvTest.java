package de.btmaus;
/** Prüft LgTv und SamsungTv am PC gegen test/fake_tv.py. */
public class TvTest implements NetTv.Host {
    volatile int state = -1; static int bad;
    public void tvState(NetTv t, int s) { state = s; System.out.println("ZUSTAND " + s + (t.error == null ? "" : " " + t.error)); }
    public void tvPaired(NetTv t, String k, String p) { t.dev.key = k; t.dev.pin = p; System.out.println("GEKOPPELT Schlüssel=" + k + " Zertifikat=" + !p.isEmpty()); }
    public void toast(String s) { System.out.println("MELDUNG " + s); }
    public void changed() { System.out.println("HINWEIS"); }
    static void nap(long ms) throws Exception { Thread.sleep(ms); }
    NetTv open(Store.Dev d) throws Exception { state = -1; NetTv t = NetTv.create(this, d); for (int i = 0; i < 120 && state != 2 && state != 3; i++) nap(50); return t; }
    public static void main(String[] a) throws Exception {
        TvTest h = new TvTest(); Store.Dev d = new Store.Dev(); d.kind = a[0]; d.ip = "127.0.0.1"; d.name = "Probe";
        NetTv t = h.open(d); nap(400);
        t.type('5'); t.type('x'); nap(50);
        t.moved(0, 5, 6); nap(50); t.mouse(Hid.mouse(1, 0, 0, 0, 0)); t.mouse(Hid.mouse(0, 0, 0, 0, 0)); nap(50);
        t.mouse(Hid.mouse(1, 0, 0, 0, 0)); t.moved(1, 9, -9); nap(50); t.mouse(Hid.mouse(0, 0, 0, 0, 0)); nap(50);
        t.mouse(Hid.mouse(2, 0, 0, 0, 0)); t.mouse(Hid.mouse(0, 0, 0, 0, 0)); t.mouse(Hid.mouse(0, 0, 0, 1, 0)); t.mouse(Hid.mouse(0, 0, 0, 1, 0)); nap(50);
        t.code(0x28); t.code(0x52); nap(50); t.media(0xE9); t.media(0x224); nap(100);
        t.code(0x3A); System.out.println("F1 bekannt: " + t.code(0x3A));
        t.media(0x223); nap(400);       // der Test-Fernseher öffnet bei HOME ein Eingabefeld
        for (char c : "Grüße 1".toCharArray()) t.type(c); t.code(0x2A); t.code(0x28); nap(300);
        t.close(); nap(200); System.out.println("--- zweites Mal mit Schlüssel");
        t = h.open(d); System.out.println("wieder verbunden: " + (h.state == 2)); t.close(); nap(100);
        System.out.println("--- falsches Zertifikat"); d.pin = "falsch"; t = h.open(d); System.out.println("abgewiesen: " + (h.state == 3)); t.close();
        System.exit(0);
    }
}
