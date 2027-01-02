package com.gameboost.app;

import android.content.ComponentName;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.content.Intent;
import android.content.pm.ResolveInfo;
import android.media.MediaMetadata;
import android.media.browse.MediaBrowser;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.KeyEvent;

import java.io.InputStream;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Membaca lagu yang sedang diputar aplikasi musik mana pun lewat sesi media Android:
 * judul, artis, sampul, posisi, dan tombol kontrol. Butuh "Akses notifikasi" untuk GameBoost
 * (izin yang sama dengan pembersih notifikasi). Tidak ada polling: semua lewat callback sistem.
 * Semua pemanggilan di thread utama.
 */
final class MusicWatcher {

    interface Listener {
        void onMusicChanged();
    }

    private static final int COVER_MAX = 256;
    private static final String K_SEEN = "music_seen";
    private static final int SEEN_MAX = 6;

    private static MusicWatcher inst;

    static synchronized MusicWatcher get(Context c) {
        if (inst == null) inst = new MusicWatcher(c.getApplicationContext());
        return inst;
    }

    private final Context ctx;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private MediaSessionManager msm;
    private ComponentName cn;
    private Listener listener;
    private boolean attached = false;

    private MediaController controller;
    private String title = "", artist = "", pkg = "";
    private Bitmap cover;
    private long duration = 0;
    private PlaybackState state;
    private int[] palette;           // dua warna dari sampul, atau null
    private int loadGen = 0;
    private List<MediaController> sessionList;   // sesi aktif terakhir
    private String preferPkg;                    // aplikasi yang baru dipilih pengguna

    private MusicWatcher(Context c) {
        ctx = c;
    }

    // ---------------------------------------------------------------- hidup-mati

    private final MediaSessionManager.OnActiveSessionsChangedListener sessions =
            new MediaSessionManager.OnActiveSessionsChangedListener() {
                @Override public void onActiveSessionsChanged(List<MediaController> list) {
                    pick(list);
                }
            };

    private final MediaController.Callback callback = new MediaController.Callback() {
        @Override public void onMetadataChanged(MediaMetadata m) {
            reload();
        }

        @Override public void onPlaybackStateChanged(PlaybackState s) {
            state = s;
            noteSeen();
            fire();
        }

        @Override public void onSessionDestroyed() {
            detach();
            tryAttach();
        }
    };

    void start(Listener l) {
        listener = l;
        tryAttach();
    }

    void stop(Listener l) {
        if (listener != l) return;
        listener = null;
        if (attached && msm != null) {
            try {
                msm.removeOnActiveSessionsChangedListener(sessions);
            } catch (Exception ignored) {
            }
        }
        attached = false;
        detach();
    }

    /** Coba pasang lagi bila izin baru diberikan setelah layanan berjalan. */
    void recheck() {
        if (listener != null && !attached) tryAttach();
    }

    private void tryAttach() {
        if (listener == null) return;
        try {
            if (msm == null) {
                msm = (MediaSessionManager) ctx.getSystemService(Context.MEDIA_SESSION_SERVICE);
                cn = new ComponentName(ctx, GameNotifService.class);
            }
            if (msm == null) return;
            List<MediaController> now = msm.getActiveSessions(cn);   // melempar SecurityException bila izin belum ada
            if (!attached) {
                msm.addOnActiveSessionsChangedListener(sessions, cn, handler);
                attached = true;
            }
            pick(now);
        } catch (SecurityException e) {
            attached = false;
        } catch (Exception ignored) {
        }
    }

    private void detach() {
        if (controller != null) {
            try {
                controller.unregisterCallback(callback);
            } catch (Exception ignored) {
            }
        }
        controller = null;
        state = null;
        title = "";
        artist = "";
        pkg = "";
        cover = null;
        palette = null;
        duration = 0;
        loadGen++;
        fire();
    }

    // ---------------------------------------------------------------- pilih sesi

    private void pick(List<MediaController> list) {
        pick(list, false);
    }

