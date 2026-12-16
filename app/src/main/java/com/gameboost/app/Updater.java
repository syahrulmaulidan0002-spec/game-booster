package com.gameboost.app;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;
import java.util.Locale;

/**
 * Pembaruan lewat aplikasi. CI menerbitkan version.json (nomor versi, sidik jari tanda tangan, catatan, ukuran)
 * bersama GameBoost.apk di rilis "latest". Aplikasi membaca berkas itu, membandingkan dengan versi terpasang,
 * mengunduh APK ke cache, memeriksa isinya (nama paket dan nomor versi), lalu menyerahkannya ke pemasang Android.
 * Android selalu menampilkan layar konfirmasi pemasangan sendiri.
 */
final class Updater {

    static final String BASE = "https://github.com/syahrulmaulidan0002-spec/game-booster/releases/download/latest/";
    private static final String KEY_LAST = "upd_last_check";
    private static final String KEY_SKIP = "upd_skip_code";
    private static final long EVERY_MS = 6L * 60 * 60 * 1000;

    static final class Info {
        int code;
        String name = "";
        String cert = "";
        String notes = "";
        long size;
    }

    interface Cb {
        void done(Info info, String error);   // di utas utama; info null bila gagal
    }

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static boolean checking;
    private static volatile int dlGen;
    private static boolean sheetOpen;

    private Updater() {}

    // ---------------------------------------------------------------- versi terpasang

    @SuppressWarnings("deprecation")
    static int installedCode(Context c) {
        try {
            return c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionCode;
        } catch (Exception e) {
            return 0;
        }
    }

    static String installedName(Context c) {
        return SetelanKit.versionName(c);
    }

    /** Sidik jari SHA-256 sertifikat penanda tangan aplikasi ini (huruf kecil, tanpa titik dua). */
    @SuppressWarnings("deprecation")
    static String ownCert(Context c) {
        try {
            PackageManager pm = c.getPackageManager();
            Signature[] sigs;
            if (Build.VERSION.SDK_INT >= 28) {
                PackageInfo pi = pm.getPackageInfo(c.getPackageName(), PackageManager.GET_SIGNING_CERTIFICATES);
                sigs = pi.signingInfo == null ? null : pi.signingInfo.getApkContentsSigners();
            } else {
                sigs = pm.getPackageInfo(c.getPackageName(), PackageManager.GET_SIGNATURES).signatures;
            }
            if (sigs == null || sigs.length == 0) return "";
            byte[] d = MessageDigest.getInstance("SHA-256").digest(sigs[0].toByteArray());
            StringBuilder sb = new StringBuilder();
            for (byte b : d) sb.append(String.format(Locale.US, "%02x", b & 255));
            return sb.toString();
        } catch (Exception e) {
            return "";
        }
    }

    // ---------------------------------------------------------------- cek versi

    static void check(final Context c, final Cb cb) {
        final Context app = c.getApplicationContext();
        new Thread(new Runnable() {
            @Override public void run() {
                Info info = null;
                String err = null;
                HttpURLConnection h = null;
                try {
                    h = (HttpURLConnection) new URL(BASE + "version.json?t=" + System.currentTimeMillis()).openConnection();
                    h.setConnectTimeout(8000);
                    h.setReadTimeout(10000);
                    h.setRequestProperty("User-Agent", "GameBoost");
                    h.setUseCaches(false);
                    int rc = h.getResponseCode();
                    if (rc != 200) throw new Exception("Server menjawab " + rc);
                    String body = readAll(h.getInputStream());
                    JSONObject j = new JSONObject(body);
                    Info i = new Info();
                    i.code = j.getInt("code");
                    i.name = j.optString("name", "");
                    i.cert = j.optString("cert", "").toLowerCase(Locale.US).replace(":", "");
                    i.notes = j.optString("notes", "");
                    i.size = j.optLong("size", 0);
                    info = i;
                } catch (Exception e) {
                    err = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
                } finally {
                    if (h != null) h.disconnect();
                }
                final Info fi = info;
                final String fe = err;
                MAIN.post(new Runnable() {
                    @Override public void run() {
                        if (fi != null && installedCode(app) >= fi.code) cleanup(app);
                        cb.done(fi, fe);
                    }
                });
            }
        }, "gb-update-check").start();
    }

