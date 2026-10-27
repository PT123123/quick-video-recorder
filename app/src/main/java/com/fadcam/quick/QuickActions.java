package com.fadcam.quick;

import android.content.Context;
import android.content.Intent;
import com.fadcam.Constants;
import com.fadcam.SharedPreferencesManager;
import com.fadcam.services.RecordingService;

/** Explicit actions used by visible controls and user-enabled hardware shortcuts. */
public final class QuickActions {
    private QuickActions() {}

    public static void toggleRecording(Context context) {
        boolean active = SharedPreferencesManager.getInstance(context).isRecordingInProgress();
        Intent intent = new Intent(context, RecordingService.class).setAction(active
                ? Constants.INTENT_ACTION_STOP_RECORDING : Constants.INTENT_ACTION_START_RECORDING);
        if (active) context.startService(intent);
        else context.startForegroundService(intent);
    }

    public static void openPhoto(Context context) {
        context.startActivity(new Intent(context, PhotoActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
    }
}
