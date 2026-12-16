package com.gameboost.app;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioManager;
import android.media.SoundPool;
import android.util.SparseIntArray;

/**
 * Suara antarmuka (klik, tab, saklar, berhasil, peringatan, boost, siap, istirahat, tik).
 * Rekaman: Kenney "Interface Sounds" (CC0). Diputar lewat SoundPool agar tanpa jeda.
 * Mati bila saklar "Suara" di Pengaturan dimatikan, dan diam saat HP mode senyap atau getar
 * (kecuali pengingat istirahat, yang memakai {@code force}).
 */
final class Sfx {

    static final int CLICK = 0, TAB = 1, ON = 2, OFF = 3, OK = 4, WARN = 5, BOOST = 6, READY = 7, REST = 8, TICK = 9;
    static final String PREF = "sfx";

    private static final int[] RES = {R.raw.snd_click, R.raw.snd_tab, R.raw.snd_on, R.raw.snd_off, R.raw.snd_ok,
            R.raw.snd_warn, R.raw.snd_boost, R.raw.snd_ready, R.raw.snd_rest, R.raw.snd_tick};
    private static final float[] VOL = {0.55f, 0.6f, 0.7f, 0.6f, 0.8f, 0.8f, 0.8f, 0.8f, 0.9f, 0.35f};

    private static SoundPool pool;
    private static final int[] ids = new int[RES.length];
    private static final SparseIntArray loaded = new SparseIntArray();   // sampleId -> 1 bila siap
    private static long lastAt;
    private static int lastWhich = -1;

    private Sfx() {}

    private static synchronized void init(Context c) {
        if (pool != null) return;
        Context app = c.getApplicationContext();
        AudioAttributes aa = new AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build();
        SoundPool p = new SoundPool.Builder().setMaxStreams(4).setAudioAttributes(aa).build();
        p.setOnLoadCompleteListener(new SoundPool.OnLoadCompleteListener() {
            @Override public void onLoadComplete(SoundPool sp, int sampleId, int status) {
                if (status == 0) synchronized (Sfx.class) { loaded.put(sampleId, 1); }
            }
        });
        for (int i = 0; i < RES.length; i++) ids[i] = p.load(app, RES[i], 1);
        pool = p;
    }

    /** Muat suara lebih awal (dipanggil dari halaman utama) supaya ketukan pertama sudah berbunyi. */
    static void warmUp(Context c) {
        try { init(c); } catch (Throwable ignored) { }
    }

    static void play(Context c, int which) {
        play(c, which, false);
    }

    /** force = tetap berbunyi saat mode senyap (hanya bila saklar Suara menyala). */
    static void play(Context c, int which, boolean force) {
        try {
            if (c == null || which < 0 || which >= RES.length) return;
            if (!Prefs.get(c).getBoolean(PREF, true)) return;
            if (!force) {
                AudioManager am = (AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
                if (am != null && am.getRingerMode() != AudioManager.RINGER_MODE_NORMAL) return;
            }
            long now = android.os.SystemClock.uptimeMillis();
            if (which == lastWhich && now - lastAt < 45) return;     // cegah dobel bunyi
            lastWhich = which;
            lastAt = now;
            init(c);
            int sid = ids[which];
            boolean ready;
            synchronized (Sfx.class) { ready = loaded.get(sid, 0) == 1; }
            if (!ready) return;
            pool.play(sid, VOL[which], VOL[which], 1, 0, 1f);
        } catch (Throwable ignored) {
            // suara tidak boleh membuat aplikasi berhenti
        }
    }
}
