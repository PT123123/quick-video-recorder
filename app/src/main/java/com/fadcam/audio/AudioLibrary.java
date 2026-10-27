package com.fadcam.audio;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.media.MediaMetadataRetriever;
import android.media.MediaScannerConnection;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;
import android.util.Log;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/** Audio recordings live in Music/QuickVideoRecorder, published only when complete. */
public final class AudioLibrary {

    private static final String TAG = "AudioLibrary";
    private static final String FOLDER = "QuickVideoRecorder";
    public static final String MIME_M4A = "audio/mp4";
    public static final String EXTENSION = "m4a";

    public static final class Item {
        public final Uri uri;
        public final String name;
        public final long durationMs;
        public final long sizeBytes;
        public final long dateMillis;

        Item(Uri uri, String name, long durationMs, long sizeBytes, long dateMillis) {
            this.uri = uri;
            this.name = name;
            this.durationMs = durationMs;
            this.sizeBytes = sizeBytes;
            this.dateMillis = dateMillis;
        }
    }

    private AudioLibrary() {}

    public static File tempDir(Context context) {
        File dir = new File(context.getExternalFilesDir(null), "FadMic");
        if (!dir.exists() && !dir.mkdirs()) Log.w(TAG, "Temp dir creation failed: " + dir.getAbsolutePath());
        return dir;
    }

    public static File tempFile(Context context, String displayName) {
        return new File(tempDir(context), displayName);
    }

    /** A temp file left by a killed process has no moov atom, so it can never be played back. */
    public static void clearTemp(Context context) {
        File dir = tempDir(context);
        File[] stale = dir.listFiles(pathname -> pathname.isFile());
        if (stale == null) return;
        for (File file : stale) {
            if (!file.delete()) Log.w(TAG, "Stale temp file retained: " + file.getAbsolutePath());
        }
    }

    /** Moves a finished temp recording into the library and returns its uri, or null on failure. */
    public static Uri publish(Context context, File tempFile, String displayName) {
        if (tempFile == null || !tempFile.exists() || tempFile.length() == 0L) return null;
        long durationMs = readDurationMs(tempFile.getAbsolutePath());
        Uri uri = Build.VERSION.SDK_INT >= 29
                ? publishScoped(context, tempFile, displayName, durationMs)
                : publishLegacy(context, tempFile, displayName);
        if (uri != null && tempFile.exists() && !tempFile.delete()) {
            Log.w(TAG, "Temp copy retained after publish: " + tempFile.getAbsolutePath());
        }
        return uri;
    }