    /** light = hanya periksa ulang status putar (tanpa memuat ulang metadata dan sampul). */
    private void pick(List<MediaController> list, boolean light) {
        sessionList = list;
        MediaController best = null;
        if (list != null) {
            if (preferPkg != null) {                       // aplikasi yang baru dipilih, bila sudah berbunyi
                for (MediaController c : list) {
                    PlaybackState ps = c.getPlaybackState();
                    if (preferPkg.equals(c.getPackageName()) && ps != null
                            && ps.getState() == PlaybackState.STATE_PLAYING) {
                        best = c;
                        break;
                    }
                }
            }
            if (best == null) {
                for (MediaController c : list) {
                    PlaybackState ps = c.getPlaybackState();
                    if (ps != null && ps.getState() == PlaybackState.STATE_PLAYING) {
                        best = c;
                        break;
                    }
                }
            }
            if (best == null && preferPkg != null) {
                for (MediaController c : list) {
                    if (preferPkg.equals(c.getPackageName())) {
                        best = c;
                        break;
                    }
                }
            }
            if (best == null && controller != null) {
                for (MediaController c : list) {
                    if (c.getSessionToken().equals(controller.getSessionToken())) {
                        best = c;
                        break;
                    }
                }
            }
            if (best == null) {
                for (MediaController c : list) {
                    if (c.getMetadata() != null) {
                        best = c;
                        break;
                    }
                }
            }
        }
        if (best == null) {
            if (controller != null) detach();
            return;
        }
        if (controller != null && controller.getSessionToken().equals(best.getSessionToken())) {
            if (light) {
                state = controller.getPlaybackState();
                noteSeen();
                fire();
            } else {
                reload();
            }
            return;
        }
        if (controller != null) {
            try {
                controller.unregisterCallback(callback);
            } catch (Exception ignored) {
            }
        }
        controller = best;
        try {
            controller.registerCallback(callback, handler);
        } catch (Exception ignored) {
        }
        reload();
    }

    private static String first(MediaMetadata m, String... keys) {
        for (String k : keys) {
            CharSequence s = m.getText(k);
            if (s != null && s.toString().trim().length() > 0) return s.toString().trim();
        }
        return "";
    }

