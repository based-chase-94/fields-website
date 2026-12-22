# Fields Boards (the TV box app)

A small Android TV app that replaces XOGO. One box per TV (onn 4K Pro), each showing one
board from `site/screens/` full screen. The page does the real work (scaling, the grass
loop, menu updates, the offline copy); the app only opens it and keeps it open:

- **Opens by itself** when the box starts, so a power cut fixes itself once power is back.
- **Comes back** 2 minutes after someone leaves it with Home.
- **Keeps the screen awake** while it runs, so the box's screensaver never covers the board.
- **No internet at start:** waits up to 20 s for Wi-Fi, then loads. Once a board has loaded
  once, the page's service worker serves it offline. Before that, it shows a small
  "Waiting for the internet" line and retries every 15 s.
- **Renderer crash:** starts a fresh page instead of closing.
- **Any remote button** (OK, arrows, Back) opens the picker: which board this TV shows, and
  "Exit for an hour" for getting into the box's settings. It closes itself after 30 s.

## Setting up a box

You need `adb` on the Mac (`brew install android-platform-tools`) and the box on the same
Wi-Fi as the Mac.

1. On the box: Settings → System → About → click **Android TV OS build** 7 times. Then
   Settings → System → Developer options → turn on **USB debugging** (on some builds,
   **Wireless debugging**: it shows a pairing code and port, then
   `adb pair <ip>:<pairing port>` first).
2. Find the box's IP (Settings → Network & Internet → your Wi-Fi), then
   `adb connect <ip>` (or `<ip>:<port>` with Wireless debugging) and accept the prompt on
   the TV.
3. `adb install -r fields-boards.apk`
4. `adb shell appops set com.fieldsbowls.boards SYSTEM_ALERT_WINDOW allow`
   — lets it open itself after a restart. Without it, everything else works but someone
   has to open the app after each power cut. The picker says which state it is in.
5. Open **Fields Boards** from the apps row and pick the board, or from the Mac:
   `adb shell am start -n com.fieldsbowls.boards/.BoardActivity --es board house-bowls`
   (`grow-your-own`, `proteins-upgrades`). `--es url https://…` shows any other https page.
6. Box settings: Settings → System → Power & Energy → set the display/sleep timers to
   **Never** where offered. Turn **HDMI-CEC** on (Display & Sound) so the box sleeps and
   wakes with the TV.
7. Unplug the box's power, plug it back in, and check the board comes back by itself.

Updating: build with a higher `versionCode` in `AndroidManifest.xml`, then step 3 again.
It reopens by itself after the update.

`chrome://inspect` on the Mac (with the box connected over adb) shows the page's console.

## Building

`bash player/build.sh` (see the top of it for the packages and key). The signing key is not in this
repo: it is in the project's files, under `board-player/signing/`. Updates **must** be
signed with that same key, or Android refuses to install them over the existing app; losing
it means uninstalling and setting up each box again.
