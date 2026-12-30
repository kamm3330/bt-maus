package de.btmaus;

import android.content.Context;
import android.content.res.Configuration;

/** Farben für helles und dunkles Design. */
final class Skin {
    final boolean dark;
    final int back, card, key, keySpecial, pressed, text, dim, accent, onAccent, line, pad, warn;

    Skin(boolean dark) {
        this.dark = dark;
        back = dark ? 0xFF14171C : 0xFFE9EDF2;
        card = dark ? 0xFF222730 : 0xFFFFFFFF;
        key = dark ? 0xFF2B313B : 0xFFFFFFFF;
        keySpecial = dark ? 0xFF20252D : 0xFFD3DAE3;
        pressed = dark ? 0xFF4A5466 : 0xFFB4C0CF;
        text = dark ? 0xFFF0F3F7 : 0xFF1A1F26;
        dim = dark ? 0xFF98A3B3 : 0xFF5A6675;
        accent = dark ? 0xFF4C94F0 : 0xFF1F66C7;
        onAccent = dark ? 0xFF08111E : 0xFFFFFFFF;
        line = dark ? 0xFF39414E : 0xFFC2CBD6;
        pad = dark ? 0xFF1B1F26 : 0xFFF8FAFC;
        warn = dark ? 0xFFF2B24A : 0xFFB35C00;
    }

    static Skin of(Context c, Store s) {
        int d = s.design();
        return new Skin(d == 2 || d == 0 && (c.getResources().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES);
    }
}