    private void reload() {
        if (controller == null) return;
        MediaMetadata m = controller.getMetadata();
        state = controller.getPlaybackState();
        pkg = controller.getPackageName() == null ? "" : controller.getPackageName();
        if (m == null) {
            title = "";
            artist = "";
            cover = null;
            palette = null;
            duration = 0;
            fire();
            return;
        }
        title = first(m, MediaMetadata.METADATA_KEY_DISPLAY_TITLE, MediaMetadata.METADATA_KEY_TITLE);
        artist = first(m, MediaMetadata.METADATA_KEY_ARTIST, MediaMetadata.METADATA_KEY_ALBUM_ARTIST,
                MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE);
        duration = m.getLong(MediaMetadata.METADATA_KEY_DURATION);
        Bitmap b = m.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART);
        if (b == null) b = m.getBitmap(MediaMetadata.METADATA_KEY_ART);
        if (b == null) b = m.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON);
        loadGen++;
        if (b != null) {
            setCover(b);
        } else {
            cover = null;
            palette = null;
            String u = first(m, MediaMetadata.METADATA_KEY_ALBUM_ART_URI, MediaMetadata.METADATA_KEY_ART_URI,
                    MediaMetadata.METADATA_KEY_DISPLAY_ICON_URI);
            if (u.length() > 0) loadUri(Uri.parse(u), loadGen);
        }
        noteSeen();
        saveLast();
        fire();
    }

    /** Ingat lagu ini sebagai "terakhir diputar" aplikasinya. */
    private void saveLast() {
        if (pkg.isEmpty() || title.isEmpty() || !has() || pkg.equals(ctx.getPackageName())) return;
        MusicLast.save(ctx, pkg, title, artist, duration, cover);
    }

    private void setCover(Bitmap b) {
        try {
            int w = b.getWidth(), h = b.getHeight();
            if (w <= 0 || h <= 0) return;
            int side = Math.min(w, h);
            // potong persegi di tengah, lalu kecilkan
            Bitmap sq = Bitmap.createBitmap(b, (w - side) / 2, (h - side) / 2, side, side);
            int target = Math.min(COVER_MAX, side);
            cover = target == side ? sq : Bitmap.createScaledBitmap(sq, target, target, true);
            palette = paletteOf(cover);
        } catch (Exception e) {
            cover = null;
            palette = null;
        }
    }

    /** Sampul yang hanya punya alamat (content/file): dibaca di thread lain, hasilnya dicek ulang. */
    private void loadUri(final Uri uri, final int gen) {
        String sc = uri.getScheme();
        if (sc == null || !(sc.equals("content") || sc.equals("file") || sc.equals("android.resource"))) return;
        new Thread(new Runnable() {
            @Override public void run() {
                Bitmap out = null;
                try {
                    BitmapFactory.Options o = new BitmapFactory.Options();
                    o.inJustDecodeBounds = true;
                    InputStream in = ctx.getContentResolver().openInputStream(uri);
                    if (in == null) return;
                    try {
                        BitmapFactory.decodeStream(in, null, o);
                    } finally {
                        in.close();
                    }
                    int s = 1;
                    while (Math.max(o.outWidth, o.outHeight) / (s * 2) >= COVER_MAX) s *= 2;
                    BitmapFactory.Options o2 = new BitmapFactory.Options();
                    o2.inSampleSize = s;
                    in = ctx.getContentResolver().openInputStream(uri);
                    if (in == null) return;
                    try {
                        out = BitmapFactory.decodeStream(in, null, o2);
                    } finally {
                        in.close();
                    }
                } catch (Throwable ignored) {
                }
                final Bitmap res = out;
                if (res == null) return;
                handler.post(new Runnable() {
                    @Override public void run() {
                        if (gen != loadGen || controller == null) return;
                        setCover(res);
                        saveLast();
                        fire();
                    }
                });
            }
        }).start();
    }

    private void fire() {
        Listener l = listener;
        if (l != null) l.onMusicChanged();
    }

    // ---------------------------------------------------------------- warna dari sampul

    /** Dua warna cerah dari sampul, atau null bila sampul nyaris abu-abu atau gelap. */
    static int[] paletteOf(Bitmap src) {
        Bitmap s = Bitmap.createScaledBitmap(src, 24, 24, true);
        int[] px = new int[24 * 24];
        s.getPixels(px, 0, 24, 0, 0, 24, 24);
        double[] w = new double[12], r = new double[12], g = new double[12], bl = new double[12];
        float[] hsv = new float[3];
        double total = 0;
        for (int p : px) {
            Color.colorToHSV(p, hsv);
            if (hsv[2] < 0.18f) continue;                               // hampir hitam
            double wt = hsv[1] * hsv[1] * (0.35 + hsv[2]) + 0.002;
            int bin = ((int) (hsv[0] / 30f)) % 12;
            w[bin] += wt;
            r[bin] += Color.red(p) * wt;
            g[bin] += Color.green(p) * wt;
            bl[bin] += Color.blue(p) * wt;
            total += hsv[1];
        }
        if (total < 24 * 24 * 0.04) return null;                        // sampul abu-abu
        int b1 = 0;
        for (int i = 1; i < 12; i++) if (w[i] > w[b1]) b1 = i;
        if (w[b1] <= 0) return null;
        int b2 = -1;
        for (int i = 0; i < 12; i++) {
            int d = Math.min(Math.abs(i - b1), 12 - Math.abs(i - b1));
            if (d >= 2 && w[i] >= 0.35 * w[b1] && (b2 < 0 || w[i] > w[b2])) b2 = i;
        }
        int c1 = vivid(avg(r[b1], g[b1], bl[b1], w[b1]), 0f);
        int c2 = b2 >= 0 ? vivid(avg(r[b2], g[b2], bl[b2], w[b2]), 0f) : vivid(avg(r[b1], g[b1], bl[b1], w[b1]), 28f);
        return new int[]{c1, c2};
    }

    private static int avg(double r, double g, double b, double w) {
        return Color.rgb((int) (r / w), (int) (g / w), (int) (b / w));
    }

    /** Naikkan kejenuhan dan kecerahan supaya terlihat jelas di latar gelap; hue boleh digeser. */
    private static int vivid(int c, float hueShift) {
        float[] hsv = new float[3];
        Color.colorToHSV(c, hsv);
        hsv[0] = (hsv[0] + hueShift) % 360f;
        hsv[1] = Math.max(hsv[1], 0.55f);
        hsv[2] = Math.max(0.78f, Math.min(1f, hsv[2] + 0.1f));
        return Color.HSVToColor(hsv);
    }

    // ---------------------------------------------------------------- pembacaan

    boolean has() {
        if (controller == null || title.isEmpty()) return false;
        if (state == null) return true;
        int st = state.getState();
        return st != PlaybackState.STATE_NONE && st != PlaybackState.STATE_STOPPED && st != PlaybackState.STATE_ERROR;
    }

    boolean playing() {
        if (state == null) return false;
        int st = state.getState();
        return st == PlaybackState.STATE_PLAYING || st == PlaybackState.STATE_BUFFERING;
    }

    String title() { return title; }
    String artist() { return artist; }
    String pkg() { return pkg; }
    Bitmap cover() { return cover; }
    long duration() { return duration; }

    /** Dua warna dari sampul, atau null. */
    int[] palette() { return palette; }

    long position() {
        PlaybackState s = state;
        if (s == null) return 0;
        long p = s.getPosition();
        if (s.getState() == PlaybackState.STATE_PLAYING) {
            long dt = SystemClock.elapsedRealtime() - s.getLastPositionUpdateTime();
            p += (long) (dt * s.getPlaybackSpeed());
        }
        if (duration > 0) p = Math.min(p, duration);
        return Math.max(0, p);
    }

    private boolean can(long action) {
        return state != null && (state.getActions() & action) != 0;
    }

    boolean canPrev() { return can(PlaybackState.ACTION_SKIP_TO_PREVIOUS); }
    boolean canNext() { return can(PlaybackState.ACTION_SKIP_TO_NEXT); }
    boolean canSeek() { return duration > 0 && can(PlaybackState.ACTION_SEEK_TO); }

    // ---------------------------------------------------------------- kontrol

    void toggle() {
        if (controller == null) return;
        try {
            if (playing()) controller.getTransportControls().pause();
            else controller.getTransportControls().play();
        } catch (Exception ignored) {
        }
    }

    void next() {
        if (controller == null) return;
        try {
            controller.getTransportControls().skipToNext();
        } catch (Exception ignored) {
        }
    }

    void prev() {
        if (controller == null) return;
        try {
            controller.getTransportControls().skipToPrevious();
        } catch (Exception ignored) {
        }
    }

    void seekTo(long ms) {
        if (controller == null) return;
        try {
            controller.getTransportControls().seekTo(Math.max(0, ms));
        } catch (Exception ignored) {
        }
    }

    // ---------------------------------------------------------------- mulai memutar dari aplikasi pilihan

    /** Apakah aplikasi ini punya sesi media yang masih hidup. */
    boolean hasSessionOf(String p) {
        if (sessionList == null || p == null) return false;
        for (MediaController c : sessionList) if (p.equals(c.getPackageName())) return true;
        return false;
    }

    /**
     * Minta aplikasi ini memutar lagunya, tanpa membuka layarnya. Bila ia punya sesi, perintah putar dikirim ke
     * sesinya; bila tidak, tombol media "putar" dikirim ke aplikasinya dan, bila aplikasinya mengizinkan,
     * lewat layanan penelusuran medianya. Hasilnya dipantau pemanggil lewat Listener.
     */
    void playApp(String p) {
        if (p == null || p.isEmpty()) return;
        preferPkg = p;
        MusicApps.select(ctx, p);
        boolean done = false;
        if (sessionList != null) {
            for (MediaController c : sessionList) {
                if (p.equals(c.getPackageName())) {
                    try {
                        c.getTransportControls().play();
                        done = true;
                    } catch (Exception ignored) {
                    }
                    break;
                }
            }
            pick(sessionList);                 // pilih sesi aplikasi ini sebagai yang ditampilkan
        }
        if (!done) {
            sendPlayKey(p);
            browserPlay(p);
        }
    }

    // ---------------------------------------------------------------- perintah suara/ketik dari kucing

    /** Putar (bukan bergantian). Mengembalikan false bila tidak ada sesi yang bisa dikendalikan. */
    boolean play() {
        if (controller == null) return false;
        try {
            controller.getTransportControls().play();
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    boolean pause() {
        if (controller == null) return false;
        try {
            controller.getTransportControls().pause();
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    /**
     * Minta aplikasi memutar lagu hasil pencarian. Bila aplikasinya punya sesi hidup, dikirim lewat sesinya;
     * bila tidak, mengembalikan false dan pemanggil membuka aplikasinya dengan intent pencarian.
     */
    boolean playSearch(String p, String query) {
        if (sessionList == null || p == null) return false;
        for (MediaController c : sessionList) {
            if (p.equals(c.getPackageName())) {
                try {
                    android.os.Bundle ex = new android.os.Bundle();
                    ex.putString(android.provider.MediaStore.EXTRA_MEDIA_FOCUS, "vnd.android.cursor.item/*");
                    ex.putString(android.app.SearchManager.QUERY, query);
                    c.getTransportControls().playFromSearch(query, ex);
                    preferPkg = p;
                    pick(sessionList);
                    return true;
                } catch (Exception ignored) {
                }
            }
        }
        return false;
    }

    /** Intent pencarian-lalu-putar untuk aplikasi tertentu (dipakai bila sesinya belum ada). */
    static Intent searchIntent(String p, String query) {
        Intent i = new Intent(android.provider.MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH);
        i.setPackage(p);
        i.putExtra(android.provider.MediaStore.EXTRA_MEDIA_FOCUS, "vnd.android.cursor.item/*");
        i.putExtra(android.app.SearchManager.QUERY, query);
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        return i;
    }

    boolean attached() { return attached; }

    /** Posisi lagu sekarang (ms), diperkirakan dari waktu pembaruan terakhir. -1 bila tidak diketahui. */
    long position() {
        PlaybackState st = state;
        if (st == null) return -1;
        long pos = st.getPosition();
        if (playing()) {
            long dt = SystemClock.elapsedRealtime() - st.getLastPositionUpdateTime();
            if (dt > 0) pos += (long) (dt * st.getPlaybackSpeed());
        }
        return Math.max(0, pos);
    }

    /** Bangunkan aplikasi musik di latar (tombol media) supaya sesinya muncul, tanpa membuka layarnya. */
    void wake(String p) { sendPlayKey(p); }

    /** Putar playlist lewat sesi: alamat (spotify:playlist:ID) dulu bila ada, lalu pencarian berfokus playlist. */
    boolean playPlaylist(String p, String name, String uri) {
        if (sessionList == null || p == null) return false;
        for (MediaController c : sessionList) {
            if (!p.equals(c.getPackageName())) continue;
            MediaController.TransportControls tc = c.getTransportControls();
            boolean ok = false;
            if (uri != null && !uri.isEmpty()) {
                try {
                    tc.playFromUri(Uri.parse(uri), new android.os.Bundle());
                    ok = true;
                } catch (Exception ignored) {
                }
                if (!ok) {
                    try {
                        tc.playFromMediaId(uri, new android.os.Bundle());
                        ok = true;
                    } catch (Exception ignored) {
                    }
                }
            }
            if (!ok || name != null) {
                try {
                    android.os.Bundle ex = new android.os.Bundle();
                    ex.putString(android.provider.MediaStore.EXTRA_MEDIA_FOCUS,
                            android.provider.MediaStore.Audio.Playlists.ENTRY_CONTENT_TYPE);
                    ex.putString(android.provider.MediaStore.EXTRA_MEDIA_PLAYLIST, name);
                    ex.putString(android.app.SearchManager.QUERY, name);
                    if (uri == null || uri.isEmpty()) {
                        tc.playFromSearch(name, ex);
                        ok = true;
                    }
                } catch (Exception ignored) {
                }
            }
            if (ok) {
                preferPkg = p;
                pick(sessionList);
            }
            return ok;
        }
        return false;
    }

    /** Periksa ulang keadaan sesi yang ada (tanpa menunggu pemberitahuan sistem). */
    void repick() {
        if (listener != null && sessionList != null) pick(sessionList, true);
    }

    /** Apakah aplikasi ini sedang berbunyi sekarang. */
    boolean playingNow(String p) {
        repick();
        return p != null && p.equals(pkg) && playing();
    }

    private void sendPlayKey(String p) {
        try {
            for (int act = KeyEvent.ACTION_DOWN; act <= KeyEvent.ACTION_UP; act++) {
                Intent i = new Intent(Intent.ACTION_MEDIA_BUTTON);
                i.setPackage(p);
                i.putExtra(Intent.EXTRA_KEY_EVENT, new KeyEvent(act, KeyEvent.KEYCODE_MEDIA_PLAY));
                ctx.sendBroadcast(i);
            }
        } catch (Throwable ignored) {
        }
    }

    /** Sambung ke layanan media aplikasinya (bila mengizinkan) lalu kirim perintah putar. */
    private void browserPlay(String p) {
        try {
            List<ResolveInfo> l = ctx.getPackageManager().queryIntentServices(
                    new Intent("android.media.browse.MediaBrowserService").setPackage(p), 0);
            if (l == null || l.isEmpty() || l.get(0).serviceInfo == null) return;
            final ComponentName svc = new ComponentName(p, l.get(0).serviceInfo.name);
            final MediaBrowser[] holder = new MediaBrowser[1];
            holder[0] = new MediaBrowser(ctx, svc, new MediaBrowser.ConnectionCallback() {
                @Override public void onConnected() {
                    try {
                        new MediaController(ctx, holder[0].getSessionToken()).getTransportControls().play();
                    } catch (Throwable ignored) {
                    }
                    handler.postDelayed(new Runnable() {
                        @Override public void run() {
                            try {
                                holder[0].disconnect();
                            } catch (Throwable ignored) {
                            }
                        }
                    }, 2500);
                }
            }, null);
            holder[0].connect();
            handler.postDelayed(new Runnable() {
                @Override public void run() {
                    try {
                        holder[0].disconnect();      // tidak tersambung: lepaskan
                    } catch (Throwable ignored) {
                    }
                }
            }, 6000);
        } catch (Throwable ignored) {
        }
    }

    // ---------------------------------------------------------------- lindungi aplikasi musik dari penutupan

    /** Catat aplikasi yang pernah memutar lagu supaya pembersihan tidak menutupnya. */
    private void noteSeen() {
        if (pkg.isEmpty() || !playing() || pkg.equals(ctx.getPackageName())) return;
        MusicApps.select(ctx, pkg);
        String cur = Prefs.get(ctx).getString(K_SEEN, "");
        StringBuilder sb = new StringBuilder(pkg);
        int n = 1;
        for (String s : cur.split(",")) {
            if (s.isEmpty() || s.equals(pkg) || n >= SEEN_MAX) continue;
            sb.append(',').append(s);
            n++;
        }
        String now = sb.toString();
        if (!now.equals(cur)) Prefs.get(ctx).edit().putString(K_SEEN, now).apply();
    }

    /** Paket aplikasi musik yang tidak boleh ditutup saat main (kosong bila fiturnya dimatikan). */
    static Set<String> protectedPackages(Context c) {
        Set<String> out = new HashSet<>();
        if (!Prefs.flag(c, "music_keep")) return out;
        for (String s : Prefs.get(c).getString(K_SEEN, "").split(",")) {
            if (!s.isEmpty()) out.add(s);
        }
        String sel = MusicApps.selected(c);
        if (!sel.isEmpty()) out.add(sel);
        try {
            MediaSessionManager m = (MediaSessionManager) c.getSystemService(Context.MEDIA_SESSION_SERVICE);
            if (m != null) {
                List<MediaController> l = m.getActiveSessions(new ComponentName(c, GameNotifService.class));
                for (MediaController mc : l) {
                    PlaybackState ps = mc.getPlaybackState();
                    if (ps != null && ps.getState() == PlaybackState.STATE_PLAYING) out.add(mc.getPackageName());
                }
            }
        } catch (Exception ignored) {
        }
        return out;
    }
}
