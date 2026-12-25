package com.ssaid.changer.core;

import android.content.ContentProvider;
import android.content.Context;
import android.content.ContentValues;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;

import java.io.File;
import java.io.FileNotFoundException;

public final class ExportProvider extends ContentProvider {
    public static final String AUTHORITY = "com.ssaid.changer.exports";

    @Override
    public boolean onCreate() {
        return true;
    }

    public static Uri uriFor(File file) {
        return new Uri.Builder()
                .scheme("content")
                .authority(AUTHORITY)
                .appendPath(file.getName())
                .build();
    }

    private File resolveFile(Uri uri) throws FileNotFoundException {
        Context context = getContext();
        String segment = uri == null ? null : uri.getLastPathSegment();
        if (context == null || segment == null || segment.isEmpty()
                || ".".equals(segment) || "..".equals(segment)
                || segment.contains("/") || segment.contains("\\")) {
            throw new FileNotFoundException(String.valueOf(uri));
        }
        try {
            File shareDir = new File(context.getCacheDir(), "share");
            File file = resolveIn(shareDir, segment);
            if (file != null) {
                return file;
            }
            throw new FileNotFoundException(uri.toString());
        } catch (FileNotFoundException e) {
            throw e;
        } catch (Exception e) {
            throw new FileNotFoundException(String.valueOf(uri));
        }
    }

    private File resolveIn(File dir, String segment)
            throws Exception {
        File file = new File(dir, segment);
        if (!file.isFile()) {
            file = new File(new File(dir, "logs"), segment);
        }
        String canonicalDir = dir.getCanonicalPath();
        if (file.isFile() && file.getCanonicalPath().startsWith(
                canonicalDir + File.separator)) {
            return file;
        }
        return null;
    }

    @Override
    public ParcelFileDescriptor openFile(Uri uri, String mode)
            throws FileNotFoundException {
        if (!"r".equals(mode)) {
            throw new FileNotFoundException("read-only");
        }
        return ParcelFileDescriptor.open(
                resolveFile(uri), ParcelFileDescriptor.MODE_READ_ONLY);
    }

    @Override
    public String getType(Uri uri) {
        String segment = uri == null ? null : uri.getLastPathSegment();
        if (segment != null && segment.toLowerCase(java.util.Locale.US).endsWith(".csv")) {
            return "text/csv";
        }
        if (segment != null && segment.toLowerCase(java.util.Locale.US).endsWith(".txt")) {
            return "text/plain";
        }
        if (segment != null && segment.toLowerCase(java.util.Locale.US).endsWith(".json")) {
            return "application/json";
        }
        return "application/octet-stream";
    }

    @Override
    public Cursor query(Uri uri, String[] projection, String selection,
                        String[] selectionArgs, String sortOrder) {
        String[] cols = projection == null || projection.length == 0
                ? new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE}
                : projection;
        MatrixCursor cursor = new MatrixCursor(cols);
        try {
            File file = resolveFile(uri);
            Object[] row = new Object[cols.length];
            for (int i = 0; i < cols.length; i++) {
                if (OpenableColumns.DISPLAY_NAME.equals(cols[i])) {
                    row[i] = file.getName();
                } else if (OpenableColumns.SIZE.equals(cols[i])) {
                    row[i] = file.length();
                }
            }
            cursor.addRow(row);
        } catch (FileNotFoundException ignored) {

        }
        return cursor;
    }

    @Override
    public Uri insert(Uri uri, ContentValues values) {
        throw new UnsupportedOperationException();
    }

    @Override
    public int delete(Uri uri, String selection, String[] selectionArgs) {
        throw new UnsupportedOperationException();
    }

    @Override
    public int update(Uri uri, ContentValues values, String selection,
                      String[] selectionArgs) {
        throw new UnsupportedOperationException();
    }
}
