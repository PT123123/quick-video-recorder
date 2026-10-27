package com.fadcam.quick;

import android.Manifest;
import android.app.DatePickerDialog;
import android.app.TimePickerDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.hardware.camera2.CameraAccessException;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraManager;
import android.hardware.camera2.CaptureRequest;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.util.Log;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.LinearLayout;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import com.fadcam.CameraType;
import com.fadcam.R;
import com.fadcam.SharedPreferencesManager;
import com.fadcam.services.RecordingService;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.switchmaterial.SwitchMaterial;
import com.google.android.material.textfield.TextInputEditText;
import java.text.DateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;

/** User-facing entry point for schedules, camera profiles, hardware buttons and editing. */
public final class QuickToolsActivity extends AppCompatActivity {
    private SharedPreferences prefs;
    private final Calendar selected = Calendar.getInstance();
    private TextView toolsLock;
    private TextView scheduleStatus;
    private MaterialButton date;
    private TextInputEditText duration;
    private SwitchMaterial repeat;
    private Spinner scheduleCamera;
    private LinearLayout profiles;
    private final Handler statusHandler = new Handler(Looper.getMainLooper());
    private final Runnable statusRefresh = new Runnable() {
        @Override public void run() { refreshStatus(); statusHandler.postDelayed(this, 1000); }
    };

