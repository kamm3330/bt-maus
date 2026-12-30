package de.btmaus;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import java.util.Collections;

/** Mauspad: Mitte = Zeiger, je 20 % am linken und rechten Rand = Maustasten (oben links, unten rechts) mit Halten-Feld. */
final class PadView extends View {
    private static final int NONE = 0, MOVE = 1, BTN_L = 2, BTN_R = 3, LOCK_L = 4, LOCK_R = 5;

    private final Link link;
    private final Skin c;
    private final float dp;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF[] btn = new RectF[8];    // je Seite: Links, Halten links, Halten rechts, Rechts
    private final int[] btnRole = {BTN_L, LOCK_L, LOCK_R, BTN_R, BTN_L, LOCK_L, LOCK_R, BTN_R};

    private final int[] role = new int[32];
    private final float[] lx = new float[32], ly = new float[32];
    private int locked;                  // dauerhaft gehaltene Tasten
    private int sent;                    // zuletzt gemeldeter Tastenstand
    private int click;                   // Taste eines laufenden Tipp-Klicks
    // Fingergeste in der Mitte
    private int fingers, maxFingers;
    private boolean moved, scrolling;
    private long downAt, lastAt;
    private float startX, startY, restX, restY, scrollX, scrollY;

    PadView(Context x, Link l, Skin s) {
        super(x);
        link = l;
        c = s;
        dp = getResources().getDisplayMetrics().density;
        for (int i = 0; i < 8; i++) btn[i] = new RectF();
        setContentDescription("Mauspad");
    }

    @Override protected void onSizeChanged(int w, int h, int ow, int oh) {
        float s = w * 0.2f, g = 2 * dp, half = h / 2f;
        for (int side = 0; side < 2; side++) {
            float x0 = side == 0 ? 0 : w - s, x1 = x0 + s;
            RectF a = btn[side * 4], la = btn[side * 4 + 1], lb = btn[side * 4 + 2], b = btn[side * 4 + 3];
            if (s > half * 1.1f) {        // quer: Halten-Feld neben die Taste, zur Mitte hin
                float k = s * 0.38f, m0 = side == 0 ? x1 - k : x0, b0 = side == 0 ? x0 : x0 + k;
                a.set(b0, 0, b0 + s - k, half);
                b.set(b0, half, b0 + s - k, h);
                la.set(m0, 0, m0 + k, half);
                lb.set(m0, half, m0 + k, h);
            } else {                      // hoch: Halten-Felder zwischen den Tasten
                float k = Math.min(half * 0.32f, 64 * dp);
                a.set(x0, 0, x1, half - k);
                la.set(x0, half - k, x1, half);
                lb.set(x0, half, x1, half + k);
                b.set(x0, half + k, x1, h);
            }
        }
        for (RectF r : btn) r.inset(g, g);
        // Zurück-Wischgeste soll die Maustasten am Rand nicht stören
        setSystemGestures(w, h);
    }

    private void setSystemGestures(int w, int h) {
        if (android.os.Build.VERSION.SDK_INT >= 29)
            setSystemGestureExclusionRects(Collections.singletonList(new Rect(0, 0, w, h)));
    }

    private int buttons() {
        int b = locked | click;
        for (int r : role) if (r == BTN_L) b |= Hid.LEFT; else if (r == BTN_R) b |= Hid.RIGHT;
        return b;
    }

    private void sync() {
        int b = buttons();
        if (b != sent) {
            sent = b;
            link.send(Hid.ID_MOUSE, Hid.mouse(b, 0, 0, 0, 0));
        }
        invalidate();
    }

    /** Alles loslassen (Verlassen, Trennen). */
    void reset() {
        java.util.Arrays.fill(role, NONE);
        locked = click = fingers = maxFingers = 0;
        scrolling = false;
        removeCallbacks(clickUp);
        sync();
    }

    private final Runnable clickUp = () -> { click = 0; sync(); };

