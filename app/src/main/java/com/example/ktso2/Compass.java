package com.example.ktso2;

import android.hardware.SensorManager;

final class Compass {
    private static final String[] DIRS = {"N", "NE", "E", "SE", "S", "SW", "W", "NW"};

    /** upright = true: hướng camera sau khi cầm máy dựng đứng; false: hướng đỉnh máy khi đặt nằm. */
    static int azimuth(float[] rotationVector, boolean upright) {
        float[] r = new float[9], out = new float[9], o = new float[3];
        SensorManager.getRotationMatrixFromVector(r, rotationVector);
        if (upright) SensorManager.remapCoordinateSystem(r, SensorManager.AXIS_X, SensorManager.AXIS_Z, out);
        SensorManager.getOrientation(upright ? out : r, o);
        return ((int) Math.round(Math.toDegrees(o[0])) + 360) % 360;
    }

    static String direction(int deg) {
        return DIRS[(int) Math.round(deg / 45.0) % 8];
    }
}

