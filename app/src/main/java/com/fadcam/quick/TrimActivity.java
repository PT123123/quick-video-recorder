package com.fadcam.quick;

import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.Toast;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import com.fadcam.R;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.switchmaterial.SwitchMaterial;
import com.google.android.material.textfield.TextInputEditText;
import java.util.Locale;

/** Lossless MP4 clipping. The original file is never modified. */
public final class TrimActivity extends AppCompatActivity {
    private Uri selected;
    private TextInputEditText start;
    private TextInputEditText end;
    private android.widget.TextView status;
    private android.widget.TextView sourceLabel;
    private android.widget.VideoView preview;
    private boolean initializeRange;
    private SwitchMaterial lossless;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable refresh = new Runnable() {
        @Override public void run() {
            status.setText(CameraProfiles.preferences(TrimActivity.this).getString("trim_status",
                    getString(R.string.quick_trim_ready)));
            handler.postDelayed(this, 1000);
        }
    };
    private final ActivityResultLauncher<String[]> picker = registerForActivityResult(
            new ActivityResultContracts.OpenDocument(), uri -> {
                if (uri == null) return;
                selected = uri;
                try {
                    getContentResolver().takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION);
                } catch (SecurityException error) {
                    android.util.Log.w("QuickTrim", "Provider did not grant persistent access", error);
                }
                initializeRange = true;
                showSource();
                Toast.makeText(this, R.string.quick_video_selected, Toast.LENGTH_SHORT).show();
            });

    @Override protected void onCreate(Bundle state) {
        QuickTheme.apply(this);
        super.onCreate(state);
        selected = getIntent().getData();
        if (state != null && state.getString("uri") != null) selected = Uri.parse(state.getString("uri"));
        setContentView(R.layout.activity_trim);
        findViewById(R.id.btnBack).setOnClickListener(v -> finish());
        start = findViewById(R.id.etStart);
        end = findViewById(R.id.etEnd);
        lossless = findViewById(R.id.swLossless);
        status = findViewById(R.id.tvTrimStatus);
        sourceLabel = findViewById(R.id.tvSource);
        ((MaterialButton) findViewById(R.id.btnChoose)).setOnClickListener(v -> picker.launch(new String[]{"video/*"}));
        preview = findViewById(R.id.trimPreview);
        android.widget.MediaController controls = new android.widget.MediaController(this);
        controls.setAnchorView(preview);
        preview.setMediaController(controls);
        preview.setOnPreparedListener(player -> {
            if (initializeRange) {
                start.setText("0");
                end.setText(String.format(Locale.US, "%.3f", player.getDuration() / 1000.0));
                initializeRange = false;
            }
        });
        preview.setOnErrorListener((player, what, extra) -> {
            Toast.makeText(this, R.string.quick_trim_preview_failed, Toast.LENGTH_LONG).show();
            return true;
        });
        ((MaterialButton) findViewById(R.id.btnExport)).setOnClickListener(v -> export());
        ((MaterialButton) findViewById(R.id.btnCancelExport)).setOnClickListener(v ->
                startService(new Intent(this, TrimService.class).setAction("cancel")));
        if (state != null) {
            start.setText(state.getString("start", "0"));
            end.setText(state.getString("end", "10"));
            lossless.setChecked(state.getBoolean("lossless", false));
        }
        initializeRange = state == null;
        if (selected != null) showSource();
        applyBarInsets(findViewById(R.id.trim_header), true);
        applyBarInsets(findViewById(R.id.footer_bar), false);
    }

    /** Keeps the title bar and the status line clear of the system bars in gesture and 3-button layouts. */
    private void applyBarInsets(View target, boolean top) {
        androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(target, (view, insets) -> {
            androidx.core.graphics.Insets bars = insets.getInsets(
                    androidx.core.view.WindowInsetsCompat.Type.systemBars());
            view.setPadding(bars.left, top ? bars.top + view.getPaddingTop() : view.getPaddingTop(),
                    bars.right, top ? view.getPaddingBottom() : view.getPaddingBottom() + bars.bottom);
            return insets;
        });
    }

    private void showSource() {
        sourceLabel.setText(selected.getLastPathSegment());
        preview.setVideoURI(selected);
        preview.seekTo(1);
    }

    private void export() {
        try {
            double from = Double.parseDouble(start.getText().toString().trim());
            double to = Double.parseDouble(end.getText().toString().trim());
            if (selected == null || !ClipRange.isValid(from, to, Double.MAX_VALUE)) {
                throw new IllegalArgumentException(getString(R.string.quick_trim_invalid));
            }
            startForegroundService(new Intent(this, TrimService.class).setData(selected)
                    .putExtra("start", from).putExtra("end", to).putExtra("lossless", lossless.isChecked()));
        } catch (IllegalArgumentException error) {
            Toast.makeText(this, error.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    @Override protected void onResume() { super.onResume(); handler.post(refresh); }
    @Override protected void onPause() { handler.removeCallbacks(refresh); preview.pause(); super.onPause(); }
    @Override protected void onDestroy() { preview.stopPlayback(); super.onDestroy(); }
    @Override protected void onSaveInstanceState(Bundle state) {
        if (selected != null) state.putString("uri", selected.toString());
        state.putString("start", start.getText().toString());
        state.putString("end", end.getText().toString());
        state.putBoolean("lossless", lossless.isChecked());
        super.onSaveInstanceState(state);
    }
}
