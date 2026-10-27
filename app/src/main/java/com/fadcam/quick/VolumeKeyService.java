package com.fadcam.quick;

import android.accessibilityservice.AccessibilityService;
import android.content.Intent;
import android.util.Log;
import android.view.KeyEvent;
import android.view.accessibility.AccessibilityEvent;
import com.fadcam.RecordingStartActivity;
import com.fadcam.RecordingStopActivity;
import com.fadcam.SharedPreferencesManager;

/** Opt-in hardware shortcuts. Does not inspect windows, text or accessibility events. */
public final class VolumeKeyService extends AccessibilityService {
    private long lastAction;

    public static boolean isShortcut(KeyEvent event, boolean enabled) {
        return enabled && (event.getKeyCode() == KeyEvent.KEYCODE_VOLUME_UP
                || event.getKeyCode() == KeyEvent.KEYCODE_VOLUME_DOWN);
    }

    @Override protected boolean onKeyEvent(KeyEvent event) {
        String action = CameraProfiles.preferences(this).getString("volume_action", "off");
        if (!isShortcut(event, !"off".equals(action))) return false;
        if (event.getAction() != KeyEvent.ACTION_DOWN || event.getRepeatCount() != 0) return true;
        long now = android.os.SystemClock.elapsedRealtime();
        if (now - lastAction < 1200) return true;
        lastAction = now;
        try {
            if ("photo".equals(action)) {
                startActivity(new Intent(this, PhotoActivity.class)
                        .putExtra("auto_capture", true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            } else {
                startActivity(new Intent(this, HardwareActionActivity.class)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            }
        } catch (RuntimeException error) {
            Log.e("VolumeKeyService", "Hardware shortcut failed", error);
        }
        return true;
    }

    @Override public void onAccessibilityEvent(AccessibilityEvent event) {}
    @Override public void onInterrupt() {}
}
