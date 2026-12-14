package com.gameboost.app;

import android.content.Context;

/** Penyimpan setelan peringatan waktu (pasangan WaktuPrefs yang hanya membaca). */
final class WaktuSet {

    private WaktuSet() {}

    static void setOn(Context c, boolean v) {
        Prefs.get(c).edit().putBoolean(WaktuPrefs.ON, v).apply();
    }

    /** Batas main per sesi, menit; dibulatkan ke kelipatan 5 dan dijaga di 15 sampai 180. */
    static int setLim(Context c, int v) {
        int r = Math.max(15, Math.min(180, Math.round(v / 5f) * 5));
        Prefs.get(c).edit().putInt(WaktuPrefs.LIM, r).apply();
        return r;
    }

    static void setRepeat(Context c, int v) {
        Prefs.get(c).edit().putInt(WaktuPrefs.REPEAT, v).apply();
    }

    static void setJeda(Context c, int v) {
        Prefs.get(c).edit().putInt(WaktuPrefs.JEDA, v).apply();
    }

    static void setBrk(Context c, int v) {
        Prefs.get(c).edit().putInt(WaktuPrefs.BRK, v).apply();
    }

    static void setCard(Context c, boolean v) {
        Prefs.get(c).edit().putBoolean(WaktuPrefs.CARD, v).apply();
    }

    static void setNotif(Context c, boolean v) {
        Prefs.get(c).edit().putBoolean(WaktuPrefs.NOTIF, v).apply();
    }
}
