package com.example.ktso2;

import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.os.Bundle;

import androidx.appcompat.app.AppCompatActivity;

import java.util.Locale;

import com.example.ktso2.databinding.ActivitySensorBinding;

public class SensorActivity extends AppCompatActivity implements SensorEventListener {
    private ActivitySensorBinding binding;
    private SensorManager sm;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivitySensorBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());
        sm = (SensorManager) getSystemService(SENSOR_SERVICE);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (!listen(Sensor.TYPE_ACCELEROMETER)) binding.tvXyz.setText("Máy không có gia tốc kế");
        if (!listen(Sensor.TYPE_LIGHT)) binding.tvLight.setText("Máy không có cảm biến ánh sáng");
        if (!listen(Sensor.TYPE_ROTATION_VECTOR)) binding.tvHeading.setText("Máy không hỗ trợ la bàn");
    }

    private boolean listen(int type) {
        Sensor s = sm.getDefaultSensor(type);
        return s != null && sm.registerListener(this, s, SensorManager.SENSOR_DELAY_UI);
    }

    @Override
    protected void onPause() {
        super.onPause();
        sm.unregisterListener(this);
    }

    @Override
    public void onSensorChanged(SensorEvent e) {
        int type = e.sensor.getType();
        if (type == Sensor.TYPE_ACCELEROMETER) {
            binding.tvXyz.setText(String.format(Locale.US, "x=%.2f  y=%.2f  z=%.2f",
                    e.values[0], e.values[1], e.values[2]));
        } else if (type == Sensor.TYPE_LIGHT) {
            binding.tvLight.setText(String.format(Locale.US, "Độ sáng: %.0f lx", e.values[0]));
        } else if (type == Sensor.TYPE_ROTATION_VECTOR) {
            int deg = Compass.azimuth(e.values, false);
            binding.tvHeading.setText(deg + "° " + Compass.direction(deg));
            binding.tvNeedle.setRotation(-deg);
        }
    }

    @Override
    public void onAccuracyChanged(Sensor sensor, int accuracy) { }
}

