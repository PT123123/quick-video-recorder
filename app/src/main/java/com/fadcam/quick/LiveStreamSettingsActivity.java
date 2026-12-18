package com.fadcam.quick;

import android.os.Bundle;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.fadcam.R;
import com.fadcam.streaming.RtmpPublisher;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.switchmaterial.SwitchMaterial;
import com.google.android.material.textfield.TextInputEditText;

/** Advanced, opt-in RTMP/RTMPS publishing configuration. */
public final class LiveStreamSettingsActivity extends AppCompatActivity {

    @Override protected void onCreate(Bundle state) {
        QuickTheme.apply(this);
        super.onCreate(state);
        setContentView(R.layout.activity_live_stream);
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.screenRoot), (view, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return insets;
        });
        findViewById(R.id.btnBack).setOnClickListener(v -> finish());
        TextInputEditText destination = findViewById(R.id.etDestination);
        SwitchMaterial enabled = findViewById(R.id.swEnabled);
        destination.setText(LiveStreamPreferences.destination(this));
        enabled.setChecked(LiveStreamPreferences.enabled(this));
        TextView relayState = findViewById(R.id.tvRelayState);
        relayState.setText(getString(RtmpPublisher.getInstance().isRunning()
                ? R.string.quick_stream_active : R.string.quick_stream_idle));
        MaterialButton save = findViewById(R.id.btnSave);
        save.setOnClickListener(v -> {
            String url = destination.getText().toString().trim();
            if (enabled.isChecked() && !RtmpPublisher.isValidDestination(url)) {
                Toast.makeText(this, R.string.quick_stream_bad_url, Toast.LENGTH_LONG).show();
                return;
            }
            LiveStreamPreferences.save(this, url, enabled.isChecked());
            Toast.makeText(this, R.string.quick_stream_saved, Toast.LENGTH_LONG).show();
            finish();
        });
    }
}
