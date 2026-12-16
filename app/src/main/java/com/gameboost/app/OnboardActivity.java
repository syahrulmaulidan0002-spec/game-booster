package com.gameboost.app;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Canvas;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PathMeasure;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import android.animation.ValueAnimator;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Pemasangan pertama kali: sambutan, pilih game, beri izin, siap. Selesai: simpan penanda "onboarded" lalu buka Beranda.
 * Tombol Kembali sistem mundur satu langkah.
 */
public class OnboardActivity extends Activity {

    static final String KEY_ONBOARDED = "onboarded";

    private static final int STEPS = 4;
    private static final String S_STEP = "onb_step", S_SEL = "onb_sel", S_INIT = "onb_init";

    private final Handler handler = new Handler(Looper.getMainLooper());
    private boolean createdDark;
    private boolean busy;
    private boolean finishing;
    private int step = 0;

    private FrameLayout root;
    private final View[] steps = new View[STEPS];
    private LinearLayout progress;
    private final View[] progFill = new View[3];
    private View splash;
    private Runnable splashEnd;

    // pilih game
    private final List<GameItem> shown = new ArrayList<>();
    private final Set<String> sel = new LinkedHashSet<>();
    private boolean selInit;
    private boolean appsLoaded;
    private int detectedCount;
    private TextView gamesSub;
    private LinearLayout gamesBox;
    private DzBtn gamesBtn;

    // beri izin
    private final List<String> permIds = new ArrayList<>();
    private final Map<String, FrameLayout> permHolder = new HashMap<>();
    private final Map<String, Boolean> permState = new HashMap<>();
    private View meterFill;
    private TextView meterCnt;
    private DzBtn permBtn;
    private boolean meterShown;

    // siap
    private OnboardRing ring;
    private TextView doneSub;
    private View shizukuCard;

    @Override
    protected void attachBaseContext(Context b) {
        super.attachBaseContext(Tone.wrap(b));
    }

