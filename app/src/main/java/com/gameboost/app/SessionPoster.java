package com.gameboost.app;

import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BlurMaskFilter;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.media.MediaScannerConnection;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Random;

/**
 * Gambar riwayat satu sesi untuk disimpan ke Galeri. Dirakit dari View biasa (tanpa jendela),
 * diukur pada lebar 1080 px lalu digambar ke Bitmap. Tidak memuat nama akun atau data pribadi.
 */
final class SessionPoster {

    static final int WIDTH = 1080;

    private SessionPoster() {}

    // ---------------------------------------------------------------- gambar

    static Bitmap render(Context ctx, SessionLog.Entry e) {
        final float k = WIDTH / 390f;          // px per satuan desain (lebar desain 390)
        final Theme th = new Theme(Tone.dark);  // ikut tema aplikasi saat gambar dibuat
        FrameLayout root = new FrameLayout(ctx);
        // Susunan ikon latar diacak tiap gambar dibuat (tiap unduhan berbeda)
        final Backdrop backdrop = new Backdrop(th, System.nanoTime());
        root.setBackground(backdrop);
        final List<View> keep = new ArrayList<>();   // isi yang tidak boleh tertimpa ikon latar

        LinearLayout col = new LinearLayout(ctx);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(Math.round(28 * k), Math.round(30 * k), Math.round(28 * k), Math.round(24 * k));
        root.addView(col, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));

