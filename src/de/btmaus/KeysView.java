package de.btmaus;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.widget.Toast;
import java.util.ArrayList;
import java.util.List;

/** Tastatur mit sechs Ebenen: Buchstaben, Sonderzeichen, F-Tasten, TV/Medien, Android, Cursor. */
final class KeysView extends View {
    private static final int CHAR = 0, CODE = 1, MEDIA = 2, MOD = 3, LAYER = 4;
    private static final String CURSOR = "Cursor";   // wird als Kreis mit Pfeilen gezeichnet

    private static final class Key {
        int type, code, mods;
        char lo, up;
        String label;
        float weight = 1;
        final RectF cell = new RectF();
    }

    private static final class Press {
        Key k;
        int code, mods;
        long at;
        boolean used;      // Umschalter: wurde zusammen mit einer anderen Taste benutzt
        boolean live;      // Umschalter: dem Zielgerät schon als gedrückt gemeldet
    }

    private final Link link;
    private final Skin c;
    private final float dp;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final List<List<Key>> rows = new ArrayList<>();
    private final Press[] press = new Press[32];
    private final ArrayList<Press> order = new ArrayList<>();   // gedrückte Tasten, neueste zuletzt
    private int once, locked;     // Umschalter für die nächste Taste / dauerhaft
    private int layer;
    boolean german = true;

    KeysView(Context x, Link l, Skin s) {
        super(x);
        link = l;
        c = s;
        dp = getResources().getDisplayMetrics().density;
        setContentDescription("Tastatur");
        setLayer(0);
    }

    // ---------- Aufbau ----------

    private static Key chr(char lo, char up) {
        Key k = new Key();
        k.lo = lo;
        k.up = up;
        return k;
    }

    private static Key key(int type, String label, int code, float weight) {
        Key k = new Key();
        k.type = type;
        k.label = label;
        k.code = code;
        k.weight = weight;
        return k;
    }

    private static Key combo(String label, int mods, char ch) {
        Key k = key(CHAR, label, 0, 1);
        k.lo = k.up = ch;
        k.mods = mods;
        return k;
    }

    private List<Key> row(Key... ks) {
        List<Key> r = new ArrayList<>();
        for (Key k : ks) r.add(k);
        rows.add(r);
        return r;
    }

    private List<Key> chars(String lo, String up) {
        List<Key> r = row();
        for (int i = 0; i < lo.length(); i++) r.add(chr(lo.charAt(i), up.charAt(i)));
        return r;
    }

    private static Key code(String l, int code) { return key(CODE, l, code, 1); }
    private static Key media(String l, int code) { return key(MEDIA, l, code, 1); }

