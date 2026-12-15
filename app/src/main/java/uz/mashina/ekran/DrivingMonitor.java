package uz.mashina.ekran;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.car.app.CarContext;
import androidx.car.app.hardware.CarHardwareManager;
import androidx.car.app.hardware.common.CarValue;
import androidx.car.app.hardware.common.OnCarDataAvailableListener;
import androidx.car.app.hardware.info.CarInfo;
import androidx.car.app.hardware.info.Speed;
import androidx.core.content.ContextCompat;

import java.util.Locale;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Машина ҳаракатдами ёки тўхтаганми, шуни аниқлайди.
 *
 * Хавфсизлик қоидаси (ўзгармас): маълумот бўлмаса ёки шубҳа бўлса,
 * машина ҲАРАКАТДА деб ҳисобланади ва видео яширилади. Видео фақат
 * тезлик аниқ нолга яқин бўлиб, камида 3 сония шундай турса чиқади.
 * Бу қоидани ўчирадиган созлама йўқ ва бўлмайди.
 */
public final class DrivingMonitor {

    public interface Listener {
        void onDrivingChanged(boolean moving);
    }

    private static final String TAG = "DrivingMonitor";
    public static final String PERM_CAR_SPEED = "com.google.android.gms.permission.CAR_SPEED";

    private static final long FRESH_MS = 5000;          // маълумот 5 сониядан эски бўлмасин
    private static final long PARK_CONFIRM_MS = 3000;   // тўхтаганини 3 сония тасдиқлаш
    private static final float CAR_MOVING_MPS = 0.5f;   // ~1.8 км/соат
    private static final float GPS_MOVING_MPS = 2.0f;   // ~7 км/соат (GPS шовқини учун)

    private static DrivingMonitor sInstance;

    public static synchronized DrivingMonitor get(Context c) {
        if (sInstance == null) sInstance = new DrivingMonitor(c.getApplicationContext());
        return sInstance;
    }

    private final Context app;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final CopyOnWriteArrayList<Listener> listeners = new CopyOnWriteArrayList<>();

    private float carSpeed = -1f;
    private long carTime = 0;
    private float gpsSpeed = -1f;
    private long gpsTime = 0;

    private volatile boolean moving = true;
    private volatile String reason = "Машинага уланмаган";
    private long parkedSince = 0;

    private CarInfo carInfo;
    private OnCarDataAvailableListener<Speed> speedListener;
    private boolean gpsOn = false;
    private boolean running = false;

    private final LocationListener locationListener = new LocationListener() {
        @Override public void onLocationChanged(@NonNull Location loc) {
            if (loc.hasSpeed()) {
                gpsSpeed = Math.abs(loc.getSpeed());
                gpsTime = SystemClock.elapsedRealtime();
                evaluate();
            }
        }
        @Override public void onStatusChanged(String provider, int status, Bundle extras) { }
        @Override public void onProviderEnabled(@NonNull String provider) { }
        @Override public void onProviderDisabled(@NonNull String provider) { }
    };

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            evaluate();
            if (running) handler.postDelayed(this, 1000);
        }
    };

    private DrivingMonitor(Context app) {
        this.app = app;
    }

    public boolean isMoving() { return moving; }

    public String getReason() { return reason; }

    public boolean isRunning() { return running; }

    public void addListener(Listener l) { listeners.addIfAbsent(l); }

    public void removeListener(Listener l) { listeners.remove(l); }

    /** Android Auto сессияси бошланганда чақирилади. */
    public void start(CarContext cc) {
        stopCarSpeed();
        try {
            CarHardwareManager hw = cc.getCarService(CarHardwareManager.class);
            carInfo = hw.getCarInfo();
            speedListener = speed -> {
                CarValue<Float> v = speed.getRawSpeedMetersPerSecond();
                if (v != null && v.getStatus() == CarValue.STATUS_SUCCESS && v.getValue() != null) {
                    carSpeed = Math.abs(v.getValue());
                    carTime = SystemClock.elapsedRealtime();
                    handler.post(this::evaluate);
                }
            };
            carInfo.addSpeedListener(ContextCompat.getMainExecutor(app), speedListener);
        } catch (Throwable t) {
            Log.w(TAG, "Машина тезлигини олиб бўлмади: " + t);
            carInfo = null;
            speedListener = null;
        }
        startGps();
        if (!running) {
            running = true;
            handler.post(tick);
        }
    }

    /** Рухсат берилгандан кейин GPS'ни қайта ёқиш учун. */
    public void startGps() {
        if (gpsOn) return;
        if (ContextCompat.checkSelfPermission(app, Manifest.permission.ACCESS_FINE_LOCATION)
                != PackageManager.PERMISSION_GRANTED) {
            return;
        }
        try {
            LocationManager lm = (LocationManager) app.getSystemService(Context.LOCATION_SERVICE);
            if (lm == null) return;
            lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000L, 0f,
                    locationListener, Looper.getMainLooper());
            gpsOn = true;
        } catch (Throwable t) {
            Log.w(TAG, "GPS ёқилмади: " + t);
        }
    }

    public void stop() {
        running = false;
        handler.removeCallbacks(tick);
        stopCarSpeed();
        if (gpsOn) {
            try {
                LocationManager lm = (LocationManager) app.getSystemService(Context.LOCATION_SERVICE);
                if (lm != null) lm.removeUpdates(locationListener);
            } catch (Throwable ignored) { }
            gpsOn = false;
        }
        carSpeed = -1f;
        gpsSpeed = -1f;
        parkedSince = 0;
        setMoving(true, "Машинага уланмаган");
    }

    private void stopCarSpeed() {
        if (carInfo != null && speedListener != null) {
            try { carInfo.removeSpeedListener(speedListener); } catch (Throwable ignored) { }
        }
        carInfo = null;
        speedListener = null;
    }

    private void evaluate() {
        long now = SystemClock.elapsedRealtime();
        boolean carFresh = carSpeed >= 0 && now - carTime < FRESH_MS;
        boolean gpsFresh = gpsSpeed >= 0 && now - gpsTime < FRESH_MS;

        boolean movingNow;
        String r;
        if (carFresh) {
            movingNow = carSpeed > CAR_MOVING_MPS;
            r = "Машина тезлиги: " + kmh(carSpeed) + " км/соат";
        } else if (gpsFresh) {
            movingNow = gpsSpeed > GPS_MOVING_MPS;
            r = "GPS тезлиги: " + kmh(gpsSpeed) + " км/соат";
        } else {
            movingNow = true; // маълумот йўқ: хавфсиз томонга
            r = "Тезлик маълумоти йўқ (машина ёки GPS)";
        }

        boolean next;
        if (movingNow) {
            parkedSince = 0;
            next = true;
        } else {
            if (parkedSince == 0) parkedSince = now;
            next = (now - parkedSince < PARK_CONFIRM_MS) && moving;
        }
        setMoving(next, r);
    }

    private void setMoving(boolean next, String r) {
        reason = r;
        if (next == moving) return;
        moving = next;
        for (Listener l : listeners) l.onDrivingChanged(next);
    }

    private static String kmh(float mps) {
        return String.format(Locale.US, "%.0f", mps * 3.6f);
    }
}
