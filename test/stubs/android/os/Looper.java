package android.os;
public class Looper { final java.util.concurrent.ScheduledExecutorService x = java.util.concurrent.Executors.newSingleThreadScheduledExecutor(r -> { Thread t = new Thread(r); t.setDaemon(true); return t; });
    static final Looper MAIN = new Looper(); public static Looper getMainLooper() { return MAIN; } }