    private void setLayer(int n) {
        layer = n;
        rows.clear();
        // ◁ und ○ = Zurück und Home wie in der Android-Leiste
        row(code("Esc", 0x29), media("◁", 0x224), media("○", 0x223), code("Tab", 0x2B), key(MOD, "Strg", Hid.CTRL, 1.1f), key(MOD, "Win", Hid.WIN, 1),
                key(MOD, "Alt", Hid.ALT, 1), key(LAYER, n == 1 ? "ABC" : "#+=", n == 1 ? 0 : 1, 1.1f));
        Key back = key(CODE, "⌫", 0x2A, 1.5f);
        switch (n) {
            case 0:
                chars("1234567890ß", "!\"§$%&/()=?");
                chars("qwertzuiopü", "QWERTZUIOPÜ");
                chars("asdfghjklöä", "ASDFGHJKLÖÄ");
                List<Key> r = chars("yxcvbnm-", "YXCVBNM_");
                r.add(0, key(MOD, "⇧", Hid.SHIFT, 1.5f));
                r.add(back);
                break;
            case 1:
                chars("1234567890°", "1234567890°");
                chars("@€$#&%+-*/=", "@€$#&%+-*/=");
                chars("()[]{}<>|\\§", "()[]{}<>|\\§");
                chars("!?\"';:_~^`´", "!?\"';:_~^`´").add(back);
                break;
            case 2:
                row(code("F1", 0x3A), code("F2", 0x3B), code("F3", 0x3C), code("F4", 0x3D), code("F5", 0x3E), code("F6", 0x3F));
                row(code("F7", 0x40), code("F8", 0x41), code("F9", 0x42), code("F10", 0x43), code("F11", 0x44), code("F12", 0x45));
                row(code("Pos1", 0x4A), code("Ende", 0x4D), code("Bild ↑", 0x4B), code("Bild ↓", 0x4E), code("Einfg", 0x49), code("Entf", 0x4C));
                row(combo("Alles", Hid.CTRL, 'a'), combo("Ausschn.", Hid.CTRL, 'x'), combo("Kopieren", Hid.CTRL, 'c'),
                        combo("Einfügen", Hid.CTRL, 'v'), code("Druck", 0x46), key(CODE, "⌫", 0x2A, 1));
                break;
            case 5:
                row(media("Zurück", 0x224), code("↑", 0x52), code("Esc", 0x29));
                row(code("←", 0x50), code("⏎", 0x28), code("→", 0x4F));
                row(code("Bild ↑", 0x4B), code("↓", 0x51), code("Bild ↓", 0x4E));
                break;
            case 4:
                row(media("Zurück", 0x224), media("Home", 0x223), media("Letzte Apps", 0x1A2), media("Menü", 0x40));
                row(media("Suchen", 0x221), combo("Meldungen", Hid.WIN, 'n'), code("Bildschirmfoto", 0x46), media("Ein/Aus", 0x30));
                row(media("Leiser", 0xEA), media("Lauter", 0xE9), media("Dunkler", 0x70), media("Heller", 0x6F));
                row(combo("Alles", Hid.CTRL, 'a'), combo("Ausschn.", Hid.CTRL, 'x'), combo("Kopieren", Hid.CTRL, 'c'),
                        combo("Einfügen", Hid.CTRL, 'v'), key(CODE, "⌫", 0x2A, 1));
                break;
            default:
                row(media("Ein/Aus", 0x30), media("Home", 0x223), media("Zurück", 0x224), media("Menü", 0x40));
                row(media("|◀", 0xB6), media("◀◀", 0xB4), media("▶ ||", 0xCD), media("▶▶", 0xB3), media("▶|", 0xB5));
                row(media("Leiser", 0xEA), media("Stumm", 0xE2), media("Lauter", 0xE9));
                row(media("Kanal −", 0x9D), key(CODE, "OK", 0x28, 1), media("Kanal +", 0x9C));
        }
        row(key(LAYER, n == 5 ? "ABC" : CURSOR, n == 5 ? 0 : 5, 1.3f), key(LAYER, n == 2 ? "ABC" : "Fn", n == 2 ? 0 : 2, 1.1f),
                key(LAYER, n == 3 ? "ABC" : "TV", n == 3 ? 0 : 3, 1.1f),
                key(LAYER, n == 4 ? "ABC" : "A", n == 4 ? 0 : 4, 1.1f), chr(',', ';'), key(CODE, "Leertaste", 0x2C, 2.6f),
                chr('.', ':'), key(CODE, "⏎", 0x28, 1.6f));
        place(getWidth(), getHeight());
        invalidate();
    }

    @Override protected void onSizeChanged(int w, int h, int ow, int oh) { place(w, h); }

    private void place(int w, int h) {
        // Leiste oben und unten bleiben immer gleich hoch, die Mitte teilt sich den Rest
        float edge = h / 6f, mid = (h - 2 * edge) / (rows.size() - 2), y = 0;
        for (int i = 0; i < rows.size(); i++) {
            List<Key> r = rows.get(i);
            float rh = i == 0 || i == rows.size() - 1 ? edge : mid;
            float sum = 0, x = 0;
            for (Key k : r) sum += k.weight;
            for (Key k : r) {
                float kw = w * k.weight / sum;
                k.cell.set(x, y, x + kw, y + rh);
                x += kw;
            }
            y += rh;
        }
    }

    // ---------- Berühren ----------

