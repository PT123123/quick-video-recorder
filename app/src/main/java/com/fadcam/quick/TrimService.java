package com.fadcam.quick;

import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.os.IBinder;
import android.util.Log;
import androidx.core.app.NotificationCompat;
import com.arthenica.ffmpegkit.FFmpegKit;
import com.arthenica.ffmpegkit.FFmpegSession;
import com.arthenica.ffmpegkit.ReturnCode;
import com.fadcam.R;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Foreground, cancellable export. FFmpeg arguments are passed as an array, never shell text. */
@androidx.annotation.OptIn(markerClass = androidx.media3.common.util.UnstableApi.class)
public final class TrimService extends Service {
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private volatile FFmpegSession session;
    private volatile boolean cancelled;
    private boolean busy;
    private File input;
    private File output;
    private boolean lossless;
    private androidx.media3.transformer.Transformer transformer;
    private final android.os.Handler main = new android.os.Handler(android.os.Looper.getMainLooper());

    @Override public int onStartCommand(Intent intent, int flags, int id) {
        if (intent == null) { stopSelf(); return START_NOT_STICKY; }
        if ("cancel".equals(intent.getAction())) {
            cancelled = true;
            if (session != null) FFmpegKit.cancel(session.getSessionId());
            if (transformer != null) {
                transformer.cancel();
                worker.execute(() -> finishExport(getString(R.string.quick_trim_cancelled)));
            }
            if (!busy) stopSelf();
            return START_NOT_STICKY;
        }
        if (busy) return START_NOT_STICKY;
        busy = true;
        cancelled = false;
        lossless = intent.getBooleanExtra("lossless", false);
        beginNotification();
        Uri uri = intent.getData();
        double start = intent.getDoubleExtra("start", -1);
        double end = intent.getDoubleExtra("end", -1);
        worker.execute(() -> prepare(uri, start, end));
        return START_NOT_STICKY;
    }

    private void beginNotification() {
        NotificationManager manager = getSystemService(NotificationManager.class);
        manager.createNotificationChannel(new NotificationChannel("quick_trim", getString(R.string.quick_trim_channel), NotificationManager.IMPORTANCE_LOW));
        PendingIntent open = PendingIntent.getActivity(this, 3110,
                new Intent(this, TrimActivity.class), PendingIntent.FLAG_IMMUTABLE);
        PendingIntent cancel = PendingIntent.getService(this, 3111,
                new Intent(this, TrimService.class).setAction("cancel"), PendingIntent.FLAG_IMMUTABLE);
        startForeground(3110, new NotificationCompat.Builder(this, "quick_trim")
                .setSmallIcon(android.R.drawable.ic_menu_save).setContentTitle(getString(R.string.quick_trim_notification_title))
                .setContentIntent(open).setOngoing(true).addAction(0, getString(R.string.quick_action_cancel), cancel).build());
        status(getString(R.string.quick_trim_preparing));
    }

