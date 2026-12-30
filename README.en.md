# BT-Maus

[Deutsch](README.md) · **English**

Android app that makes your phone or tablet show up as a Bluetooth **keyboard and mouse** – for a TV, PC or tablet.
Nothing has to be installed on the target device. Android 9 or newer, no root. Network access is only used for TVs over Wi-Fi.

**Download:** `BT-Maus.apk` from [Releases](https://github.com/kamm3330/bt-maus/releases/latest). The user interface is in German;
the German button names are given below.

## Pairing

1. Open the Bluetooth settings on the TV/PC ("New device", "Pair accessory").
2. In the app choose **Neues Gerät koppeln** (pair new device), then either
   - **Way 1:** make the phone visible and select it on the TV/PC, or
   - **Way 2:** search from the phone and tap the device. Up to Android 11 the search needs the location permission and location switched on.
3. Confirm on both devices. Afterwards the device is listed under **Gespeicherte Geräte** (saved devices).

If the device had already been paired without this app, it may not know the phone as a keyboard:
remove the pairing on both sides and pair again.

### LG (webOS) and Samsung (Tizen) over Wi-Fi

If the TV does not accept the phone over Bluetooth: **Neues Gerät koppeln → Fernseher über WLAN** (TV over Wi-Fi), select the device or
enter its IP address and confirm the prompt on the TV. F keys and Ctrl/Alt/Win do not exist there, and LG has no right click either.

## Controls

| Area | Effect |
|---|---|
| Centre | move the pointer, tap = left click, two fingers = scroll, two-finger tap = right click |
| Left and right edge (20 % each) | upper part left, lower part right mouse button |
| L halten / R halten (hold) | the button stays pressed until tapped again – for dragging |
| ⇧ Strg (Ctrl) Alt | tap once = for the next key, twice = locked |
| Win | short = Win key, long = stays pressed |
| ◁ ○ next to Esc | Back and Home (Android) |
| Circle with arrows (bottom left) | cursor pad: arrows, Return, Back, Esc, Page up/down |
| #+= / Fn / TV / A | special characters (top right) / F keys / remote control / Android keys |

If Y and Z are swapped, set the keyboard layout of the target device to English (US) under "Mehr" (more).

## Building

The signing key is not part of the repository; if it is missing, the script creates one. An APK you built yourself therefore cannot be
installed over the one from the releases (uninstall first).

`./build.sh` (Android SDK 35, JDK 11+, no Gradle). Check without a phone: `python3 test/hid_test.py`

MIT licence, see [LICENSE](LICENSE).
