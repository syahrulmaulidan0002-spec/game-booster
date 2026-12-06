package com.gameboost.app;

import android.content.Context;
import android.content.res.Configuration;

/** Tema aplikasi: ikuti sistem, terang, atau gelap. Dipasang lewat attachBaseContext tiap halaman. */
final class Tone {

    static final String KEY = "theme";   // 0 = ikuti sistem, 1 = terang, 2 = gelap
    static boolean dark = true;

    private Tone() {}

    static int mode(Context c) {
        return Math.max(0, Math.min(2, Prefs.get(c).getInt(KEY, 0)));
    }

    /** Apakah tema sekarang (menurut pilihan dan sistem) gelap. Dipakai untuk menyegarkan halaman yang terbuka. */
    static boolean wantDark(Context app) {
        Configuration cur = app.getResources().getConfiguration();
        boolean sysDark = (cur.uiMode & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
        int m = mode(app);
        return m == 2 || (m == 0 && sysDark);
    }

    /** Halaman biasa: mengikuti pilihan pengguna. */
    static Context wrap(Context base) {
        return apply(base, false);
    }

    /** Halaman yang desainnya memang gelap (detail sesi). */
    static Context wrapDark(Context base) {
        return apply(base, true);
    }

    private static Context apply(Context base, boolean forceDark) {
        Configuration cur = base.getResources().getConfiguration();
        boolean sysDark = (cur.uiMode & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
        int m = mode(base);
        boolean d = forceDark || m == 2 || (m == 0 && sysDark);
        dark = d;
        Ui.TEXT = d ? 0xFFFFFFFF : 0xFF15181F;
        Ui.MUTED = d ? 0x8CFFFFFF : 0x99151821;
        Configuration cfg = new Configuration(cur);
        cfg.uiMode = (cfg.uiMode & ~Configuration.UI_MODE_NIGHT_MASK)
                | (d ? Configuration.UI_MODE_NIGHT_YES : Configuration.UI_MODE_NIGHT_NO);
        return base.createConfigurationContext(cfg);
    }
}
