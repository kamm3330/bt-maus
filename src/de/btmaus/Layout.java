package de.btmaus;

/** Übersetzt Zeichen in Tastencodes – passend zu dem Tastaturlayout, das am Zielgerät eingestellt ist. */
final class Layout {
    /** Rückgabe-Bits: 0-7 Tastencode, 8-15 Umschalter, 16 = Tottaste (Leertaste hinterher). 0 = gibt es nicht. */
    static final int DEAD = 1 << 16;
    private static final int S = Hid.SHIFT << 8, G = Hid.ALTGR << 8;

    static int find(char c, boolean german) {
        if (c >= 'A' && c <= 'Z') return find((char) (c + 32), german) | S;
        if (c >= 'a' && c <= 'z') {
            if (german && c == 'y') c = 'z'; else if (german && c == 'z') c = 'y';
            return 4 + c - 'a';
        }
        if (c >= '1' && c <= '9') return 0x1E + c - '1';
        if (c == '0') return 0x27;
        if (c == ' ') return 0x2C;
        return german ? de(c) : us(c);
    }

    private static int digits(String shifted, char c) {
        int i = shifted.indexOf(c);
        return i < 0 ? 0 : (0x1E + i) | S;
    }

    private static int de(char c) {
        switch (c) {
            case 'ß': return 0x2D;
            case '?': return 0x2D | S;
            case '\\': return 0x2D | G;
            case '´': return 0x2E | DEAD;
            case '`': return 0x2E | S | DEAD;
            case 'ü': return 0x2F;
            case 'Ü': return 0x2F | S;
            case '+': return 0x30;
            case '*': return 0x30 | S;
            case '~': return 0x30 | G;
            case '#': return 0x31;
            case '\'': return 0x31 | S;
            case 'ö': return 0x33;
            case 'Ö': return 0x33 | S;
            case 'ä': return 0x34;
            case 'Ä': return 0x34 | S;
            case '^': return 0x35 | DEAD;
            case '°': return 0x35 | S;
            case ',': return 0x36;
            case ';': return 0x36 | S;
            case '.': return 0x37;
            case ':': return 0x37 | S;
            case '-': return 0x38;
            case '_': return 0x38 | S;
            case '<': return 0x64;
            case '>': return 0x64 | S;
            case '|': return 0x64 | G;
            case '²': return 0x1F | G;
            case '³': return 0x20 | G;
            case '{': return 0x24 | G;
            case '[': return 0x25 | G;
            case ']': return 0x26 | G;
            case '}': return 0x27 | G;
            case '@': return 0x14 | G;
            case '€': return 0x08 | G;
            case 'µ': return 0x10 | G;
        }
        return digits("!\"§$%&/()=", c);
    }

    private static int us(char c) {
        String plain = "-=[]\\", shift = "_+{}|";
        int i = plain.indexOf(c);
        if (i >= 0) return 0x2D + i;
        i = shift.indexOf(c);
        if (i >= 0) return (0x2D + i) | S;
        plain = ";'`,./";
        shift = ":\"~<>?";
        i = plain.indexOf(c);
        if (i >= 0) return 0x33 + i;
        i = shift.indexOf(c);
        if (i >= 0) return (0x33 + i) | S;
        return digits("!@#$%^&*()", c);
    }
}
