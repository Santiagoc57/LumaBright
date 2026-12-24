package com.lumacontrol.aspiradora;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;
import java.io.File;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;

/** Lends the one picture the person chose to share to the app they pick, and nothing else. */
public class Shared extends ContentProvider {
    static final Uri URI = Uri.parse("content://com.lumacontrol.aspiradora.compartir/limpieza.png");
    private static File file(Context c) { return new File(c.getCacheDir(), "limpieza.png"); }
    static Uri put(Context c, Bitmap b) throws Exception { try (FileOutputStream o = new FileOutputStream(file(c))) { b.compress(Bitmap.CompressFormat.PNG, 100, o); } return URI; }

    @Override public boolean onCreate() { return true; }
    @Override public String getType(Uri u) { return "image/png"; }
    @Override public ParcelFileDescriptor openFile(Uri u, String mode) throws FileNotFoundException {
        if (!URI.equals(u) || !"r".equals(mode)) throw new FileNotFoundException(); // one file, read only
        return ParcelFileDescriptor.open(file(getContext()), ParcelFileDescriptor.MODE_READ_ONLY);
    }
    @Override public Cursor query(Uri u, String[] cols, String s, String[] a, String o) {
        MatrixCursor m = new MatrixCursor(new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE}); m.addRow(new Object[]{"limpieza.png", file(getContext()).length()}); return m;
    }
    @Override public Uri insert(Uri u, ContentValues v) { return null; }
    @Override public int delete(Uri u, String s, String[] a) { return 0; }
    @Override public int update(Uri u, ContentValues v, String s, String[] a) { return 0; }
}
