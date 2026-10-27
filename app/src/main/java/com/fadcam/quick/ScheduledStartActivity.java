package com.fadcam.quick;

import android.os.Bundle;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.fadcam.R;
import com.google.android.material.button.MaterialButton;

/** A user tap supplies camera foreground eligibility when standby was not armed. */
public final class ScheduledStartActivity extends AppCompatActivity {
    @Override protected void onCreate(Bundle state) {
        QuickTheme.apply(this);
        super.onCreate(state);
        setContentView(R.layout.activity_scheduled_start);
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.screenRoot), (view, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return insets;
        });
        ((MaterialButton) findViewById(R.id.btnStart))
                .setOnClickListener(v -> { ScheduleController.start(this); finish(); });
    }
}
