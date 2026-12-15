package uz.mashina.ekran;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.content.Intent;
import android.graphics.Path;
import android.view.accessibility.AccessibilityEvent;

/**
 * Ихтиёрий: «Телефон экрани» режимида машина мониторидаги босишни
 * телефондаги иловага узатади. Фақат машина тўхтаганда ишлатилади.
 */
public class TouchService extends AccessibilityService {

    private static volatile TouchService instance;

    public static boolean isOn() { return instance != null; }

    public static boolean tap(float x, float y) {
        TouchService s = instance;
        if (s == null) return false;
        Path p = new Path();
        p.moveTo(Math.max(0, x), Math.max(0, y));
        GestureDescription g = new GestureDescription.Builder()
                .addStroke(new GestureDescription.StrokeDescription(p, 0, 60))
                .build();
        return s.dispatchGesture(g, null, null);
    }

    public static boolean swipe(float x1, float y1, float x2, float y2, long ms) {
        TouchService s = instance;
        if (s == null) return false;
        Path p = new Path();
        p.moveTo(Math.max(0, x1), Math.max(0, y1));
        p.lineTo(Math.max(0, x2), Math.max(0, y2));
        GestureDescription g = new GestureDescription.Builder()
                .addStroke(new GestureDescription.StrokeDescription(p, 0, ms))
                .build();
        return s.dispatchGesture(g, null, null);
    }

    public static boolean back() {
        TouchService s = instance;
        return s != null && s.performGlobalAction(GLOBAL_ACTION_BACK);
    }

    @Override protected void onServiceConnected() {
        super.onServiceConnected();
        instance = this;
    }

    @Override public boolean onUnbind(Intent intent) {
        instance = null;
        return super.onUnbind(intent);
    }

    @Override public void onDestroy() {
        instance = null;
        super.onDestroy();
    }

    @Override public void onAccessibilityEvent(AccessibilityEvent event) { }

    @Override public void onInterrupt() { }
}