    @Override
    protected void onCreate(Bundle s) {
        super.onCreate(s);
        createdDark = Tone.dark;
        for (String id : PermKit.ORDER) {
            if (!PermKit.SHIZUKU.equals(id)) permIds.add(id);
        }
        if (s != null) {
            step = Math.max(0, Math.min(STEPS - 1, s.getInt(S_STEP, 0)));
            selInit = s.getBoolean(S_INIT, false);
            String[] a = s.getStringArray(S_SEL);
            if (a != null) Collections.addAll(sel, a);
        }
        Dz.window(this);
        root = new FrameLayout(this);
        Dz.insets(root);
        steps[0] = buildWelcome();
        steps[1] = buildGames();
        steps[2] = buildPerms();
        steps[3] = buildDone();
        for (int i = 0; i < STEPS; i++) {
            root.addView(steps[i], new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT));
            steps[i].setVisibility(i == step ? View.VISIBLE : View.GONE);
        }
        buildProgress();
        progress.setAlpha(step > 0 ? 1f : 0f);
        for (int j = 0; j < 3; j++) progFill[j].setScaleX(j < step ? 1f : 0f);
        setContentView(root);
        loadApps();
        if (s == null && Motion.enabled(this)) {
            buildSplash();
        } else {
            if (step == 3) startRing(0);
            if (s == null) enterStep(steps[step]);
        }
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putInt(S_STEP, step);
        out.putBoolean(S_INIT, selInit);
        out.putStringArray(S_SEL, sel.toArray(new String[0]));
    }

    @Override
    protected void onResume() {
        super.onResume();
        Tone.sync(this);
        if (Tone.wantDark(getApplicationContext()) != createdDark) {
            recreate();
            return;
        }
        PermKit.resume(this);
        refreshPerms();
        refreshDone();
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }

    @Override
    public void onBackPressed() {
        if (finishing) return;
        if (busy) return;
        if (step > 0) {
            go(step - 1);
        } else {
            super.onBackPressed();
        }
    }

    // ---------------------------------------------------------------- bahan umum

    private int dp(float v) {
        return Dz.dp(this, v);
    }

    /** Satu langkah: kolom dengan jarak tepi sama seperti prototipe. topDp = jarak atas di bawah status bar. */
    private LinearLayout stepRoot(float topDp) {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setPadding(dp(22), dp(topDp), dp(22), dp(28));
        return l;
    }

    private ScrollView scroller() {
        ScrollView sv = new ScrollView(this);
        sv.setVerticalScrollBarEnabled(false);
        sv.setOverScrollMode(View.OVER_SCROLL_NEVER);
        sv.setFillViewport(false);
        return sv;
    }

    private TextView title(CharSequence s, float sp) {
        TextView t = Dz.t(this, s, sp, Dz.ink(), 700);
        t.setLetterSpacing(-0.025f);
        t.setLineSpacing(0f, 1.08f);
        return t;
    }

    private FrameLayout tile(int res, int bg, int ink, float sizeDp, float radiusDp) {
        FrameLayout f = new FrameLayout(this);
        f.setBackground(Dz.solid(this, bg, radiusDp));
        ImageView i = new ImageView(this);
        i.setImageResource(res);
        i.setColorFilter(ink);
        int s = Math.round(dp(sizeDp) * 0.55f);
        f.addView(i, new FrameLayout.LayoutParams(s, s, Gravity.CENTER));
        f.setLayoutParams(new LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp)));
        return f;
    }

    private View appIcon(float sizeDp, float radiusDp, float boltWDp, float boltHDp) {
        FrameLayout f = new FrameLayout(this);
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0xFF2F8BF7, 0xFF1A5FCB});
        g.setCornerRadius(dp(radiusDp));
        f.setBackground(g);
        f.setElevation(dp(10));
        if (Build.VERSION.SDK_INT >= 28) {
            f.setOutlineSpotShadowColor(0xFF1A5FCB);
            f.setOutlineAmbientShadowColor(0x661A5FCB);
        }
        OnboardBolt b = new OnboardBolt(this);
        f.addView(b, new FrameLayout.LayoutParams(dp(boltWDp), dp(boltHDp), Gravity.CENTER));
        f.setLayoutParams(new LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp)));
        return f;
    }

    /** Muncul naik 16 dp sambil memudar, seperti masuknya layar di prototipe. */
    private void enterStep(View v) {
        if (!Motion.enabled(this)) return;
        v.setAlpha(0f);
        v.setTranslationY(dp(16));
        v.animate().alpha(1f).translationY(0f).setDuration(600).setInterpolator(Motion.IOS).start();
    }

    // ---------------------------------------------------------------- 1. sambutan

    private View buildWelcome() {
        LinearLayout r = stepRoot(16);
        ScrollView sv = scroller();
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);

        LinearLayout.LayoutParams il = new LinearLayout.LayoutParams(dp(84), dp(84));
        il.topMargin = dp(34);
        il.setMarginStart(dp(2));
        View ico = appIcon(84, 23, 36, 46);
        ico.setLayoutParams(il);
        c.addView(ico);

        TextView t = title("Selamat datang di GameBoost", 31);
        c.addView(t, Dz.mw(this, 26));
        TextView sub = Dz.body(this, "Bikin HP yang kurang kencang tetap enak dipakai main.", 14.5f, Dz.mut());
        c.addView(sub, Dz.mw(this, 8));

        LinearLayout vals = new LinearLayout(this);
        vals.setOrientation(LinearLayout.VERTICAL);
        vals.addView(valueRow(R.drawable.dz_snow, Dz.tint(Dz.PRI, 0.13f), Dz.PRI,
                "Aplikasi latar dibekukan", "Tenaga HP fokus ke game, bukan aplikasi lain."), Dz.mw(this, 0));
        vals.addView(valueRow(R.drawable.dz_wifi, Dz.tint(Dz.OK, 0.13f), Dz.OK,
                "Ping lebih stabil", "Internet di latar belakang diputus selama main."), Dz.mw(this, 14));
        vals.addView(valueRow(R.drawable.dz_timer, Dz.amberBg(), Dz.amberInk(),
                "Pengingat istirahat", "Diingatkan saat main terlalu lama."), Dz.mw(this, 14));
        c.addView(vals, Dz.mw(this, 30));
        sv.addView(c, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        r.addView(sv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        TextView small = Dz.body(this, "Berikutnya kamu memilih game, lalu memberi beberapa izin.", 12, Dz.mut());
        small.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams sl = Dz.mw(this, 12);
        sl.bottomMargin = dp(6);
        r.addView(small, sl);
        DzBtn go = new DzBtn(this, DzBtn.PRIMARY, "Mulai", 0);
        go.setOnClickListener(v -> go(1));
        r.addView(go, Dz.mw(this, 0));
        return r;
    }

    private View valueRow(int icon, int bg, int ink, String title, String desc) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        FrameLayout t = tile(icon, bg, ink, 38, 11);
        LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(dp(38), dp(38));
        tl.setMarginEnd(dp(14));
        row.addView(t, tl);
        LinearLayout tx = new LinearLayout(this);
        tx.setOrientation(LinearLayout.VERTICAL);
        tx.addView(Dz.t(this, title, 15, Dz.ink(), 600));
        TextView d = Dz.body(this, desc, 13, Dz.mut());
        d.setLineSpacing(0f, 1.2f);
        tx.addView(d, Dz.mw(this, 2));
        row.addView(tx, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        return row;
    }

    // ---------------------------------------------------------------- 2. pilih game

    private View buildGames() {
        LinearLayout r = stepRoot(40);
        r.addView(title("Pilih game kamu", 27));
        gamesSub = Dz.body(this, "Sebentar, GameBoost sedang mencari game di HP ini.", 14.5f, Dz.mut());
        r.addView(gamesSub, Dz.mw(this, 8));
        ScrollView sv = scroller();
        gamesBox = new LinearLayout(this);
        gamesBox.setOrientation(LinearLayout.VERTICAL);
        sv.addView(gamesBox, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        sl.topMargin = dp(20);
        r.addView(sv, sl);
        gamesBtn = new DzBtn(this, DzBtn.PRIMARY, "Lanjut", 0);
        gamesBtn.setOnClickListener(v -> go(2));
        r.addView(gamesBtn, Dz.mw(this, 12));
        drawGames();
        return r;
    }

    /** Cari aplikasi yang bisa dibuka di HP ini dengan pengenal game lama, di utas latar. */
    private void loadApps() {
        final Context app = getApplicationContext();
        new Thread(new Runnable() {
            @Override public void run() {
                final List<GameItem> games = new ArrayList<>();
                final List<GameItem> others = new ArrayList<>();
                try {
                    PackageManager pm = app.getPackageManager();
                    Intent main = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
                    List<ResolveInfo> apps = pm.queryIntentActivities(main, 0);
                    Set<String> seen = new HashSet<>();
                    for (ResolveInfo ri : apps) {
                        String pkg = ri.activityInfo.packageName;
                        if (pkg.equals(app.getPackageName()) || !seen.add(pkg)) continue;
                        boolean game = GameDetect.detect(pkg, ri.activityInfo.applicationInfo);
                        GameItem it = new GameItem(pkg, String.valueOf(ri.loadLabel(pm)), ri.loadIcon(pm), game);
                        if (game) games.add(it);
                        else others.add(it);
                    }
                } catch (Throwable ignored) { }
                Comparator<GameItem> byLabel = new Comparator<GameItem>() {
                    @Override public int compare(GameItem a, GameItem b) {
                        return a.label.compareToIgnoreCase(b.label);
                    }
                };
                Collections.sort(games, byLabel);
                Collections.sort(others, byLabel);
                runOnUiThread(new Runnable() {
                    @Override public void run() {
                        if (isFinishing() || isDestroyed()) return;
                        shown.clear();
                        detectedCount = games.size();
                        if (!games.isEmpty()) {
                            shown.addAll(games);
                        } else {
                            shown.addAll(others.subList(0, Math.min(80, others.size())));
                        }
                        appsLoaded = true;
                        if (!selInit) {
                            selInit = true;
                            if (!games.isEmpty()) {
                                for (GameItem g : games) sel.add(g.pkg);
                            }
                        }
                        drawGames();
                    }
                });
            }
        }, "gb-onboard-apps").start();
    }

    private void drawGames() {
        if (gamesBox == null) return;
        gamesBox.removeAllViews();
        if (!appsLoaded) {
            gamesSub.setText("Sebentar, GameBoost sedang mencari game di HP ini.");
        } else if (detectedCount > 0) {
            gamesSub.setText("GameBoost menemukan " + detectedCount + " game di HP ini. Pilih yang mau dibantu.");
        } else {
            gamesSub.setText("GameBoost belum menemukan game otomatis. Pilih aplikasi yang mau dibantu.");
        }
        if (appsLoaded && shown.isEmpty()) {
            TextView t = Dz.body(this, "Tidak ada aplikasi yang bisa dipilih. Game bisa ditambahkan nanti dari Beranda.",
                    13.5f, Dz.mut());
            gamesBox.addView(t, Dz.mw(this, 4));
        }
        for (int i = 0; i < shown.size(); i++) {
            gamesBox.addView(gameCard(shown.get(i)), Dz.mw(this, i == 0 ? 0 : 8));
        }
        updateGamesBtn();
    }

    private View gameCard(final GameItem g) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setBackground(Dz.card(this, 18));
        card.setPadding(dp(14), dp(12), dp(14), dp(12));
        card.setClickable(true);
        card.addView(roundIcon(g, 50, 13), new LinearLayout.LayoutParams(dp(50), dp(50)));
        TextView n = Dz.t(this, g.label, 15, Dz.ink(), 600);
        n.setSingleLine(true);
        n.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams nl = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        nl.setMarginStart(dp(14));
        nl.setMarginEnd(dp(10));
        card.addView(n, nl);
        final FrameLayout box = new FrameLayout(this);
        ImageView ck = new ImageView(this);
        ck.setImageResource(R.drawable.dz_check);
        ck.setColorFilter(0xFFFFFFFF);
        ck.setTag("ck");
        box.addView(ck, new FrameLayout.LayoutParams(dp(14), dp(14), Gravity.CENTER));
        card.addView(box, new LinearLayout.LayoutParams(dp(24), dp(24)));
        styleBox(box, sel.contains(g.pkg));
        card.setOnClickListener(v -> {
            boolean on = !sel.contains(g.pkg);
            if (on) sel.add(g.pkg);
            else sel.remove(g.pkg);
            styleBox(box, on);
            updateGamesBtn();
        });
        Motion.press(card);
        return card;
    }

    private void styleBox(FrameLayout box, boolean on) {
        GradientDrawable d = new GradientDrawable();
        d.setCornerRadius(dp(7));
        if (on) {
            d.setColor(Dz.PRI);
            d.setStroke(dp(2), Dz.PRI);
        } else {
            d.setColor(0x00000000);
            d.setStroke(dp(2), 0xFFAEBBD0);
        }
        box.setBackground(d);
        View ck = box.findViewWithTag("ck");
        if (ck != null) ck.setVisibility(on ? View.VISIBLE : View.INVISIBLE);
    }

    private void updateGamesBtn() {
        if (gamesBtn == null) return;
        gamesBtn.setLabel(sel.isEmpty() ? "Lewati" : "Lanjut");
    }

    private View roundIcon(GameItem g, float sizeDp, float radiusDp) {
        ImageView iv = new ImageView(this);
        iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
        Drawable d = g.icon;
        if (d != null) {
            Drawable.ConstantState cs = d.getConstantState();
            if (cs != null) d = cs.newDrawable(getResources()).mutate();
            iv.setImageDrawable(d);
        }
        final float rad = dp(radiusDp);
        iv.setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View view, Outline o) {
                o.setRoundRect(0, 0, view.getWidth(), view.getHeight(), rad);
            }
        });
        iv.setClipToOutline(true);
        return iv;
    }

    // ---------------------------------------------------------------- 3. beri izin

    private View buildPerms() {
        LinearLayout r = stepRoot(40);
        r.addView(title("Beri izin", 27));
        r.addView(Dz.body(this, "Tiap izin dipakai satu fitur. Semuanya bisa diatur lagi di Pengaturan.", 14.5f,
                Dz.mut()), Dz.mw(this, 8));

        LinearLayout meter = new LinearLayout(this);
        meter.setOrientation(LinearLayout.HORIZONTAL);
        meter.setGravity(Gravity.CENTER_VERTICAL);
        meter.setBackground(Dz.card(this, 18));
        meter.setPadding(dp(14), dp(12), dp(14), dp(12));
        FrameLayout track = new FrameLayout(this);
        track.setBackground(Dz.solid(this, Dz.track(), 5));
        meterFill = new View(this);
        meterFill.setBackground(Dz.solid(this, Dz.PRI, 5));
        meterFill.setPivotX(0f);
        meterFill.setScaleX(0f);
        track.addView(meterFill, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        meter.addView(track, new LinearLayout.LayoutParams(0, dp(5), 1f));
        meterCnt = Dz.t(this, "0 dari " + permIds.size(), 13, Dz.ink(), 700);
        LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        cl.setMarginStart(dp(12));
        meter.addView(meterCnt, cl);
        r.addView(meter, Dz.mw(this, 14));

        ScrollView sv = scroller();
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        sv.addView(list, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        List<String> g1 = new ArrayList<>();
        List<String> g2 = new ArrayList<>();
        for (String id : permIds) {
            if (PermKit.OVERLAY.equals(id) || PermKit.DND.equals(id) || PermKit.NOTIF_ACCESS.equals(id)
                    || PermKit.USAGE.equals(id)) g1.add(id);
            else g2.add(id);
        }
        permGroup(list, "UNTUK MODE GAME", g1);
        permGroup(list, "PENDUKUNG", g2);
        LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        r.addView(sv, sl);

        permBtn = new DzBtn(this, DzBtn.PRIMARY, "Lanjut, atur sisanya nanti", 0);
        permBtn.setOnClickListener(v -> go(3));
        r.addView(permBtn, Dz.mw(this, 12));
        return r;
    }

    private void permGroup(LinearLayout list, String label, List<String> ids) {
        if (ids.isEmpty()) return;
        TextView g = Dz.t(this, label, 11.5f, Dz.mut(), 700);
        g.setLetterSpacing(0.08f);
        LinearLayout.LayoutParams gl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        gl.topMargin = dp(16);
        gl.bottomMargin = dp(8);
        gl.setMarginStart(dp(6));
        list.addView(g, gl);
        LinearLayout card = Dz.cardBox(this);
        for (int i = 0; i < ids.size(); i++) {
            if (i > 0) {
                View dv = new View(this);
                dv.setBackgroundColor(Dz.line());
                card.addView(dv, Dz.dividerLp(this, 64));
            }
            card.addView(permRow(ids.get(i)));
        }
        list.addView(card);
    }

    private View permRow(final String id) {
        PermKit.Info p = PermKit.info(id);
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(14), dp(12), dp(14), dp(12));
        LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(dp(38), dp(38));
        tl.setMarginEnd(dp(12));
        row.addView(tile(p.icon, Dz.tint(p.color, 0.13f), p.color, 38, 11), tl);
        LinearLayout tx = new LinearLayout(this);
        tx.setOrientation(LinearLayout.VERTICAL);
        tx.addView(Dz.t(this, p.title, 14.5f, Dz.ink(), 600));
        TextView d = Dz.body(this, p.desc, 12, Dz.mut());
        d.setLineSpacing(0f, 1.18f);
        tx.addView(d, Dz.mw(this, 2));
        row.addView(tx, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        FrameLayout holder = new FrameLayout(this);
        LinearLayout.LayoutParams hl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        hl.setMarginStart(dp(12));
        row.addView(holder, hl);
        permHolder.put(id, holder);
        boolean has = PermKit.has(this, id);
        permState.put(id, has);
        holder.addView(trailFor(id, has));
        return row;
    }

    private View trailFor(final String id, boolean has) {
        if (has) {
            LinearLayout ok = new LinearLayout(this);
            ok.setOrientation(LinearLayout.HORIZONTAL);
            ok.setGravity(Gravity.CENTER_VERTICAL);
            ok.setBackground(Dz.solid(this, Dz.okBg(), 99));
            ok.setPadding(dp(8), 0, dp(11), 0);
            ImageView ck = new ImageView(this);
            ck.setImageResource(R.drawable.dz_check);
            ck.setColorFilter(Dz.OK);
            ok.addView(ck, new LinearLayout.LayoutParams(dp(15), dp(15)));
            TextView t = Dz.t(this, "Aktif", 12.5f, Dz.OK, 700);
            t.setPadding(dp(5), 0, 0, 0);
            ok.addView(t);
            ok.setLayoutParams(new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(32)));
            return ok;
        }
        TextView b = Dz.t(this, "Izinkan", 12.5f, 0xFFFFFFFF, 700);
        b.setGravity(Gravity.CENTER);
        b.setBackground(Dz.solid(this, Dz.PRI, 99));
        b.setPadding(dp(14), 0, dp(14), 0);
        b.setClickable(true);
        b.setLayoutParams(new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(32)));
        b.setOnClickListener(v -> PermKit.ask(OnboardActivity.this, id, granted -> refreshPerms()));
        Motion.press(b);
        return b;
    }

    /** Baca ulang izin nyata: tombol berubah menjadi "Aktif", meteran dan tombol bawah ikut. */
    private void refreshPerms() {
        if (meterFill == null) return;
        int n = 0;
        for (String id : permIds) {
            boolean has = PermKit.has(this, id);
            if (has) n++;
            Boolean old = permState.get(id);
            FrameLayout h = permHolder.get(id);
            if (h != null && (old == null || old != has)) {
                permState.put(id, has);
                h.removeAllViews();
                View nv = trailFor(id, has);
                h.addView(nv);
                if (Motion.enabled(this)) {
                    nv.setAlpha(0f);
                    nv.animate().alpha(1f).setDuration(260).setInterpolator(Motion.IOS).start();
                }
            }
        }
        float frac = permIds.isEmpty() ? 0f : n / (float) permIds.size();
        if (Motion.enabled(this) && meterShown) {
            meterFill.animate().scaleX(frac).setDuration(900).setInterpolator(Motion.IOS).start();
        } else {
            meterFill.setScaleX(frac);
        }
        meterShown = true;
        meterCnt.setText(n + " dari " + permIds.size());
        permBtn.setLabel(n == permIds.size() ? "Lanjut" : "Lanjut, atur sisanya nanti");
    }

    private int grantedCount() {
        int n = 0;
        for (String id : permIds) if (PermKit.has(this, id)) n++;
        return n;
    }

    // ---------------------------------------------------------------- 4. siap

    private View buildDone() {
        LinearLayout r = stepRoot(40);
        ScrollView sv = scroller();
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setGravity(Gravity.CENTER_HORIZONTAL);

        ring = new OnboardRing(this);
        LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(dp(112), dp(112));
        rl.topMargin = dp(40);
        rl.bottomMargin = dp(24);
        c.addView(ring, rl);
        TextView t = title("GameBoost siap dipakai", 27);
        t.setGravity(Gravity.CENTER);
        c.addView(t, Dz.mw(this, 0));
        doneSub = Dz.body(this, "", 14.5f, Dz.mut());
        doneSub.setGravity(Gravity.CENTER);
        c.addView(doneSub, Dz.mw(this, 8));

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(Dz.card(this, 18));
        card.setPadding(dp(14), dp(14), dp(14), dp(14));
        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(dp(38), dp(38));
        tl.setMarginEnd(dp(12));
        top.addView(tile(R.drawable.dz_snow, Dz.tint(0xFF0A9CC4, 0.13f), 0xFF0A9CC4, 38, 11), tl);
        LinearLayout tx = new LinearLayout(this);
        tx.setOrientation(LinearLayout.VERTICAL);
        tx.addView(Dz.t(this, "Satu langkah lagi: Shizuku", 14.5f, Dz.ink(), 600));
        TextView d = Dz.body(this, "Dipakai untuk membekukan aplikasi latar. Boleh dilewati, bisa diatur nanti di Pengaturan.",
                12, Dz.mut());
        d.setLineSpacing(0f, 1.18f);
        tx.addView(d, Dz.mw(this, 2));
        top.addView(tx, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        card.addView(top);
        DzBtn shz = new DzBtn(this, DzBtn.SOFT, "Atur Shizuku", 0);
        shz.setOnClickListener(v -> {
            startActivity(new Intent(OnboardActivity.this, GuideActivity.class));
            overridePendingTransition(R.anim.push_in, R.anim.push_back);
        });
        card.addView(shz, Dz.mw(this, 12));
        shizukuCard = card;
        c.addView(card, Dz.mw(this, 22));

        sv.addView(c, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        r.addView(sv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        DzBtn go = new DzBtn(this, DzBtn.PRIMARY, "Masuk ke GameBoost", 0);
        go.setOnClickListener(v -> finishOnboarding());
        r.addView(go, Dz.mw(this, 12));
        refreshDone();
        return r;
    }

    private void refreshDone() {
        if (doneSub == null) return;
        int n = grantedCount();
        int total = permIds.size();
        doneSub.setText(n == total ? "Semua izin sudah aktif."
                : n + " dari " + total + " izin aktif. Sisanya bisa diatur kapan saja di Pengaturan.");
        if (shizukuCard != null) {
            shizukuCard.setVisibility(PermKit.has(this, PermKit.SHIZUKU) ? View.GONE : View.VISIBLE);
        }
    }

    private void startRing(long delayMs) {
        final OnboardRing rg = ring;
        if (rg == null) return;
        if (!Motion.enabled(this)) {
            rg.set(1f, 1f);
            return;
        }
        rg.set(0f, 0f);
        handler.postDelayed(new Runnable() {
            @Override public void run() {
                if (isFinishing() || isDestroyed()) return;
                rg.play();
            }
        }, delayMs);
    }

    // ---------------------------------------------------------------- selesai

    private void finishOnboarding() {
        if (finishing) return;
        finishing = true;
        SharedPreferences p = Prefs.get(this);
        SharedPreferences.Editor ed = p.edit();
        if (!sel.isEmpty()) {
            Set<String> my = new HashSet<>(p.getStringSet("my_games", Collections.<String>emptySet()));
            my.addAll(sel);
            ed.putStringSet("my_games", my);
            String cur = p.getString("game_pkg", null);
            if (cur == null || !sel.contains(cur)) {
                String first = null;
                for (GameItem g : shown) {
                    if (sel.contains(g.pkg)) { first = g.pkg; break; }
                }
                if (first == null) first = sel.iterator().next();
                ed.putString("game_pkg", first);
            }
        }
        ed.putBoolean(KEY_ONBOARDED, true);
        ed.apply();
        try {
            GameWidget.update(this);
        } catch (Throwable ignored) { }
        if (Motion.enabled(this)) {
            root.animate().alpha(0f).translationY(dp(24)).setDuration(420).setInterpolator(Motion.IOS)
                    .withEndAction(new Runnable() {
                        @Override public void run() { openMain(); }
                    }).start();
        } else {
            openMain();
        }
    }

    private void openMain() {
        startActivity(new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NO_ANIMATION));
        overridePendingTransition(0, 0);
        finish();
    }

    // ---------------------------------------------------------------- pindah langkah

    private void buildProgress() {
        progress = new LinearLayout(this);
        progress.setOrientation(LinearLayout.HORIZONTAL);
        for (int i = 0; i < 3; i++) {
            FrameLayout seg = new FrameLayout(this);
            seg.setBackground(Dz.solid(this, Dz.track(), 3));
            View fill = new View(this);
            fill.setBackground(Dz.solid(this, Dz.PRI, 3));
            fill.setPivotX(0f);
            seg.addView(fill, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT));
            progFill[i] = fill;
            LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(0, dp(4), 1f);
            if (i > 0) sl.setMarginStart(dp(6));
            progress.addView(seg, sl);
        }
        FrameLayout.LayoutParams pl = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP);
        pl.topMargin = dp(12);
        pl.setMarginStart(dp(22));
        pl.setMarginEnd(dp(22));
        root.addView(progress, pl);
    }

    private void updateProgress() {
        boolean anim = Motion.enabled(this);
        if (anim) progress.animate().alpha(step > 0 ? 1f : 0f).setDuration(250).start();
        else progress.setAlpha(step > 0 ? 1f : 0f);
        for (int j = 0; j < 3; j++) {
            float to = j < step ? 1f : 0f;
            if (anim) progFill[j].animate().scaleX(to).setDuration(600).setInterpolator(Motion.IOS).start();
            else progFill[j].setScaleX(to);
        }
    }

    private void go(int to) {
        if (busy || finishing || to == step || to < 0 || to >= STEPS) return;
        final View a = steps[step];
        final View b = steps[to];
        int dir = to > step ? 1 : -1;
        float dx = dp(40) * dir;
        step = to;
        updateProgress();
        if (to == 2) refreshPerms();
        if (to == 3) {
            Sfx.play(this, Sfx.OK);
            refreshDone();
            startRing(350);
        }
        if (!Motion.enabled(this)) {
            a.setVisibility(View.GONE);
            b.setVisibility(View.VISIBLE);
            return;
        }
        busy = true;
        b.setAlpha(0f);
        b.setTranslationX(dx);
        b.setVisibility(View.VISIBLE);
        b.animate().alpha(1f).translationX(0f).setDuration(480).setInterpolator(Motion.IOS).start();
        a.animate().alpha(0f).translationX(-dx).setDuration(300).setInterpolator(Motion.IOS)
                .withEndAction(new Runnable() {
                    @Override public void run() {
                        a.setVisibility(View.GONE);
                        a.setAlpha(1f);
                        a.setTranslationX(0f);
                        busy = false;
                    }
                }).start();
    }

    // ---------------------------------------------------------------- layar pembuka

    private void buildSplash() {
        FrameLayout sp = new FrameLayout(this);
        sp.setBackground(new Dz.PageBg(this));
        sp.setClickable(true);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(Gravity.CENTER_HORIZONTAL);
        final View ico = appIcon(92, 25, 40, 52);
        col.addView(ico, new LinearLayout.LayoutParams(dp(92), dp(92)));
        final TextView name = Dz.t(this, "GameBoost", 24, Dz.ink(), 700);
        col.addView(name, Dz.mw(this, 16));
        sp.addView(col, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
        root.addView(sp, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        splash = sp;
        steps[step].setAlpha(0f);

        ico.setScaleX(0.6f);
        ico.setScaleY(0.6f);
        ico.setAlpha(0f);
        ico.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(700).setInterpolator(Motion.IOS).start();
        name.setAlpha(0f);
        name.setTranslationY(dp(8));
        name.animate().alpha(1f).translationY(0f).setStartDelay(250).setDuration(600)
                .setInterpolator(Motion.IOS).start();

        splashEnd = new Runnable() {
            @Override public void run() {
                if (isFinishing() || isDestroyed() || splash == null) return;
                final View s = splash;
                s.animate().alpha(0f).setDuration(450).withEndAction(new Runnable() {
                    @Override public void run() {
                        root.removeView(s);
                        if (splash == s) splash = null;
                    }
                }).start();
                View cur = steps[step];
                cur.setAlpha(0f);
                cur.setTranslationY(dp(16));
                cur.animate().alpha(1f).translationY(0f).setDuration(600).setInterpolator(Motion.IOS).start();
            }
        };
        handler.postDelayed(splashEnd, 1500);
    }

    // ---------------------------------------------------------------- gambar sendiri

    /** Petir putih logo di dalam kotak ikon aplikasi. */
    static final class OnboardBolt extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();

        OnboardBolt(Context c) {
            super(c);
            paint.setColor(0xFFFFFFFF);
            paint.setStyle(Paint.Style.FILL);
        }

        @Override
        protected void onDraw(Canvas cv) {
            float s = Math.min(getWidth() / BoltView.BOX_W, getHeight() / BoltView.BOX_H);
            float x0 = (getWidth() - BoltView.BOX_W * s) / 2f, y0 = (getHeight() - BoltView.BOX_H * s) / 2f;
            path.reset();
            float[] p = BoltView.PTS;
            for (int i = 0; i < p.length; i += 2) {
                float x = x0 + p[i] * s, y = y0 + p[i + 1] * s;
                if (i == 0) path.moveTo(x, y);
                else path.lineTo(x, y);
            }
            path.close();
            cv.drawPath(path, paint);
        }
    }

    /** Lingkaran hijau yang terisi lalu tanda centang tergambar (kotak 112 satuan). */
    static final class OnboardRing extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private final Path chk = new Path();
        private final Path seg = new Path();
        private float arc = 0f, tick = 0f;
        private ValueAnimator a1, a2;

        OnboardRing(Context c) {
            super(c);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeJoin(Paint.Join.ROUND);
            chk.moveTo(36f, 58f);
            chk.lineTo(50f, 72f);
            chk.lineTo(77f, 42f);
        }

        void set(float arcV, float tickV) {
            cancelAnims();
            arc = arcV;
            tick = tickV;
            invalidate();
        }

        private void cancelAnims() {
            if (a1 != null) a1.cancel();
            if (a2 != null) a2.cancel();
        }

        void play() {
            cancelAnims();
            arc = 0f;
            tick = 0f;
            a1 = ValueAnimator.ofFloat(0f, 1f);
            a1.setDuration(900);
            a1.setInterpolator(Motion.IOS);
            a1.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
                @Override public void onAnimationUpdate(ValueAnimator v) {
                    arc = (Float) v.getAnimatedValue();
                    invalidate();
                }
            });
            a1.start();
            a2 = ValueAnimator.ofFloat(0f, 1f);
            a2.setStartDelay(650);
            a2.setDuration(500);
            a2.setInterpolator(Motion.IOS);
            a2.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
                @Override public void onAnimationUpdate(ValueAnimator v) {
                    tick = (Float) v.getAnimatedValue();
                    invalidate();
                }
            });
            a2.start();
        }

        @Override
        protected void onDetachedFromWindow() {
            cancelAnims();
            super.onDetachedFromWindow();
        }

        @Override
        protected void onDraw(Canvas cv) {
            float u = Math.min(getWidth(), getHeight()) / 112f;
            paint.setStrokeWidth(7f * u);
            paint.setColor(Dz.track());
            cv.drawCircle(56f * u, 56f * u, 50f * u, paint);
            paint.setColor(Dz.OK);
            if (arc > 0f) {
                rect.set(6f * u, 6f * u, 106f * u, 106f * u);
                cv.drawArc(rect, -90f, 360f * arc, false, paint);
            }
            if (tick > 0f) {
                cv.save();
                cv.scale(u, u);
                paint.setStrokeWidth(7f);
                PathMeasure pm = new PathMeasure(chk, false);
                seg.reset();
                pm.getSegment(0f, pm.getLength() * tick, seg, true);
                cv.drawPath(seg, paint);
                cv.restore();
            }
        }
    }
}
