package com.fadcam.audio;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.media.MediaRecorder;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.util.Log;
import android.widget.Toast;

import androidx.annotation.Nullable;
import androidx.core.app.NotificationCompat;
import androidx.localbroadcastmanager.content.LocalBroadcastManager;

import com.fadcam.MainActivity;
import com.fadcam.R;

import java.io.File;
import java.io.IOException;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** Microphone-only capture that survives a backgrounded app through a foreground service. */
public class AudioRecorderService extends Service {

    private static final String TAG = "AudioRecorderService";
    private static final int NOTIFICATION_ID = 4;
    private static final String CHANNEL_ID = "FadMicChannel";
    private static final long TICK_INTERVAL_MS = 250L;
    private static final int DEFAULT_SAMPLE_RATE = 44100;

    public static final String ACTION_START = "com.fadcam.audio.action.START";
    public static final String ACTION_TOGGLE_PAUSE = "com.fadcam.audio.action.TOGGLE_PAUSE";
    public static final String ACTION_STOP = "com.fadcam.audio.action.STOP";
    public static final String ACTION_DISCARD = "com.fadcam.audio.action.DISCARD";

    public static final String EXTRA_BITRATE = "bitrate";
    public static final String EXTRA_SOURCE = "source";
    public static final String EXTRA_STEREO = "stereo";

    public static final String BROADCAST_TICK = "com.fadcam.audio.broadcast.TICK";
    public static final String BROADCAST_DONE = "com.fadcam.audio.broadcast.DONE";
    public static final String EXTRA_ELAPSED_MS = "elapsed_ms";
    public static final String EXTRA_AMPLITUDE = "amplitude";
    public static final String EXTRA_STATE = "state";
    public static final String EXTRA_SAVED_URI = "saved_uri";
    public static final String EXTRA_SAVED_NAME = "saved_name";
    public static final String EXTRA_ERROR = "error";

    public static final int STATE_IDLE = 0;
    public static final int STATE_RECORDING = 1;
    public static final int STATE_PAUSED = 2;

    private static volatile int liveState = STATE_IDLE;
    private static volatile long liveElapsedMs = 0L;
    private static volatile String liveFileName = null;

    private MediaRecorder recorder;
    private File tempFile;
    private long startedAtElapsed;
    private long pausedAccumMs;
    private long pauseStartedAtElapsed;
    private Handler tickHandler;
    private Runnable tickRunnable;
    private PowerManager.WakeLock wakeLock;

    public static boolean isActive() {
        return liveState != STATE_IDLE;
    }

    public static int getState() {
        return liveState;
    }

    public static long getElapsedMs() {
        return liveElapsedMs;
    }

    @Nullable
    public static String getCurrentFileName() {
        return liveFileName;
    }

    @Override
    public void onCreate() {
        super.onCreate();
        createChannel();
        acquireWakeLock();
    }

    @Override
    public int onStartCommand(@Nullable Intent intent, int flags, int startId) {
        // The startForeground() promise must be kept even when the encoder later fails.
        startForegroundCompat();
        String action = intent == null ? null : intent.getAction();
        if (action == null) action = ACTION_START;
        switch (action) {
            case ACTION_START:
                startRecording(intent);
                break;
            case ACTION_TOGGLE_PAUSE:
                togglePause();
                break;
            case ACTION_STOP:
                stopRecording(true);
                break;
            case ACTION_DISCARD:
                stopRecording(false);
                break;
            default:
                stopSelf();
                break;
        }
        return START_NOT_STICKY;
    }

    @Nullable
    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public void onDestroy() {
        stopTicking();
        if (recorder != null) stopRecording(false);
        releaseWakeLock();
        super.onDestroy();
    }

    private void startRecording(@Nullable Intent intent) {
        if (recorder != null) {
            Log.w(TAG, "Start ignored: capture already running");
            return;
        }
        int bitrate = intent != null ? intent.getIntExtra(EXTRA_BITRATE, 128000) : 128000;
        int source = intent != null ? intent.getIntExtra(EXTRA_SOURCE, MediaRecorder.AudioSource.MIC)
                : MediaRecorder.AudioSource.MIC;
        boolean stereo = intent == null || intent.getBooleanExtra(EXTRA_STEREO, true);
        AudioLibrary.clearTemp(this);

        String timestamp = new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault()).format(new Date());
        String fileName = "FadMic_" + timestamp + "." + AudioLibrary.EXTENSION;
        tempFile = AudioLibrary.tempFile(this, fileName);