    private static Uri publishScoped(Context context, File tempFile, String displayName, long durationMs) {
        ContentValues values = new ContentValues();
        values.put(MediaStore.MediaColumns.DISPLAY_NAME, displayName);
        values.put(MediaStore.MediaColumns.MIME_TYPE, MIME_M4A);
        values.put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_MUSIC + "/" + FOLDER);
        values.put(MediaStore.MediaColumns.IS_PENDING, 1);
        if (durationMs > 0) values.put(MediaStore.Audio.Media.DURATION, durationMs);
        Uri collection = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI;
        Uri uri = context.getContentResolver().insert(collection, values);
        if (uri == null) {
            Log.e(TAG, "MediaStore rejected audio insert");
            return null;
        }
        try (InputStream input = new FileInputStream(tempFile);
             OutputStream output = context.getContentResolver().openOutputStream(uri)) {
            if (output == null) throw new IOException("Cannot open audio output");
            copy(input, output);
        } catch (IOException | RuntimeException error) {
            context.getContentResolver().delete(uri, null, null);
            Log.e(TAG, "Audio publish failed", error);
            return null;
        }
        values.clear();
        values.put(MediaStore.MediaColumns.IS_PENDING, 0);
        context.getContentResolver().update(uri, values, null, null);
        return uri;
    }

    private static Uri publishLegacy(Context context, File tempFile, String displayName) {
        File dir = new File(context.getExternalFilesDir(Environment.DIRECTORY_MUSIC), FOLDER);
        if (!dir.exists() && !dir.mkdirs()) return null;
        File target = new File(dir, displayName);
        try (InputStream input = new FileInputStream(tempFile);
             OutputStream output = new FileOutputStream(target)) {
            copy(input, output);
        } catch (IOException error) {
            Log.e(TAG, "Legacy audio copy failed", error);
            if (!target.delete()) Log.w(TAG, "Partial audio file retained");
            return null;
        }
        MediaScannerConnection.scanFile(context, new String[]{target.getAbsolutePath()},
                new String[]{MIME_M4A}, null);
        return Uri.fromFile(target);
    }

    public static List<Item> list(Context context) {
        List<Item> items = Build.VERSION.SDK_INT >= 29 ? listScoped(context) : listLegacy(context);
        return items;
    }

    private static List<Item> listScoped(Context context) {
        List<Item> items = new ArrayList<>();
        String[] projection = {
                MediaStore.Audio.Media._ID,
                MediaStore.Audio.Media.DISPLAY_NAME,
                MediaStore.Audio.Media.DURATION,
                MediaStore.Audio.Media.SIZE,
                MediaStore.Audio.Media.DATE_ADDED
        };
        String selection = MediaStore.MediaColumns.RELATIVE_PATH + " LIKE ?";
        String[] args = { Environment.DIRECTORY_MUSIC + "/" + FOLDER + "%" };
        Uri collection = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI;
        try (Cursor cursor = context.getContentResolver().query(collection, projection,
                selection, args, MediaStore.Audio.Media.DATE_ADDED + " DESC")) {
            if (cursor == null) return items;
            int nameColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DISPLAY_NAME);
            int durationColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION);
            int sizeColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.SIZE);
            int dateColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DATE_ADDED);
            int idColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID);
            while (cursor.moveToNext()) {
                long id = cursor.getLong(idColumn);
                String name = cursor.getString(nameColumn);
                long durationMs = cursor.getLong(durationColumn);
                long size = cursor.getLong(sizeColumn);
                long dateMs = cursor.getLong(dateColumn) * 1000L;
                Uri uri = Uri.withAppendedPath(collection, Long.toString(id));
                if (durationMs <= 0) durationMs = readDurationMs(context, uri);
                items.add(new Item(uri, name, durationMs, size, dateMs));
            }
        } catch (RuntimeException error) {
            Log.e(TAG, "Audio library query failed", error);
        }
        return items;
    }

    private static List<Item> listLegacy(Context context) {
        List<Item> items = new ArrayList<>();
        File dir = new File(context.getExternalFilesDir(Environment.DIRECTORY_MUSIC), FOLDER);
        File[] files = dir.listFiles(pathname -> pathname.isFile()
                && pathname.getName().toLowerCase(Locale.US).endsWith("." + EXTENSION));
        if (files == null) return items;
        Arrays.sort(files, Comparator.comparingLong(File::lastModified).reversed());
        for (File file : files) {
            items.add(new Item(Uri.fromFile(file), file.getName(),
                    readDurationMs(file.getAbsolutePath()), file.length(), file.lastModified()));
        }
        return items;
    }

    public static boolean rename(Context context, Item item, String newName) {
        if (item == null || newName == null || newName.trim().isEmpty()) return false;
        String name = ensureExtension(newName.trim());
        ContentValues values = new ContentValues();
        values.put(MediaStore.MediaColumns.DISPLAY_NAME, name);
        try {
            return context.getContentResolver().update(item.uri, values, null, null) == 1;
        } catch (RuntimeException error) {
            Log.e(TAG, "Audio rename failed", error);
            return false;
        }
    }

    public static boolean delete(Context context, Item item) {
        if (item == null) return false;
        try {
            return context.getContentResolver().delete(item.uri, null, null) > 0;
        } catch (RuntimeException error) {
            Log.e(TAG, "Audio delete failed", error);
            return false;
        }
    }

    public static String ensureExtension(String name) {
        if (name.toLowerCase(Locale.US).endsWith("." + EXTENSION)) return name;
        return name + "." + EXTENSION;
    }

    public static String formatDuration(long durationMs) {
        if (durationMs <= 0) return "--:--";
        long totalSeconds = durationMs / 1000L;
        long seconds = totalSeconds % 60L;
        long minutes = (totalSeconds / 60L) % 60L;
        long hours = totalSeconds / 3600L;
        if (hours > 0) return String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds);
        return String.format(Locale.US, "%02d:%02d", minutes, seconds);
    }

    public static String formatSize(long sizeBytes) {
        if (sizeBytes <= 0) return "-";
        if (sizeBytes < 1024 * 1024) return String.format(Locale.US, "%.0f KB", sizeBytes / 1024.0);
        return String.format(Locale.US, "%.1f MB", sizeBytes / (1024.0 * 1024.0));
    }

    private static long readDurationMs(String path) {
        MediaMetadataRetriever retriever = new MediaMetadataRetriever();
        try {
            retriever.setDataSource(path);
            return readDurationMs(retriever);
        } catch (RuntimeException error) {
            return 0L;
        } finally {
            releaseQuietly(retriever);
        }
    }

    private static long readDurationMs(Context context, Uri uri) {
        MediaMetadataRetriever retriever = new MediaMetadataRetriever();
        try {
            retriever.setDataSource(context, uri);
            return readDurationMs(retriever);
        } catch (RuntimeException error) {
            return 0L;
        } finally {
            releaseQuietly(retriever);
        }
    }

    private static long readDurationMs(MediaMetadataRetriever retriever) {
        String value = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION);
        if (value == null) return 0L;
        try {
            return Long.parseLong(value);
        } catch (NumberFormatException ignored) {
            return 0L;
        }
    }

    private static void releaseQuietly(MediaMetadataRetriever retriever) {
        try {
            retriever.release();
        } catch (IOException | RuntimeException ignored) {
            // Metadata lookup is best effort; duration stays unreported.
        }
    }

    private static void copy(InputStream input, OutputStream output) throws IOException {
        byte[] buffer = new byte[65536];
        int count;
        while ((count = input.read(buffer)) != -1) output.write(buffer, 0, count);
        output.flush();
    }
}
