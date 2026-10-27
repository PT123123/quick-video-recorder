package com.fadcam.quick;

import android.Manifest;
import android.content.ContentValues;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.SurfaceTexture;
import android.hardware.camera2.CameraAccessException;
import android.hardware.camera2.CameraCaptureSession;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraDevice;
import android.hardware.camera2.CameraManager;
import android.hardware.camera2.CaptureRequest;
import android.media.Image;
import android.media.ImageReader;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.HandlerThread;
import android.provider.MediaStore;
import android.util.Log;
import android.util.Size;
import android.view.Surface;
import android.view.TextureView;
import android.view.View;
import android.widget.TextView;
import android.widget.Toast;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import com.fadcam.R;
import com.fadcam.SharedPreferencesManager;
import com.google.android.material.button.MaterialButton;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.util.Arrays;
import java.util.Comparator;

/** Standalone JPEG camera. Never tries to steal the lens from an active video recording. */
public final class PhotoActivity extends AppCompatActivity implements TextureView.SurfaceTextureListener {
    private TextureView preview;
    private HandlerThread thread;
    private Handler handler;
    private CameraDevice camera;
    private CameraCaptureSession session;
    private ImageReader reader;
    private Surface previewSurface;
    private CameraCharacteristics characteristics;
    private boolean front;
    private volatile boolean resumed;
    private volatile boolean capturing;
    private MaterialButton shutter;
    private TextView status;
    private boolean opening;
    private volatile int cameraGeneration;