    private void prepare(Uri uri, double start, double end) {
        try {
            if (uri == null) throw new IOException("No video selected");
            double duration;
            MediaMetadataRetriever metadata = new MediaMetadataRetriever();
            try {
                metadata.setDataSource(this, uri);
                String length = metadata.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION);
                if (length == null) throw new IOException("Cannot read video duration");
                duration = Long.parseLong(length) / 1000.0;
            } finally {
                metadata.release();
            }
            if (!ClipRange.isValid(start, end, duration)) throw new IOException(getString(R.string.quick_trim_invalid_range) + " (" + duration + "s)");
            input = File.createTempFile("trim_input_", ".mp4", getCacheDir());
            output = File.createTempFile("trim_output_", ".mp4", getCacheDir());
            try (InputStream source = getContentResolver().openInputStream(uri);
                    FileOutputStream target = new FileOutputStream(input)) {
                if (source == null) throw new IOException("Cannot open video");
                byte[] buffer = new byte[65536];
                int count;
                while (!cancelled && (count = source.read(buffer)) != -1) target.write(buffer, 0, count);
            }
            if (cancelled) { finishExport(getString(R.string.quick_trim_cancelled)); return; }
            if (lossless) encode(start, end);
            else main.post(() -> preciseTrim(start, end));
        } catch (IOException | RuntimeException error) {
            Log.e("QuickTrim", "Clip preparation failed", error);
            finishExport(getString(R.string.quick_trim_failed) + ": " + error.getMessage());
        }
    }

    private void encode(double start, double end) {
        status(getString(R.string.quick_trim_exporting));
        String[] args = {"-y", "-ss", String.format(Locale.US, "%.3f", start), "-i", input.getAbsolutePath(),
                "-t", String.format(Locale.US, "%.3f", end - start), "-map", "0:v:0", "-map", "0:a?",
                "-c", "copy", "-avoid_negative_ts", "make_zero", "-movflags", "+faststart", output.getAbsolutePath()};
        session = FFmpegKit.executeWithArgumentsAsync(args, this::publish);
        if (cancelled) FFmpegKit.cancel(session.getSessionId());
    }

    @androidx.annotation.OptIn(markerClass = androidx.media3.common.util.UnstableApi.class)
    private void preciseTrim(double start, double end) {
        if (cancelled) { worker.execute(() -> finishExport(getString(R.string.quick_trim_cancelled))); return; }
        try {
            androidx.media3.common.MediaItem item = new androidx.media3.common.MediaItem.Builder()
                    .setUri(Uri.fromFile(input)).setClippingConfiguration(
                            new androidx.media3.common.MediaItem.ClippingConfiguration.Builder()
                                    .setStartPositionMs(Math.round(start * 1000))
                                    .setEndPositionMs(Math.round(end * 1000)).build()).build();
            transformer = new androidx.media3.transformer.Transformer.Builder(this)
                    .setVideoMimeType(androidx.media3.common.MimeTypes.VIDEO_H264)
                    .setAudioMimeType(androidx.media3.common.MimeTypes.AUDIO_AAC)
                    .setEncoderFactory(new androidx.media3.transformer.DefaultEncoderFactory.Builder(this)
                            .setEnableFallback(true).build())
                    .addListener(new androidx.media3.transformer.Transformer.Listener() {
                        @Override public void onCompleted(androidx.media3.transformer.Composition composition,
                                androidx.media3.transformer.ExportResult result) {
                            worker.execute(() -> publishFile());
                        }
                        @Override public void onError(androidx.media3.transformer.Composition composition,
                                androidx.media3.transformer.ExportResult result,
                                androidx.media3.transformer.ExportException error) {
                            Log.e("QuickTrim", "Precise clip export failed", error);
                            worker.execute(() -> finishExport(getString(R.string.quick_trim_precise_failed)));
                        }
                    }).build();
            status(getString(R.string.quick_trim_precise));
            transformer.start(new androidx.media3.transformer.EditedMediaItem.Builder(item).build(), output.getAbsolutePath());
        } catch (RuntimeException error) {
            Log.e("QuickTrim", "Cannot start precise export", error);
            worker.execute(() -> finishExport(getString(R.string.quick_trim_precise_cannot_start)));
        }
    }

    private void publish(FFmpegSession result) {
        if (cancelled || ReturnCode.isCancel(result.getReturnCode())) { finishExport(getString(R.string.quick_trim_cancelled)); return; }
        if (!ReturnCode.isSuccess(result.getReturnCode())) {
            Log.e("QuickTrim", "FFmpeg failed: " + result.getFailStackTrace());
            finishExport(getString(R.string.quick_trim_unsupported));
            return;
        }
        publishFile();
    }

    private void publishFile() {
        if (cancelled) { finishExport(getString(R.string.quick_trim_cancelled)); return; }
        try (InputStream stream = new FileInputStream(output)) {
            Uri saved = MediaFiles.save(this, stream, "QVR_clip_" + System.currentTimeMillis() + ".mp4", "video/mp4");
            finishExport(getString(R.string.quick_trim_saved) + ": " + saved);
        } catch (IOException | RuntimeException error) {
            Log.e("QuickTrim", "Cannot publish clip", error);
            finishExport(getString(R.string.quick_trim_save_failed) + ": " + error.getMessage());
        }
    }

    private void status(String text) { CameraProfiles.preferences(this).edit().putString("trim_status", text).apply(); }
    private void finishExport(String text) {
        status(text);
        deleteTemporary(input); deleteTemporary(output);
        stopForeground(STOP_FOREGROUND_REMOVE);
        stopSelf();
    }
    private void deleteTemporary(File file) {
        if (file != null && file.exists() && !file.delete()) Log.w("QuickTrim", "Cannot remove export temporary file");
    }
    @Override public void onDestroy() {
        cancelled = true;
        if (transformer != null) transformer.cancel();
        if (session != null && session.getReturnCode() == null) FFmpegKit.cancel(session.getSessionId());
        worker.shutdown();
        super.onDestroy();
    }
    @Override public IBinder onBind(Intent intent) { return null; }
}
