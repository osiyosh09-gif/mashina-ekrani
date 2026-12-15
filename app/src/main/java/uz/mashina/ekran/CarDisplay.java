package uz.mashina.ekran;

import android.annotation.SuppressLint;
import android.app.Presentation;
import android.content.Context;
import android.content.MutableContextWrapper;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.hardware.display.DisplayManager;
import android.hardware.display.VirtualDisplay;
import android.media.AudioManager;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.Surface;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.CookieManager;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.car.app.CarContext;
import androidx.car.app.CarToast;
import androidx.car.app.SurfaceCallback;
import androidx.car.app.SurfaceContainer;

/**
 * Машина мониторидаги расм (surface) шу ерда чизилади: YouTube (WebView)
 * ёки телефон экрани. Машина ҳаракатда бўлса ҳаммаси қора парда билан
 * ёпилади, босишлар қабул қилинмайди, овоз эса давом этади.
 */
public final class CarDisplay implements SurfaceCallback, DrivingMonitor.Listener,
        MirrorHub.FrameListener {

    public enum Mode { NONE, WEB, MIRROR }

    public interface StateListener {
        void onDisplayStateChanged();
    }

    private static final String TAG = "CarDisplay";
    private static final String PLAY_PAUSE_JS =
            "(function(){var v=document.querySelector('video');if(!v)return;"
                    + "if(v.paused){v.play();}else{v.pause();}})();";

    private static CarDisplay sCurrent;

    /** Ҳозир машинага уланган экран (бўлмаса null). Фақат асосий оқимдан. */
    @Nullable public static CarDisplay current() { return sCurrent; }

    private final CarContext cc;
    private final Handler handler = new Handler(Looper.getMainLooper());

    private VirtualDisplay virtualDisplay;
    private Presentation presentation;
    private int surfW, surfH;
    private float density = 1f;
    @Nullable private Rect visibleArea;

    private FrameLayout root;
    private FrameLayout content;
    private FrameLayout fullscreenBox;
    private ImageView mirrorView;
    private LinearLayout overlay;
    private TextView overlayTitle;
    private TextView overlayText;

    private MutableContextWrapper webContext;
    private WebView web;
    private View customView;
    private WebChromeClient.CustomViewCallback customCallback;

    private Mode mode = Mode.NONE;
    private boolean moving;
    private boolean hasMirrorFrame = false;
    @Nullable private StateListener stateListener;

    public CarDisplay(@NonNull CarContext cc) {
        this.cc = cc;
        sCurrent = this;
        DrivingMonitor dm = DrivingMonitor.get(cc);
        moving = dm.isMoving();
        dm.addListener(this);
        MirrorHub.setListener(this);
    }

    public Mode getMode() { return mode; }

    public void setStateListener(@Nullable StateListener l) { stateListener = l; }

    // ------------------------------------------------------------------ режимлар

    public void openWeb(@Nullable String url) {
        mode = Mode.WEB;
        ensureWeb();
        if (url != null) web.loadUrl(url);
        applyMode();
    }

    public void openMirror() {
        mode = Mode.MIRROR;
        applyMode();
    }

    @Nullable public String currentUrl() { return web != null ? web.getUrl() : null; }

    @Nullable public String currentTitle() {
        if (web == null) return null;
        String t = web.getTitle();
        if (t == null) return null;
        if (t.endsWith(" - YouTube")) t = t.substring(0, t.length() - 10);
        return t;
    }

    public void playPause() {
        if (mode == Mode.WEB && web != null) {
            web.evaluateJavascript(PLAY_PAUSE_JS, null);
        } else {
            AudioManager am = (AudioManager) cc.getSystemService(Context.AUDIO_SERVICE);
            if (am != null) {
                am.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE));
                am.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE));
            }
        }
    }

    public void webBack() {
        if (mode == Mode.WEB && web != null) {
            if (customView != null && customCallback != null) {
                customCallback.onCustomViewHidden();
            } else if (web.canGoBack()) {
                web.goBack();
            }
        } else if (mode == Mode.MIRROR) {
            if (moving) return;
            if (!TouchService.isOn()) {
                toast("Сенсор бошқаруви ёқилмаган (телефонда созланг)");
            } else {
                // «Орқага» тугмаси учун тизим амали
                TouchService.back();
            }
        }
    }

    public void reload() {
        if (mode == Mode.WEB && web != null) web.reload();
    }

    // ------------------------------------------------------------------ WebView

    @SuppressLint("SetJavaScriptEnabled")
    private void ensureWeb() {
        if (web != null) {
            attachWeb();
            return;
        }
        webContext = new MutableContextWrapper(cc.getApplicationContext());
        web = new WebView(webContext);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setLoadWithOverviewMode(true);
        s.setUseWideViewPort(true);
        s.setTextZoom(125);
        s.setSupportMultipleWindows(false);
        CookieManager.getInstance().setAcceptCookie(true);
        web.setBackgroundColor(Color.BLACK);
        web.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                String scheme = request.getUrl().getScheme();
                // http/https ичкарида очилади, бошқа (intent:, market: ...) ташланади
                return !("http".equals(scheme) || "https".equals(scheme));
            }

            @Override public void onPageFinished(WebView view, String url) {
                notifyState();
            }
        });
        web.setWebChromeClient(new WebChromeClient() {
            @Override public void onShowCustomView(View view, CustomViewCallback callback) {
                if (fullscreenBox == null) {
                    callback.onCustomViewHidden();
                    return;
                }
                customView = view;
                customCallback = callback;
                fullscreenBox.addView(view, new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
                fullscreenBox.setVisibility(View.VISIBLE);
                if (overlay != null) overlay.bringToFront();
            }

            @Override public void onHideCustomView() {
                if (fullscreenBox != null && customView != null) fullscreenBox.removeView(customView);
                if (fullscreenBox != null) fullscreenBox.setVisibility(View.GONE);
                customView = null;
                customCallback = null;
            }

            @Override public void onReceivedTitle(WebView view, String title) {
                notifyState();
            }
        });
        attachWeb();
    }

    private void attachWeb() {
        if (web == null || content == null || presentation == null) return;
        if (web.getParent() == content) return;
        if (web.getParent() instanceof ViewGroup) ((ViewGroup) web.getParent()).removeView(web);
        webContext.setBaseContext(presentation.getContext());
        content.addView(web, 0, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    private void detachWeb() {
        if (customCallback != null) {
            try { customCallback.onCustomViewHidden(); } catch (Throwable ignored) { }
        }
        customView = null;
        customCallback = null;
        if (web != null && web.getParent() instanceof ViewGroup) {
            ((ViewGroup) web.getParent()).removeView(web);
        }
        if (webContext != null) webContext.setBaseContext(cc.getApplicationContext());
    }

    // ------------------------------------------------------------------ SurfaceCallback

    @Override public void onSurfaceAvailable(@NonNull SurfaceContainer container) {
        Surface surface = container.getSurface();
        if (surface == null) return;
        releaseDisplay();
        surfW = container.getWidth();
        surfH = container.getHeight();
        density = container.getDpi() / 160f;
        try {
            DisplayManager dm = (DisplayManager) cc.getSystemService(Context.DISPLAY_SERVICE);
            virtualDisplay = dm.createVirtualDisplay("MashinaEkrani", surfW, surfH,
                    container.getDpi(), surface, DisplayManager.VIRTUAL_DISPLAY_FLAG_OWN_CONTENT_ONLY);
            presentation = new Presentation(cc, virtualDisplay.getDisplay());
            buildViews(presentation.getContext());
            presentation.setContentView(root);
            presentation.show();
        } catch (Throwable t) {
            Log.e(TAG, "Машина экранини очиб бўлмади", t);
            releaseDisplay();
            return;
        }
        if (web != null) attachWeb();
        applyVisibleArea();
        applyMode();
    }

    @Override public void onVisibleAreaChanged(@NonNull Rect visibleArea) {
        this.visibleArea = new Rect(visibleArea);
        applyVisibleArea();
    }

    @Override public void onStableAreaChanged(@NonNull Rect stableArea) { }

    @Override public void onSurfaceDestroyed(@NonNull SurfaceContainer container) {
        releaseDisplay();
    }

    @Override public void onClick(float x, float y) {
        if (moving || root == null) return; // юрганда босиш қабул қилинмайди
        if (mode == Mode.WEB) {
            long t = SystemClock.uptimeMillis();
            dispatch(MotionEvent.ACTION_DOWN, t, t, x, y);
            handler.postDelayed(() -> dispatch(MotionEvent.ACTION_UP, t, t + 80, x, y), 80);
        } else if (mode == Mode.MIRROR) {
            float[] p = toPhone(x, y);
            if (p == null) return;
            if (!TouchService.isOn()) {
                toast("Сенсор бошқаруви ёқилмаган (телефонда созланг)");
                return;
            }
            TouchService.tap(p[0], p[1]);
        }
    }

    @Override public void onScroll(float distanceX, float distanceY) {
        if (moving) return;
        if (mode == Mode.WEB && web != null && customView == null) {
            int dx = Math.round(distanceX / density);
            int dy = Math.round(distanceY / density);
            web.evaluateJavascript("window.scrollBy(" + dx + "," + dy + ");", null);
        } else if (mode == Mode.MIRROR && TouchService.isOn()) {
            float[] c = toPhone(surfW / 2f, surfH / 2f);
            float[] e = toPhone(surfW / 2f - distanceX, surfH / 2f - distanceY);
            if (c != null && e != null) TouchService.swipe(c[0], c[1], e[0], e[1], 250);
        }
    }

    @Override public void onFling(float velocityX, float velocityY) { }

    @Override public void onScale(float focusX, float focusY, float scaleFactor) { }

    private void dispatch(int action, long down, long time, float x, float y) {
        if (root == null) return;
        MotionEvent ev = MotionEvent.obtain(down, time, action, x, y, 0);
        ev.setSource(InputDevice.SOURCE_TOUCHSCREEN);
        root.dispatchTouchEvent(ev);
        ev.recycle();
    }

    /** Машина экранидаги нуқтани телефон экранидаги нуқтага айлантиради. */
    @Nullable private float[] toPhone(float x, float y) {
        if (mirrorView == null) return null;
        Drawable d = mirrorView.getDrawable();
        if (d == null) return null;
        int bw = d.getIntrinsicWidth(), bh = d.getIntrinsicHeight();
        int vw = mirrorView.getWidth(), vh = mirrorView.getHeight();
        if (bw <= 0 || bh <= 0 || vw <= 0 || vh <= 0) return null;
        int[] loc = new int[2];
        mirrorView.getLocationInWindow(loc);
        float scale = Math.min(vw / (float) bw, vh / (float) bh);
        float dw = bw * scale, dh = bh * scale;
        float left = loc[0] + (vw - dw) / 2f, top = loc[1] + (vh - dh) / 2f;
        float rx = (x - left) / dw, ry = (y - top) / dh;
        if (rx < 0 || rx > 1 || ry < 0 || ry > 1) return null;
        return new float[] { rx * MirrorHub.phoneWidth(), ry * MirrorHub.phoneHeight() };
    }

    // ------------------------------------------------------------------ кўриниш

    private void buildViews(Context ctx) {
        root = new FrameLayout(ctx);
        root.setBackgroundColor(Color.BLACK);

        content = new FrameLayout(ctx);
        root.addView(content, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        mirrorView = new ImageView(ctx);
        mirrorView.setScaleType(ImageView.ScaleType.FIT_CENTER);
        mirrorView.setBackgroundColor(Color.BLACK);
        content.addView(mirrorView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        fullscreenBox = new FrameLayout(ctx);
        fullscreenBox.setBackgroundColor(Color.BLACK);
        fullscreenBox.setVisibility(View.GONE);
        root.addView(fullscreenBox, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        overlay = new LinearLayout(ctx);
        overlay.setOrientation(LinearLayout.VERTICAL);
        overlay.setGravity(Gravity.CENTER);
        overlay.setBackgroundColor(Color.BLACK);
        overlay.setClickable(true); // остидаги нарсага босиш ўтмасин
        int pad = (int) (32 * density);
        overlay.setPadding(pad, pad, pad, pad);

        overlayTitle = new TextView(ctx);
        overlayTitle.setTextColor(Color.WHITE);
        overlayTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 30);
        overlayTitle.setGravity(Gravity.CENTER);
        overlayTitle.setTypeface(overlayTitle.getTypeface(), android.graphics.Typeface.BOLD);
        overlay.addView(overlayTitle);

        overlayText = new TextView(ctx);
        overlayText.setTextColor(0xFFBDBDBD);
        overlayText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20);
        overlayText.setGravity(Gravity.CENTER);
        overlayText.setPadding(0, (int) (16 * density), 0, 0);
        overlay.addView(overlayText);

        root.addView(overlay, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    private void applyVisibleArea() {
        if (content == null) return;
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) content.getLayoutParams();
        if (visibleArea != null && surfW > 0 && surfH > 0) {
            lp.setMargins(Math.max(0, visibleArea.left), Math.max(0, visibleArea.top),
                    Math.max(0, surfW - visibleArea.right), Math.max(0, surfH - visibleArea.bottom));
        } else {
            lp.setMargins(0, 0, 0, 0);
        }
        content.setLayoutParams(lp);
    }

    private void applyMode() {
        if (root != null) {
            if (web != null) web.setVisibility(mode == Mode.WEB ? View.VISIBLE : View.GONE);
            mirrorView.setVisibility(mode == Mode.MIRROR ? View.VISIBLE : View.GONE);
            if (mode != Mode.MIRROR) mirrorView.setImageDrawable(null);
        }
        updateOverlay();
        notifyState();
    }

    private void updateOverlay() {
        if (overlay == null) return;
        String title = null, text = null;
        if (moving) {
            title = "Машина ҳаракатда";
            text = "Видео яширилди, овоз давом этади.\nТўхтаганингиздан 3 сония кейин экран қайтади.\n\n"
                    + DrivingMonitor.get(cc).getReason();
        } else if (mode == Mode.NONE) {
            title = "Машина Экрани";
            text = "Менюдан YouTube ёки «Телефон экрани»ни танланг.";
        } else if (mode == Mode.MIRROR && (!MirrorHub.isActive() || !hasMirrorFrame)) {
            title = "Телефон экрани уланмаган";
            text = "Телефонда «Машина Экрани» иловасини очиб,\n«Экранни улашни бошлаш» тугмасини босинг.";
        }
        if (title == null) {
            overlay.setVisibility(View.GONE);
        } else {
            overlayTitle.setText(title);
            overlayText.setText(text);
            overlay.setVisibility(View.VISIBLE);
            overlay.bringToFront();
        }
    }

    private void notifyState() {
        StateListener l = stateListener;
        if (l != null) l.onDisplayStateChanged();
    }

    private void toast(String s) {
        try { CarToast.makeText(cc, s, CarToast.LENGTH_LONG).show(); } catch (Throwable ignored) { }
    }

    // ------------------------------------------------------------------ ҳодисалар

    @Override public void onDrivingChanged(boolean isMoving) {
        moving = isMoving;
        if (isMoving && mirrorView != null) mirrorView.setImageDrawable(null);
        if (isMoving) hasMirrorFrame = false;
        updateOverlay();
        notifyState();
    }

    @Override public void onMirrorFrame(Bitmap frame) {
        if (moving || mode != Mode.MIRROR || mirrorView == null) return;
        mirrorView.setImageBitmap(frame);
        if (!hasMirrorFrame) {
            hasMirrorFrame = true;
            updateOverlay();
        }
    }

    @Override public void onMirrorStateChanged(boolean active) {
        if (!active) {
            hasMirrorFrame = false;
            if (mirrorView != null) mirrorView.setImageDrawable(null);
        }
        updateOverlay();
    }

    // ------------------------------------------------------------------ тозалаш

    private void releaseDisplay() {
        detachWeb();
        if (presentation != null) {
            try { presentation.dismiss(); } catch (Throwable ignored) { }
            presentation = null;
        }
        if (virtualDisplay != null) {
            virtualDisplay.release();
            virtualDisplay = null;
        }
        root = null;
        content = null;
        fullscreenBox = null;
        mirrorView = null;
        overlay = null;
        overlayTitle = null;
        overlayText = null;
        hasMirrorFrame = false;
    }

    public void release() {
        releaseDisplay();
        if (web != null) {
            web.stopLoading();
            web.loadUrl("about:blank");
            web.destroy();
            web = null;
        }
        DrivingMonitor.get(cc).removeListener(this);
        MirrorHub.clearListener(this);
        if (sCurrent == this) sCurrent = null;
        stateListener = null;
    }
}
