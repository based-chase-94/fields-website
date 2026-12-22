package com.fieldsbowls.boards;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.SystemClock;

/** Which board this box shows, and the alarm that brings the app back if it is closed. */
final class Boards {
    static final String BASE = "https://fieldsbowls.com/screens/7upeczte/";

    // Same order as the TVs on the wall, left to right.
    static final String[] NAMES = {
        "House Bowls  (left TV)",
        "Grain Bowls + Grow Your Own  (centre TV)",
        "Proteins + Upgrades  (right TV)",
    };
    static final String[] SLUGS = { "house-bowls", "grow-your-own", "proteins-upgrades" };

    private static final String PREFS = "board";
    private static final String KEY_URL = "url";

    private Boards() {}

    static String url(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_URL, null);
    }

    static void setUrl(Context c, String url) {
        SharedPreferences.Editor e = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit();
        e.putString(KEY_URL, url);
        // commit, not apply: a power cut right after choosing must not lose the choice.
        e.commit();
    }

    static String urlFor(String slug) {
        return BASE + slug + "/";
    }

    /** Index of the built-in board this URL shows, or -1 for a custom URL. */
    static int indexOf(String url) {
        if (url == null) return -1;
        for (int i = 0; i < SLUGS.length; i++) {
            if (url.startsWith(urlFor(SLUGS[i]))) return i;
        }
        return -1;
    }

    // ---- relaunch: if the app stops being on screen (Home pressed, another app opened),
    // an alarm brings it back. The alarm goes to StartReceiver rather than straight to the
    // activity, because Android 14 is stricter about activities started from a PendingIntent.

    private static PendingIntent relaunchIntent(Context c) {
        Intent i = new Intent(c, StartReceiver.class).setAction(StartReceiver.ACTION_RELAUNCH);
        return PendingIntent.getBroadcast(c, 0, i,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    static void scheduleRelaunch(Context c, long delayMs) {
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        // Not a wakeup alarm: when the TV is switched off and the box sleeps, this waits
        // until it wakes, and by then the app is usually on screen again anyway.
        am.set(AlarmManager.ELAPSED_REALTIME, SystemClock.elapsedRealtime() + delayMs,
                relaunchIntent(c));
    }

    static void cancelRelaunch(Context c) {
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        am.cancel(relaunchIntent(c));
    }
}
