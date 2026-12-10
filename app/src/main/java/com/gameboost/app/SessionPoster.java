package com.gameboost.app;

import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BlurMaskFilter;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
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
import java.util.List;
import java.util.Locale;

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
        root.setBackground(new Backdrop(th));

        LinearLayout col = new LinearLayout(ctx);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(Math.round(28 * k), Math.round(30 * k), Math.round(28 * k), Math.round(24 * k));
        root.addView(col, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));

        // kepala: logo + nama aplikasi, tanggal di kanan
        LinearLayout head = new LinearLayout(ctx);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.addView(new Logo(ctx), new LinearLayout.LayoutParams(Math.round(40 * k), Math.round(40 * k)));
        TextView brand = text(ctx, "GameBoost", k, 18, th.t1, true);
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
        col.addView(head);

        // lama bermain, besar
        TextView cap = text(ctx, "AKU MAIN SELAMA", k, 12, th.t3, true);
        cap.setLetterSpacing(0.14f);
        col.addView(cap, lp(k, 34));
        TextView big = text(ctx, "", k, 72, th.t1, true);
        big.setText(SessionLog.bigDuration(e.durMs));
        big.setLetterSpacing(-0.045f);
        big.setSingleLine(true);
        col.addView(big, lp(k, 10));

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
                r.addView(miniTile(ctx, t[0], t[1], th.tone(t[2]), k, th), tl);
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
        foot.addView(text(ctx, "Main lebih lega dengan GameBoost", k, 12.5f, th.t2, true));
        col.addView(foot, lp(k, 22));

        root.measure(View.MeasureSpec.makeMeasureSpec(WIDTH, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        int h = root.getMeasuredHeight();
        root.layout(0, 0, WIDTH, h);
        Bitmap b = Bitmap.createBitmap(WIDTH, h, Bitmap.Config.ARGB_8888);
        root.draw(new Canvas(b));
        return b;
    }

    // ---------------------------------------------------------------- warna menurut tema

    private static final class Theme {
        final boolean dk;
        final int t1, t2, t3, pane, paneb, gbg, gfg, obg, ofg, rbg, rfg, bolt, b1, b2, bigAlpha;

        Theme(boolean dark) {
            dk = dark;
            t1 = dark ? 0xFFFFFFFF : 0xFF0E1726;
            t2 = dark ? 0xFFC9DCFF : 0xFF3A4A62;
            t3 = dark ? 0xFFA9BEE0 : 0xFF5B6B82;
            pane = dark ? 0x17FFFFFF : 0xFFFFFFFF;
            paneb = dark ? 0x24FFFFFF : 0xFFDCE6F4;
            gbg = dark ? 0x333DD68C : 0xFFE3F5EB;
            gfg = dark ? 0xFF7DF0B8 : 0xFF0F7B4F;
            obg = dark ? 0x2EFFAA46 : 0xFFFBEBD7;
            ofg = dark ? 0xFFFFC27A : 0xFF8A4506;
            rbg = dark ? 0x33FF453A : 0xFFFBE0DE;
            rfg = dark ? 0xFFFF8A82 : 0xFFC5302B;
            bolt = dark ? 0xFFDDF0FF : 0xFF0A6CE0;
            b1 = dark ? 0xFF8FD0FF : 0xFF5CB8FF;
            b2 = dark ? 0xFF2B8CFF : 0xFF0A6CE0;
            bigAlpha = dark ? 26 : 40;        // sangat samar supaya tetap jadi latar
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
     * Latar gambar: gradasi miring, petir besar di tengah di belakang semua isi (isi samar, tepi tipis, cahaya lembut),
     * dan beberapa petir kecil melayang di tepi.
     */
    private static final class Backdrop extends Drawable {
        private final Theme th;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();
        /** kiri, atas, lebar, tinggi pada kotak desain 390 x 760. */
        private final float[][] floaters = {
                {9, 250, 11, 20}, {11, 520, 8, 15}, {370, 230, 12, 22}, {371, 470, 9, 17}, {369, 360, 10, 19}};   // hanya di lajur tepi, tidak menimpa isi

        Backdrop(Theme t) {
            th = t;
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

        @Override public void draw(Canvas c) {
            int w = getBounds().width();
            int h = getBounds().height();
            if (w <= 0 || h <= 0) return;
            int[] cols = th.dk ? new int[]{0xFF0B2260, 0xFF07142E, 0xFF050B1C}
                    : new int[]{0xFFCFE3FF, 0xFFEAF1FB, 0xFFFBEFEA};
            p.setStyle(Paint.Style.FILL);
            p.setShader(new LinearGradient(w * 0.25f, 0, w * 0.75f, h, cols, new float[]{0f, 0.52f, 1f},
                    Shader.TileMode.CLAMP));
            c.drawRect(0, 0, w, h, p);
            p.setShader(null);

            // petir besar di tengah
            float bh = Math.min(h * 0.82f, w * 0.86f * BoltView.BOX_H / BoltView.BOX_W);
            float cx = w / 2f, cy = h / 2f;
            shape(cx, cy, bh);
            // cahaya lembut di belakangnya
            p.setStyle(Paint.Style.FILL);
            p.setColor(th.b2);
            p.setAlpha(Math.min(255, Math.round(th.bigAlpha * 1.2f)));
            p.setMaskFilter(new BlurMaskFilter(w * 0.056f, BlurMaskFilter.Blur.NORMAL));
            c.drawPath(path, p);
            p.setMaskFilter(null);
            // isi
            p.setShader(new LinearGradient(0, cy - bh / 2f, 0, cy + bh / 2f, th.b1, th.b2, Shader.TileMode.CLAMP));
            p.setAlpha(th.bigAlpha);
            c.drawPath(path, p);
            p.setShader(null);
            // tepi tipis
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeJoin(Paint.Join.ROUND);
            p.setStrokeWidth(Math.max(2f, 1.0f * w / 390f));
            p.setShader(new LinearGradient(0, cy - bh / 2f, 0, cy + bh / 2f, th.b1, th.b2, Shader.TileMode.CLAMP));
            p.setAlpha(th.dk ? 60 : 80);
            c.drawPath(path, p);
            p.setShader(null);

            // petir kecil di tepi
            p.setStyle(Paint.Style.FILL);
            for (float[] f : floaters) {
                float sx = w / 390f;
                float fh = f[3] * sx;
                shape(f[0] * sx + f[2] * sx / 2f, f[1] / 760f * h + fh / 2f, fh);
                p.setColor(th.bolt);
                p.setAlpha(120);
                c.drawPath(path, p);
            }
        }

        @Override public void setAlpha(int a) {}

        @Override public void setColorFilter(ColorFilter cf) {}

        @Override public int getOpacity() {
            return PixelFormat.OPAQUE;
        }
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