    @Override protected void onCreate(Bundle state) {
        QuickTheme.apply(this);
        super.onCreate(state);
        if (getIntent().getBooleanExtra("auto_capture", false)) {
            setShowWhenLocked(true);
            setTurnScreenOn(true);
        }
        front = state != null && state.getBoolean("front");
        setContentView(R.layout.activity_photo);
        preview = findViewById(R.id.photoPreview);
        preview.setSurfaceTextureListener(this);
        shutter = findViewById(R.id.btnShutter);
        shutter.setOnClickListener(v -> capture());
        status = findViewById(R.id.tvPhotoStatus);
        findViewById(R.id.btnSwitchCamera).setOnClickListener(v -> {
            if (!capturing) { front = !front; closeCamera(); openCamera(); }
        });
        findViewById(R.id.btnPhotoClose).setOnClickListener(v -> finish());
        androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.photo_root), (view, insets) -> {
            androidx.core.graphics.Insets bars = insets.getInsets(
                    androidx.core.view.WindowInsetsCompat.Type.systemBars());
            float density = getResources().getDisplayMetrics().density;
            int gap = (int) (12 * density);
            View controls = view.findViewById(R.id.photo_controls);
            controls.setPadding(bars.left, gap, bars.right, gap + bars.bottom);
            insetAt(view.findViewById(R.id.btnPhotoClose), gap + bars.left, gap + bars.top);
            insetAt(view.findViewById(R.id.tvPhotoStatus), gap, gap + bars.top);
            return insets;
        });
    }

    private static void insetAt(View target, int left, int top) {
        android.view.ViewGroup.MarginLayoutParams p =
                (android.view.ViewGroup.MarginLayoutParams) target.getLayoutParams();
        p.leftMargin = left;
        p.topMargin = top;
        target.requestLayout();
    }

    @Override protected void onResume() {
        super.onResume();
        resumed = true;
        thread = new HandlerThread("QuickPhoto");
        thread.start();
        handler = new Handler(thread.getLooper());
        if (checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.CAMERA}, 41);
        } else if (preview.isAvailable()) openCamera();
    }

    @Override public void onRequestPermissionsResult(int code, @NonNull String[] permissions,
            @NonNull int[] grants) {
        super.onRequestPermissionsResult(code, permissions, grants);
        if (code == 41 && grants.length > 0 && grants[0] == PackageManager.PERMISSION_GRANTED) {
            if (preview.isAvailable()) openCamera();
        } else if (code == 41) message(getString(R.string.quick_photo_permission));
    }

    private void openCamera() {
        if (!resumed || camera != null || opening || !preview.isAvailable()) return;
        if (SharedPreferencesManager.getInstance(this).isRecordingInProgress()) {
            message(getString(R.string.quick_tools_camera_locked));
            return;
        }
        if (checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) return;
        try {
            CameraManager manager = getSystemService(CameraManager.class);
            String id = findCamera(manager);
            if (id == null) { message(getString(R.string.quick_photo_no_camera)); return; }
            characteristics = manager.getCameraCharacteristics(id);
            Size[] sizes = characteristics.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
                    .getOutputSizes(android.graphics.ImageFormat.JPEG);
            Size size = Arrays.stream(sizes).filter(s -> (long) s.getWidth() * s.getHeight() <= 16000000)
                    .max(Comparator.comparingLong(s -> (long) s.getWidth() * s.getHeight())).orElse(sizes[0]);
            reader = ImageReader.newInstance(size.getWidth(), size.getHeight(), android.graphics.ImageFormat.JPEG, 2);
            reader.setOnImageAvailableListener(this::saveImage, handler);
            opening = true;
            manager.openCamera(id, cameraCallback(cameraGeneration), handler);
        } catch (CameraAccessException | RuntimeException error) {
            opening = false; failure("Cannot open camera", error);
        }
    }

    private String findCamera(CameraManager manager) throws CameraAccessException {
        if (!front) {
            String saved = SharedPreferencesManager.getInstance(this).getSelectedBackCameraId();
            for (String id : manager.getCameraIdList()) {
                if (id.equals(saved)) return id;
            }
        }
        for (String id : manager.getCameraIdList()) {
            Integer facing = manager.getCameraCharacteristics(id).get(CameraCharacteristics.LENS_FACING);
            if (facing != null && facing == (front ? CameraCharacteristics.LENS_FACING_FRONT
                    : CameraCharacteristics.LENS_FACING_BACK)) return id;
        }
        return null;
    }

    private CameraDevice.StateCallback cameraCallback(int generation) {
        return new CameraDevice.StateCallback() {
        @Override public void onOpened(@NonNull CameraDevice device) {
            if (!resumed || generation != cameraGeneration) { device.close(); return; }
            opening = false;
            camera = device;
            createSession(generation);
        }
        @Override public void onDisconnected(@NonNull CameraDevice device) {
            device.close();
            if (generation == cameraGeneration) { opening = false; camera = null; }
            message(getString(R.string.quick_photo_disconnected));
        }
        @Override public void onError(@NonNull CameraDevice device, int error) {
            device.close();
            if (generation == cameraGeneration) { opening = false; camera = null; }
            message(getString(R.string.quick_photo_error) + ": " + error);
        }
        };
    }

    private void createSession(int generation) {
        try {
            SurfaceTexture texture = preview.getSurfaceTexture();
            if (texture == null || camera == null) return;
            Size[] choices = characteristics.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
                    .getOutputSizes(SurfaceTexture.class);
            Size size = Arrays.stream(choices).filter(s -> s.getWidth() <= 1920)
                    .max(Comparator.comparingLong(s -> (long) s.getWidth() * s.getHeight())).orElse(choices[0]);
            texture.setDefaultBufferSize(size.getWidth(), size.getHeight());
            previewSurface = new Surface(texture);
            camera.createCaptureSession(Arrays.asList(previewSurface, reader.getSurface()),
                    new CameraCaptureSession.StateCallback() {
                        @Override public void onConfigured(@NonNull CameraCaptureSession configured) {
                            if (!resumed || camera == null || generation != cameraGeneration) {
                                configured.close(); return;
                            }
                            session = configured;
                            startPreview();
                        }
                        @Override public void onConfigureFailed(@NonNull CameraCaptureSession failed) {
                            message(getString(R.string.quick_photo_preview_failed));
                        }
                    }, handler);
        } catch (CameraAccessException | RuntimeException error) { failure("Cannot create photo session", error); }
    }

    private void startPreview() {
        try {
            CaptureRequest.Builder request = camera.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW);
            request.addTarget(previewSurface);
            applyControls(request);
            session.setRepeatingRequest(request.build(), null, handler);
            if (getIntent().getBooleanExtra("auto_capture", false)) {
                getIntent().removeExtra("auto_capture");
                handler.postDelayed(this::capture, 1000);
            }
        } catch (CameraAccessException | RuntimeException error) { failure("Cannot start photo preview", error); }
    }

    private void applyControls(CaptureRequest.Builder request) {
        request.set(CaptureRequest.CONTROL_MODE, CaptureRequest.CONTROL_MODE_AUTO);
        int focus = CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE;
        if (CameraProfiles.supports(characteristics.get(CameraCharacteristics.CONTROL_AF_AVAILABLE_MODES), focus)) {
            request.set(CaptureRequest.CONTROL_AF_MODE, focus);
        }
        CameraProfiles.apply(this, request, characteristics, false);
    }

    private void capture() {
        if (capturing || camera == null || session == null || !resumed) return;
        capturing = true;
        runOnUiThread(() -> shutter.setEnabled(false));
        try {
            CaptureRequest.Builder request = camera.createCaptureRequest(CameraDevice.TEMPLATE_STILL_CAPTURE);
            request.addTarget(reader.getSurface());
            applyControls(request);
            int[] degrees = {0, 90, 180, 270};
            int rotation = degrees[getWindowManager().getDefaultDisplay().getRotation()];
            int sensor = characteristics.get(CameraCharacteristics.SENSOR_ORIENTATION);
            request.set(CaptureRequest.JPEG_ORIENTATION, (sensor + (front ? rotation : -rotation) + 360) % 360);
            session.capture(request.build(), new CameraCaptureSession.CaptureCallback() {
                @Override public void onCaptureFailed(@NonNull CameraCaptureSession s,
                        @NonNull CaptureRequest r, @NonNull android.hardware.camera2.CaptureFailure result) {
                    capturing = false;
                    runOnUiThread(() -> shutter.setEnabled(true));
                    message(getString(R.string.quick_photo_failed));
                }
            }, handler);
            message(getString(R.string.quick_photo_saving));
        } catch (CameraAccessException | RuntimeException error) {
            capturing = false;
            runOnUiThread(() -> shutter.setEnabled(true));
            failure("Photo capture failed", error);
        }
    }

    private void saveImage(ImageReader source) {
        try (Image image = source.acquireNextImage()) {
            if (image == null) return;
            ByteBuffer buffer = image.getPlanes()[0].getBuffer();
            byte[] bytes = new byte[buffer.remaining()];
            buffer.get(bytes);
            MediaFiles.save(this, bytes, "QVR_" + System.currentTimeMillis() + ".jpg", "image/jpeg");
            message(getString(R.string.quick_photo_saved));
        } catch (IOException | RuntimeException error) { failure("Cannot save photo", error); }
        finally {
            capturing = false;
            runOnUiThread(() -> shutter.setEnabled(true));
        }
    }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        if (intent.getBooleanExtra("auto_capture", false) && session != null) {
            intent.removeExtra("auto_capture"); capture();
        }
    }

    @Override public boolean onKeyDown(int code, android.view.KeyEvent event) {
        if (code == android.view.KeyEvent.KEYCODE_VOLUME_UP || code == android.view.KeyEvent.KEYCODE_VOLUME_DOWN) {
            if (event.getRepeatCount() == 0) capture();
            return true;
        }
        return super.onKeyDown(code, event);
    }

    private void closeCamera() {
        cameraGeneration++;
        opening = false;
        capturing = false;
        if (session != null) { session.close(); session = null; }
        if (camera != null) { camera.close(); camera = null; }
        if (reader != null) { reader.close(); reader = null; }
        if (previewSurface != null) { previewSurface.release(); previewSurface = null; }
    }

    @Override protected void onPause() {
        resumed = false;
        closeCamera();
        status.removeCallbacks(hideStatus);
        status.setVisibility(View.GONE);
        if (thread != null) thread.quitSafely();
        super.onPause();
    }
    @Override protected void onSaveInstanceState(@NonNull Bundle state) {
        state.putBoolean("front", front); super.onSaveInstanceState(state);
    }
    private void message(String text) {
        runOnUiThread(() -> {
            Toast.makeText(this, text, Toast.LENGTH_LONG).show();
            status.setText(text);
            status.removeCallbacks(hideStatus);
            status.setVisibility(View.VISIBLE);
            status.postDelayed(hideStatus, 2600);
        });
    }

    private final Runnable hideStatus = () -> status.setVisibility(View.GONE);
    private void failure(String text, Exception error) { Log.e("QuickPhoto", text, error); message(getString(R.string.quick_photo_internal_failed)); }
    @Override public void onSurfaceTextureAvailable(@NonNull SurfaceTexture s, int w, int h) { openCamera(); }
    @Override public void onSurfaceTextureSizeChanged(@NonNull SurfaceTexture s, int w, int h) {}
    @Override public boolean onSurfaceTextureDestroyed(@NonNull SurfaceTexture s) { closeCamera(); return true; }
    @Override public void onSurfaceTextureUpdated(@NonNull SurfaceTexture s) {}
}
