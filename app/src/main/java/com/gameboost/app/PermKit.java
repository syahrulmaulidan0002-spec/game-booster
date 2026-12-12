package com.gameboost.app;

import android.Manifest;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.provider.Settings;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/**
 * Semua izin yang dipakai GameBoost di satu tempat: nama, penjelasan, cara mengecek, dan cara memintanya.
 * Pola minta izin sama di mana-mana: lembar penjelasan, lalu Setelan Android sungguhan (atau dialog sistem),
 * lalu kembali ke GameBoost yang menyegarkan tampilannya sendiri lewat {@link #resume(Activity)}.
 */
final class PermKit {

    static final String OVERLAY = "overlay";
    static final String DND = "dnd";
    static final String NOTIF_ACCESS = "notifAccess";
    static final String USAGE = "usage";
    static final String POST_NOTIF = "postNotif";
    static final String BATTERY = "battery";
    static final String SHIZUKU = "shizuku";
    static final String MIC = "mic";

    /** Urutan tampil di pemasangan dan Pengaturan (mikrofon diminta saat dipakai, tidak di daftar). */
    static final String[] ORDER = {OVERLAY, DND, NOTIF_ACCESS, USAGE, POST_NOTIF, BATTERY, SHIZUKU};

    static final int REQ_NOTIF = 31, REQ_MIC = 32;

    static final class Info {
        final String id, title, desc;
        final int icon, color;
        /** true = dialog sistem langsung (tanpa lembar penjelasan). */
        final boolean dialog;
        /** true = halaman panduan Shizuku. */
        final boolean guide;

        Info(String id, String title, String desc, int icon, int color, boolean dialog, boolean guide) {
            this.id = id;
            this.title = title;
            this.desc = desc;
            this.icon = icon;
            this.color = color;
            this.dialog = dialog;
            this.guide = guide;
        }
    }

    private static final Info[] INFOS = {
            new Info(OVERLAY, "Jendela mengambang", "Menampilkan panel CPU dan kartu peringatan di atas game.",
                    R.drawable.dz_panel, 0xFF1E7CF2, false, false),
            new Info(DND, "Akses Jangan Ganggu", "Membisukan telepon dan pesan selama main.",
                    R.drawable.dz_moon, 0xFF5E5CE6, false, false),
            new Info(NOTIF_ACCESS, "Akses notifikasi", "Menahan dan mencatat notifikasi selama main.",
                    R.drawable.dz_bell, 0xFFE5484D, false, false),
            new Info(USAGE, "Akses penggunaan", "Mengenali game yang dibuka agar mode game menyala sendiri.",
                    R.drawable.dz_chart, 0xFF7C5CFF, false, false),
            new Info(POST_NOTIF, "Notifikasi", "Mengirim pengingat istirahat lewat notifikasi.",
                    R.drawable.dz_bell, 0xFF12A15F, true, false),
            new Info(BATTERY, "Tanpa batasan baterai", "Mencegah sistem mematikan GameBoost saat main lama.",
                    R.drawable.dz_battery, 0xFF12A15F, true, false),
            new Info(SHIZUKU, "Shizuku", "Dipakai untuk membekukan aplikasi dan mengatur layar, tanpa root.",
                    R.drawable.dz_bolt, 0xFF0A9CC4, false, true),
            new Info(MIC, "Mikrofon", "Merekam suara dari mikrofon saat rekam layar.",
                    R.drawable.dz_mic, 0xFFE5484D, true, false)
    };

    private PermKit() {}

    static Info info(String id) {
        for (Info i : INFOS) if (i.id.equals(id)) return i;
        return INFOS[0];
    }

    // ---------------------------------------------------------------- status

    static boolean has(Context c, String id) {
        switch (id) {
            case OVERLAY: return PermHelper.canOverlay(c);
            case DND: return Build.VERSION.SDK_INT < 23 || GameBooster.hasDndAccess(c);
            case NOTIF_ACCESS: return GameNotifService.isEnabled(c);
            case USAGE: return PermHelper.hasUsageAccess(c);
            case POST_NOTIF: return PermHelper.hasNotifPerm(c);
            case BATTERY: return PermHelper.ignoresBatteryOpt(c);
            case SHIZUKU: return ShizukuHelper.granted();
            case MIC: return Build.VERSION.SDK_INT < 23
                    || c.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED;
            default: return true;
        }
    }

    static int countGranted(Context c) {
        int n = 0;
        for (String k : ORDER) if (has(c, k)) n++;
        return n;
    }

    /** Izin yang dibutuhkan fitur dengan kunci setelan ini, atau null bila tidak perlu izin. */
    static String need(String prefKey) {
        switch (prefKey) {
            case "freeze":
            case "netfocus":
            case "perf":
            case "downscale":
            case "vivid":
                return SHIZUKU;
            case "dnd": return DND;
            case "notif": return NOTIF_ACCESS;
            case "overlay":
            case "panel_left":
                return OVERLAY;
            case "auto": return USAGE;
            default: return null;
        }
    }

    /** Fitur nyala menurut pilihan pengguna dan izinnya sudah ada (efek nyata). */
    static boolean effective(Context c, String prefKey) {
        if (!Prefs.flag(c, prefKey)) return false;
        String n = need(prefKey);
        return n == null || has(c, n);
    }

    /** Fitur dipilih nyala tetapi izinnya belum ada. */
    static boolean blocked(Context c, String prefKey) {
        String n = need(prefKey);
        return n != null && Prefs.flag(c, prefKey) && !has(c, n);
    }

    private static final String[] FEATURE_KEYS = {"freeze", "netfocus", "perf", "downscale", "dnd", "notif",
            "overlay", "panel_left", "auto"};

