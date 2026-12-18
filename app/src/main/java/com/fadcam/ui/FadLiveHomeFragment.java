package com.fadcam.ui;

import android.os.Bundle;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;
import androidx.viewpager2.widget.ViewPager2;

import com.fadcam.R;
import com.fadcam.quick.LiveStreamPreferences;
import com.fadcam.streaming.RtmpPublisher;
import com.fadcam.ui.components.ModeSwitcherComponent;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.switchmaterial.SwitchMaterial;
import com.google.android.material.textfield.TextInputEditText;

/** FadLive tab: RTMP/RTMPS relay settings applied to the next camera recording. */
public class FadLiveHomeFragment extends Fragment {

    private static final String TAG = "FadLiveHomeFragment";

    private ModeSwitcherComponent modeSwitcher;
    private TextInputEditText destination;
    private SwitchMaterial enabled;
    private TextView relayState;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
            @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_fadlive_home, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        ImageView hamburger = view.findViewById(R.id.btnHamburgerMenu);
        if (hamburger != null) {
            hamburger.setOnClickListener(v -> HomeSidebarFragment.newInstance()
                    .show(getParentFragmentManager(), "HomeSidebar"));
        }

        modeSwitcher = new ModeSwitcherComponent(requireContext());
        modeSwitcher.setListener(mode -> recreateHomePage());
        modeSwitcher.initialize(view);

        destination = view.findViewById(R.id.etLiveDestination);
        enabled = view.findViewById(R.id.swLiveEnabled);
        relayState = view.findViewById(R.id.tvLiveRelayState);

        destination.setText(LiveStreamPreferences.destination(requireContext()));
        enabled.setChecked(LiveStreamPreferences.enabled(requireContext()));
        ((MaterialButton) view.findViewById(R.id.btnLiveSave)).setOnClickListener(v -> save());

        renderRelayState();
    }

    @Override
    public void onResume() {
        super.onResume();
        renderRelayState();
    }

    @Override
    public void onDestroyView() {
        modeSwitcher = null;
        super.onDestroyView();
    }

    private void save() {
        String url = destination.getText() == null ? "" : destination.getText().toString().trim();
        if (enabled.isChecked() && !RtmpPublisher.isValidDestination(url)) {
            Toast.makeText(requireContext(), R.string.quick_stream_bad_url, Toast.LENGTH_LONG).show();
            return;
        }
        LiveStreamPreferences.save(requireContext(), url, enabled.isChecked());
        Toast.makeText(requireContext(), R.string.quick_stream_saved, Toast.LENGTH_SHORT).show();
        renderRelayState();
    }

    private void renderRelayState() {
        if (relayState == null || !isAdded()) return;
        boolean running = RtmpPublisher.getInstance().isRunning();
        relayState.setText(running ? R.string.quick_stream_active : R.string.quick_stream_idle);
        relayState.setTextColor(ContextCompat.getColor(requireContext(),
                running ? R.color.redPastel : R.color.gray500));
    }

    private void recreateHomePage() {
        try {
            androidx.fragment.app.FragmentActivity activity = getActivity();
            if (activity == null) return;
            ViewPager2 pager = activity.findViewById(R.id.view_pager);
            if (pager == null || pager.getAdapter() == null) return;
            int position = pager.getCurrentItem();
            pager.setAdapter(pager.getAdapter());
            pager.setCurrentItem(position, false);
        } catch (RuntimeException error) {
            Log.e(TAG, "Mode switch refresh failed", error);
        }
    }
}
