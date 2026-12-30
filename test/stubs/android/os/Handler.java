package android.os;
public class Handler { private final Looper l; public Handler(Looper l) { this.l = l; }
    public boolean post(Runnable r) { return postDelayed(r, 0); }
    public boolean postDelayed(Runnable r, long ms) { l.x.schedule(() -> { try { r.run(); } catch (Throwable t) { t.printStackTrace(); } }, ms, java.util.concurrent.TimeUnit.MILLISECONDS); return true; } }
