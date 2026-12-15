package com.gameboost.app;

import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.media.MediaScannerConnection;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;
import android.text.TextPaint;
import android.text.TextUtils;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * Kartu bagikan satu sesi (desain prototipe ".share-card"): kotak biru tua bersudut membulat, nama game dan jam main,
 * lama bermain besar, petir samar di kanan atas, deretan kotak angka (ping, suhu, baterai, dst.), dan tanda GameBoost.
 * Digambar langsung ke Bitmap dengan Canvas pada lebar 1080 px (lebar desain 350), tanpa View dan tanpa data pribadi.
 * Gambar yang sama dipakai untuk pratinjau di lembar Bagikan, untuk disimpan ke Galeri, dan untuk dikirim lewat ACTION_SEND.
 */
final class SessionPoster {

    static final int WIDTH = 1080;

    private static final float DW = 350f;        // lebar desain (satuan dp prototipe)
    private static final float BASE_H = 300f;    // tinggi desain dengan satu baris kotak angka
    private static final float TILE_H = 57f;
    private static final float GAP = 8f;

    private SessionPoster() {}

    // ---------------------------------------------------------------- isi kotak angka

    /** Pasangan {nilai, keterangan} yang tampil di kartu; hanya yang datanya ada. Paling banyak 6, kelipatan 3 bila lebih dari 3. */
    static List<String[]> stats(SessionLog.Entry e) {
        List<String[]> out = new ArrayList<>();
        int ping = SessionLog.avg(e.ping);
        if (ping >= 0) out.add(new String[]{ping + " ms", "Ping"});
        if (e.peakTemp > 0f) out.add(new String[]{Math.round(e.peakTemp) + "°C", "Suhu"});
        if (e.battStart > 0 || e.battEnd > 0) {
            int drop = e.battStart - e.battEnd;
            String v = drop > 0 ? "−" + drop + "%" : (drop < 0 ? "+" + (-drop) + "%" : "0%");
            out.add(new String[]{v, "Baterai"});
        }
        if (e.ramMb > 0) {
            out.add(new String[]{"+" + (e.ramMb >= 1024 ? SessionLog.dec1(e.ramMb / 1024.0) + " GB" : e.ramMb + " MB"),
                    "RAM lega"});
        }
        if (e.frozen > 0) out.add(new String[]{e.frozen + " app", "Dibekukan"});
        else if (e.requested > 0) out.add(new String[]{e.requested + " app", "Dihentikan"});
        if (e.cpuAvg >= 0 || e.gpuAvg >= 0) {
            out.add(new String[]{(e.cpuAvg >= 0 ? String.valueOf(e.cpuAvg) : "—") + "/"
                    + (e.gpuAvg >= 0 ? String.valueOf(e.gpuAvg) : "—") + "%", "CPU / GPU"});
        }
        int fps = SessionLog.count(e.fps) >= 2 ? SessionLog.avg(e.fps) : -1;
        if (fps >= 0) out.add(new String[]{fps + " fps", "FPS rata-rata"});
        if (e.missed > 0) out.add(new String[]{String.valueOf(e.missed), "Notif ditahan"});
        while (out.size() > 6) out.remove(out.size() - 1);
        while (out.size() > 3 && out.size() < 6) out.remove(out.size() - 1);
        return out;
    }

    // ---------------------------------------------------------------- gambar

