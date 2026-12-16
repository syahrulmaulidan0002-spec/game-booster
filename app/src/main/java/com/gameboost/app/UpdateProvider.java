package com.gameboost.app;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;

import java.io.File;
import java.io.FileNotFoundException;

/**
 * Penyedia berkas satu-satunya untuk pemasang paket Android: hanya menyajikan APK pembaruan
 * di cache/update/GameBoost.apk, apa pun alamat yang diminta. Tidak dapat diakses aplikasi lain
 * kecuali lewat izin baca sementara yang kita berikan pada intent pemasangan.
 */
public class UpdateProvider extends ContentProvider {

    static final String FILE = "GameBoost.apk";

    static File apk(android.content.Context c) {
        return new File(new File(c.getCacheDir(), "update"), FILE);
    }

    static Uri uri(android.content.Context c) {
        return Uri.parse("content://" + c.getPackageName() + ".updates/" + FILE);
    }

    @Override public boolean onCreate() { return true; }

    @Override
    public ParcelFileDescriptor openFile(Uri u, String mode) throws FileNotFoundException {
        File f = apk(getContext());
        if (!f.isFile()) throw new FileNotFoundException("Belum ada berkas pembaruan");
        return ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY);
    }

    @Override
    public Cursor query(Uri u, String[] projection, String sel, String[] args, String order) {
        File f = apk(getContext());
        MatrixCursor c = new MatrixCursor(new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE});
        c.addRow(new Object[]{FILE, f.length()});
        return c;
    }

    @Override public String getType(Uri u) { return "application/vnd.android.package-archive"; }
    @Override public Uri insert(Uri u, ContentValues v) { return null; }
    @Override public int delete(Uri u, String s, String[] a) { return 0; }
    @Override public int update(Uri u, ContentValues v, String s, String[] a) { return 0; }
}
