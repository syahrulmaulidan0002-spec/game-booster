package com.gameboost.app;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.drawable.Drawable;
import android.os.SystemClock;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/** Daftar aplikasi musik yang terpasang di HP, dan aplikasi musik pilihan. */
final class MusicApps {

    static final class App {
        String pkg = "", name = "";
        Drawable icon;
        private Bitmap bmp;

        /** Ikon sebagai bitmap persegi (untuk bulatan di header). */
        Bitmap bitmap() {
            if (bmp != null || icon == null) return bmp;
            try {
                int s = 96;
                Bitmap b = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888);
                Canvas cv = new Canvas(b);
                icon.setBounds(0, 0, s, s);
                icon.draw(cv);
                bmp = b;
            } catch (Throwable ignored) {
            }
            return bmp;
        }
    }

    /** Urutan ini juga urutan tampil: aplikasi yang paling umum didahulukan. */
    private static final String[] KNOWN = {
            "com.spotify.music",
            "com.google.android.apps.youtube.music",
            "com.samsung.android.app.music",
            "com.sec.android.app.music",
            "com.miui.player",
            "com.apple.android.music",
            "deezer.android.app",
            "com.soundcloud.android",
            "com.aspiro.tidal",
            "com.amazon.mp3",
            "com.maxmpz.audioplayer",
            "in.krosbits.musicolet",
            "org.videolan.vlc",
            "com.google.android.music"
    };

    private static final String[] SKIP = {
            "com.google.android.googlequicksearchbox", "com.google.android.projection.gearhead",
            "com.google.android.youtube", "com.android.systemui", "android", "com.google.android.gms",
            "com.google.android.apps.googleassistant", "com.google.android.apps.mediashell"
    };

    private static final int MAX_APPS = 5;
    private static final long TTL_MS = 30000;

    private static List<App> cache;
    private static long cacheAt;

    private MusicApps() {}

    static synchronized void invalidate() {
        cache = null;
    }

    private static boolean skip(String pkg) {
        for (String s : SKIP) if (s.equals(pkg)) return true;
        return false;
    }

    private static void add(Context c, PackageManager pm, List<App> out, String pkg) {
        if (pkg == null || pkg.equals(c.getPackageName()) || skip(pkg)) return;
        for (App a : out) if (a.pkg.equals(pkg)) return;
        if (pm.getLaunchIntentForPackage(pkg) == null) return;
        try {
            App a = new App();
            a.pkg = pkg;
            a.name = String.valueOf(pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)));
            a.icon = pm.getApplicationIcon(pkg);
            out.add(a);
        } catch (Throwable ignored) {
        }
    }

    /** Aplikasi musik terpasang (paling banyak 5), yang umum lebih dulu. Hasil disimpan sebentar. */
    static synchronized List<App> installed(Context c) {
        long now = SystemClock.elapsedRealtime();
        if (cache != null && now - cacheAt < TTL_MS) return cache;
        PackageManager pm = c.getPackageManager();
        List<App> out = new ArrayList<>();
        try {
            for (String k : KNOWN) add(c, pm, out, k);
            Intent music = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_MUSIC);
            List<ResolveInfo> r = pm.queryIntentActivities(music, 0);
            if (r != null) for (ResolveInfo ri : r) if (ri.activityInfo != null) add(c, pm, out, ri.activityInfo.packageName);
            List<ResolveInfo> s = pm.queryIntentServices(new Intent("android.media.browse.MediaBrowserService"), 0);
            if (s != null) for (ResolveInfo ri : s) if (ri.serviceInfo != null) add(c, pm, out, ri.serviceInfo.packageName);
        } catch (Throwable ignored) {
        }
        final List<String> order = new ArrayList<>();
        Collections.addAll(order, KNOWN);
        Collections.sort(out, new Comparator<App>() {
            @Override public int compare(App a, App b) {
                int ia = order.indexOf(a.pkg), ib = order.indexOf(b.pkg);
                if (ia < 0) ia = 999;
                if (ib < 0) ib = 999;
                if (ia != ib) return ia - ib;
                return a.name.compareToIgnoreCase(b.name);
            }
        });
        if (out.size() > MAX_APPS) out = new ArrayList<>(out.subList(0, MAX_APPS));
        cache = out;
        cacheAt = now;
        return out;
    }

    static App find(Context c, String pkg) {
        if (pkg == null) return null;
        for (App a : installed(c)) if (a.pkg.equals(pkg)) return a;
        return null;
    }

    private static final String K_APP = "music_app";

    /** Aplikasi musik pilihan: yang terakhir dipakai, kalau tidak ada yang pertama dari daftar. */
    static String selected(Context c) {
        List<App> l = installed(c);
        if (l.isEmpty()) return "";
        String p = Prefs.get(c).getString(K_APP, "");
        for (App a : l) if (a.pkg.equals(p)) return p;
        return l.get(0).pkg;
    }

    static void select(Context c, String pkg) {
        if (pkg == null || pkg.isEmpty() || pkg.equals(c.getPackageName())) return;
        if (!pkg.equals(Prefs.get(c).getString(K_APP, ""))) Prefs.get(c).edit().putString(K_APP, pkg).apply();
    }

    /** Buka aplikasinya di depan. */
    static boolean open(Context c, String pkg) {
        try {
            Intent i = c.getPackageManager().getLaunchIntentForPackage(pkg);
            if (i == null) return false;
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            c.startActivity(i);
            return true;
        } catch (Throwable e) {
            return false;
        }
    }
}
