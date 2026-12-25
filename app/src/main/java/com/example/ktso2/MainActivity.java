package com.example.ktso2;

import android.Manifest;
import android.content.ContentValues;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.SystemClock;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.provider.MediaStore;
import android.provider.Settings;
import android.util.Log;
import android.view.View;
import android.widget.SeekBar;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.camera.core.Camera;
import androidx.camera.core.CameraSelector;
import androidx.camera.core.ImageAnalysis;
import androidx.camera.core.ImageCapture;
import androidx.camera.core.ImageCaptureException;
import androidx.camera.core.Preview;
import androidx.camera.lifecycle.ProcessCameraProvider;
import androidx.camera.mlkit.vision.MlKitAnalyzer;
import androidx.core.content.ContextCompat;

import com.google.android.material.snackbar.Snackbar;
import com.google.common.util.concurrent.ListenableFuture;
import com.google.mlkit.vision.barcode.BarcodeScanner;
import com.google.mlkit.vision.barcode.BarcodeScannerOptions;
import com.google.mlkit.vision.barcode.BarcodeScanning;
import com.google.mlkit.vision.barcode.common.Barcode;

import java.text.SimpleDateFormat;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;

import com.example.ktso2.databinding.ActivityMainBinding;

public class MainActivity extends AppCompatActivity implements SensorEventListener {
    private static final String TAG = "CameraLab";
    private static final float SHAKE_THRESHOLD_G = 2.5f;
    private static final long SHAKE_GAP_MS = 1000;

    private ActivityMainBinding binding;
    private ImageCapture imageCapture;
    private Camera camera;
    private CameraSelector selector = CameraSelector.DEFAULT_BACK_CAMERA;
    private BarcodeScanner scanner;
    private SensorManager sm;
    private long lastShake = 0;
    private Integer heading; // null nếu chưa có dữ liệu la bàn