    @Override public boolean onTouchEvent(MotionEvent e) {
        int i = e.getActionIndex(), id = e.getPointerId(i);
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
            case MotionEvent.ACTION_POINTER_DOWN:
                if (id < 32) down(id, e.getX(i), e.getY(i), e.getEventTime());
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_POINTER_UP:
                if (id < 32) up(id, e.getEventTime());
                return true;
            case MotionEvent.ACTION_CANCEL:
                reset();
                return true;
        }
        return true;
    }

    private int held() {
        int m = 0;
        for (Press q : press) if (q != null && q.k.type == MOD) m |= q.k.code;
        return m;
    }

    private void down(int id, float x, float y, long t) {
        Key k = null;
        for (List<Key> r : rows) for (Key q : r) if (q.cell.contains(x, y)) k = q;
        if (k == null) return;
        if (link.store.haptic()) performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
        Press q = new Press();
        q.k = k;
        q.at = t;
        press[id] = q;
        int mods = held() | once | locked;
        if (link.tv != null && k.type != LAYER && k.type != MOD) {
            consume();
            toTv(k, mods);
            again = q;
            postDelayed(repeat, 450);
            invalidate();
            return;
        }
        switch (k.type) {
            case LAYER:
                press[id] = null;
                setLayer(k.code);
                return;
            case MOD:
                // Die Win-Taste wirkt auch allein, die anderen erst zusammen mit etwas
                if (k.code == Hid.WIN) { q.live = true; report(); } else postDelayed(liven, 250);
                break;
            case MEDIA:
                consume();
                link.send(Hid.ID_MEDIA, Hid.media(k.code));
                break;
            case CODE:
                q.code = k.code;
                q.mods = mods;
                consume();
                order.add(q);
                report();
                break;
            case CHAR:
                char ch = (mods & Hid.SHIFT) != 0 ? k.up : k.lo;
                int f = Layout.find(ch, german);
                consume();
                if (f == 0) {
                    Toast.makeText(getContext(), "„" + ch + "“ gibt es im US-Layout nicht", Toast.LENGTH_SHORT).show();
                    break;
                }
                int m = (mods & ~Hid.SHIFT) | (f >> 8 & 0xFF) | k.mods;
                if ((f & Layout.DEAD) != 0) {      // Akzent-Taste: erst die Leertaste macht daraus ein Zeichen
                    link.send(Hid.ID_KEYS, Hid.keys(m, new int[]{f & 0xFF}, 1));
                    link.send(Hid.ID_KEYS, new byte[8]);
                    link.send(Hid.ID_KEYS, Hid.keys(0, new int[]{0x2C}, 1));
                    report();
                    break;
                }
                q.code = f & 0xFF;
                q.mods = m;
                order.add(q);
                report();
                break;
        }
        invalidate();
    }

    private Press again;

    /** Über WLAN gibt es kein Gedrückthalten, deshalb wiederholt das Handy. */
    private final Runnable repeat = new Runnable() {
        @Override public void run() {
            Press q = again;
            if (q == null || link.tv == null || q.k.type == MEDIA && q.k.code != 0xE9 && q.k.code != 0xEA) return;
            toTv(q.k, 0);
            postDelayed(this, 110);
        }
    };

    private void toTv(Key k, int mods) {
        NetTv tv = link.tv;
        if (tv == null) return;
        boolean ok = k.mods == 0 && (mods & ~Hid.SHIFT) == 0;
        if (ok && k.type == CHAR) tv.type((mods & Hid.SHIFT) != 0 ? k.up : k.lo);
        else if (ok) ok = k.type == MEDIA ? tv.media(k.code) : tv.code(k.code);
        if (!ok) { again = null; Toast.makeText(getContext(), "Diese Taste gibt es über WLAN nicht", Toast.LENGTH_SHORT).show(); }
    }

    /** Eine Taste wurde gedrückt: einmalige Umschalter sind damit verbraucht. */
    private void consume() {
        once = 0;
        for (Press q : press) if (q != null && q.k.type == MOD) q.used = q.live = true;
    }

    /** Länger gehaltene Umschalter melden, damit z. B. Strg + Mausklick geht. */
    private final Runnable liven = () -> {
        for (Press q : press) if (q != null && q.k.type == MOD) q.live = true;
        report();
    };

    private void up(int id, long t) {
        Press q = press[id];
        press[id] = null;
        if (q == null) return;
        if (q == again) { again = null; removeCallbacks(repeat); }
        if (q.k.type == MEDIA) link.send(Hid.ID_MEDIA, Hid.media(0));
        else if (q.k.type == MOD) {
            int bit = q.k.code;
            long held = t - q.at;
            if (bit == Hid.WIN) {
                // kurz = Win-Taste, lang = bleibt gedrückt bis zum nächsten Antippen
                boolean lock = (locked & bit) == 0 && held > 500 && !q.used;
                locked = lock ? locked | bit : locked & ~bit;
            } else if ((locked & bit) != 0) locked &= ~bit;
            else if (!q.used && held < 400) {
                if ((once & bit) != 0) { once &= ~bit; locked |= bit; } else once |= bit;
            }
            report();
        } else if (order.remove(q)) report();
        invalidate();
    }

    void reset() {
        removeCallbacks(liven);
        removeCallbacks(repeat);
        again = null;
        java.util.Arrays.fill(press, null);
        order.clear();
        once = locked = 0;
        link.send(Hid.ID_KEYS, new byte[8]);
        link.send(Hid.ID_MEDIA, new byte[2]);
        invalidate();
    }

    private void report() {
        int mods = locked, n = 0;
        for (Press q : press) if (q != null && q.k.type == MOD && q.live) mods |= q.k.code;
        int[] codes = new int[6];
        for (Press q : order) if (n < 6) codes[n++] = q.code;
        if (!order.isEmpty()) {
            Press last = order.get(order.size() - 1);
            // Bei Zeichen bestimmt das Zeichen selbst, ob Umschalt nötig ist
            if (last.k.type == CHAR) mods &= ~Hid.SHIFT;
            mods |= last.mods;
        }
        link.send(Hid.ID_KEYS, Hid.keys(mods, codes, n));
    }

    // ---------- Zeichnen ----------

    @Override protected void onDraw(Canvas g) {
        boolean shift = ((held() | once | locked) & Hid.SHIFT) != 0;
        float gap = 2 * dp, r = 7 * dp;
        RectF q = new RectF();
        p.setTextAlign(Paint.Align.CENTER);
        for (List<Key> row : rows) for (Key k : row) {
            boolean down = false;
            for (Press x : press) if (x != null && x.k == k) down = true;
            boolean isLock = k.type == MOD && (locked & k.code) != 0, isOnce = k.type == MOD && (once & k.code) != 0;
            q.set(k.cell);
            q.inset(gap, gap);
            boolean plain = k.type == CHAR || k.code == 0x2C && k.type == CODE;
            p.setStyle(Paint.Style.FILL);
            p.setColor(isLock || down && k.type == MOD ? c.accent : down ? c.pressed : plain ? c.key : c.keySpecial);
            g.drawRoundRect(q, r, r, p);
            if (isOnce) {
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(2 * dp);
                p.setColor(c.accent);
                g.drawRoundRect(q, r, r, p);
                p.setStyle(Paint.Style.FILL);
            }
            if (k.label == CURSOR) { drawCursor(g, q.centerX(), q.centerY(), Math.min(q.width(), q.height()) * 0.36f); continue; }
            String s = k.label != null ? k.label : String.valueOf(shift ? k.up : k.lo);
            float size = Math.min(q.height() * 0.5f, (s.length() == 1 ? layer == 5 && k.cell.height() > getHeight() / 5f ? 34 : 21 : 14) * dp);
            p.setTextSize(size);
            float w = p.measureText(s), max = q.width() - 4 * dp;
            if (w > max) p.setTextSize(size * max / w);
            p.setColor(isLock || down && k.type == MOD ? c.onAccent : k.code == 0x2C && k.type == CODE ? c.dim : c.text);
            g.drawText(s, q.centerX(), q.centerY() - (p.ascent() + p.descent()) / 2, p);
            if (k.type == CHAR && k.label == null && k.lo != k.up && !Character.isLetter(k.up) && !shift && q.height() > 34 * dp) {
                p.setTextSize(10 * dp);
                p.setColor(c.dim);
                g.drawText(String.valueOf(k.up), q.right - 7 * dp, q.top + 12 * dp, p);
            }
        }
    }

    /** Kreis mit vier Pfeilen. */
    private void drawCursor(Canvas g, float x, float y, float r) {
        r = Math.min(r, 15 * dp);
        p.setColor(c.text);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(1.6f * dp);
        g.drawCircle(x, y, r, p);
        p.setStyle(Paint.Style.FILL);
        float tip = r * 0.78f, base = r * 0.36f, half = r * 0.3f;
        android.graphics.Path a = new android.graphics.Path();
        for (int d = 0; d < 4; d++) {
            int dx = d == 0 ? 1 : d == 1 ? -1 : 0, dy = d == 2 ? 1 : d == 3 ? -1 : 0;
            a.moveTo(x + dx * tip, y + dy * tip);
            a.lineTo(x + dx * base - dy * half, y + dy * base + dx * half);
            a.lineTo(x + dx * base + dy * half, y + dy * base - dx * half);
            a.close();
        }
        g.drawPath(a, p);
    }
}
