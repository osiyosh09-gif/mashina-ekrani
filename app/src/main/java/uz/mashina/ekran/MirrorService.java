package uz.mashina.ekran;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.graphics.Bitmap;
import android.graphics.PixelFormat;
import android.hardware.display.DisplayManager;
import android.hardware.display.VirtualDisplay;
import android.media.Image;
import android.media.ImageReader;
import android.media.projection.MediaProjection;
import android.media.projection.MediaProjectionManager;
import android.os.Build;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.IBinder;
import android.os.Looper;
import android.os.SystemClock;
import android.util.DisplayMetrics;
import android.util.Log;
import android.view.WindowManager;

import java.nio.ByteBuffer;

/**
 * Телефон экранини (исталган илова) олиб, машина мониторига узатади.
 * Машина ҳаракатда бўлса кадрлар машинага юборилмайди: экран қора туради.
 */
public class MirrorService extends Service {

    public static final String ACTION_START = "uz.mashina.ekran.MIRROR_START";
    public static final String ACTION_STOP = "uz.mashina.ekran.MIRROR_STOP";
    public static final String EXTRA_CODE = "code";
    public static final String EXTRA_DATA = "data";

    private static final String TAG = "MirrorService";
    private static final String CHANNEL = "mirror";
    private static final long FRAME_INTERVAL_MS = 66; // ~15 кадр/сония

    private MediaProjection projection;
    private VirtualDisplay virtualDisplay;
    private ImageReader reader;
    private HandlerThread thread;
    private long lastFrame = 0;

    @Override public IBinder onBind(Intent intent) { return null; }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent == null || ACTION_STOP.equals(intent.getAction())) {
            stopSelf();
            return START_NOT_STICKY;
        }
        startAsForeground();

        if (projection != null) return START_NOT_STICKY; // аллақачон ишлаяпти

        int code = intent.getIntExtra(EXTRA_CODE, 0);
        Intent data = intent.getParcelableExtra(EXTRA_DATA);
        MediaProjectionManager mpm =
                (MediaProjectionManager) getSystemService(Context.MEDIA_PROJECTION_SERVICE);
        if (mpm == null || data == null) {
            stopSelf();
            return START_NOT_STICKY;
        }
        try {
            projection = mpm.getMediaProjection(code, data);
        } catch (Throwable t) {
            Log.w(TAG, "MediaProjection олинмади: " + t);
        }
        if (projection == null) {
            stopSelf();
            return START_NOT_STICKY;
        }

        thread = new HandlerThread("mirror");
        thread.start();
        Handler bg = new Handler(thread.getLooper());

        projection.registerCallback(new MediaProjection.Callback() {
            @Override public void onStop() {
                new Handler(Looper.getMainLooper()).post(MirrorService.this::stopSelf);
            }
        }, bg);

        DisplayMetrics dm = new DisplayMetrics();
        WindowManager wm = (WindowManager) getSystemService(Context.WINDOW_SERVICE);
        wm.getDefaultDisplay().getRealMetrics(dm);
        int pw = dm.widthPixels, ph = dm.heightPixels;
        float scale = Math.min(1f, 1280f / Math.max(pw, ph));
        int w = Math.max(2, Math.round(pw * scale) & ~1);
        int h = Math.max(2, Math.round(ph * scale) & ~1);
        MirrorHub.setPhoneSize(pw, ph);

        reader = ImageReader.newInstance(w, h, PixelFormat.RGBA_8888, 2);
        reader.setOnImageAvailableListener(r -> onImage(r, w, h), bg);
        try {
            virtualDisplay = projection.createVirtualDisplay("MashinaEkraniMirror", w, h,
                    dm.densityDpi, DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                    reader.getSurface(), null, bg);
        } catch (Throwable t) {
            Log.w(TAG, "VirtualDisplay очилмади: " + t);
            stopSelf();
            return START_NOT_STICKY;
        }
        MirrorHub.setActive(true);
        return START_NOT_STICKY;
    }

    private void onImage(ImageReader r, int w, int h) {
        Image img = null;
        try {
            img = r.acquireLatestImage();
            if (img == null) return;
            long now = SystemClock.uptimeMillis();
            // Машина ҳаракатда ёки машина экрани йўқ: кадрни юбормаймиз.
            if (now - lastFrame < FRAME_INTERVAL_MS
                    || !MirrorHub.hasListener()
                    || DrivingMonitor.get(this).isMoving()) {
                return;
            }
            lastFrame = now;
            Image.Plane plane = img.getPlanes()[0];
            ByteBuffer buf = plane.getBuffer();
            int pixelStride = plane.getPixelStride();
            int rowStride = plane.getRowStride();
            int rowPadding = rowStride - pixelStride * w;
            Bitmap bmp = Bitmap.createBitmap(w + rowPadding / pixelStride, h, Bitmap.Config.ARGB_8888);
            bmp.copyPixelsFromBuffer(buf);
            if (rowPadding > 0) {
                Bitmap cropped = Bitmap.createBitmap(bmp, 0, 0, w, h);
                bmp.recycle();
                bmp = cropped;
            }
            MirrorHub.postFrame(bmp);
        } catch (Throwable t) {
            Log.w(TAG, "Кадр хатоси: " + t);
        } finally {
            if (img != null) img.close();
        }
    }

    private void startAsForeground() {
        NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm != null && nm.getNotificationChannel(CHANNEL) == null) {
            nm.createNotificationChannel(new NotificationChannel(CHANNEL,
                    "Телефон экрани", NotificationManager.IMPORTANCE_LOW));
        }
        PendingIntent open = PendingIntent.getActivity(this, 0,
                new Intent(this, MainActivity.class), PendingIntent.FLAG_IMMUTABLE);
        PendingIntent stop = PendingIntent.getService(this, 1,
                new Intent(this, MirrorService.class).setAction(ACTION_STOP),
                PendingIntent.FLAG_IMMUTABLE);
        Notification n = new Notification.Builder(this, CHANNEL)
                .setSmallIcon(R.drawable.ic_stat)
                .setContentTitle("Телефон экрани машинага узатиляпти")
                .setContentText("Юрганда машина экрани қора туради, овоз давом этади.")
                .setContentIntent(open)
                .addAction(new Notification.Action.Builder(null, "Тўхтатиш", stop).build())
                .setOngoing(true)
                .build();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION);
        } else {
            startForeground(1, n);
        }
    }

    @Override public void onDestroy() {
        if (virtualDisplay != null) { virtualDisplay.release(); virtualDisplay = null; }
        if (reader != null) { reader.close(); reader = null; }
        if (projection != null) {
            try { projection.stop(); } catch (Throwable ignored) { }
            projection = null;
        }
        if (thread != null) { thread.quitSafely(); thread = null; }
        MirrorHub.setActive(false);
        stopForeground(true);
        super.onDestroy();
    }
}
