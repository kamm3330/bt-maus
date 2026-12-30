# BT-Maus

**Deutsch** · [English](README.en.md)

Android-App, die Handy oder Tablet per Bluetooth als **Tastatur und Maus** anmeldet – für TV, PC oder Tablet.
Auf dem Zielgerät muss nichts installiert werden. Ab Android 9, ohne Root. Netzwerkzugriff braucht sie nur für Fernseher über WLAN.

**Download:** `BT-Maus.apk` unter [Releases](https://github.com/kamm3330/bt-maus/releases/latest). Oberfläche auf Deutsch.

## Koppeln

1. Am TV/PC die Bluetooth-Einstellungen öffnen („Neues Gerät“, „Zubehör koppeln“).
2. In der App **Neues Gerät koppeln**, dann entweder
   - **Weg 1:** Handy sichtbar machen und am TV/PC auswählen, oder
   - **Weg 2:** vom Handy aus suchen und das Gerät antippen. Bis Android 11 braucht die Suche Standort-Berechtigung und eingeschalteten Standort.
3. Auf beiden Geräten bestätigen. Danach steht das Gerät unter **Gespeicherte Geräte**.

War das Gerät schon früher ohne diese App gekoppelt, kennt es das Handy eventuell nicht als Tastatur:
Kopplung auf beiden Seiten löschen und neu koppeln.

### LG (webOS) und Samsung (Tizen) über WLAN

Nimmt der Fernseher das Handy nicht über Bluetooth an: **Neues Gerät koppeln → Fernseher über WLAN**, Gerät auswählen oder
IP-Adresse eingeben und die Abfrage am Fernseher bestätigen. F-Tasten und Strg/Alt/Win gibt es dort nicht, beim LG auch keinen Rechtsklick.

## Bedienen

| Bereich | Wirkung |
|---|---|
| Mitte | Zeiger bewegen, Tippen = Linksklick, zwei Finger = blättern, Tippen mit zwei Fingern = Rechtsklick |
| Rand links und rechts (je 20 %) | oben linke, unten rechte Maustaste |
| L halten / R halten | Maustaste bleibt gedrückt, bis man sie wieder antippt – zum Verschieben |
| ⇧ Strg Alt | einmal tippen = nächste Taste, zweimal = bleibt fest |
| Win | kurz = Win-Taste, lang = bleibt gedrückt |
| ◁ ○ neben Esc | Zurück und Home (Android) |
| Kreis mit Pfeilen (unten links) | Cursor-Feld: Pfeile, Return, Zurück, Esc, Bild ↑/↓ |
| #+= / Fn / TV / A | Sonderzeichen (oben rechts) / F-Tasten / Fernbedienung / Android-Tasten |

Sind Y und Z vertauscht, unter „Mehr“ das Tastaturlayout des Zielgeräts auf Englisch (US) stellen.

## Bauen

Der Signaturschlüssel liegt nicht im Repository; fehlt er, erzeugt das Skript einen eigenen. Eine selbst gebaute APK lässt sich deshalb
nicht über die aus den Releases installieren (vorher deinstallieren).

`./build.sh` (Android-SDK 35, JDK 11+, kein Gradle). Prüfung ohne Handy: `python3 test/hid_test.py`

MIT-Lizenz, siehe [LICENSE](LICENSE).
