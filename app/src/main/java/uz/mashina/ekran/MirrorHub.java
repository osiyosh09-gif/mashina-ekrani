package uz.mashina.ekran;

import android.graphics.Bitmap;
import android.os.Handler;
import android.os.Looper;

/** Телефон экранидан олинган кадрларни машина экранига узатувчи кўприк. */
public final class MirrorHub {

    public interface FrameListener {
        void onMirrorFrame(Bitmap frame);
        void onMirrorStateChanged(boolean active);
    }

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static volatile FrameListener listener;
    private static volatile boolean active;
    private static volatile int phoneW = 1080, phoneH = 2400;

    private MirrorHub() { }

    public static void setListener(FrameListener l) { listener = l; }

    public static void clearListener(FrameListener l) { if (listener == l) listener = null; }

    public static boolean hasListener() { return listener != null; }

    public static boolean isActive() { return active; }

    public static int phoneWidth() { return phoneW; }

    public static int phoneHeight() { return phoneH; }

    static void setPhoneSize(int w, int h) { phoneW = w; phoneH = h; }

    static void setActive(boolean a) {
        active = a;
        FrameListener l = listener;
        if (l != null) MAIN.post(() -> l.onMirrorStateChanged(a));
    }

    static void postFrame(Bitmap b) {
        FrameListener l = listener;
        if (l != null) MAIN.post(() -> l.onMirrorFrame(b));
    }
}
