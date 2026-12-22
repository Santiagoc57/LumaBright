package com.lumacontrol.android;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import java.io.File;
import java.io.FileNotFoundException;

/** Serves what's being shared (cache/share: images, the app itself) to other apps, read-only. */
public class ShareProvider extends ContentProvider {
    @Override public boolean onCreate() { return true; }

    @Override public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        File dir = new File(getContext().getCacheDir(), "share");
        dir.mkdirs();
        File f = new File(dir, new File(uri.getPath()).getName());
        return ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY);
    }

    @Override public String getType(Uri uri) { return uri.getPath().endsWith(".apk") ? "application/vnd.android.package-archive" : uri.getPath().endsWith(".jpg") ? "image/jpeg" : "image/png"; }
    /** Its name and size: chats ask for them to show the file. */
    @Override public Cursor query(Uri u, String[] p, String s, String[] a, String o) {
        File f = new File(new File(getContext().getCacheDir(), "share"), new File(u.getPath()).getName());
        String[] cols = p == null ? new String[]{"_display_name", "_size"} : p;
        android.database.MatrixCursor m = new android.database.MatrixCursor(cols);
        Object[] row = new Object[cols.length];
        for (int i = 0; i < cols.length; i++) row[i] = "_display_name".equals(cols[i]) ? f.getName() : "_size".equals(cols[i]) ? (Object) f.length() : null;
        m.addRow(row);
        return m;
    }
    @Override public Uri insert(Uri u, ContentValues v) { return null; }
    @Override public int delete(Uri u, String s, String[] a) { return 0; }
    @Override public int update(Uri u, ContentValues v, String s, String[] a) { return 0; }
}