        MediaRecorder started = startEncoder(source, bitrate, stereo ? 2 : 1);
        if (started == null && stereo) {
            started = startEncoder(source, bitrate, 1);
        }
        if (started == null) {
            reportFailure(getString(R.string.fadmic_error_start_failed));
            return;
        }
        recorder = started;
        liveFileName = fileName;
        liveState = STATE_RECORDING;
        startedAtElapsed = SystemClock.elapsedRealtime();
        pausedAccumMs = 0L;
        liveElapsedMs = 0L;
        startTicking();
        broadcastTick();
    }

    @Nullable
    private MediaRecorder startEncoder(int source, int bitrate, int channels) {
        MediaRecorder candidate = newRecorder();
        try {
            candidate.setAudioSource(source);
            candidate.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4);
            candidate.setAudioEncoder(MediaRecorder.AudioEncoder.AAC);
            candidate.setAudioEncodingBitRate(bitrate);
            candidate.setAudioSamplingRate(DEFAULT_SAMPLE_RATE);
            candidate.setAudioChannels(channels);
            candidate.setOutputFile(tempFile.getAbsolutePath());
            candidate.prepare();
            candidate.start();
            return candidate;
        } catch (IOException | RuntimeException error) {
            Log.w(TAG, "Encoder start failed at " + channels + " channel(s)", error);
            releaseRecorder(candidate);
            return null;
        }
    }

    private void togglePause() {
        if (recorder == null) return;
        try {
            if (liveState == STATE_RECORDING) {
                recorder.pause();
                pauseStartedAtElapsed = SystemClock.elapsedRealtime();
                liveElapsedMs = currentElapsedMs();
                liveState = STATE_PAUSED;
            } else if (liveState == STATE_PAUSED) {
                recorder.resume();
                pausedAccumMs += SystemClock.elapsedRealtime() - pauseStartedAtElapsed;
                liveState = STATE_RECORDING;
            } else {
                return;
            }
        } catch (RuntimeException error) {
            Log.e(TAG, "Pause toggle failed", error);
            Toast.makeText(this, R.string.fadmic_error_pause_failed, Toast.LENGTH_SHORT).show();
            return;
        }
        updateNotification();
        broadcastTick();
    }

    private void stopRecording(boolean save) {
        stopTicking();
        MediaRecorder current = recorder;
        recorder = null;
        long elapsed = currentElapsedMs();
        liveElapsedMs = elapsed;
        String name = liveFileName;
        File file = tempFile;
        tempFile = null;
        liveFileName = null;
        liveState = STATE_IDLE;

        boolean encoded = true;
        if (current != null) {
            // stop() finalises the container; a paused recorder still needs it to keep earlier frames.
            try {
                current.stop();
            } catch (RuntimeException error) {
                Log.e(TAG, "Stop failed", error);
                encoded = false;
            }
            releaseRecorder(current);
        }

        NotificationManager manager = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        if (manager != null) manager.cancel(NOTIFICATION_ID);

        Intent done = new Intent(BROADCAST_DONE);
        done.putExtra(EXTRA_ELAPSED_MS, elapsed);
        if (save && encoded && file != null && file.length() > 0L) {
            Uri uri = AudioLibrary.publish(this, file, name);
            if (uri == null) {
                done.putExtra(EXTRA_ERROR, getString(R.string.fadmic_error_save_failed));
            } else {
                done.putExtra(EXTRA_SAVED_URI, uri.toString());
                done.putExtra(EXTRA_SAVED_NAME, name);
            }
        } else if (file != null && file.exists() && !file.delete()) {
            Log.w(TAG, "Unpublished recording left behind: " + file.getAbsolutePath());
        }
        LocalBroadcastManager.getInstance(this).sendBroadcast(done);
        stopSelf();
    }

    private long currentElapsedMs() {
        long endAt = liveState == STATE_PAUSED ? pauseStartedAtElapsed : SystemClock.elapsedRealtime();
        return Math.max(0L, endAt - startedAtElapsed - pausedAccumMs);
    }

    private void startTicking() {
        tickHandler = new Handler(Looper.getMainLooper());
        tickRunnable = new Runnable() {
            @Override
            public void run() {
                if (recorder == null) return;
                liveElapsedMs = currentElapsedMs();
                Intent tick = new Intent(BROADCAST_TICK);
                tick.putExtra(EXTRA_ELAPSED_MS, liveElapsedMs);
                tick.putExtra(EXTRA_AMPLITUDE, readAmplitude());
                tick.putExtra(EXTRA_STATE, liveState);
                LocalBroadcastManager.getInstance(AudioRecorderService.this).sendBroadcast(tick);
                updateNotification();
                tickHandler.postDelayed(this, TICK_INTERVAL_MS);
            }
        };
        tickHandler.postDelayed(tickRunnable, TICK_INTERVAL_MS);
    }

    private void stopTicking() {
        if (tickHandler != null && tickRunnable != null) tickHandler.removeCallbacks(tickRunnable);
        tickHandler = null;
        tickRunnable = null;
    }

    private int readAmplitude() {
        try {
            return recorder == null ? 0 : recorder.getMaxAmplitude();
        } catch (RuntimeException error) {
            return -1;
        }
    }

    private void broadcastTick() {
        Intent tick = new Intent(BROADCAST_TICK);
        tick.putExtra(EXTRA_ELAPSED_MS, currentElapsedMs());
        tick.putExtra(EXTRA_AMPLITUDE, readAmplitude());
        tick.putExtra(EXTRA_STATE, liveState);
        LocalBroadcastManager.getInstance(this).sendBroadcast(tick);
    }

    private void reportFailure(String message) {
        liveState = STATE_IDLE;
        liveFileName = null;
        stopTicking();
        NotificationManager manager = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        if (manager != null) manager.cancel(NOTIFICATION_ID);
        Intent done = new Intent(BROADCAST_DONE);
        done.putExtra(EXTRA_ERROR, message);
        LocalBroadcastManager.getInstance(this).sendBroadcast(done);
        Toast.makeText(this, message, Toast.LENGTH_LONG).show();
        stopSelf();
    }

    private void updateNotification() {
        NotificationManager manager = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        if (manager != null) manager.notify(NOTIFICATION_ID, buildNotification());
    }

    private Notification buildNotification() {
        int pendingFlags = PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE;
        Intent openApp = new Intent(this, MainActivity.class).setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent contentIntent = PendingIntent.getActivity(this, 100, openApp, pendingFlags);
        PendingIntent toggleIntent = PendingIntent.getService(this, 101,
                new Intent(this, AudioRecorderService.class).setAction(ACTION_TOGGLE_PAUSE), pendingFlags);
        PendingIntent stopIntent = PendingIntent.getService(this, 102,
                new Intent(this, AudioRecorderService.class).setAction(ACTION_STOP), pendingFlags);
        PendingIntent discardIntent = PendingIntent.getService(this, 103,
                new Intent(this, AudioRecorderService.class).setAction(ACTION_DISCARD), pendingFlags);

        boolean paused = liveState == STATE_PAUSED;
        String caption = AudioLibrary.formatDuration(liveElapsedMs)
                + (liveFileName == null ? "" : " · " + liveFileName);

        return new NotificationCompat.Builder(this, CHANNEL_ID)
                .setContentTitle(getString(paused ? R.string.fadmic_notification_paused
                        : R.string.fadmic_notification_recording))
                .setContentText(caption)
                .setSmallIcon(R.drawable.ic_mic)
                .setOngoing(true)
                .setSilent(true)
                .setShowWhen(false)
                .setContentIntent(contentIntent)
                .addAction(paused ? R.drawable.ic_play : R.drawable.ic_pause,
                        getString(paused ? R.string.fadmic_action_resume : R.string.fadmic_action_pause),
                        toggleIntent)
                .addAction(R.drawable.ic_stop, getString(R.string.fadmic_action_save_stop), stopIntent)
                .addAction(R.drawable.ic_delete, getString(R.string.fadmic_action_discard), discardIntent)
                .build();
    }

    private void startForegroundCompat() {
        Notification notification = buildNotification();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE);
        } else {
            startForeground(NOTIFICATION_ID, notification);
        }
    }

    private void createChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return;
        NotificationManager manager = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        if (manager == null || manager.getNotificationChannel(CHANNEL_ID) != null) return;
        NotificationChannel channel = new NotificationChannel(CHANNEL_ID,
                getString(R.string.fadmic_channel_name), NotificationManager.IMPORTANCE_LOW);
        channel.setShowBadge(false);
        channel.setSound(null, null);
        manager.createNotificationChannel(channel);
    }

    private MediaRecorder newRecorder() {
        if (Build.VERSION.SDK_INT >= 31) return new MediaRecorder(this);
        return new MediaRecorder();
    }

    private void releaseRecorder(MediaRecorder target) {
        if (target == null) return;
        try {
            target.reset();
            target.release();
        } catch (RuntimeException ignored) {
            // Recorder may already be released after a failed start.
        }
    }

    private void acquireWakeLock() {
        if (wakeLock != null) return;
        PowerManager manager = (PowerManager) getSystemService(Context.POWER_SERVICE);
        if (manager == null) return;
        wakeLock = manager.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "FadMic:audio");
        wakeLock.setReferenceCounted(false);
        if (!wakeLock.isHeld()) wakeLock.acquire(12 * 60 * 60 * 1000L);
    }

    private void releaseWakeLock() {
        if (wakeLock != null && wakeLock.isHeld()) {
            try {
                wakeLock.release();
            } catch (RuntimeException ignored) {
                // The lock also expires on its own timeout.
            }
        }
        wakeLock = null;
    }
}