    static Bitmap render(Context ctx, SessionLog.Entry e) {
        List<String[]> st = stats(e);
        int n = st.size();
        int cols = Math.max(1, Math.min(3, n));
        int rows = n == 0 ? 0 : (n + cols - 1) / cols;
        float h = BASE_H + Math.max(0, rows - 1) * (TILE_H + GAP);
        float k = WIDTH / DW;
        Bitmap bmp = Bitmap.createBitmap(WIDTH, Math.round(h * k), Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bmp);
        float w = DW * k, hp = h * k;

        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

        // latar: gradasi 160 derajat, #16356F ke #0A1B3C
        double ang = Math.toRadians(160.0);
        float dx = (float) Math.sin(ang), dy = (float) -Math.cos(ang);
        float len = Math.abs(w * dx) + Math.abs(hp * dy);
        float cx = w / 2f, cy = hp / 2f;
        p.setShader(new LinearGradient(cx - dx * len / 2f, cy - dy * len / 2f, cx + dx * len / 2f, cy + dy * len / 2f,
                0xFF16356F, 0xFF0A1B3C, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w, hp, p);
        p.setShader(null);

        // petir samar kanan atas (kotak 120 x 224 di kanan -6, atas 6), dengan kilau putih di ujung atas
        float s = Math.min(120f / BoltView.BOX_W, 224f / BoltView.BOX_H) * k;
        float x0 = (DW + 6f - 120f) * k + (120f * k - BoltView.BOX_W * s) / 2f;
        float y0 = 6f * k + (224f * k - BoltView.BOX_H * s) / 2f;
        Path bolt = new Path();
        for (int i = 0; i < BoltView.PTS.length; i += 2) {
            float x = x0 + BoltView.PTS[i] * s, y = y0 + BoltView.PTS[i + 1] * s;
            if (i == 0) bolt.moveTo(x, y);
            else bolt.lineTo(x, y);
        }
        bolt.close();
        p.setStyle(Paint.Style.FILL);
        p.setColor(0xFF5AB0FF);
        p.setAlpha(51);
        c.drawPath(bolt, p);
        c.save();
        c.clipPath(bolt);
        p.setShader(new LinearGradient(0, y0, 0, y0 + 22f * s,
                new int[]{0x00FFFFFF, 0xBFFFFFFF, 0x00FFFFFF}, new float[]{0f, 0.5f, 1f}, Shader.TileMode.CLAMP));
        c.drawRect(x0 - 4f * s, y0, x0 + 42f * s, y0 + 22f * s, p);
        p.setShader(null);
        c.restore();

        // nama game dan jam main
        TextPaint tp = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        tp.setColor(0xFFFFFFFF);
        tp.setTypeface(Dz.tf(600));
        tp.setTextSize(13f * k);
        tp.setAlpha(204);
        String name = e.label == null || e.label.isEmpty() ? "Game" : e.label;
        CharSequence nm = TextUtils.ellipsize(name, tp, 214f * k, TextUtils.TruncateAt.END);
        c.drawText(nm, 0, nm.length(), 20f * k, 33.7f * k, tp);
        tp.setTypeface(Dz.tf(400));
        tp.setTextSize(12f * k);
        tp.setAlpha(153);
        c.drawText(SessionLog.clock(e.id) + " – " + SessionLog.clock(e.endMs()), 20f * k, 51.3f * k, tp);

        // lama bermain besar: angka 46, satuan 18 (agak pudar, jarak kiri 3)
        long min = Math.max(0, Math.round(e.durMs / 60000.0));
        String[] parts;
        if (min < 1) parts = new String[]{String.valueOf(Math.max(1, e.durMs / 1000L)), "dtk"};
        else if (min < 60) parts = new String[]{String.valueOf(min), "m"};
        else parts = new String[]{String.valueOf(min / 60), "j", String.valueOf(min % 60), "m"};
        TextPaint big = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        big.setColor(0xFFFFFFFF);
        big.setTypeface(Dz.tf(700));
        big.setTextSize(46f * k);
        big.setLetterSpacing(-0.03f);
        TextPaint unit = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        unit.setColor(0xFFFFFFFF);
        unit.setTypeface(Dz.tf(600));
        unit.setTextSize(18f * k);
        unit.setAlpha(191);
        float bx = 20f * k, by = 114f * k;
        for (int i = 0; i < parts.length; i++) {
            if (i % 2 == 0) {
                c.drawText(parts[i], bx, by, big);
                bx += big.measureText(parts[i]);
            } else {
                bx += 3f * k;
                c.drawText(parts[i], bx, by, unit);
                bx += unit.measureText(parts[i]);
            }
        }

        // kotak angka, baris terakhir 44 di atas dasar kartu
        if (n > 0) {
            float tileW = (DW - 40f - GAP * (cols - 1)) / cols;
            RectF r = new RectF();
            TextPaint tv = new TextPaint(Paint.ANTI_ALIAS_FLAG);
            tv.setColor(0xFFFFFFFF);
            tv.setTypeface(Dz.tf(700));
            TextPaint tl = new TextPaint(Paint.ANTI_ALIAS_FLAG);
            tl.setColor(0xFFFFFFFF);
            tl.setTypeface(Dz.tf(500));
            tl.setTextSize(10.5f * k);
            tl.setAlpha(191);
            for (int i = 0; i < n; i++) {
                int row = i / cols, col = i % cols;
                float left = 20f + col * (tileW + GAP);
                float top = (h - 44f) - (rows - row) * TILE_H - (rows - row - 1) * GAP;
                r.set(left * k, top * k, (left + tileW) * k, (top + TILE_H) * k);
                p.setStyle(Paint.Style.FILL);
                p.setColor(0xFFFFFFFF);
                p.setAlpha(26);
                c.drawRoundRect(r, 12f * k, 12f * k, p);
                String[] t = st.get(i);
                float size = 17f * k;
                tv.setTextSize(size);
                float maxW = (tileW - 20f) * k;
                float mw = tv.measureText(t[0]);
                if (mw > maxW) tv.setTextSize(size * maxW / mw);
                c.drawText(t[0], (left + 10f) * k, (top + 23.5f) * k, tv);
                CharSequence lb = TextUtils.ellipsize(t[1], tl, maxW, TextUtils.TruncateAt.END);
                c.drawText(lb, 0, lb.length(), (left + 10f) * k, (top + 44.3f) * k, tl);
            }
        }

        // tanda air: petir kecil dan "GameBoost"
        float ms = Math.min(9f / BoltView.BOX_W, 16f / BoltView.BOX_H) * k;
        float mx = 20f * k, my = (h - 32f) * k;
        Path mark = new Path();
        for (int i = 0; i < BoltView.PTS.length; i += 2) {
            float x = mx + BoltView.PTS[i] * ms, y = my + BoltView.PTS[i + 1] * ms;
            if (i == 0) mark.moveTo(x, y);
            else mark.lineTo(x, y);
        }
        mark.close();
        p.setColor(0xFFFFFFFF);
        p.setAlpha(153);
        c.drawPath(mark, p);
        TextPaint wm = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        wm.setColor(0xFFFFFFFF);
        wm.setTypeface(Dz.tf(600));
        wm.setTextSize(11f * k);
        wm.setAlpha(153);
        c.drawText("GameBoost", 35f * k, (h - 21.5f) * k, wm);
        return bmp;
    }

    // ---------------------------------------------------------------- simpan ke Galeri

    /** Nama berkas aman: GameBoost_NamaGame_20261129_2140 */
    static String fileName(SessionLog.Entry e) {
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(e.id);
        String g = e.label.replaceAll("[^A-Za-z0-9]+", "");
        if (g.isEmpty()) g = "Game";
        return String.format(Locale.US, "GameBoost_%s_%04d%02d%02d_%02d%02d", g, c.get(Calendar.YEAR),
                c.get(Calendar.MONTH) + 1, c.get(Calendar.DAY_OF_MONTH), c.get(Calendar.HOUR_OF_DAY),
                c.get(Calendar.MINUTE));
    }

    /**
     * Simpan Bitmap ke album "GameBoost" di Galeri. Android 10 ke atas lewat MediaStore (tanpa izin);
     * di bawahnya ke folder Pictures/GameBoost (butuh izin penyimpanan), Uri-nya didapat dari pemindai media.
     * Uri ini juga yang dikirim lewat ACTION_SEND. Dipanggil di thread latar. Mengembalikan null bila Uri tidak
     * tersedia (Android 9 ke bawah, pemindai terlambat). Melempar Exception bila gagal.
     */
    static Uri saveToGallery(Context ctx, Bitmap b, String name) throws Exception {
        if (Build.VERSION.SDK_INT >= 29) {
            ContentResolver cr = ctx.getContentResolver();
            ContentValues cv = new ContentValues();
            cv.put(MediaStore.Images.Media.DISPLAY_NAME, name + ".png");
            cv.put(MediaStore.Images.Media.MIME_TYPE, "image/png");
            cv.put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/GameBoost");
            cv.put(MediaStore.Images.Media.IS_PENDING, 1);
            Uri uri = cr.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, cv);
            if (uri == null) throw new Exception("Galeri tidak bisa dibuka");
            try {
                OutputStream os = cr.openOutputStream(uri);
                if (os == null) throw new Exception("Berkas tidak bisa dibuat");
                try {
                    if (!b.compress(Bitmap.CompressFormat.PNG, 100, os)) throw new Exception("Gambar gagal ditulis");
                } finally {
                    os.close();
                }
            } catch (Exception ex) {
                cr.delete(uri, null, null);
                throw ex;
            }
            ContentValues done = new ContentValues();
            done.put(MediaStore.Images.Media.IS_PENDING, 0);
            cr.update(uri, done, null, null);
            return uri;
        }
        @SuppressWarnings("deprecation")
        File dir = new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES), "GameBoost");
        if (!dir.exists() && !dir.mkdirs()) throw new Exception("Folder Galeri tidak bisa dibuat");
        File f = new File(dir, name + ".png");
        OutputStream os = new FileOutputStream(f);
        try {
            if (!b.compress(Bitmap.CompressFormat.PNG, 100, os)) throw new Exception("Gambar gagal ditulis");
        } finally {
            os.close();
        }
        final Uri[] res = new Uri[1];
        final CountDownLatch latch = new CountDownLatch(1);
        MediaScannerConnection.scanFile(ctx, new String[]{f.getAbsolutePath()}, new String[]{"image/png"},
                new MediaScannerConnection.OnScanCompletedListener() {
                    @Override public void onScanCompleted(String path, Uri uri) {
                        res[0] = uri;
                        latch.countDown();
                    }
                });
        try {
            latch.await(3, TimeUnit.SECONDS);
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
        }
        return res[0];
    }
}