    /** Izin yang masih kurang untuk fitur yang sedang dinyalakan (urutan sama dengan ORDER). */
    static List<String> missing(Context c) {
        List<String> out = new ArrayList<>();
        for (String id : ORDER) {
            boolean needed = false;
            for (String k : FEATURE_KEYS) {
                if (id.equals(need(k)) && Prefs.flag(c, k)) needed = true;
            }
            if (Build.VERSION.SDK_INT >= 28 && Prefs.get(c).getInt(GameBooster.PREF_SAT, 100) > 100
                    && SHIZUKU.equals(id)) needed = true;
            if (WaktuPrefs.on(c)) {
                if (OVERLAY.equals(id) && WaktuPrefs.card(c)) needed = true;
                if (POST_NOTIF.equals(id) && WaktuPrefs.notif(c)) needed = true;
            }
            if (needed && !has(c, id)) out.add(id);
        }
        return out;
    }

    /** Nama izin dipisah koma, maksimal dua lalu "dan N lainnya". */
    static String names(List<String> ids) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < ids.size() && i < 2; i++) {
            if (i > 0) sb.append(", ");
            sb.append(info(ids.get(i)).title);
        }
        if (ids.size() > 2) sb.append(" dan ").append(ids.size() - 2).append(" lainnya");
        return sb.toString();
    }

    // ---------------------------------------------------------------- minta izin

    private static String pendingId;

    /**
     * Minta satu izin. Untuk izin Setelan: lembar penjelasan dulu. done (boleh null) dipanggil di onResume
     * setelah pengguna kembali, dengan true bila izin sudah ada.
     */
    interface Done {
        void run(boolean granted);
    }

    private static Done pendingCb;

    static void ask(final Activity a, final String id, final Done done) {
        if (has(a, id)) {
            if (done != null) done.run(true);
            return;
        }
        final Info p = info(id);
        if (p.dialog || p.guide) {
            launch(a, id, done);
            return;
        }
        final DzSheet s = DzSheet.bottom(a);
        LinearLayout b = s.box();
        DzSheet.head(a, b, p.icon, p.color, p.title, p.desc);
        b.addView(DzSheet.steps(a, new String[]{"Setelan terbuka otomatis", "Cari GameBoost, lalu nyalakan",
                "Tekan Kembali untuk lanjut"}), Dz.mw(a, 16));
        if (NOTIF_ACCESS.equals(id) || USAGE.equals(id)) {
            LinearLayout hint = new LinearLayout(a);
            hint.setOrientation(LinearLayout.HORIZONTAL);
            hint.setGravity(Gravity.CENTER_VERTICAL);
            hint.addView(Dz.tri(a, 18));
            TextView t = Dz.body(a, "Kalau pilihannya abu-abu: Info Aplikasi, titik tiga, Izinkan setelan terbatas.",
                    12, Dz.mut());
            t.setPadding(Dz.dp(a, 8), 0, 0, 0);
            hint.addView(t);
            b.addView(hint, Dz.mw(a, 12));
        }
        DzBtn open = new DzBtn(a, DzBtn.PRIMARY, "Buka Setelan", 0);
        open.setOnClickListener(v -> {
            s.dismiss();
            launch(a, id, done);
        });
        b.addView(open, Dz.mw(a, 18));
        DzBtn later = new DzBtn(a, DzBtn.GHOST, "Nanti saja", 0);
        later.setOnClickListener(v -> {
            s.dismiss();
            if (done != null) done.run(false);
        });
        b.addView(later, Dz.mw(a, 4));
        s.show();
    }

    /** Buka layar Setelan (atau dialog sistem) tanpa lembar penjelasan, dan catat bahwa kita menunggu hasilnya. */
    static void launch(Activity a, String id, Done done) {
        pendingId = id;
        pendingCb = done;
        try {
            switch (id) {
                case OVERLAY:
                    PermHelper.openOverlaySettings(a);
                    break;
                case DND:
                    a.startActivity(new Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS));
                    break;
                case NOTIF_ACCESS:
                    a.startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS));
                    break;
                case USAGE:
                    PermHelper.openUsageAccess(a);
                    break;
                case POST_NOTIF:
                    if (Build.VERSION.SDK_INT >= 33) {
                        a.requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, REQ_NOTIF);
                    } else {
                        finish(a);
                    }
                    break;
                case BATTERY:
                    PermHelper.requestIgnoreBattery(a);
                    break;
                case SHIZUKU:
                    a.startActivity(new Intent(a, GuideActivity.class));
                    a.overridePendingTransition(R.anim.push_in, R.anim.push_back);
                    break;
                case MIC:
                    if (Build.VERSION.SDK_INT >= 23) {
                        a.requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, REQ_MIC);
                    } else {
                        finish(a);
                    }
                    break;
                default:
                    finish(a);
            }
        } catch (Exception e) {
            Dz.toast(a, "Tidak bisa membuka Setelan. Buka manual lewat Info Aplikasi.", 2);
            pendingId = null;
            pendingCb = null;
        }
    }

    /**
     * Panggil dari onResume() setiap halaman. Bila sebelumnya kita membuka Setelan, hasilnya dicek di sini:
     * toast hijau bila aktif, kuning bila belum, lalu pemanggil menyegarkan tampilannya.
     */
    static void resume(Activity a) {
        if (pendingId == null) return;
        finish(a);
    }

    private static void finish(Activity a) {
        String id = pendingId;
        Done cb = pendingCb;
        pendingId = null;
        pendingCb = null;
        if (id == null) return;
        boolean ok = has(a, id);
        Info p = info(id);
        Dz.toast(a, ok ? p.title + " aktif" : "Izin belum diberikan", ok ? 1 : 2);
        if (cb != null) cb.run(ok);
    }
}
