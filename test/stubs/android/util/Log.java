package android.util;
public class Log { public static final int DEBUG = 3; public static boolean isLoggable(String t, int l) { return false; } public static int d(String t, String m) { return 0; } public static int i(String t, String m) { System.out.println("LOG " + m); return 0; } }
