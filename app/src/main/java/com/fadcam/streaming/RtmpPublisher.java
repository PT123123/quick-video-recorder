package com.fadcam.streaming;

import android.content.Context;
import android.util.Log;

import com.arthenica.ffmpegkit.FFmpegKit;
import com.arthenica.ffmpegkit.FFmpegKitConfig;
import com.arthenica.ffmpegkit.FFmpegSession;

import java.io.FileOutputStream;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Relays the recorder's fragmented MP4 byte stream to an RTMP/RTMPS ingest using stream copy. */
public final class RtmpPublisher {
    private static final String TAG = "RtmpPublisher";
    private static final RtmpPublisher INSTANCE = new RtmpPublisher();
    private final BlockingQueue<byte[]> queue = new ArrayBlockingQueue<>(5);
    private final ExecutorService writer = Executors.newSingleThreadExecutor();
    private volatile boolean running;
    private String pipe;
    private FFmpegSession session;

    public static RtmpPublisher getInstance() { return INSTANCE; }

    public synchronized void begin(Context context, String destination) {
        if (running || !isValidDestination(destination)) return;
        try {
            pipe = FFmpegKitConfig.registerNewFFmpegPipe(context.getApplicationContext());
            queue.clear();
            running = true;
            String safeUrl = destination.replace("'", "\\'");
            session = FFmpegKit.executeAsync("-hide_banner -loglevel warning -i " + pipe
                    + " -map 0:v:0 -map 0:a? -c copy -f flv '" + safeUrl + "'", completed -> {
                Log.i(TAG, "RTMP relay finished: " + completed.getState());
                running = false;
                queue.offer(new byte[0]);
            });
            final String activePipe = pipe;
            writer.execute(() -> writeQueue(activePipe));
        } catch (Exception e) {
            running = false;
            Log.e(TAG, "Could not start RTMP relay", e);
            closePipe();
        }
    }

    public void offer(byte[] bytes) {
        if (!running || bytes == null || bytes.length == 0) return;
        if (!queue.offer(bytes.clone())) {
            Log.w(TAG, "RTMP relay fell behind; stopping relay to protect recording");
            stop();
        }
    }

    public synchronized void stop() {
        if (!running && pipe == null) return;
        running = false;
        queue.clear();
        queue.offer(new byte[0]);
        FFmpegSession active = session;
        if (active != null) FFmpegKit.cancel(active.getSessionId());
        session = null;
    }

    public boolean isRunning() { return running; }

    public static boolean isValidDestination(String value) {
        if (value == null || value.length() > 2048 || value.contains("\n") || value.contains("\r")
                || value.contains("'") || value.contains("\\")) return false;
        return value.startsWith("rtmps://") || value.startsWith("rtmp://");
    }

    private void writeQueue(String activePipe) {
        try (FileOutputStream output = new FileOutputStream(activePipe)) {
            while (running) {
                byte[] bytes = queue.take();
                if (bytes.length == 0) break;
                output.write(bytes);
                output.flush();
            }
        } catch (Exception e) {
            if (running) Log.e(TAG, "RTMP relay pipe failed", e);
        } finally {
            synchronized (this) {
                if (pipe != null && pipe.equals(activePipe)) closePipe();
                running = false;
            }
        }
    }

    private void closePipe() {
        if (pipe != null) {
            FFmpegKitConfig.closeFFmpegPipe(pipe);
            pipe = null;
        }
    }
}
