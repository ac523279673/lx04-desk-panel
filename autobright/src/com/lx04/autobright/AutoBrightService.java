package com.lx04.autobright;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Intent;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.os.Build;
import android.os.IBinder;
import android.provider.Settings;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;

public class AutoBrightService extends Service implements SensorEventListener {

    private static final String TAG = "LX04AB";
    private static final String CH = "lx04ab";

    private SensorManager sm;
    private int lastWritten = -1;

    // 曲线：brightness = min + (lux - 1) * slope，clamp 到 [min, max]
    // 可用 files/autobright.cfg（格式 min:slope:base:max）覆盖，base 保留兼容
    private float minB = 190f;
    private float slope = 6f;
    private int maxB = 255;

    private final float[] win = new float[5];
    private int wi = 0;
    private int wc = 0;
    private long lastCfgLoad = 0L;

    @Override
    public void onCreate() {
        super.onCreate();
        startForeground(1, buildNotification());
        setAutoModeOff();
        loadCfg();
        sm = (SensorManager) getSystemService(SENSOR_SERVICE);
        if (sm != null) {
            Sensor light = sm.getDefaultSensor(Sensor.TYPE_LIGHT);
            if (light != null) {
                sm.registerListener(this, light, SensorManager.SENSOR_DELAY_NORMAL);
            }
        }
        // 先按一个合理的默认值落地，避免等传感器（它是 on-change 型，可能很久没事件）
        apply(2.0f);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        return START_STICKY;
    }

    private void setAutoModeOff() {
        try {
            Settings.System.putInt(getContentResolver(),
                    Settings.System.SCREEN_BRIGHTNESS_MODE,
                    Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL);
        } catch (Throwable t) {
            android.util.Log.w(TAG, "mode: " + t);
        }
    }

    private void loadCfg() {
        File f = new File(getFilesDir(), "autobright.cfg");
        if (!f.exists()) {
            android.util.Log.i(TAG, "cfg default min=" + minB + " slope=" + slope + " max=" + maxB);
            return;
        }
        BufferedReader r = null;
        try {
            r = new BufferedReader(new FileReader(f));
            String line = r.readLine();
            if (line != null) {
                String[] p = line.trim().split(":");
                if (p.length >= 4) {
                    minB = Float.parseFloat(p[0].trim());
                    slope = Float.parseFloat(p[1].trim());
                    maxB = Integer.parseInt(p[3].trim());
                }
            }
            android.util.Log.i(TAG, "cfg min=" + minB + " slope=" + slope + " max=" + maxB);
        } catch (Throwable t) {
            android.util.Log.w(TAG, "cfg fail: " + t);
        } finally {
            try { if (r != null) r.close(); } catch (Throwable t) {}
        }
    }

    private void apply(float lux) {
        int b = Math.round(minB + (lux - 1f) * slope);
        if (b < (int) minB) b = (int) minB;
        if (b > maxB) b = maxB;
        if (Math.abs(b - lastWritten) < 2) return;
        try {
            Settings.System.putInt(getContentResolver(),
                    Settings.System.SCREEN_BRIGHTNESS, b);
            lastWritten = b;
            android.util.Log.i(TAG, "lux=" + lux + " -> " + b);
        } catch (Throwable t) {
            android.util.Log.w(TAG, "write fail: " + t);
        }
    }

    @Override
    public void onSensorChanged(SensorEvent e) {
        if (e.sensor.getType() != Sensor.TYPE_LIGHT) return;
        float lux = e.values[0];
        if (Float.isNaN(lux) || lux < 0) lux = 0;

        win[wi % win.length] = lux;
        wi++;
        if (wc < win.length) wc++;

        float sum = 0;
        for (int i = 0; i < wc; i++) sum += win[i];
        float avg = sum / wc;

        long now = android.os.SystemClock.elapsedRealtime();
        if (now - lastCfgLoad > 30000L) {
            lastCfgLoad = now;
            loadCfg();
        }
        apply(avg);
    }

    @Override
    public void onAccuracyChanged(Sensor sensor, int accuracy) {
    }

    private Notification buildNotification() {
        Notification.Builder b;
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
            if (nm != null) {
                NotificationChannel ch = new NotificationChannel(CH, "Auto brightness",
                        NotificationManager.IMPORTANCE_MIN);
                ch.setShowBadge(false);
                nm.createNotificationChannel(ch);
            }
            b = new Notification.Builder(this, CH);
        } else {
            b = new Notification.Builder(this);
        }
        b.setContentTitle("LX04 自动背光")
                .setContentText("按环境光调节屏幕亮度")
                .setSmallIcon(android.R.drawable.ic_menu_view)
                .setOngoing(true);
        return b.build();
    }

    @Override
    public void onDestroy() {
        if (sm != null) {
            try { sm.unregisterListener(this); } catch (Throwable t) {}
        }
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