    @Override protected void onCreate(Bundle state) {
        QuickTheme.apply(this);
        super.onCreate(state);
        prefs = CameraProfiles.preferences(this);
        selected.setTimeInMillis(state == null ? Math.max(System.currentTimeMillis() + 60000,
                prefs.getLong("schedule_at", 0)) : state.getLong("selected"));
        selected.set(Calendar.SECOND, 0); selected.set(Calendar.MILLISECOND, 0);
        setContentView(R.layout.activity_quick_tools);
        androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.screenRoot), (view, insets) -> {
            androidx.core.graphics.Insets bars = insets.getInsets(
                    androidx.core.view.WindowInsetsCompat.Type.systemBars());
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return insets;
        });
        findViewById(R.id.btnBack).setOnClickListener(v -> finish());
        toolsLock = findViewById(R.id.tvToolsLock);
        findViewById(R.id.rowPhoto).setOnClickListener(v ->
                startActivity(new Intent(this, PhotoActivity.class)));
        findViewById(R.id.rowTrim).setOnClickListener(v ->
                startActivity(new Intent(this, TrimActivity.class)));
        findViewById(R.id.rowStream).setOnClickListener(v ->
                startActivity(new Intent(this, LiveStreamSettingsActivity.class)));
        addScheduleControls(state);
        addHardwareControls();
        addCameraControls();
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 50);
    }

    private void addScheduleControls(Bundle state) {
        date = findViewById(R.id.btnScheduleDate);
        date.setText(DateFormat.getDateTimeInstance().format(selected.getTime()));
        date.setOnClickListener(v -> pickDate());
        duration = findViewById(R.id.etDuration);
        duration.setText(String.valueOf(prefs.getLong("schedule_duration", 60000) / 1000));
        repeat = findViewById(R.id.swDaily);
        repeat.setChecked(prefs.getBoolean("schedule_daily", false));
        scheduleCamera = findViewById(R.id.spScheduleCamera);
        fill(scheduleCamera, new String[]{getString(R.string.quick_camera_back),
                getString(R.string.quick_camera_front)},
                "FRONT".equals(prefs.getString("schedule_camera", "BACK")) ? 1 : 0, ignored -> { });
        ((MaterialButton) findViewById(R.id.btnAlarms)).setOnClickListener(v -> requestAlarms());
        ((MaterialButton) findViewById(R.id.btnSaveSchedule)).setOnClickListener(v -> saveSchedule(false));
        ((MaterialButton) findViewById(R.id.btnArmStandby)).setOnClickListener(v -> saveSchedule(true));
        ((MaterialButton) findViewById(R.id.btnCancelSchedule)).setOnClickListener(v -> {
            ScheduleController.cancel(this); refreshStatus();
        });
        scheduleStatus = findViewById(R.id.tvScheduleStatus);
        if (state != null) {
            duration.setText(state.getString("duration", "60"));
            repeat.setChecked(state.getBoolean("repeat"));
            scheduleCamera.setSelection(state.getInt("camera", 0));
        }
    }

    private void pickDate() {
        new DatePickerDialog(this, (view, year, month, day) -> {
            selected.set(year, month, day);
            new TimePickerDialog(this, (clock, hour, minute) -> {
                selected.set(Calendar.HOUR_OF_DAY, hour); selected.set(Calendar.MINUTE, minute);
                date.setText(DateFormat.getDateTimeInstance().format(selected.getTime()));
            }, selected.get(Calendar.HOUR_OF_DAY), selected.get(Calendar.MINUTE), true).show();
        }, selected.get(Calendar.YEAR), selected.get(Calendar.MONTH), selected.get(Calendar.DAY_OF_MONTH)).show();
    }

    private void requestAlarms() {
        if (Build.VERSION.SDK_INT >= 31 && !ScheduleController.canSchedule(this)) {
            startActivity(new Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                    Uri.parse("package:" + getPackageName())));
        } else toast(getString(R.string.quick_alarms_allowed));
    }

    private void saveSchedule(boolean arm) {
        if (!haveRecordingPermissions()) return;
        if (!ScheduleController.canSchedule(this)) { requestAlarms(); return; }
        try {
            long seconds = Long.parseLong(duration.getText().toString().trim());
            if (seconds < 1 || seconds > 86400) throw new IllegalArgumentException(getString(R.string.quick_duration_range));
            long when = selected.getTimeInMillis();
            if (when <= System.currentTimeMillis() && repeat.isChecked()) {
                when = ScheduleTime.nextDaily(System.currentTimeMillis(), selected.get(Calendar.HOUR_OF_DAY),
                        selected.get(Calendar.MINUTE), java.time.ZoneId.systemDefault());
            }
            if (when <= System.currentTimeMillis()) throw new IllegalArgumentException(getString(R.string.quick_future_time));
            prefs.edit().putLong("schedule_at", when).putLong("schedule_duration", seconds * 1000)
                    .putBoolean("schedule_daily", repeat.isChecked()).putBoolean("schedule_enabled", true)
                    .putInt("schedule_hour", selected.get(Calendar.HOUR_OF_DAY))
                    .putInt("schedule_minute", selected.get(Calendar.MINUTE))
                    .putString("schedule_camera", scheduleCamera.getSelectedItemPosition() == 1 ? "FRONT" : "BACK").apply();
            ScheduleController.schedule(this);
            if (arm) armStandby();
            refreshStatus();
        } catch (IllegalArgumentException | SecurityException error) { toast(error.getMessage()); }
    }

    private boolean haveRecordingPermissions() {
        List<String> missing = new ArrayList<>();
        for (String permission : new String[]{Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO}) {
            if (checkSelfPermission(permission) != PackageManager.PERMISSION_GRANTED) missing.add(permission);
        }
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) missing.add(Manifest.permission.POST_NOTIFICATIONS);
        if (missing.isEmpty()) return true;
        requestPermissions(missing.toArray(new String[0]), 51);
        toast(getString(R.string.quick_grant_then_save));
        return false;
    }

    private void armStandby() {
        startForegroundService(new Intent(this, RecordingService.class).setAction("com.fadcam.quick.ARM"));
    }

    private void addHardwareControls() {
        fill((Spinner) findViewById(R.id.spVolumeAction), new String[]{getString(R.string.quick_volume_normal),
                getString(R.string.quick_volume_record), getString(R.string.quick_volume_photo)},
                volumePosition(prefs.getString("volume_action", "off")), position ->
                prefs.edit().putString("volume_action",
                        new String[]{"off", "record", "photo"}[position]).apply());
        ((MaterialButton) findViewById(R.id.btnAccessibility)).setOnClickListener(v ->
                startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)));
    }

    private static int volumePosition(String saved) {
        return "record".equals(saved) ? 1 : "photo".equals(saved) ? 2 : 0;
    }

    private void addCameraControls() {
        Spinner lens = findViewById(R.id.spLens);
        profiles = findViewById(R.id.profiles);
        fill(lens, new String[]{getString(R.string.quick_lens_back), getString(R.string.quick_lens_front)},
                SharedPreferencesManager.getInstance(this).getCameraSelection() == CameraType.FRONT ? 1 : 0,
                position -> showProfiles(position == 1));
    }

    private void showProfiles(boolean front) {
        profiles.removeAllViews();
        try {
            CameraManager manager = getSystemService(CameraManager.class);
            String id = null;
            String selectedBack = SharedPreferencesManager.getInstance(this).getSelectedBackCameraId();
            for (String candidate : manager.getCameraIdList()) {
                Integer facing = manager.getCameraCharacteristics(candidate).get(CameraCharacteristics.LENS_FACING);
                if (facing != null && facing == (front ? CameraCharacteristics.LENS_FACING_FRONT : CameraCharacteristics.LENS_FACING_BACK)) {
                    if (id == null) id = candidate;
                    if (front || candidate.equals(selectedBack)) { id = candidate; break; }
                }
            }
            if (id == null) return;
            CameraCharacteristics camera = manager.getCameraCharacteristics(id);
            profileSpinner(R.string.quick_wb_title, "white_balance",
                    camera.get(CameraCharacteristics.CONTROL_AWB_AVAILABLE_MODES),
                    getResources().getStringArray(R.array.quick_wb_labels), 1);
            profileSpinner(R.string.quick_effect_title, "effect",
                    camera.get(CameraCharacteristics.CONTROL_AVAILABLE_EFFECTS),
                    getResources().getStringArray(R.array.quick_effect_labels), 0);
            SwitchMaterial night = (SwitchMaterial) getLayoutInflater()
                    .inflate(R.layout.item_quick_night_switch, profiles, false);
            boolean supported = CameraProfiles.supports(camera.get(CameraCharacteristics.CONTROL_AVAILABLE_SCENE_MODES),
                    CaptureRequest.CONTROL_SCENE_MODE_NIGHT);
            night.setText(getString(supported ? R.string.quick_night_scene : R.string.quick_night_scene_unavailable));
            night.setEnabled(supported);
            night.setChecked(supported && prefs.getBoolean("night", false));
            night.setOnCheckedChangeListener((view, checked) -> prefs.edit().putBoolean("night", checked).apply());
            profiles.addView(night);
        } catch (CameraAccessException | RuntimeException error) {
            Log.e("QuickTools", "Cannot read camera capabilities", error);
            toast(getString(R.string.quick_camera_caps_failed));
        }
    }

    /**
     * @param labels label for hardware mode index 1, because AWB OFF needs manual gains
     *               that this screen never exposes; every other list starts at mode 0.
     */
    private void profileSpinner(int title, String key, int[] modes, String[] labels, int fallback) {
        View row = getLayoutInflater().inflate(R.layout.item_quick_spinner_row, profiles, false);
        List<Integer> values = new ArrayList<>();
        List<String> names = new ArrayList<>();
        int offset = "white_balance".equals(key) ? 1 : 0;
        if (modes != null) for (int value : modes) {
            if (value < offset) continue;
            values.add(value);
            names.add(value - offset < labels.length ? labels[value - offset] : getString(R.string.quick_unavailable));
        }
        TextView label = row.findViewById(R.id.tvRowLabel);
        label.setText(title);
        if (values.isEmpty()) {
            label.setText(getString(title) + " — " + getString(R.string.quick_unavailable));
            row.findViewById(R.id.spRowValue).setVisibility(View.GONE);
            profiles.addView(row);
            return;
        }
        fill((Spinner) row.findViewById(R.id.spRowValue), names.toArray(new String[0]),
                Math.max(0, values.indexOf(prefs.getInt(key, fallback))),
                position -> prefs.edit().putInt(key, values.get(position)).apply());
        profiles.addView(row);
    }

    private void fill(Spinner spinner, String[] values, int selectedIndex,
                      java.util.function.IntConsumer onPick) {
        ArrayAdapter<String> adapter = new ArrayAdapter<>(this, android.R.layout.simple_spinner_item, values);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        spinner.setAdapter(adapter);
        spinner.setSelection(Math.min(selectedIndex, values.length - 1));
        spinner.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(android.widget.AdapterView<?> parent, View view, int position, long id) {
                onPick.accept(position);
            }
            @Override public void onNothingSelected(android.widget.AdapterView<?> parent) { }
        });
    }

    @Override public void onRequestPermissionsResult(int code, @NonNull String[] permissions,
            @NonNull int[] grants) {
        super.onRequestPermissionsResult(code, permissions, grants);
        if (code == 51 && grants.length > 0) {
            for (int grant : grants) {
                if (grant != PackageManager.PERMISSION_GRANTED) return;
            }
            toast(getString(R.string.quick_schedule_granted));
        }
    }

    private void toast(String message) { Toast.makeText(this, message, Toast.LENGTH_LONG).show(); }

    private void refreshStatus() {
        if (scheduleStatus == null) return;
        if (toolsLock != null) toolsLock.setVisibility(SharedPreferencesManager.getInstance(this)
                .isRecordingInProgress() ? View.VISIBLE : View.GONE);
        String when = prefs.getBoolean("schedule_enabled", false) ? DateFormat.getDateTimeInstance().format(
                new java.util.Date(prefs.getLong("schedule_at", 0))) : getString(R.string.quick_schedule_off);
        String standby = getString(R.string.quick_standby_state) + " · "
                + getString(RecordingService.isQuickStandbyArmed() ? R.string.quick_standby_on : R.string.quick_standby_off);
        scheduleStatus.setText(when + "\n" + standby);
    }

    @Override protected void onResume() { super.onResume(); statusHandler.post(statusRefresh); }
    @Override protected void onPause() { statusHandler.removeCallbacks(statusRefresh); super.onPause(); }
    @Override protected void onSaveInstanceState(@NonNull Bundle state) {
        state.putLong("selected", selected.getTimeInMillis()); super.onSaveInstanceState(state);
        state.putString("duration", duration.getText().toString());
        state.putBoolean("repeat", repeat.isChecked());
        state.putInt("camera", scheduleCamera.getSelectedItemPosition());
    }
}
