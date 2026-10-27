package com.fadcam.ui;

import android.Manifest;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.media.MediaPlayer;
import android.media.MediaRecorder;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.format.DateFormat;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.SeekBar;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;
import androidx.localbroadcastmanager.content.LocalBroadcastManager;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.viewpager2.widget.ViewPager2;

import com.fadcam.R;
import com.fadcam.audio.AudioLibrary;
import com.fadcam.audio.AudioRecorderService;
import com.fadcam.quick.CameraProfiles;
import com.fadcam.ui.components.ModeSwitcherComponent;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.switchmaterial.SwitchMaterial;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;

/** FadMic tab: microphone-only recording with its own library and playback. */
public class FadMicHomeFragment extends Fragment {

    private static final String TAG = "FadMicHomeFragment";
    private static final int PERMISSION_REQUEST = 4401;
    private static final int MAX_AMPLITUDE = 32767;
    private static final int[] BITRATES = {64000, 96000, 128000, 192000, 256000};
    private static final int[] SOURCES = {
            MediaRecorder.AudioSource.MIC,
            MediaRecorder.AudioSource.CAMCORDER,
            MediaRecorder.AudioSource.VOICE_COMMUNICATION,
            MediaRecorder.AudioSource.VOICE_RECOGNITION
    };

    private final Handler uiHandler = new Handler(Looper.getMainLooper());
    private final List<AudioLibrary.Item> items = new ArrayList<>();
    private final Runnable progressTicker = new Runnable() {
        @Override
        public void run() {
            MediaPlayer current = player;
            String uri = playingUri;
            if (current == null || uri == null) return;
            try {
                adapter.bindProgress(uri, current.getCurrentPosition(), current.getDuration());
            } catch (RuntimeException error) {
                return;
            }
            uiHandler.postDelayed(this, 500L);
        }
    };

    private SharedPreferences prefs;
    private ModeSwitcherComponent modeSwitcher;
    private AudioAdapter adapter;

    private TextView tvTimer;
    private TextView tvStatus;
    private TextView tvFooter;
    private TextView tvEmpty;
    private ProgressBar levelBar;
    private MaterialButton btnRecord;
    private MaterialButton btnPause;
    private MaterialButton btnDiscard;
    private View secondaryActions;
    private View optionsBlock;
    private Spinner spinnerBitrate;
    private Spinner spinnerSource;
    private SwitchMaterial checkStereo;
    private RecyclerView micList;

    @Nullable
    private MediaPlayer player;
    @Nullable
    private String playingUri;
    @Nullable
    private String pausedUri;
    private int pausedPosition;
    private boolean levelMeterSupported = true;

