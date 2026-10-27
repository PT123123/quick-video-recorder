package com.fadcam.quick;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.util.Log;

public final class ScheduleReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context context, Intent intent) {
        try {
            if (ScheduleController.START.equals(intent.getAction())) ScheduleController.due(context);
            else if (ScheduleController.STOP.equals(intent.getAction())) {
                ScheduleController.stopIfCurrent(context, intent.getStringExtra("session"));
            } else if (Intent.ACTION_TIME_CHANGED.equals(intent.getAction())
                    || Intent.ACTION_TIMEZONE_CHANGED.equals(intent.getAction())) {
                ScheduleController.clockChanged(context);
            } else {
                ScheduleController.schedule(context);
                if (Intent.ACTION_BOOT_COMPLETED.equals(intent.getAction())
                        && CameraProfiles.preferences(context).getBoolean("schedule_enabled", false)) {
                    ScheduleController.notifyUser(context, "Schedule restored: open app to re-arm standby");
                }
            }
        } catch (RuntimeException error) {
            Log.e("ScheduleReceiver", "Could not restore or execute recording schedule", error);
            ScheduleController.notifyUser(context, "Schedule needs attention: open the app");
        }
    }
}
