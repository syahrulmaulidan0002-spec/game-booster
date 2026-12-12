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

    /**
     * Samakan warna teks global dengan tema halaman ini. Wajib dipanggil di onResume: halaman lain (misalnya detail sesi
     * yang selalu gelap) mengubah nilai statis ini, dan tanpa ini Catatan kembali dengan teks putih di latar terang.
     */
    static void sync(Context c) {
        boolean d = (c.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
        dark = d;
        Ui.TEXT = d ? 0xFFF2F6FF : 0xFF0E1B33;
        Ui.MUTED = d ? 0xFF9DB0D3 : 0xFF5B6B86;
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
        Ui.TEXT = d ? 0xFFF2F6FF : 0xFF0E1B33;
        Ui.MUTED = d ? 0xFF9DB0D3 : 0xFF5B6B86;
        Configuration cfg = new Configuration(cur);
        cfg.uiMode = (cfg.uiMode & ~Configuration.UI_MODE_NIGHT_MASK)
                | (d ? Configuration.UI_MODE_NIGHT_YES : Configuration.UI_MODE_NIGHT_NO);
        return base.createConfigurationContext(cfg);
    }
}
