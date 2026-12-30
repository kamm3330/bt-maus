package de.btmaus;
/** Gibt HID-Beschreibung und Tastencodes aus – für test/hid_test.py */
public class Dump {
    public static void main(String[] a) {
        StringBuilder s = new StringBuilder();
        for (byte b : Hid.descriptor()) s.append(String.format("%02x", b));
        System.out.println("D " + s);
        String all = "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789\u00df\u00e4\u00f6\u00fc\u00c4\u00d6\u00dc!\"\u00a7$%&/()=?\u00b0@\u20ac#+-*[]{}<>|\\';:_~^`\u00b4,. \u00b2\u00b3\u00b5";
        for (char c : all.toCharArray())
            for (int g = 0; g < 2; g++) System.out.println("C " + (int) c + " " + (g == 1 ? "de" : "us") + " " + Layout.find(c, g == 1));
    }
}
