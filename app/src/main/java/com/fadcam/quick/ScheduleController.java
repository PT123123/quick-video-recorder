package com.fadcam.quick;

import android.Manifest;
import android.app.AlarmManager;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.SystemClock;
import android.util.Log;
import androidx.core.app.NotificationCompat;
import com.fadcam.Constants;
import com.fadcam.R;
import com.fadcam.SharedPreferencesManager;
import com.fadcam.services.RecordingService;
import java.time.ZoneId;

/** One persisted upcoming schedule, optionally repeated at the same local time every day. */
public final class ScheduleController {
    public static final String START = "com.fadcam.quick.SCHEDULE_START";
    public static final String STOP = "com.fadcam.quick.SCHEDULE_STOP";
    private static final String CHANNEL = "quick_schedules";
    private ScheduleController() {}

    private static PendingIntent alarmIntent(Context context, boolean stop, String token) {
        Intent intent = new Intent(context, ScheduleReceiver.class).setAction(stop ? STOP : START);
        if (token != null) intent.putExtra("session", token);
        return PendingIntent.getBroadcast(context, stop ? 3102 : 3101, intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    public static boolean canSchedule(Context context) {
        return Build.VERSION.SDK_INT < 31
                || context.getSystemService(AlarmManager.class).canScheduleExactAlarms();
    }

    public static void schedule(Context context) {
        SharedPreferences prefs = CameraProfiles.preferences(context);
        if (!prefs.getBoolean("schedule_enabled", false) || !canSchedule(context)) return;
        long when = prefs.getLong("schedule_at", 0);
        if (when <= System.currentTimeMillis()) {
            if (!prefs.getBoolean("schedule_daily", false)) {
                prefs.edit().putBoolean("schedule_enabled", false).apply();
                notifyUser(context, context.getString(R.string.quick_schedule_due));
                return;
            }
            when = nextDaily(context);
            prefs.edit().putLong("schedule_at", when).apply();
        }
        context.getSystemService(AlarmManager.class).setExactAndAllowWhileIdle(
                AlarmManager.RTC_WAKEUP, when, alarmIntent(context, false, null));
    }

    private static long nextDaily(Context context) {
        SharedPreferences prefs = CameraProfiles.preferences(context);
        return ScheduleTime.nextDaily(System.currentTimeMillis(), prefs.getInt("schedule_hour", 0),
                prefs.getInt("schedule_minute", 0), ZoneId.systemDefault());
    }

    public static void clockChanged(Context context) {
        SharedPreferences prefs = CameraProfiles.preferences(context);
        if (prefs.getBoolean("schedule_enabled", false) && prefs.getBoolean("schedule_daily", false)) {
            prefs.edit().putLong("schedule_at", nextDaily(context)).apply();
        }
        schedule(context);
    }

    public static void cancel(Context context) {
        CameraProfiles.preferences(context).edit().putBoolean("schedule_enabled", false).apply();
        context.getSystemService(AlarmManager.class).cancel(alarmIntent(context, false, null));
        if (RecordingService.isQuickStandbyArmed()) context.startService(
                new Intent(context, RecordingService.class).setAction("com.fadcam.quick.DISARM"));
    }

    public static void due(Context context) {
        SharedPreferences prefs = CameraProfiles.preferences(context);
        // Ignore stale broadcasts after a schedule was replaced or its clock moved backwards.
        if (!SchedulePolicy.isDue(prefs.getBoolean("schedule_enabled", false),
                prefs.getLong("schedule_at", 0), System.currentTimeMillis())) return;
        boolean daily = prefs.getBoolean("schedule_daily", false);
        prefs.edit().putBoolean("schedule_enabled", daily).apply();
        if (daily) {
            prefs.edit().putLong("schedule_at", nextDaily(context)).apply();
            schedule(context);
        }
        if (Build.VERSION.SDK_INT <= 29 || RecordingService.isQuickStandbyArmed()) {
            start(context);
        } else {
            notifyUser(context, context.getString(R.string.quick_schedule_due));
        }
    }

    public static void start(Context context) {
        if (SharedPreferencesManager.getInstance(context).isRecordingInProgress()) {
            notifyUser(context, "Schedule skipped: another recording is active");
            return;
        }
        if (context.checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED
                || context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            notifyUser(context, "Open the app and grant camera and microphone permissions");
            return;
        }
        SharedPreferences prefs = CameraProfiles.preferences(context);
        context.getSharedPreferences(Constants.PREFS_NAME, Context.MODE_PRIVATE).edit()
                .putString(Constants.PREF_CAMERA_SELECTION, prefs.getString("schedule_camera", "BACK")).apply();
        Intent start = new Intent(context, RecordingService.class)
                .setAction(Constants.INTENT_ACTION_START_RECORDING)
                .putExtra("quick_duration_ms", prefs.getLong("schedule_duration", 60000));
        try {
            context.startForegroundService(start);
        } catch (RuntimeException error) {
            Log.e("ScheduleController", "Scheduled camera start was rejected", error);
            notifyUser(context, context.getString(R.string.quick_schedule_due));
        }
    }

    public static void armStop(Context context, long duration) {
        String token = java.util.UUID.randomUUID().toString();
        CameraProfiles.preferences(context).edit().putString("active_session", token).apply();
        AlarmManager alarms = context.getSystemService(AlarmManager.class);
        PendingIntent intent = alarmIntent(context, true, token);
        long end = SystemClock.elapsedRealtime() + duration;
        if (canSchedule(context)) alarms.setExactAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, end, intent);
        else alarms.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, end, intent);
    }

    public static void clearStop(Context context) {
        CameraProfiles.preferences(context).edit().remove("active_session").apply();
        context.getSystemService(AlarmManager.class).cancel(alarmIntent(context, true, null));
    }

    public static void stopIfCurrent(Context context, String token) {
        String active = CameraProfiles.preferences(context).getString("active_session", "");
        if (!SchedulePolicy.ownsStop(token, active)) return;
        if (SharedPreferencesManager.getInstance(context).isRecordingInProgress()) {
            context.startService(new Intent(context, RecordingService.class)
                    .setAction(Constants.INTENT_ACTION_STOP_RECORDING));
        }
        clearStop(context);
    }

    public static void notifyUser(Context context, String message) {
        NotificationManager manager = context.getSystemService(NotificationManager.class);
        manager.createNotificationChannel(new NotificationChannel(CHANNEL,
                context.getString(R.string.quick_schedule_channel), NotificationManager.IMPORTANCE_HIGH));
        PendingIntent launch = PendingIntent.getActivity(context, 3103,
                new Intent(context, ScheduledStartActivity.class),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        manager.notify(3103, new NotificationCompat.Builder(context, CHANNEL)
                .setSmallIcon(android.R.drawable.ic_menu_camera).setContentTitle(message)
                .setContentText("Tap to open scheduled recording controls")
                .setContentIntent(launch).setAutoCancel(true).build());
    }
}
