package com.fadcam.quick;

import android.content.ContentValues;
import android.content.Context;
import android.media.MediaScannerConnection;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;
import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;

/** Publishes only completed media, with cleanup on failed writes. */
public final class MediaFiles {
    private MediaFiles() {}
    public static Uri save(Context context, byte[] bytes, String name, String mime) throws IOException {
        try (InputStream input = new ByteArrayInputStream(bytes)) { return save(context, input, name, mime); }
    }

    public static Uri save(Context context, InputStream input, String name, String mime) throws IOException {
        boolean image = mime.startsWith("image/");
        if (Build.VERSION.SDK_INT < 29) return saveLegacy(context, input, name, mime, image);
        ContentValues values = new ContentValues();
        values.put(MediaStore.MediaColumns.DISPLAY_NAME, name);
        values.put(MediaStore.MediaColumns.MIME_TYPE, mime);
        values.put(MediaStore.MediaColumns.RELATIVE_PATH,
                (image ? Environment.DIRECTORY_PICTURES : Environment.DIRECTORY_MOVIES) + "/QuickVideoRecorder");
        values.put(MediaStore.MediaColumns.IS_PENDING, 1);
        Uri collection = image ? MediaStore.Images.Media.EXTERNAL_CONTENT_URI : MediaStore.Video.Media.EXTERNAL_CONTENT_URI;
        Uri uri = context.getContentResolver().insert(collection, values);
        if (uri == null) throw new IOException("MediaStore rejected output");
        try {
            try (OutputStream output = context.getContentResolver().openOutputStream(uri)) {
                if (output == null) throw new IOException("Cannot open media output");
                copy(input, output);
            }
            values.clear(); values.put(MediaStore.MediaColumns.IS_PENDING, 0);
            context.getContentResolver().update(uri, values, null, null);
            return uri;
        } catch (IOException | RuntimeException error) {
            context.getContentResolver().delete(uri, null, null);
            throw error;
        }
    }

    private static Uri saveLegacy(Context context, InputStream input, String name,
            String mime, boolean image) throws IOException {
        File folder = context.getExternalFilesDir(image ? Environment.DIRECTORY_PICTURES : Environment.DIRECTORY_MOVIES);
        if (folder == null) throw new IOException("External storage unavailable");
        File file = new File(folder, name);
        try (OutputStream output = new FileOutputStream(file)) { copy(input, output); }
        catch (IOException error) { if (!file.delete()) android.util.Log.w("MediaFiles", "Partial output retained"); throw error; }
        MediaScannerConnection.scanFile(context, new String[]{file.getAbsolutePath()}, new String[]{mime}, null);
        return Uri.fromFile(file);
    }

    public static void copy(InputStream input, OutputStream output) throws IOException {
        byte[] buffer = new byte[65536];
        int count;
        while ((count = input.read(buffer)) != -1) output.write(buffer, 0, count);
    }
}
