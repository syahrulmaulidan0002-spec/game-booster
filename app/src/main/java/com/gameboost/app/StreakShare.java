package com.gameboost.app;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Outline;
import android.net.Uri;
import android.os.Build;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.widget.ImageView;
import android.widget.LinearLayout;

/**
 * Lembar bawah "Bagikan streak": pratinjau kartu, lalu tombol Bagikan dan Simpan ke Galeri.
 * Gambar yang dikirim sama persis dengan pratinjau. Penyimpanan memakai SessionPoster.saveToGallery.
 */
final class StreakShare {

    private static final int REQ_STORAGE = 78;
    private static final int ACT_SAVE = 1, ACT_SHARE = 2;

    private final Activity a;
    private DzSheet sheet;
    private Bitmap card;
    private int days;
    private Uri uri;
    private boolean busy;
    private int pending;
    private DzBtn btnShare, btnSave;

    StreakShare(Activity a) {
        this.a = a;
    }

    private int dp(float v) {
        return Dz.dp(a, v);
    }

    void open(int d) {
        if (a.isFinishing() || a.isDestroyed() || d <= 0) return;
        if (sheet != null && sheet.isShowing()) return;
        if (card == null || days != d) {
            try {
                card = StreakCard.render(d);
            } catch (Throwable t) {
                Dz.toast(a, "Gambar gagal dibuat", 2);
                return;
            }
            days = d;
            uri = null;
        }
        final DzSheet sh = DzSheet.bottom(a);
        sheet = sh;
        LinearLayout b = sh.box();

        final int radius = dp(22);
        ImageView iv = new ImageView(a);
        iv.setImageBitmap(card);
        iv.setAdjustViewBounds(true);
        iv.setScaleType(ImageView.ScaleType.FIT_XY);
        iv.setContentDescription("Pratinjau kartu streak");
        iv.setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View view, Outline o) {
                o.setRoundRect(0, 0, view.getWidth(), view.getHeight(), radius);
            }
        });
        iv.setClipToOutline(true);
        // kartu tegak 4:5, dibatasi 56% lebar layar supaya tombol tetap terlihat tanpa menggulir
        int maxW = Math.round(a.getResources().getDisplayMetrics().widthPixels * 0.56f);
        LinearLayout.LayoutParams il = new LinearLayout.LayoutParams(maxW, ViewGroup.LayoutParams.WRAP_CONTENT);
        il.gravity = android.view.Gravity.CENTER_HORIZONTAL;
        b.addView(iv, il);

        btnShare = new DzBtn(a, DzBtn.PRIMARY, "Bagikan", R.drawable.dz_share);
        btnShare.setOnClickListener(v -> startOut(ACT_SHARE));
        b.addView(btnShare, Dz.mw(a, 16));
        btnSave = new DzBtn(a, DzBtn.SOFT, "Simpan ke Galeri", R.drawable.dz_download);
        btnSave.setOnClickListener(v -> startOut(ACT_SAVE));
        b.addView(btnSave, Dz.mw(a, 8));
        DzBtn close = new DzBtn(a, DzBtn.GHOST, "Tutup", 0);
        close.setOnClickListener(v -> sh.dismiss());
        b.addView(close, Dz.mw(a, 2));

        sh.onClose(new Runnable() {
            @Override public void run() {
                if (sheet == sh) sheet = null;
                btnShare = null;
                btnSave = null;
            }
        });
        sh.show();
    }

    void dismiss() {
        if (sheet != null && sheet.isShowing()) sheet.dismiss();
    }

    private void setBusy(boolean on, int act) {
        busy = on;
        if (btnShare != null) {
            btnShare.setActive(!on);
            btnShare.setLabel(on && act == ACT_SHARE ? "Menyiapkan…" : "Bagikan");
        }
        if (btnSave != null) {
            btnSave.setActive(!on);
            btnSave.setLabel(on && act == ACT_SAVE ? "Menyimpan…" : "Simpan ke Galeri");
        }
    }

    private void startOut(final int act) {
        if (card == null || busy) return;
        if (uri != null) {
            finishOut(act, uri);
            return;
        }
        if (Build.VERSION.SDK_INT < 29
                && a.checkSelfPermission(android.Manifest.permission.WRITE_EXTERNAL_STORAGE)
                != PackageManager.PERMISSION_GRANTED) {
            pending = act;
            a.requestPermissions(new String[]{android.Manifest.permission.WRITE_EXTERNAL_STORAGE}, REQ_STORAGE);
            return;
        }
        setBusy(true, act);
        final Bitmap bmp = card;
        final String name = StreakCard.fileName(days);
        final Context app = a.getApplicationContext();
        final Uri[] out = new Uri[1];
        final String[] err = new String[1];
        new Thread(new Runnable() {
            @Override public void run() {
                try {
                    out[0] = SessionPoster.saveToGallery(app, bmp, name);
                } catch (Throwable t) {
                    err[0] = t.getMessage() == null ? "Gagal menyimpan" : t.getMessage();
                }
                a.runOnUiThread(new Runnable() {
                    @Override public void run() {
                        if (a.isFinishing() || a.isDestroyed()) return;
                        setBusy(false, 0);
                        if (err[0] != null) {
                            dismiss();
                            Dz.toast(a, "Gagal menyimpan: " + err[0], 2);
                            return;
                        }
                        uri = out[0];
                        if (act == ACT_SHARE && out[0] == null) {
                            dismiss();
                            Dz.toast(a, "Gambar tersimpan di Galeri, buka dari sana untuk dibagikan", 2);
                            return;
                        }
                        finishOut(act, out[0]);
                    }
                });
            }
        }, "gb-save-streak").start();
    }

    private void finishOut(int act, Uri u) {
        if (act == ACT_SHARE) {
            launchShare(u);
        } else {
            dismiss();
            Dz.toast(a, "Gambar disimpan ke Galeri", 1);
        }
    }

    private void launchShare(Uri u) {
        try {
            Intent send = new Intent(Intent.ACTION_SEND);
            send.setType("image/png");
            send.putExtra(Intent.EXTRA_STREAM, u);
            send.putExtra(Intent.EXTRA_TEXT, days + " hari streak di GameBoost");
            send.setClipData(ClipData.newRawUri("GameBoost", u));
            send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            a.startActivity(Intent.createChooser(send, "Bagikan streak"));
            dismiss();
        } catch (ActivityNotFoundException ex) {
            dismiss();
            Dz.toast(a, "Tidak ada aplikasi untuk membagikan gambar", 2);
        } catch (Exception ex) {
            dismiss();
            Dz.toast(a, "Gagal membuka menu bagikan", 2);
        }
    }

    /** Teruskan dari Activity.onRequestPermissionsResult. True bila hasilnya milik kita. */
    boolean onPermission(int requestCode, int[] grantResults) {
        if (requestCode != REQ_STORAGE) return false;
        int act = pending;
        pending = 0;
        if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
            if (act != 0) startOut(act);
        } else {
            dismiss();
            Dz.toast(a, "Izin penyimpanan dibutuhkan untuk menyimpan ke Galeri", 2);
        }
        return true;
    }
}