    private static String readAll(InputStream in) throws Exception {
        java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
        byte[] buf = new byte[4096];
        int n;
        while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
        return bo.toString("UTF-8");
    }

    static void cleanup(Context c) {
        try {
            File f = UpdateProvider.apk(c);
            if (f.isFile()) f.delete();
        } catch (Exception ignored) { }
    }

    // ---------------------------------------------------------------- titik masuk

    /** Dipanggil dari Beranda: cek diam-diam paling cepat tiap 6 jam, tampilkan lembar hanya untuk versi yang belum ditolak. */
    static void autoCheck(final Activity a) {
        if (checking || sheetOpen) return;
        final SharedPreferences p = Prefs.get(a);
        long now = System.currentTimeMillis();
        if (now - p.getLong(KEY_LAST, 0) < EVERY_MS) return;
        checking = true;
        check(a, new Cb() {
            @Override public void done(Info info, String error) {
                checking = false;
                if (info == null) return;                       // gagal: coba lagi nanti, tanpa mengganggu
                p.edit().putLong(KEY_LAST, System.currentTimeMillis()).apply();
                if (info.code <= installedCode(a)) return;
                if (p.getInt(KEY_SKIP, 0) == info.code) return;
                if (a.isFinishing() || a.isDestroyed()) return;
                showSheet(a, info);
            }
        });
    }

    /** Tombol "Cek pembaruan" di Pengaturan. */
    static void manualCheck(final Activity a) {
        if (checking) return;
        checking = true;
        Dz.toast(a, "Memeriksa pembaruan…", 0);
        check(a, new Cb() {
            @Override public void done(Info info, String error) {
                checking = false;
                if (a.isFinishing() || a.isDestroyed()) return;
                if (info == null) {
                    Dz.toast(a, "Tidak bisa memeriksa. Periksa koneksi internet.", 2);
                } else if (info.code <= installedCode(a)) {
                    Dz.toast(a, "Sudah versi terbaru (" + installedName(a) + ")", 1);
                } else {
                    showSheet(a, info);
                }
            }
        });
    }

    // ---------------------------------------------------------------- tampilan

    private static String mb(long bytes) {
        return bytes <= 0 ? "" : String.format(Locale.US, "%.1f MB", bytes / 1048576.0);
    }

