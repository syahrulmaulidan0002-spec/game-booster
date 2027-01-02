package com.gameboost.app;

import android.animation.ValueAnimator;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.PixelFormat;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.InputType;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Kucing penemani: kucing chibi melayang di atas game. Diketuk, ia membuka gelembung berisi info perangkat
 * (Wi-Fi, internet, FPS, patah-patah, lama main), kolom obrolan (AI gratis Gemini bila kunci diisi), dan perintah
 * putar lagu di Spotify. Mengetik butuh fokus, jadi game sebentar kehilangan fokus selama papan ketik terbuka.
 */
final class Companion {

    interface Host {
        int fps();                                  // FPS terakhir dari panel, <0 = tidak ada
        NetProbe.Snapshot net();                    // null bila belum ada
        long sessionSec();
        String gamePkg();
        void openMusicIntent(String pkg, Intent launch);
        void screenshot();
        void toggleRecord();
        boolean recording();
    }

    private static final String SPOTIFY = "com.spotify.music";
    // warna mengikuti kucing: bulu krem, garis tinta, pipi merah muda
    private static final int TEXT = 0xFF2B2B2B, MUTED = 0xFF857A75, ACCENT = 0xFFF4A6A6,
            GOOD = 0xFF2E9E6B, WARN = 0xFFC98A00, BAD = 0xFFD64545,
            CREAM = 0xFFFFFBF2, SAND = 0xFFF6EFE4, BLUSH = 0xFFFDE4E4, LINE = 0xFF3A3A3A;

    private final Context ctx;
    private final Host host;
    private final WindowManager wm;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private final ExecutorService aiPool = Executors.newSingleThreadExecutor();
    private final DisplayMetrics dm;
    private final float dens;

    // kucing melayang
    private FrameLayout catRoot;
    private CatView catView;
    private TextView badge;
    private WindowManager.LayoutParams catLp;
    private boolean catAdded;

    // gelembung
    private LinearLayout bubble;
    private WindowManager.LayoutParams bubLp;
    private boolean bubbleOpen, bubbleAdded, typing;
    private CatView headCat;
    private TextView say;
    private final TextView[] infoVal = new TextView[5];
    private LinearLayout chatBox;
    private ScrollView chatScroll;
    private EditText input;
    private boolean destroyed;

    private final List<CatAi.Turn> history = new ArrayList<>();
    private volatile Info info = new Info();
    private boolean busy;

    private static final class Info {
        String wifi = "belum terukur", internet = "belum terukur", fps = "belum terukur", stutter = "belum terukur",
                play = "-";
        int wifiLvl = 0, netLvl = 0, stLvl = 0;      // 0 belum tahu, 1 baik, 2 sedang, 3 buruk
        int fpsVal = -1;
        boolean online = true;
    }

    Companion(Context c, Host h) {
        ctx = c;
        host = h;
        wm = (WindowManager) c.getSystemService(Context.WINDOW_SERVICE);
        dm = c.getResources().getDisplayMetrics();
        dens = dm.density;
    }

    private int dp(float v) { return Math.round(v * dens); }

    // ---------------------------------------------------------------- kucing melayang

    void show() {
        if (catAdded || destroyed) return;
        try {
            catRoot = new FrameLayout(ctx);
            catView = new CatView(ctx);
            catRoot.addView(catView, new FrameLayout.LayoutParams(dp(76), dp(76)));
            badge = new TextView(ctx);
            badge.setText("!");
            badge.setTextColor(0xFF2A1400);
            badge.setTextSize(11);
            badge.setTypeface(Typeface.DEFAULT_BOLD);
            badge.setGravity(Gravity.CENTER);
            GradientDrawable bg = new GradientDrawable();
            bg.setShape(GradientDrawable.OVAL);
            bg.setColor(WARN);
            badge.setBackground(bg);
            badge.setVisibility(View.GONE);
            FrameLayout.LayoutParams bl = new FrameLayout.LayoutParams(dp(18), dp(18), Gravity.TOP | Gravity.END);
            catRoot.addView(badge, bl);

            catLp = new WindowManager.LayoutParams(dp(76), dp(76),
                    WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
                    PixelFormat.TRANSLUCENT);
            catLp.gravity = Gravity.TOP | Gravity.START;
            catLp.x = Prefs.get(ctx).getInt("cat_x", dp(4));
            catLp.y = Prefs.get(ctx).getInt("cat_y", (int) (dm.heightPixels * 0.35f));
            clampCat();
            catRoot.setOnTouchListener(dragTouch);
            wm.addView(catRoot, catLp);
            catAdded = true;
            nextQuipAt = SystemClock.elapsedRealtime() + 150000;
            ui.postDelayed(greet, 3000);
            ui.postDelayed(ticker, 2500);
            ui.postDelayed(lyricTick, 1000);
        } catch (Throwable t) {
            catAdded = false;
        }
    }

    private void clampCat() {
        catLp.x = Math.max(0, Math.min(dm.widthPixels - dp(76), catLp.x));
        catLp.y = Math.max(0, Math.min(dm.heightPixels - dp(76), catLp.y));
    }