        // kepala: logo + nama aplikasi, tanggal di kanan
        LinearLayout head = new LinearLayout(ctx);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        Logo logo = new Logo(ctx);
        head.addView(logo, new LinearLayout.LayoutParams(Math.round(40 * k), Math.round(40 * k)));
        keep.add(logo);
        TextView brand = text(ctx, "GameBoost", k, 18, th.t1, true);
        keep.add(brand);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        blp.setMarginStart(Math.round(10 * k));
        head.addView(brand, blp);
        LinearLayout datePill = new LinearLayout(ctx);
        datePill.setOrientation(LinearLayout.HORIZONTAL);
        datePill.setGravity(Gravity.CENTER_VERTICAL);
        datePill.setPadding(Math.round(12 * k), 0, Math.round(12 * k), 0);
        datePill.setBackground(round(th.obg, 0, 100 * k, k));
        android.widget.ImageView zap = new android.widget.ImageView(ctx);
        zap.setImageResource(R.drawable.ic_bolt);
        zap.setColorFilter(th.ofg);
        datePill.addView(zap, new LinearLayout.LayoutParams(Math.round(14 * k), Math.round(14 * k)));
        TextView dt = text(ctx, SessionLog.dateLong(e.id), k, 12.5f, th.ofg, true);
        dt.setSingleLine(true);
        LinearLayout.LayoutParams dtl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        dtl.setMarginStart(Math.round(6 * k));
        datePill.addView(dt, dtl);
        head.addView(datePill, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, Math.round(32 * k)));
        keep.add(datePill);
        col.addView(head);

        // lama bermain, besar
        TextView cap = text(ctx, "AKU MAIN SELAMA", k, 12, th.t3, true);
        cap.setLetterSpacing(0.14f);
        col.addView(cap, lp(k, 34));
        keep.add(cap);
        TextView big = text(ctx, "", k, 72, th.t1, true);
        big.setText(SessionLog.bigDuration(e.durMs));
        big.setLetterSpacing(-0.045f);
        big.setSingleLine(true);
        col.addView(big, lp(k, 10));
        keep.add(big);

        int ping = SessionLog.avg(e.ping);
        if (ping >= 0) {
            boolean good = ping <= 70, mid = !good && ping <= 130;
            String word = good ? "bagus" : (mid ? "sedang" : "tinggi");
            TextView chip = text(ctx, "Ping " + ping + " ms, " + word, k, 13,
                    good ? th.gfg : (mid ? th.ofg : th.rfg), true);
            chip.setPadding(Math.round(12 * k), Math.round(7 * k), Math.round(12 * k), Math.round(7 * k));
            chip.setBackground(round(good ? th.gbg : (mid ? th.obg : th.rbg), 0, 100 * k, k));
            LinearLayout.LayoutParams chl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            chl.topMargin = Math.round(16 * k);
            col.addView(chip, chl);
            keep.add(chip);
        }

        // game
        LinearLayout pane = new LinearLayout(ctx);
        pane.setOrientation(LinearLayout.HORIZONTAL);
        pane.setGravity(Gravity.CENTER_VERTICAL);
        pane.setPadding(Math.round(14 * k), Math.round(12 * k), Math.round(14 * k), Math.round(12 * k));
        pane.setBackground(round(th.pane, th.paneb, 20 * k, k));
        pane.addView(iconTile(ctx, e.pkg, e.label, k, 44, 13));
        LinearLayout names = new LinearLayout(ctx);
        names.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        nlp.setMarginStart(Math.round(12 * k));
        TextView gcap = text(ctx, "GAME", k, 11, th.t3, true);
        gcap.setLetterSpacing(0.1f);
        names.addView(gcap);
        TextView name = text(ctx, e.label.isEmpty() ? "Game" : e.label, k, 15, th.t1, true);
        name.setSingleLine(true);
        name.setEllipsize(android.text.TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams nml = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        nml.topMargin = Math.round(3 * k);
        names.addView(name, nml);
        pane.addView(names, nlp);
        TextView range = text(ctx, SessionLog.clock(e.id) + " – " + SessionLog.clock(e.endMs()), k, 15, th.t1, true);
        range.setSingleLine(true);
        pane.addView(range);
        col.addView(pane, lp(k, 26));
        keep.add(pane);

        // grafik
        Series s = pickSeries(e);
        if (s != null) {
            LinearLayout box = new LinearLayout(ctx);
            box.setOrientation(LinearLayout.VERTICAL);
            int bp = Math.round(12 * k);
            box.setPadding(bp, bp, bp, bp);
            box.setBackground(round(th.pane, th.paneb, 20 * k, k));
            LinearLayout trow = new LinearLayout(ctx);
            trow.setOrientation(LinearLayout.HORIZONTAL);
            TextView t1 = text(ctx, s.title, k, 12, th.t1, true);
            t1.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            trow.addView(t1);
            trow.addView(text(ctx, "rata-rata " + s.avgText, k, 12, th.t3, false));
            box.addView(trow);
            LineChartView lc = new LineChartView(ctx);
            lc.setUnit(k);
            lc.setSeries(s.data, SessionLog.STEP_S, s.unit, s.divisor, s.color);
            box.addView(lc, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.round(150 * k)));
            col.addView(box, lp(k, 14));
            keep.add(box);
        }

        // angka ringkas
        List<String[]> tiles = new ArrayList<>();
        int drop = e.battStart - e.battEnd;
        if (e.battStart > 0 || e.battEnd > 0) tiles.add(new String[]{"BATERAI", drop > 0 ? "−" + drop + "%" : "0%", "g"});
        if (e.peakTemp > 0f) tiles.add(new String[]{"SUHU PUNCAK", SessionLog.dec1(e.peakTemp) + "°C", "o"});
        if (e.cpuAvg >= 0 || e.gpuAvg >= 0) {
            tiles.add(new String[]{"CPU / GPU", (e.cpuAvg >= 0 ? String.valueOf(e.cpuAvg) : "—") + "/"
                    + (e.gpuAvg >= 0 ? String.valueOf(e.gpuAvg) : "—") + "%", "w"});
        }
        if (e.ramMb > 0) tiles.add(new String[]{"RAM LEGA", "+" + e.ramMb + " MB", "p"});
        if (e.frozen > 0) tiles.add(new String[]{"DIBEKUKAN", e.frozen + " app", "c"});
        else if (e.requested > 0) tiles.add(new String[]{"DIHENTIKAN", e.requested + " app", "c"});
        if (e.missed > 0) tiles.add(new String[]{"NOTIF DITAHAN", String.valueOf(e.missed), "o"});
        if (ping >= 0 && s != null && !"Ping".equals(s.name)) tiles.add(new String[]{"PING RATA-RATA", ping + " ms", "g"});
        for (int i = 0; i < tiles.size(); i += 3) {
            LinearLayout r = new LinearLayout(ctx);
            r.setOrientation(LinearLayout.HORIZONTAL);
            for (int j = i; j < Math.min(tiles.size(), i + 3); j++) {
                String[] t = tiles.get(j);
                LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                if (j > i) tl.setMarginStart(Math.round(10 * k));
                View mt = miniTile(ctx, t[0], t[1], th.tone(t[2]), k, th);
                r.addView(mt, tl);
                keep.add(mt);
            }
            // sel kosong agar lebar tiap kartu tetap sama pada baris yang tidak penuh
            for (int j = Math.min(tiles.size(), i + 3); j < i + 3; j++) {
                LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(0, 1, 1f);
                tl.setMarginStart(Math.round(10 * k));
                r.addView(new View(ctx), tl);
            }
            col.addView(r, lp(k, i == 0 ? 22 : 10));
        }

        // kaki
        LinearLayout foot = new LinearLayout(ctx);
        foot.setOrientation(LinearLayout.HORIZONTAL);
        foot.setGravity(Gravity.CENTER);
        android.widget.ImageView fz = new android.widget.ImageView(ctx);
        fz.setImageResource(R.drawable.ic_bolt);
        fz.setColorFilter(th.bolt);
        LinearLayout.LayoutParams fzl = new LinearLayout.LayoutParams(Math.round(16 * k), Math.round(16 * k));
        fzl.setMarginEnd(Math.round(6 * k));
        foot.addView(fz, fzl);
        TextView footText = text(ctx, "Main lebih lega dengan GameBoost", k, 12.5f, th.t2, true);
        foot.addView(footText);
        keep.add(fz);
        keep.add(footText);
        col.addView(foot, lp(k, 22));

        root.measure(View.MeasureSpec.makeMeasureSpec(WIDTH, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        int h = root.getMeasuredHeight();
        root.layout(0, 0, WIDTH, h);
        List<RectF> boxes = new ArrayList<>();
        for (View v : keep) {
            RectF r = boundsIn(v, root);
            if (r != null) boxes.add(r);
        }
        backdrop.setKeeps(boxes);
        Bitmap b = Bitmap.createBitmap(WIDTH, h, Bitmap.Config.ARGB_8888);
        root.draw(new Canvas(b));
        return b;
    }

    // ---------------------------------------------------------------- warna menurut tema

    private static final class Theme {
        final boolean dk;
        final int t1, t2, t3, pane, paneb, gbg, gfg, obg, ofg, rbg, rfg, bolt, b1, b2;
        final int ico, glow;
        final float icoA, bigA, bigS, dotA;
        final int[] bg;

        Theme(boolean dark) {
            dk = dark;
            t1 = dark ? 0xFFFFFFFF : 0xFF0E1726;
            t2 = dark ? 0xFFC9DCFF : 0xFF35445C;
            t3 = dark ? 0xFFA9BEE0 : 0xFF52627C;
            pane = dark ? 0xA80A183A : 0xDBFFFFFF;       // kotak hampir buram: ikon latar tidak tembus ke teks
            paneb = dark ? 0x29FFFFFF : 0xFFB9CFEE;
            gbg = dark ? 0x333DD68C : 0xFFDDF3E8;
            gfg = dark ? 0xFF7DF0B8 : 0xFF0F7B4F;
            obg = dark ? 0x2EFFAA46 : 0xFFFBE6CC;
            ofg = dark ? 0xFFFFC27A : 0xFF8A4506;
            rbg = dark ? 0x33FF453A : 0xFFFBE0DE;
            rfg = dark ? 0xFFFF8A82 : 0xFFC5302B;
            bolt = dark ? 0xFFDDF0FF : 0xFF0A6CE0;
            b1 = dark ? 0xFF8FD0FF : 0xFF4FB0FF;
            b2 = dark ? 0xFF2B8CFF : 0xFF0A6CE0;
            // latar: terang dibuat meniru gelap (petir berisi gradasi + tepi jelas, ikon biru tua)
            ico = dark ? 0xFFBFDFFF : 0xFF0F5FD0;
            glow = dark ? 0x592B8CFF : 0x571E7CF2;
            icoA = dark ? 0.30f : 0.34f;
            bigA = dark ? 0.12f : 0.13f;
            bigS = dark ? 0.34f : 0.50f;
            dotA = dark ? 0.10f : 0.16f;
            bg = dark ? new int[]{0xFF0B2260, 0xFF07142E, 0xFF050B1C}
                    : new int[]{0xFFA9CCFA, 0xFFCFE0F8, 0xFFEEE6F3};
        }

        int tone(String t) {
            switch (t) {
                case "g": return gfg;
                case "o": return ofg;
                case "p": return dk ? 0xFFB9B2FF : 0xFF4B49C8;
                case "c": return dk ? 0xFF8FD0FF : 0xFF0A6CE0;
                default: return t1;
            }
        }
    }

    /** Logo aplikasi: kotak biru membulat, busur putih, dan petir. Digambar dari kotak desain 200 x 200. */
    private static final class Logo extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path bolt = new Path();
        private final RectF rr = new RectF(20, 20, 180, 180);
        private final RectF arc = new RectF(59, 59, 141, 141);

        Logo(Context c) {
            super(c);
            bolt.moveTo(108, 70);
            bolt.lineTo(86, 104);
            bolt.lineTo(99, 104);
            bolt.lineTo(93, 132);
            bolt.lineTo(116, 94);
            bolt.lineTo(102, 94);
            bolt.close();
        }

        @Override protected void onDraw(Canvas c) {
            float s = getWidth() / 200f;
            c.save();
            c.scale(s, s);
            p.setStyle(Paint.Style.FILL);
            p.setShader(new LinearGradient(20, 20, 180, 180, new int[]{0xFF5CB8FF, 0xFF1E7CF2, 0xFF0B4FC4},
                    new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP));
            c.drawRoundRect(rr, 46, 46, p);
            p.setShader(null);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setStrokeJoin(Paint.Join.ROUND);
            p.setStrokeWidth(10f);
            p.setColor(0xFFFFFFFF);
            c.drawArc(arc, 133f, 274f, false, p);
            p.setStyle(Paint.Style.FILL);
            p.setColor(0xFFDDF0FF);
            c.drawPath(bolt, p);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(2f);
            p.setColor(0xFFFFFFFF);
            c.drawPath(bolt, p);
            c.restore();
        }
    }

    /**
     * Latar gambar (desain: latar_kartu_bagikan.html): gradasi miring, titik halus, cahaya dan cincin di tengah, garis kecepatan,
     * petir besar di belakang semua isi, lalu ikon game (HP, stick, headset, dll.) yang disusun ACAK tiap gambar dibuat.
     * Ikon hanya ditaruh di ruang kosong: kotak isi (dari posisi View asli) dihindari dengan jarak aman.
     */
    private static final class Backdrop extends Drawable {
        private static final float M = 7f;   // jarak aman dari isi, satuan desain
        private static final String[] BIG = {"phone", "pad", "arcade", "headset", "rocket", "trophy"};
        private static final String[] MED = {"cpu", "batt", "gauge", "target", "mouse", "ram", "wifi"};
        private static final String[] SMALL = {"spark", "bolt", "spark", "plus", "bolt", "spark", "plus", "spark", "bolt"};

        private final Theme th;
        private final long seed;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();
        private final Path tmp = new Path();
        private final Matrix mx = new Matrix();
        private List<RectF> keeps = new ArrayList<>();
        private Plan plan;
        private int planW, planH;

        /** Satu ikon terpasang; semua ukuran dalam satuan desain (lebar 390). */
        private static final class Item {
            String name;
            int group;           // 0 besar, 1 sedang, 2 kecil
            float s, r, cx, cy, rot;
        }

        private static final class Plan {
            float jx, jy, tilt;
            final List<Item> items = new ArrayList<>();
        }

        Backdrop(Theme t, long seed) {
            th = t;
            this.seed = seed;
        }

        /** Kotak isi dalam piksel gambar. */
        void setKeeps(List<RectF> boxes) {
            keeps = boxes;
            plan = null;
        }

        private void shape(float cx, float cy, float h) {
            float sc = h / BoltView.BOX_H;
            float x0 = cx - BoltView.BOX_W * sc / 2f, y0 = cy - h / 2f;
            path.reset();
            for (int i = 0; i < BoltView.PTS.length; i += 2) {
                float x = x0 + BoltView.PTS[i] * sc, y = y0 + BoltView.PTS[i + 1] * sc;
                if (i == 0) path.moveTo(x, y);
                else path.lineTo(x, y);
            }
            path.close();
        }

        private static float distRect(float cx, float cy, RectF q) {
            float dx = Math.max(Math.max(q.left - cx, 0f), cx - q.right);
            float dy = Math.max(Math.max(q.top - cy, 0f), cy - q.bottom);
            return (float) Math.hypot(dx, dy);
        }

        private static float radiusFactor(String n) {
            switch (n) {
                case "phone": case "rocket": case "mouse": return 0.44f;
                case "wifi": case "gauge": return 0.46f;
                case "plus": case "bolt": return 0.40f;
                default: return 0.5f;
            }
        }

        /** Susunan acak: besar dulu, lalu sedang, lalu kecil; tiap ikon memilih titik terjauh dari ikon lain di ruang kosong. */
        private Plan layout(int w, int h) {
            final float kk = w / 390f;
            final float W = 390f, H = h / kk;
            List<RectF> block = new ArrayList<>();
            for (RectF r : keeps) {
                block.add(new RectF(r.left / kk - M, r.top / kk - M, r.right / kk + M, r.bottom / kk + M));
            }
            Random R = new Random(seed);
            Plan pl = new Plan();
            pl.jx = (R.nextFloat() * 2f - 1f) * 14f;
            pl.jy = (R.nextFloat() * 2f - 1f) * 10f;
            pl.tilt = (R.nextFloat() * 2f - 1f) * 5f;

            List<String> big = new ArrayList<>(java.util.Arrays.asList(BIG));
            List<String> med = new ArrayList<>(java.util.Arrays.asList(MED));
            List<String> small = new ArrayList<>(java.util.Arrays.asList(SMALL));
            Collections.shuffle(big, R);
            Collections.shuffle(med, R);
            Collections.shuffle(small, R);
            List<Item> jobs = new ArrayList<>();
            for (int i = 0; i < 3; i++) jobs.add(job(big.get(i), 0, 84f + R.nextFloat() * 28f));
            for (int i = 0; i < 5; i++) jobs.add(job(med.get(i), 1, 46f + R.nextFloat() * 22f));
            for (int i = 0; i < small.size(); i++) jobs.add(job(small.get(i), 2, 16f + R.nextFloat() * 10f));

            for (Item j : jobs) {
                float s = j.s;
                boolean ok = false;
                for (int n = 0; n < 5 && !ok; n++) {
                    float rr = s * radiusFactor(j.name);
                    float f = j.group == 0 ? 0.12f : (j.group == 1 ? 0.25f : 0.30f);
                    float lo = (0.5f - f) * s;                 // sebagian ikon boleh terpotong tepi gambar
                    float bestScore = -1f, bx = 0f, by = 0f;
                    boolean found = false;
                    for (int t = 0; t < 400; t++) {
                        float cx = lo + R.nextFloat() * (W - 2f * lo);
                        float cy = lo + R.nextFloat() * (H - 2f * lo);
                        boolean good = true;
                        for (RectF q : block) {
                            if (distRect(cx, cy, q) < rr * 0.9f) {
                                good = false;
                                break;
                            }
                        }
                        if (!good) continue;
                        float m = 1e9f;
                        for (Item o : pl.items) {
                            m = Math.min(m, (float) Math.hypot(cx - o.cx, cy - o.cy) - (rr + o.r));
                        }
                        if (m < 8f) continue;
                        float sc = Math.min(m, 150f) + R.nextFloat() * 18f;
                        if (sc > bestScore) {
                            bestScore = sc;
                            bx = cx;
                            by = cy;
                            found = true;
                        }
                    }
                    if (found) {
                        Item it = new Item();
                        it.name = j.name;
                        it.group = j.group;
                        it.s = s;
                        it.r = rr;
                        it.cx = bx;
                        it.cy = by;
                        it.rot = (R.nextFloat() * 2f - 1f) * (j.group == 2 ? 25f : 18f);
                        pl.items.add(it);
                        ok = true;
                    } else {
                        s *= 0.86f;      // tidak muat: kecilkan lalu coba lagi
                    }
                }
            }
            return pl;
        }

        private static Item job(String name, int group, float s) {
            Item it = new Item();
            it.name = name;
            it.group = group;
            it.s = s;
            return it;
        }

        @Override public void draw(Canvas c) {
            int w = getBounds().width();
            int h = getBounds().height();
            if (w <= 0 || h <= 0) return;
            final float kk = w / 390f;
            if (plan == null || planW != w || planH != h) {
                plan = layout(w, h);
                planW = w;
                planH = h;
            }

            // gradasi dasar
            p.setStyle(Paint.Style.FILL);
            p.setShader(new LinearGradient(w * 0.25f, 0, w * 0.75f, h, th.bg, new float[]{0f, 0.52f, 1f},
                    Shader.TileMode.CLAMP));
            p.setAlpha(255);
            c.drawRect(0, 0, w, h, p);
            p.setShader(null);

            // titik halus (jarak 22)
            p.setColor(th.ico);
            p.setAlpha(Math.round(th.dotA * 255f));
            for (float y = 2f * kk; y < h; y += 22f * kk) {
                for (float x = 2f * kk; x < w; x += 22f * kk) c.drawCircle(x, y, kk, p);
            }

            // cahaya lembut dan tiga cincin di tengah
            float mx0 = w / 2f, my0 = h / 2f;
            p.setShader(new RadialGradient(mx0, my0, 300f * kk, th.glow, th.glow & 0x00FFFFFF, Shader.TileMode.CLAMP));
            p.setAlpha(255);
            c.drawCircle(mx0, my0, 300f * kk, p);
            p.setShader(null);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(Math.max(1.5f, 0.8f * kk));
            float[] rings = {150f, 215f, 280f};
            for (int i = 0; i < rings.length; i++) {
                p.setColor(th.ico);
                p.setAlpha(Math.round((0.10f - i * 0.025f) * 255f));
                c.drawCircle(mx0, my0, rings[i] * kk, p);
            }

            // garis kecepatan di pojok
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setStrokeWidth(2f * kk);
            p.setColor(th.ico);
            p.setAlpha(Math.round(0.12f * 255f));
            float dh = h / kk - 772f;                  // geser garis bawah mengikuti tinggi gambar
            float[][] lines = {{-20, 60, 120, -30}, {-20, 86, 150, -12}, {300, 742 + dh, 420, 640 + dh}, {330, 760 + dh, 430, 690 + dh}};
            for (float[] l : lines) c.drawLine(l[0] * kk, l[1] * kk, l[2] * kk, l[3] * kk, p);
            p.setStrokeCap(Paint.Cap.BUTT);

            // petir besar di belakang semua isi: isi gradasi samar + tepi tipis
            float bh = Math.min(h * 0.82f, w * 0.86f * BoltView.BOX_H / BoltView.BOX_W);
            float bcx = mx0 + plan.jx * kk, bcy = my0 + plan.jy * kk;
            shape(bcx, bcy, bh);
            c.save();
            c.rotate(plan.tilt, bcx, bcy);
            Shader grad = new LinearGradient(0, bcy - bh / 2f, 0, bcy + bh / 2f, th.b1, th.b2, Shader.TileMode.CLAMP);
            p.setStyle(Paint.Style.FILL);
            p.setShader(grad);
            p.setAlpha(Math.round(th.bigA * 255f));
            c.drawPath(path, p);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeJoin(Paint.Join.ROUND);
            p.setStrokeWidth(Math.max(2f, 1.4f * kk));
            p.setAlpha(Math.round(th.bigS * 255f));
            c.drawPath(path, p);
            p.setShader(null);
            c.restore();

            // ikon acak
            for (Item it : plan.items) drawItem(c, it, kk);
        }

        private void drawItem(Canvas c, Item it, float kk) {
            float cx = it.cx * kk, cy = it.cy * kk, sz = it.s * kk;
            boolean isBolt = "bolt".equals(it.name);
            float a = isBolt ? th.icoA * 2.4f : th.icoA * (it.group == 0 ? 1f : (it.group == 1 ? 1.1f : 1.35f));
            RectF lb = new RectF(cx - sz, cy - sz, cx + sz, cy + sz);
            int sv = c.saveLayerAlpha(lb, Math.min(255, Math.round(a * 255f)));   // satu lapisan: tumpang tindih garis tidak menebal
            if (isBolt) {
                shape(cx, cy, 70f * it.s / 36f * kk);
                c.save();
                c.rotate(it.rot, cx, cy);
                p.setStyle(Paint.Style.FILL);
                p.setColor(th.ico);
                p.setAlpha(255);
                c.drawPath(path, p);
                c.restore();
            } else {
                PosterIcons.Shape sh = PosterIcons.get(it.name);
                if (sh != null) {
                    mx.reset();
                    mx.postTranslate(-12f, -12f);
                    mx.postScale(sz / 24f, sz / 24f);
                    mx.postRotate(it.rot);
                    mx.postTranslate(cx, cy);
                    p.setStyle(Paint.Style.STROKE);
                    p.setStrokeCap(Paint.Cap.ROUND);
                    p.setStrokeJoin(Paint.Join.ROUND);
                    p.setStrokeWidth((it.s >= 80f ? 1.5f : (it.s >= 45f ? 1.3f : 1.1f)) * kk);   // tebal tetap, tidak ikut membesar
                    p.setColor(th.ico);
                    for (Path q : sh.strong) {
                        q.transform(mx, tmp);
                        p.setAlpha(255);
                        c.drawPath(tmp, p);
                    }
                    for (Path q : sh.fine) {
                        q.transform(mx, tmp);
                        p.setAlpha(140);
                        c.drawPath(tmp, p);
                    }
                    p.setStrokeCap(Paint.Cap.BUTT);
                }
            }
            c.restoreToCount(sv);
        }

        @Override public void setAlpha(int a) {}

        @Override public void setColorFilter(ColorFilter cf) {}

        @Override public int getOpacity() {
            return PixelFormat.OPAQUE;
        }
    }

    /** Kotak sebuah View dalam koordinat root. Teks diperketat selebar tulisannya (bukan selebar kolom). */
    private static RectF boundsIn(View v, View root) {
        float x = 0f, y = 0f;
        View cur = v;
        while (cur != root) {
            x += cur.getLeft();
            y += cur.getTop();
            if (!(cur.getParent() instanceof View)) return null;
            cur = (View) cur.getParent();
        }
        float w = v.getWidth();
        if (v instanceof TextView) {
            android.text.Layout l = ((TextView) v).getLayout();
            if (l != null && l.getLineCount() > 0) {
                w = Math.min(w, l.getLineWidth(0) + v.getPaddingLeft() + v.getPaddingRight());
            }
        }
        return new RectF(x, y, x + w, y + v.getHeight());
    }

    // ---------------------------------------------------------------- bagian gambar

    private static final class Series {
        String name, title, unit, avgText;
        int[] data;
        float divisor = 1f;
        int color;
    }

    /** Seri untuk grafik di gambar: ping, lalu FPS, suhu, CPU (yang pertama punya data cukup). */
    private static Series pickSeries(SessionLog.Entry e) {
        Series s = new Series();
        if (SessionLog.count(e.ping) >= 2) {
            s.name = "Ping";
            s.title = "Ping selama bermain";
            s.unit = "ms";
            s.data = e.ping;
            s.color = 0xFF64D2FF;
            s.avgText = SessionLog.avg(e.ping) + " ms";
        } else if (SessionLog.count(e.fps) >= 2) {
            s.name = "FPS";
            s.title = "FPS selama bermain";
            s.unit = "fps";
            s.data = e.fps;
            s.color = 0xFF30D158;
            s.avgText = SessionLog.avg(e.fps) + " fps";
        } else if (SessionLog.count(e.temp10) >= 2) {
            s.name = "Suhu";
            s.title = "Suhu selama bermain";
            s.unit = "°C";
            s.data = e.temp10;
            s.divisor = 10f;
            s.color = 0xFFFF9F0A;
            s.avgText = SessionLog.dec1(SessionLog.avg(e.temp10) / 10.0) + "°C";
        } else if (SessionLog.count(e.cpu) >= 2) {
            s.name = "CPU";
            s.title = "CPU selama bermain";
            s.unit = "%";
            s.data = e.cpu;
            s.color = 0xFF0A84FF;
            s.avgText = SessionLog.avg(e.cpu) + "%";
        } else {
            return null;
        }
        return s;
    }

    private static LinearLayout.LayoutParams lp(float k, int topMargin) {
        LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        l.topMargin = Math.round(topMargin * k);
        return l;
    }

    private static TextView text(Context c, String s, float k, float size, int color, boolean bold) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextColor(color);
        t.setTextSize(TypedValue.COMPLEX_UNIT_PX, size * k);
        t.setIncludeFontPadding(false);
        if (bold) t.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        return t;
    }

    private static GradientDrawable round(int fill, int stroke, float radiusPx, float k) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(radiusPx);
        if (stroke != 0) g.setStroke(Math.max(1, Math.round(0.5f * k)), stroke);
        return g;
    }

    private static View iconTile(Context c, String pkg, String label, float k, int sizeDp, int radiusDp) {
        int px = Math.round(sizeDp * k);
        final float rad = radiusDp * k;
        android.graphics.drawable.Drawable d = Ui.gameIcon(c, pkg);
        View v;
        if (d != null) {
            // bulatkan sudutnya lewat bitmap: pemotongan lewat outline tidak berlaku di kanvas perangkat lunak
            android.graphics.Bitmap bm = android.graphics.Bitmap.createBitmap(px, px, android.graphics.Bitmap.Config.ARGB_8888);
            android.graphics.Canvas cv = new android.graphics.Canvas(bm);
            d.setBounds(0, 0, px, px);
            d.draw(cv);
            android.graphics.Paint mask = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
            mask.setXfermode(new android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.DST_IN));
            android.graphics.Bitmap m = android.graphics.Bitmap.createBitmap(px, px, android.graphics.Bitmap.Config.ARGB_8888);
            new android.graphics.Canvas(m).drawRoundRect(new android.graphics.RectF(0, 0, px, px), rad, rad,
                    new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG));
            cv.drawBitmap(m, 0, 0, mask);
            m.recycle();
            android.widget.ImageView iv = new android.widget.ImageView(c);
            iv.setImageBitmap(bm);
            iv.setScaleType(android.widget.ImageView.ScaleType.FIT_XY);
            iv.setLayoutParams(new LinearLayout.LayoutParams(px, px));
            return iv;
        } else {
            android.widget.FrameLayout t = new android.widget.FrameLayout(c);
            GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TL_BR, SessionLog.iconColors(label));
            g.setCornerRadius(rad);
            t.setBackground(g);
            android.widget.ImageView gi = new android.widget.ImageView(c);
            gi.setImageResource(R.drawable.ic_gamepad);
            gi.setColorFilter(0xFFFFFFFF);
            int gs = Math.round(px * 0.52f);
            t.addView(gi, new android.widget.FrameLayout.LayoutParams(gs, gs, Gravity.CENTER));
            v = t;
        }
        v.setLayoutParams(new LinearLayout.LayoutParams(px, px));
        return v;
    }

    private static View miniTile(Context c, String label, String value, int color, float k, Theme th) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        int px = Math.round(12 * k), py = Math.round(12 * k);
        l.setPadding(px, py, px, py);
        l.setBackground(round(th.pane, th.paneb, 20 * k, k));
        TextView b = text(c, value, k, 18, color, true);
        b.setSingleLine(true);
        b.setLetterSpacing(-0.02f);
        l.addView(b);
        TextView a = text(c, label, k, 9.5f, th.t2, false);
        a.setSingleLine(true);
        LinearLayout.LayoutParams al = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        al.topMargin = Math.round(3 * k);
        l.addView(a, al);
        return l;
    }

    // ---------------------------------------------------------------- simpan ke Galeri

    /** Nama berkas aman: GameBoost_NamaGame_20261129_2140.png */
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
     * di bawahnya ke folder Pictures/GameBoost (butuh izin penyimpanan). Mengembalikan Uri
     * (null di Android 9 ke bawah, tempat Uri tidak tersedia). Melempar Exception bila gagal.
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
        MediaScannerConnection.scanFile(ctx, new String[]{f.getAbsolutePath()}, new String[]{"image/png"}, null);
        return null;
    }
}