    private void tapClick(int button) {
        if (locked != 0) return;          // sonst würde das Halten beendet
        if (click != 0) { removeCallbacks(clickUp); clickUp.run(); }
        click = button;
        sync();
        postDelayed(clickUp, 35);
        buzz();
    }

    private void buzz() { if (link.store.haptic()) performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP); }

    @Override public boolean onTouchEvent(MotionEvent e) {
        int i = e.getActionIndex(), id = e.getPointerId(i);
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
            case MotionEvent.ACTION_POINTER_DOWN:
                if (id < 32) down(id, e.getX(i), e.getY(i), e.getEventTime());
                return true;
            case MotionEvent.ACTION_MOVE:
                move(e);
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_POINTER_UP:
                if (id < 32) up(id, e.getEventTime());
                return true;
            case MotionEvent.ACTION_CANCEL:
                java.util.Arrays.fill(role, NONE);
                fingers = maxFingers = 0;
                sync();
                return true;
        }
        return false;
    }

    private void down(int id, float x, float y, long t) {
        lx[id] = x;
        ly[id] = y;
        for (int k = 0; k < 8; k++) {
            RectF r = btn[k];
            if (x < r.left - 2 * dp || x > r.right + 2 * dp || y < r.top - 2 * dp || y > r.bottom + 2 * dp) continue;
            int what = btnRole[k], bit = what == BTN_L || what == LOCK_L ? Hid.LEFT : Hid.RIGHT;
            if (what == LOCK_L || what == LOCK_R) {
                locked ^= bit;
                role[id] = what;
            } else if ((locked & bit) != 0) {
                locked &= ~bit;           // Tippen auf die gehaltene Taste löst sie
                role[id] = NONE;
            } else role[id] = what;
            buzz();
            sync();
            return;
        }
        role[id] = MOVE;
        fingers++;
        if (fingers == 1) {
            maxFingers = 1;
            moved = scrolling = false;
            downAt = lastAt = t;
            startX = x;
            startY = y;
            restX = restY = 0;
        } else {
            maxFingers = Math.max(maxFingers, fingers);
            scrolling = true;
            scrollX = scrollY = 0;
        }
    }

    private void up(int id, long t) {
        int r = role[id];
        role[id] = NONE;
        if (r != MOVE) { sync(); return; }
        fingers--;
        if (fingers > 0) return;
        if (!moved && t - downAt < 280 && link.store.tap())
            tapClick(maxFingers >= 2 ? Hid.RIGHT : Hid.LEFT);
        scrolling = false;
    }

    private void move(MotionEvent e) {
        float dx = 0, dy = 0;
        int n = 0;
        for (int i = 0; i < e.getPointerCount(); i++) {
            int id = e.getPointerId(i);
            if (id >= 32 || role[id] != MOVE) continue;
            float x = e.getX(i), y = e.getY(i);
            dx += x - lx[id];
            dy += y - ly[id];
            lx[id] = x;
            ly[id] = y;
            n++;
            if (n == 1 && !scrolling && !moved) {
                if (Math.hypot(x - startX, y - startY) < 5 * dp) {   // Zittern beim Tippen
                    lastAt = e.getEventTime();
                    return;
                }
                moved = true;
                return;
            }
        }
        if (n == 0) return;
        long t = e.getEventTime(), dt = Math.max(1, t - lastAt);
        lastAt = t;
        dx /= n * dp;
        dy /= n * dp;
        if (scrolling) {
            scroll(n >= 2 ? dx : 0, n >= 2 ? dy : 0);
            return;
        }
        // langsam = genau, schnell = weit
        double v = Math.hypot(dx, dy) / dt;
        double f = link.store.speed() / 5.0 * (0.9 + Math.min(2.4, v * 1.5));
        restX += dx * f;
        restY += dy * f;
        int ix = (int) restX, iy = (int) restY;
        if (ix == 0 && iy == 0) return;
        restX -= ix;
        restY -= iy;
        link.move(buttons(), ix, iy);
    }

    private void scroll(float dx, float dy) {
        scrollX += dx;
        scrollY += dy;
        if (!moved && Math.hypot(scrollX, scrollY) < 7) return;
        moved = true;
        int dir = link.store.natural() ? 1 : -1;
        int w = (int) (scrollY / 14), h = (int) (scrollX / 14);
        if (Math.abs(scrollY) > Math.abs(scrollX) * 1.5f) h = 0;
        if (w == 0 && h == 0) return;
        scrollY -= w * 14;
        scrollX -= h * 14;
        if (w != 0) scrollX = 0;
        link.send(Hid.ID_MOUSE, Hid.mouse(buttons(), 0, 0, w * dir, -h * dir));
    }

    @Override protected void onDraw(Canvas g) {
        int w = getWidth(), h = getHeight();
        float r = 10 * dp;
        p.setStyle(Paint.Style.FILL);
        p.setColor(c.pad);
        g.drawRoundRect(w * 0.2f + 2 * dp, 2 * dp, w * 0.8f - 2 * dp, h - 2 * dp, r, r, p);
        p.setTextAlign(Paint.Align.CENTER);
        p.setColor(c.dim);
        p.setTextSize(13 * dp);
        if (locked != 0) {
            p.setColor(c.warn);
            String s = locked == 3 ? "Beide Tasten gehalten" : locked == 1 ? "Linke Taste gehalten" : "Rechte Taste gehalten";
            g.drawText(s, w / 2f, h / 2f - 4 * dp, p);
            p.setTextSize(11.5f * dp);
            p.setColor(c.dim);
            g.drawText("Finger bewegen = ziehen", w / 2f, h / 2f + 14 * dp, p);
        } else {
            g.drawText("Mauspad", w / 2f, h / 2f - 4 * dp, p);
            p.setTextSize(11.5f * dp);
            g.drawText("zwei Finger = blättern", w / 2f, h / 2f + 14 * dp, p);
        }
        int b = buttons();
        for (int k = 0; k < 8; k++) {
            int what = btnRole[k];
            boolean left = what == BTN_L || what == LOCK_L, lock = what == LOCK_L || what == LOCK_R;
            int bit = left ? Hid.LEFT : Hid.RIGHT;
            boolean on = lock ? (locked & bit) != 0 : (b & bit) != 0;
            RectF q = btn[k];
            p.setColor(on ? c.accent : lock ? c.keySpecial : c.key);
            g.drawRoundRect(q, r, r, p);
            int ink = on ? c.onAccent : c.text;
            float cx = q.centerX(), cy = q.centerY();
            if (lock) {
                boolean text = q.height() > 44 * dp;
                drawLock(g, cx, text ? cy - 7 * dp : cy, ink, on);
                if (text) {
                    p.setColor(ink);
                    p.setTextSize(Math.min(11.5f * dp, q.width() / 5.2f));
                    g.drawText((left ? "L " : "R ") + (on ? "lösen" : "halten"), cx, cy + 16 * dp, p);
                }
            } else {
                p.setColor(ink);
                p.setTextSize(Math.min(15 * dp, q.width() / 4.2f));
                g.drawText(left ? "Links" : "Rechts", cx, cy + 5 * dp, p);
            }
        }
    }

    private void drawLock(Canvas g, float x, float y, int ink, boolean closed) {
        p.setColor(ink);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(1.8f * dp);
        Path a = new Path();
        float s = 4 * dp, lift = closed ? 0 : 2.5f * dp;
        a.moveTo(x - s, y - 1 * dp - lift + (closed ? 0 : lift));
        a.lineTo(x - s, y - 4 * dp - lift);
        a.arcTo(x - s, y - 8 * dp - lift, x + s, y - lift, 180, 180, false);
        if (closed) a.lineTo(x + s, y - 1 * dp);
        g.drawPath(a, p);
        p.setStyle(Paint.Style.FILL);
        g.drawRoundRect(x - 6.5f * dp, y - 1 * dp, x + 6.5f * dp, y + 8 * dp, 2 * dp, 2 * dp, p);
    }
}