    private final View.OnTouchListener dragTouch = new View.OnTouchListener() {
        float downX, downY;
        int startX, startY;
        boolean moved;

        @Override public boolean onTouch(View v, MotionEvent e) {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    downX = e.getRawX();
                    downY = e.getRawY();
                    startX = catLp.x;
                    startY = catLp.y;
                    moved = false;
                    return true;
                case MotionEvent.ACTION_MOVE:
                    float dx = e.getRawX() - downX, dy = e.getRawY() - downY;
                    if (!moved && Math.hypot(dx, dy) > ViewConfiguration.get(ctx).getScaledTouchSlop()) moved = true;
                    if (moved) {
                        catLp.x = startX + (int) dx;
                        catLp.y = startY + (int) dy;
                        clampCat();
                        try {
                            wm.updateViewLayout(catRoot, catLp);
                        } catch (Throwable ignored) {
                        }
                    }
                    return true;
                case MotionEvent.ACTION_UP:
                    if (!moved) toggleBubble();
                    else snap();
                    return true;
                default:
                    return true;
            }
        }
    };

    private void snap() {
        final int from = catLp.x;
        final int to = (catLp.x + dp(38) < dm.widthPixels / 2) ? dp(2) : dm.widthPixels - dp(76) - dp(2);
        ValueAnimator a = ValueAnimator.ofInt(from, to);
        a.setDuration(180);
        a.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override public void onAnimationUpdate(ValueAnimator v) {
                if (destroyed || !catAdded) return;
                catLp.x = (Integer) v.getAnimatedValue();
                try {
                    wm.updateViewLayout(catRoot, catLp);
                } catch (Throwable ignored) {
                }
            }
        });
        a.start();
        Prefs.get(ctx).edit().putInt("cat_x", to).putInt("cat_y", catLp.y).apply();
    }

    // ---------------------------------------------------------------- data dari panel

    /** Dipanggil GameService tiap siklus sampel (thread utama). Murah: hanya memperbarui lencana "!" dan keadaan kucing. */
    void onSample() {
        if (destroyed || !catAdded) return;
        Info i = quick();
        info = i;
        boolean issue = i.wifiLvl == 3 || i.netLvl == 3 || (i.fpsVal > 0 && i.fpsVal < 20);
        badge.setVisibility(issue && !bubbleOpen ? View.VISIBLE : View.GONE);
        chatter(i);
        if (!bubbleOpen && !talkHold) catView.setState(issue ? CatView.WORRIED : musicPlaying() ? CatView.MUSIC : CatView.IDLE);
    }

    private boolean musicPlaying() {
        try {
            return MusicWatcher.get(ctx).playing();
        } catch (Throwable t) {
            return false;
        }
    }

    private Info quick() {
        Info i = new Info();
        NetProbe.Link l = NetProbe.link(ctx);
        i.online = l.online;
        if (!l.online) {
            i.wifi = l.wifi ? "terhubung tapi tanpa internet" : "tidak tersambung";
            i.wifiLvl = 3;
        } else if (l.wifi) {
            String band = l.band == null || l.band.isEmpty() ? "" : l.band + ", ";
            if (l.rssi == NetProbe.NO_RSSI) {
                i.wifi = band + "sinyal tidak terbaca";
            } else {
                String q;
                if (l.rssi > -55) { q = "kuat"; i.wifiLvl = 1; }
                else if (l.rssi > -67) { q = "bagus"; i.wifiLvl = 1; }
                else if (l.rssi > -75) { q = "sedang"; i.wifiLvl = 2; }
                else { q = "lemah"; i.wifiLvl = 3; }
                i.wifi = band + q + " (" + l.rssi + " dBm)";
            }
        } else if (l.cellular) {
            i.wifi = "pakai data seluler";
            i.wifiLvl = 2;
        } else {
            i.wifi = "jaringan lain";
        }
        NetProbe.Snapshot s = host.net();
        if (!l.online) {
            i.internet = "tidak ada internet";
            i.netLvl = 3;
        } else if (s == null || s.avg < 0 || s.ok < 1) {
            i.internet = "terhubung, ping belum terukur";
        } else {
            String st = s.jitter <= 15 ? "stabil" : s.jitter <= 35 ? "agak goyang" : "tidak stabil";
            i.internet = String.format(Locale.US, "ping %.0f ms, %s", s.avg, st);
            i.netLvl = s.quality == NetProbe.Q_GOOD ? 1 : s.quality == NetProbe.Q_FAIR ? 2 : s.quality == NetProbe.Q_BAD ? 3 : 0;
        }
        int f = host.fps();
        i.fpsVal = f;
        i.fps = f > 0 ? f + " FPS" : "belum terukur (butuh Shizuku dan panel terbuka)";
        long sec = host.sessionSec();
        i.play = sec >= 3600 ? (sec / 3600) + " jam " + ((sec % 3600) / 60) + " menit" : (sec / 60) + " menit";
        return i;
    }

    // ---------------------------------------------------------------- gelembung

    private boolean talkHold;

    private void toggleBubble() {
        if (bubbleOpen) closeBubble();
        else openBubble();
    }

    private void openBubble() {
        if (destroyed || bubbleOpen) return;
        if (!bubbleAdded) buildBubble();
        if (!bubbleAdded) return;
        bubbleOpen = true;
        placeBubble();
        badge.setVisibility(View.GONE);
        bubble.setVisibility(View.VISIBLE);
        bubble.setAlpha(0f);
        bubble.setScaleX(0.92f);
        bubble.setScaleY(0.92f);
        bubble.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(180).start();
        setCatState(CatView.TALK, 1800);
        refreshNow();
        ui.postDelayed(loop, 2500);
    }

    /** Gelembung muncul di samping kucing (sisi yang lega), bukan di tengah layar. */
    private void placeBubble() {
        int w = bubLp.width;
        boolean right = catLp.x + dp(38) < dm.widthPixels / 2;
        bubLp.x = right ? catLp.x + dp(76) + dp(6) : catLp.x - w - dp(6);
        bubLp.x = Math.max(dp(4), Math.min(dm.widthPixels - w - dp(4), bubLp.x));
        bubLp.y = Math.max(dp(8), Math.min(dm.heightPixels / 2, catLp.y - dp(20)));
        try {
            wm.updateViewLayout(bubble, bubLp);
        } catch (Throwable ignored) {
        }
    }

    private void closeBubble() {
        if (!bubbleOpen) return;
        bubbleOpen = false;
        ui.removeCallbacks(loop);
        setTyping(false);
        hideIme();
        if (bubble != null) bubble.setVisibility(View.GONE);
    }

    private final Runnable loop = new Runnable() {
        @Override public void run() {
            if (!bubbleOpen || destroyed) return;
            refreshNow();
            ui.postDelayed(this, 2500);
        }
    };

    private void setCatState(String st, long holdMs) {
        if (headCat != null) headCat.setState(st);
        catView.setState(st);
        talkHold = true;
        ui.removeCallbacks(releaseTalk);
        ui.postDelayed(releaseTalk, holdMs);
    }

    private final Runnable releaseTalk = new Runnable() {
        @Override public void run() {
            talkHold = false;
            Info i = info;
            boolean issue = i.wifiLvl == 3 || i.netLvl == 3 || i.stLvl == 3;
            String st = issue ? CatView.WORRIED : musicPlaying() ? CatView.MUSIC : CatView.IDLE;
            if (headCat != null) headCat.setState(st);
            if (catView != null) catView.setState(st);
        }
    };

    private TextView label(String s, float sp, int color, boolean bold) {
        TextView t = new TextView(ctx);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    private GradientDrawable round(int color, float r, int stroke) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(r));
        if (stroke != 0) g.setStroke(Math.max(1, Math.round(dens * 1.5f)), stroke);
        return g;
    }

    private void buildBubble() {
        try {
            final int maxH = dm.heightPixels - dp(40);
            final int w = Math.min(dp(268), dm.widthPixels - dp(76) - dp(16));

            LinearLayout col = new LinearLayout(ctx);
            col.setOrientation(LinearLayout.VERTICAL);
            col.setPadding(dp(12), dp(10), dp(12), dp(12));

            // kepala
            LinearLayout head = new LinearLayout(ctx);
            head.setGravity(Gravity.CENTER_VERTICAL);
            headCat = new CatView(ctx);
            head.addView(headCat, new LinearLayout.LayoutParams(dp(40), dp(40)));
            LinearLayout ht = new LinearLayout(ctx);
            ht.setOrientation(LinearLayout.VERTICAL);
            ht.setPadding(dp(8), 0, dp(8), 0);
            ht.addView(label("Kucing penemani", 13.5f, TEXT, true));
            say = label("Halo! Aku temani mainmu.", 11, MUTED, false);
            ht.addView(say);
            head.addView(ht, new LinearLayout.LayoutParams(0, -2, 1f));
            TextView x = label("✕", 16, MUTED, true);
            x.setPadding(dp(10), dp(6), dp(4), dp(6));
            x.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { closeBubble(); }
            });
            head.addView(x);
            col.addView(head);

            // info
            String[] names = {"Wi-Fi", "Internet", "FPS", "Patah-patah", "Lama main"};
            LinearLayout box = new LinearLayout(ctx);
            box.setOrientation(LinearLayout.VERTICAL);
            box.setBackground(round(SAND, 12, 0));
            box.setPadding(dp(10), dp(5), dp(10), dp(5));
            for (int i = 0; i < names.length; i++) {
                LinearLayout row = new LinearLayout(ctx);
                row.setPadding(0, dp(2), 0, dp(2));
                TextView n = label(names[i], 11, MUTED, false);
                row.addView(n, new LinearLayout.LayoutParams(dp(72), -2));
                infoVal[i] = label("...", 11.5f, TEXT, true);
                row.addView(infoVal[i], new LinearLayout.LayoutParams(0, -2, 1f));
                box.addView(row);
            }
            LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(-1, -2);
            bp.topMargin = dp(10);
            col.addView(box, bp);

            // obrolan
            chatBox = new LinearLayout(ctx);
            chatBox.setOrientation(LinearLayout.VERTICAL);
            chatScroll = new ScrollView(ctx);
            chatScroll.addView(chatBox);
            LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(-1, dp(72));
            cp.topMargin = dp(10);
            col.addView(chatScroll, cp);

            // tombol cepat
            HorizontalScrollView hs = new HorizontalScrollView(ctx);
            hs.setHorizontalScrollBarEnabled(false);
            LinearLayout chips = new LinearLayout(ctx);
            String[][] cs = {{"Putar lagu", "putar "}, {"Playlist", "playlist "}, {"Jeda", "jeda"}, {"Lanjut", "lanjut"},
                    {"Ganti lagu", "ganti lagu"}, {"Lirik", "lirik"}, {"Screenshot", "screenshot"}, {"Rekam", "rekam"}, {"Cek HP", "cek hp"}};
            for (final String[] c : cs) {
                TextView t = label(c[0], 11.5f, TEXT, true);
                t.setBackground(round(BLUSH, 14, ACCENT));
                t.setPadding(dp(12), dp(6), dp(12), dp(6));
                t.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        if (c[1].endsWith(" ")) {
                            setTyping(true);
                            input.setText(c[1]);
                            input.setSelection(input.getText().length());
                            input.requestFocus();
                            showIme();
                        } else {
                            submit(c[1]);
                        }
                    }
                });
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
                lp.rightMargin = dp(6);
                chips.addView(t, lp);
            }
            hs.addView(chips);
            LinearLayout.LayoutParams hp = new LinearLayout.LayoutParams(-1, -2);
            hp.topMargin = dp(8);
            col.addView(hs, hp);

            // kolom ketik
            LinearLayout inRow = new LinearLayout(ctx);
            inRow.setGravity(Gravity.CENTER_VERTICAL);
            input = new EditText(ctx);
            input.setHint("Ketik pesan atau putar <judul>");
            input.setHintTextColor(0xFFB0A49E);
            input.setTextColor(TEXT);
            input.setTextSize(12.5f);
            input.setSingleLine(true);
            input.setInputType(InputType.TYPE_CLASS_TEXT);
            input.setImeOptions(EditorInfo.IME_ACTION_SEND);
            input.setBackground(round(SAND, 14, 0));
            input.setPadding(dp(12), dp(7), dp(12), dp(7));
            input.setOnTouchListener(new View.OnTouchListener() {
                @Override public boolean onTouch(View v, MotionEvent e) {
                    if (e.getAction() == MotionEvent.ACTION_DOWN && !typing) {
                        setTyping(true);
                        ui.post(new Runnable() {
                            @Override public void run() {
                                input.requestFocus();
                                showIme();
                            }
                        });
                        return true;
                    }
                    return false;
                }
            });
            input.setOnEditorActionListener(new TextView.OnEditorActionListener() {
                @Override public boolean onEditorAction(TextView v, int a, android.view.KeyEvent ev) {
                    send();
                    return true;
                }
            });
            inRow.addView(input, new LinearLayout.LayoutParams(0, -2, 1f));
            TextView sb = label("Kirim", 12, TEXT, true);
            sb.setBackground(round(ACCENT, 14, LINE));
            sb.setPadding(dp(13), dp(8), dp(13), dp(8));
            sb.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { send(); }
            });
            LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(-2, -2);
            sp.leftMargin = dp(6);
            inRow.addView(sb, sp);
            LinearLayout.LayoutParams ip = new LinearLayout.LayoutParams(-1, -2);
            ip.topMargin = dp(8);
            col.addView(inRow, ip);

            // dibatasi tinggi layar; isinya bisa digulir
            ScrollView outer = new ScrollView(ctx) {
                @Override protected void onMeasure(int wSpec, int hSpec) {
                    super.onMeasure(wSpec, MeasureSpec.makeMeasureSpec(maxH, MeasureSpec.AT_MOST));
                }
            };
            outer.setFillViewport(false);
            outer.addView(col);

            bubble = new LinearLayout(ctx);
            bubble.setOrientation(LinearLayout.VERTICAL);
            bubble.setBackground(round(CREAM, 20, LINE));
            bubble.addView(outer, new LinearLayout.LayoutParams(-1, -2));
            bubble.setOnTouchListener(new View.OnTouchListener() {
                @Override public boolean onTouch(View v, MotionEvent e) {
                    if (e.getAction() == MotionEvent.ACTION_OUTSIDE) closeBubble();
                    return false;
                }
            });

            bubLp = new WindowManager.LayoutParams(w, WindowManager.LayoutParams.WRAP_CONTENT,
                    WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                            | WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH,
                    PixelFormat.TRANSLUCENT);
            bubLp.gravity = Gravity.TOP | Gravity.START;
            bubLp.softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE;
            bubble.setVisibility(View.GONE);
            wm.addView(bubble, bubLp);
            bubbleAdded = true;
            addMsg(false, CatAi.hasKey(ctx)
                    ? "Tanya apa saja, atau ketik: putar <judul lagu>."
                    : "Ketik: putar <judul lagu>. Untuk ngobrol bebas, isi kunci AI di Pengaturan.");
        } catch (Throwable t) {
            bubbleAdded = false;
        }
    }

    /** Fokus dibutuhkan hanya untuk mengetik; selesai mengetik dikembalikan supaya sentuhan ke game normal lagi. */
    private void setTyping(boolean on) {
        if (!bubbleAdded || typing == on) return;
        typing = on;
        if (on) bubLp.flags &= ~WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE;
        else bubLp.flags |= WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE;
        try {
            wm.updateViewLayout(bubble, bubLp);
        } catch (Throwable ignored) {
        }
    }

    private void showIme() {
        try {
            InputMethodManager im = (InputMethodManager) ctx.getSystemService(Context.INPUT_METHOD_SERVICE);
            if (im != null) im.showSoftInput(input, InputMethodManager.SHOW_IMPLICIT);
        } catch (Throwable ignored) {
        }
    }

    private void hideIme() {
        try {
            if (input == null) return;
            InputMethodManager im = (InputMethodManager) ctx.getSystemService(Context.INPUT_METHOD_SERVICE);
            if (im != null) im.hideSoftInputFromWindow(input.getWindowToken(), 0);
        } catch (Throwable ignored) {
        }
    }


    // ---------------------------------------------------------------- teks kucing di atas layar

    private final Runnable ticker = new Runnable() {
        @Override public void run() {
            if (destroyed) return;
            try {
                onSample();
            } catch (Throwable ignored) {
            }
            ui.postDelayed(this, 2500);
        }
    };

    private final Runnable greet = new Runnable() {
        @Override public void run() { speak("Halo! Aku temani main ya.", CatView.TALK); }
    };

    private final java.util.Map<String, Long> stamps = new java.util.HashMap<>();
    private final java.util.Random rnd = new java.util.Random();
    private long lastSpeakAt = 0, nextQuipAt = 0;
    private int lastMin = 0, lastOnline = -1;
    private boolean lastCharging;
    private String lastTitle = "";

    private static final String[] QUIPS = {"Masih semangat nih?", "Aku jaga dari sini, tenang.",
            "Jangan lupa kedip ya.", "Meow. Itu saja.", "Kalau bosan, suruh aku putar lagu.",
            "Kelihatannya kamu jago.", "Sstt, aku tidak tidur kok."};

    private boolean cool(String key, long ms) {
        long now = SystemClock.elapsedRealtime();
        Long t = stamps.get(key);
        if (t != null && now - t < ms) return false;
        stamps.put(key, now);
        return true;
    }

    private boolean canSpeak() {
        return !hidden && !bubbleOpen && !typing && SystemClock.elapsedRealtime() - lastSpeakAt > 8000;
    }

    private void chatter(Info i) {
        if (!canSpeak()) return;
        long now = SystemClock.elapsedRealtime();
        int on = i.online ? 1 : 0;
        if (lastOnline != -1 && on != lastOnline) {
            lastOnline = on;
            if (on == 0) speak("Yah, internetnya putus...", CatView.WORRIED);
            else speak("Internet balik lagi!", CatView.TALK);
            return;
        }
        lastOnline = on;
        if (i.netLvl == 3 && i.online && cool("net", 90000)) {
            speak(rnd.nextBoolean() ? "Jaringanmu mulai jelek nih, hati-hati ya." : "Pingnya naik, gamenya bisa tersendat.", CatView.WORRIED);
            return;
        }
        if (i.wifiLvl == 3 && i.online && cool("wifi", 150000)) {
            speak("Sinyal Wi-Fi lemah. Coba dekat router?", CatView.WORRIED);
            return;
        }
        if (i.fpsVal > 0 && i.fpsVal < 20 && cool("fps", 120000)) {
            speak("FPS-nya turun banyak, lagi berat ya?", CatView.WORRIED);
            return;
        }
        try {
            SysInfo.Batt b = SysInfo.battery(ctx);
            if (b.tempC >= 45 && cool("hot", 240000)) {
                speak("Panas banget! Istirahat dulu yuk.", CatView.WORRIED);
                return;
            }
            if (b.tempC >= 42 && cool("warm", 300000)) {
                speak("HP-nya mulai hangat, kasih napas sebentar?", CatView.WORRIED);
                return;
            }
            if (b.level <= 15 && !b.charging && cool("batt", 400000)) {
                speak("Baterai tinggal " + b.level + "%. Siapkan charger!", CatView.WORRIED);
                return;
            }
            if (b.charging && !lastCharging && cool("chg", 60000)) {
                lastCharging = true;
                speak("Lagi ngecas, aman.", CatView.TALK);
                return;
            }
            lastCharging = b.charging;
        } catch (Throwable ignored) {
        }
        int min = (int) (host.sessionSec() / 60);
        if (min >= 30 && min / 30 > lastMin / 30) {
            lastMin = min;
            speak("Sudah main " + (min >= 60 ? (min / 60) + " jam" + (min % 60 >= 30 ? " 30 menit" : "") : min + " menit") + ". Minum dulu?", CatView.TEASE);
            return;
        }
        lastMin = min;
        try {
            MusicWatcher mw = MusicWatcher.get(ctx);
            String t = mw.title();
            if (mw.playing() && t != null && !t.isEmpty() && !t.equals(lastTitle)) {
                lastTitle = t;
                if (cool("song", 15000)) {
                    speak("Lagu: " + t, CatView.MUSIC);
                    return;
                }
            }
        } catch (Throwable ignored) {
        }
        if (now >= nextQuipAt) {
            nextQuipAt = now + 240000 + rnd.nextInt(180000);
            speak(QUIPS[rnd.nextInt(QUIPS.length)], CatView.TEASE);
        }
    }

    private LinearLayout toastBox;
    private CatView toastCat;
    private TextView toastText;
    private boolean toastAdded;

    private final Runnable hideToast = new Runnable() {
        @Override public void run() {
            if (toastBox == null) return;
            toastBox.animate().alpha(0f).translationY(-dp(8)).setDuration(220).withEndAction(new Runnable() {
                @Override public void run() { if (toastBox != null) toastBox.setVisibility(View.GONE); }
            }).start();
        }
    };

    /** Teks singkat di atas layar. Tidak bisa disentuh, jadi sentuhan tetap masuk ke game. */
    private void speak(String text, String catState) {
        if (destroyed || !catAdded) return;
        try {
            if (!toastAdded) {
                toastBox = new LinearLayout(ctx);
                toastBox.setGravity(Gravity.CENTER_VERTICAL);
                toastBox.setPadding(dp(6), dp(4), dp(14), dp(4));
                toastBox.setBackground(round(CREAM, 22, LINE));
                toastCat = new CatView(ctx);
                toastBox.addView(toastCat, new LinearLayout.LayoutParams(dp(34), dp(34)));
                toastText = label("", 12.5f, TEXT, true);
                toastText.setMaxWidth(Math.min(dp(280), dm.widthPixels - dp(90)));
                toastText.setMaxLines(2);
                LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(-2, -2);
                tp.leftMargin = dp(6);
                toastBox.addView(toastText, tp);
                WindowManager.LayoutParams lp = new WindowManager.LayoutParams(-2, -2,
                        WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                                | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
                        PixelFormat.TRANSLUCENT);
                lp.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
                lp.y = dp(16);
                toastBox.setVisibility(View.GONE);
                wm.addView(toastBox, lp);
                toastAdded = true;
            }
            lastSpeakAt = SystemClock.elapsedRealtime();
            toastText.setText(text);
            toastCat.setState(catState);
            ui.removeCallbacks(hideToast);
            toastBox.animate().cancel();
            toastBox.setVisibility(View.VISIBLE);
            toastBox.setAlpha(0f);
            toastBox.setTranslationY(-dp(8));
            toastBox.animate().alpha(1f).translationY(0).setDuration(240).start();
            ui.postDelayed(hideToast, 4200 + text.length() * 40L);
            setCatState(catState, 4000);
        } catch (Throwable t) {
            toastAdded = false;
        }
    }


    // ---------------------------------------------------------------- lirik sinkron di atas kucing

    private LinearLayout lyricBox;
    private TextView lyric1, lyric2;
    private boolean lyricAdded, lyricShown, lyricFetching;
    private WindowManager.LayoutParams lyricLp;
    private Lyrics lyrics;
    private String lyricKey = "", lyricWanted = "";
    private int lyricPage = -2, lyricX = -1, lyricY = -1, lyricG = -1;
    private long lyricFailAt = 0;

    private boolean lyricsOn() { return Prefs.flag(ctx, "lyrics"); }

    private final Runnable lyricTick = new Runnable() {
        @Override public void run() {
            if (destroyed) return;
            try {
                lyricStep();
            } catch (Throwable ignored) {
            }
            ui.postDelayed(this, 250);
        }
    };

    private void lyricStep() {
        MusicWatcher mw = MusicWatcher.get(ctx);
        if (!catAdded || hidden || bubbleOpen || !lyricsOn() || !mw.playing()) {
            showLyric(false);
            return;
        }
        final String title = mw.title(), artist = mw.artist();
        String key = title + "|" + artist;
        if (!key.equals(lyricKey)) {
            lyricKey = key;
            lyrics = null;
            lyricPage = -2;
            lyricFailAt = 0;
        }
        if (!lyricAdded) {
            try {
                buildLyric();
            } catch (Throwable t) {
                lyricAdded = false;
                return;
            }
        }
        if (lyrics == null) {
            long nowT = SystemClock.elapsedRealtime();
            if (lyricFailAt > 0 && nowT - lyricFailAt < 3500) {
                lyric1.setText("Lirik tidak ditemukan");
                lyric1.setTextColor(MUTED);
                lyric1.setTypeface(Typeface.DEFAULT);
                lyric2.setText("");
                lyric2.setVisibility(View.GONE);
                lyric1.setTag(-99);
                showLyric(true);
                placeLyric();
            } else {
                showLyric(false);
            }
            if (!lyricFetching && SystemClock.elapsedRealtime() - lyricFailAt > 30000 && title != null && !title.isEmpty()) {
                lyricFetching = true;
                final String want = key;
                final long dur = mw.duration();
                io2.execute(new Runnable() {
                    @Override public void run() {
                        final Lyrics l = Lyrics.fetch(title, artist, dur);
                        ui.post(new Runnable() {
                            @Override public void run() {
                                lyricFetching = false;
                                if (destroyed || !want.equals(lyricKey)) return;
                                if (l == null) lyricFailAt = SystemClock.elapsedRealtime();
                                else lyrics = l;
                            }
                        });
                    }
                });
            }
            return;
        }
        long pos = mw.position();
        if (pos < 0) {
            showLyric(false);
            return;
        }
        int idx = lyrics.indexAt(pos + 250);
        int page = Math.max(0, idx) / 2;
        int a = page * 2, b = a + 1;
        if (page != lyricPage || lyric1.getTag() == null || ((Integer) lyric1.getTag()) != idx) {
            lyricPage = page;
            lyric1.setText(a < lyrics.lines.length ? lyrics.lines[a] : "");
            lyric2.setText(b < lyrics.lines.length ? lyrics.lines[b] : "");
            lyric1.setTag(idx);
        }
        boolean first = idx == a;
        boolean second = idx == b;
        lyric1.setTextColor(first ? TEXT : MUTED);
        lyric1.setTypeface(first ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
        lyric2.setTextColor(second ? TEXT : MUTED);
        lyric2.setTypeface(second ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
        lyric2.setVisibility(lyric2.getText().length() == 0 ? View.GONE : View.VISIBLE);
        showLyric(true);
        placeLyric();
    }

    private void buildLyric() {
        lyricBox = new LinearLayout(ctx);
        lyricBox.setOrientation(LinearLayout.VERTICAL);
        lyricBox.setBackground(round(CREAM, 16, LINE));
        lyricBox.setPadding(dp(12), dp(7), dp(12), dp(7));
        lyric1 = label("", 12.5f, TEXT, true);
        lyric2 = label("", 12.5f, MUTED, false);
        lyric1.setGravity(Gravity.CENTER);
        lyric2.setGravity(Gravity.CENTER);
        lyric1.setMaxLines(2);
        lyric2.setMaxLines(2);
        lyricBox.addView(lyric1, new LinearLayout.LayoutParams(-1, -2));
        lyricBox.addView(lyric2, new LinearLayout.LayoutParams(-1, -2));
        int w = Math.min(dp(280), dm.widthPixels - dp(24));
        lyricLp = new WindowManager.LayoutParams(w, -2,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
                PixelFormat.TRANSLUCENT);
        lyricBox.setVisibility(View.GONE);
        wm.addView(lyricBox, lyricLp);
        lyricAdded = true;
    }

    /** Di atas kucing (atau di bawahnya bila kucing dekat tepi atas). Tidak bisa disentuh. */
    private void placeLyric() {
        if (!lyricAdded) return;
        boolean above = catLp.y > dp(90);
        int g = (above ? Gravity.BOTTOM : Gravity.TOP) | Gravity.START;
        int x = Math.max(dp(4), Math.min(dm.widthPixels - lyricLp.width - dp(4), catLp.x + dp(38) - lyricLp.width / 2));
        int y = above ? dm.heightPixels - catLp.y + dp(4) : catLp.y + dp(76) + dp(4);
        if (g == lyricG && x == lyricX && y == lyricY) return;
        lyricG = g;
        lyricX = x;
        lyricY = y;
        lyricLp.gravity = g;
        lyricLp.x = x;
        lyricLp.y = y;
        try {
            wm.updateViewLayout(lyricBox, lyricLp);
        } catch (Throwable ignored) {
        }
    }

    private void showLyric(boolean on) {
        if (on && !lyricAdded) {
            try {
                buildLyric();
            } catch (Throwable t) {
                lyricAdded = false;
                return;
            }
        }
        if (!lyricAdded || on == lyricShown) return;
        lyricShown = on;
        lyricBox.setVisibility(on ? View.VISIBLE : View.GONE);
    }

    private final ExecutorService io2 = Executors.newSingleThreadExecutor();

    // ---------------------------------------------------------------- data gelembung

    private void refreshNow() {
        final String pkg = host.gamePkg();
        io.execute(new Runnable() {
            @Override public void run() {
                if (destroyed) return;
                final Info i = quick();
                String st = "belum terukur";
                int lvl = 0;
                if (RecordService.active) {
                    st = "tidak diukur saat merekam";
                } else {
                    FpsMeter.Detail d = FpsMeter.detail(pkg);
                    if (d.fps > 0) {
                        i.fpsVal = d.fps;
                        i.fps = d.fps + " FPS";
                        if (d.jank == 0) { st = "mulus"; lvl = 1; }
                        else if (d.jank <= 2) { st = "sedikit tersendat (" + d.jank + "x)"; lvl = 2; }
                        else {
                            st = String.format(Locale.US, "patah-patah (%dx, terburuk %.0f ms)", d.jank, d.worstMs);
                            lvl = 3;
                        }
                    } else if (d.fps == FpsMeter.ERR_SHIZUKU) {
                        st = "butuh Shizuku aktif";
                    } else if (d.fps == FpsMeter.ERR_NOGAME) {
                        st = "game belum dikenali";
                    } else {
                        st = "data frame belum ada";
                    }
                }
                i.stutter = st;
                i.stLvl = lvl;
                info = i;
                ui.post(new Runnable() {
                    @Override public void run() { applyInfo(i); }
                });
            }
        });
    }

    private int color(int lvl) { return lvl == 1 ? GOOD : lvl == 2 ? WARN : lvl == 3 ? BAD : TEXT; }

    private void applyInfo(Info i) {
        if (destroyed || !bubbleAdded) return;
        infoVal[0].setText(i.wifi);
        infoVal[0].setTextColor(color(i.wifiLvl));
        infoVal[1].setText(i.internet);
        infoVal[1].setTextColor(color(i.netLvl));
        infoVal[2].setText(i.fps);
        infoVal[2].setTextColor(i.fpsVal <= 0 ? MUTED : i.fpsVal >= 50 ? GOOD : i.fpsVal >= 30 ? WARN : BAD);
        infoVal[3].setText(i.stutter);
        infoVal[3].setTextColor(i.stLvl == 0 ? MUTED : color(i.stLvl));
        infoVal[4].setText(i.play);
        String s;
        if (i.wifiLvl == 3 || i.netLvl == 3) s = "Jaringanmu lagi jelek nih.";
        else if (i.stLvl == 3) s = "Gamenya patah-patah, hmm.";
        else if (i.wifiLvl == 0 && i.netLvl == 0 && i.stLvl == 0) s = "Lagi kuukur dulu ya.";
        else s = "Aman, lanjut main!";
        say.setText(s);
    }

    private String deviceData() {
        Info i = info;
        StringBuilder sb = new StringBuilder();
        sb.append("- Wi-Fi: ").append(i.wifi).append('\n');
        sb.append("- Internet: ").append(i.internet).append('\n');
        sb.append("- FPS game: ").append(i.fpsVal > 0 ? i.fpsVal + " FPS" : "tidak tersedia").append('\n');
        sb.append("- Kehalusan (patah-patah): ").append(i.stutter).append('\n');
        sb.append("- Lama main: ").append(i.play).append('\n');
        try {
            SysInfo.Batt b = SysInfo.battery(ctx);
            sb.append("- Baterai: ").append(b.level).append("%").append(b.charging ? " (mengisi)" : "")
                    .append(", suhu ").append(String.format(Locale.US, "%.1f", b.tempC)).append(" C\n");
            SysInfo.Ram r = SysInfo.ram(ctx);
            sb.append("- RAM terpakai: ").append(r.usedPct).append("%\n");
        } catch (Throwable ignored) {
        }
        MusicWatcher mw = MusicWatcher.get(ctx);
        sb.append("- Musik: ").append(mw.playing() && !mw.title().isEmpty() ? "memutar " + mw.title() : "tidak ada yang diputar");
        return sb.toString();
    }

    // ---------------------------------------------------------------- obrolan

    private void addMsg(boolean user, String text) {
        TextView t = label(text, 12, TEXT, false);
        t.setBackground(round(user ? BLUSH : SAND, 12, user ? ACCENT : 0));
        t.setPadding(dp(10), dp(6), dp(10), dp(6));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.topMargin = dp(4);
        lp.gravity = user ? Gravity.END : Gravity.START;
        lp.leftMargin = user ? dp(36) : 0;
        lp.rightMargin = user ? 0 : dp(36);
        chatBox.addView(t, lp);
        if (chatBox.getChildCount() > 30) chatBox.removeViewAt(0);
        chatScroll.post(new Runnable() {
            @Override public void run() { chatScroll.fullScroll(View.FOCUS_DOWN); }
        });
    }

    private void send() {
        String q = input.getText().toString().trim();
        input.setText("");
        if (q.isEmpty()) return;
        setTyping(false);
        hideIme();
        submit(q);
    }

    private void submit(final String q) {
        addMsg(true, q);
        String cmd = musicCommand(q);
        if (cmd != null) {
            addMsg(false, cmd);
            setCatState(CatView.MUSIC, 2500);
            return;
        }
        final Info cur = info;
        if (CatAi.hasKey(ctx)) {
            if (busy) {
                addMsg(false, "Sebentar ya, aku masih mikir.");
                return;
            }
            busy = true;
            setCatState(CatView.TALK, 15000);
            final List<CatAi.Turn> hist = new ArrayList<>(history);
            final String data = deviceData();
            aiPool.execute(new Runnable() {
                @Override public void run() {
                    final CatAi.Result r = CatAi.chat(ctx, data, hist, q);
                    ui.post(new Runnable() {
                        @Override public void run() {
                            busy = false;
                            if (destroyed) return;
                            if (r.text != null) {
                                history.add(new CatAi.Turn(true, q));
                                history.add(new CatAi.Turn(false, r.text));
                                addMsg(false, r.text);
                                setCatState(CatView.TALK, 2500);
                            } else {
                                addMsg(false, r.error);
                                setCatState(CatView.WORRIED, 2500);
                            }
                        }
                    });
                }
            });
        } else {
            addMsg(false, localAnswer(q.toLowerCase(Locale.ROOT), cur));
            setCatState(CatView.TALK, 2500);
        }
    }

    private String localAnswer(String q, Info i) {
        if (q.contains("wifi") || q.contains("wi-fi") || q.contains("sinyal")) return "Wi-Fi: " + i.wifi + ".";
        if (q.contains("internet") || q.contains("ping") || q.contains("jaringan") || q.contains("koneksi")) return "Internet: " + i.internet + ".";
        if (q.contains("patah") || q.contains("lag") || q.contains("halus") || q.contains("lancar")) return "Kehalusan: " + i.stutter + ".";
        if (q.contains("fps")) return "FPS: " + i.fps + ".";
        if (q.contains("lama") || q.contains("durasi")) return "Kamu sudah main " + i.play + ".";
        if (q.contains("baterai") || q.contains("suhu") || q.contains("panas") || q.contains("ram") || q.contains("cek")) {
            try {
                SysInfo.Batt b = SysInfo.battery(ctx);
                SysInfo.Ram r = SysInfo.ram(ctx);
                return String.format(Locale.US, "Baterai %d%%%s, suhu %.1f°C, RAM terpakai %d%%. Main %s. Wi-Fi: %s. Internet: %s.",
                        b.level, b.charging ? " (mengisi)" : "", b.tempC, r.usedPct, i.play, i.wifi, i.internet);
            } catch (Throwable ignored) {
            }
        }
        return "Aku bisa jawab soal Wi-Fi, internet, FPS, patah-patah, lama main, dan baterai. Untuk ngobrol bebas, isi kunci AI gratis di Pengaturan.";
    }

    // ---------------------------------------------------------------- perintah musik

    /** Mengembalikan balasan bila q adalah perintah musik, null bila bukan. */
    private String musicCommand(String raw) {
        String q = raw.toLowerCase(Locale.ROOT).trim();
        MusicWatcher mw = MusicWatcher.get(ctx);
        for (String p : new String[]{"putar ", "putarkan ", "play ", "mainkan ", "setel ", "setelkan "}) {
            if (q.startsWith(p)) {
                String rest = raw.trim().substring(p.length()).trim();
                String low = rest.toLowerCase(Locale.ROOT);
                if (low.startsWith("lagu ")) rest = rest.substring(5).trim();
                low = rest.toLowerCase(Locale.ROOT);
                for (String suf : new String[]{" di spotify", " dari spotify", " lewat spotify"}) {
                    if (low.endsWith(suf)) rest = rest.substring(0, rest.length() - suf.length()).trim();
                }
                low = rest.toLowerCase(Locale.ROOT);
                if (low.startsWith("playlist ")) {
                    String pn = rest.substring(9).trim();
                    if (pn.toLowerCase(Locale.ROOT).startsWith("saya ")) pn = pn.substring(5).trim();
                    return pn.isEmpty() ? "Sebut nama playlist-nya. Contoh: putar playlist santai." : playPlaylistCmd(pn);
                }
                if (rest.isEmpty() || low.equals("musik") || low.equals("lagu") || low.equals("spotify")) {
                    return mw.play() ? "Oke, dilanjutkan." : "Belum ada musik yang bisa dilanjutkan. Ketik: putar <judul lagu>.";
                }
                return playSong(rest);
            }
        }
        if (q.equals("lanjut") || q.equals("lanjutkan") || q.equals("resume")) {
            return mw.play() ? "Oke, dilanjutkan." : "Belum ada musik yang bisa dilanjutkan.";
        }
        if (q.equals("jeda") || q.equals("pause") || q.equals("stop") || q.equals("berhenti") || q.equals("matikan musik")) {
            return mw.pause() ? "Musik dijeda." : "Tidak ada musik yang sedang diputar.";
        }
        if (q.equals("ganti lagu") || q.equals("next") || q.equals("skip") || q.equals("lanjut lagu")
                || q.equals("lagu berikutnya") || q.equals("selanjutnya")) {
            mw.next();
            return "Ganti ke lagu berikutnya.";
        }
        if (q.equals("sebelumnya") || q.equals("prev") || q.equals("lagu sebelumnya")) {
            mw.prev();
            return "Kembali ke lagu sebelumnya.";
        }
        if (q.equals("screenshot") || q.equals("ss") || q.equals("tangkap layar") || q.equals("foto layar")
                || q.equals("screenshot layar")) {
            closeBubble();
            ui.postDelayed(new Runnable() {
                @Override public void run() { if (!destroyed) host.screenshot(); }
            }, 350);
            return "Mengambil screenshot...";
        }
        if (q.equals("rekam") || q.equals("rekam layar") || q.equals("mulai rekam")) {
            if (host.recording()) return "Sedang merekam. Ketik: stop rekam.";
            closeBubble();
            ui.postDelayed(new Runnable() {
                @Override public void run() { if (!destroyed) host.toggleRecord(); }
            }, 350);
            return "Mulai merekam. Kucing bersembunyi selama merekam. Berhenti lewat notifikasi rekaman.";
        }
        if (q.equals("stop rekam") || q.equals("berhenti rekam") || q.equals("selesai rekam")) {
            if (!host.recording()) return "Tidak sedang merekam.";
            host.toggleRecord();
            return "Rekaman dihentikan.";
        }
        if (q.startsWith("playlist ") || q.startsWith("putar playlist ") || q.startsWith("putarkan playlist ")
                || q.startsWith("play playlist ") || q.startsWith("mainkan playlist ")) {
            String rest = raw.trim();
            int at = rest.toLowerCase(Locale.ROOT).indexOf("playlist ") + 9;
            rest = rest.substring(at).trim();
            if (rest.toLowerCase(Locale.ROOT).startsWith("saya ")) rest = rest.substring(5).trim();
            if (rest.isEmpty()) return "Sebut nama playlist-nya. Contoh: playlist santai.";
            return playPlaylistCmd(rest);
        }
        if (q.equals("lirik") || q.equals("lirik on") || q.equals("lirik off") || q.equals("matikan lirik") || q.equals("nyalakan lirik")) {
            boolean on = q.equals("lirik off") || q.equals("matikan lirik") ? false
                    : q.equals("lirik on") || q.equals("nyalakan lirik") ? true : !lyricsOn();
            Prefs.get(ctx).edit().putBoolean("lyrics", on).apply();
            return on ? "Lirik menyala. Tampil di atas kucing saat lagu berbunyi." : "Lirik dimatikan.";
        }
        if (q.equals("buka spotify")) {
            if (!installed(SPOTIFY)) return "Spotify belum terpasang di HP ini.";
            Intent li = ctx.getPackageManager().getLaunchIntentForPackage(SPOTIFY);
            if (li == null) return "Spotify tidak bisa dibuka.";
            closeBubble();
            host.openMusicIntent(SPOTIFY, li);
            return "Membuka Spotify.";
        }
        return null;
    }

    private boolean installed(String pkg) {
        try {
            ctx.getPackageManager().getPackageInfo(pkg, 0);
            return true;
        } catch (PackageManager.NameNotFoundException e) {
            return false;
        }
    }

    private static final class PL {
        String name, uri;
    }

    /** Playlist yang disimpan pengguna di Pengaturan: satu per baris "nama=link". */
    private List<PL> savedPlaylists() {
        List<PL> out = new ArrayList<>();
        String raw = Prefs.get(ctx).getString("playlists", "");
        for (String ln : raw.split("\n")) {
            int eq = ln.indexOf('=');
            if (eq <= 0) continue;
            String name = ln.substring(0, eq).trim(), link = ln.substring(eq + 1).trim();
            java.util.regex.Matcher m = java.util.regex.Pattern.compile("(?:playlist[/:])([A-Za-z0-9]+)").matcher(link);
            if (name.isEmpty() || !m.find()) continue;
            PL p = new PL();
            p.name = name;
            p.uri = "spotify:playlist:" + m.group(1);
            out.add(p);
        }
        return out;
    }

    private PL findSaved(String q) {
        String low = q.toLowerCase(Locale.ROOT).trim();
        for (PL p : savedPlaylists()) {
            String n = p.name.toLowerCase(Locale.ROOT);
            if (n.equals(low)) return p;
        }
        for (PL p : savedPlaylists()) {
            String n = p.name.toLowerCase(Locale.ROOT);
            if (n.contains(low) || low.contains(n)) return p;
        }
        return null;
    }

    private static boolean isLiked(String q) {
        String l = q.toLowerCase(Locale.ROOT).trim();
        return l.equals("liked songs") || l.equals("lagu disukai") || l.equals("lagu yang disukai")
                || l.equals("lagu favorit") || l.equals("favorit") || l.equals("favorit saya")
                || l.equals("lagu yang saya sukai") || l.equals("lagu kesukaan") || l.equals("lagu suka");
    }

    private static final String LIKED_URI = "spotify:collection:tracks";

    private String playSong(String query) {
        if (isLiked(query)) return startMusic(true, "Liked Songs", LIKED_URI);
        PL saved = findSaved(query);
        if (saved != null) return startMusic(true, saved.name, saved.uri);
        return startMusic(false, query, null);
    }

    private String playPlaylistCmd(String name) {
        if (isLiked(name)) return startMusic(true, "Liked Songs", LIKED_URI);
        PL saved = findSaved(name);
        if (saved != null) return startMusic(true, saved.name, saved.uri);
        return startMusic(true, name, null);
    }

    private int musicGen = 0;

    /**
     * Putar tanpa membuka Spotify: bangunkan sesinya di latar (bila belum ada), kirim perintah putar ke sesinya,
     * lalu periksa apakah benar berbunyi. Kalau tetap diam, barulah Spotify dibuka sebentar (lalu game dikembalikan).
     */
    private String startMusic(final boolean playlist, final String query, final String uri) {
        if (!installed(SPOTIFY)) return "Spotify belum terpasang di HP ini.";
        final MusicWatcher mw = MusicWatcher.get(ctx);
        mw.recheck();
        if (!mw.attached()) {
            return "Aku belum boleh mengendalikan musik. Beri GameBoost akses notifikasi dulu di pengaturan Android.";
        }
        final int gen = ++musicGen;
        final boolean wasPlaying = mw.playingNow(SPOTIFY);
        final String prevTitle = mw.title();
        final long t0 = SystemClock.elapsedRealtime();
        final boolean hadSession = mw.hasSessionOf(SPOTIFY);
        if (!hadSession) mw.wake(SPOTIFY);
        ui.post(new Runnable() {
            boolean sent = false;
            long sentAt = 0;
            @Override public void run() {
                if (destroyed || gen != musicGen) return;
                long now = SystemClock.elapsedRealtime();
                if (!sent) {
                    if (mw.hasSessionOf(SPOTIFY)) {
                        boolean ok = playlist ? mw.playPlaylist(SPOTIFY, query, uri) : mw.playSearch(SPOTIFY, query);
                        if (ok) {
                            sent = true;
                            sentAt = now;
                        } else {
                            fallbackMusic(playlist, query, uri);
                            return;
                        }
                    } else if (now - t0 > 5000) {
                        fallbackMusic(playlist, query, uri);
                        return;
                    }
                    ui.postDelayed(this, 400);
                    return;
                }
                boolean playingNow = mw.playingNow(SPOTIFY);
                String title = mw.title();
                if (playingNow && (!wasPlaying || (title != null && !title.equals(prevTitle)))) {
                    notifyUser("Memutar: " + (title == null || title.isEmpty() ? query : title), CatView.MUSIC);
                    return;
                }
                if (now - sentAt > 6500) {
                    fallbackMusic(playlist, query, uri);
                    return;
                }
                ui.postDelayed(this, 700);
            }
        });
        return (playlist ? "Mencari playlist \"" : "Mencari \"") + query + "\" di Spotify tanpa membuka aplikasinya...";
    }

    private void fallbackMusic(boolean playlist, String query, String uri) {
        Intent it;
        if (uri != null && !uri.isEmpty()) {
            it = new Intent(Intent.ACTION_VIEW, android.net.Uri.parse(uri)).setPackage(SPOTIFY)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        } else {
            it = MusicWatcher.searchIntent(SPOTIFY, query);
            if (playlist) it.putExtra(android.provider.MediaStore.EXTRA_MEDIA_FOCUS,
                    android.provider.MediaStore.Audio.Playlists.ENTRY_CONTENT_TYPE)
                    .putExtra(android.provider.MediaStore.EXTRA_MEDIA_PLAYLIST, query);
        }
        notifyUser("Spotify tidak menurut dari latar. Membuka sebentar lalu kembali ke game.", CatView.WORRIED);
        closeBubble();
        host.openMusicIntent(SPOTIFY, it);
    }

    /** Kabar ke pengguna: masuk obrolan, dan tampil di atas layar bila gelembung sedang tertutup. */
    void notifyUser(String msg, String catState) {
        if (destroyed) return;
        if (bubbleAdded) addMsg(false, msg);
        if (!bubbleOpen && !hidden) {
            lastSpeakAt = 0;
            speak(msg, catState);
        }
    }

    /** Sembunyikan kucing dan teksnya (saat screenshot dan merekam supaya tidak ikut terfoto). */
    void setHidden(boolean hide) {
        if (destroyed || !catAdded) return;
        hidden = hide;
        if (hide) closeBubble();
        catRoot.setVisibility(hide ? View.INVISIBLE : View.VISIBLE);
        if (hide && toastBox != null) toastBox.setVisibility(View.GONE);
    }

    private boolean hidden;

    // ---------------------------------------------------------------- tutup

    void destroy() {
        destroyed = true;
        ui.removeCallbacksAndMessages(null);
        io.shutdownNow();
        io2.shutdownNow();
        aiPool.shutdownNow();
        hideIme();
        try {
            if (bubbleAdded) wm.removeView(bubble);
        } catch (Throwable ignored) {
        }
        try {
            if (catAdded) wm.removeView(catRoot);
        } catch (Throwable ignored) {
        }
        try {
            if (toastAdded) wm.removeView(toastBox);
        } catch (Throwable ignored) {
        }
        toastAdded = false;
        try {
            if (lyricAdded) wm.removeView(lyricBox);
        } catch (Throwable ignored) {
        }
        lyricAdded = false;
        bubbleAdded = catAdded = false;
    }
}