    private final ActivityResultLauncher<String[]> requestPermissions =
            registerForActivityResult(new ActivityResultContracts.RequestMultiplePermissions(),
                    result -> {
                        if (hasPermissions()) startCamera();
                        else showPermissionDenied();
                    });

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityMainBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());
        sm = (SensorManager) getSystemService(SENSOR_SERVICE);
        scanner = BarcodeScanning.getClient(new BarcodeScannerOptions.Builder()
                .setBarcodeFormats(Barcode.FORMAT_QR_CODE).build());

        binding.btnCapture.setOnClickListener(v -> takePhoto());
        binding.btnSensor.setOnClickListener(v -> startActivity(new Intent(this, SensorActivity.class)));
        binding.btnSwitch.setOnClickListener(v -> {
            if (!hasPermissions()) { checkPermissions(); return; }
            selector = selector == CameraSelector.DEFAULT_BACK_CAMERA
                    ? CameraSelector.DEFAULT_FRONT_CAMERA : CameraSelector.DEFAULT_BACK_CAMERA;
            startCamera();
        });
        binding.btnTorch.setOnClickListener(v -> {
            if (camera == null || !camera.getCameraInfo().hasFlashUnit()) return;
            Integer state = camera.getCameraInfo().getTorchState().getValue();
            camera.getCameraControl().enableTorch(state == null || state != androidx.camera.core.TorchState.ON);
        });
        binding.seekZoom.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int progress, boolean fromUser) {
                if (camera != null) camera.getCameraControl().setLinearZoom(progress / 100f);
            }
            @Override public void onStartTrackingTouch(SeekBar s) { }
            @Override public void onStopTrackingTouch(SeekBar s) { }
        });

        if (!hasPermissions()) checkPermissions();
    }

    private String[] permissions() {
        return Build.VERSION.SDK_INT <= Build.VERSION_CODES.P
                ? new String[]{Manifest.permission.CAMERA, Manifest.permission.WRITE_EXTERNAL_STORAGE}
                : new String[]{Manifest.permission.CAMERA};
    }

    private boolean hasPermissions() {
        for (String p : permissions())
            if (ContextCompat.checkSelfPermission(this, p) != PackageManager.PERMISSION_GRANTED) return false;
        return true;
    }

    private void checkPermissions() {
        boolean explain = false;
        for (String p : permissions()) explain |= shouldShowRequestPermissionRationale(p);
        if (!explain) {
            requestPermissions.launch(permissions());
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle("Cần cấp quyền")
                .setMessage("Ứng dụng cần camera để chụp ảnh và quét mã (Android 9 trở xuống cần thêm quyền lưu ảnh).")
                .setPositiveButton("Đồng ý", (d, w) -> requestPermissions.launch(permissions()))
                .setNegativeButton("Huỷ", (d, w) -> showPermissionDenied())
                .show();
    }

    private void showPermissionDenied() {
        binding.btnCapture.setEnabled(false);
        Snackbar.make(binding.getRoot(), "Chưa đủ quyền để chụp ảnh", Snackbar.LENGTH_LONG)
                .setAction("Mở Cài đặt", v -> startActivity(new Intent(
                        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.fromParts("package", getPackageName(), null))))
                .show();
    }

    private void startCamera() {
        binding.btnCapture.setEnabled(true);
        ListenableFuture<ProcessCameraProvider> future = ProcessCameraProvider.getInstance(this);
        future.addListener(() -> {
            try {
                ProcessCameraProvider provider = future.get();
                Preview preview = new Preview.Builder().build();
                preview.setSurfaceProvider(binding.previewView.getSurfaceProvider());
                imageCapture = new ImageCapture.Builder()
                        .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY).build();

                ImageAnalysis analysis = new ImageAnalysis.Builder()
                        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST).build();
                analysis.setAnalyzer(ContextCompat.getMainExecutor(this), new MlKitAnalyzer(
                        Collections.singletonList(scanner), ImageAnalysis.COORDINATE_SYSTEM_ORIGINAL,
                        ContextCompat.getMainExecutor(this), result -> {
                    List<Barcode> codes = result.getValue(scanner);
                    if (codes != null && !codes.isEmpty() && codes.get(0).getRawValue() != null)
                        binding.tvQr.setText("QR: " + codes.get(0).getRawValue());
                }));

                provider.unbindAll();
                camera = provider.bindToLifecycle(this, selector, preview, imageCapture, analysis);
                binding.seekZoom.setProgress(0);
                binding.btnTorch.setVisibility(
                        camera.getCameraInfo().hasFlashUnit() ? View.VISIBLE : View.INVISIBLE);
            } catch (Exception e) {
                Log.e(TAG, "Không mở được camera", e);
                Toast.makeText(this, "Không mở được camera", Toast.LENGTH_SHORT).show();
            }
        }, ContextCompat.getMainExecutor(this));
    }

    private void takePhoto() {
        if (imageCapture == null || camera == null || !hasPermissions()) return;
        String name = "IMG_" + new SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.US).format(new Date());
        if (heading != null) {
            // camera trước nhìn ngược hướng camera sau
            int deg = selector == CameraSelector.DEFAULT_FRONT_CAMERA ? (heading + 180) % 360 : heading;
            name += "_" + deg + "deg_" + Compass.direction(deg);
        }
        ContentValues values = new ContentValues();
        values.put(MediaStore.MediaColumns.DISPLAY_NAME, name);
        values.put(MediaStore.MediaColumns.MIME_TYPE, "image/jpeg");
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q)
            values.put(MediaStore.MediaColumns.RELATIVE_PATH, "Pictures/CameraLab");

        ImageCapture.OutputFileOptions options = new ImageCapture.OutputFileOptions.Builder(
                getContentResolver(), MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values).build();
        String saved = name;
        imageCapture.takePicture(options, ContextCompat.getMainExecutor(this),
                new ImageCapture.OnImageSavedCallback() {
                    @Override public void onImageSaved(@NonNull ImageCapture.OutputFileResults r) {
                        Toast.makeText(MainActivity.this, "Đã lưu: " + saved, Toast.LENGTH_SHORT).show();
                    }
                    @Override public void onError(@NonNull ImageCaptureException e) {
                        Log.e(TAG, "Lỗi chụp ảnh: " + e.getImageCaptureError(), e);
                    }
                });
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (camera == null && hasPermissions()) startCamera();
        for (int type : new int[]{Sensor.TYPE_ACCELEROMETER, Sensor.TYPE_ROTATION_VECTOR}) {
            Sensor s = sm.getDefaultSensor(type);
            if (s != null) sm.registerListener(this, s, SensorManager.SENSOR_DELAY_UI);
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        sm.unregisterListener(this);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        scanner.close();
    }

    @Override
    public void onSensorChanged(SensorEvent e) {
        if (e.sensor.getType() == Sensor.TYPE_ROTATION_VECTOR) {
            heading = Compass.azimuth(e.values, true);
            return;
        }
        float x = e.values[0], y = e.values[1], z = e.values[2];
        double g = Math.sqrt(x * x + y * y + z * z) / SensorManager.GRAVITY_EARTH;
        long now = SystemClock.elapsedRealtime();
        if (g > SHAKE_THRESHOLD_G && now - lastShake > SHAKE_GAP_MS && camera != null) {
            lastShake = now;
            Vibrator vib = (Vibrator) getSystemService(VIBRATOR_SERVICE);
            if (vib != null) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
                    vib.vibrate(VibrationEffect.createOneShot(80, VibrationEffect.DEFAULT_AMPLITUDE));
                else vib.vibrate(80);
            }
            takePhoto();
        }
    }

    @Override
    public void onAccuracyChanged(Sensor sensor, int accuracy) { }
}