    static void showSheet(final Activity a, final Info info) {
        if (sheetOpen || a.isFinishing() || a.isDestroyed()) return;
        sheetOpen = true;
        final DzSheet s = DzSheet.bottom(a);
        s.onClose(new Runnable() {
            @Override public void run() { sheetOpen = false; dlGen++; }
        });
        final LinearLayout b = s.box();
        final String own = ownCert(a);
        boolean sameKey = info.cert.isEmpty() || own.isEmpty() || info.cert.equals(own);

        String title = "Versi " + (info.name.isEmpty() ? String.valueOf(info.code) : info.name) + " tersedia";
        String size = mb(info.size);
        String desc = (info.notes.isEmpty() ? "" : "Perubahan: " + info.notes + "\n") + "Terpasang: "
                + installedName(a) + (size.isEmpty() ? "" : "  ·  Ukuran: " + size);
        DzSheet.head(a, b, R.drawable.dz_download, Dz.PRI, title, desc);

        if (!sameKey) {
            TextView w = Dz.body(a, "Versi baru memakai kunci tanda tangan yang berbeda, jadi tidak bisa menimpa "
                    + "aplikasi ini. Unduh APK-nya, hapus GameBoost, lalu pasang versi baru. "
                    + "Riwayat sesi di aplikasi akan hilang.", 13, Dz.WARN);
            b.addView(w, Dz.mw(a, 12));
            DzBtn dl = new DzBtn(a, DzBtn.PRIMARY, "Unduh lewat peramban", R.drawable.dz_download);
            dl.setOnClickListener(v -> {
                s.dismiss();
                try {
                    a.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(BASE + "GameBoost.apk")));
                } catch (Exception e) {
                    Dz.toast(a, "Tidak ada peramban untuk membuka tautan", 2);
                }
            });
            b.addView(dl, Dz.mw(a, 16));
            DzBtn later = new DzBtn(a, DzBtn.GHOST, "Nanti", 0);
            later.setOnClickListener(v -> s.dismiss());
            b.addView(later, Dz.mw(a, 4));
            s.show();
            return;
        }

        final LinearLayout actions = new LinearLayout(a);
        actions.setOrientation(LinearLayout.VERTICAL);
        b.addView(actions, Dz.mw(a, 16));
        actionButtons(a, s, info, actions);
        s.show();
    }

    private static void actionButtons(final Activity a, final DzSheet s, final Info info, final LinearLayout box) {
        box.removeAllViews();
        DzBtn go = new DzBtn(a, DzBtn.PRIMARY, "Perbarui sekarang", R.drawable.dz_download);
        go.setOnClickListener(v -> startDownload(a, s, info, box));
        box.addView(go, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        DzBtn later = new DzBtn(a, DzBtn.GHOST, "Nanti", 0);
        later.setOnClickListener(v -> {
            Prefs.get(a).edit().putInt(KEY_SKIP, info.code).apply();
            s.dismiss();
        });
        box.addView(later, Dz.mw(a, 4));
    }

    private static void startDownload(final Activity a, final DzSheet s, final Info info, final LinearLayout box) {
        // berkas yang sama sudah diunduh sebelumnya (misalnya setelah memberi izin pemasangan): langsung pasang
        if (verifyApk(a, info)) {
            installNow(a, s, info, box);
            return;
        }
        box.removeAllViews();
        final TextView status = Dz.t(a, "Mengunduh… 0%", 14, Dz.ink(), 600);
        box.addView(status, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        final LinearLayout bar = new LinearLayout(a);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setBackground(Dz.solid(a, Dz.track(), 4));
        final View fill = new View(a);
        fill.setBackground(Dz.solid(a, Dz.PRI, 4));
        final View rest = new View(a);
        bar.addView(fill, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 0.001f));
        bar.addView(rest, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
        LinearLayout.LayoutParams bl = Dz.mw(a, 10);
        bl.height = Dz.dp(a, 8);
        box.addView(bar, bl);
        DzBtn cancel = new DzBtn(a, DzBtn.GHOST, "Batal", 0);
        cancel.setOnClickListener(v -> {
            dlGen++;
            actionButtons(a, s, info, box);
        });
        box.addView(cancel, Dz.mw(a, 8));

        final int gen = ++dlGen;
        new Thread(new Runnable() {
            @Override public void run() {
                String err = null;
                File out = UpdateProvider.apk(a);
                File tmp = new File(out.getParentFile(), "unduhan.tmp");
                HttpURLConnection h = null;
                try {
                    out.getParentFile().mkdirs();
                    if (out.exists()) out.delete();
                    h = (HttpURLConnection) new URL(BASE + "GameBoost.apk").openConnection();
                    h.setConnectTimeout(10000);
                    h.setReadTimeout(15000);
                    h.setRequestProperty("User-Agent", "GameBoost");
                    if (h.getResponseCode() != 200) throw new Exception("Server menjawab " + h.getResponseCode());
                    long total = h.getContentLengthLong() > 0 ? h.getContentLengthLong() : info.size;
                    InputStream in = h.getInputStream();
                    OutputStream os = new FileOutputStream(tmp);
                    byte[] buf = new byte[32768];
                    long got = 0;
                    int lastPct = -1;
                    int n;
                    while ((n = in.read(buf)) > 0) {
                        if (gen != dlGen) throw new Exception("batal");
                        os.write(buf, 0, n);
                        got += n;
                        if (total > 0) {
                            final int pct = (int) Math.min(100, got * 100 / total);
                            if (pct != lastPct) {
                                lastPct = pct;
                                final long g = got, t = total;
                                MAIN.post(new Runnable() {
                                    @Override public void run() {
                                        status.setText("Mengunduh… " + pct + "%  (" + mb(g) + " dari " + mb(t) + ")");
                                        ((LinearLayout.LayoutParams) fill.getLayoutParams()).weight = Math.max(0.001f, pct / 100f);
                                        ((LinearLayout.LayoutParams) rest.getLayoutParams()).weight = Math.max(0.001f, 1f - pct / 100f);
                                        bar.requestLayout();
                                    }
                                });
                            }
                        }
                    }
                    os.close();
                    in.close();
                    if (info.size > 0 && tmp.length() != info.size) throw new Exception("Ukuran berkas tidak sesuai");
                    if (!tmp.renameTo(out)) throw new Exception("Gagal menyimpan berkas");
                } catch (Exception e) {
                    err = "batal".equals(e.getMessage()) ? "batal" : (e.getMessage() == null ? "Gagal mengunduh" : e.getMessage());
                    tmp.delete();
                } finally {
                    if (h != null) h.disconnect();
                }
                final String fe = err;
                MAIN.post(new Runnable() {
                    @Override public void run() {
                        if (fe != null) {
                            if ("batal".equals(fe)) return;
                            if (a.isFinishing() || a.isDestroyed()) return;
                            actionButtons(a, s, info, box);
                            Dz.toast(a, "Unduhan gagal: " + fe, 2);
                            return;
                        }
                        if (!verifyApk(a, info)) {
                            cleanup(a);
                            actionButtons(a, s, info, box);
                            Dz.toast(a, "Berkas unduhan tidak cocok dengan versi yang diharapkan", 2);
                            return;
                        }
                        installNow(a, s, info, box);
                    }
                });
            }
        }, "gb-update-dl").start();
    }

    /** Periksa APK yang sudah diunduh: nama paket sama dan nomor versi sesuai version.json. */
    @SuppressWarnings("deprecation")
    private static boolean verifyApk(Context c, Info info) {
        try {
            File f = UpdateProvider.apk(c);
            if (!f.isFile()) return false;
            if (info.size > 0 && f.length() != info.size) return false;
            PackageInfo pi = c.getPackageManager().getPackageArchiveInfo(f.getAbsolutePath(), 0);
            return pi != null && c.getPackageName().equals(pi.packageName) && pi.versionCode == info.code;
        } catch (Exception e) {
            return false;
        }
    }

    private static void installNow(final Activity a, final DzSheet s, final Info info, final LinearLayout box) {
        if (Build.VERSION.SDK_INT >= 26 && !a.getPackageManager().canRequestPackageInstalls()) {
            box.removeAllViews();
            TextView w = Dz.body(a, "Android perlu izin sekali untuk memasang pembaruan dari GameBoost. Ketuk tombol di bawah, "
                    + "nyalakan \"Izinkan dari sumber ini\", lalu kembali ke GameBoost dan ketuk Perbarui lagi. "
                    + "Unduhan tidak perlu diulang.", 13, Dz.mut());
            box.addView(w, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT));
            DzBtn open = new DzBtn(a, DzBtn.PRIMARY, "Buka pengaturan izin", R.drawable.dz_lock);
            open.setOnClickListener(v -> {
                try {
                    a.startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                            Uri.parse("package:" + a.getPackageName())));
                } catch (Exception e) {
                    Dz.toast(a, "Tidak bisa membuka pengaturan izin", 2);
                }
                actionButtons(a, s, info, box);
            });
            box.addView(open, Dz.mw(a, 12));
            return;
        }
        try {
            Intent i = new Intent(Intent.ACTION_VIEW);
            i.setDataAndType(UpdateProvider.uri(a), "application/vnd.android.package-archive");
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            a.startActivity(i);
            s.dismiss();
        } catch (Exception e) {
            actionButtons(a, s, info, box);
            Dz.toast(a, "Tidak bisa membuka pemasang paket", 2);
        }
    }
}
