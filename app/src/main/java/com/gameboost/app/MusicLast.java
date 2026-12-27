package com.gameboost.app;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;

import java.io.File;
import java.io.FileOutputStream;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Lagu terakhir yang terbaca dari tiap aplikasi musik (judul, artis, sampul), disimpan di HP
 * supaya panel tetap menampilkannya saat tidak ada lagu yang diputar.
 */
final class MusicLast {

    static final class Last {
        String title = "", artist = "";
        long dur;
        Bitmap cover;
        int[] pal;
    }

    private static final Map<String, Last> cache = new HashMap<>();
    private static final String SEP = "\u0001";
    /** Semua tulis dan hapus file sampul lewat satu thread supaya tidak saling menimpa. */
    private static final ExecutorService io = Executors.newSingleThreadExecutor();

    private MusicLast() {}

    private static String key(String pkg) {
        return "ml_" + pkg;
    }

    private static File file(Context c, String pkg) {
        return new File(c.getFilesDir(), "mcover_" + pkg.replaceAll("[^A-Za-z0-9._]", "_") + ".jpg");
    }

    /** Lagu terakhir aplikasi ini, atau null bila belum pernah terbaca. Thread utama. */
    static synchronized Last get(Context c, String pkg) {
        if (pkg == null || pkg.isEmpty()) return null;
        Last l = cache.get(pkg);
        if (l != null) return l;
        String raw = Prefs.get(c).getString(key(pkg), "");
        if (raw.isEmpty()) return null;
        String[] p = raw.split(SEP, -1);
        if (p.length < 3 || p[0].isEmpty()) return null;
        l = new Last();
        l.title = p[0];
        l.artist = p[1];
        try {
            l.dur = Long.parseLong(p[2]);
        } catch (NumberFormatException ignored) {
        }
        try {
            File f = file(c, pkg);
            if (f.exists()) l.cover = BitmapFactory.decodeFile(f.getAbsolutePath());
        } catch (Throwable ignored) {
        }
        if (l.cover != null) l.pal = MusicWatcher.paletteOf(l.cover);
        cache.put(pkg, l);
        return l;
    }

    /** Simpan lagu yang sedang terbaca. Sampul ditulis di thread lain, hanya bila berubah. */
    static synchronized void save(final Context c, final String pkg, String title, String artist, long dur,
                                  final Bitmap cover) {
        if (pkg == null || pkg.isEmpty() || title == null || title.isEmpty()) return;
        Last old = cache.get(pkg);
        boolean same = old != null && old.title.equals(title) && old.artist.equals(artist) && old.dur == dur;
        Last l = new Last();
        l.title = title;
        l.artist = artist == null ? "" : artist;
        l.dur = dur;
        // sampul lagu yang sama tetap dipakai bila sampul baru belum datang
        l.cover = cover != null ? cover : (same && old != null ? old.cover : null);
        l.pal = cover != null ? MusicWatcher.paletteOf(cover) : (same && old != null ? old.pal : null);
        boolean newCover = cover != null && (old == null || old.cover != cover);
        cache.put(pkg, l);
        if (!same) {
            Prefs.get(c).edit().putString(key(pkg), l.title + SEP + l.artist + SEP + l.dur).apply();
        }
        if (newCover) {
            final Context app = c.getApplicationContext();
            io.execute(new Runnable() {
                @Override public void run() {
                    FileOutputStream out = null;
                    try {
                        out = new FileOutputStream(file(app, pkg));
                        cover.compress(Bitmap.CompressFormat.JPEG, 88, out);
                    } catch (Throwable ignored) {
                    } finally {
                        try {
                            if (out != null) out.close();
                        } catch (Throwable ignored) {
                        }
                    }
                }
            });
        } else if (!same && cover == null) {
            final File f = file(c, pkg);
            io.execute(new Runnable() {
                @Override public void run() {
                    try {
                        f.delete();          // lagu baru tanpa sampul: jangan pakai sampul lagu lama
                    } catch (Throwable ignored) {
                    }
                }
            });
        }
    }
}
