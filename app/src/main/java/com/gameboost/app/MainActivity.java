package com.gameboost.app;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.text.style.RelativeSizeSpan;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Beranda (tab pertama): kartu kesiapan dengan cincin skor, tombol utama "Main ...", tiga kartu kondisi HP,
 * daftar "Game kamu", dan jalan pintas ke Fitur serta Peringatan waktu. Tampilan mengikuti prototipe;
 * logika lama (pilih game, mode game, rekam layar, pulihkan aplikasi) tetap sama.
 */
public class MainActivity extends Activity {

    static final String EXTRA_GAME = "game";
    static final String EXTRA_OVERLAY = "overlay";
    static final String EXTRA_FREED = "freed";
    static final String EXTRA_REQUESTED = "requested";
    static final String EXTRA_KILL = "kill";
    static final String EXTRA_NOTIF = "notif";
    static final String EXTRA_FREEZE = "freeze";
    static final String EXTRA_NETFOCUS = "netfocus";

    private static final String KEY_MY_GAMES = "my_games";

    /** Kunci setelan untuk 11 fitur di kartu "Fitur" (urutan sama dengan prototipe). */
    private static final String[] FIT_KEYS = {"freeze", "netfocus", "perf", "downscale", "dnd", "notif",
            "overlay", "panel_left", "vivid", "auto", "anim"};

    private SharedPreferences prefs;
    private final List<GameItem> all = new ArrayList<>();      // semua aplikasi yang bisa dibuka
    private final List<GameItem> mine = new ArrayList<>();     // tampil di "Game kamu"
    private final List<GameItem> others = new ArrayList<>();   // aplikasi lain (untuk tombol Tambah)
    private String selectedPkg;
    private boolean loaded = false;
    private boolean createdDark;
    private boolean introPending = true;
    private boolean starting = false;
    private Boolean ctaRunning = null;
    private final Handler handler = new Handler(Looper.getMainLooper());

    private Dz.Page pg;
    private TextView tvGreet;
    private FrameLayout themeBtn;
    private LinearLayout banner;
    private BoltView bolt;
    private BerandaRing ring;
    private LinearLayout heroTx;
    private TextView heroName, heroSub, heroStatus;
    private ImageView heroIcon;
    private DzBtn btnMain;
    private TextView tvNote;
    private LinearLayout cardRestore;
    private TextView tvRestoreTitle;
    private TextView tvGCount;
    private LinearLayout gamesBox;
    private View selRadio;
    private TextView tvFitSub, tvTimeSub;
    private LinearLayout fitDots;
    private String fitSig = "";
    private int lastScore = -1;

    private final Stat sRam = new Stat(), sTemp = new Stat(), sBatt = new Stat();

    /** Satu kartu angka (RAM, suhu, baterai). */
    private static final class Stat {
        LinearLayout root;
        TextView val;
        BerandaBar bar;
        TextView sub;
    }

    private final Runnable ticker = new Runnable() {
        @Override public void run() {
            updateStatus();
            updateBottom();
            updateRestore();
            refreshBanner();
            updateShortcuts();
            handler.postDelayed(this, 2000);
        }
    };

    @Override
    protected void attachBaseContext(Context base) {
        super.attachBaseContext(Tone.wrap(base));
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Sfx.warmUp(this);
        prefs = Prefs.get(this);
        selectedPkg = prefs.getString("game_pkg", null);
        createdDark = Tone.dark;

        pg = Dz.page(this, Ui.TAB_HOME);
        buildContent(pg.content);
        setContentView(pg.root);

        loadApps();
        playEnter();
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        playEnter();    // kembali dari tab lain: gerak masuk diulang seperti di prototipe
    }

    @Override
    protected void onResume() {
        super.onResume();
        Tone.sync(this);
        if (Tone.wantDark(getApplicationContext()) != createdDark) {
            recreate();   // tema diganti dari Pengaturan: bangun ulang beranda
            return;
        }
        Updater.autoCheck(this);
        PermKit.resume(this);
        GameService.syncWatch(this);
        tvGreet.setText(greeting());
        handler.removeCallbacks(ticker);
        handler.post(ticker);
    }

    @Override
    protected void onPause() {
        handler.removeCallbacks(ticker);
        super.onPause();
    }

    // ---------------------------------------------------------------- membangun tampilan

    private int dp(float v) {
        return Dz.dp(this, v);
    }

