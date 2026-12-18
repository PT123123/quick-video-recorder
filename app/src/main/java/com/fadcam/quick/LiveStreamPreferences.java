package com.fadcam.quick;

import android.content.Context;
import android.content.SharedPreferences;

/** RTMP/RTMPS relay settings, shared by the FadLive tab and the recording pipeline. */
public final class LiveStreamPreferences {
    public static final String FILE = "quick_live_stream";
    private static final String KEY_DESTINATION = "destination";
    private static final String KEY_ENABLED = "enabled";

    private LiveStreamPreferences() { }

    public static SharedPreferences of(Context context) {
        return context.getSharedPreferences(FILE, Context.MODE_PRIVATE);
    }

    public static String destination(Context context) {
        return of(context).getString(KEY_DESTINATION, "");
    }

    public static boolean enabled(Context context) {
        return of(context).getBoolean(KEY_ENABLED, false);
    }

    public static void save(Context context, String destination, boolean enabled) {
        of(context).edit()
                .putString(KEY_DESTINATION, destination)
                .putBoolean(KEY_ENABLED, enabled)
                .apply();
    }
}
