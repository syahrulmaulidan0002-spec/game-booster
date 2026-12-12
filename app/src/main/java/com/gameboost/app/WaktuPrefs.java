package com.gameboost.app;

import android.content.Context;

/** Setelan peringatan waktu main. Memakai kunci lama "breakremind" dan "break_min" supaya setelan lama tetap berlaku. */
final class WaktuPrefs {

    static final String ON = "breakremind";
    static final String LIM = "break_min";
    static final String REPEAT = "tm_repeat";
    static final String JEDA = "tm_jeda";
    static final String BRK = "tm_brk";
    static final String CARD = "tm_card";
    static final String NOTIF = "tm_notif";

    private WaktuPrefs() {}

    static boolean on(Context c) {
        return Prefs.get(c).getBoolean(ON, true);
    }

    /** Batas main per sesi, menit (15 sampai 180, kelipatan 5). */
    static int lim(Context c) {
        int v = Prefs.get(c).getInt(LIM, 60);
        return Math.max(15, Math.min(180, v));
    }

    /** Jarak pengulangan bila peringatan dilewati, menit (10, 15, 30). */
    static int repeat(Context c) {
        return Prefs.get(c).getInt(REPEAT, 15);
    }

    /** Jeda sebelum tombol lanjut aktif, detik (0, 5, 10, 15). */
    static int jeda(Context c) {
        return Prefs.get(c).getInt(JEDA, 10);
    }

    /** Lama istirahat, menit (3, 5, 10). */
    static int brk(Context c) {
        return Prefs.get(c).getInt(BRK, 5);
    }

    static boolean card(Context c) {
        return Prefs.get(c).getBoolean(CARD, true);
    }

    static boolean notif(Context c) {
        return Prefs.get(c).getBoolean(NOTIF, true);
    }
}