    private final BroadcastReceiver tickReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            renderRecorderState(
                    intent.getIntExtra(AudioRecorderService.EXTRA_STATE, AudioRecorderService.STATE_IDLE),
                    intent.getLongExtra(AudioRecorderService.EXTRA_ELAPSED_MS, 0L),
                    intent.getIntExtra(AudioRecorderService.EXTRA_AMPLITUDE, 0));
        }
    };

    private final BroadcastReceiver doneReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            String error = intent.getStringExtra(AudioRecorderService.EXTRA_ERROR);
            String saved = intent.getStringExtra(AudioRecorderService.EXTRA_SAVED_NAME);
            if (!isAdded()) return;
            if (error != null) {
                Toast.makeText(requireContext(), error, Toast.LENGTH_LONG).show();
            } else if (saved != null) {
                Toast.makeText(requireContext(), getString(R.string.fadmic_saved, saved),
                        Toast.LENGTH_SHORT).show();
            } else {
                Toast.makeText(requireContext(), R.string.fadmic_discarded, Toast.LENGTH_SHORT).show();
            }
            renderRecorderState(AudioRecorderService.STATE_IDLE, 0L, 0);
            reloadLibrary();
        }
    };

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
            @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_fadmic_home, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        prefs = CameraProfiles.preferences(requireContext());

        ImageView hamburger = view.findViewById(R.id.btnHamburgerMenu);
        if (hamburger != null) {
            hamburger.setOnClickListener(v -> HomeSidebarFragment.newInstance()
                    .show(getParentFragmentManager(), "HomeSidebar"));
        }

        modeSwitcher = new ModeSwitcherComponent(requireContext());
        modeSwitcher.setListener(mode -> recreateHomePage());
        modeSwitcher.initialize(view);

        tvTimer = view.findViewById(R.id.tvMicTimer);
        tvStatus = view.findViewById(R.id.tvMicStatus);
        tvFooter = view.findViewById(R.id.tvMicFooter);
        tvEmpty = view.findViewById(R.id.tvMicEmpty);
        levelBar = view.findViewById(R.id.micLevelBar);
        btnRecord = view.findViewById(R.id.btnMicRecord);
        btnPause = view.findViewById(R.id.btnMicPause);
        btnDiscard = view.findViewById(R.id.btnMicDiscard);
        secondaryActions = view.findViewById(R.id.rowSecondaryActions);
        optionsBlock = view.findViewById(R.id.options_block);
        spinnerBitrate = view.findViewById(R.id.spinnerMicBitrate);
        spinnerSource = view.findViewById(R.id.spinnerMicSource);
        checkStereo = view.findViewById(R.id.checkMicStereo);

        String[] bitrateLabels = new String[BITRATES.length];
        for (int i = 0; i < BITRATES.length; i++) {
            bitrateLabels[i] = getString(R.string.fadmic_bitrate_format, BITRATES[i] / 1000);
        }
        bindSpinner(spinnerBitrate, bitrateLabels, prefs.getInt("mic_bitrate_index", 2));
        bindSpinner(spinnerSource, new String[]{
                getString(R.string.fadmic_source_mic),
                getString(R.string.fadmic_source_camcorder),
                getString(R.string.fadmic_source_voice_communication),
                getString(R.string.fadmic_source_voice_recognition)
        }, prefs.getInt("mic_source_index", 0));
        checkStereo.setChecked(prefs.getBoolean("mic_stereo", true));

        spinnerBitrate.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(android.widget.AdapterView<?> parent, View v, int position, long id) {
                prefs.edit().putInt("mic_bitrate_index", position).apply();
            }

            @Override
            public void onNothingSelected(android.widget.AdapterView<?> parent) {
            }
        });
        spinnerSource.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(android.widget.AdapterView<?> parent, View v, int position, long id) {
                prefs.edit().putInt("mic_source_index", position).apply();
            }

            @Override
            public void onNothingSelected(android.widget.AdapterView<?> parent) {
            }
        });
        checkStereo.setOnCheckedChangeListener((buttonView, isChecked) ->
                prefs.edit().putBoolean("mic_stereo", isChecked).apply());

        btnRecord.setOnClickListener(v -> {
            if (AudioRecorderService.isActive()) {
                sendServiceAction(AudioRecorderService.ACTION_STOP);
            } else {
                startWithPermission();
            }
        });
        btnPause.setOnClickListener(v -> sendServiceAction(AudioRecorderService.ACTION_TOGGLE_PAUSE));
        btnDiscard.setOnClickListener(v -> sendServiceAction(AudioRecorderService.ACTION_DISCARD));

        micList = view.findViewById(R.id.micList);
        adapter = new AudioAdapter();
        micList.setLayoutManager(new LinearLayoutManager(requireContext()));
        micList.setAdapter(adapter);

        renderRecorderState(AudioRecorderService.getState(), AudioRecorderService.getElapsedMs(), 0);
        reloadLibrary();
    }

    @Override
    public void onResume() {
        super.onResume();
        IntentFilter tick = new IntentFilter(AudioRecorderService.BROADCAST_TICK);
        IntentFilter done = new IntentFilter(AudioRecorderService.BROADCAST_DONE);
        LocalBroadcastManager.getInstance(requireContext()).registerReceiver(tickReceiver, tick);
        LocalBroadcastManager.getInstance(requireContext()).registerReceiver(doneReceiver, done);
        renderRecorderState(AudioRecorderService.getState(), AudioRecorderService.getElapsedMs(), 0);
    }

    @Override
    public void onPause() {
        LocalBroadcastManager.getInstance(requireContext()).unregisterReceiver(tickReceiver);
        LocalBroadcastManager.getInstance(requireContext()).unregisterReceiver(doneReceiver);
        stopPlayback();
        super.onPause();
    }

    @Override
    public void onDestroyView() {
        releasePlayer();
        modeSwitcher = null;
        super.onDestroyView();
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions,
            @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode != PERMISSION_REQUEST) return;
        if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
            startRecording();
        } else {
            Toast.makeText(requireContext(), R.string.fadmic_need_permission, Toast.LENGTH_LONG).show();
        }
    }

    private void startWithPermission() {
        if (ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.RECORD_AUDIO)
                != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, PERMISSION_REQUEST);
            return;
        }
        startRecording();
    }

    private void startRecording() {
        Intent intent = new Intent(requireContext(), AudioRecorderService.class)
                .setAction(AudioRecorderService.ACTION_START)
                .putExtra(AudioRecorderService.EXTRA_BITRATE, BITRATES[clampIndex(
                        spinnerBitrate.getSelectedItemPosition(), BITRATES.length)])
                .putExtra(AudioRecorderService.EXTRA_SOURCE, SOURCES[clampIndex(
                        spinnerSource.getSelectedItemPosition(), SOURCES.length)])
                .putExtra(AudioRecorderService.EXTRA_STEREO, checkStereo.isChecked());
        ContextCompat.startForegroundService(requireContext(), intent);
    }

    private void sendServiceAction(String action) {
        if (!AudioRecorderService.isActive()) return;
        ContextCompat.startForegroundService(requireContext(),
                new Intent(requireContext(), AudioRecorderService.class).setAction(action));
    }

    private void renderRecorderState(int state, long elapsedMs, int amplitude) {
        if (!isAdded()) return;
        boolean active = state != AudioRecorderService.STATE_IDLE;
        boolean paused = state == AudioRecorderService.STATE_PAUSED;
        tvTimer.setText(active ? AudioLibrary.formatDuration(elapsedMs) : "00:00");
        tvStatus.setText(paused ? R.string.fadmic_status_paused
                : active ? R.string.fadmic_status_recording : R.string.fadmic_status_idle);
        tvStatus.setTextColor(ContextCompat.getColor(requireContext(),
                active ? R.color.redPastel : R.color.gray500));
        btnRecord.setText(active ? R.string.fadmic_action_save_stop : R.string.fadmic_action_start);
        btnRecord.setIconResource(active ? R.drawable.ic_stop : R.drawable.ic_mic);
        secondaryActions.setVisibility(active ? View.VISIBLE : View.GONE);
        btnPause.setText(paused ? R.string.fadmic_action_resume : R.string.fadmic_action_pause);
        btnPause.setIconResource(paused ? R.drawable.ic_play : R.drawable.ic_pause);
        optionsBlock.setVisibility(active ? View.GONE : View.VISIBLE);
        setControlsEnabled(!active);

        if (!active) {
            levelBar.setProgress(0);
            levelBar.setVisibility(View.INVISIBLE);
            return;
        }
        if (amplitude < 0) {
            if (levelMeterSupported) {
                levelMeterSupported = false;
                levelBar.setVisibility(View.INVISIBLE);
            }
            return;
        }
        levelBar.setVisibility(View.VISIBLE);
        levelBar.setProgress((int) Math.round(100 * Math.min(1.0,
                Math.sqrt(amplitude / (double) MAX_AMPLITUDE))));
    }

    private void setControlsEnabled(boolean enabled) {
        spinnerBitrate.setEnabled(enabled);
        spinnerSource.setEnabled(enabled);
        checkStereo.setEnabled(enabled);
    }

    private void bindSpinner(Spinner spinner, String[] values, int selectedIndex) {
        ArrayAdapter<String> arrayAdapter = new ArrayAdapter<>(requireContext(),
                android.R.layout.simple_spinner_item, values);
        arrayAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        spinner.setAdapter(arrayAdapter);
        spinner.setSelection(clampIndex(selectedIndex, values.length));
    }

    private static int clampIndex(int index, int size) {
        if (index < 0) return 0;
        return index >= size ? size - 1 : index;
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

    private void reloadLibrary() {
        Context context = requireContext().getApplicationContext();
        new Thread(() -> {
            final List<AudioLibrary.Item> loaded = AudioLibrary.list(context);
            uiHandler.post(() -> {
                if (!isAdded()) return;
                items.clear();
                items.addAll(loaded);
                adapter.notifyDataSetChanged();
                tvEmpty.setVisibility(items.isEmpty() ? View.VISIBLE : View.GONE);
                long total = 0L;
                for (AudioLibrary.Item item : items) total += item.durationMs;
                tvFooter.setText(getString(R.string.fadmic_footer_count,
                        items.size(), AudioLibrary.formatDuration(total)));
            });
        }, "FadMicLibraryLoad").start();
    }

    private void togglePlayback(AudioLibrary.Item item) {
        String uri = item.uri.toString();
        if (uri.equals(playingUri)) {
            stopPlayback();
            return;
        }
        if (uri.equals(pausedUri) && player != null) {
            try {
                player.seekTo(pausedPosition);
                player.start();
                playingUri = pausedUri;
                pausedUri = null;
                adapter.notifyDataSetChanged();
                uiHandler.post(progressTicker);
            } catch (RuntimeException error) {
                stopPlayback();
            }
            return;
        }
        releasePlayer();
        try {
            player = new MediaPlayer();
            player.setDataSource(requireContext(), item.uri);
            player.setOnPreparedListener(ready -> {
                ready.start();
                playingUri = uri;
                adapter.notifyDataSetChanged();
                uiHandler.post(progressTicker);
            });
            player.setOnCompletionListener(completed -> stopPlayback());
            player.setOnErrorListener((mediaPlayer, what, extra) -> {
                stopPlayback();
                if (isAdded()) {
                    Toast.makeText(requireContext(), R.string.fadmic_error_start_failed,
                            Toast.LENGTH_SHORT).show();
                }
                return true;
            });
            player.prepareAsync();
        } catch (IOException | RuntimeException error) {
            Log.e(TAG, "Playback setup failed", error);
            releasePlayer();
            if (isAdded()) {
                Toast.makeText(requireContext(), R.string.fadmic_error_start_failed,
                        Toast.LENGTH_SHORT).show();
            }
        }
    }

    private void stopPlayback() {
        MediaPlayer current = player;
        String uri = playingUri;
        if (current != null && uri != null) {
            try {
                pausedPosition = current.getCurrentPosition();
                current.pause();
            } catch (RuntimeException ignored) {
                pausedPosition = 0;
            }
            pausedUri = uri;
        }
        playingUri = null;
        uiHandler.removeCallbacks(progressTicker);
        adapter.notifyItemRangeChanged(0, items.size());
    }

    private void releasePlayer() {
        uiHandler.removeCallbacks(progressTicker);
        playingUri = null;
        pausedUri = null;
        pausedPosition = 0;
        if (player != null) {
            try {
                player.reset();
                player.release();
            } catch (RuntimeException ignored) {
                // Player may already be released by the system.
            }
            player = null;
        }
    }

    private void promptRename(AudioLibrary.Item item) {
        EditText input = new EditText(requireContext());
        String current = item.name;
        int dot = current.lastIndexOf('.');
        input.setText(dot > 0 ? current.substring(0, dot) : current);
        input.setSelection(input.getText().length());
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.fadmic_rename_title)
                .setView(input)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(android.R.string.ok, (dialog, which) -> {
                    String name = input.getText().toString().trim();
                    if (name.isEmpty()) return;
                    Context context = requireContext().getApplicationContext();
                    new Thread(() -> {
                        boolean done = AudioLibrary.rename(context, item, name);
                        uiHandler.post(() -> {
                            if (!isAdded()) return;
                            if (!done) {
                                Toast.makeText(requireContext(), R.string.fadmic_rename_failed,
                                        Toast.LENGTH_SHORT).show();
                            }
                            reloadLibrary();
                        });
                    }, "FadMicRename").start();
                })
                .show();
    }

    private void confirmDelete(AudioLibrary.Item item) {
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.fadmic_delete_title)
                .setMessage(getString(R.string.fadmic_delete_message, item.name))
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.fadmic_action_delete, (dialog, which) -> {
                    if (item.uri.toString().equals(playingUri) || item.uri.toString().equals(pausedUri)) {
                        releasePlayer();
                    }
                    Context context = requireContext().getApplicationContext();
                    new Thread(() -> {
                        boolean done = AudioLibrary.delete(context, item);
                        uiHandler.post(() -> {
                            if (!isAdded()) return;
                            if (!done) {
                                Toast.makeText(requireContext(), R.string.fadmic_delete_failed,
                                        Toast.LENGTH_SHORT).show();
                            }
                            reloadLibrary();
                        });
                    }, "FadMicDelete").start();
                })
                .show();
    }

    private String formatMeta(AudioLibrary.Item item) {
        String date = DateFormat.getDateFormat(requireContext()).format(
                new java.util.Date(item.dateMillis));
        return date + " · " + AudioLibrary.formatDuration(item.durationMs) + " · "
                + AudioLibrary.formatSize(item.sizeBytes);
    }

    private final class AudioAdapter extends RecyclerView.Adapter<AudioAdapter.Holder> {

        @NonNull
        @Override
        public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            return new Holder(LayoutInflater.from(parent.getContext())
                    .inflate(R.layout.item_audio_recording, parent, false));
        }

        @Override
        public void onBindViewHolder(@NonNull Holder holder, int position) {
            AudioLibrary.Item item = items.get(position);
            String uri = item.uri.toString();
            holder.boundItem = item;
            holder.name.setText(item.name);
            holder.meta.setText(formatMeta(item));
            boolean isPlaying = uri.equals(playingUri);
            boolean isPaused = uri.equals(pausedUri);
            holder.play.setImageResource(isPlaying ? R.drawable.ic_pause : R.drawable.ic_play);
            holder.play.setColorFilter(ContextCompat.getColor(requireContext(),
                    isPlaying ? R.color.green : R.color.gray500));
            holder.seek.setVisibility(isPlaying || isPaused ? View.VISIBLE : View.GONE);
            if (!isPlaying) {
                int duration = item.durationMs > 0 ? (int) item.durationMs : 0;
                holder.seek.setMax(duration > 0 ? duration : 100);
                holder.seek.setProgress(isPaused ? pausedPosition : 0);
            }
            holder.row.setOnClickListener(v -> togglePlayback(item));
            holder.play.setOnClickListener(v -> togglePlayback(item));
            holder.rename.setOnClickListener(v -> promptRename(item));
            holder.delete.setOnClickListener(v -> confirmDelete(item));
        }

        @Override
        public int getItemCount() {
            return items.size();
        }

        void bindProgress(String uri, int positionMs, int durationMs) {
            if (micList == null) return;
            for (int i = 0; i < items.size(); i++) {
                if (!items.get(i).uri.toString().equals(uri)) continue;
                RecyclerView.ViewHolder holder = micList.findViewHolderForAdapterPosition(i);
                if (holder instanceof Holder) {
                    Holder audioHolder = (Holder) holder;
                    audioHolder.seek.setMax(durationMs > 0 ? durationMs : 100);
                    audioHolder.seek.setProgress(positionMs);
                }
                return;
            }
        }

        private final class Holder extends RecyclerView.ViewHolder {
            final View row;
            final ImageButton play;
            final TextView name;
            final TextView meta;
            final ImageButton rename;
            final ImageButton delete;
            final SeekBar seek;
            AudioLibrary.Item boundItem;

            Holder(@NonNull View itemView) {
                super(itemView);
                row = itemView;
                play = itemView.findViewById(R.id.btnAudioPlay);
                name = itemView.findViewById(R.id.tvAudioName);
                meta = itemView.findViewById(R.id.tvAudioMeta);
                rename = itemView.findViewById(R.id.btnAudioRename);
                delete = itemView.findViewById(R.id.btnAudioDelete);
                int mutedIcon = ContextCompat.getColor(itemView.getContext(), R.color.gray500);
                rename.setColorFilter(mutedIcon);
                delete.setColorFilter(mutedIcon);
                seek = itemView.findViewById(R.id.seekAudio);
                seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                    @Override
                    public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) {
                        if (!fromUser || player == null || boundItem == null) return;
                        if (!boundItem.uri.toString().equals(playingUri)) return;
                        try {
                            player.seekTo(progress);
                        } catch (RuntimeException ignored) {
                            // Seek on a released player is a no-op.
                        }
                    }

                    @Override
                    public void onStartTrackingTouch(SeekBar bar) {
                    }

                    @Override
                    public void onStopTrackingTouch(SeekBar bar) {
                    }
                });
            }
        }
    }
}
