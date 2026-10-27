package com.fadcam.ui;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

import com.fadcam.R;

/**
 * Editor entry point. Precise and lossless video clipping are provided by TrimActivity.
 */
public class FaditorMiniFragment extends BaseFragment {
    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        View view = inflater.inflate(R.layout.fragment_faditor_mini, container, false);
        android.widget.LinearLayout actions = view.findViewById(R.id.quick_editor_actions);
        if (actions != null) {
            android.widget.Button trim = new android.widget.Button(requireContext());
            trim.setText("Trim video / 裁剪录像");
            trim.setOnClickListener(v -> startActivity(new android.content.Intent(requireContext(),
                    com.fadcam.quick.TrimActivity.class)));
            actions.addView(trim);
        }
        android.widget.TextView subtitle = view.findViewById(R.id.faditor_subtitle);
        if (subtitle != null) subtitle.setText("Lossless trimming / 无损视频裁剪");
        return view;
    }

    @Override
    public void onResume() {
        super.onResume();
        // Keep same UX as RemoteFragment: show a brief toast
        // The trimming action is available immediately from this tab.
    }
}
