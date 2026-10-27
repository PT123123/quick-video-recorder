package com.fadcam.quick;

import android.content.Context;
import android.content.SharedPreferences;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CaptureRequest;

/** Camera preferences shared by video and still capture, checked against each lens. */
public final class CameraProfiles {
    private CameraProfiles() {}

    public static SharedPreferences preferences(Context context) {
        return context.getSharedPreferences("quick_tools", Context.MODE_PRIVATE);
    }

    public static boolean supports(int[] modes, int value) {
        if (modes != null) for (int mode : modes) if (mode == value) return true;
        return false;
    }

    public static void apply(Context context, CaptureRequest.Builder builder,
            CameraCharacteristics camera, boolean highSpeed) {
        if (camera == null) return;
        SharedPreferences prefs = preferences(context);
        int white = prefs.getInt("white_balance", CaptureRequest.CONTROL_AWB_MODE_AUTO);
        if (supports(camera.get(CameraCharacteristics.CONTROL_AWB_AVAILABLE_MODES), white)) {
            builder.set(CaptureRequest.CONTROL_AWB_MODE, white);
        }
        int effect = prefs.getInt("effect", CaptureRequest.CONTROL_EFFECT_MODE_OFF);
        if (supports(camera.get(CameraCharacteristics.CONTROL_AVAILABLE_EFFECTS), effect)) {
            builder.set(CaptureRequest.CONTROL_EFFECT_MODE, effect);
        }
        boolean night = prefs.getBoolean("night", false) && !highSpeed;
        if (night && supports(camera.get(CameraCharacteristics.CONTROL_AVAILABLE_SCENE_MODES),
                CaptureRequest.CONTROL_SCENE_MODE_NIGHT)) {
            builder.set(CaptureRequest.CONTROL_MODE, CaptureRequest.CONTROL_MODE_USE_SCENE_MODE);
            builder.set(CaptureRequest.CONTROL_SCENE_MODE, CaptureRequest.CONTROL_SCENE_MODE_NIGHT);
        }
    }
}