    private static String greeting() {
        int hr = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY);
        return hr < 4 ? "Selamat malam" : hr < 11 ? "Selamat pagi" : hr < 15 ? "Selamat siang"
                : hr < 18 ? "Selamat sore" : "Selamat malam";
    }

    private void buildContent(LinearLayout c) {
        // ---- header: sapaan, judul, tombol tema
        themeBtn = Dz.roundBtn(this, Tone.dark ? R.drawable.dz_sun : R.drawable.dz_moon, Dz.ink());
        themeBtn.setContentDescription("Ganti tema");
        themeBtn.setOnClickListener(v -> toggleTheme());
        LinearLayout header = Dz.header(this, greeting(), "GameBoost", null, themeBtn);
        tvGreet = (TextView) ((LinearLayout) header.getChildAt(0)).getChildAt(0);
        c.addView(header);

        // ---- banner izin kurang (kuning)
        banner = Dz.warnBanner(this, "", "");
        banner.setVisibility(View.GONE);
        banner.setOnClickListener(v -> Ui.goTab(this, Ui.TAB_SET));
        c.addView(banner);

        // ---- kartu hero: cincin skor, nama game, petir
        c.addView(buildHero(), new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(148)));

        // ---- tombol utama + catatan kecil
        btnMain = new DzBtn(this, DzBtn.PRIMARY, "Mulai", R.drawable.dz_bolt, true);
        btnMain.setOnClickListener(v -> {
            if (starting) return;
            if (GameService.running) {
                startService(new Intent(MainActivity.this, GameService.class)
                        .setAction(GameService.ACTION_STOP));
                updateBottom();
            } else {
                startMode();
            }
        });
        c.addView(btnMain, Dz.mw(this, 14));

        tvNote = Dz.t(this, "", 12.5f, Dz.mut(), 500);
        tvNote.setGravity(Gravity.CENTER);
        c.addView(tvNote, Dz.mw(this, 9));

        // ---- kartu "pulihkan aplikasi" (hanya bila ada yang masih dibekukan)
        c.addView(buildRestoreCard(), Dz.mw(this, 14));

        // ---- tiga kartu angka
        LinearLayout trio = new LinearLayout(this);
        trio.setOrientation(LinearLayout.HORIZONTAL);
        buildStat(sRam, "RAM");
        buildStat(sTemp, "SUHU");
        buildStat(sBatt, "BATERAI");
        trio.addView(sRam.root, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        trio.addView(sTemp.root, tileLp(10));
        trio.addView(sBatt.root, tileLp(10));
        c.addView(trio, Dz.mw(this, 16));

        // ---- "Game kamu" + Tambah
        c.addView(buildGamesTitle());
        gamesBox = Dz.cardBox(this);
        gamesBox.setPadding(0, dp(4), 0, dp(4));
        gamesBox.setClipToOutline(true);
        c.addView(gamesBox, Dz.mw(this, 0));

        // ---- "Atur mode": jalan pintas Fitur dan Peringatan waktu
        c.addView(Dz.sectionRow(this, "Atur mode", null));
        LinearLayout duo = new LinearLayout(this);
        duo.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout fit = shortcutCard(R.drawable.dz_sliders, Dz.PRI, "Fitur", true);
        LinearLayout time = shortcutCard(R.drawable.dz_timer, Dz.WARN, "Peringatan waktu", false);
        duo.addView(fit, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        duo.addView(time, tileLp(10));
        c.addView(duo);
    }

    private LinearLayout.LayoutParams tileLp(float startDp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lp.setMarginStart(dp(startDp));
        return lp;
    }

    private View buildHero() {
        FrameLayout card = new FrameLayout(this);
        card.setBackground(Dz.card(this, 18));
        card.setClipToOutline(true);

        // petir hiasan di kanan (ukuran 72 x tinggi kartu - 24)
        bolt = new BoltView(this);
        int boltCol = Tone.dark ? 0xFF5AB0FF : 0xFF0A6CE0;
        bolt.decoration(boltCol, boltCol, Tone.dark ? 51 : 41, true);
        FrameLayout.LayoutParams bl = new FrameLayout.LayoutParams(dp(72), ViewGroup.LayoutParams.MATCH_PARENT,
                Gravity.END);
        bl.setMargins(0, dp(12), dp(14), dp(12));
        card.addView(bolt, bl);

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(20), 0, dp(20), 0);

        ring = new BerandaRing(this);
        row.addView(ring, new LinearLayout.LayoutParams(dp(108), dp(108)));

        heroTx = new LinearLayout(this);
        heroTx.setOrientation(LinearLayout.VERTICAL);
        heroName = Dz.t(this, "Pilih game", 19, Dz.ink(), 700);
        heroName.setSingleLine(true);
        heroName.setEllipsize(TextUtils.TruncateAt.END);
        heroTx.addView(heroName);
        heroSub = Dz.t(this, "Pilih game di bawah", 13, Dz.mut(), 400);
        heroTx.addView(heroSub, Dz.mw(this, 3));
        LinearLayout st = new LinearLayout(this);
        st.setOrientation(LinearLayout.HORIZONTAL);
        st.setGravity(Gravity.CENTER_VERTICAL);
        heroIcon = new ImageView(this);
        heroIcon.setImageResource(R.drawable.dz_check);
        heroIcon.setColorFilter(Dz.OK);
        st.addView(heroIcon, new LinearLayout.LayoutParams(dp(16), dp(16)));
        heroStatus = Dz.t(this, "Cukup siap", 13, Dz.OK, 700);
        heroStatus.setSingleLine(true);
        heroStatus.setEllipsize(TextUtils.TruncateAt.END);
        heroStatus.setPadding(dp(5), 0, 0, 0);
        st.addView(heroStatus);
        heroTx.addView(st, Dz.mw(this, 8));
        LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tl.setMarginStart(dp(18));
        row.addView(heroTx, tl);

        card.addView(row, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        return card;
    }

    private LinearLayout buildRestoreCard() {
        FrameLayout lead = Dz.iconTile(this, R.drawable.dz_snow, Dz.WARN, true, 38, 11);
        ImageView chev = new ImageView(this);
        chev.setImageResource(R.drawable.dz_chev);
        chev.setColorFilter(Dz.mut());
        chev.setLayoutParams(new LinearLayout.LayoutParams(dp(18), dp(18)));
        cardRestore = Dz.row(this, lead, "Pulihkan aplikasi", "Masih dibekukan sejak sesi tadi. Ketuk untuk membukanya lagi.",
                chev, 12);
        cardRestore.setBackground(Dz.card(this, 18));
        cardRestore.setClickable(true);
        cardRestore.setVisibility(View.GONE);
        cardRestore.setOnClickListener(v -> restoreAll());
        Motion.press(cardRestore);
        tvRestoreTitle = Dz.rowTitle(cardRestore);
        return cardRestore;
    }

    private void buildStat(Stat s, String label) {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.VERTICAL);
        r.setBackground(Dz.card(this, 18));
        r.setPadding(dp(13), dp(13), dp(13), dp(12));
        TextView l = Dz.t(this, label, 10.5f, Dz.mut(), 600);
        l.setLetterSpacing(0.07f);
        l.setSingleLine(true);
        r.addView(l);
        s.val = Dz.t(this, "", 23, Dz.ink(), 700);
        s.val.setLetterSpacing(-0.02f);
        s.val.setSingleLine(true);
        r.addView(s.val, Dz.mw(this, 4));
        s.bar = new BerandaBar(this);
        LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(5));
        bl.topMargin = dp(8);
        bl.bottomMargin = dp(6);
        r.addView(s.bar, bl);
        s.sub = Dz.t(this, "", 11, Dz.mut(), 600);
        s.sub.setSingleLine(true);
        s.sub.setEllipsize(TextUtils.TruncateAt.END);
        r.addView(s.sub);
        s.root = r;
    }

    private View buildGamesTitle() {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        TextView t = Dz.t(this, "Game kamu", 16, Dz.ink(), 700);
        r.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        tvGCount = Dz.t(this, "0 game", 13, Dz.mut(), 600);
        r.addView(tvGCount);

        LinearLayout add = new LinearLayout(this);
        add.setOrientation(LinearLayout.HORIZONTAL);
        add.setGravity(Gravity.CENTER_VERTICAL);
        add.setBackground(Dz.solid(this, Dz.chip(), 99));
        add.setPadding(dp(9), dp(5), dp(11), dp(5));
        add.setClickable(true);
        ImageView plus = new ImageView(this);
        plus.setImageResource(R.drawable.dz_plus);
        plus.setColorFilter(Dz.chipInk());
        add.addView(plus, new LinearLayout.LayoutParams(dp(14), dp(14)));
        TextView at = Dz.t(this, "Tambah", 12.5f, Dz.chipInk(), 700);
        at.setPadding(dp(4), 0, 0, 0);
        add.addView(at);
        add.setContentDescription("Tambah game");
        add.setOnClickListener(v -> showAddSheet());
        Motion.press(add);
        LinearLayout.LayoutParams al = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        al.setMarginStart(dp(10));
        r.addView(add, al);

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(20);
        lp.bottomMargin = dp(8);
        lp.setMarginStart(dp(6));
        lp.setMarginEnd(dp(6));
        r.setLayoutParams(lp);
        return r;
    }

    /** Kartu jalan pintas: kotak ikon, judul, keterangan, dan (khusus Fitur) deretan titik. */
    private LinearLayout shortcutCard(int icon, int color, String title, boolean withDots) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(Dz.card(this, 18));
        card.setPadding(dp(15), dp(15), dp(15), dp(14));
        card.setClickable(true);
        FrameLayout tile = Dz.iconTile(this, icon, color, true, 40, 11);
        LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(dp(40), dp(40));
        tl.bottomMargin = dp(11);
        card.addView(tile, tl);
        card.addView(Dz.t(this, title, 15.5f, Dz.ink(), 700));
        TextView sub = Dz.t(this, "", 12.5f, Dz.mut(), 600);
        sub.setSingleLine(true);
        sub.setEllipsize(TextUtils.TruncateAt.END);
        card.addView(sub, Dz.mw(this, 3));
        if (withDots) {
            fitDots = new LinearLayout(this);
            fitDots.setOrientation(LinearLayout.HORIZONTAL);
            card.addView(fitDots, Dz.mw(this, 10));
            tvFitSub = sub;
            card.setOnClickListener(v -> Ui.goTab(this, Ui.TAB_FIT));
        } else {
            tvTimeSub = sub;
            card.setOnClickListener(v -> {
                startActivity(new Intent(this, WaktuActivity.class));
                overridePendingTransition(R.anim.push_in, R.anim.push_back);
            });
        }
        Motion.press(card);
        return card;
    }

    // ---------------------------------------------------------------- gerak masuk

    /** Semua blok naik 14 dp sambil memudar (jeda 45 ms per blok), lalu angka, cincin, dan bar bergerak. */
    private void playEnter() {
        introPending = true;
        if (bolt != null) bolt.animateIn(110);
        if (!Motion.enabled(this) || pg == null) return;
        LinearLayout c = pg.content;
        float shift = dp(14);
        for (int i = 0; i < c.getChildCount(); i++) {
            View v = c.getChildAt(i);
            if (v.getVisibility() != View.VISIBLE) continue;
            v.setAlpha(0f);
            v.setTranslationY(shift);
            v.animate().alpha(1f).translationY(0f).setStartDelay(Math.min(i, 14) * 45L).setDuration(560)
                    .setInterpolator(Motion.IOS).start();
        }
    }

    private void toggleTheme() {
        prefs.edit().putInt(Tone.KEY, Tone.dark ? 1 : 2).apply();   // dari gelap ke terang, atau sebaliknya
        if (Motion.enabled(this)) {
            themeBtn.animate().rotation(180f).setDuration(220).setInterpolator(Motion.IOS)
                    .withEndAction(new Runnable() {
                        @Override public void run() { recreate(); }
                    }).start();
        } else {
            recreate();
        }
    }

    // ---------------------------------------------------------------- daftar aplikasi

    private Set<String> myGames() {
        return new HashSet<>(prefs.getStringSet(KEY_MY_GAMES, Collections.<String>emptySet()));
    }

    /** pkg -> {terakhir dimainkan, total ms}; dipakai untuk mengurutkan Game kamu. */
    private volatile Map<String, long[]> playStats = new HashMap<>();

    private void loadApps() {
        new Thread(new Runnable() {
            @Override public void run() {
                final List<GameItem> found = queryApps();
                Map<String, long[]> m = new HashMap<>();
                try {
                    for (SessionLog.Entry e : SessionLog.loadAll(getApplicationContext())) {
                        long[] v = m.get(e.pkg);
                        if (v == null) { v = new long[2]; m.put(e.pkg, v); }
                        if (e.id > v[0]) v[0] = e.id;
                        v[1] += e.durMs;
                    }
                } catch (Throwable ignored) { }
                playStats = m;
                runOnUiThread(new Runnable() {
                    @Override public void run() {
                        if (isFinishing() || isDestroyed()) return;
                        all.clear();
                        all.addAll(found);
                        loaded = true;
                        rebuild();
                    }
                });
            }
        }, "gb-load-apps").start();
    }

    private List<GameItem> queryApps() {
        PackageManager pm = getPackageManager();
        Intent main = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        List<ResolveInfo> apps = pm.queryIntentActivities(main, 0);
        List<GameItem> out = new ArrayList<>();
        for (ResolveInfo ri : apps) {
            String pkg = ri.activityInfo.packageName;
            if (pkg.equals(getPackageName())) continue;
            boolean game = detectGame(pkg, ri.activityInfo.applicationInfo);
            out.add(new GameItem(pkg, String.valueOf(ri.loadLabel(pm)), ri.loadIcon(pm), game));
        }
        Collections.sort(out, new Comparator<GameItem>() {
            @Override public int compare(GameItem a, GameItem b) {
                if (a.isGame != b.isGame) return a.isGame ? -1 : 1;
                return a.label.compareToIgnoreCase(b.label);
            }
        });
        return out;
    }

    private boolean detectGame(String pkg, ApplicationInfo ai) {
        return GameDetect.detect(pkg, ai);
    }

    /** Bagi aplikasi menjadi "Game kamu" dan "aplikasi lain", urutkan, lalu gambar ulang. */
    private void rebuild() {
        Set<String> my = myGames();
        mine.clear();
        others.clear();
        for (GameItem g : all) {
            if (g.isGame || my.contains(g.pkg) || g.pkg.equals(selectedPkg)) mine.add(g);
            else others.add(g);
        }
        final Map<String, long[]> st = playStats;
        Collections.sort(mine, new Comparator<GameItem>() {
            @Override public int compare(GameItem a, GameItem b) {
                boolean sa = a.pkg.equals(selectedPkg), sb = b.pkg.equals(selectedPkg);
                if (sa != sb) return sa ? -1 : 1;
                long[] x = st.get(a.pkg), y = st.get(b.pkg);
                long la = x == null ? 0 : x[0], lb = y == null ? 0 : y[0];
                if (la != lb) return la > lb ? -1 : 1;
                long ta = x == null ? 0 : x[1], tb = y == null ? 0 : y[1];
                if (ta != tb) return ta > tb ? -1 : 1;
                return a.label.compareToIgnoreCase(b.label);
            }
        });
        drawGames(false);
        updateHero(false);
        updateBottom();
    }

    private static Drawable iconOf(GameItem g, Context c) {
        Drawable d = g.icon;
        if (d == null) return null;
        Drawable.ConstantState cs = d.getConstantState();
        return cs != null ? cs.newDrawable(c.getResources()).mutate() : d;
    }

    private static void softPress(View v) {
        v.setOnTouchListener(new View.OnTouchListener() {
            @Override public boolean onTouch(View view, MotionEvent e) {
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        view.animate().alpha(0.6f).setStartDelay(0).setDuration(80).start();
                        break;
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        view.animate().alpha(1f).setStartDelay(0).setDuration(180).start();
                        break;
                    default:
                        break;
                }
                return false;
            }
        });
    }

    /** Gambar baris-baris game. popSelected = tanda pilih pada baris terpilih muncul memantul. */
    private void drawGames(boolean popSelected) {
        gamesBox.removeAllViews();
        selRadio = null;
        tvGCount.setText(mine.size() + " game");
        if (mine.isEmpty()) {
            TextView t = Dz.body(this, loaded
                            ? "Belum ada game di HP ini. Ketuk Tambah untuk memilih dari aplikasi lain."
                            : "Memuat daftar game…",
                    13, Dz.mut());
            t.setPadding(dp(16), dp(14), dp(16), dp(14));
            gamesBox.addView(t);
            return;
        }
        for (int i = 0; i < mine.size(); i++) {
            GameItem g = mine.get(i);
            if (i > 0) gamesBox.addView(Dz.divider(this, 78), Dz.dividerLp(this, 78));
            gamesBox.addView(gameRow(g, g.pkg.equals(selectedPkg)));
        }
        if (popSelected && selRadio != null && Motion.enabled(this)) {
            selRadio.setScaleX(0.6f);
            selRadio.setScaleY(0.6f);
            selRadio.animate().scaleX(1.06f).scaleY(1.06f).setDuration(350).setInterpolator(Motion.SPRING).start();
        }
    }

    private View gameRow(final GameItem g, boolean sel) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(16), dp(11), dp(16), dp(11));
        row.setClickable(true);
        if (sel) {
            GradientDrawable bg = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
                    new int[]{0x1F1E7CF2, 0x081E7CF2});
            row.setBackground(bg);
        }
        row.addView(roundIcon(g, 50, 13), new LinearLayout.LayoutParams(dp(50), dp(50)));

        LinearLayout tx = new LinearLayout(this);
        tx.setOrientation(LinearLayout.VERTICAL);
        TextView name = Dz.t(this, g.label, 15.5f, Dz.ink(), 600);
        name.setSingleLine(true);
        name.setEllipsize(TextUtils.TruncateAt.END);
        tx.addView(name);
        TextView meta = Dz.t(this, sel ? "Dipilih" : (g.isGame ? "Game terdeteksi" : "Ketuk untuk memilih"), 12.5f,
                sel ? Dz.PRI : Dz.mut(), 600);
        tx.addView(meta, Dz.mw(this, 2));
        LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tl.setMarginStart(dp(14));
        tl.setMarginEnd(dp(10));
        row.addView(tx, tl);

        FrameLayout radio = new FrameLayout(this);
        GradientDrawable rd = new GradientDrawable();
        rd.setShape(GradientDrawable.OVAL);
        if (sel) {
            rd.setColor(Dz.PRI);
            rd.setStroke(dp(2), Dz.PRI);
            ImageView ck = new ImageView(this);
            ck.setImageResource(R.drawable.dz_check);
            ck.setColorFilter(0xFFFFFFFF);
            radio.addView(ck, new FrameLayout.LayoutParams(dp(17), dp(17), Gravity.CENTER));
            radio.setScaleX(1.06f);
            radio.setScaleY(1.06f);
            selRadio = radio;
        } else {
            rd.setColor(Color.TRANSPARENT);
            rd.setStroke(dp(2), 0xFFAEBBD0);
        }
        radio.setBackground(rd);
        row.addView(radio, new LinearLayout.LayoutParams(dp(28), dp(28)));

        row.setOnClickListener(x -> select(g.pkg));
        row.setOnLongClickListener(x -> {
            removeFromMine(g);
            return true;
        });
        softPress(row);
        return row;
    }

    private View roundIcon(GameItem g, float sizeDp, float radiusDp) {
        ImageView iv = new ImageView(this);
        iv.setImageDrawable(iconOf(g, this));
        iv.setScaleType(ImageView.ScaleType.FIT_XY);
        final float rad = dp(radiusDp);
        iv.setOutlineProvider(new android.view.ViewOutlineProvider() {
            @Override public void getOutline(View view, android.graphics.Outline o) {
                o.setRoundRect(0, 0, view.getWidth(), view.getHeight(), rad);
            }
        });
        iv.setClipToOutline(true);
        return iv;
    }

    private void select(String pkg) {
        boolean changed = !pkg.equals(selectedPkg);
        selectedPkg = pkg;
        prefs.edit().putString("game_pkg", pkg).apply();
        GameWidget.update(this);
        drawGames(changed);
        updateHero(changed);
        updateBottom();
    }

    private void removeFromMine(GameItem g) {
        if (g.isGame) {
            Dz.toast(this, "Game ini otomatis, tidak bisa dihapus", 0);
            return;
        }
        Set<String> my = myGames();
        my.remove(g.pkg);
        SharedPreferences.Editor ed = prefs.edit().putStringSet(KEY_MY_GAMES, my);
        if (g.pkg.equals(selectedPkg)) {
            selectedPkg = null;
            ed.remove("game_pkg");
        }
        ed.apply();
        rebuild();
        Dz.toast(this, "Dihapus dari Game kamu", 0);
    }

    private GameItem selectedItem() {
        if (selectedPkg == null) return null;
        for (GameItem g : all) {
            if (g.pkg.equals(selectedPkg)) return g;
        }
        return null;
    }

    // ---------------------------------------------------------------- tambah game dari aplikasi lain

    /** Lembar bawah: daftar aplikasi lain dengan kolom cari; ketuk satu untuk menambah dan memilihnya. */
    private void showAddSheet() {
        if (!loaded) {
            Dz.toast(this, "Daftar aplikasi masih dimuat", 0);
            return;
        }
        final DzSheet s = DzSheet.bottom(this);
        LinearLayout b = s.box();
        b.addView(Dz.t(this, "Tambah game", 19, Dz.ink(), 700));
        b.addView(Dz.body(this, "Pilih aplikasi yang mau kamu mainkan dengan mode game.", 14, Dz.mut()),
                Dz.mw(this, 6));

        final EditText search = new EditText(this);
        search.setHint("Cari aplikasi");
        search.setHintTextColor(Dz.mut());
        search.setTextColor(Dz.ink());
        search.setTextSize(14.5f);
        search.setTypeface(Dz.tf(500));
        search.setSingleLine(true);
        search.setImeOptions(EditorInfo.IME_ACTION_DONE);
        search.setBackground(Dz.solid(this, Dz.track(), 12));
        search.setPadding(dp(14), 0, dp(14), 0);
        b.addView(search, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(44)));
        ((LinearLayout.LayoutParams) search.getLayoutParams()).topMargin = dp(14);

        final LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        BerandaMaxScroll sv = new BerandaMaxScroll(this,
                Math.round(getResources().getDisplayMetrics().heightPixels * 0.46f));
        sv.setVerticalScrollBarEnabled(false);
        sv.addView(list, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        b.addView(sv, Dz.mw(this, 8));

        fillAddList(list, "", s);
        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence cs, int a, int b2, int c2) { }
            @Override public void onTextChanged(CharSequence cs, int a, int b2, int c2) { }
            @Override public void afterTextChanged(Editable e) {
                fillAddList(list, e.toString(), s);
            }
        });
        s.onClose(new Runnable() {
            @Override public void run() {
                try {
                    InputMethodManager im = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
                    if (im != null) im.hideSoftInputFromWindow(search.getWindowToken(), 0);
                } catch (Exception ignored) { }
            }
        });
        s.show();
    }

    private void fillAddList(LinearLayout list, String query, final DzSheet sheet) {
        list.removeAllViews();
        String q = query.trim().toLowerCase(Locale.getDefault());
        int shown = 0;
        for (final GameItem g : others) {
            if (!q.isEmpty() && !g.label.toLowerCase(Locale.getDefault()).contains(q)) continue;
            shown++;
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(2), dp(8), dp(2), dp(8));
            row.setClickable(true);
            row.addView(roundIcon(g, 40, 11), new LinearLayout.LayoutParams(dp(40), dp(40)));
            LinearLayout tx = new LinearLayout(this);
            tx.setOrientation(LinearLayout.VERTICAL);
            TextView n = Dz.t(this, g.label, 15, Dz.ink(), 600);
            n.setSingleLine(true);
            n.setEllipsize(TextUtils.TruncateAt.END);
            tx.addView(n);
            TextView p = Dz.t(this, g.pkg, 11.5f, Dz.mut(), 400);
            p.setSingleLine(true);
            p.setEllipsize(TextUtils.TruncateAt.END);
            tx.addView(p, Dz.mw(this, 2));
            LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            tl.setMarginStart(dp(12));
            tl.setMarginEnd(dp(10));
            row.addView(tx, tl);
            FrameLayout plus = new FrameLayout(this);
            plus.setBackground(Dz.solid(this, Dz.chip(), 15));
            ImageView pi = new ImageView(this);
            pi.setImageResource(R.drawable.dz_plus);
            pi.setColorFilter(Dz.chipInk());
            plus.addView(pi, new FrameLayout.LayoutParams(dp(16), dp(16), Gravity.CENTER));
            row.addView(plus, new LinearLayout.LayoutParams(dp(30), dp(30)));
            row.setOnClickListener(v -> {
                // Ditambahkan ke "Game kamu" lalu langsung dipilih.
                Set<String> my = myGames();
                my.add(g.pkg);
                prefs.edit().putStringSet(KEY_MY_GAMES, my).apply();
                selectedPkg = g.pkg;
                prefs.edit().putString("game_pkg", g.pkg).apply();
                GameWidget.update(MainActivity.this);
                sheet.dismiss();
                rebuild();
                Dz.toast(MainActivity.this, g.label + " ditambahkan", 1);
            });
            softPress(row);
            list.addView(row);
        }
        if (shown == 0) {
            TextView t = Dz.body(this, others.isEmpty() ? "Semua aplikasi di HP ini sudah ada di Game kamu."
                    : "Tidak ada aplikasi yang cocok.", 13.5f, Dz.mut());
            t.setGravity(Gravity.CENTER);
            t.setPadding(0, dp(18), 0, dp(18));
            list.addView(t);
        }
    }

    // ---------------------------------------------------------------- mode game

    private boolean armAsked = false;
    private static final int REQ_REC = 71, REQ_AUDIO = 72;

    private boolean wantArm() {
        return Prefs.flag(this, "rec_arm") && !RecordService.armed;
    }

    private void askRecordArm() {
        new Thread(new Runnable() {
            @Override public void run() {
                if (ShizukuHelper.ready()) {
                    // Dengan Shizuku, izin diberikan diam-diam: tanpa dialog sistem.
                    ShizukuHelper.exec("appops set " + getPackageName() + " PROJECT_MEDIA allow\n"
                            + "pm grant " + getPackageName() + " android.permission.RECORD_AUDIO\n");
                }
                runOnUiThread(new Runnable() { @Override public void run() { armAudioStep(); } });
            }
        }).start();
    }

    private void armAudioStep() {
        boolean wantAudio = prefs.getBoolean(RecordService.PREF_GAME, true) || prefs.getBoolean(RecordService.PREF_MIC, false);
        if (wantAudio && Build.VERSION.SDK_INT >= 23
                && checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)
                != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{android.Manifest.permission.RECORD_AUDIO}, REQ_AUDIO);
        } else {
            armProjectionStep();
        }
    }

    private void armProjectionStep() {
        try {
            android.media.projection.MediaProjectionManager m = (android.media.projection.MediaProjectionManager)
                    getSystemService(Context.MEDIA_PROJECTION_SERVICE);
            startActivityForResult(m.createScreenCaptureIntent(), REQ_REC);
        } catch (Exception e) {
            startMode();                      // lanjut tanpa izin rekam
        }
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] p, int[] r) {
        super.onRequestPermissionsResult(code, p, r);
        if (code == REQ_AUDIO) armProjectionStep();
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req != REQ_REC) return;
        if (res == RESULT_OK && data != null) RecordService.arm(this, res, data, false);
        startMode();                          // lanjut masuk game, izin atau tidak
    }

    private void startMode() {
        final GameItem game = selectedItem();
        if (game == null) {
            Dz.toast(this, "Pilih game dulu", 2);
            return;
        }
        String missing = missingPermissions();
        if (missing != null) {
            Dz.toast(this, "Atur dulu: " + missing, 2);
            handler.postDelayed(new Runnable() {
                @Override public void run() {
                    if (!isFinishing() && !isDestroyed()) Ui.goTab(MainActivity.this, Ui.TAB_SET);
                }
            }, 700);
            return;
        }
        if ((Prefs.flag(this, "freeze") || Prefs.flag(this, "perf") || Prefs.flag(this, "netfocus"))
                && !ShizukuHelper.ready()) {
            Dz.toast(this, "Shizuku belum aktif, pakai cara biasa", 0);
        }

        // Izin rekam layar diminta di awal sesi (di GameBoost), supaya merekam di dalam game tidak
        // memindahkan layar lagi.
        if (!armAsked && wantArm()) {
            armAsked = true;
            askRecordArm();
            return;
        }
        armAsked = false;

        if (Prefs.flag(this, "anim")) {
            // Animasi masuk game: persiapan dijalankan di layar itu, lalu game terbuka.
            startActivity(new Intent(this, LaunchActivity.class).putExtra(LaunchActivity.EXTRA_PKG, game.pkg));
            return;
        }

        starting = true;
        btnMain.setActive(false);
        btnMain.setLabel("Bentar…");
        final Context app = getApplicationContext();
        new Thread(new Runnable() {
            @Override public void run() {
                try {
                    SessionRunner.run(app, game.pkg, null, true);
                } catch (Throwable ignored) {
                }
                runOnUiThread(new Runnable() {
                    @Override public void run() {
                        starting = false;
                        btnMain.setActive(true);
                        if (!isFinishing() && !isDestroyed()
                                && !GameLauncher.launch(MainActivity.this, game.pkg)) {
                            Dz.toast(MainActivity.this, "Game tidak bisa dibuka", 2);
                        }
                        ctaRunning = null;
                        updateBottom();
                    }
                });
            }
        }).start();
    }

    /** Izin wajib yang masih kurang untuk setelan sekarang, atau null jika sudah lengkap. */
    private String missingPermissions() {
        return PermHelper.missing(this);
    }

    // ---------------------------------------------------------------- pembaruan tampilan

    private static void setTxt(TextView t, CharSequence s) {
        if (!TextUtils.equals(t.getText(), s)) t.setText(s);
    }

    /** "53" besar dan "%" kecil di satu teks. */
    private static CharSequence numUnit(String num, String unit) {
        SpannableStringBuilder sb = new SpannableStringBuilder(num);
        int a = sb.length();
        sb.append(unit);
        sb.setSpan(new RelativeSizeSpan(13f / 23f), a, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        return sb;
    }

    private static int[] grad(int level) {
        if (level >= 2) return new int[]{0xFFFF8A8E, 0xFFE5484D};
        if (level == 1) return new int[]{0xFFFFC26B, 0xFFE58A00};
        return new int[]{0xFF34D399, 0xFF12A15F};
    }

    private static String comma(float v) {
        return String.format(Locale.US, "%.1f", v).replace('.', ',');
    }

    /** RAM, suhu, baterai, dan skor kesiapan dari data nyata. */
    private void updateStatus() {
        final boolean intro = introPending;
        introPending = false;
        SysInfo.Ram r = SysInfo.ram(this);
        SysInfo.Batt b = SysInfo.battery(this);
        ReadinessScore.Result rs = ReadinessScore.compute(this);

        // RAM
        int[] gr = grad(r.usedPct >= 88 ? 2 : (r.usedPct >= 75 ? 1 : 0));
        if (intro) {
            Motion.countUp(sRam.val, r.usedPct, 110, new Motion.Fmt() {
                @Override public CharSequence format(int v) { return numUnit(String.valueOf(v), "%"); }
            });
        } else {
            setTxt(sRam.val, numUnit(String.valueOf(r.usedPct), "%"));
        }
        sRam.bar.set(r.usedPct, gr[0], gr[1], intro, 360);
        setTxt(sRam.sub, comma(r.usedMb / 1024f) + " / " + comma(r.totalMb / 1024f) + " GB");

        // Suhu
        int tl = b.tempC >= 43f ? 2 : (b.tempC >= 40f ? 1 : 0);
        gr = grad(tl);
        int tenths = Math.round(b.tempC * 10f);
        if (intro) {
            Motion.countUp(sTemp.val, tenths, 110, new Motion.Fmt() {
                @Override public CharSequence format(int v) {
                    return numUnit((v / 10) + "," + (v % 10), "°C");
                }
            });
        } else {
            setTxt(sTemp.val, numUnit((tenths / 10) + "," + (tenths % 10), "°C"));
        }
        sTemp.bar.set(Math.round((b.tempC - 19f) / 40f * 100f), gr[0], gr[1], intro, 360);
        setTxt(sTemp.sub, tl == 2 ? "Panas" : (tl == 1 ? "Hangat" : "Normal"));

        // Baterai
        int bl = b.level <= 15 && !b.charging ? 2 : (b.level <= 30 && !b.charging ? 1 : 0);
        gr = grad(bl);
        if (intro) {
            Motion.countUp(sBatt.val, b.level, 110, new Motion.Fmt() {
                @Override public CharSequence format(int v) { return numUnit(String.valueOf(v), "%"); }
            });
        } else {
            setTxt(sBatt.val, numUnit(String.valueOf(b.level), "%"));
        }
        sBatt.bar.set(b.level, gr[0], gr[1], intro, 360);
        setTxt(sBatt.sub, b.charging ? "Mengisi daya" : "Tidak mengisi");

        // Cincin skor kesiapan
        lastScore = rs.score;
        ring.setScore(rs.score, intro, 260);
        updateHeroStatus();
    }

    /** Nama game di kartu hero. fade = teks hero memudar masuk (saat game diganti). */
    private void updateHero(boolean fade) {
        GameItem g = selectedItem();
        setTxt(heroName, g != null ? g.label : "Pilih game");
        setTxt(heroSub, g != null ? "Game dipilih" : "Pilih game di bawah");
        updateHeroStatus();
        if (fade && Motion.enabled(this)) {
            heroTx.setAlpha(0f);
            heroTx.setTranslationY(dp(6));
            heroTx.animate().alpha(1f).translationY(0f).setStartDelay(0).setDuration(420)
                    .setInterpolator(Motion.IOS).start();
        }
    }

    private void updateHeroStatus() {
        if (heroStatus == null) return;
        String text;
        int color;
        int icon;
        if (GameService.running) {
            text = "Mode game aktif";
            color = Dz.OK;
            icon = R.drawable.dz_bolt;
        } else if (lastScore < 0) {
            text = "Memeriksa…";
            color = Dz.mut();
            icon = R.drawable.dz_check;
        } else if (lastScore >= 80) {
            text = "Siap main";
            color = Dz.OK;
            icon = R.drawable.dz_check;
        } else if (lastScore >= 55) {
            text = "Cukup siap";
            color = Dz.OK;
            icon = R.drawable.dz_check;
        } else if (lastScore >= 35) {
            text = "Kurang siap";
            color = Dz.WARN;
            icon = R.drawable.dz_info;
        } else {
            text = "Belum siap";
            color = Dz.BAD;
            icon = R.drawable.dz_info;
        }
        setTxt(heroStatus, text);
        heroStatus.setTextColor(color);
        heroIcon.setImageResource(icon);
        heroIcon.setColorFilter(color);
    }

    /** Tombol utama dan catatan kecil di bawahnya. */
    private void updateBottom() {
        if (btnMain == null || starting) return;
        GameItem g = selectedItem();
        boolean running = GameService.running;
        if (ctaRunning == null || ctaRunning != running) {
            ctaRunning = running;
            GradientDrawable bg = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                    running ? new int[]{0xFFEC5A5F, 0xFFD93D43} : new int[]{0xFF2F8BF7, 0xFF1A6BDB});
            bg.setCornerRadius(dp(16));
            btnMain.setBackground(bg);
            btnMain.setIcon(running ? R.drawable.dz_stop : R.drawable.dz_bolt);
        }
        String label;
        if (running) {
            label = "Hentikan";
        } else if (g != null) {
            String n = g.label;
            label = "Main " + (n.length() > 20 ? n.substring(0, 18) + "…" : n);
        } else {
            label = "Mulai";
        }
        btnMain.setLabel(label);

        String note;
        if (running) {
            note = "Mode game sedang aktif";
        } else if (g == null) {
            note = "Pilih game dulu di bawah";
        } else if (Prefs.flag(this, "freeze") && ShizukuHelper.ready()) {
            note = "Aplikasi lain dibekukan saat main";
        } else if (Prefs.flag(this, "kill")) {
            note = "Aplikasi lain ditutup saat main";
        } else {
            note = "Aplikasi lain dibiarkan saat main";
        }
        setTxt(tvNote, note);
    }

    private void refreshBanner() {
        List<String> miss = PermKit.missing(this);
        if (miss.isEmpty()) {
            banner.setVisibility(View.GONE);
            return;
        }
        Dz.setBanner(banner, miss.size() + " izin belum diberikan", PermKit.names(miss));
        banner.setVisibility(View.VISIBLE);
    }

    /** Ringkasan di kartu Fitur dan Peringatan waktu. */
    private void updateShortcuts() {
        int sat = prefs.getInt(GameBooster.PREF_SAT, 100);
        StringBuilder sig = new StringBuilder();
        int active = 0;
        for (String k : FIT_KEYS) {
            boolean vivid = "vivid".equals(k);
            boolean sel = vivid ? sat > 100 : Prefs.flag(this, k);
            boolean eff = sel;
            if (sel) {
                String need = PermKit.need(k);
                eff = need == null || PermKit.has(this, need);
            }
            if (eff) active++;
            sig.append(sel ? '1' : '0');
        }
        String key = sig.toString() + ":" + active;
        if (!key.equals(fitSig)) {
            fitSig = key;
            tvFitSub.setText(active + " dari " + FIT_KEYS.length + " aktif");
            fitDots.removeAllViews();
            for (int i = 0; i < FIT_KEYS.length; i++) {
                View d = new View(this);
                d.setBackground(Dz.solid(this, sig.charAt(i) == '1' ? Dz.PRI : Dz.track(), 3));
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(5), 1f);
                if (i > 0) lp.setMarginStart(dp(4));
                fitDots.addView(d, lp);
            }
        }
        setTxt(tvTimeSub, WaktuPrefs.on(this) ? "Aktif · " + WaktuPrefs.lim(this) + " menit" : "Mati");
    }

    // ---------------------------------------------------------------- pulihkan aplikasi

    private void updateRestore() {
        int n = GameBooster.pendingCount(this);
        // Selama mode game aktif, aplikasi memang sedang dibekukan: jangan tawarkan pemulihan.
        boolean show = n > 0 && !GameService.running;
        boolean was = cardRestore.getVisibility() == View.VISIBLE;
        if (show) {
            setTxt(tvRestoreTitle, "Pulihkan " + n + " aplikasi");
            if (!was) {
                cardRestore.setVisibility(View.VISIBLE);
                if (Motion.enabled(this)) {
                    cardRestore.setAlpha(0f);
                    cardRestore.setTranslationY(dp(8));
                    cardRestore.animate().alpha(1f).translationY(0f).setStartDelay(0).setDuration(380)
                            .setInterpolator(Motion.IOS).start();
                }
            }
        } else if (was) {
            cardRestore.setVisibility(View.GONE);
        }
    }

    private void restoreAll() {
        if (!ShizukuHelper.ready()) {
            Dz.toast(this, "Nyalakan Shizuku dulu", 2);
            return;
        }
        final Context app = getApplicationContext();
        new Thread(new Runnable() {
            @Override public void run() {
                final int n = GameBooster.restoreSession(app);
                runOnUiThread(new Runnable() {
                    @Override public void run() {
                        if (isFinishing() || isDestroyed()) return;
                        if (n >= 0) Dz.toast(MainActivity.this, "Dipulihkan: " + n + " aplikasi", 1);
                        else Dz.toast(MainActivity.this, "Gagal, coba lagi", 2);
                        updateRestore();
                    }
                });
            }
        }).start();
    }

    // ---------------------------------------------------------------- view kecil khusus Beranda

    /** Cincin skor 108 dp: jalur, busur gradasi biru, angka 36sp dan "skor". */
    private static final class BerandaRing extends View {
        private final Paint track = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint arc = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint num = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint cap = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private final float d;
        private float shown = 0f;
        private int target = -1;
        private ValueAnimator anim;

        BerandaRing(Context c) {
            super(c);
            d = c.getResources().getDisplayMetrics().density;
            track.setStyle(Paint.Style.STROKE);
            track.setStrokeWidth(9 * d);
            track.setColor(Dz.track());
            arc.setStyle(Paint.Style.STROKE);
            arc.setStrokeWidth(9 * d);
            arc.setStrokeCap(Paint.Cap.ROUND);
            num.setTextAlign(Paint.Align.CENTER);
            num.setTypeface(Dz.tf(700));
            num.setTextSize(36 * d);
            num.setLetterSpacing(-0.03f);
            num.setColor(Dz.ink());
            cap.setTextAlign(Paint.Align.CENTER);
            cap.setTypeface(Dz.tf(600));
            cap.setTextSize(13 * d);
            cap.setColor(Dz.mut());
        }

        /** fromZero = busur tumbuh dari 0 (gerak masuk, 1,3 detik); selain itu menyesuaikan singkat. */
        void setScore(int score, boolean fromZero, long delayMs) {
            score = Math.max(0, Math.min(100, score));
            if (!fromZero && score == target) return;
            target = score;
            if (anim != null) anim.cancel();
            if (!Motion.enabled(getContext())) {
                shown = score;
                invalidate();
                return;
            }
            if (fromZero) shown = 0f;
            anim = ValueAnimator.ofFloat(shown, score);
            anim.setStartDelay(fromZero ? delayMs : 0);
            anim.setDuration(fromZero ? 1300 : 500);
            anim.setInterpolator(Motion.IOS);
            anim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
                @Override public void onAnimationUpdate(ValueAnimator a) {
                    shown = (Float) a.getAnimatedValue();
                    invalidate();
                }
            });
            anim.start();
        }

        @Override
        protected void onSizeChanged(int w, int h, int ow, int oh) {
            super.onSizeChanged(w, h, ow, oh);
            // gradasi diagonal di kotak yang berputar -90 derajat: terang di kiri bawah, pekat di kanan atas
            arc.setShader(new LinearGradient(0, h, w, 0, 0xFF5CB8FF, 0xFF1E7CF2, Shader.TileMode.CLAMP));
        }

        @Override
        protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight();
            float r = Math.min(w, h) / 108f * 46f;
            float cx = w / 2f, cy = h / 2f;
            rect.set(cx - r, cy - r, cx + r, cy + r);
            c.drawArc(rect, 0, 360, false, track);
            if (shown > 0.01f) c.drawArc(rect, -90, 360f * shown / 100f, false, arc);
            // takik patokan: 60 = cukup, 80 = siap
            cap.setStyle(Paint.Style.STROKE);
            cap.setStrokeWidth(1.6f * d);
            cap.setColor(Tone.dark ? 0xFF14264F : 0xFFFFFFFF);
            for (int m = 0; m < 2; m++) {
                double a = Math.toRadians(-90 + 360 * (m == 0 ? 0.6 : 0.8));
                float r1 = r - 5.5f * d, r2 = r + 5.5f * d;
                c.drawLine(cx + (float) Math.cos(a) * r1, cy + (float) Math.sin(a) * r1,
                        cx + (float) Math.cos(a) * r2, cy + (float) Math.sin(a) * r2, cap);
            }
            cap.setStyle(Paint.Style.FILL);
            cap.setColor(Dz.mut());
            float numSize = 36 * d, capSize = 13 * d;
            float block = numSize + 4 * d + capSize;
            float top = (h - block) / 2f;
            c.drawText(String.valueOf(Math.round(shown)), cx, top + numSize * 0.84f, num);
            c.drawText("skor", cx, top + numSize + 4 * d + capSize * 0.92f, cap);
        }

        @Override
        protected void onDetachedFromWindow() {
            if (anim != null) anim.cancel();
            super.onDetachedFromWindow();
        }
    }

    /** Bar tipis 5 dp dengan isi gradasi mendatar yang tumbuh halus (0,9 detik). */
    private static final class BerandaBar extends View {
        private final Paint track = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();
        private float frac = 0f;
        private float target = -1f;
        private int c1 = 0xFF34D399, c2 = 0xFF12A15F;
        private ValueAnimator anim;

        BerandaBar(Context c) {
            super(c);
            track.setColor(Dz.track());
        }

        void set(int pct, int col1, int col2, boolean fromZero, long delayMs) {
            float f = Math.max(0f, Math.min(1f, pct / 100f));
            c1 = col1;
            c2 = col2;
            if (!fromZero && Math.abs(f - target) < 0.0001f) {
                invalidate();
                return;
            }
            target = f;
            if (anim != null) anim.cancel();
            if (!Motion.enabled(getContext())) {
                frac = f;
                invalidate();
                return;
            }
            if (fromZero) frac = 0f;
            anim = ValueAnimator.ofFloat(frac, f);
            anim.setStartDelay(fromZero ? delayMs : 0);
            anim.setDuration(fromZero ? 900 : 500);
            anim.setInterpolator(Motion.IOS);
            anim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
                @Override public void onAnimationUpdate(ValueAnimator a) {
                    frac = (Float) a.getAnimatedValue();
                    invalidate();
                }
            });
            anim.start();
        }

        @Override
        protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight();
            float rad = h / 2f;
            r.set(0, 0, w, h);
            c.drawRoundRect(r, rad, rad, track);
            float fw = w * frac;
            if (fw <= 0.5f) return;
            fill.setShader(new LinearGradient(0, 0, fw, 0, c1, c2, Shader.TileMode.CLAMP));
            r.set(0, 0, fw, h);
            c.drawRoundRect(r, rad, rad, fill);
        }

        @Override
        protected void onDetachedFromWindow() {
            if (anim != null) anim.cancel();
            super.onDetachedFromWindow();
        }
    }

    /** ScrollView yang tingginya dibatasi (daftar aplikasi di lembar Tambah). */
    private static final class BerandaMaxScroll extends ScrollView {
        private final int maxH;

        BerandaMaxScroll(Context c, int maxHeightPx) {
            super(c);
            maxH = maxHeightPx;
            setOverScrollMode(View.OVER_SCROLL_NEVER);
        }

        @Override
        protected void onMeasure(int w, int h) {
            int mode = MeasureSpec.getMode(h);
            int size = MeasureSpec.getSize(h);
            int cap = mode == MeasureSpec.UNSPECIFIED ? maxH : Math.min(size, maxH);
            super.onMeasure(w, MeasureSpec.makeMeasureSpec(cap, MeasureSpec.AT_MOST));
        }
    }
}
