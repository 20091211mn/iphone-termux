package io.github.termuxtwo;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.Environment;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;
import android.webkit.MimeTypeMap;

import java.io.File;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.util.Locale;

/** Lets another app read one file that the user chose to share or open. */
public class FileShare extends ContentProvider {

    private static final String AUTHORITY = "io.github.mn20091211.termux2.files";

    static String mime(File file) {
        String name = file.getName();
        String extension = name.substring(name.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT);
        if (extension.equals("apk")) return "application/vnd.android.package-archive";
        String type = MimeTypeMap.getSingleton().getMimeTypeFromExtension(extension);
        return type != null ? type : "application/octet-stream";
    }

    static void send(Context context, File file, boolean view) {
        Uri uri = new Uri.Builder().scheme("content").authority(AUTHORITY).path(file.getAbsolutePath()).build();
        Intent intent = new Intent(view ? Intent.ACTION_VIEW : Intent.ACTION_SEND);
        if (view) intent.setDataAndType(uri, mime(file));
        else intent.setType(mime(file)).putExtra(Intent.EXTRA_STREAM, uri);
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try {
            context.startActivity(Intent.createChooser(intent, file.getName()));
        } catch (Exception e) {
            Ui.toast(context, e.getMessage());
        }
    }

    /** Only the Linux system and the phone's shared storage can be handed out. */
    private File file(Uri uri) throws FileNotFoundException {
        try {
            File file = new File(uri.getPath()).getCanonicalFile();
            String path = file.getPath();
            String root = new File(getContext().getFilesDir(), "rootfs").getCanonicalPath() + "/";
            String shared = Environment.getExternalStorageDirectory().getCanonicalPath() + "/";
            if (path.startsWith(root) || path.startsWith(shared)) return file;
        } catch (IOException ignored) {
        }
        throw new FileNotFoundException(uri.toString());
    }

    @Override public boolean onCreate() { return true; }

    @Override
    public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        return ParcelFileDescriptor.open(file(uri), ParcelFileDescriptor.MODE_READ_ONLY);
    }

    @Override
    public Cursor query(Uri uri, String[] projection, String selection, String[] args, String order) {
        try {
            File file = file(uri);
            MatrixCursor cursor = new MatrixCursor(new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE});
            cursor.addRow(new Object[]{file.getName(), file.length()});
            return cursor;
        } catch (FileNotFoundException e) {
            return null;
        }
    }

    @Override public String getType(Uri uri) { return mime(new File(uri.getPath())); }
    @Override public Uri insert(Uri uri, ContentValues values) { return null; }
    @Override public int delete(Uri uri, String selection, String[] args) { return 0; }
    @Override public int update(Uri uri, ContentValues values, String selection, String[] args) { return 0; }
}
