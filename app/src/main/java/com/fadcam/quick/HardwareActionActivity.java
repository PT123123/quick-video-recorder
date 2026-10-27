package com.fadcam.quick;

import android.Manifest;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.widget.Toast;
import androidx.appcompat.app.AppCompatActivity;

import com.fadcam.R;

/** Brief visible camera entry point for an explicitly pressed hardware shortcut. */
public final class HardwareActionActivity extends AppCompatActivity {
    private boolean handled;
    @Override protected void onCreate(Bundle state) {
        QuickTheme.apply(this);
        super.onCreate(state);
        setShowWhenLocked(true);
        setTurnScreenOn(true);
        setContentView(R.layout.activity_hardware_action);
    }

    @Override protected void onPostResume() {
        super.onPostResume();
        if (handled) return;
        handled = true;
        new Handler(Looper.getMainLooper()).postDelayed(this::performAction, 200);
    }

    private void performAction() {
        if (isFinishing() || isDestroyed()) return;
        try {
            if (checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED
                    || checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                Toast.makeText(this, R.string.quick_hardware_need_permissions, Toast.LENGTH_LONG).show();
            } else QuickActions.toggleRecording(this);
        } catch (RuntimeException error) {
            Log.e("HardwareAction", "Cannot perform recording shortcut", error);
            Toast.makeText(this, R.string.quick_hardware_camera_failed, Toast.LENGTH_LONG).show();
        }
        new Handler(Looper.getMainLooper()).postDelayed(this::finish, 500);
    }
}
